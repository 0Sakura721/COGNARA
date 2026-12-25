package com.cognara.app.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.compose.foundation.shape.RoundedCornerShape

private val LightColors = lightColorScheme(
    primary = Color(0xFF0E6B5C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3EDE4),
    onPrimaryContainer = Color(0xFF07332B),
    secondary = Color(0xFFB07A1E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF7E3BC),
    onSecondaryContainer = Color(0xFF4A3205),
    tertiary = Color(0xFF5B4BC4),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE2DEF8),
    onTertiaryContainer = Color(0xFF241A5E),
    background = Color(0xFFF5F6FA),
    onBackground = Color(0xFF1D2422),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1D2422),
    surfaceVariant = Color(0xFFE9EBF2),
    onSurfaceVariant = Color(0xFF4C554F),
    outline = Color(0xFFB7BCCB),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FD1C0),
    onPrimary = Color(0xFF06302A),
    primaryContainer = Color(0xFF14524A),
    onPrimaryContainer = Color(0xFFD3EDE4),
    secondary = Color(0xFFF2C14E),
    onSecondary = Color(0xFF4A3205),
    secondaryContainer = Color(0xFF5C4310),
    onSecondaryContainer = Color(0xFFF7E3BC),
    tertiary = Color(0xFFB9AEF5),
    onTertiary = Color(0xFF102A44),
    tertiaryContainer = Color(0xFF372E73),
    onTertiaryContainer = Color(0xFFE2DEF8),
    background = Color(0xFF0C1017),
    onBackground = Color(0xFFE8EDEA),
    surface = Color(0xFF161C26),
    onSurface = Color(0xFFE8EDEA),
    surfaceVariant = Color(0xFF22333F),
    onSurfaceVariant = Color(0xFFB4C0BC),
    outline = Color(0xFF4A5A63),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
)

private val CognaraTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
)

private val CognaraShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun CognaraTheme(themeMode: String, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = CognaraTypography,
        shapes = CognaraShapes,
        content = content,
    )
}

/**
 * COGNARA brand gradient: deep teal (cogn- green) flowing into violet.
 * Used for the home hero, course covers and primary accents — our own
 * palette, evolved from the v0.1 teal/amber scheme rather than replaced.
 */
val CognaraBrandGradient = Brush.linearGradient(
    colors = listOf(Color(0xFF0E6B5C), Color(0xFF1D7A8C), Color(0xFF5B4BC4)),
)

/** Deterministic course-cover palettes, picked by Course.coverSeed. */
private val CoverPalettes: List<List<Color>> = listOf(
    listOf(Color(0xFF0E6B5C), Color(0xFF35A58C)),
    listOf(Color(0xFF5B4BC4), Color(0xFF8B7CF0)),
    listOf(Color(0xFF1D6FA5), Color(0xFF4FA8D8)),
    listOf(Color(0xFFB07A1E), Color(0xFFE0A83E)),
    listOf(Color(0xFFA03A5C), Color(0xFFD96B8A)),
    listOf(Color(0xFF2E7D5B), Color(0xFF6FBF73)),
    listOf(Color(0xFF37479E), Color(0xFF5B7FD4)),
    listOf(Color(0xFF7A4BC4), Color(0xFFB07FE0)),
)

fun coverBrush(seed: Int): Brush {
    val palette = CoverPalettes[((seed % CoverPalettes.size) + CoverPalettes.size) % CoverPalettes.size]
    return Brush.linearGradient(colors = palette)
}

fun coverAccent(seed: Int): Color =
    CoverPalettes[((seed % CoverPalettes.size) + CoverPalettes.size) % CoverPalettes.size].first()
