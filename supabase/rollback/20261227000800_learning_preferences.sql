-- Rollback of 20261227000800. Run manually, never as a regular migration. Deletes no data.
-- The private schema is not exposed, so the application behaves as before the migration:
-- preferences stay on the device and everything else keeps synchronizing.
-- Undo: alter table lexi_private.learning_preferences set schema public;
begin;
set local lock_timeout = '5s';
alter table public.learning_preferences set schema lexi_private;
commit;
notify pgrst, 'reload schema';
