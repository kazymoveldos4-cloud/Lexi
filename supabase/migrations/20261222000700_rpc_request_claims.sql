-- Hosted Supabase: custom roles cannot resolve auth.* in PL/pgSQL.
-- Only read claims supplied by the Data API. No client-supplied user_id.
-- Keep both original function owners, ACLs, signatures and locking rules.
begin;
do $guard$
begin
    if (select md5(btrim(replace(prosrc,chr(13),''), E' \n\t')) from pg_proc
        where oid='public.commit_review(uuid,uuid,uuid,text,timestamptz,bigint)'::regprocedure
        and proowner='lexi_review_writer'::regrole) is distinct from 'df7ddd15e83735e398e82aab419fb0f1'
    or (select md5(btrim(replace(prosrc,chr(13),''), E' \n\t')) from pg_proc
        where oid='public.finish_session(uuid,timestamptz)'::regprocedure
        and proowner='lexi_session_writer'::regrole) is distinct from 'ec11d548427df52bf86e03512ba93fb2'
    then raise exception 'Unexpected baseline. Compare RPC definitions before applying 007.';
    end if;
end
$guard$;

grant lexi_review_writer, lexi_session_writer to current_user;

create or replace function public.commit_review(
    p_event_id uuid, p_word_id uuid, p_session_id uuid, p_rating text,
    p_reviewed_at timestamptz, p_expected_revision bigint
) returns jsonb
language plpgsql security definer set search_path = '' set timezone = 'UTC'
as $rpc$
declare
    claims constant jsonb := nullif(current_setting('request.jwt.claims', true), '')::jsonb;
    owner_id constant uuid := coalesce(nullif(current_setting('request.jwt.claim.sub', true), ''),
        claims->>'sub')::uuid;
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
    if owner_id is null or owner_id = nil or coalesce((claims->>'is_anonymous')::boolean, false) then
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

create or replace function public.finish_session(p_session_id uuid, p_ended_at timestamptz)
returns jsonb language plpgsql security definer set search_path = '' set timezone = 'UTC'
as $rpc$
declare
    claims constant jsonb := nullif(current_setting('request.jwt.claims', true), '')::jsonb;
    owner_id constant uuid := coalesce(nullif(current_setting('request.jwt.claim.sub', true), ''),
        claims->>'sub')::uuid;
    s public.learning_sessions%rowtype;
begin
    if owner_id is null or coalesce((claims->>'is_anonymous')::boolean,false) then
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

revoke lexi_review_writer, lexi_session_writer from current_user;
commit;
