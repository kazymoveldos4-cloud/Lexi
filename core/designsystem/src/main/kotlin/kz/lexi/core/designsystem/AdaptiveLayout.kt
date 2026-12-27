package kz.lexi.core.designsystem

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
fun LexiScaffold(choice: MascotChoice, contentWindowInsets: WindowInsets,
                 bottomBar: @Composable () -> Unit, statusFill: Color? = null, content: @Composable (PaddingValues) -> Unit) {
    LexiTheme(choice) {
        val surface = Adaptive.Canvas
        val top = androidx.compose.animation.animateColorAsState(LexiGradient.top(choice.type, choice.isDark()), tween(LexiMotion.Carousel))
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Canvas(Modifier.matchParentSize()) {
                if (statusFill != null) drawRect(statusFill) else drawRect(Brush.verticalGradient(listOf(top.value, surface),
                    endY = size.height * LexiGradient.fadeEnd))
            }
            Scaffold(Modifier.widthIn(max = LexiSpace.maxContent), containerColor = Color.Transparent,
                contentColor = Adaptive.text, contentWindowInsets = contentWindowInsets,
                bottomBar = bottomBar, content = content)
        }
    }
}

@Composable
internal fun TabGlyph(item: Sticker) {
    val icon = when (item) {
        Sticker.Speech -> R.drawable.polish_home
        Sticker.Book -> R.drawable.polish_library
        Sticker.Pencil -> R.drawable.polish_learning
        Sticker.Star -> R.drawable.polish_statistics
        else -> R.drawable.polish_profile
    }
    Icon(androidx.compose.ui.res.painterResource(icon), null, Modifier.size(LexiSpace.icon))
}

@Composable
fun LexiBentoCard(modifier: Modifier = Modifier, color: Color = Adaptive.panel,
                  content: @Composable ColumnScope.() -> Unit) = LexiCard(modifier, color, content)

@Composable
fun LexiProgressCard(title: String, progress: Float) {
    LexiCard(Modifier.fillMaxWidth()) {
        Text(title, style = LexiType.button)
        Spacer(Modifier.height(LexiSpace.s12))
        LexiProgressBar(progress, title)
    }
}

@Composable
fun LexiSearchBar(value: String, change: (String) -> Unit, label: String,
                  trailing: @Composable (() -> Unit)? = null) =
    LexiTextField(value, change, label, Modifier.fillMaxWidth(), trailing = trailing)

@Composable
fun LexiSnackbar(message: String) {
    Snackbar(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { Text(message) }
}

@Composable
fun LexiDialog(onDismissRequest: () -> Unit, title: @Composable () -> Unit,
               confirmButton: @Composable () -> Unit, dismissButton: (@Composable () -> Unit)? = null,
               text: (@Composable () -> Unit)? = null) =
    AlertDialog(onDismissRequest, confirmButton, title = title, text = text, dismissButton = dismissButton)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LexiBottomSheet(close: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = close, containerColor = Adaptive.panel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val offset = remember { Animatable(22f) }
        LaunchedEffect(Unit) { offset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
        Box(Modifier.fillMaxWidth().graphicsLayer { translationY = offset.value.dp.toPx() }) { content() }
    }
}
