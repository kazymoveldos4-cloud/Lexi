-- Personal learning preferences. A row exists only after onboarding has been completed,
-- so an unfinished device never has anything to overwrite the account with.
begin;
-- The foreign key briefly locks auth.users. Fail quickly instead of holding up sign-ins.
set local lock_timeout = '5s';

create table public.learning_preferences (
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    deleted_at timestamptz,
    user_id uuid primary key references auth.users(id) on delete restrict,
    mascot text not null,
    theme text not null,
    study_language text not null,
    level text not null,
    goals text[] not null,
    interests text[] not null default '{}',
    daily_minutes integer not null,
    server_revision bigint not null check (server_revision > 0),
    constraint learning_preferences_dates check (
        isfinite(created_at) and isfinite(updated_at) and updated_at >= created_at
        and (deleted_at is null or deleted_at between created_at and updated_at)
    ),
    check (mascot in ('Ocean','Bloom','Mint','Sunny','Luna')),
    check (theme in ('Light','Dark','System')),
    check (study_language in ('en','es','de','fr','tr','ko')),
    check (level in ('A1','A2','B1','B2','C1','C2','Unknown')),
    check (daily_minutes in (5,10,15,20,30)),
    check (cardinality(goals) between 1 and 7 and array_position(goals, null) is null
        and goals <@ array['Study','Work','Travel','Move','Exam','Conversation','Growth']),
    check (cardinality(interests) <= 12 and array_position(interests, null) is null
        and interests <@ array['Tech','Business','Science','Education','Movies','Music',
            'Sport','Travel','Culture','Games','Life','Food'])
);
alter table public.learning_preferences enable row level security;
revoke all on public.learning_preferences from public, anon, authenticated;
create unique index learning_preferences_changes on public.learning_preferences (user_id, server_revision);
create trigger stamp_row before insert or update on public.learning_preferences
    for each row execute function lexi_private.stamp();

create policy read_own on public.learning_preferences for select to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant select on public.learning_preferences to authenticated;
create policy insert_own on public.learning_preferences for insert to authenticated
    with check (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false) and deleted_at is null);
grant insert (user_id, mascot, theme, study_language, level, goals, interests, daily_minutes)
    on public.learning_preferences to authenticated;
create policy update_own on public.learning_preferences for update to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false) and deleted_at is null)
    with check (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant update (mascot, theme, study_language, level, goals, interests, daily_minutes)
    on public.learning_preferences to authenticated;

commit;
