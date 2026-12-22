-- Dashboard, read-only. No rows from user tables or JWTs.
select r.rolname, r.rolcanlogin, r.rolbypassrls,
       has_schema_privilege(r.oid,'public','USAGE') as public_usage,
       has_schema_privilege(r.oid,'auth','USAGE') as auth_usage,
       has_function_privilege(r.oid,'auth.uid()','EXECUTE') as uid_exec,
       has_function_privilege(r.oid,'auth.jwt()','EXECUTE') as jwt_exec,
       has_table_privilege(r.oid,'public.learning_sessions','SELECT') as sessions_read,
       has_table_privilege(r.oid,'public.review_history','SELECT') as history_read,
       has_column_privilege(r.oid,'public.learning_sessions','ended_at','UPDATE') as close_session,
       has_schema_privilege(r.oid,'lexi_private','USAGE') as private_usage,
       has_table_privilege(r.oid,'lexi_private.owner_clock','SELECT') as clock_read,
       has_column_privilege(r.oid,'lexi_private.owner_clock','last_revision','UPDATE') as clock_lock,
       has_column_privilege(r.oid,'public.words','id','UPDATE') as word_lock,
       has_column_privilege(r.oid,'public.learning_sessions','id','UPDATE') as session_lock,
       has_table_privilege(r.oid,'public.word_progress','SELECT') as progress_read,
       has_column_privilege(r.oid,'public.word_progress','interval_us','INSERT') as progress_insert,
       has_column_privilege(r.oid,'public.review_history','progress_receipt','INSERT') as history_insert,
       (select array_agg(policyname order by policyname) from pg_policies
        where schemaname in ('public','lexi_private') and r.rolname=any(roles)) as policies
from pg_roles r where r.rolname in ('lexi_session_writer','lexi_review_writer')
order by r.rolname;
