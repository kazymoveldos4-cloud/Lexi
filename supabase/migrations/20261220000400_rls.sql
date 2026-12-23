begin;

create policy read_own on public.user_profiles for select to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant select on public.user_profiles to authenticated;
create policy insert_own on public.user_profiles for insert to authenticated
    with check (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false) and deleted_at is null);
grant insert (user_id, display_name) on public.user_profiles to authenticated;
create policy update_own on public.user_profiles for update to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false) and deleted_at is null)
    with check (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant update (display_name) on public.user_profiles to authenticated;

create policy read_own on public.user_settings for select to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant select on public.user_settings to authenticated;
create policy insert_own on public.user_settings for insert to authenticated
    with check (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false) and deleted_at is null);
grant insert (user_id, zone_id, daily_review_goal, reminder_time, translation_language) on public.user_settings to authenticated;
create policy update_own on public.user_settings for update to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false) and deleted_at is null)
    with check (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant update (zone_id, daily_review_goal, reminder_time, translation_language) on public.user_settings to authenticated;

create policy read_own on public.words for select to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant select on public.words to authenticated;
create policy insert_own on public.words for insert to authenticated
    with check (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false) and deleted_at is null);
grant insert (user_id, id, language, translation_language, text, translation, definition, transcription, audio_url) on public.words to authenticated;
create policy update_own on public.words for update to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false) and deleted_at is null)
    with check (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant update (text, translation, definition, transcription, audio_url, deleted_at) on public.words to authenticated;

create policy read_own on public.learning_sessions for select to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant select on public.learning_sessions to authenticated;
create policy insert_own on public.learning_sessions for insert to authenticated
    with check (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false) and deleted_at is null);
grant insert (user_id, id, language, started_at) on public.learning_sessions to authenticated;

create policy read_own on public.word_progress for select to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant select on public.word_progress to authenticated;

create policy read_own on public.review_history for select to authenticated
    using (user_id = (select auth.uid()) and not coalesce(((select auth.jwt())->>'is_anonymous')::boolean, false));
grant select on public.review_history to authenticated;

commit;
