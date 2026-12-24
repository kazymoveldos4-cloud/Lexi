package kz.lexi.app.navigation

import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.core.presentation.*
import kz.lexi.domain.*
import kz.lexi.domain.repository.*
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.test.*
import kz.lexi.feature.search.*
import kz.lexi.feature.learning.*
import kz.lexi.feature.dictionary.*
import kz.lexi.feature.profile.*
import kz.lexi.feature.statistics.*
import org.junit.*
import org.junit.Assert.*

private class TestStore(val owner: UUID, val now: Instant) : WordRepository, DictionaryRepository,
    LearningRepository, StatisticsRepository, SettingsRepository, UserRepository {
    val en = Language.ENGLISH
    val meta = RecordMeta(now, now)
    val card = Word(UUID.randomUUID(), owner, en, "water", "су", meta)
    val cards = MutableStateFlow(listOf(card))
    val study = MutableStateFlow<Language?>(null)
    override fun studyLanguage(userId: UUID) = study
    override suspend fun updateStudyLanguage(userId: UUID, language: Language) =
        AppResult.Success(study.update { language })
    val prefs = MutableStateFlow(UserSettings(owner, ZoneId.of("UTC"), 5, null, meta))
    val person = MutableStateFlow(UserProfile(owner, "Аян", meta))
    val xp = MutableStateFlow(0L)
    val events = mutableListOf<ReviewHistory>()
    val attempts = mutableListOf<UUID>()
    var lesson: LearningSession? = null
    var progress: WordProgress? = null
    var failure: AppError? = null
    var calls = 0
    var cancelled = false
    var finishes = 0
    var gate: CompletableDeferred<Unit>? = null
    val waiting = mutableSetOf<String>()
    private suspend fun pause(operation: String) {
        gate?.let {
            waiting += operation
            it.await()
        }
    }
    var profileError: AppError? = null
    var writeError: AppError? = null
    var duplicate = false
    val entry = DictionaryEntry("water", en, Language.KAZAKH, "су", null, null, null)

    override suspend fun lookup(query: String, language: Language, target: Language): AppResult<List<DictionaryEntry>> {
        calls++
        if (query == "old") {
            try { awaitCancellation() } finally { cancelled = true }
        }
        if (query == "none") return AppResult.Success(emptyList())
        return failure?.let { AppResult.Failure(it) } ?: AppResult.Success(listOf(entry.copy(text = query, language = language, target = target)))
    }

    override fun observeWords(userId: UUID, language: Language?, query: String) =
        cards.map { list -> list.filter { it.text.contains(query) || it.translation.contains(query) } }
    override suspend fun word(userId: UUID, wordId: UUID): AppResult<Word> =
        cards.value.find { it.id == wordId }?.let { AppResult.Success(it) } ?: AppResult.Failure(NoResult)
    override suspend fun save(userId: UUID, word: Word): AppResult<SaveOutcome> {
        pause("word")
        writeError?.let { return AppResult.Failure(it) }
        if (duplicate) return AppResult.Success(SaveOutcome.DUPLICATE)
        val update = cards.value.any { it.id == word.id }
        cards.value = cards.value.filterNot { it.id == word.id } + word
        return AppResult.Success(if (update) SaveOutcome.UPDATED else SaveOutcome.INSERTED)
    }
    override suspend fun softDelete(userId: UUID, wordId: UUID, at: Instant): AppResult<Unit> {
        cards.value = cards.value.filterNot { it.id == wordId }
        return AppResult.Success(Unit)
    }
    override suspend fun newWords(userId: UUID, language: Language) = AppResult.Success(cards.value)
    override suspend fun due(userId: UUID, language: Language, at: Instant) = AppResult.Success(cards.value)
    override suspend fun active(userId: UUID) = AppResult.Success(lesson?.takeIf { it.endedAt == null })
    override suspend fun completed(userId: UUID, language: Language?) =
        AppResult.Success(listOfNotNull(lesson?.takeIf { it.endedAt != null }))
    override suspend fun progress(userId: UUID, wordId: UUID) = AppResult.Success(progress?.takeIf { it.wordId == wordId })
    override suspend fun start(session: LearningSession) = AppResult.Success(session.also { lesson = it })
    override suspend fun session(userId: UUID, sessionId: UUID) = AppResult.Success(checkNotNull(lesson))
    override suspend fun finish(userId: UUID, sessionId: UUID, at: Instant): AppResult<LearningSession> {
        finishes++
        return AppResult.Success(checkNotNull(lesson).copy(endedAt = at).also { lesson = it })
    }
    override suspend fun history(userId: UUID, sessionId: UUID) = AppResult.Success(events.toList())
    override suspend fun event(userId: UUID, eventId: UUID) = AppResult.Success(events.find { it.id == eventId })
    override suspend fun commitReview(write: ReviewWrite): AppResult<ReviewHistory> {
        attempts.add(write.history.id)
        delay(10)
        failure?.let { return AppResult.Failure(it) }
        events.add(write.history)
        progress = write.updated
        xp.value = events.sumOf { it.earnedXp.toLong() }
        return AppResult.Success(write.history)
    }

    override fun vocabulary(userId: UUID, at: Instant, language: Language?) =
        cards.map { VocabularyStats(it.size.toLong(), 0, 0, it.size.toLong(), 0.0) }
    override fun sessionXp(userId: UUID, sessionId: UUID) = xp
    override fun totalXp(userId: UUID) = flow {
        pause("stats")
        emitAll(xp)
    }
    override fun goal(userId: UUID, day: LocalDate, zone: ZoneId) = error("unused")
    override fun streak(userId: UUID, day: LocalDate, zone: ZoneId) = daily(userId, day, zone).map { it.streakDays }
    override fun daily(userId: UUID, day: LocalDate, zone: ZoneId) =
        xp.map { DailyStats(userId, day, zone, if (it == 0L) 0 else 1, it, if (it == 0L) 0 else 1) }
    override suspend fun period(userId: UUID, from: LocalDate, through: LocalDate, zone: ZoneId) =
        AppResult.Success((0L..6L).map { daily(userId, from.plusDays(it), zone).first() })

    override suspend fun activeUser() = AppResult.Success(User(owner, meta))
    override fun observeProfile(userId: UUID) = person.map { value -> profileError?.let { AppResult.Failure(it) } ?: AppResult.Success(value) }
    override suspend fun profile(userId: UUID) = AppResult.Success(person.value)
    override suspend fun updateProfile(userId: UUID, displayName: String): AppResult<UserProfile> {
        pause("profile")
        writeError?.let { return AppResult.Failure(it) }
        return AppResult.Success(person.value.copy(displayName = displayName).also { person.value = it })
    }
    override fun observe(userId: UUID) = prefs
    override fun observeResult(userId: UUID) = prefs.map { AppResult.Success(it) }
    override suspend fun settings(userId: UUID) = AppResult.Success(prefs.value)
    override suspend fun updateZone(userId: UUID, zoneId: ZoneId) =
        AppResult.Success(prefs.update { it.copy(zoneId = zoneId) })
    override suspend fun updateGoal(userId: UUID, reviews: Int) =
        AppResult.Success(prefs.update { it.copy(dailyReviewGoal = reviews) })
    override suspend fun updateReminder(userId: UUID, time: LocalTime?) =
        AppResult.Success(prefs.update { it.copy(reminderTime = time) })
    override suspend fun updateTranslationLanguage(userId: UUID, language: Language) =
        AppResult.Success(prefs.update { it.copy(translationLanguage = language) })
    override suspend fun fetchRemoteProgress(userId: UUID, wordId: UUID) = error("unexpected network")
    override suspend fun fetchRemoteSession(userId: UUID, sessionId: UUID) = error("unexpected network")
    override suspend fun fetchRemoteEvent(userId: UUID, eventId: UUID) = error("unexpected network")
    override suspend fun fetchRemoteSettings(userId: UUID) = error("unexpected network")
    override suspend fun fetchRemoteProfile(userId: UUID) = error("unexpected network")
    override suspend fun fetchRemoteWord(userId: UUID, wordId: UUID) = error("unexpected network")
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProtectedViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val account = AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID())
    private val source = MutableStateFlow<AuthState>(account)
    private val session = ScreenSession(account, source)
    private var now = Instant.parse("2026-12-23T23:59:30Z")
    private val clock = ClockProvider { now }
    private val db = TestStore(account.owner, now)
    private fun flush() = dispatcher.scheduler.runCurrent()
    private fun tick(ms: Long) { dispatcher.scheduler.advanceTimeBy(ms); flush() }

    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun teardown() {
        source.value = AuthState.LoggedOut
        flush()
        Dispatchers.resetMain()
    }
    private fun search() = SearchViewModel(session, db, db, clock, IdGenerator.RANDOM)
    private fun lesson(handle: SavedStateHandle = SavedStateHandle()) =
        LearningViewModel(session, handle, db.en, db, db, db, clock, IdGenerator.RANDOM)
    private fun SearchViewModel.query(text: String) {
        onAction(SearchUiAction.QueryChanged(text))
        onAction(SearchUiAction.Submit)
        flush()
    }

    @Test fun restoredStudyLanguageSeedsSearchWithoutChangingTranslationLanguage() {
        val restored = checkNotNull(studyLanguage("ko"))
        val vm = SearchViewModel(session, db, db, clock, IdGenerator.RANDOM, restored)
        flush()
        assertEquals(Language.KOREAN, vm.state.value.selectedLanguage)
        assertEquals(Language.KAZAKH, db.prefs.value.translationLanguage)
    }

    @Test fun explicitSearchCancelsOldAndSuppressesDuplicates() {
        val vm = search()
        assertEquals(LoadState.Idle, vm.state.value.results)
        vm.query("old")
        assertTrue(vm.state.value.results is LoadState.Loading)
        vm.query("water")
        assertTrue(db.cancelled)
        assertEquals(LoadState.Success(listOf(db.entry)), vm.state.value.results)
        vm.onAction(SearchUiAction.Submit)
        flush()
        assertEquals(2, db.calls)
        vm.onAction(SearchUiAction.SaveWord(db.entry, "жаңа"))
        flush()
        assertEquals("жаңа", db.cards.value.last().translation)
        db.duplicate = true
        vm.onAction(SearchUiAction.SaveWord(db.entry, "жаңа"))
        flush()
        assertEquals(SaveOutcome.DUPLICATE, vm.state.value.saved)
    }

    @Test fun debouncedSearchUsesEveryStudyLanguageAndClearsStaleResults() {
        val vm = search()
        vm.query("   ")
        tick(700)
        assertEquals(0, db.calls)
        for (language in Language.studyLanguages) {
            vm.onAction(SearchUiAction.SelectLanguage(language))
            vm.onAction(SearchUiAction.QueryChanged("word"))
            vm.onAction(SearchUiAction.QueryChanged("word-" + language.code))
            assertEquals(LoadState.Idle, vm.state.value.results)
            tick(549)
            assertEquals(LoadState.Idle, vm.state.value.results)
            tick(1)
            val hit = (vm.state.value.results as LoadState.Success).data.single()
            assertEquals(language, hit.language)
            assertEquals(Language.KAZAKH, hit.target)
        }
        assertEquals(6, db.calls)
        vm.onAction(SearchUiAction.QueryChanged(""))
        assertEquals(LoadState.Idle, vm.state.value.results)
    }

    @Test fun noAutomaticRetriesOnProviderErrors() {
        val vm = search()
        for (error in listOf(NetworkError.Offline, NetworkError.Timeout, NetworkError.RateLimited,
            NetworkError.NotFound, NetworkError.Server(503))) {
            db.failure = error
            vm.query("query" + db.calls)
            tick(2000)
            assertEquals(error, (vm.state.value.results as LoadState.Error).error)
        }
        assertEquals(5, db.calls)
    }

    @Test fun saveUsesExistingResultAndRejectsConcurrentClick() {
        val vm = search()
        vm.query("water")
        db.failure = NetworkError.Offline
        val gate = CompletableDeferred<Unit>()
        db.gate = gate
        val save = SearchUiAction.SaveWord(db.entry, "су")
        vm.onAction(save)
        vm.onAction(save)
        flush()
        assertTrue(vm.state.value.saving)
        gate.complete(Unit)
        flush()
        assertEquals(2, db.cards.value.size)
        assertEquals(1, db.calls)
        assertEquals(SaveOutcome.INSERTED, vm.state.value.saved)
        db.writeError = StorageError.FULL
        vm.onAction(save)
        flush()
        assertEquals(StorageError.FULL, vm.state.value.saveError)
        assertFalse(vm.state.value.saving)
    }

    @Test fun realGoalAndEmptyQueueRefreshAfterProfileFailure() {
        db.profileError = StorageError.READ
        val vm = HomeViewModel(session, db, db, db, db, clock)
        flush()
        assertEquals(StorageError.READ, vm.state.value.error)
        db.profileError = null
        db.cards.value = emptyList()
        db.xp.value = 10L
        vm.refresh()
        flush()
        assertEquals(5, vm.state.value.dailyGoal)
        assertEquals(1, vm.state.value.dailyStats?.reviewCount)
        assertEquals(0, vm.state.value.dueWordsCount)
        assertFalse(vm.state.value.canLearn)
    }

    @Test fun emptyErrorAndRetry() {
        val vm = search()
        vm.query("none")
        assertEquals(LoadState.Empty, vm.state.value.results)
        db.failure = NetworkError.Timeout
        vm.query("water")
        assertTrue(vm.state.value.results is LoadState.Error)
        db.failure = null
        vm.onAction(SearchUiAction.Retry)
        flush()
        assertTrue(vm.state.value.results is LoadState.Success)
    }

    @Test fun scopeCancellationCancelsLookup() {
        val vm = search()
        vm.query("old")
        vm.viewModelScope.cancel()
        flush()
        assertTrue(db.cancelled)
    }

    @Test fun dictionaryObservesChangesAndRequiresConfirmation() {
        val vm = DictionaryViewModel(session, db, clock, IdGenerator.RANDOM, db, db)
        flush()
        assertEquals(LoadState.Success(db.cards.value), vm.state.value.savedWords)
        vm.onAction(DictionaryUiAction.DeleteWord(db.card.id))
        flush()
        assertTrue(db.cards.value.isNotEmpty())
        vm.onAction(DictionaryUiAction.Confirm)
        flush()
        assertEquals(LoadState.Empty, vm.state.value.savedWords)
        vm.onAction(DictionaryUiAction.Add("apple", "алма", db.en))
        flush()
        assertEquals(LoadState.Success(db.cards.value), vm.state.value.savedWords)
    }

    @Test fun detailEditAndOwnerMismatch() {
        val vm = WordDetailsViewModel(session, db.card.id, db, db, clock)
        flush()
        vm.edit("water", "сулар")
        flush()
        assertEquals("сулар", (vm.state.value.word as LoadState.Success).data.translation)
        db.cards.value = listOf(db.card.copy(userId = UUID.randomUUID()))
        vm.retry()
        flush()
        assertEquals(LoadState.Empty, vm.state.value.word)
    }

    @Test fun successfulAnswerAdvancesToUnrevealedNextCard() {
        val second = db.card.copy(id = UUID.randomUUID(), text = "second")
        db.cards.value = listOf(db.card, second)
        val vm = lesson()
        flush()
        assertEquals(2, vm.state.value.total)
        vm.onAction(LearningUiAction.Reveal)
        vm.onAction(LearningUiAction.Rate(ReviewRating.GOOD))
        flush()
        assertEquals(db.card, vm.state.value.currentWord)
        tick(11)
        assertEquals(second, vm.state.value.currentWord)
        assertFalse(vm.state.value.revealed)
        assertEquals(2, vm.state.value.position)
        assertEquals(0, db.finishes)
    }

    @Test fun emptyQueueDoesNotCreateSession() {
        db.cards.value = emptyList()
        val vm = lesson()
        flush()
        assertTrue(vm.state.value.empty)
        assertNull(db.lesson)
    }

    @Test fun allRatingsUseDomainPreviewAndPersistOnce() {
        for ((rating, award) in listOf(ReviewRating.AGAIN to 0, ReviewRating.HARD to 5,
            ReviewRating.GOOD to 10, ReviewRating.EASY to 15)) {
            val vm = lesson()
            flush()
            val before = vm.state.value
            assertFalse(before.revealed)
            vm.onAction(LearningUiAction.Rate(rating))
            assertFalse(vm.state.value.busy)
            vm.onAction(LearningUiAction.Reveal)
            assertTrue(vm.state.value.revealed)
            repeat(3) { vm.onAction(LearningUiAction.Rate(rating)) }
            tick(11)
            assertEquals(award, db.events.last().earnedXp)
            assertEquals(before.intervals[rating], db.progress!!.interval)
            assertNotNull(vm.state.value.completed)
            now = now.plus(Duration.ofDays(366))
        }
        assertEquals(4, db.events.size)
    }

    @Test fun rapidAnswerAndRetryKeepOneEventAndOneFinish() {
        val vm = lesson()
        flush()
        val rate = LearningUiAction.Rate(ReviewRating.GOOD)
        vm.onAction(LearningUiAction.Reveal)
        db.failure = StorageError.WRITE
        vm.onAction(rate)
        vm.onAction(rate)
        flush()
        assertTrue(vm.state.value.busy)
        assertEquals(1, db.attempts.size)
        tick(11)
        assertEquals(StorageError.WRITE, vm.state.value.error)
        assertEquals(db.card, vm.state.value.currentWord)
        assertTrue(db.events.isEmpty())
        db.failure = null
        now = now.plusSeconds(75)
        vm.onAction(LearningUiAction.RetryPending)
        tick(11)
        assertEquals(2, db.attempts.size)
        assertEquals(1, db.attempts.distinct().size)
        assertEquals(1, db.events.size)
        assertEquals(1, db.finishes)
        assertEquals(db.lesson!!.id, vm.state.value.completed)
        val result = LearningResultViewModel(session, db.lesson!!.id, db, db, db, clock)
        flush()
        val data = (result.state.value.result as LoadState.Success).data
        assertEquals(10L, data.xp)
        assertEquals(1, data.correct)
        assertEquals(20, data.dailyPercent)
        result.retry()
        flush()
        assertEquals(1, db.events.size)
        assertEquals(75L, data.duration.seconds)
        assertEquals(1, db.finishes)
    }

    @Test fun sameOwnerNewEpochCannotReplayAnEarlierPendingAnswer() {
        val handle = SavedStateHandle()
        val first = lesson(handle)
        flush()
        first.onAction(LearningUiAction.Reveal)
        first.onAction(LearningUiAction.Rate(ReviewRating.GOOD))
        flush()
        assertNotNull(first.state.value.pending)
        val fresh = account.copy(epoch = UUID.randomUUID())
        source.value = fresh
        flush()
        val next = LearningViewModel(ScreenSession(fresh, source), handle, db.en, db, db, db, clock, IdGenerator.RANDOM)
        tick(20)
        assertNull(next.state.value.pending)
        assertEquals(db.card, next.state.value.currentWord)
        assertTrue(db.events.isEmpty())
    }

    @Test fun restoredPendingAttemptDoesNotChangeId() {
        val handle = SavedStateHandle()
        val first = lesson(handle)
        flush()
        first.onAction(LearningUiAction.Reveal)
        first.onAction(LearningUiAction.Rate(ReviewRating.HARD))
        flush()
        val event = first.state.value.pending!!.eventId
        first.viewModelScope.cancel()
        val next = lesson(handle)
        flush()
        assertEquals(event, next.state.value.pending?.eventId)
        next.onAction(LearningUiAction.RetryPending)
        tick(11)
        assertEquals(event, db.events.single().id)
    }

    @Test fun logoutDuringRatingCancelsWriteAndClearsCard() {
        val vm = lesson()
        flush()
        vm.onAction(LearningUiAction.Reveal)
        vm.onAction(LearningUiAction.Rate(ReviewRating.EASY))
        flush()
        assertEquals(1, db.attempts.size)
        source.value = AuthState.LoggedOut
        tick(20)
        assertTrue(db.events.isEmpty())
        assertNull(vm.state.value.currentWord)
        assertNull(vm.state.value.pending)
        assertNull(vm.state.value.completed)
    }

    @Test fun restoredAttemptAlreadyInHistoryIsNeverReplayed() {
        val saved = SavedStateHandle()
        val vm = lesson(saved)
        flush()
        vm.onAction(LearningUiAction.Reveal)
        vm.onAction(LearningUiAction.Rate(ReviewRating.GOOD))
        flush()
        val pending = checkNotNull(vm.state.value.pending)
        vm.viewModelScope.cancel()
        db.events += ReviewHistory(pending.eventId, pending.userId, pending.sessionId, pending.wordId,
            pending.rating, 10, now, db.meta)
        db.xp.value = 10
        val restored = lesson(saved)
        tick(20)
        assertNull(restored.state.value.pending)
        assertEquals(pending.sessionId, restored.state.value.completed)
        assertEquals(1, db.events.size)
        assertEquals(1, db.attempts.size)
        assertEquals(10L, restored.state.value.earnedXp)
    }

    @Test fun deletedCardIsNotRetriedAsAnAnswer() {
        val vm = lesson()
        flush()
        db.cards.value = emptyList()
        vm.onAction(LearningUiAction.Reveal)
        vm.onAction(LearningUiAction.Rate(ReviewRating.HARD))
        flush()
        assertEquals(NoResult, vm.state.value.error)
        assertNull(vm.state.value.pending)
        vm.onAction(LearningUiAction.Retry)
        flush()
        assertEquals(db.lesson!!.id, vm.state.value.completed)
        assertTrue(db.attempts.isEmpty())
    }

    @Test fun restoredSessionSkipsAlreadyPersistedAnswers() {
        val first = lesson()
        flush()
        val id = first.state.value.session!!.id
        first.viewModelScope.cancel()
        db.events += ReviewHistory(UUID.randomUUID(), account.owner, id, db.card.id, ReviewRating.HARD, 5, now, db.meta)
        val next = lesson()
        flush()
        assertEquals(id, next.state.value.completed)
        assertTrue(db.attempts.isEmpty())
    }

    @Test fun dashboardRollsDayAndZoneAndRefreshesProfile() {
        val home = HomeViewModel(session, db, db, db, db, clock)
        val stats = StatisticsViewModel(session, db, db, db, clock)
        flush()
        assertEquals("Аян", home.state.value.profile?.displayName)
        assertEquals(1L, home.state.value.newWords)
        db.xp.value = 15
        db.person.value = db.person.value.copy(displayName = "Айша")
        now = now.plusSeconds(30)
        tick(30_000)
        assertEquals(LocalDate.of(2026, 12, 24), home.state.value.dailyStats?.day)
        assertEquals("Айша", home.state.value.profile?.displayName)
        assertEquals(15L, stats.state.value.totalXp)
        db.prefs.value = db.prefs.value.copy(zoneId = ZoneId.of("America/New_York"), dailyReviewGoal = 22)
        flush()
        assertEquals(22, home.state.value.dailyGoal)
        assertEquals(22, stats.state.value.goal)
        assertEquals(LocalDate.of(2026, 12, 23), stats.state.value.today?.day)
        assertEquals(7, (stats.state.value.dailyStats as LoadState.Success).data.size)
    }

    @Test fun profileRejectsInvalidNamesAndKeepsOriginalOnWriteFailure() {
        val vm = ProfileViewModel(session, db) {}
        flush()
        val original = db.person.value
        for (name in listOf("   ", "a".repeat(81))) {
            vm.onAction(ProfileUiAction.Rename(name))
            flush()
            assertTrue(vm.state.value.error is ValidationError)
        }
        db.writeError = StorageError.WRITE
        vm.onAction(ProfileUiAction.Rename("Test"))
        flush()
        assertEquals(StorageError.WRITE, vm.state.value.error)
        assertFalse(vm.state.value.saving)
        assertEquals(original, db.person.value)
    }

    @Test fun studyAndReminderDoNotResetGoalOrHistory() {
        val vm = SettingsViewModel(session, db)
        val dashboard = StatisticsViewModel(session, db, db, db, clock)
        flush()
        assertEquals(0L, dashboard.state.value.totalXp)
        assertEquals(listOf(0L, 0L, 0L), dashboard.state.value.periods)
        db.xp.value = 40
        vm.onAction(ProfileUiAction.Study(Language.SPANISH))
        flush()
        vm.onAction(ProfileUiAction.UpdateReminder(LocalTime.of(19, 30)))
        flush()
        assertEquals(Language.SPANISH, db.study.value)
        assertEquals(LocalTime.of(19, 30), vm.state.value.reminderTime)
        assertEquals(5, vm.state.value.dailyGoal)
        repeat(2) {
            dashboard.onAction(StatisticsUiAction.Refresh)
            flush()
            assertEquals(40L, dashboard.state.value.totalXp)
        }
    }

    @Test fun profileSettingsLogoutAndValidation() {
        val profile = ProfileViewModel(session, db) { source.value = AuthState.LoggedOut }
        val settings = SettingsViewModel(session, db)
        flush()
        profile.onAction(ProfileUiAction.Rename("Айша"))
        settings.onAction(ProfileUiAction.UpdateGoal(0))
        flush()
        assertEquals("Айша", profile.state.value.profile?.displayName)
        assertTrue(settings.state.value.error is ValidationError)
        settings.onAction(ProfileUiAction.UpdateGoal(12))
        flush()
        assertEquals(12, settings.state.value.dailyGoal)
        profile.onAction(ProfileUiAction.SignOut)
        flush()
        assertNull(profile.state.value.profile)
        assertNull(settings.state.value.settings)
    }

    @Test fun newEpochClearsAllProtectedStateAndPreventsStaleActions() {
        val vm = search()
        vm.query("old")
        val list = DictionaryViewModel(session, db, clock, IdGenerator.RANDOM, db, db)
        val learning = lesson()
        flush()
        source.value = account.copy(epoch = UUID.randomUUID())
        flush()
        assertTrue(db.cancelled)
        assertEquals(LoadState.Idle, vm.state.value.results)
        assertEquals(LoadState.Idle, list.state.value.savedWords)
        assertNull(learning.state.value.currentWord)
        list.onAction(DictionaryUiAction.Add("apple", "алма", db.en))
        flush()
        assertEquals(1, db.cards.value.size)
    }

    @Test fun logoutCancelsProtectedWork() = invalidateDuringWork(AuthState.LoggedOut)

    @Test fun switchCancelsProtectedWork() =
        invalidateDuringWork(AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID()))

    private fun invalidateDuringWork(next: AuthState) {
        val gate = CompletableDeferred<Unit>()
        db.gate = gate
        val profile = ProfileViewModel(session, db) {}
        val list = DictionaryViewModel(session, db, clock, IdGenerator.RANDOM, db, db)
        val stats = StatisticsViewModel(session, db, db, db, clock)
        val search = search()
        val learning = lesson()
        flush()
        search.query("old")
        list.onAction(DictionaryUiAction.Add("apple", "алма", db.en))
        profile.onAction(ProfileUiAction.Rename("Айша"))
        learning.onAction(LearningUiAction.Reveal)
        learning.onAction(LearningUiAction.Rate(ReviewRating.GOOD))
        flush()
        assertEquals(setOf("word", "profile", "stats"), db.waiting)
        assertEquals(1, db.attempts.size)
        source.value = next
        flush()
        db.xp.value = 99
        gate.complete(Unit)
        tick(20)
        assertTrue(db.cancelled)
        assertEquals(listOf(db.card), db.cards.value)
        assertEquals("Аян", db.person.value.displayName)
        assertTrue(db.events.isEmpty())
        assertNull(learning.state.value.currentWord)
        assertNull(profile.state.value.profile)
        assertEquals(LoadState.Idle, list.state.value.savedWords)
        assertEquals(LoadState.Idle, search.state.value.results)
        assertEquals(StatisticsUiState(), stats.state.value)
    }
}
