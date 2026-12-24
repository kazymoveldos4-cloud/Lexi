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
    Surface(color = LexiColors.Canvas) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            val viewport = maxHeight
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = viewport).padding(horizontal = LexiSpace.screen, vertical = LexiSpace.s32),
            ) {
                Text("lexi.", style = LexiType.display.copy(fontSize = 32.sp, lineHeight = 42.sp))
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
            shape = LexiShapes.hero, color = LexiColors.Lime,
        ) {
            BoxWithConstraints {
                LexiAnimatedSticker(Sticker.Speech, StickerMotion.Bounce,
                    Modifier.align(Alignment.Center).offset(y = -maxHeight * .06f),
                    size = maxHeight * .62f, description = null)
                LexiSticker(Sticker.Pencil, Modifier.align(Alignment.BottomEnd).padding(LexiSpace.s20),
                    size = maxHeight * .26f, description = null)
            }
        }
        Spacer(Modifier.height(LexiSpace.s32))
        Text(stringResource(R.string.intro_title), Modifier.alpha(reveal.value).semantics { heading() },
            style = LexiType.display.copy(fontSize = 32.sp, lineHeight = 42.sp))
        Spacer(Modifier.height(LexiSpace.s12))
        Text(stringResource(R.string.intro_body), color = LexiColors.Muted, style = LexiType.body)
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(LexiSpace.s24))
        LexiPrimaryButton(stringResource(R.string.start), onContinue)
    }
}

private val names = mapOf(
    Language.ENGLISH to "English", Language.SPANISH to "Español",
    Language.GERMAN to "Deutsch", Language.FRENCH to "Français",
    Language.TURKISH to "Türkçe", Language.KOREAN to "한국어",
)

@Composable
fun LanguageScreen(state: OnboardingUiState, send: (OnboardingUiAction) -> Unit) {
    Intro {
        Surface(Modifier.fillMaxWidth().heightIn(max = 280.dp).aspectRatio(345f / 235f),
            shape = LexiShapes.hero, color = LexiColors.Lilac) {
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                LexiSticker(Sticker.Book, size = maxHeight * .75f, description = null)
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
                            color = if (selected) LexiColors.selected else LexiColors.panel,
                        ) {
                            Box(Modifier.selectable(selected, enabled = !state.completed, role = Role.RadioButton) {
                                send(OnboardingUiAction.Select(language.code))
                            }.heightIn(min = 56.dp).padding(horizontal = LexiSpace.s12, vertical = LexiSpace.s8),
                                contentAlignment = Alignment.CenterStart) {
                                Text(names.getValue(language), style = LexiType.body, fontWeight = FontWeight.Bold)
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
