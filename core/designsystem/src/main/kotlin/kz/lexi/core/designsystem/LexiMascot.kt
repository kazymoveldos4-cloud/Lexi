package kz.lexi.core.designsystem

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.*
import kotlin.random.Random

private const val Tau = 6.2831853f

enum class MascotFrame { Full, Welcome, Auth, Plan }

@Composable
fun LexiMascot(
    type: MascotType,
    modifier: Modifier = Modifier,
    controller: MascotAnimationController = remember(type) { MascotAnimationController() },
    active: Boolean = true,
    frame: MascotFrame = MascotFrame.Full,
    reducedMotion: Boolean = !ValueAnimator.areAnimatorsEnabled(),
    onTap: (() -> Unit)? = { controller.send(MascotEvent.Tap) },
) {
    val resources = LocalResources.current
    val art = remember(type, resources, frame) {
        MascotArtwork(resources, when (frame) {
            MascotFrame.Full -> type.artwork
            MascotFrame.Auth -> R.raw.entry_auth
            MascotFrame.Welcome -> R.raw.entry_welcome
            MascotFrame.Plan -> when (type) {
                MascotType.Ocean -> R.raw.entry_plan_ocean
                MascotType.Bloom -> R.raw.entry_plan_bloom
                MascotType.Mint -> R.raw.entry_plan_mint
                MascotType.Sunny -> R.raw.entry_plan_sunny
                MascotType.Luna -> R.raw.entry_plan_luna
            }
        })
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val reaction = remember(controller, type) { Animatable(0f) }
    val blink = remember(controller, type) { Animatable(0f) }
    var phase by remember(type) { mutableFloatStateOf(0f) }
    var pose by remember(controller, type) { mutableStateOf(MascotState.Idle) }
    LaunchedEffect(controller, type, lifecycle, active, reducedMotion) {
        if (!active) {
            pose = MascotState.Idle
            phase = 0f
            blink.snapTo(0f)
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val duration = coroutineContext[MotionDurationScale]
            snapshotFlow { if (reducedMotion) 0f else duration?.scaleFactor ?: 1f }.collectLatest { speed ->
                phase = 0f
                blink.snapTo(0f)
                coroutineScope {
                    if (speed > 0f) {
                        if (frame == MascotFrame.Full) launch {
                            var last = 0L
                            while (isActive) {
                                withInfiniteAnimationFrameNanos { frame ->
                                    if (last != 0L) phase = (phase + (frame - last) / (3e9f * speed)) % 2f
                                    last = frame
                                }
                            }
                        }
                        launch {
                            while (isActive) {
                                delay(Random.nextLong(3000, 6001))
                                if (pose != MascotState.Idle && pose != MascotState.Thinking) continue
                                blink.animateTo(1f, tween(MascotState.Blink.durationMs / 2))
                                blink.animateTo(0f, tween(MascotState.Blink.durationMs / 2))
                            }
                        }
                    }
                    snapshotFlow { controller.generation to controller.state }.collectLatest { (ticket, state) ->
                        reaction.snapTo(0f)
                        pose = state
                        if (state.durationMs > 0) {
                            if (speed > 0f) reaction.animateTo(1f, tween(state.durationMs, easing = LinearEasing))
                            else {
                                reaction.snapTo(if (state == MascotState.Welcome) 1f else .5f)
                                delay(state.durationMs.toLong())
                            }
                            controller.finish(ticket)
                        }
                    }
                }
            }
        }
    }
    val touch = if (onTap != null) Modifier.clickable(
        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
        indication = null, role = Role.Button, onClick = onTap,
    ) else Modifier
    Canvas(modifier.then(touch).semantics { contentDescription = type.name }.graphicsLayer {
        val t = reaction.value
        val pulse = sin(t * Tau / 2).coerceAtLeast(0f)
        val sleep = pose == MascotState.Sleep
        val wave = if (frame != MascotFrame.Full) 0f else sin(phase * Tau * if (sleep) .5f else 1f)
        val base = 1f + wave * if (sleep) .018f else .009f
        val amount = if (reducedMotion) 0f else pulse
        translationY = (if (sleep) 1.5f else (size.height / density * .06f).coerceIn(6f, 8f)) * density * wave
        scaleX = base
        scaleY = base
        rotationZ = 0f
        alpha = 1f
        when (pose) {
            MascotState.Happy -> {
                translationY -= 14.dp.toPx() * amount
                scaleX = base + (1.1f - base) * amount
                scaleY = scaleX
            }
            MascotState.Sad -> {
                translationY += 7.dp.toPx() * amount
                scaleY -= .09f * amount
                rotationZ = 5f * sin(2f * Tau * t) * amount
            }
            MascotState.Welcome -> {
                val fraction = FastOutSlowInEasing.transform(t)
                alpha = fraction
                scaleX = base * (.72f + .28f * fraction)
                scaleY = scaleX
                rotationZ = -14f * (1f - fraction)
            }
            MascotState.Thinking -> rotationZ = wave * 5f
            MascotState.Tap -> {
                val bounce = sin(t * Tau * 1.5f) * amount
                scaleX -= .09f * bounce
                scaleY += .13f * bounce
                translationY -= 5.dp.toPx() * amount
            }
            MascotState.Selected -> {
                scaleX += .09f * amount
                scaleY = scaleX
            }
            else -> Unit
        }
    }) {
        val pulse = sin(reaction.value * Tau / 2).coerceAtLeast(0f)
        val smile = when (pose) {
            MascotState.Happy -> pulse
            MascotState.Sad -> -pulse
            else -> 0f
        }
        val closed = when (pose) {
            MascotState.Sleep -> 1f
            MascotState.Blink -> pulse
            else -> max(blink.value, -smile * .3f)
        }
        val gaze = if (pose == MascotState.Thinking) sin(phase * Tau) else 0f
        if (pose == MascotState.Selected) {
            drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(type.accent.copy(alpha = .65f * pulse), type.accent.copy(alpha = 0f))))
        }
        if (frame == MascotFrame.Full) art.draw(this, closed, gaze, smile)
        else art.drawEntry(this, closed, frame == MascotFrame.Welcome)
    }
}
