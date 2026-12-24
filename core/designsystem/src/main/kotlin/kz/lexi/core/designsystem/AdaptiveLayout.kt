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
                 bottomBar: @Composable () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    LexiTheme(choice) {
        val surface = Adaptive.Canvas
        val accent = androidx.compose.animation.animateColorAsState(choice.type.accent, tween(LexiMotion.Carousel))
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(Brush.verticalGradient(listOf(lerp(surface, accent.value, .14f), surface),
                    endY = size.height * .65f))
            }
            Scaffold(Modifier.widthIn(max = 760.dp), containerColor = Color.Transparent,
                contentColor = Adaptive.text, contentWindowInsets = contentWindowInsets,
                bottomBar = bottomBar, content = content)
        }
    }
}

@Composable
internal fun TabGlyph(item: Sticker) {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        fun point(x: Int, y: Int) = Offset(x*u, y*u)
        fun segment(a: Int, b: Int, c: Int, d: Int) =
            drawLine(ink, point(a,b), point(c,d), 2*u, StrokeCap.Round)
        when (item) {
            Sticker.Speech -> {
                segment(2,11,12,3); segment(12,3,22,11)
                segment(5,9,5,21); segment(19,9,19,21)
                segment(5,21,19,21); segment(12,16,12,21)
            }
            Sticker.Book -> {
                segment(4,5,4,20); segment(8,5,8,20); segment(12,5,12,20); segment(16,6,21,20)
            }
            Sticker.Pencil -> {
                val path = Path().apply { moveTo(6*u,3*u); lineTo(20*u,12*u); lineTo(6*u,21*u); close() }
                drawPath(path, ink, style = Stroke(2*u, join = StrokeJoin.Round))
            }
            Sticker.Star -> {
                segment(5,13,5,20); segment(12,4,12,20); segment(19,9,19,20)
            }
            else -> {
                drawCircle(ink, 4*u, point(12,7), style = Stroke(2*u))
                drawArc(ink, 180f, 180f, false, point(4,14), androidx.compose.ui.geometry.Size(16*u,14*u),
                    style = Stroke(2*u, cap = StrokeCap.Round))
            }
        }
    }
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
