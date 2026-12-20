begin;

alter table public.user_profiles add constraint user_profiles_dates check (
    isfinite(created_at) and isfinite(updated_at) and updated_at >= created_at
    and (deleted_at is null or deleted_at between created_at and updated_at)
);
alter table public.user_settings add constraint user_settings_dates check (
    isfinite(created_at) and isfinite(updated_at) and updated_at >= created_at
    and (deleted_at is null or deleted_at between created_at and updated_at)
);
alter table public.words add constraint words_dates check (
    isfinite(created_at) and isfinite(updated_at) and updated_at >= created_at
    and (deleted_at is null or deleted_at between created_at and updated_at)
);
alter table public.learning_sessions add constraint learning_sessions_dates check (
    isfinite(created_at) and isfinite(updated_at) and updated_at >= created_at
    and (deleted_at is null or deleted_at between created_at and updated_at)
);
alter table public.word_progress add constraint word_progress_dates check (
    isfinite(created_at) and isfinite(updated_at) and updated_at >= created_at
    and (deleted_at is null or deleted_at between created_at and updated_at)
);
alter table public.review_history add constraint review_history_dates check (
    isfinite(created_at) and isfinite(updated_at) and updated_at >= created_at
    and (deleted_at is null or deleted_at between created_at and updated_at)
);

alter table public.user_profiles add check (display_name ~ '[^[:space:]]');
alter table public.user_settings
    add check (daily_review_goal > 0),
    add check (zone_id ~ '[^[:space:]]'),
    add check (reminder_time < time '24:00'),
    add check (translation_language in ('en','es','de','fr','tr','ko','kk'));

alter table public.words
    add check (language in ('en','es','de','fr','tr','ko')),
    add check (translation_language in ('en','es','de','fr','tr','ko','kk') and language <> translation_language),
    add check (text ~ '[^[:space:]]' and translation ~ '[^[:space:]]'),
    add check (definition ~ '[^[:space:]]' and transcription ~ '[^[:space:]]'),
    add check (audio_url ~* '^https://[a-z0-9.-]+(:[0-9]+)?(/[^[:space:]]*)?$');

-- The server derives the keys. Deleted rows release their active pair.
create unique index words_active_pair on public.words (
    user_id, language, translation_language,
    lower(regexp_replace(text, '^[[:space:]]+|[[:space:]]+$', '', 'g')),
    lower(regexp_replace(translation, '^[[:space:]]+|[[:space:]]+$', '', 'g'))
) where deleted_at is null;

alter table public.learning_sessions
    add check (language in ('en','es','de','fr','tr','ko')),
    add check (isfinite(started_at) and (ended_at is null or (isfinite(ended_at) and ended_at >= started_at)));

alter table public.word_progress
    add check (correct_count >= 0 and incorrect_count >= 0),
    add check (mastery_percent between 0 and 100 and (correct_count > 0 or mastery_percent = 0)),
    add check (isfinite(next_review_at)),
    add check (interval_us is null or (interval_us > 0 and next_review_at is not null));

alter table public.review_history
    add check (rating in ('AGAIN','HARD','GOOD','EASY')),
    add check (earned_xp >= 0 and isfinite(reviewed_at));

create index progress_due on public.word_progress (user_id, next_review_at, word_id) where deleted_at is null;
create index sessions_by_start on public.learning_sessions (user_id, started_at, id) where deleted_at is null;
create index history_per_session on public.review_history (user_id, session_id, reviewed_at, id);
create index history_per_word on public.review_history (user_id, word_id, reviewed_at, id);
create index history_period on public.review_history (user_id, reviewed_at, id) where deleted_at is null;

commit;
