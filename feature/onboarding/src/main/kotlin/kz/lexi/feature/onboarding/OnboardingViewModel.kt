package kz.lexi.feature.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Language
import kz.lexi.core.presentation.UiAction
import kz.lexi.core.presentation.UiState

enum class OnboardingStep { Language, Level, Goals, Interests, Time, Character, Style, Plan }
enum class ProficiencyLevel { A1, A2, B1, B2, C1, C2, Unknown }
enum class LearningGoal { Study, Work, Travel, Move, Exam, Conversation, Growth }
enum class LearningInterest { Tech, Business, Science, Education, Movies, Music, Sport, Travel, Culture, Games, Life, Food }
enum class DailyStudyDuration(val minutes: Int) { Five(5), Ten(10), Fifteen(15), Twenty(20), Thirty(30) }

data class LearningPreferences(
    val language: Language? = null,
    val level: ProficiencyLevel? = null,
    val goals: Set<LearningGoal> = emptySet(),
    val interests: Set<LearningInterest> = emptySet(),
    val time: DailyStudyDuration? = null,
    val choice: MascotChoice = MascotChoice(),
) {
    val valid get() = language != null && language in Language.studyLanguages &&
        level != null && goals.isNotEmpty() && time != null
}

data class OnboardingDraft(
    val step: OnboardingStep = OnboardingStep.Language,
    val answers: LearningPreferences = LearningPreferences(),
) {
    val ready get() = when (step) {
        OnboardingStep.Language -> answers.language != null && answers.language in Language.studyLanguages
        OnboardingStep.Level -> answers.level != null
        OnboardingStep.Goals -> answers.goals.isNotEmpty()
        OnboardingStep.Time -> answers.time != null
        OnboardingStep.Plan -> answers.valid
        else -> true
    }

    // Only closed enum names and supported language codes enter this versioned record.
    fun encode() = with(answers) {
        listOf("1", step.name, language?.code.orEmpty(), level?.name.orEmpty(),
            goals.sortedBy { it.name }.joinToString(","), interests.sortedBy { it.name }.joinToString(","),
            time?.name.orEmpty(), choice.type.name, choice.theme.name).joinToString("|")
    }

    companion object {
        fun decode(raw: String?): OnboardingDraft? {
            if (raw == null) return null
            return try {
                val v = raw.split('|')
                require(v.size == 9 && v[0] == "1")
                val draft = OnboardingDraft(OnboardingStep.valueOf(v[1]), LearningPreferences(
                    Language.studyLanguages.find { it.code == v[2] },
                    v[3].takeIf { it.isNotEmpty() }?.let(ProficiencyLevel::valueOf),
                    v[4].split(',').filter(String::isNotEmpty).map(LearningGoal::valueOf).toSet(),
                    v[5].split(',').filter(String::isNotEmpty).map(LearningInterest::valueOf).toSet(),
                    v[6].takeIf { it.isNotEmpty() }?.let(DailyStudyDuration::valueOf),
                    MascotChoice(MascotType.valueOf(v[7]), MascotTheme.valueOf(v[8])),
                ))
                draft.takeIf { it.encode() == raw && OnboardingStep.entries.take(it.step.ordinal)
                    .all { step -> it.copy(step = step).ready } }
            } catch (_: IllegalArgumentException) { null }
        }
    }
}

interface OnboardingRepository {
    suspend fun load(): OnboardingDraft?
    suspend fun save(draft: OnboardingDraft, submit: Boolean): Boolean
}

data class OnboardingUiState(
    val draft: OnboardingDraft = OnboardingDraft(),
    val loading: Boolean = false,
    val saving: Boolean = false,
    val failed: Boolean = false,
    val completed: Boolean = false,
    val invalidSelection: Boolean = false,
) : UiState {
    val selectedLanguage get() = draft.answers.language
}

sealed interface OnboardingUiAction : UiAction {
    data class Select(val code: String) : OnboardingUiAction
    data class Level(val value: ProficiencyLevel) : OnboardingUiAction
    data class Goal(val value: LearningGoal) : OnboardingUiAction
    data class Interest(val value: LearningInterest) : OnboardingUiAction
    data class Time(val value: DailyStudyDuration) : OnboardingUiAction
    data class Group(val members: Set<LearningInterest>) : OnboardingUiAction
    data class ConfirmAppearance(val value: MascotChoice) : OnboardingUiAction
    data class Appearance(val value: MascotChoice) : OnboardingUiAction
    data object Continue : OnboardingUiAction
    data object Back : OnboardingUiAction
    data object Retry : OnboardingUiAction
    data object Skip : OnboardingUiAction
}

