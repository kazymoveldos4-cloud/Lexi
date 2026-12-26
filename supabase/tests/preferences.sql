create function pg_temp.check_ok(ok boolean, label text) returns void
language plpgsql as $$
begin
    if ok is not true then raise exception 'Failed: %', label; end if;
end $$;
create function pg_temp.denied(stmt text, expected text) returns void
language plpgsql security invoker as $$
declare
    state text := 'none';
begin
    begin
        execute stmt;
    exception when others then
        state := sqlstate;
    end;
    if state <> expected then raise exception 'Expected %, got % for %', expected, state, stmt; end if;
end $$;

select pg_temp.check_ok(relrowsecurity
    and not has_table_privilege('anon',oid,'select,insert,update,delete,truncate')
    and not has_table_privilege('authenticated',oid,'delete,truncate,insert,update')
    and not has_column_privilege('authenticated',oid,'server_revision','insert,update')
    and not has_column_privilege('authenticated',oid,'user_id','update'), 'preference grants')
from pg_class where oid='public.learning_preferences'::regclass;

set role anon;
select pg_temp.denied('select * from public.learning_preferences','42501');
reset role;
set role authenticated;
set request.jwt.claim.sub = '00000000-0000-0000-0000-000000000001';
insert into public.learning_preferences(user_id,mascot,theme,study_language,level,goals,interests,daily_minutes)
    values (auth.uid(),'Luna','Dark','ko','A1',array['Work','Travel'],array['Music'],15);
select pg_temp.check_ok(count(*)=1 and bool_and(server_revision > 0),'own row') from public.learning_preferences;
select pg_temp.denied($q$insert into public.learning_preferences(user_id,mascot,theme,study_language,level,goals,interests,daily_minutes)
    values ('00000000-0000-0000-0000-000000000002','Luna','Dark','ko','A1',array['Work'],'{}',15)$q$,'42501');
select pg_temp.denied('update public.learning_preferences set server_revision=99','42501');
select pg_temp.denied('delete from public.learning_preferences','42501');
select pg_temp.denied($q$update public.learning_preferences set mascot='Other'$q$,'23514');
select pg_temp.denied($q$update public.learning_preferences set study_language='kk'$q$,'23514');
select pg_temp.denied($q$update public.learning_preferences set goals='{}'$q$,'23514');
select pg_temp.denied($q$update public.learning_preferences set goals=array['Work',null]$q$,'23514');
select pg_temp.denied('update public.learning_preferences set daily_minutes=7','23514');
do $$
declare
    before bigint := (select server_revision from public.learning_preferences);
    changed integer;
begin
    update public.learning_preferences set theme='Light' where server_revision=before;
    get diagnostics changed = row_count;
    if changed <> 1 or (select server_revision from public.learning_preferences) <= before then
        raise exception 'Failed: revision advance';
    end if;
    update public.learning_preferences set theme='Dark' where server_revision=before;
    get diagnostics changed = row_count;
    if changed <> 0 then raise exception 'Failed: stale revision'; end if;
end $$;
set request.jwt.claim.sub = '00000000-0000-0000-0000-000000000002';
select pg_temp.check_ok(count(*)=0,'foreign row hidden') from public.learning_preferences;
reset role;
select 'PASS learning preferences';

create table public.privilege_probe (id integer);
select pg_temp.check_ok(not has_table_privilege('anon','public.privilege_probe','select,insert,update,delete')
    and not has_table_privilege('authenticated','public.privilege_probe','select,insert,update,delete'), 'default privileges');
drop table public.privilege_probe;
select 'PASS default privileges';
