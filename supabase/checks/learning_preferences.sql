-- Dashboard, read-only. Metadata only, no user rows.
-- Before the migration: table_state is absent and the last four columns are true.
-- After it: table_state is public and every other column is true.
with t as (select to_regclass('public.learning_preferences') as id,
                  to_regclass('lexi_private.learning_preferences') as hidden)
select case when id is not null then 'public' when hidden is not null then 'rolled back' else 'absent' end as table_state,
    (select relrowsecurity from pg_class where oid = id) as rls,
    (select count(*) = 3 from pg_policies where schemaname = 'public' and tablename = 'learning_preferences') as policies,
    (select count(*) = 1 from pg_trigger where tgrelid = id and tgname = 'stamp_row' and tgenabled = 'O') as revision_trigger,
    (select count(*) = 1 from pg_constraint where conrelid = id and contype = 'f' and confrelid = 'auth.users'::regclass) as owner_key,
    (select count(*) = 2 from pg_index where indrelid = id and indisunique and indisvalid) as indexes,
    not has_table_privilege('anon', id, 'select,insert,update,delete') as anon_closed,
    has_table_privilege('authenticated', id, 'select')
        and not has_table_privilege('authenticated', id, 'insert,update,delete,truncate')
        and has_column_privilege('authenticated', id, 'mascot', 'update')
        and not has_column_privilege('authenticated', id, 'user_id', 'update')
        and not has_column_privilege('authenticated', id, 'server_revision', 'insert,update') as client_grants,
    to_regprocedure('lexi_private.stamp()') is not null as stamp_ready,
    to_regclass('lexi_private.owner_clock') is not null as clock_ready,
    has_table_privilege(current_user, 'auth.users', 'references') as can_reference_users,
    has_schema_privilege(current_user, 'lexi_private', 'usage,create') as can_use_private
from t;
