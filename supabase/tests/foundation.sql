-- Local cluster only. Fixture users exist solely for this test run.
create function pg_temp.check_ok(ok boolean, label text) returns void
language plpgsql as $$
begin
    if ok is not true then raise exception 'Failed: %', label; end if;
end $$;
create function pg_temp.denied(stmt text, expected text) returns void
language plpgsql security invoker as $$
begin
    execute stmt;
    raise exception 'Unexpected success: %', stmt;
exception when others then
    if sqlstate <> expected then raise; end if;
end $$;

insert into auth.users values ('00000000-0000-0000-0000-000000000001'), ('00000000-0000-0000-0000-000000000002');
select pg_temp.check_ok(count(*) = 6 and bool_and(relrowsecurity), 'RLS')
from pg_class where relnamespace = 'public'::regnamespace and relkind = 'r';
select pg_temp.check_ok(count(*) = 6 and count(*) filter (where contype = 'p') = 6, 'primary keys')
from pg_constraint where connamespace = 'public'::regnamespace and contype = 'p';
select pg_temp.check_ok(count(*) = 7 and count(*) filter (where cardinality(conkey)=2) = 3, 'owner foreign keys')
from pg_constraint where connamespace = 'public'::regnamespace and contype='f';
select pg_temp.check_ok(not has_schema_privilege('authenticated','lexi_private','usage')
    and not has_function_privilege('authenticated','lexi_private.stamp()','execute'), 'private clock');
select pg_temp.check_ok(bool_and(
    not has_table_privilege('anon',oid,'select,insert,update,delete,truncate')
    and not has_table_privilege('authenticated',oid,'delete,truncate,insert,update')
    and not has_column_privilege('authenticated',oid,'server_revision','insert,update')
    and not has_column_privilege('authenticated',oid,'updated_at','insert,update')
    and not has_column_privilege('authenticated',oid,'user_id','update')
), 'grants') from pg_class where relnamespace='public'::regnamespace and relkind='r';

set role anon;
select pg_temp.denied('select * from public.words','42501');
reset role;
set role authenticated;
set request.jwt.claim.sub = '00000000-0000-0000-0000-000000000001';
insert into public.user_profiles(user_id,display_name) values (auth.uid(),'A');
insert into public.user_settings(user_id,zone_id,daily_review_goal) values (auth.uid(),'Asia/Almaty',10);
insert into public.words(user_id,id,language,translation_language,text,translation)
    values (auth.uid(),'00000000-0000-0000-0000-000000000003','en','kk','Water','су');
insert into public.learning_sessions(user_id,id,language,started_at) values (auth.uid(),'00000000-0000-0000-0000-000000000005','en','2026-01-01');
select pg_temp.denied($q$insert into public.user_profiles(user_id,display_name) values ('00000000-0000-0000-0000-000000000002','B')$q$,'42501');
select pg_temp.denied('update public.words set server_revision=22','42501');
select pg_temp.denied('update public.words set created_at=now()','42501');
select pg_temp.denied('update public.words set user_id=null','42501');
select pg_temp.denied('delete from public.words','42501');
select pg_temp.denied('insert into public.review_history default values','42501');
select pg_temp.denied('update public.review_history set earned_xp=default','42501');
select pg_temp.denied('insert into public.word_progress default values','42501');
select pg_temp.denied('update public.word_progress set correct_count=1','42501');
select pg_temp.denied('update public.user_settings set daily_review_goal=-1','23514');
select pg_temp.denied($q$update public.user_settings set zone_id='Invalid/Zone'$q$,'23514');
select pg_temp.denied($q$update public.user_profiles set display_name='  '$q$,'23514');
select pg_temp.denied($q$insert into public.words(user_id,id,language,translation_language,text,translation)
    values (auth.uid(),'00000000-0000-0000-0000-000000000004','en','kk',' water ','су')$q$,'23505');
select pg_temp.denied($q$insert into public.words(user_id,id,language,translation_language,text,translation)
    values (auth.uid(),'00000000-0000-0000-0000-000000000004','xx','kk','test','тест')$q$,'23514');
