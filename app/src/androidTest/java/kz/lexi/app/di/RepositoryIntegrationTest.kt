package kz.lexi.app.di

import androidx.datastore.preferences.core.edit
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kz.lexi.app.navigation.*
import kz.lexi.core.designsystem.MascotChoice
import kz.lexi.feature.onboarding.*
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonPrimitive
import kz.lexi.core.common.*
import kz.lexi.core.model.*
import kz.lexi.data.database.LexiDatabase
import kz.lexi.data.network.auth.*
import kz.lexi.data.network.api.dictionary.DictionaryApi
import kz.lexi.data.network.api.translation.TranslationApi
import kz.lexi.data.network.datasource.*
import kz.lexi.data.network.dto.dictionary.EntryDto
import kz.lexi.data.network.dto.translation.*
import kz.lexi.data.repository.auth.*
import kz.lexi.domain.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

class RepositoryIntegrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val name = "lexi-test-${UUID.randomUUID()}"
    private val owner = UUID.randomUUID()
    private val at = Instant.parse("2026-03-29T12:00:00Z")
    private val clock = ClockProvider { at }
    private val en = Language.ENGLISH
    private val vault = AndroidSessionVault(context, name, name)
    private val graph = EntryPointAccessors.fromApplication(context, DebugGraph::class.java)

    private var offline = false
    private val remote = object : AuthRemote {
        override suspend fun login(email: String, password: String) =
            AppResult.Success(Tokens("test-access", "test-refresh", at.epochSecond + 3600, owner))
        override suspend fun current(access: String): AppResult<UUID> =
            if (offline) AppResult.Failure(NetworkError.Offline) else AppResult.Success(owner)
        override suspend fun logout(access: String) = AppResult.Success(Unit)
        override suspend fun refresh(token: String) = error("unexpected refresh")
        override suspend fun signup(email: String, password: String) = error("unexpected signup")
        override suspend fun verify(email: String, code: String, recovery: Boolean) = error("unexpected verify")
        override suspend fun recover(email: String) = error("unexpected recovery")
        override suspend fun resend(email: String) = error("unexpected resend")
        override suspend fun change(access: String, password: String) = error("unexpected change")
    }
    private val lookup = NetworkModule.lookup(
        TranslationSource(object : TranslationApi {
            override suspend fun translate(query: String, pair: String) =
                Response.success(TranslationDto(JsonPrimitive(200), TextDto("Су")))
        }, graph.networkExecutor()),
        EnglishSource(object : DictionaryApi {
            override suspend fun entries(word: String) = Response.success(emptyList<EntryDto>())
        }, graph.networkExecutor()),
    )

    private inner class Store : AutoCloseable {
        val db = Room.databaseBuilder(context, LexiDatabase::class.java, name).build()
        val tx = DatabaseModule.transactions(db)
        val local = DatabaseModule.storage(db, tx, clock)
        val manager = SessionManager(remote, vault, RoomAccounts(local, clock), clock, AndroidBootClock(context))
        val scope = SessionModule.repositoryScope(manager)
        val auth = SessionModule.auth(remote, manager)
        val users = SessionModule.users(scope, local, graph.userRemoteSource())
        val settings = SessionModule.settings(scope, local, graph.settingsRemoteSource(), context)
        val dictionary = SessionModule.dictionary(scope, lookup)
        val words = SessionModule.words(scope, local, DatabaseModule.writes(tx), graph.wordRemoteSource(), clock)
        val learning = SessionModule.learning(scope, local, DatabaseModule.writes(tx),
            graph.progressRemoteSource(), graph.sessionRemoteSource(), graph.reviewRemoteSource())
        val stats = SessionModule.statistics(scope, local)
        val start = StartLearningSessionUseCase(learning, clock, IdGenerator.RANDOM)
        override fun close() = db.close()
    }

    private fun <T> AppResult<T>.ok(): T = when (this) {
        is AppResult.Success -> value
        is AppResult.Failure -> error("Unexpected failure: ${error::class.simpleName}")
    }

    @Test fun firstAwardSurvivesOfflineRestore() = runBlocking(Dispatchers.IO) {
        val preferences = LearningPreferences(en,ProficiencyLevel.A1,setOf(LearningGoal.Work),
            setOf(LearningInterest.Tech),DailyStudyDuration.Five,MascotChoice())
        context.startupStore.edit { it[plan(owner)] = OnboardingDraft(OnboardingStep.Plan,preferences).encode() }
        suspend fun Store.awards(): AwardsState {
            val key = AuthState.Confirmed(owner,manager.active.value!!.epoch,offline)
            val models = ScreenModels(users,settings,dictionary,words,learning,stats,clock,IdGenerator.RANDOM,
                db,PathStorage(context),SessionModule.catalog(scope,local))
            return withTimeout(15000) {
                awardsFlow(models,ScreenSession(key,MutableStateFlow<AuthState>(key)),context.startupStore).first()
            }
        }
        try {
            Store().use { local ->
                local.auth.signIn("local@example.invalid","test-only-value").ok()
                assertTrue(local.awards().detected.isEmpty())
                val word = Word(UUID.randomUUID(),owner,en,"house","үй",RecordMeta(at,at))
                SaveWordUseCase(local.words,clock)(owner,word).ok()
                val result = local.awards()
                assertEquals(listOf(Award.First),result.fresh)
                assertEquals(1L,result.values[Award.Words])
                assertEquals(0L,result.values[Award.Hundred])
                local.words.softDelete(owner,word.id,at).ok()
            }
            offline=true
            Store().use { local ->
                local.auth.restoreSession().ok()
                val restored = local.awards()
                assertTrue(restored.fresh.isEmpty())
                assertEquals(setOf(Award.First),restored.detected.keys)
                assertEquals(0L,restored.values[Award.Words])
                assertEquals(0L,restored.values[Award.Champion])
            }
        } finally { context.startupStore.edit { it.remove(plan(owner)) }; vault.clear(); context.deleteDatabase(name) }
        Unit
    }

    @Test fun independentExerciseModes() = runBlocking(Dispatchers.IO) {
        val storage = context.startupStore
        val prefs = LearningPreferences(en,ProficiencyLevel.A1,setOf(LearningGoal.Work),
            setOf(LearningInterest.Tech),DailyStudyDuration.Five,MascotChoice())
        val modes = listOf(ExerciseType.Quiz, ExerciseType.Writing, ExerciseType.Listening,
            ExerciseType.Dictation, ExerciseType.Blank, ExerciseType.Flashcards)
        try {
            storage.edit { it[plan(owner)] = OnboardingDraft(OnboardingStep.Plan,prefs).encode() }
            Store().use { local ->
                local.auth.signIn("local@example.invalid","test-only-value").ok()
                offline = true
                val account = AuthState.Confirmed(owner,local.manager.active.value!!.epoch,true)
                val auth = MutableStateFlow<AuthState>(account)
                val models = ScreenModels(local.users,local.settings,local.dictionary,local.words,local.learning,
                    local.stats,clock,IdGenerator.RANDOM,local.db,PathStorage(context),SessionModule.catalog(local.scope,local.local))
                val store = kz.lexi.data.database.ExerciseStore(local.db)
                val epoch = account.epoch.toString()
                val ids = mutableMapOf<ExerciseType,UUID>()
                val saved = SavedStateHandle()
                suspend fun open(mode: ExerciseType, handle: SavedStateHandle = SavedStateHandle()) =
                    withContext(Dispatchers.Main) {
                        ExerciseSessionViewModel(ScreenSession(account,auth),models,Learning(en.code,mode=mode.name),handle)
                    }
                suspend fun ExerciseSessionViewModel.ready() = withTimeout(10_000) {
                    val value = state.first { !it.busy }
                    assertNull(value.error)
                    checkNotNull(value.snapshot)
                }
                suspend fun ExerciseSessionViewModel.play(mode: ExerciseType) {
                    val q = checkNotNull(ready().current)
                    withContext(Dispatchers.Main) {
                        answer(q.id,0,if(mode == ExerciseType.Flashcards) "GOOD" else q.expected)
                    }
                    assertTrue(ready().attempts.last().correct)
                    withContext(Dispatchers.Main) { next(q.id) }
                    ready()
                }
                try {
                    val pool = models.paths.catalog().filter { it.language == en }.take(5)
                    for (entry in pool) SaveWordUseCase(local.words,clock)(owner,entry.word(owner,at)).ok()
                    for (mode in modes) {
                        // Deliberately pass the last mode's saved id to a different route.
                        val vm = open(mode,saved)
                        val initial = vm.ready()
                        assertEquals(mode.name,initial.questions.first().mode)
                        ids[mode] = initial.session.id
                        repeat(if(mode == ExerciseType.Quiz) 4 else 2) { vm.play(mode) }
                        if(mode == ExerciseType.Writing) assertEquals(4,open(ExerciseType.Quiz).ready().attempts.size)
                        if(mode == ExerciseType.Listening) assertEquals(2,open(ExerciseType.Writing).ready().attempts.size)
                    }
                    assertEquals(6,ids.values.toSet().size)
                    val snapshots = modes.map { mode ->
                        val snap = open(mode).ready()
                        assertEquals(ids[mode],snap.session.id)
                        assertEquals(if(mode == ExerciseType.Quiz) 4 else 2,snap.current!!.position)
                        snap
                    }
                    assertEquals(6,snapshots.map { it.session.learningSessionId }.toSet().size)
                    assertEquals(30,snapshots.flatMap { it.questions }.map { it.id }.toSet().size)
                    assertEquals(14,snapshots.flatMap { it.attempts }.map { it.id }.toSet().size)
                    val quiz = open(ExerciseType.Quiz)
                    quiz.play(ExerciseType.Quiz)
                    assertEquals("done",quiz.ready().session.status)
                    val results = ids.values.map { store.read(owner,it,epoch)!! }
                    assertEquals(5,results.count { it.session.status == "open" && it.current?.position == 2 })
                    assertEquals(5,results.sumOf { it.attempts.count { row -> row.reviewId != null } })
                    assertEquals(50L,results.sumOf { it.earnedXp })
                    assertEquals(5,results.sumOf { local.learning.history(owner,it.session.learningSessionId!!).ok().size })
                    for (word in results.flatMap { it.questions }.map { it.wordId }.distinct())
                        assertEquals(1L,local.learning.progress(owner,word).ok()!!.correctCount.toLong())
                } finally { auth.value = AuthState.SignedOut }
            }
        } finally { storage.edit { it.remove(plan(owner)) }; vault.clear(); context.deleteDatabase(name) }
        Unit
    }

    @Test fun sixOfflineSessions() = runBlocking(Dispatchers.IO) {
        val preferences = LearningPreferences(en,ProficiencyLevel.A1,setOf(LearningGoal.Work),
            setOf(LearningInterest.Tech),DailyStudyDuration.entries.first { it.minutes == 5 },MascotChoice())
        val storage = context.startupStore
        storage.edit { it[plan(owner)] = OnboardingDraft(OnboardingStep.Plan,preferences).encode() }
        try {
            Store().use { local ->
                local.auth.signIn("local@example.invalid","test-only-value").ok()
                offline = true
                val account = AuthState.Confirmed(owner,local.manager.active.value!!.epoch,true)
                val auth = MutableStateFlow<AuthState>(account)
                val models = ScreenModels(local.users,local.settings,local.dictionary,local.words,local.learning,
                    local.stats,clock,IdGenerator.RANDOM,local.db,PathStorage(context),SessionModule.catalog(local.scope,local.local))
                val pool = models.paths.catalog().filter { it.language == en }
                try {
                    for ((index,mode) in ExerciseType.entries.withIndex()) {
                        SaveWordUseCase(local.words,clock)(owner,pool[index].word(owner,at)).ok()
                        val vm = withContext(Dispatchers.Main) {
                            ExerciseSessionViewModel(ScreenSession(account,auth),models,Learning(en.code,mode=mode.name),SavedStateHandle())
                        }
                        suspend fun ready() = withTimeout(10_000) {
                            val value = vm.state.first { !it.busy }
                            assertNull(value.error)
                            checkNotNull(value.snapshot)
                        }
                        val first = ready()
                        assertEquals(5,first.questions.size)
                        for(q in first.questions) {
                            val input = if(mode == ExerciseType.Flashcards) "GOOD" else q.expected
                            withContext(Dispatchers.Main) { vm.answer(q.id,0,input) }
                            assertTrue(ready().attempts.last().correct)
                            withContext(Dispatchers.Main) { vm.next(q.id) }
                            ready()
                        }
                        assertEquals(10L,ready().earnedXp)
                        assertEquals(5,ready().attempts.size)
                        assertNull(ready().current)
                    }
                } finally { auth.value=AuthState.SignedOut }
            }
        } finally { storage.edit { it.remove(plan(owner)) }; vault.clear(); context.deleteDatabase(name) }
        Unit
    }

    @Test fun exerciseAndReviewCommitTogetherOffline() = runBlocking(Dispatchers.IO) {
        val card = Word(UUID.randomUUID(), owner, en, "house", "үй", RecordMeta(at,at))
        try {
            Store().use { local ->
                local.auth.signIn("local@example.invalid","test-only-value").ok()
                SaveWordUseCase(local.words,clock)(owner,card).ok()
                offline = true
                val id = local.start(owner,en).ok().id
                val q = UUID.randomUUID()
                val store = kz.lexi.data.database.ExerciseStore(local.db)
                val epoch = local.manager.active.value!!.epoch.toString()
                store.create(kz.lexi.data.database.entity.ExerciseSessionEntity(id,owner,epoch,en.code,1,null,
                    id,at.toEpochMilli(),null,"open"),listOf(kz.lexi.data.database.entity.ExerciseQuestionEntity(
                        q,owner,id,0,card.id,"Writing","үй","house","[]","","","open")))
                val review = SubmitReviewUseCase(local.words,local.learning,clock,IdGenerator.RANDOM)
                repeat(2) {
                    store.answer(owner,id,epoch,q,0,"house",true,at,{true}) { word,event ->
                        review(owner,id,word,ReviewRating.GOOD,event).ok()
                    }
                }
                assertEquals(10L,local.stats.sessionXp(owner,id).first())
                assertEquals(10L,store.read(owner,id,epoch)!!.earnedXp)
                assertEquals(epoch,vault.read()!!.epoch.toString())
                assertEquals(1,local.learning.history(owner,id).ok().size)
                assertEquals(1,store.read(owner,id,epoch)!!.attempts.size)
            }
        } finally { vault.clear(); context.deleteDatabase(name) }
    }

    @Test fun catalogImportIsOfflineAtomicAndRespectsEditsAndDeletions() = runBlocking(Dispatchers.IO) {
        val card = Word(UUID.randomUUID(), owner, en, "river", "өзен", RecordMeta(at, at))
        val secondary = card.copy(id = UUID.randomUUID(), text = "lake", translation = "көл")
        val rows = listOf(card, secondary)
        try {
            Store().use {
                it.auth.signIn("local@example.invalid", "test-only-value").ok()
                val catalog = SessionModule.catalog(it.scope, it.local)
                assertEquals(2, catalog.add(owner, rows).ok())
                assertEquals(0, catalog.add(owner, rows).ok())
                assertTrue(catalog.add(UUID.randomUUID(), rows) is AppResult.Failure)
                val manual = card.copy(translation = "үлкен өзен")
                SaveWordUseCase(it.words, clock)(owner, manual).ok()
                it.words.softDelete(owner, secondary.id, at).ok()
                val id = it.start(owner, en).ok().id
                SubmitReviewUseCase(it.words, it.learning, clock, IdGenerator.RANDOM)(
                    owner, id, card.id, ReviewRating.GOOD, UUID.randomUUID()).ok()
            }
            offline = true
            Store().use {
                it.auth.restoreSession().ok()
                val catalog = SessionModule.catalog(it.scope, it.local)
                assertEquals(0, catalog.add(owner, rows.map { row -> row.copy(id = UUID.randomUUID()) }).ok())
                val saved = catalog.observe(owner).first().ok()
                assertEquals(2, saved.size)
                assertTrue(saved.single { row -> row.id == secondary.id }.removed)
                val progress = saved.single { row -> row.id == card.id }
                assertEquals("үлкен өзен", progress.translation)
                assertEquals(1, progress.answers)
                assertNotNull(progress.firstReview)
            }
        } finally {
            vault.clear()
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun offlineReopenReviewAndDelete() = runBlocking(Dispatchers.IO) {
        try {
            withTimeout(45_000) {
                val word = Store().use {
                    it.auth.signIn("local@example.invalid", "test-only-value").ok()
                    it.users.profile(owner).ok()
                    it.settings.updateGoal(owner, 4).ok()
                    val entry = SearchDictionaryUseCase(it.dictionary)("water", en).ok().first()
                    assertEquals("Су", entry.translation)
                    val card = Word(UUID.randomUUID(), owner, en, entry.text, "Су", RecordMeta(at, at))
                    SaveWordUseCase(it.words, clock)(owner, card).ok()
                    assertEquals(0, it.learning.progress(owner, card.id).ok()!!.masteryPercent)
                    card
                }
                offline = true
                val id = Store().use {
                    it.auth.restoreSession().ok()
                    assertTrue(it.manager.active.value!!.offline)
                    assertEquals(4, it.settings.settings(owner).ok().dailyReviewGoal)
                    SaveWordUseCase(it.words, clock)(owner, word.copy(translation = "суық су")).ok()
                    it.start(owner, en).ok().id
                }
                Store().use {
                    it.auth.restoreSession().ok()
                    assertEquals("суық су", it.words.word(owner, word.id).ok().translation)
                    assertEquals(id, it.start(owner, en).ok().id)
                    val submit = SubmitReviewUseCase(it.words, it.learning, clock, IdGenerator.RANDOM)
                    for (rating in ReviewRating.entries) {
                        val event = UUID.randomUUID()
                        val first = submit(owner, id, word.id, rating, event).ok()
                        assertEquals(first, submit(owner, id, word.id, rating, event).ok())
                    }
                    FinishLearningSessionUseCase(it.learning, clock)(owner, id).ok()
                    assertTrue(submit(owner, id, word.id, ReviewRating.GOOD, UUID.randomUUID()) is AppResult.Failure)
                    assertEquals(30L, it.stats.sessionXp(owner, id).first())
                    it.words.softDelete(owner, word.id, at).ok()
                    assertTrue(it.learning.due(owner, en, at.plusSeconds(8640000)).ok().isEmpty())
                    assertEquals(4, it.learning.history(owner, id).ok().size)
                    assertEquals(30L, it.stats.totalXp(owner).first())
                    it.auth.signOut(owner).ok()
                    assertNull(vault.read())
                    it.local.settings(owner).ok()
                }
                Unit
            }
        } finally {
            vault.clear()
            context.deleteDatabase(name)
        }
    }
}
