-- Proposed after 005. Do not deploy without project approval.
begin;
create role lexi_session_writer nologin noinherit nobypassrls;
grant lexi_session_writer to current_user;
grant usage on schema public, auth to lexi_session_writer;
grant execute on function auth.uid(), auth.jwt() to lexi_session_writer;
grant select on public.learning_sessions, public.review_history to lexi_session_writer;
grant update (ended_at) on public.learning_sessions to lexi_session_writer;
create policy finish_history on public.review_history for select to lexi_session_writer
    using (user_id = auth.uid());
create policy finish_read on public.learning_sessions for select to lexi_session_writer
    using (user_id = auth.uid() and deleted_at is null);
create policy finish_end on public.learning_sessions for update to lexi_session_writer
    using (user_id = auth.uid() and deleted_at is null)
    with check (user_id = auth.uid() and deleted_at is null and ended_at is not null);

create function public.finish_session(p_session_id uuid, p_ended_at timestamptz)
returns jsonb language plpgsql security definer set search_path = '' set timezone = 'UTC'
as $rpc$
declare
    owner_id constant uuid := auth.uid();
    s public.learning_sessions%rowtype;
begin
    if owner_id is null or coalesce((auth.jwt()->>'is_anonymous')::boolean,false) then
        raise insufficient_privilege;
    end if;
    if p_session_id is null or p_ended_at is null or not isfinite(p_ended_at) then
        raise exception 'Invalid finish' using errcode='22023';
    end if;
    -- Same serialization point as commit_review. Do not wait on a parent
    -- already held by a writer that may be waiting on stamp().
    begin
        select * into s from public.learning_sessions
            where user_id = owner_id and id = p_session_id and deleted_at is null for update nowait;
    exception when lock_not_available then
        raise exception 'Session busy' using errcode='PT409';
    end;
    if s.id is null then raise insufficient_privilege; end if;
    if s.ended_at is not null then
        if s.ended_at <> p_ended_at then
            raise exception 'Already closed' using errcode='PT409';
        end if;
        return to_jsonb(s);
    end if;
    if p_ended_at < s.started_at or p_ended_at > clock_timestamp() + interval '5 minutes'
       or exists (select from public.review_history where user_id=owner_id and session_id=s.id
           and deleted_at is null and reviewed_at > p_ended_at) then
        raise exception 'Invalid finish time' using errcode='22023';
    end if;
    update public.learning_sessions set ended_at=p_ended_at
        where user_id=owner_id and id=p_session_id and ended_at is null
        returning * into strict s;
    return to_jsonb(s);
end;
$rpc$;

revoke all on function public.finish_session(uuid,timestamptz) from public, anon, authenticated;
do $acl$
begin
    if exists (select from pg_catalog.pg_roles where rolname='service_role') then
        revoke all on function public.finish_session(uuid,timestamptz) from service_role;
    end if;
end
$acl$;
grant execute on function public.finish_session(uuid,timestamptz) to authenticated;
grant create on schema public to lexi_session_writer;
alter function public.finish_session(uuid,timestamptz) owner to lexi_session_writer;
revoke create on schema public from lexi_session_writer;
revoke lexi_session_writer from current_user;
commit;
