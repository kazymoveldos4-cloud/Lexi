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

    @Test fun offlineDraftSurvivesReopenLogoutAndAccountChange() = isolated { store ->
        val session = ScreenSession(a, active)
        val draft = plan.copy(step = OnboardingStep.Time)
        active.value = a.copy(offline = true)
        assertTrue(PlanStore(store, session).save(draft, false))
        assertFalse(store.data.first().completedPlan(a.owner))
        active.value = AuthState.LoggedOut
        assertNull(PlanStore(store, session).load())
        assertFalse(PlanStore(store, session).save(plan, true))
        active.value = b
        val other = PlanStore(store, ScreenSession(b, active))
        assertEquals(OnboardingDraft(), other.load())
        val next = a.copy(epoch = UUID.randomUUID(), offline = true)
        active.value = next
        assertFalse(PlanStore(store, session).save(plan, true))
        val resumed = PlanStore(store, ScreenSession(next, active))
        assertEquals(draft, resumed.load())
        assertFalse(resumed.save(draft, true))
        assertTrue(resumed.save(plan, true))
        assertTrue(resumed.save(plan, true))
        assertFalse(resumed.save(plan.copy(answers = plan.answers.copy(time = DailyStudyDuration.Thirty)), true))
        assertFalse(resumed.save(draft, false))
        assertTrue(store.data.first().completedPlan(a.owner))
        assertFalse(store.data.first().completedPlan(b.owner))
        assertEquals(choice, MascotPreferences(store).observe(a.owner).first())
        assertEquals("es", store.data.first()[stringPreferencesKey("study_${a.owner}")])
        assertNull(store.data.first()[stringPreferencesKey("learning_edit_v1_${a.owner}")])
    }

    @Test fun oldPublishedPlanSkipsSetupAndProfileCanEditIt() = isolated { store ->
        store.edit { it[stringPreferencesKey("learning_v1_${a.owner}")] = plan.encode() }
        assertTrue(store.data.first().completedPlan(a.owner))
        val editor = PlanStore(store, ScreenSession(a, active), editExisting = true)
        assertEquals(plan.answers, editor.load()?.answers)
        val revised = plan.copy(answers = plan.answers.copy(time = DailyStudyDuration.Thirty))
        assertTrue(editor.save(revised, true))
        assertEquals(revised.answers, editor.load()?.answers)
        assertTrue(store.data.first().completedPlan(a.owner))
    }

    @Test fun legacyGuestAndInstallationFlagsNeverAuthorizeOrIdentifyAnOwner() = isolated { store ->
        val guest = stringPreferencesKey("plan_guest_v1")
        store.edit {
            it[guest] = plan.encode()
            it[booleanPreferencesKey("plan_waiting_for_auth")] = true
            it[booleanPreferencesKey("known_installation")] = true
            it[stringPreferencesKey("onboarding_language")] = "de"
        }
        assertFalse(store.data.first().completedPlan(a.owner))
        assertEquals(OnboardingDraft(), PlanStore(store, ScreenSession(a, active)).load())
        assertEquals(plan.encode(), store.data.first()[guest])
    }
}
