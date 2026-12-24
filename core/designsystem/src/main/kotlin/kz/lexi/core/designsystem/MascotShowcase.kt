package kz.lexi.core.designsystem

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/** Use Interactive Preview to try every event without an account or network. */
@Preview(widthDp = 393, heightDp = 852, showBackground = true)
@Composable
fun MascotShowcase() {
    LexiTheme {
        var type by remember { mutableStateOf(MascotType.Ocean) }
        var night by remember { mutableStateOf(false) }
        var reduced by remember { mutableStateOf(false) }
        val actor = remember(type) { MascotAnimationController() }
        MascotAtmosphere(MascotChoice(type, if (night) MascotTheme.Dark else MascotTheme.Light)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${type.name} · ${actor.state}", style = LexiType.heading)
                LexiMascot(type, Modifier.size(230.dp), actor, reducedMotion = reduced || !android.animation.ValueAnimator.areAnimatorsEnabled())
                Row {
                    MascotType.entries.forEach { item ->
                        LexiMascot(item, Modifier.weight(1f).height(58.dp), active = false, onTap = { type = item })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dark")
                    Switch(night, { night = it })
                    Spacer(Modifier.width(16.dp))
                    Text("Reduced")
                    Switch(reduced, { reduced = it })
                }
                MascotEvent.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { event ->
                            LexiSecondaryButton(event.name, { actor.send(event) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Preview(widthDp = 393, heightDp = 852)
@Composable
private fun PickerPreview() {
    LexiTheme { MascotPicker(MascotChoice(MascotType.Luna, MascotTheme.Dark), {}, {}) }
}