set request.jwt.claims = '{"is_anonymous":true}';
select pg_temp.check_ok(count(*)=0,'anonymous JWT') from public.words;
set request.jwt.claims = '{}';
set request.jwt.claim.sub = '00000000-0000-0000-0000-000000000002';
select pg_temp.check_ok(count(*)=0,'profile isolation') from public.user_profiles;
select pg_temp.check_ok(count(*)=0,'settings isolation') from public.user_settings;
select pg_temp.check_ok(count(*)=0,'session isolation') from public.learning_sessions;
select pg_temp.check_ok(count(*)=0,'owner B cannot read A') from public.words;
update public.words set text='tamper';
insert into public.words(user_id,id,language,translation_language,text,translation)
    values (auth.uid(),'00000000-0000-0000-0000-000000000004','en','kk','Water','су');
select pg_temp.check_ok(server_revision=1,'independent owner clock') from public.words;
reset role;

-- Trusted fixture writer simulates a future RPC, never an authenticated client grant.
select pg_temp.denied($q$insert into public.word_progress(user_id,word_id,correct_count,incorrect_count,mastery_percent)
    values (auth.uid(),'00000000-0000-0000-0000-000000000003',1,0,10)$q$,'23503');
select pg_temp.denied($q$insert into public.review_history(user_id,id,word_id,session_id,rating,reviewed_at)
    values (auth.uid(),'00000000-0000-0000-0000-000000000006','00000000-0000-0000-0000-000000000004','00000000-0000-0000-0000-000000000005','GOOD',now())$q$,'23503');
set request.jwt.claim.sub = '00000000-0000-0000-0000-000000000001';
select pg_temp.check_ok(text='Water' and server_revision=3,'foreign update blocked') from public.words where user_id=auth.uid();
select pg_temp.denied($q$insert into public.words(user_id,id,language,translation_language,text,translation)
    values (auth.uid(),'00000000-0000-0000-0000-000000000012','en','kk','WATER',' СУ ')$q$,'23505');
select pg_temp.denied($q$update public.learning_sessions set ended_at='2025-01-01' where user_id=auth.uid()$q$,'23514');
select pg_temp.denied($q$insert into public.word_progress(user_id,word_id,correct_count,incorrect_count,mastery_percent)
    values (auth.uid(),'00000000-0000-0000-0000-000000000003',-1,0,0)$q$,'23514');
select pg_temp.denied($q$insert into public.word_progress(user_id,word_id,correct_count,incorrect_count,mastery_percent)
    values (auth.uid(),'00000000-0000-0000-0000-000000000003',1,0,101)$q$,'23514');
insert into public.word_progress(user_id,word_id,correct_count,incorrect_count,mastery_percent)
    values (auth.uid(),'00000000-0000-0000-0000-000000000003',1,0,10);
insert into public.review_history(user_id,id,word_id,session_id,rating,reviewed_at)
    select auth.uid(),event_id,'00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000005',rating,now()
    from (values ('00000000-0000-0000-0000-000000000006'::uuid,'GOOD'),('00000000-0000-0000-0000-000000000007','HARD'),('00000000-0000-0000-0000-000000000008','EASY'),('00000000-0000-0000-0000-000000000009','AGAIN')) as events(event_id,rating);
select pg_temp.denied($q$insert into public.review_history(user_id,id,word_id,session_id,rating,reviewed_at)
    values (auth.uid(),'00000000-0000-0000-0000-000000000006','00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000005','GOOD',now())$q$,'23505');
select pg_temp.denied('update public.review_history set earned_xp=-1','428C9');
select pg_temp.check_ok(array_agg(earned_xp order by id)=array[10,5,15,0],'award table') from public.review_history;
set role authenticated;
update public.words set deleted_at=now() where id='00000000-0000-0000-0000-000000000003';
update public.words set deleted_at=null where id='00000000-0000-0000-0000-000000000003';
select pg_temp.check_ok(deleted_at is not null and server_revision=10,'tombstone and rollback-safe revision')
    from public.words where id='00000000-0000-0000-0000-000000000003';
insert into public.words(user_id,id,language,translation_language,text,translation)
    values (auth.uid(),'00000000-0000-0000-0000-000000000010','en','kk','water','су');
select pg_temp.check_ok(count(*)=4 and sum(earned_xp)=30,'XP survives deletion') from public.review_history;
set request.jwt.claim.sub = '00000000-0000-0000-0000-000000000002';
select pg_temp.check_ok(count(*)=0,'history isolation') from public.review_history;
select pg_temp.check_ok(count(*)=0,'progress isolation') from public.word_progress;
reset role;
select 'PASS constraints, grants, RLS, owner isolation, XP, tombstones, revisions';
