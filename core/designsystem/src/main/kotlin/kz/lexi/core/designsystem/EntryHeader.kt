package kz.lexi.core.designsystem

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun EntryHeader(enabled: Boolean, back: () -> Unit, plan: MascotType? = null) {
    Box(Modifier.fillMaxWidth().aspectRatio(393f / 223f).clipToBounds()) {
        LexiMascot(plan ?: MascotType.Ocean, Modifier.matchParentSize(),
            frame = if (plan == null) MascotFrame.Auth else MascotFrame.Plan, onTap = null)
        TextButton(back, Modifier.padding(start = 8.dp, top = 18.dp).sizeIn(minWidth = 48.dp)
            .semantics { contentDescription = "Артқа" }, enabled = enabled) {
            Text("‹", color = Color.White, fontSize = 36.sp)
        }
    }
}
