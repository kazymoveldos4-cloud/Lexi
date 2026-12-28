package kz.lexi.core.designsystem

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class MascotMotionTest {
    @Test fun oneShotsAndRepeats() {
        val actor = MascotAnimationController()
        for ((event, pose) in listOf(MascotEvent.Correct to MascotState.Happy,
            MascotEvent.Incorrect to MascotState.Sad, MascotEvent.Selected to MascotState.Selected,
            MascotEvent.Tap to MascotState.Tap, MascotEvent.Welcome to MascotState.Welcome,
            MascotEvent.Blink to MascotState.Blink)) {
            actor.send(event)
            assertEquals(pose, actor.state)
            val id = actor.generation
            repeat(50) { actor.send(event) }
            assertEquals(id, actor.generation)
            actor.finish(id)
            assertEquals(MascotState.Idle, actor.state)
        }
    }

    @Test fun latestEventWinsAndTapCannotInterruptReview() {
        val actor = MascotAnimationController()
        actor.send(MascotEvent.Correct)
        val before = actor.generation
        actor.send(MascotEvent.Tap)
        assertEquals(MascotState.Happy, actor.state)
        actor.send(MascotEvent.Incorrect)
        actor.finish(before)
        assertEquals(MascotState.Sad, actor.state)
        actor.send(MascotEvent.Thinking)
        actor.finish(actor.generation)
        assertEquals(MascotState.Thinking, actor.state)
        actor.send(MascotEvent.Sleep)
        actor.finish(actor.generation)
        assertEquals(MascotState.Sleep, actor.state)
        actor.send(MascotEvent.Reset)
        assertEquals(MascotState.Idle, actor.state)
    }

    @Test fun allFivePalettesHaveReadableHeaders() {
        assertEquals(5, MascotType.entries.size)
        for (type in MascotType.entries) for (dark in listOf(false, true)) {
            val p = MascotPalette.of(type, dark)
            assertEquals(type.accent, p.accent)
            val a = p.ink.luminance() + .05f
            val b = p.top.luminance() + .05f
            assertTrue(maxOf(a,b) / minOf(a,b) >= 4.5f)
        }
    }
}
