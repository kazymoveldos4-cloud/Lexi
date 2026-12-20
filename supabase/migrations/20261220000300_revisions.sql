begin;

create schema lexi_private;
revoke all on schema lexi_private from public, anon, authenticated;
create table lexi_private.owner_clock (
    user_id uuid primary key references auth.users(id) on delete restrict,
    last_revision bigint not null check (last_revision > 0)
);
alter table lexi_private.owner_clock enable row level security;
revoke all on lexi_private.owner_clock from public, anon, authenticated;

-- Only this trigger owner can update the private counter. The row lock lasts until commit.
create function lexi_private.stamp() returns trigger
language plpgsql security definer set search_path = ''
as $$
declare
    stamp_time timestamptz;
begin
    if auth.uid() is null or auth.uid() <> new.user_id
       or coalesce((auth.jwt()->>'is_anonymous')::boolean, false) then
        raise insufficient_privilege;
    end if;
    if tg_op = 'UPDATE' then
        if old.user_id <> new.user_id or old.deleted_at is not null then
            raise insufficient_privilege;
        end if;
        new.created_at := old.created_at;
    end if;
    if tg_table_name = 'user_settings' then
        if not exists (select 1 from pg_catalog.pg_timezone_names where name = new.zone_id) then
            raise check_violation using message = 'Invalid time zone';
        end if;
    end if;
    insert into lexi_private.owner_clock as c (user_id, last_revision)
        values (new.user_id, 1)
        on conflict (user_id) do update set last_revision = c.last_revision + 1
        returning last_revision into new.server_revision;
    stamp_time := clock_timestamp();
    if tg_op = 'INSERT' then
        new.created_at := stamp_time;
    else
        stamp_time := greatest(stamp_time, old.updated_at);
    end if;
    new.updated_at := stamp_time;
    if new.deleted_at is not null then
        new.deleted_at := stamp_time;
    end if;
    return new;
end;
$$;
revoke all on function lexi_private.stamp() from public, anon, authenticated;

alter table public.user_profiles add column server_revision bigint not null check (server_revision > 0);
create unique index user_profiles_changes on public.user_profiles (user_id, server_revision);
create trigger stamp_row before insert or update on public.user_profiles
    for each row execute function lexi_private.stamp();

alter table public.user_settings add column server_revision bigint not null check (server_revision > 0);
create unique index user_settings_changes on public.user_settings (user_id, server_revision);
create trigger stamp_row before insert or update on public.user_settings
    for each row execute function lexi_private.stamp();

alter table public.words add column server_revision bigint not null check (server_revision > 0);
create unique index words_changes on public.words (user_id, server_revision);
create trigger stamp_row before insert or update on public.words
    for each row execute function lexi_private.stamp();

alter table public.learning_sessions add column server_revision bigint not null check (server_revision > 0);
create unique index learning_sessions_changes on public.learning_sessions (user_id, server_revision);
create trigger stamp_row before insert or update on public.learning_sessions
    for each row execute function lexi_private.stamp();

alter table public.word_progress add column server_revision bigint not null check (server_revision > 0);
create unique index word_progress_changes on public.word_progress (user_id, server_revision);
create trigger stamp_row before insert or update on public.word_progress
    for each row execute function lexi_private.stamp();

alter table public.review_history add column server_revision bigint not null check (server_revision > 0);
create unique index review_history_changes on public.review_history (user_id, server_revision);
create trigger stamp_row before insert or update on public.review_history
    for each row execute function lexi_private.stamp();

commit;
