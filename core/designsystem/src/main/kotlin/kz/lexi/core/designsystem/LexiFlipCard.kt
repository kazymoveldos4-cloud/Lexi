package kz.lexi.core.designsystem

import androidx.compose.ui.res.stringResource

import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role

/** Compose's animation clock observes the system duration scale, including zero. */
@Composable
fun LexiFlipCard(
    cardId: Any, revealed: Boolean, enabled: Boolean, onFlip: () -> Unit,
    modifier: Modifier = Modifier, motionEnabled: Boolean = android.animation.ValueAnimator.areAnimatorsEnabled(),
    controls: @Composable (settled: Boolean, flip: () -> Unit) -> Unit = { _, _ -> },
    content: @Composable (back: Boolean) -> Unit,
) = key(cardId) {
    val target = if (revealed) 180f else 0f
    val angle = remember { Animatable(target) }
    var locked by remember { mutableStateOf(false) }
    LaunchedEffect(target, motionEnabled) {
        if (!motionEnabled) angle.snapTo(target)
        else if (angle.value != target) angle.animateTo(target, tween(LexiMotion.Flip, easing = EaseInOut))
        locked = false
    }
    val back by remember { derivedStateOf { angle.value >= 90f } }
    val settled = !locked && angle.value == target
    val flip = {
        if (enabled && settled && !locked) {
            locked = true
            onFlip()
        }
    }
    Box(modifier) {
        // Swap a single face at edge-on. Both the transform and content use the same frame.
        val visibleBack = back
        val degrees = angle.value
        Box(Modifier.graphicsLayer {
            cameraDistance = 28f * density
            rotationY = degrees - if (visibleBack) 180f else 0f
        }.clickable(enabled = enabled && settled, role = Role.Button,
            onClickLabel = if (back) stringResource(R.string.v4_lexi_flip_card_front) else stringResource(R.string.v4_lexi_flip_card_back), onClick = flip)) {
            content(visibleBack)
        }
    }
    controls(settled, flip)
}
