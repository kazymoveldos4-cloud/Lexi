package kz.lexi.core.designsystem

import androidx.compose.ui.res.stringResource

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch

@Immutable
data class MascotChoice(val type: MascotType = MascotType.Ocean, val theme: MascotTheme = MascotTheme.System)

@Composable
internal fun MascotChoice.isDark() = when (theme) {
    MascotTheme.Light -> false
    MascotTheme.Dark -> true
    MascotTheme.System -> isSystemInDarkTheme()
}

@Composable
fun MascotAtmosphere(choice: MascotChoice, content: @Composable (MascotPalette) -> Unit) {
    val dark = choice.isDark()
    val palette = MascotPalette.of(choice.type, dark)
    val top = animateColorAsState(palette.top, tween(LexiMotion.Carousel), label = "sky")
    val accent = animateColorAsState(palette.accent, tween(LexiMotion.Carousel), label = "glow")
    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.verticalGradient(listOf(top.value, palette.background), endY = size.height * .65f))
        drawRect(Brush.radialGradient(listOf(accent.value.copy(alpha = .17f), Color.Transparent),
            Offset(size.width * .5f, size.height * .4f), radius = size.width * .6f))
    }) {
        CompositionLocalProvider(LocalContentColor provides palette.ink) { content(palette) }
    }
}

@Composable
fun MascotPicker(
    initial: MascotChoice, onConfirm: (MascotChoice) -> Unit, onBack: () -> Unit,
    saving: Boolean = false, error: Boolean = false,
    characterOnly: Boolean = false, confirmLabel: String? = null,
    onSettled: ((MascotChoice) -> Unit)? = null,
) {
    val types = MascotType.entries
    val pager = rememberPagerState(initialPage = initial.type.ordinal) { types.size }
    val scope = rememberCoroutineScope()
    var theme by rememberSaveable { mutableStateOf(initial.theme) }
    val choice = MascotChoice(types[pager.currentPage], theme)
    LaunchedEffect(pager.settledPage) {
        if (characterOnly && types[pager.settledPage] != initial.type)
            onSettled?.invoke(initial.copy(type = types[pager.settledPage]))
    }
    fun select(index: Int) {
        scope.launch { pager.animateScrollToPage(index, animationSpec = spring(.78f, 280f)) }
    }
    MascotAtmosphere(choice) { palette ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            TextButton(onBack, Modifier.align(Alignment.Start).padding(start = 12.dp), enabled = !saving) {
                Text(stringResource(R.string.v4_mascot_picker_back), color = palette.ink)
            }
            Text(stringResource(R.string.v4_mascot_picker_title), Modifier.padding(16.dp).semantics { heading() }, style = LexiType.heading)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                HorizontalPager(pager, Modifier.fillMaxWidth().testTag("mascot-pager"),
                    contentPadding = PaddingValues(horizontal = maxWidth * .18f),
                    userScrollEnabled = !saving,
                    flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = spring(.82f, 340f))) { index ->
                    val active = index == pager.settledPage
                    val controller = remember(index) { MascotAnimationController() }
                    LaunchedEffect(active) {
                        controller.send(if (active) MascotEvent.Selected else MascotEvent.Reset)
                    }
                    LexiMascot(types[index], Modifier.fillMaxWidth().heightIn(max = 330.dp).aspectRatio(1f)
                        .graphicsLayer {
                            val offset = ((pager.currentPage - index) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                            scaleX = 1f - .32f * abs(offset)
                            scaleY = scaleX
                            rotationY = -28f * offset
                            cameraDistance = 18f * density
                            translationX = offset * size.width * .21f
                            alpha = 1f - abs(offset) * .4f
                        }, controller, active = active, onTap = {
                            if (!saving) {
                                if (active) controller.send(MascotEvent.Tap) else select(index)
                            }
                        })
                }
            }
            Text(choice.type.name, style = LexiType.display)
            Row {
                types.forEachIndexed { i, type ->
                    val current = pager.currentPage == i
                    Box(Modifier.size(48.dp).clip(CircleShape).semantics { selected = current; contentDescription = type.name }
                        .clickable(enabled = !saving) { select(i) }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(if (current) 19.dp else 10.dp)
                            .border(1.dp, palette.ink, CircleShape).background(type.accent, CircleShape))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            if (!characterOnly) {
                Text(stringResource(R.string.v4_mascot_picker_appearance), style = LexiType.label)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MascotTheme.entries.forEach { mode ->
                        val current = mode == theme
                        Surface(onClick = { theme = mode }, enabled = !saving, shape = LexiShapes.pill,
                            color = if (current) palette.ink else palette.background,
                            contentColor = if (current) palette.background else palette.ink,
                            modifier = Modifier.semantics { selected = current }) {
                            Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                                Text(when (mode) {
                                    MascotTheme.System -> stringResource(R.string.v4_mascot_picker_system)
                                    MascotTheme.Light -> stringResource(R.string.v4_mascot_picker_light)
                                    MascotTheme.Dark -> stringResource(R.string.v4_mascot_picker_dark)
                                }, style = LexiType.label)
                            }
                        }
                    }
                }
            }
            if (error) Text(stringResource(R.string.v4_mascot_picker_failure), Modifier.padding(16.dp))
            LexiPrimaryButton(confirmLabel ?: stringResource(R.string.v4_mascot_picker_save), { onConfirm(choice) }, Modifier.padding(24.dp),
                enabled = !saving && !pager.isScrollInProgress, loading = saving,
                fill = palette.ink, foreground = palette.background)
        }
    }
}
