package kz.lexi.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object LexiColors {
    val Ink = Color(0xFF142C23)
    val Lime = Color(0xFFD0F478)
    val Canvas = Color(0xFFF7F7F0)
    val Peach = Color(0xFFFFAF80)
    val Sky = Color(0xFF9BDCF5)
    val Lilac = Color(0xFFD7C6FA)
    val Rose = Color(0xFFF5B8CE)
    val Sun = Color(0xFFFBE18C)
    val White = Color(0xFFFFFFFF)
    val Muted = Color(0xFF52645A)

    val action = Ink
    val selected = Lime
    val background = Canvas
    val panel = White
    val text = Ink
    val supporting = Muted
    val errorContainer = Rose
    val disabled = Ink.copy(alpha = .12f)
}

object LexiSpace {
    val s4 = 4.dp
    val s8 = 8.dp
    val s12 = 12.dp
    val s16 = 16.dp
    val s20 = 20.dp
    val s24 = 24.dp
    val s32 = 32.dp
    val s40 = 40.dp
    val screen = s24
    val touch = 48.dp
}

object LexiShapes {
    val small = RoundedCornerShape(12.dp)
    val medium = RoundedCornerShape(16.dp)
    val card = RoundedCornerShape(20.dp)
    val large = RoundedCornerShape(24.dp)
    val hero = RoundedCornerShape(32.dp)
    val pill = RoundedCornerShape(50)
    val navigation = RoundedCornerShape(30.dp)
    val tab = RoundedCornerShape(22.dp)
}

object LexiMotion {
    const val Press = 120
    const val Micro = 200
    const val Screen = 350
    const val Carousel = 450
    const val ChartStart = 800
    const val Flip = 600
    const val Reward = 1000
    const val Bounce = 1400
}

object LexiType {
    val family = FontFamily(
        Font(R.font.lexi_regular, FontWeight.Normal),
        Font(R.font.lexi_bold, FontWeight.Bold),
        Font(R.font.lexi_extrabold, FontWeight.ExtraBold),
    )
    private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

    val display = style(40, 50, FontWeight.ExtraBold)
    val heading = style(28, 36, FontWeight.Bold)
    val body = style(16, 24)
    val caption = style(12, 18)
    val button = style(18, 25, FontWeight.Bold)
    val label = style(14, 20, FontWeight.Bold)
    val material = Typography(
        displayLarge = display, displayMedium = display, displaySmall = display,
        headlineLarge = heading, headlineMedium = heading, headlineSmall = heading,
        titleLarge = style(22, 30, FontWeight.Bold), titleMedium = button, titleSmall = label,
        bodyLarge = body, bodyMedium = body, bodySmall = caption,
        labelLarge = label, labelMedium = label, labelSmall = caption,
    )
}

private val scheme = with(LexiColors) {
    lightColorScheme(
        primary = action, onPrimary = White, primaryContainer = selected, onPrimaryContainer = text,
        secondary = supporting, onSecondary = White, secondaryContainer = selected, onSecondaryContainer = text,
        tertiary = Ink, onTertiary = White, tertiaryContainer = Lilac, onTertiaryContainer = Ink,
        background = background, onBackground = text, surface = panel, onSurface = text,
        surfaceVariant = Canvas, onSurfaceVariant = supporting, surfaceTint = Ink,
        surfaceBright = White, surfaceDim = Canvas, surfaceContainer = Canvas,
        surfaceContainerLowest = White, surfaceContainerLow = White,
        surfaceContainerHigh = Canvas, surfaceContainerHighest = Canvas,
        outline = Muted, outlineVariant = disabled, inverseSurface = Ink, inverseOnSurface = White,
        inversePrimary = Lime, scrim = Ink, error = Ink, onError = White,
        errorContainer = errorContainer, onErrorContainer = Ink,
    )
}

private val shapes = with(LexiShapes) { Shapes(small, medium, card, large, hero) }

@Composable
fun LexiTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = LexiType.material, shapes = shapes, content = content)
}
