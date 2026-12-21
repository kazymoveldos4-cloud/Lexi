-- Disposable cluster only. Uses the B fixture from review.sql.
do $$
begin
    if has_function_privilege('anon','public.finish_session(uuid,timestamptz)','EXECUTE')
       or has_column_privilege('authenticated','public.learning_sessions','ended_at','UPDATE') then
        raise exception 'Unexpected privilege';
    end if;
end $$;
set role authenticated;
set request.jwt.claim.sub='00000000-0000-0000-0000-000000000001';
do $$
declare
    target constant uuid := '20000000-0000-0000-0000-000000000009';
    result jsonb;
    revision bigint;
begin
    begin
        perform public.finish_session(target,'2021-01-02Z');
        raise exception 'foreign session';
    exception when insufficient_privilege then null; end;
    perform set_config('request.jwt.claim.sub','00000000-0000-0000-0000-000000000002',true);
    select server_revision into strict revision from public.learning_sessions where id=target;
    begin
        perform public.finish_session(target,'2020-12-31Z');
        raise exception 'finish before last review';
    exception when sqlstate '22023' then null; end;
    result := public.finish_session(target,'2021-01-02Z');
    if (result->>'server_revision')::bigint <= revision or (result->>'ended_at')::timestamptz is distinct from '2021-01-02Z'::timestamptz
       or result <> public.finish_session(target,'2021-01-02Z') then
        raise exception 'incorrect completion replay';
    end if;
    begin
        perform public.finish_session(target,'2021-01-03Z');
        raise exception 'conflicting replay';
    exception when sqlstate 'PT409' then null; end;
    begin
        perform public.commit_review(gen_random_uuid(),'10000000-0000-0000-0000-000000000009',target,'GOOD','2021-01-01Z',0);
        raise exception 'review after finish';
    exception when insufficient_privilege then null; end;
end $$;
reset role;
select 'PASS finish_session, ownership, last review, replay, grants';
