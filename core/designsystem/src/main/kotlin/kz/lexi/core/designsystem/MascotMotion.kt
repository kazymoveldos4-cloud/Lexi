package kz.lexi.core.designsystem

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color

enum class MascotType(val accent: Color, internal val artwork: Int) {
    Ocean(LexiAccents.Ocean, R.raw.mascot_ocean),
    Bloom(LexiAccents.Bloom, R.raw.mascot_bloom),
    Mint(LexiAccents.Mint, R.raw.mascot_mint),
    Sunny(LexiAccents.Sunny, R.raw.mascot_sunny),
    Luna(LexiAccents.Luna, R.raw.mascot_luna),
}

enum class MascotTheme { System, Light, Dark }

@Immutable
data class MascotPalette(val accent: Color, val top: Color, val background: Color, val ink: Color) {
    companion object {
        fun of(type: MascotType, dark: Boolean): MascotPalette {
            val base = if (dark) Color(0xFF101010) else Color(0xFFF7F8FA)
            return MascotPalette(type.accent, LexiGradient.top(type, dark),
                base, if (dark) Color.White else Color(0xFF15171C))
        }
    }
}

enum class MascotState(val durationMs: Int = 0) {
    Idle, Blink(150), Happy(800), Sad(1000), Welcome(900), Thinking, Sleep, Tap(420), Selected(700)
}

enum class MascotEvent(val target: MascotState) {
    Blink(MascotState.Blink), Correct(MascotState.Happy), Incorrect(MascotState.Sad), Tap(MascotState.Tap),
    Welcome(MascotState.Welcome), Thinking(MascotState.Thinking), Sleep(MascotState.Sleep),
    Selected(MascotState.Selected), Reset(MascotState.Idle)
}

/** Single writer on the UI thread. A stale animation cannot complete a newer command. */
@Stable
class MascotAnimationController {
    var state by mutableStateOf(MascotState.Idle)
        private set
    internal var generation by mutableLongStateOf(0)
        private set

    fun send(event: MascotEvent) {
        if (event.target == state && event != MascotEvent.Reset) return
        if (event == MascotEvent.Tap && state in listOf(MascotState.Happy, MascotState.Sad, MascotState.Selected)) return
        generation++
        state = event.target
    }

    internal fun finish(ticket: Long) {
        if (generation == ticket && state.durationMs > 0) state = MascotState.Idle
    }
}