sealed interface OnboardingEffect {
    data object Exit : OnboardingEffect
    data class Submitted(val language: Language) : OnboardingEffect
}

private fun <T> Set<T>.toggle(value: T) = if (value in this) this - value else this + value

class OnboardingViewModel(
    private val saved: SavedStateHandle,
    private val repository: OnboardingRepository? = null,
) : ViewModel() {
    private val mutable = MutableStateFlow(OnboardingUiState(loading = repository != null))
    val state = mutable.asStateFlow()
    private val events = Channel<OnboardingEffect>(Channel.BUFFERED)
    val effects = events.receiveAsFlow()
    private val actions = Channel<OnboardingUiAction>(Channel.UNLIMITED)

    init {
        viewModelScope.launch {
            restore()
            for (action in actions) {
                if (mutable.value.loading) {
                    if (action == OnboardingUiAction.Retry) restore()
                } else reduce(action)
            }
        }
    }

    private suspend fun restore() {
        try {
            val restored = if (repository == null) OnboardingDraft.decode(saved["draft"]) else repository.load()
            mutable.value = OnboardingUiState(when (restored?.step) {
                OnboardingStep.Style -> restored.copy(step = OnboardingStep.Character)
                else -> restored ?: OnboardingDraft()
            })
        } catch (_: IOException) { mutable.value = OnboardingUiState(loading = true, failed = true) }
    }

    fun onAction(action: OnboardingUiAction) { actions.trySend(action) }

    private suspend fun reduce(action: OnboardingUiAction) {
        val old = state.value
        if (old.completed) return
        val d = old.draft
        val a = d.answers
        val index = d.step.ordinal
        val submit = action == OnboardingUiAction.Continue && d.step == OnboardingStep.Plan
        val next = when (action) {
            OnboardingUiAction.Back -> if (index == 0) {
                events.send(OnboardingEffect.Exit)
                return
            } else d.copy(step = if (d.step == OnboardingStep.Plan) OnboardingStep.Character else OnboardingStep.entries[index - 1])
            OnboardingUiAction.Continue -> {
                if (!d.ready) {
                    mutable.value = old.copy(invalidSelection = true)
                    return
                }
                if (submit) d else d.copy(step = if (d.step == OnboardingStep.Character) OnboardingStep.Plan else OnboardingStep.entries[index + 1])
            }
            OnboardingUiAction.Skip -> if (d.step == OnboardingStep.Interests)
                d.copy(step = OnboardingStep.Time, answers = a.copy(interests = emptySet())) else return
            is OnboardingUiAction.ConfirmAppearance -> if (d.step == OnboardingStep.Character)
                d.copy(step = OnboardingStep.Plan, answers = a.copy(choice = action.value)) else return
            OnboardingUiAction.Retry -> d
            else -> d.copy(answers = when (action) {
                is OnboardingUiAction.Select -> a.copy(language = Language.fromCode(action.code)?.takeIf { it in Language.studyLanguages })
                is OnboardingUiAction.Level -> a.copy(level = action.value)
                is OnboardingUiAction.Goal -> a.copy(goals = a.goals.toggle(action.value))
                is OnboardingUiAction.Group -> a.copy(interests = if (action.members.any(a.interests::contains))
                    a.interests - action.members else a.interests + action.members)
                is OnboardingUiAction.Interest -> a.copy(interests = a.interests.toggle(action.value))
                is OnboardingUiAction.Time -> a.copy(time = action.value)
                is OnboardingUiAction.Appearance -> a.copy(choice = action.value)
                else -> return
            })
        }
        mutable.value = old.copy(saving = true)
        val ok = try { repository?.save(next, submit) ?: true } catch (_: IOException) { false }
        if (!ok) {
            mutable.value = old.copy(failed = true, saving = false)
            return
        }
        if (repository == null) saved["draft"] = next.encode()
        mutable.value = OnboardingUiState(next, completed = submit)
        if (submit) events.send(OnboardingEffect.Submitted(requireNotNull(a.language)))
    }
}
