-- Local disposable cluster only, after foundation.sql and migration 005.
create function pg_temp.ok(result boolean, label text) returns void language plpgsql as $$
begin
    if result is not true then raise exception 'Failed: %',label; end if;
end $$;
create function pg_temp.reject(cmd text, code text) returns void language plpgsql as $$
begin
    execute cmd;
    raise exception 'Expected rejection: %',cmd;
exception when others then
    if sqlstate <> code then raise; end if;
end $$;
select pg_temp.ok(count(*)=4 and bool_and(progress_receipt is null),'legacy history preserved')
    from public.review_history;
select pg_temp.ok(not has_function_privilege('anon',oid,'execute')
    and not has_function_privilege('service_role',oid,'execute')
    and has_function_privilege('authenticated',oid,'execute') and prosecdef
    and not exists(select from aclexplode(proacl) where grantee=0)
    and not pg_has_role('authenticated',proowner,'member'), 'rpc acl')
    from pg_proc where oid='public.commit_review(uuid,uuid,uuid,text,timestamptz,bigint)'::regprocedure;
select pg_temp.ok(not has_schema_privilege('authenticated','lexi_private','usage') and
    not has_function_privilege('authenticated','lexi_private.stamp()','execute'),'private');
-- Six tables of the base schema and learning_preferences.
select pg_temp.ok(count(*)=7 and bool_and(relrowsecurity and
    not has_any_column_privilege('anon',oid,'SELECT,UPDATE,INSERT,REFERENCES') and
    not has_table_privilege('authenticated',oid,'DELETE,TRUNCATE,UPDATE,INSERT') and
    not has_column_privilege('authenticated',oid,'server_revision','INSERT,UPDATE') and
    not has_column_privilege('authenticated',oid,'updated_at','INSERT,UPDATE') and
    not has_column_privilege('authenticated',oid,'user_id','UPDATE') and
    not exists(select from aclexplode(relacl) where grantee=0)),'table grants')
    from pg_class where relnamespace='public'::regnamespace and relkind='r';
set role anon;
select pg_temp.reject('select public.commit_review(null,null,null,null,null,null)','42501');
reset role;
set role authenticated;
set request.jwt.claim.sub='00000000-0000-0000-0000-000000000001';
insert into public.words(user_id,id,language,translation_language,text,translation)
select auth.uid(),('10000000-0000-0000-0000-00000000000'||n)::uuid,'en','kk','fixture'||n,'test'
from generate_series(1,4) n;
insert into public.learning_sessions(user_id,id,language,started_at)
select auth.uid(),('20000000-0000-0000-0000-00000000000'||n)::uuid,
    case when n=2 then 'de' else 'en' end,'2020-01-01Z'
from generate_series(1,3) n;
reset role;
update public.learning_sessions set ended_at='2020-01-02Z' where id='20000000-0000-0000-0000-000000000003';
set role authenticated;
create function pg_temp.answer(e int, w int, s int, rating text, rev bigint,
    moment timestamptz default '2021-01-01Z') returns jsonb language sql as $$
select public.commit_review(('30000000-0000-0000-0000-'||lpad(e::text,12,'0'))::uuid,
    ('10000000-0000-0000-0000-'||lpad(w::text,12,'0'))::uuid,
    ('20000000-0000-0000-0000-'||lpad(s::text,12,'0'))::uuid,rating,moment,rev)
