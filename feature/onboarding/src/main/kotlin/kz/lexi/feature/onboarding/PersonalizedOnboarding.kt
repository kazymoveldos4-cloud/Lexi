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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Language
import kz.lexi.feature.onboarding.OnboardingUiAction as Action

@Composable
fun PersonalizedOnboarding(state: OnboardingUiState, editing: Boolean, send: (Action) -> Unit) {
    val draft = state.draft
    val a = draft.answers
    val step = draft.step
    LexiTheme(a.choice) {
        MascotAtmosphere(a.choice) {
            Column(if (editing) Modifier.fillMaxSize() else Modifier.fillMaxSize().safeDrawingPadding()) {
                if (state.loading) {
                    if (state.failed) LexiErrorState(stringResource(R.string.plan_error), { send(Action.Retry) })
                    else LexiLoadingState()
                    return@Column
                }
                val progress = stringResource(R.string.plan_step, step.ordinal + 1)
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(progress, style = LexiType.label)
                    Spacer(Modifier.width(16.dp))
                    LexiProgressBar((step.ordinal + 1) / 8f, progress, Modifier.weight(1f), track = Adaptive.panel)
                }
                if (step == OnboardingStep.Character) {
                    MascotPicker(a.choice, onConfirm = {
                        send(Action.Appearance(it))
                        send(Action.Continue)
                    }, onBack = { send(Action.Back) }, characterOnly = true,
                        saving = state.saving, error = state.failed, confirmLabel = stringResource(R.string.proceed),
                        onSettled = { send(Action.Appearance(it)) })
                } else key(step) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton({ send(Action.Back) }, enabled = !state.saving) {
                                Text(stringResource(R.string.plan_back))
                            }
                            Spacer(Modifier.weight(1f))
                            LexiMascot(a.choice.type, Modifier.size(if (step == OnboardingStep.Plan) 100.dp else 72.dp))
                        }
                        Text(stringArrayResource(R.array.plan_titles)[step.ordinal],
                            Modifier.semantics { heading() }, style = LexiType.heading)
                        if (step == OnboardingStep.Plan) Summary(a) else Options(draft, send)
                        if (state.failed) LexiErrorState(stringResource(R.string.plan_error), { send(Action.Retry) })
                        LexiPrimaryButton(stringResource(when {
                            step != OnboardingStep.Plan -> R.string.proceed
                            editing -> R.string.plan_apply
                            else -> R.string.plan_start
                        }), { send(Action.Continue) }, enabled = draft.ready && !state.saving && !state.completed)
                        if (step == OnboardingStep.Interests) LexiSecondaryButton(stringResource(R.string.plan_skip),
                            { send(Action.Skip) }, enabled = !state.saving)
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Options(d: OnboardingDraft, send: (Action) -> Unit) {
    val a = d.answers
    val multi = d.step == OnboardingStep.Goals || d.step == OnboardingStep.Interests
    if (multi) Text(stringResource(R.string.plan_multi))
    if (d.step == OnboardingStep.Level) Text(stringResource(R.string.plan_self))
    val titles = when (d.step) {
        OnboardingStep.Language -> stringArrayResource(R.array.plan_native).toList()
        OnboardingStep.Level -> stringArrayResource(R.array.plan_levels).toList()
        OnboardingStep.Goals -> stringArrayResource(R.array.plan_goals).toList()
        OnboardingStep.Interests -> stringArrayResource(R.array.plan_interests).toList()
        OnboardingStep.Time -> DailyStudyDuration.entries.map { stringResource(R.string.plan_minutes, it.minutes) }
        OnboardingStep.Style -> stringArrayResource(R.array.plan_styles).toList()
        else -> return
    }
    val subtitles = when (d.step) {
        OnboardingStep.Language -> stringArrayResource(R.array.plan_languages)
        OnboardingStep.Level -> stringArrayResource(R.array.plan_descriptions)
        else -> emptyArray()
    }
    BoxWithConstraints {
        val count = if (maxWidth >= 310.dp && LocalDensity.current.fontScale <= 1.2f) 2 else 1
        Column(if (multi) Modifier else Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            titles.indices.chunked(count).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (i in row) {
                        val (selected, action) = when (d.step) {
                            OnboardingStep.Language -> Language.studyLanguages[i].let { (a.language == it) to Action.Select(it.code) }
                            OnboardingStep.Level -> ProficiencyLevel.entries[i].let { (a.level == it) to Action.Level(it) }
                            OnboardingStep.Goals -> LearningGoal.entries[i].let { (it in a.goals) to Action.Goal(it) }
                            OnboardingStep.Interests -> LearningInterest.entries[i].let { (it in a.interests) to Action.Interest(it) }
                            OnboardingStep.Time -> DailyStudyDuration.entries[i].let { (a.time == it) to Action.Time(it) }
                            OnboardingStep.Style -> MascotTheme.entries[i].let {
                                (a.choice.theme == it) to Action.Appearance(a.choice.copy(theme = it))
                            }
                            else -> error("Unexpected step")
                        }
                        val fill by animateColorAsState(if (selected) Adaptive.selected else Adaptive.panel,
                            tween(LexiMotion.Tab))
                        val input = if (multi) Modifier.toggleable(selected, role = Role.Checkbox) { send(action) }
                            else Modifier.selectable(selected, role = Role.RadioButton) { send(action) }
                        Surface(Modifier.weight(1f).fillMaxHeight(), shape = LexiShapes.card, color = fill,
                            contentColor = Adaptive.text, border = if (selected) BorderStroke(2.dp, Adaptive.action) else null) {
                            Column(input.heightIn(min = 64.dp).padding(14.dp), verticalArrangement = Arrangement.Center) {
                                if (d.step == OnboardingStep.Style) Miniature(a.choice.type, MascotTheme.entries[i])
                                Text(titles[i], style = LexiType.button)
                                subtitles.getOrNull(i)?.let { Text(it, style = LexiType.caption, color = Adaptive.supporting) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Miniature(type: MascotType, theme: MascotTheme) {
    val dark = theme == MascotTheme.Dark || theme == MascotTheme.System && isSystemInDarkTheme()
    val palette = MascotPalette.of(type, dark)
    Column(Modifier.fillMaxWidth().background(palette.background, LexiShapes.small).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Spacer(Modifier.fillMaxWidth(.55f).height(6.dp).background(palette.ink, LexiShapes.pill))
        Spacer(Modifier.fillMaxWidth().height(32.dp).background(palette.top, LexiShapes.small))
        Spacer(Modifier.fillMaxWidth(.8f).height(8.dp).background(palette.accent, LexiShapes.pill))
    }
}

@Composable
private fun Summary(a: LearningPreferences) {
    val fields = stringArrayResource(R.array.plan_fields)
    val interests = stringArrayResource(R.array.plan_interests)
    val goals = stringArrayResource(R.array.plan_goals)
    val level = requireNotNull(a.level)
    val minutes = requireNotNull(a.time).minutes
    val recommendation = stringResource(when {
        level == ProficiencyLevel.Unknown || level == ProficiencyLevel.A1 -> R.string.plan_basic
        minutes <= 10 -> R.string.plan_short
        else -> R.string.plan_full
    })
    val topic = a.interests.minByOrNull { it.ordinal }?.let { interests[it.ordinal] }
        ?: goals[a.goals.minBy { it.ordinal }.ordinal]
    val values = listOf(
        stringArrayResource(R.array.plan_native)[Language.studyLanguages.indexOf(a.language)],
        stringArrayResource(R.array.plan_levels)[level.ordinal],
        a.goals.sortedBy { it.ordinal }.joinToString { goals[it.ordinal] },
        if (a.interests.isEmpty()) stringResource(R.string.plan_none)
        else a.interests.sortedBy { it.ordinal }.joinToString { interests[it.ordinal] },
        stringResource(R.string.plan_minutes, minutes), a.choice.type.name,
        stringArrayResource(R.array.plan_styles)[a.choice.theme.ordinal],
        recommendation + " " + stringResource(R.string.plan_examples, topic),
    )
    LexiBentoCard(Modifier.fillMaxWidth()) {
        values.forEachIndexed { i, value ->
            Text(fields[i], style = LexiType.caption, color = Adaptive.supporting)
            Text(value, style = LexiType.label)
            if (i != values.lastIndex) Spacer(Modifier.height(10.dp))
        }
    }
}
