package kz.lexi.feature.onboarding

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kz.lexi.core.model.Language
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingTest {
    private val dispatcher = StandardTestDispatcher()
    private val saved = SavedStateHandle()
    private lateinit var vm: OnboardingViewModel

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        vm = OnboardingViewModel(saved)
    }

    @After fun teardown() = Dispatchers.resetMain()

    private fun send(action: OnboardingUiAction) {
        vm.onAction(action)
        dispatcher.scheduler.runCurrent()
    }

    @Test fun stateIsReadOnlyAndContinueRequiresSelection() {
        assertEquals(OnboardingUiState(), vm.state.value)
        assertFalse(vm.state is MutableStateFlow<*>)
        send(OnboardingUiAction.Continue)
        assertTrue(vm.state.value.invalidSelection)
        assertFalse(vm.state.value.completed)
    }

    @Test fun invalidChoiceCannotReusePreviousLanguage() {
        for (bad in listOf("kk", "zz", " ")) {
            send(OnboardingUiAction.Select("en"))
            send(OnboardingUiAction.Select(bad))
            send(OnboardingUiAction.Continue)
            assertNull(vm.state.value.selectedLanguage)
            assertFalse(vm.state.value.completed)
        }
    }

    @Test fun completionSurvivesRecreationAndDuplicateActions() {
        send(OnboardingUiAction.Select(" KO "))
        send(OnboardingUiAction.Continue)
        send(OnboardingUiAction.Continue)
        assertEquals(OnboardingStep.Level, vm.state.value.draft.step)
        send(OnboardingUiAction.Level(ProficiencyLevel.Unknown))
        send(OnboardingUiAction.Continue)
        send(OnboardingUiAction.Continue)
        assertEquals(OnboardingStep.Goals, vm.state.value.draft.step)
        send(OnboardingUiAction.Goal(LearningGoal.Study))
        send(OnboardingUiAction.Goal(LearningGoal.Work))
        send(OnboardingUiAction.Continue)
        send(OnboardingUiAction.Interest(LearningInterest.Tech))
        send(OnboardingUiAction.Interest(LearningInterest.Music))
        send(OnboardingUiAction.Back)
        assertEquals(2, vm.state.value.draft.answers.goals.size)
        send(OnboardingUiAction.Continue)
        assertEquals(2, vm.state.value.draft.answers.interests.size)
        send(OnboardingUiAction.Continue)
        send(OnboardingUiAction.Continue)
        assertEquals(OnboardingStep.Time, vm.state.value.draft.step)
        val restored = SavedStateHandle(mapOf("draft" to saved.get<String>("draft")))
        vm = OnboardingViewModel(restored)
        dispatcher.scheduler.runCurrent()
        assertEquals(Language.KOREAN, vm.state.value.selectedLanguage)
        assertEquals(ProficiencyLevel.Unknown, vm.state.value.draft.answers.level)
        send(OnboardingUiAction.Time(DailyStudyDuration.Ten))
        repeat(2) { send(OnboardingUiAction.Continue) }
        assertEquals(OnboardingStep.Plan, vm.state.value.draft.step)
        repeat(2) { send(OnboardingUiAction.Continue) }
        send(OnboardingUiAction.Select("es"))
        assertTrue(vm.state.value.completed)
        assertEquals(Language.KOREAN, vm.state.value.selectedLanguage)
    }

    @Test fun invalidDraftCannotSkipRequiredAnswers() {
        assertNull(OnboardingDraft.decode(OnboardingDraft(OnboardingStep.Plan).encode()))
        assertNull(OnboardingDraft.decode("invalid"))
    }

    @Test fun unsupportedRestoredLanguageCannotSkipOnboarding() {
        val restored = SavedStateHandle(mapOf("language" to "kk", "completed" to true))
        assertEquals(OnboardingUiState(), OnboardingViewModel(restored).state.value)
    }
}
