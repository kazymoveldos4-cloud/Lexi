-- New tables and sequences in public start without client rights. Each migration then grants only what it needs.
-- Existing tables, policies and functions are not affected.
begin;
alter default privileges in schema public revoke all on tables from anon, authenticated;
alter default privileges in schema public revoke all on sequences from anon, authenticated;
alter default privileges in schema public revoke execute on functions from anon, authenticated;
-- PostgreSQL itself still grants EXECUTE on a new function to PUBLIC.
-- Every migration with a function must revoke it, supabase/checks/rls_audit.sql finds omissions.
commit;
