package rs.skrivan.autoeq.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Skup boja jedne teme. */
class Colors(
    val Bg: Color, val Surface: Color, val SurfaceHigh: Color, val SurfaceHighest: Color,
    val Outline: Color, val OutlineSoft: Color,
    val Teal: Color, val TealDeep: Color, val OnTeal: Color,
    val Coral: Color, val Yellow: Color, val Blue: Color, val Violet: Color,
    val Green: Color, val Amber: Color, val Red: Color,
    val Text: Color, val TextDim: Color, val TextFaint: Color,
)

/** Boje iste kao u desktop aplikaciji i prezentaciji: izmereno koralno, cilj tirkizno, korekcija žuto. */
val DarkColors = Colors(
    Bg = Color(0xFF0B111B), Surface = Color(0xFF121A27), SurfaceHigh = Color(0xFF182231), SurfaceHighest = Color(0xFF1F2B3C),
    Outline = Color(0xFF283548), OutlineSoft = Color(0xFF1C2737),
    Teal = Color(0xFF2EC4B6), TealDeep = Color(0xFF113A37), OnTeal = Color(0xFF03211E),
    Coral = Color(0xFFFF6B6B), Yellow = Color(0xFFFFD166), Blue = Color(0xFF7AA7FF), Violet = Color(0xFF9B8CFF),
    Green = Color(0xFF3DD68C), Amber = Color(0xFFF5A524), Red = Color(0xFFFF5D5D),
    Text = Color(0xFFE8EEF5), TextDim = Color(0xFF97A6B9), TextFaint = Color(0xFF5E6D82),
)

/** Svetla tema: isti tonovi, potamnjeni da budu čitljivi na beloj podlozi (žuta → oker). */
val LightColors = Colors(
    Bg = Color(0xFFF3F6FA), Surface = Color(0xFFFFFFFF), SurfaceHigh = Color(0xFFEDF1F6), SurfaceHighest = Color(0xFFE2E8F0),
    Outline = Color(0xFFC9D3DF), OutlineSoft = Color(0xFFDFE5ED),
    Teal = Color(0xFF0B9488), TealDeep = Color(0xFFD2F1EC), OnTeal = Color(0xFFFFFFFF),
    Coral = Color(0xFFE5484D), Yellow = Color(0xFFC28400), Blue = Color(0xFF3567D6), Violet = Color(0xFF6B57D9),
    Green = Color(0xFF16A35A), Amber = Color(0xFFC46F00), Red = Color(0xFFD93A3A),
    Text = Color(0xFF0E1726), TextDim = Color(0xFF4B5A6C), TextFaint = Color(0xFF8391A3),
)

/**
 * Trenutne boje. Snapshot stanje — promena teme odmah precrta i ekrane i grafike
 * (čita se i iz Canvas/draw blokova, zato nije CompositionLocal).
 */
object Palette {
    var colors by mutableStateOf(DarkColors)
    val isDark get() = colors === DarkColors

    val Bg get() = colors.Bg
    val Surface get() = colors.Surface
    val SurfaceHigh get() = colors.SurfaceHigh
    val SurfaceHighest get() = colors.SurfaceHighest
    val Outline get() = colors.Outline
    val OutlineSoft get() = colors.OutlineSoft
    val Teal get() = colors.Teal
    val TealDeep get() = colors.TealDeep
    val OnTeal get() = colors.OnTeal
    val Coral get() = colors.Coral
    val Yellow get() = colors.Yellow
    val Blue get() = colors.Blue
    val Violet get() = colors.Violet
    val Green get() = colors.Green
    val Amber get() = colors.Amber
    val Red get() = colors.Red
    val Text get() = colors.Text
    val TextDim get() = colors.TextDim
    val TextFaint get() = colors.TextFaint
}

private fun darkScheme(c: Colors) = darkColorScheme(
    primary = c.Teal,
    onPrimary = c.OnTeal,
    primaryContainer = c.TealDeep,
    onPrimaryContainer = Color(0xFFBDF4EE),
    secondary = c.Blue,
    onSecondary = Color(0xFF0A1B3A),
    secondaryContainer = Color(0xFF1B2D4D),
    onSecondaryContainer = Color(0xFFD6E3FF),
    tertiary = c.Yellow,
    onTertiary = Color(0xFF2B1F00),
    background = c.Bg,
    onBackground = c.Text,
    surface = c.Bg,
    onSurface = c.Text,
    surfaceVariant = c.SurfaceHigh,
    onSurfaceVariant = c.TextDim,
    surfaceContainerLowest = c.Bg,
    surfaceContainerLow = Color(0xFF0F1622),
    surfaceContainer = c.Surface,
    surfaceContainerHigh = c.SurfaceHigh,
    surfaceContainerHighest = c.SurfaceHighest,
    surfaceBright = c.SurfaceHighest,
    outline = c.Outline,
    outlineVariant = c.OutlineSoft,
    error = c.Red,
    onError = Color(0xFF2D0505),
    errorContainer = Color(0xFF3A1416),
    onErrorContainer = Color(0xFFFFD9D9),
    inverseSurface = c.Text,
    inverseOnSurface = c.Bg,
    scrim = Color(0xCC000000),
)

private fun lightScheme(c: Colors) = lightColorScheme(
    primary = c.Teal,
    onPrimary = c.OnTeal,
    primaryContainer = c.TealDeep,
    onPrimaryContainer = Color(0xFF00332E),
    secondary = c.Blue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE6FB),
    onSecondaryContainer = Color(0xFF0A1B3A),
    tertiary = c.Yellow,
    onTertiary = Color.White,
    background = c.Bg,
    onBackground = c.Text,
    surface = c.Bg,
    onSurface = c.Text,
    surfaceVariant = c.SurfaceHigh,
    onSurfaceVariant = c.TextDim,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F9FC),
    surfaceContainer = c.Surface,
    surfaceContainerHigh = c.SurfaceHigh,
    surfaceContainerHighest = c.SurfaceHighest,
    surfaceBright = Color.White,
    outline = c.Outline,
    outlineVariant = c.OutlineSoft,
    error = c.Red,
    onError = Color.White,
    errorContainer = Color(0xFFFDE2E2),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF1F2B3C),
    inverseOnSurface = Color(0xFFE8EEF5),
    scrim = Color(0x99000000),
)

private val base = Typography()
private val typography = Typography(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.6).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.copy(lineHeight = 23.sp),
    bodyMedium = base.bodyMedium.copy(lineHeight = 20.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun AutoEqTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkColors else LightColors
    // upis pre bilo kog čitanja u ovoj kompoziciji — sve ispod vidi nove boje
    if (Palette.colors !== c) Palette.colors = c
    val scheme = remember(dark) { if (dark) darkScheme(c) else lightScheme(c) }
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
