package kz.lexi.feature.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.lexi.core.designsystem.*
import kz.lexi.core.model.Language

@Composable
private fun Intro(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Adaptive.Canvas) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            val viewport = maxHeight
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = viewport).padding(horizontal = LexiSpace.screen, vertical = LexiSpace.s32),
            ) {
                Text(stringResource(R.string.v4_intro_screens_brand), style = LexiType.display.copy(fontSize = 32.sp, lineHeight = 42.sp))
                Spacer(Modifier.height(LexiSpace.s16))
                content()
            }
        }
    }
}

@Composable
fun LexiWelcomeScreen(onContinue: () -> Unit) {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(LexiMotion.Screen)) }
    Intro {
        Surface(
            Modifier.fillMaxWidth().heightIn(max = 380.dp).aspectRatio(1f).alpha(reveal.value),
            shape = LexiShapes.hero, color = Adaptive.Lime,
        ) {
            BoxWithConstraints {
                LexiMascot(MascotType.Ocean, Modifier.align(Alignment.Center).size(maxHeight * .82f))
            }
        }
        Spacer(Modifier.height(LexiSpace.s32))
        Text(stringResource(R.string.intro_title), Modifier.alpha(reveal.value).semantics { heading() },
            style = LexiType.display.copy(fontSize = 32.sp, lineHeight = 42.sp))
        Spacer(Modifier.height(LexiSpace.s12))
        Text(stringResource(R.string.intro_body), color = Adaptive.Muted, style = LexiType.body)
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(LexiSpace.s24))
        LexiPrimaryButton(stringResource(R.string.start), onContinue)
    }
}

private val names = mapOf(
    Language.ENGLISH to R.string.v4_intro_screens_en, Language.SPANISH to R.string.v4_intro_screens_es,
    Language.GERMAN to R.string.v4_intro_screens_de, Language.FRENCH to R.string.v4_intro_screens_fr,
    Language.TURKISH to R.string.v4_intro_screens_tr, Language.KOREAN to R.string.v4_intro_screens_ko,
)

@Composable
fun LanguageScreen(state: OnboardingUiState, send: (OnboardingUiAction) -> Unit) {
    Intro {
        Surface(Modifier.fillMaxWidth().heightIn(max = 280.dp).aspectRatio(345f / 235f),
            shape = LexiShapes.hero, color = Adaptive.Lilac) {
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                LexiMascot(MascotType.Ocean, Modifier.size(maxHeight * .75f))
            }
        }
        Spacer(Modifier.height(LexiSpace.s32))
        Text(stringResource(R.string.choose), Modifier.semantics { heading() }, style = LexiType.heading)
        Spacer(Modifier.height(LexiSpace.s20))
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Language.studyLanguages.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(LexiSpace.s8)) {
                    pair.forEach { language ->
                        val selected = state.selectedLanguage == language
                        Surface(
                            Modifier.weight(1f).fillMaxHeight(), shape = LexiShapes.card,
                            color = if (selected) Adaptive.selected else Adaptive.panel,
                        ) {
                            Box(Modifier.selectable(selected, enabled = !state.completed, role = Role.RadioButton) {
                                send(OnboardingUiAction.Select(language.code))
                            }.heightIn(min = 56.dp).padding(horizontal = LexiSpace.s12, vertical = LexiSpace.s8),
                                contentAlignment = Alignment.CenterStart) {
                                Text(stringResource(names.getValue(language)), style = LexiType.body, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(LexiSpace.s24))
        LexiPrimaryButton(stringResource(R.string.proceed), { send(OnboardingUiAction.Continue) },
            enabled = state.selectedLanguage != null && !state.completed)
    }
}
