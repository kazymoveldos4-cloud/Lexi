begin;

create table public.user_profiles (
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    deleted_at timestamptz,
    user_id uuid primary key references auth.users(id) on delete restrict,
    display_name text not null
);
alter table public.user_profiles enable row level security;
revoke all on public.user_profiles from public, anon, authenticated;

create table public.user_settings (
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    deleted_at timestamptz,
    user_id uuid primary key references auth.users(id) on delete restrict,
    zone_id text not null,
    daily_review_goal integer not null,
    reminder_time time(6),
    translation_language text not null default 'kk'
);
alter table public.user_settings enable row level security;
revoke all on public.user_settings from public, anon, authenticated;

create table public.words (
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    deleted_at timestamptz,
    user_id uuid not null references auth.users(id) on delete restrict,
    id uuid not null,
    language text not null,
    translation_language text not null,
    text text not null,
    translation text not null,
    definition text,
    transcription text,
    audio_url text,
    primary key (user_id, id)
);
alter table public.words enable row level security;
revoke all on public.words from public, anon, authenticated;

create table public.learning_sessions (
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    deleted_at timestamptz,
    user_id uuid not null references auth.users(id) on delete restrict,
    id uuid not null,
    language text not null,
    started_at timestamptz not null,
    ended_at timestamptz,
    primary key (user_id, id)
);
alter table public.learning_sessions enable row level security;
revoke all on public.learning_sessions from public, anon, authenticated;

create table public.word_progress (
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    deleted_at timestamptz,
    user_id uuid not null,
    word_id uuid not null,
    correct_count integer not null,
    incorrect_count integer not null,
    mastery_percent integer not null,
    next_review_at timestamptz,
    interval_us bigint,
    primary key (user_id, word_id),
    foreign key (user_id, word_id) references public.words(user_id, id) on delete restrict
);
alter table public.word_progress enable row level security;
revoke all on public.word_progress from public, anon, authenticated;

create table public.review_history (
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    deleted_at timestamptz,
    user_id uuid not null,
    id uuid not null,
    word_id uuid not null,
    session_id uuid not null,
    rating text not null,
    earned_xp integer generated always as (
        case rating when 'AGAIN' then 0 when 'HARD' then 5 when 'GOOD' then 10 when 'EASY' then 15 end
    ) stored not null,
    reviewed_at timestamptz not null,
    primary key (user_id, id),
    foreign key (user_id, word_id) references public.words(user_id, id) on delete restrict,
    foreign key (user_id, session_id) references public.learning_sessions(user_id, id) on delete restrict
);
alter table public.review_history enable row level security;
revoke all on public.review_history from public, anon, authenticated;

commit;
