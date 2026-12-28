-- Dashboard, read-only. Metadata only, no user rows. Every "problem" list must be empty.
select 'tables without RLS' as problem, array_agg(c.relname::text) as found
from pg_class c join pg_namespace n on n.oid = c.relnamespace
where n.nspname in ('public','lexi_private') and c.relkind in ('r','p') and not c.relrowsecurity
union all
select 'anon can use tables', array_agg(c.relname::text)
from pg_class c join pg_namespace n on n.oid = c.relnamespace
where n.nspname in ('public','lexi_private') and c.relkind in ('r','p','v','m')
  and has_table_privilege('anon', c.oid, 'select,insert,update,delete,truncate')
union all
select 'clients can delete or truncate', array_agg(c.relname::text)
from pg_class c join pg_namespace n on n.oid = c.relnamespace
where n.nspname in ('public','lexi_private') and c.relkind in ('r','p')
  and has_table_privilege('authenticated', c.oid, 'delete,truncate')
union all
select 'clients can write server columns', array_agg(distinct c.relname::text)
from pg_class c join pg_namespace n on n.oid = c.relnamespace
join pg_attribute a on a.attrelid = c.oid and a.attnum > 0 and not a.attisdropped
where n.nspname = 'public' and c.relkind = 'r' and (
    (a.attname in ('server_revision','created_at','updated_at','earned_xp')
        and has_column_privilege('authenticated', c.oid, a.attnum, 'insert,update'))
    or (a.attname = 'user_id' and has_column_privilege('authenticated', c.oid, a.attnum, 'update')))
union all
select 'policies not bound to auth.uid()', array_agg(tablename || '.' || policyname)
from pg_policies where schemaname = 'public' and 'authenticated' = any(roles)
  and coalesce(qual, '') || coalesce(with_check, '') not like '%auth.uid()%'
union all
select 'anon can execute functions', array_agg(p.proname::text)
from pg_proc p join pg_namespace n on n.oid = p.pronamespace
where n.nspname in ('public','lexi_private') and has_function_privilege('anon', p.oid, 'execute')
union all
select 'definer functions with open search_path', array_agg(p.proname::text)
from pg_proc p join pg_namespace n on n.oid = p.pronamespace
where n.nspname in ('public','lexi_private') and p.prosecdef
  and not coalesce(array_to_string(p.proconfig, ','), '') like '%search_path=%';
