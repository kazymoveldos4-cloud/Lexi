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
import androidx.compose.ui.unit.sp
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
    Box(Modifier.fillMaxSize().drawBehind {
        drawRect(Brush.verticalGradient(listOf(top.value, palette.background), endY = size.height * LexiGradient.fadeEnd))
    }) {
        CompositionLocalProvider(LocalContentColor provides palette.ink) { content(palette) }
    }
}

@Composable
fun MascotPicker(
    initial: MascotChoice, onConfirm: (MascotChoice) -> Unit, onBack: () -> Unit,
    saving: Boolean = false, error: Boolean = false,
    progress: String? = null, logout: (() -> Unit)? = null,
    characterOnly: Boolean = false, confirmLabel: String? = null,
    onSettled: ((MascotChoice) -> Unit)? = null,
) {
    val types = MascotType.entries
    val pager = rememberPagerState(initialPage = types.size * 1000 + initial.type.ordinal) {
        types.size * 2001
    }
    val scope = rememberCoroutineScope()
    var theme by rememberSaveable { mutableStateOf(initial.theme) }
    val choice = MascotChoice(types[pager.currentPage % types.size], theme)
    LaunchedEffect(pager.settledPage, theme) {
        val settled = types[pager.settledPage % types.size]
        val updated = MascotChoice(settled, theme)
        if (updated != initial) onSettled?.invoke(updated)
    }
    fun select(index: Int) {
        val target = nearestMascotPage(pager.currentPage, index, types.size)
            .coerceIn(0, pager.pageCount - 1)
        scope.launch {
            if (android.animation.ValueAnimator.areAnimatorsEnabled())
                pager.animateScrollToPage(target, animationSpec = spring(.9f, 310f))
            else pager.scrollToPage(target)
        }
    }
    MascotAtmosphere(choice) { palette ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 24.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onBack, enabled = !saving) {
                    Text(stringResource(R.string.v4_mascot_picker_back), color = palette.ink)
                }
                if (logout != null) TextButton(logout, enabled = !saving) { Text("Шығу", color = palette.ink) }
                if (progress != null) Text(progress, style = LexiType.label)
            }
            Text(stringResource(R.string.v4_mascot_picker_title), Modifier.padding(16.dp).semantics { heading() }, style = LexiType.heading.copy(fontSize = 30.sp, lineHeight = 38.sp))
            BoxWithConstraints(Modifier.widthIn(max = 510.dp).fillMaxWidth().padding(vertical = 48.dp)) {
                HorizontalPager(pager, Modifier.fillMaxWidth().testTag("mascot-pager"),
                    contentPadding = PaddingValues(horizontal = maxWidth * .25f),
                    userScrollEnabled = !saving,
                    flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = spring(.82f, 340f))) { index ->
                    val active = index == pager.settledPage
                    val controller = remember(index) { MascotAnimationController() }
                    LaunchedEffect(active) {
                        controller.send(if (active) MascotEvent.Selected else MascotEvent.Reset)
                    }
                    LexiMascot(types[index % types.size], Modifier.fillMaxWidth().heightIn(max = 330.dp).aspectRatio(1f)
                        .graphicsLayer {
                            val offset = ((pager.currentPage - index) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                            scaleX = 1.18f - .66f * abs(offset)
                            scaleY = scaleX
                            translationX = offset * size.width * .25f
                            alpha = 1f - abs(offset) * .4f
                        }, controller, active = active, onTap = {
                            if (!saving) {
                                if (active) controller.send(MascotEvent.Tap) else select(index % types.size)
                            }
                        })
                }
            }
            Text(choice.type.name, Modifier.padding(bottom = 8.dp), style = LexiType.display.copy(fontSize = 42.sp, lineHeight = 52.sp))
            Row {
                types.forEachIndexed { i, type ->
                    val current = choice.type == type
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
            LexiPrimaryButton(confirmLabel ?: stringResource(R.string.v4_mascot_picker_save), { onConfirm(choice) }, Modifier.padding(horizontal = 24.dp, vertical = 48.dp).heightIn(min = 62.dp),
                enabled = !saving && !pager.isScrollInProgress, loading = saving,
                fill = palette.ink, foreground = palette.background)
        }
    }
}

internal fun nearestMascotPage(page: Int, index: Int, count: Int): Int {
    val forward = (index - page % count + count) % count
    return page + if (forward > count / 2) forward - count else forward
}
