package kz.lexi.core.designsystem

import android.animation.ValueAnimator
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

enum class Sticker(
    val id: String,
    @param:DrawableRes @get:DrawableRes val image: Int,
    @param:StringRes @get:StringRes val title: Int,
) {
    Speech("speech", R.drawable.sticker_speech, R.string.sticker_speech),
    Book("book", R.drawable.sticker_book, R.string.sticker_book),
    Owl("owl", R.drawable.sticker_owl, R.string.sticker_owl),
    Drop("drop", R.drawable.sticker_drop, R.string.sticker_drop),
    Pencil("pencil", R.drawable.sticker_pencil, R.string.sticker_pencil),
    Star("star", R.drawable.sticker_star, R.string.sticker_star),
    Clock("clock", R.drawable.sticker_clock, R.string.sticker_clock),
    Globe("globe", R.drawable.sticker_globe, R.string.sticker_globe),
    Trophy("trophy", R.drawable.sticker_trophy, R.string.sticker_trophy),
}

enum class StickerMotion { Bounce, RewardPop }

@Composable
fun LexiSticker(
    sticker: Sticker, modifier: Modifier = Modifier, size: Dp = 96.dp,
    description: String? = stringResource(sticker.title),
) {
    Image(
        painter = painterResource(sticker.image), contentDescription = description,
        modifier = modifier.size(size), contentScale = ContentScale.Fit,
    )
}

@Composable
fun LexiLockedSticker(sticker: Sticker, modifier: Modifier = Modifier, size: Dp = 96.dp) {
    val locked = stringResource(R.string.sticker_locked)
    LexiSticker(sticker, modifier.semantics { stateDescription = locked }.alpha(.25f), size)
}

@Composable
fun LexiAnimatedSticker(
    sticker: Sticker, motion: StickerMotion, modifier: Modifier = Modifier,
    size: Dp = 160.dp, play: Boolean = true,
    description: String? = stringResource(sticker.title),
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val offset = remember(sticker, motion) { Animatable(0f) }
    val rotation = remember(sticker, motion) { Animatable(0f) }
    val scale = remember(sticker, motion) { Animatable(1f) }
    val opacity = remember(sticker, motion) { Animatable(1f) }
    LaunchedEffect(sticker, lifecycle, play, motion) {
        offset.snapTo(0f)
        rotation.snapTo(0f)
        scale.snapTo(1f)
        opacity.snapTo(1f)
        if (!play || !ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        var complete = false
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (complete) return@repeatOnLifecycle
            if (!ValueAnimator.areAnimatorsEnabled()) {
                offset.snapTo(0f)
                rotation.snapTo(0f)
                scale.snapTo(1f)
                opacity.snapTo(1f)
                return@repeatOnLifecycle
            }
            coroutineScope {
                when (motion) {
                    StickerMotion.Bounce -> {
                        val total = LexiMotion.Bounce
                        launch {
                            offset.animateTo(0f, keyframes {
                                durationMillis = total
                                0f at 0
                                -12f at total / 4
                                0f at total / 2
                                -6f at total * 3 / 4
                            })
                        }
                        rotation.animateTo(0f, keyframes {
                            durationMillis = total
                            0f at 0
                            8f at total / 3
                            -5f at total * 2 / 3
                        })
                    }
                    StickerMotion.RewardPop -> {
                        val total = LexiMotion.Reward
                        scale.snapTo(.55f)
                        opacity.snapTo(0f)
                        launch { opacity.animateTo(1f, tween(total)) }
                        scale.animateTo(1f, keyframes {
                            durationMillis = total
                            1.12f at total / 2
                            .96f at total * 3 / 4
                        })
                    }
                }
            }
            complete = true
        }
    }
    LexiSticker(sticker, modifier.graphicsLayer {
        translationY = offset.value.dp.toPx()
        rotationZ = rotation.value
        scaleX = scale.value
        scaleY = scale.value
        alpha = opacity.value
    }, size, description)
}

@Composable
fun LexiStickerCard(
    sticker: Sticker, locked: Boolean, selected: Boolean, onSelect: () -> Unit,
    modifier: Modifier = Modifier, size: Dp = 95.dp,
) {
    val status = stringResource(if (locked) R.string.sticker_locked else R.string.sticker_unlocked)
    Surface(
        modifier, shape = LexiShapes.tab,
        border = if (selected) BorderStroke(2.dp, LexiColors.action) else null,
        color = if (locked) LexiColors.panel else when (sticker) {
            Sticker.Speech -> LexiColors.Lime
            Sticker.Book -> LexiColors.Peach
            Sticker.Owl -> LexiColors.Lilac
            Sticker.Drop -> LexiColors.Sky
            else -> LexiColors.panel
        },
        contentColor = LexiColors.text,
    ) {
        Column(
            Modifier.selectable(selected, role = Role.RadioButton, onClick = onSelect)
                .semantics { stateDescription = status }
                .sizeIn(minWidth = LexiSpace.touch, minHeight = 148.dp)
                .padding(LexiSpace.s4),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (locked) LexiLockedSticker(sticker, Modifier.clearAndSetSemantics {}, size)
            else LexiSticker(sticker, size = size, description = null)
            Text(stringResource(sticker.title), style = LexiType.caption, textAlign = TextAlign.Center)
            if (locked) Text(status, Modifier.clearAndSetSemantics {}, style = LexiType.caption, color = LexiColors.supporting)
        }
    }
}

@Composable
fun LexiCharacterBadge(sticker: Sticker, modifier: Modifier = Modifier, size: Dp = 30.dp) {
    LexiSticker(sticker, modifier, size, description = null)
}

@Composable
fun LexiStickerPreview(
    sticker: Sticker, locked: Boolean, modifier: Modifier = Modifier, animate: Boolean = false,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (locked) LexiLockedSticker(sticker, Modifier.clearAndSetSemantics {}, 180.dp)
        else LexiAnimatedSticker(sticker, StickerMotion.Bounce, size = 180.dp, play = animate, description = null)
        Text(stringResource(sticker.title), style = LexiType.heading, textAlign = TextAlign.Center)
        if (locked) Text(stringResource(R.string.sticker_locked), style = LexiType.body)
    }
}

@Composable
fun LexiRewardCard(
    sticker: Sticker, message: String, modifier: Modifier = Modifier, animate: Boolean = false,
) {
    LexiCard(modifier, color = LexiColors.selected) {
        LexiAnimatedSticker(sticker, StickerMotion.RewardPop, Modifier.align(Alignment.CenterHorizontally),
            play = animate, description = null)
        Text(stringResource(sticker.title), style = LexiType.heading)
        Text(message, style = LexiType.body)
    }
}
