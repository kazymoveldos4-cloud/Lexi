package kz.lexi.feature.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Language
import kz.lexi.feature.onboarding.OnboardingUiAction as Action

@Composable
fun PersonalizedOnboarding(state: OnboardingUiState, editing: Boolean, send: (Action) -> Unit, logout: (() -> Unit)? = null) {
    val draft = state.draft
    val a = draft.answers
    val step = draft.step
    val plan = step == OnboardingStep.Plan
    val type = a.choice.type
    val progress = "${if (plan) 7 else step.ordinal + 1} / 7"
    val dark = when (a.choice.theme) {
        MascotTheme.System -> isSystemInDarkTheme()
        MascotTheme.Dark -> true
        MascotTheme.Light -> false
    }
    val background = if (dark) Color(0xFF101010) else Color.White
    val field = if (dark) Color(0xFF242424) else Color(0xFFF2F3F5)
    val selected = if (dark) Color(0xFF163453) else Color(0xFFEAF4FF)
    val accent = Color(0xFF087FFF)
    val gradient = when (type) {
        MascotType.Ocean -> Triple(0xFFBADBFF, 0xFF0E2F53, 0xFF087FFF)
        MascotType.Bloom -> Triple(0xFFFCCDE2, 0xFF502136, 0xFFF34B99)
        MascotType.Mint -> Triple(0xFFC7EFDA, 0xFF1B432E, 0xFF36C77B)
        MascotType.Sunny -> Triple(0xFFFFF0C9, 0xFF53441D, 0xFFFFC83D)
        MascotType.Luna -> Triple(0xFFE1CFFB, 0xFF35234E, 0xFF9455EF)
    }
    val top = if (!plan) background else Color(if (dark) gradient.second else gradient.first)
    LexiTheme(a.choice) {
        CompositionLocalProvider(LocalContentColor provides if (dark) Color.White else Color(0xFF101010)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to top, .65f to background, 1f to background)), contentAlignment = Alignment.TopCenter) {
                val height = maxHeight
                if (state.loading) {
                    if (state.failed) LexiErrorState(stringResource(R.string.plan_error), { send(Action.Retry) })
                    else LexiLoadingState()
                } else if (step == OnboardingStep.Character || step == OnboardingStep.Style) {
                    MascotPicker(a.choice, onConfirm = { send(Action.ConfirmAppearance(it)) },
                        onBack = { send(Action.Back) }, progress = "6 / 7", logout = logout,
                        saving = state.saving, error = state.failed, onSettled = { send(Action.Appearance(it)) })
                } else key(step) {
                    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .heightIn(min = height)) {
                        Box {
                            EntryHeader(!state.saving, { send(Action.Back) }, if (plan) type else null)
                            if (logout != null) TextButton(logout, Modifier.align(Alignment.TopEnd),
                                enabled = !state.saving) { Text("Шығу", color = Color.White) }
                        }
                        Column(Modifier.padding(horizontal = 24.dp)) {
                            Text(progress, Modifier.align(Alignment.End).padding(top = 4.dp), style = LexiType.label,
                                color = Adaptive.supporting)
                            val title = when (step) {
                                OnboardingStep.Language -> "Қай тілді үйренгің келеді?"
                                OnboardingStep.Level -> "Тіл деңгейің қандай?"
                                OnboardingStep.Goals -> "Не үшін тіл үйренесің?"
                                OnboardingStep.Interests -> "Не қызықтырады?"
                                OnboardingStep.Time -> "Күніне қанша уақыт бөлесің?"
                                else -> "Жеке жоспарың дайын!"
                            }
                            Text(title, Modifier.semantics { heading() }, style = LexiType.heading.copy(
                                fontSize = 27.sp, lineHeight = 32.sp))
                            Spacer(Modifier.height(if (step == OnboardingStep.Level) 28.dp else 22.dp))
                            if (plan) Summary(a, field, selected) else Options(draft, field, selected, send)
                            if (state.failed) LexiErrorState(stringResource(R.string.plan_error), { send(Action.Retry) })
                        }
                        Spacer(Modifier.weight(1f))
                        LexiPrimaryButton(stringResource(when {
                            !plan -> R.string.proceed
                            editing -> R.string.plan_apply
                            else -> R.string.plan_start
                        }), { send(Action.Continue) }, Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                            enabled = draft.ready && !state.saving && !state.completed,
                            fill = if (plan) Color(gradient.third) else accent,
                            foreground = if (plan && type in listOf(MascotType.Mint, MascotType.Sunny)) Color.Black else Color.White)
                        if (step == OnboardingStep.Interests) TextButton({ send(Action.Skip) },
                            Modifier.align(Alignment.CenterHorizontally), enabled = !state.saving) {
                            Text(stringResource(R.string.plan_skip))
                        } else Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

private val levels = listOf("A1 · Бастапқы", "A2 · Негізгі", "B1 · Орташа", "B2 · Ортадан жоғары",
    "C1 · Жоғары", "C2 · Еркін", "Деңгейімді білмеймін")

// Preserve the individual values of previously stored interests until the group is edited.
private val groups = listOf(
    "IT және ғылым" to setOf(LearningInterest.Tech, LearningInterest.Science),
    "Бизнес" to setOf(LearningInterest.Business),
    "Білім" to setOf(LearningInterest.Education),
    "Кино және музыка" to setOf(LearningInterest.Movies, LearningInterest.Music),
    "Спорт және ойындар" to setOf(LearningInterest.Sport, LearningInterest.Games),
    "Саяхат және мәдениет" to setOf(LearningInterest.Travel, LearningInterest.Culture),
    "Күнделікті өмір және тағам" to setOf(LearningInterest.Life, LearningInterest.Food),
)

@Composable
private fun Options(d: OnboardingDraft, field: Color, active: Color, send: (Action) -> Unit) {
    val a = d.answers
    val multi = d.step == OnboardingStep.Goals || d.step == OnboardingStep.Interests
    val labels = when (d.step) {
        OnboardingStep.Language -> stringArrayResource(R.array.plan_languages).toList()
        OnboardingStep.Level -> levels
        OnboardingStep.Goals -> stringArrayResource(R.array.plan_goals).map { if (it == "Шетелге көшу") "Көшу" else it }
        OnboardingStep.Interests -> groups.map { it.first }
        OnboardingStep.Time -> DailyStudyDuration.entries.map { stringResource(R.string.plan_minutes, it.minutes) }
        else -> return
    }
    Column(if (multi) Modifier else Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, label ->
            val (selected, action) = when (d.step) {
                OnboardingStep.Language -> Language.studyLanguages[i].let { (a.language == it) to Action.Select(it.code) }
                OnboardingStep.Level -> ProficiencyLevel.entries[i].let { (a.level == it) to Action.Level(it) }
                OnboardingStep.Goals -> LearningGoal.entries[i].let { (it in a.goals) to Action.Goal(it) }
                OnboardingStep.Interests -> groups[i].second.let { it.any(a.interests::contains) to Action.Group(it) }
                OnboardingStep.Time -> DailyStudyDuration.entries[i].let { (a.time == it) to Action.Time(it) }
                else -> error("Unexpected step")
            }
            val input = if (multi) Modifier.toggleable(selected, role = Role.Checkbox) { send(action) }
                else Modifier.selectable(selected, role = Role.RadioButton) { send(action) }
            OptionRow(label, selected, field, active, input, true, d.step == OnboardingStep.Language)
        }
    }
}

@Composable
private fun OptionRow(label: String, selected: Boolean, field: Color, active: Color,
    modifier: Modifier = Modifier, indicator: Boolean = false, tall: Boolean = false) {
    val fill by animateColorAsState(if (selected) active else field, tween(LexiMotion.Tab))
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = fill,
        contentColor = LocalContentColor.current, border = if (selected) BorderStroke(1.5.dp, Color(0xFF087FFF)) else null) {
        Row(modifier.heightIn(min = if (tall) 54.dp else 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = LexiType.button.copy(fontSize = 16.sp))
            if (indicator) Box(Modifier.size(16.dp).border(1.5.dp, if (selected) Color(0xFF087FFF)
                else Adaptive.supporting, androidx.compose.foundation.shape.CircleShape)
                .background(if (selected) Color(0xFF087FFF) else Color.Transparent, androidx.compose.foundation.shape.CircleShape))
        }
    }
}

@Composable
private fun Summary(a: LearningPreferences, field: Color, active: Color) {
    val language = stringArrayResource(R.array.plan_languages)[Language.studyLanguages.indexOf(a.language)]
    val goals = stringArrayResource(R.array.plan_goals)
    val interests = stringArrayResource(R.array.plan_interests)
    val topics = a.interests.sortedBy { it.ordinal }.joinToString { interests[it.ordinal] }
    val values = listOf("Тіл: $language", "Деңгей: ${levels[requireNotNull(a.level).ordinal].substringBefore(" ·")}",
        "Мақсат: " + a.goals.sortedBy { it.ordinal }.joinToString { goals[it.ordinal] },
        "Қызығушылық: " + topics.ifEmpty { stringResource(R.string.plan_none) },
        "Күніне ${requireNotNull(a.time).minutes} минут", "Серік: ${a.choice.type.name}")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEachIndexed { i, value -> OptionRow(value, i == 0, field, active) }
    }
}
