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
        send(OnboardingUiAction.Select("es"))
        val restored = SavedStateHandle(mapOf(
            "language" to saved.get<String>("language"),
            "completed" to saved.get<Boolean>("completed"),
        ))
        assertEquals(OnboardingUiState(Language.KOREAN, true), OnboardingViewModel(restored).state.value)
    }

    @Test fun unsupportedRestoredLanguageCannotSkipOnboarding() {
        val restored = SavedStateHandle(mapOf("language" to "kk", "completed" to true))
        assertEquals(OnboardingUiState(), OnboardingViewModel(restored).state.value)
    }
}
