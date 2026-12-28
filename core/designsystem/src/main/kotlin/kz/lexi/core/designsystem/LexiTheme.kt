package kz.lexi.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object LexiAccents {
    val Ocean = Color(0xFF087FFF)
    val Bloom = Color(0xFFE93D8D)
    val Mint = Color(0xFF159B58)
    val Sunny = Color(0xFFD98B00)
    val Luna = Color(0xFF8242E5)
}

object LexiGradient {
    const val fadeEnd = .42f
    fun top(type: MascotType, dark: Boolean) = when (type) {
        MascotType.Ocean -> if (dark) Color(0xFF0F243B) else Color(0xFFCCE2FB)
        MascotType.Bloom -> if (dark) Color(0xFF371827) else Color(0xFFF4D6E6)
        MascotType.Mint -> if (dark) Color(0xFF11291D) else Color(0xFFCEE7DD)
        MascotType.Sunny -> if (dark) Color(0xFF34260D) else Color(0xFFF2E4CD)
        MascotType.Luna -> if (dark) Color(0xFF251936) else Color(0xFFE2D7F6)
    }
}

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
    val icon = s24
    val fieldHeight = 58.dp
    val primaryHeight = 56.dp
    val progressHeight = 9.dp
    val maxContent = 760.dp
}

object LexiShapes {
    val small = RoundedCornerShape(LexiSpace.s12)
    val medium = RoundedCornerShape(LexiSpace.s16)
    val card = RoundedCornerShape(LexiSpace.s20)
    val large = RoundedCornerShape(LexiSpace.s24)
    val hero = RoundedCornerShape(LexiSpace.s32)
    val pill = RoundedCornerShape(50)
    val navigation = RoundedCornerShape(22.dp)
    val tab = RoundedCornerShape(22.dp)
}

object LexiMotion {
    const val Press = 120
    const val Micro = 200
    const val Tab = 250
    const val Card = 300
    const val Screen = 350
    const val Carousel = 450
    const val ChartStart = 800
    const val Flip = 600
    const val Reward = 1000
    const val Bounce = 1400
}

object LexiType {
    val family = FontFamily(
        Font(R.font.inter_400, FontWeight.Normal),
        Font(R.font.inter_700, FontWeight.Bold),
    )
    private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

    val section = style(20, 26, FontWeight.Bold)
    val display = style(34, 42, FontWeight.Bold)
    val heading = style(25, 32, FontWeight.Bold)
    val body = style(14, 20)
    val caption = style(12, 16)
    val button = style(17, 22, FontWeight.Bold)
    val input = style(16, 22)
    val label = style(14, 20, FontWeight.Bold)
    val material = Typography(
        displayLarge = display, displayMedium = display, displaySmall = display,
        headlineLarge = heading, headlineMedium = heading, headlineSmall = heading,
        titleLarge = section, titleMedium = button, titleSmall = label,
        bodyLarge = input, bodyMedium = body, bodySmall = caption,
        labelLarge = label, labelMedium = label, labelSmall = caption,
    )
}

val LocalCompanion = androidx.compose.runtime.compositionLocalOf { MascotChoice() }

object Adaptive {
    val Ink @Composable get() = MaterialTheme.colorScheme.onSurface
    val White @Composable get() = MaterialTheme.colorScheme.surface
    val Canvas @Composable get() = MaterialTheme.colorScheme.background
    val Lime @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val Lilac @Composable get() = MaterialTheme.colorScheme.tertiaryContainer
    val Peach @Composable get() = MaterialTheme.colorScheme.secondaryContainer
    val Sky @Composable get() = androidx.compose.ui.graphics.lerp(White, LocalCompanion.current.type.accent, .11f)
    val Rose @Composable get() = MaterialTheme.colorScheme.errorContainer
    val Muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val action @Composable get() = MaterialTheme.colorScheme.primary
    val selected @Composable get() = Lime
    val background @Composable get() = Canvas
    val panel @Composable get() = White
    val text @Composable get() = Ink
    val supporting @Composable get() = Muted
    val errorContainer @Composable get() = Rose
    val disabled @Composable get() = Ink.copy(alpha = .12f)
}

internal fun adaptiveScheme(p: MascotPalette, dark: Boolean): ColorScheme {
    val surface = if (dark) Color(0xFF202124) else Color.White
    val base = if (dark) darkColorScheme() else lightColorScheme()
    fun tint(amount: Float) = androidx.compose.ui.graphics.lerp(surface, p.accent, amount)
    val action = androidx.compose.ui.graphics.lerp(p.accent, p.ink, if (dark) .48f else .50f)
    // Secondary text also appears on tinted cards. Preserve 4.5:1 there.
    val muted = if (dark) Color(0xFFD4D6DC) else Color(0xFF4C515B)
    return base.copy(
        primary = action, onPrimary = surface, primaryContainer = tint(.24f), onPrimaryContainer = p.ink,
        secondary = action, onSecondary = surface, secondaryContainer = tint(.08f), onSecondaryContainer = p.ink,
        tertiary = action, onTertiary = surface, tertiaryContainer = tint(.17f), onTertiaryContainer = p.ink,
        background = p.background, onBackground = p.ink, surface = surface, onSurface = p.ink,
        surfaceVariant = tint(.08f), onSurfaceVariant = muted, surfaceTint = action,
        surfaceContainer = surface, surfaceContainerLow = surface, surfaceContainerHigh = tint(.05f),
        surfaceContainerHighest = tint(.1f), surfaceContainerLowest = p.background,
        outline = muted, outlineVariant = p.ink.copy(alpha = .16f),
    )
}

private val shapes = with(LexiShapes) { Shapes(small, medium, card, large, hero) }

@Composable
fun LexiTheme(choice: MascotChoice = MascotChoice(), content: @Composable () -> Unit) {
    val dark = choice.isDark()
    val scheme = androidx.compose.runtime.remember(choice.type, dark) {
        adaptiveScheme(MascotPalette.of(choice.type, dark), dark)
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalCompanion provides choice) {
        MaterialTheme(colorScheme = scheme, typography = LexiType.material, shapes = shapes, content = content)
    }
}
