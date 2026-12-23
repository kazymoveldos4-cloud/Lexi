begin;

-- A receipt belongs to the same owner and event as its immutable history row.
-- Pre-existing history has no replayable snapshot; never re-award it.
alter table public.review_history
    add column expected_revision bigint check (expected_revision >= 0),
    add column progress_receipt jsonb,
    add check ((expected_revision is null) = (progress_receipt is null));

-- Do not reuse a pre-existing role with unknown memberships or privileges.
create role lexi_review_writer nologin noinherit nobypassrls;
grant lexi_review_writer to current_user;
grant usage on schema public, auth, lexi_private to lexi_review_writer;
grant execute on function auth.uid(), auth.jwt() to lexi_review_writer;
grant select on public.words, public.learning_sessions, public.word_progress,
    public.review_history, lexi_private.owner_clock to lexi_review_writer;

-- PostgreSQL requires an UPDATE privilege for row locking. WITH CHECK
-- prevents this role from actually changing the parents or the clock.
grant update (id) on public.words, public.learning_sessions to lexi_review_writer;
grant update (last_revision) on lexi_private.owner_clock to lexi_review_writer;
create policy rpc_words on public.words for select to lexi_review_writer using (user_id = auth.uid());
create policy rpc_sessions on public.learning_sessions for select to lexi_review_writer using (user_id = auth.uid());
create policy rpc_clock on lexi_private.owner_clock for select to lexi_review_writer using (user_id = auth.uid());
create policy lock_word on public.words for update to lexi_review_writer
    using (user_id = auth.uid()) with check (false);
create policy lock_session on public.learning_sessions for update to lexi_review_writer
    using (user_id = auth.uid()) with check (false);
create policy lock_clock on lexi_private.owner_clock for update to lexi_review_writer
    using (user_id = auth.uid()) with check (false);

grant insert (user_id, word_id, correct_count, incorrect_count, mastery_percent, next_review_at, interval_us),
    update (correct_count, incorrect_count, mastery_percent, next_review_at, interval_us)
    on public.word_progress to lexi_review_writer;
grant insert (user_id,id,word_id,session_id,rating,reviewed_at,expected_revision,progress_receipt)
    on public.review_history to lexi_review_writer;
create policy rpc_progress on public.word_progress for all to lexi_review_writer
    using (user_id = auth.uid()) with check (user_id = auth.uid() and deleted_at is null);
create policy rpc_history_read on public.review_history for select to lexi_review_writer using (user_id = auth.uid());
create policy rpc_history_insert on public.review_history for insert to lexi_review_writer
    with check (user_id = auth.uid() and deleted_at is null);

create function public.commit_review(
    p_event_id uuid, p_word_id uuid, p_session_id uuid, p_rating text,
    p_reviewed_at timestamptz, p_expected_revision bigint
) returns jsonb
language plpgsql security definer set search_path = '' set timezone = 'UTC'
as $rpc$
declare
    owner_id constant uuid := auth.uid();
    w public.words%rowtype;
    s public.learning_sessions%rowtype;
    p public.word_progress%rowtype;
    h public.review_history%rowtype;
    last_answer timestamptz;
    base_us bigint;
    cap_us constant bigint := 31536000000000;
    delta integer;
    nil constant uuid := '00000000-0000-0000-0000-000000000000';
