package kz.lexi.app.navigation

import androidx.datastore.preferences.core.*
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Language
import kz.lexi.feature.onboarding.*
import org.junit.Assert.*
import org.junit.Test

class PlanStoreTest {
    private val a = AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID())
    private val b = AuthState.Confirmed(UUID.randomUUID(), UUID.randomUUID())
    private val active = MutableStateFlow<AuthState>(a)
    private val choice = MascotChoice(MascotType.Mint, MascotTheme.Dark)
    private val plan = OnboardingDraft(OnboardingStep.Plan, LearningPreferences(
        Language.SPANISH, ProficiencyLevel.Unknown, setOf(LearningGoal.Work),
        setOf(LearningInterest.Tech), DailyStudyDuration.Fifteen, choice))

    private fun isolated(test: suspend (androidx.datastore.core.DataStore<Preferences>) -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "plan-${UUID.randomUUID()}.preferences_pb")
        val job = SupervisorJob()
        try {
            test(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file })
        } finally {
            job.cancelAndJoin()
            file.delete()
        }
    }

    @Test fun offlineGuestThenConfirmedAccount() = isolated { store ->
        val guest = PlanStore(store)
        assertTrue(guest.save(plan.copy(step = OnboardingStep.Time), false))
        assertEquals(OnboardingStep.Time, PlanStore(store).load()?.step)
        assertFalse(guest.save(OnboardingDraft(), true))
        assertTrue(guest.save(plan, true))
        store.attachPlan(a.owner) { false }
        assertEquals(plan, guest.load())
        repeat(2) { store.attachPlan(a.owner) { true } }
        assertNull(guest.load())
        assertEquals(choice, MascotPreferences(store).observe(a.owner).first())
        assertEquals("es", store.data.first()[stringPreferencesKey("study_${a.owner}")])
        val editor = PlanStore(store, ScreenSession(a, active), Language.SPANISH, choice)
        assertEquals(plan.answers, editor.load()?.answers)
        assertTrue(editor.save(plan.copy(answers = plan.answers.copy(time = DailyStudyDuration.Thirty)), true))
        assertEquals(DailyStudyDuration.Thirty, editor.load()?.answers?.time)
        active.value = b
        assertFalse(editor.save(plan, true))
        assertNull(editor.load())
        assertEquals(LearningPreferences(), PlanStore(store, ScreenSession(b, active)).load()?.answers)
        assertEquals(MascotChoice(), MascotPreferences(store).observe(b.owner).first())
    }

    @Test fun returningAccountRetainsExistingPreferences() = isolated { store ->
        val existing = MascotChoice(MascotType.Sunny, MascotTheme.Light)
        val study = stringPreferencesKey("study_${a.owner}")
        store.edit { it[study] = "de" }
        assertTrue(MascotPreferences(store).save(ScreenSession(a, active), existing))
        assertTrue(PlanStore(store).save(plan, true))
        store.attachPlan(a.owner) { true }
        assertEquals(existing, MascotPreferences(store).observe(a.owner).first())
        assertEquals("de", store.data.first()[study])
        assertNull(store.data.first()[pendingPlan])
        assertTrue(store.data.first()[returning] == true)
        assertFalse(PlanStore(store).save(plan, true))
    }
}