$$;
select pg_temp.reject($q$select pg_temp.answer(1,1,2,'GOOD',0)$q$,'42501');
select pg_temp.reject($q$select pg_temp.answer(1,1,3,'GOOD',0)$q$,'42501');
select pg_temp.reject($q$select pg_temp.answer(1,1,1,'INVALID',0)$q$,'22023');
select pg_temp.reject($q$select pg_temp.answer(1,1,1,'GOOD',0,now()+interval '1 hour')$q$,'22023');
select pg_temp.reject($q$select pg_temp.answer(1,1,1,'GOOD',0,'2019-12-01')$q$,'22023');
select pg_temp.reject($q$select pg_temp.answer(1,1,1,'GOOD',1)$q$,'PT409');
select pg_temp.reject('update public.review_history set earned_xp=500','428C9');
select pg_temp.reject('update public.word_progress set mastery_percent=100','42501');
select pg_temp.reject('update public.words set updated_at=now()','42501');
select pg_temp.reject('update public.words set server_revision=1','42501');
select pg_temp.reject('delete from public.words','42501');
set request.jwt.claims='{"is_anonymous":true}';
select pg_temp.reject($q$select pg_temp.answer(1,1,1,'GOOD',0)$q$,'42501');
set request.jwt.claims='{}';
do $$
declare first_result jsonb; result jsonb; rev bigint;
begin
    first_result := pg_temp.answer(1,1,1,'GOOD',0);
    rev := (first_result#>>'{progress,server_revision}')::bigint;
    perform pg_temp.ok((first_result#>>'{history,server_revision}')::bigint=rev+1 and
        first_result#>>'{history,earned_xp}'='10' and first_result#>>'{progress,interval_us}'='259200000000','first review');
    result := pg_temp.answer(2,1,1,'HARD',rev);
    perform pg_temp.ok(result#>>'{progress,interval_us}'='518400000000'
        and result#>>'{history,earned_xp}'='5','doubling');
    for n in 3..12 loop
        result := pg_temp.answer(n,1,1,'EASY',(result#>>'{progress,server_revision}')::bigint);
    end loop;
    perform pg_temp.ok(result#>>'{progress,interval_us}'='31536000000000'
        and result#>>'{progress,mastery_percent}'='100' and result#>>'{history,earned_xp}'='15','caps');
    result := pg_temp.answer(13,1,1,'AGAIN',(result#>>'{progress,server_revision}')::bigint);
    perform pg_temp.ok(result#>>'{progress,interval_us}'='600000000'
        and result#>>'{progress,mastery_percent}'='80' and result#>>'{history,earned_xp}'='0','again');
    perform pg_temp.ok(first_result=pg_temp.answer(1,1,1,'GOOD',0),'immutable replay');
    perform pg_temp.ok((select count(*)=13 and sum(earned_xp)=165 from public.review_history
        where word_id='10000000-0000-0000-0000-000000000001'),'xp once');
end $$;
select pg_temp.reject($q$select pg_temp.answer(1,1,1,'EASY',0)$q$,'PT409');
select pg_temp.reject($q$select pg_temp.answer(1,1,1,'GOOD',1)$q$,'PT409');
select pg_temp.reject($q$select pg_temp.answer(1,1,1,'GOOD',0,'2021-01-02')$q$,'PT409');
update public.words set deleted_at=now() where id='10000000-0000-0000-0000-000000000001';
select pg_temp.reject($q$select pg_temp.answer(14,1,1,'GOOD',0)$q$,'42501');
select pg_temp.ok(pg_temp.answer(1,1,1,'GOOD',0)#>>'{history,earned_xp}'='10','replay after deletion');

set request.jwt.claim.sub='00000000-0000-0000-0000-000000000002';
select pg_temp.ok(not exists(select from public.review_history where id='30000000-0000-0000-0000-000000000001'),'foreign event');
select pg_temp.reject($q$select pg_temp.answer(1,1,1,'GOOD',0)$q$,'42501');
insert into public.words(user_id,id,language,translation_language,text,translation)
values(auth.uid(),'10000000-0000-0000-0000-000000000009','en','kk','B fixture','test');
select pg_temp.reject($q$select pg_temp.answer(1,9,1,'GOOD',0)$q$,'42501');
insert into public.learning_sessions(user_id,id,language,started_at)
values(auth.uid(),'20000000-0000-0000-0000-000000000009','en','2020-01-01Z');
select pg_temp.reject($q$select pg_temp.answer(1,2,9,'GOOD',0)$q$,'42501');
select pg_temp.ok(pg_temp.answer(1,9,9,'HARD',0)#>>'{history,earned_xp}'='5','owner-scoped event id');
reset role;
set request.jwt.claim.sub='00000000-0000-0000-0000-000000000001';
-- Inject a late error after both revision triggers.
create function pg_temp.abort_history() returns trigger language plpgsql as $$
begin raise exception 'fixture' using errcode='P5555'; end $$;
create trigger test_abort after insert on public.review_history for each row execute function pg_temp.abort_history();
select last_revision as old_rev from lexi_private.owner_clock where user_id=auth.uid() \gset
set role authenticated;
select pg_temp.reject($q$select pg_temp.answer(14,2,1,'GOOD',0)$q$,'P5555');
reset role;
drop trigger test_abort on public.review_history;
select pg_temp.ok((select last_revision=:old_rev from lexi_private.owner_clock where user_id=auth.uid())
    and not exists(select from public.word_progress where word_id='10000000-0000-0000-0000-000000000002')
    and not exists(select from public.review_history where id='30000000-0000-0000-0000-000000000014'),'atomic rollback');
-- Both owners now have data in all six tables. Compare whole fixture rows
-- before and after the negative tests, independently of client row counts.
set role authenticated;
set request.jwt.claim.sub='00000000-0000-0000-0000-000000000002';
insert into public.user_profiles(user_id,display_name) values(auth.uid(),'B');
insert into public.user_settings(user_id,zone_id,daily_review_goal) values(auth.uid(),'UTC',15);
reset role;
create function pg_temp.snapshot() returns jsonb language sql security invoker as $$
    select jsonb_agg(x order by x) from (
        select to_jsonb(p) x from public.user_profiles p union all
        select to_jsonb(p) from public.user_settings p union all
        select to_jsonb(p) from public.words p union all
        select to_jsonb(p) from public.word_progress p union all
        select to_jsonb(p) from public.learning_sessions p union all
        select to_jsonb(p) from public.review_history p
    ) rows
$$;
create temp table original as select pg_temp.snapshot() as contents;
set role authenticated;
do $$
declare
    subject uuid;
    other_id uuid;
    a constant uuid := '00000000-0000-0000-0000-000000000001';
    b constant uuid := '00000000-0000-0000-0000-000000000002';
    tbl text;
    own_only boolean;
begin
    foreach subject in array array[a,b] loop
        perform set_config('request.jwt.claim.sub',subject::text,true);
        other_id := case when subject=a then b else a end;
        foreach tbl in array array['user_profiles','user_settings','words','learning_sessions','word_progress','review_history'] loop
            execute format('select count(*)>0 and bool_and(user_id=auth.uid()) from public.%I',tbl) into own_only;
            perform pg_temp.ok(own_only,'own rows only in '||tbl);
            perform pg_temp.reject(format('delete from public.%I',tbl),'42501');
            perform pg_temp.reject(format('update public.%I set user_id=%L',tbl,other_id),'42501');
            perform pg_temp.reject(format('update public.%I set server_revision=1',tbl),'42501');
            perform pg_temp.reject(format('update public.%I set updated_at=now()',tbl),'42501');
        end loop;
        update public.words set text='foreign change' where user_id=other_id;
        perform pg_temp.ok(not found,'no foreign update');
        perform pg_temp.reject(format('insert into public.words(user_id,id,language,translation_language,text,translation)
            values(%L,gen_random_uuid(),''en'',''kk'',''foreign'',''fixture'')',other_id),'42501');
        perform pg_temp.reject('insert into public.review_history default values','42501');
        perform pg_temp.reject('insert into public.word_progress default values','42501');
        perform pg_temp.reject('update public.review_history set earned_xp=default','42501');
        perform pg_temp.reject('select * from lexi_private.owner_clock','42501');
    end loop;
end $$;
reset role;
select pg_temp.ok(contents=pg_temp.snapshot(),'both owners unchanged') from original;
set role anon;
select pg_temp.reject('select pg_temp.snapshot()','42501');
reset role;
select 'PASS two-way control rows on six tables';
select 'PASS review, idempotency, rollback, grants, ownership';