begin
    if owner_id is null or owner_id = nil or coalesce((auth.jwt()->>'is_anonymous')::boolean, false) then
        raise insufficient_privilege;
    end if;
    if p_event_id is null or p_word_id is null or p_session_id is null
       or nil in (p_event_id,p_word_id,p_session_id)
       or p_expected_revision is null or p_expected_revision < 0
       or p_rating is null or p_rating not in ('AGAIN','HARD','GOOD','EASY')
       or p_reviewed_at is null or not isfinite(p_reviewed_at) then
        raise exception 'Invalid review' using errcode='22023';
    end if;

    -- Serialize reviews per owner. An ordinary UPDATE may already hold a
    -- parent row while waiting for stamp(), so never wait on a parent below.
    perform 1 from lexi_private.owner_clock where user_id=owner_id for update;
    if not found then raise insufficient_privilege; end if;

    select * into h from public.review_history where user_id=owner_id and id=p_event_id;
    if found then
        if h.deleted_at is not null or h.progress_receipt is null
           or (h.word_id,h.session_id,h.rating,h.reviewed_at,h.expected_revision)
              is distinct from (p_word_id,p_session_id,p_rating,p_reviewed_at,p_expected_revision) then
            raise exception 'Event conflict' using errcode='PT409';
        end if;
    else
        begin
            select * into w from public.words where user_id=owner_id and id=p_word_id for share nowait;
            select * into s from public.learning_sessions where user_id=owner_id and id=p_session_id for share nowait;
        exception when lock_not_available then
            raise exception 'Parent busy' using errcode='PT409';
        end;
        if w.id is null or s.id is null or w.deleted_at is not null or s.deleted_at is not null
           or s.ended_at is not null or s.language <> w.language then
            raise insufficient_privilege;
        end if;
        select * into p from public.word_progress where user_id=owner_id and word_id=p_word_id for update;
        if p.deleted_at is not null or coalesce(p.server_revision,0) <> p_expected_revision then
            raise exception 'Progress conflict' using errcode='PT409';
        end if;
        -- Cloud creation time can postdate an offline answer. Order by event time.
        select max(reviewed_at) into last_answer from public.review_history
            where user_id=owner_id and word_id=p_word_id and deleted_at is null;
        if p_reviewed_at < s.started_at or p_reviewed_at > clock_timestamp() + interval '5 minutes'
           or p_reviewed_at < last_answer or (last_answer is null and p_reviewed_at < p.updated_at) then
            raise exception 'Invalid review time' using errcode='22023';
        end if;
        case p_rating
            when 'AGAIN' then base_us := 600000000; delta := -20;
            when 'HARD' then base_us := 86400000000; delta := 5;
            when 'GOOD' then base_us := 259200000000; delta := 10;
            when 'EASY' then base_us := 604800000000; delta := 15;
        end case;
        if p_rating <> 'AGAIN' and p.interval_us is not null then
            base_us := least(cap_us, greatest(base_us, least(p.interval_us,cap_us)*2));
        end if;
        p.correct_count := coalesce(p.correct_count,0) + (p_rating <> 'AGAIN')::int;
        p.incorrect_count := coalesce(p.incorrect_count,0) + (p_rating = 'AGAIN')::int;
        p.mastery_percent := greatest(0,least(100,coalesce(p.mastery_percent,0)+delta));
        p.next_review_at := p_reviewed_at + base_us * interval '1 microsecond';
        -- Avoid INSERT ON CONFLICT: both BEFORE triggers would consume revisions.
        if p.server_revision is null then
            insert into public.word_progress(user_id,word_id,correct_count,incorrect_count,
                mastery_percent,next_review_at,interval_us)
            values(owner_id,p_word_id,p.correct_count,p.incorrect_count,p.mastery_percent,p.next_review_at,base_us)
            returning * into strict p;
        else
            update public.word_progress set correct_count=p.correct_count, incorrect_count=p.incorrect_count,
                mastery_percent=p.mastery_percent,next_review_at=p.next_review_at,interval_us=base_us
            where user_id=owner_id and word_id=p_word_id returning * into strict p;
        end if;
        insert into public.review_history(user_id,id,word_id,session_id,rating,reviewed_at,
            expected_revision,progress_receipt)
        values(owner_id,p_event_id,p_word_id,p_session_id,p_rating,p_reviewed_at,p_expected_revision,to_jsonb(p))
        returning * into strict h;
    end if;
    return jsonb_build_object('history',to_jsonb(h)-'progress_receipt','progress',h.progress_receipt);
end;
$rpc$;

-- Remove default function ACLs (including Supabase default grants).
revoke all on function public.commit_review(uuid,uuid,uuid,text,timestamptz,bigint)
    from public, anon, authenticated;
do $acl$
begin
    if exists (select from pg_catalog.pg_roles where rolname='service_role') then
        revoke all on function public.commit_review(uuid,uuid,uuid,text,timestamptz,bigint) from service_role;
    end if;
end
$acl$;
grant execute on function public.commit_review(uuid,uuid,uuid,text,timestamptz,bigint) to authenticated;
grant create on schema public to lexi_review_writer;
alter function public.commit_review(uuid,uuid,uuid,text,timestamptz,bigint) owner to lexi_review_writer;
revoke create on schema public from lexi_review_writer;
revoke lexi_review_writer from current_user;
commit;
