package com.cognara.app.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Atelier 设计系统色板：
 * 纸面 (paper) / 墨色 (ink) / 细线 (hairline) / 点缀色 (accent)。
 * 保留 [CognaraTokens] 既有字段以兼容课堂、工作台、同步等深层组件，
 * 新旧字段在同一调色板内成对派生，确保浅色/深色绝不串色。
 */
data class CognaraTokens(
    val chatBackground: Color,
    val bubbleIn: Color,
    val onBubbleIn: Color,
    val bubbleOut: Color,
    val onBubbleOut: Color,
    val bubbleMetaIn: Color,
    val bubbleMetaOut: Color,
    val nameAccent: Color,
    val topBar: Color,
    val onTopBar: Color,
    val bottomBar: Color,
    val bottomBarIndicator: Color,
    val onBottomBarIndicator: Color,
    val inputContainer: Color,
    val onInputContainer: Color,
    val inputPlaceholder: Color,
    val sendButton: Color,
    val onSendButton: Color,
    val divider: Color,
    val card: Color,
    val heroColors: List<Color>,
    val onHero: Color,
    val dark: Boolean,
    val paper: Color = card,
    val ink: Color = onTopBar,
    val softInk: Color = inputPlaceholder,
    val hairline: Color = divider,
    val accent: Color = sendButton,
    val onAccent: Color = onSendButton,
    val accentSoft: Color = primaryContainerFallback(card),
    val onAccentSoft: Color = sendButton,
    val warm: Color = secondaryFallback(card),
)

private fun primaryContainerFallback(card: Color): Color =
    if (card.luminance() < 0.5f) card.copy(red = (card.red + 0.05f).coerceAtMost(1f)) else card

private fun secondaryFallback(card: Color): Color =
    if (card.luminance() < 0.5f) Color(0xFFE8A87C) else Color(0xFFC65D3B)

data class ThemePalette(val scheme: ColorScheme, val tokens: CognaraTokens)

data class ThemePreset(
    val id: String,
    val label: String,
    val description: String,
    val light: ThemePalette,
    val dark: ThemePalette,
)

private fun tokensFrom(
    scheme: ColorScheme,
    dark: Boolean,
    paper: Color,
    card: Color,
    ink: Color,
    softInk: Color,
    hairline: Color,
    accent: Color,
    onAccent: Color,
    accentSoft: Color,
    onAccentSoft: Color,
    warm: Color,
    bubbleOut: Color,
    onBubbleOut: Color,
): CognaraTokens = CognaraTokens(
    chatBackground = paper,
    bubbleIn = card,
    onBubbleIn = ink,
    bubbleOut = bubbleOut,
    onBubbleOut = onBubbleOut,
    bubbleMetaIn = softInk,
    bubbleMetaOut = softInk,
    nameAccent = accent,
    topBar = paper,
    onTopBar = ink,
    bottomBar = paper,
    bottomBarIndicator = accentSoft,
    onBottomBarIndicator = onAccentSoft,
    inputContainer = card,
    onInputContainer = ink,
    inputPlaceholder = softInk,
    sendButton = accent,
    onSendButton = onAccent,
    divider = hairline,
    card = card,
    heroColors = listOf(accent, warm),
    onHero = onAccent,
    dark = dark,
    paper = paper,
    ink = ink,
    softInk = softInk,
    hairline = hairline,
    accent = accent,
    onAccent = onAccent,
    accentSoft = accentSoft,
    onAccentSoft = onAccentSoft,
    warm = warm,
)

private data class Spec(
    val paper: Color,
    val card: Color,
    val ink: Color,
    val softInk: Color,
    val hairline: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val warm: Color,
    val bubbleOut: Color,
    val onBubbleOut: Color,
) {
    val dark: Boolean get() = paper.luminance() < 0.5f

    fun scheme(): ColorScheme = if (!dark) {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accentSoft,
            onPrimaryContainer = onAccentSoft,
            inversePrimary = accent.copy(alpha = 0.85f),
            secondary = warm,
            onSecondary = Color.White,
            secondaryContainer = warm.copy(alpha = 0.14f),
            onSecondaryContainer = warm,
            tertiary = accent,
            onTertiary = onAccent,
            tertiaryContainer = accentSoft,
            onTertiaryContainer = onAccentSoft,
            background = paper,
            onBackground = ink,
            surface = card,
            onSurface = ink,
            surfaceVariant = paper,
            onSurfaceVariant = softInk,
            surfaceTint = accent,
            inverseSurface = ink,
            inverseOnSurface = paper,
            error = Color(0xFFB3261E),
            onError = Color.White,
            errorContainer = Color(0xFFF9DEDC),
            onErrorContainer = Color(0xFF410E0B),
            outline = softInk.copy(alpha = 0.55f),
            outlineVariant = hairline,
            scrim = Color(0xFF000000),
            surfaceBright = card,
            surfaceDim = paper,
            surfaceContainer = card,
            surfaceContainerHigh = card,
            surfaceContainerHighest = paper,
            surfaceContainerLow = card,
            surfaceContainerLowest = card,
        )
    } else {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accentSoft,
            onPrimaryContainer = onAccentSoft,
            inversePrimary = accent,
            secondary = warm,
            onSecondary = Color(0xFF1B1410),
            secondaryContainer = warm.copy(alpha = 0.20f),
            onSecondaryContainer = warm,
            tertiary = accent,
            onTertiary = onAccent,
            tertiaryContainer = accentSoft,
            onTertiaryContainer = onAccentSoft,
            background = paper,
            onBackground = ink,
            surface = card,
            onSurface = ink,
            surfaceVariant = card,
            onSurfaceVariant = softInk,
            surfaceTint = accent,
            inverseSurface = ink,
            inverseOnSurface = paper,
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
            errorContainer = Color(0xFF8C1D18),
            onErrorContainer = Color(0xFFF9DEDC),
            outline = softInk.copy(alpha = 0.6f),
            outlineVariant = hairline,
            scrim = Color(0xFF000000),
            surfaceBright = card,
            surfaceDim = paper,
            surfaceContainer = card,
            surfaceContainerHigh = card,
            surfaceContainerHighest = card,
            surfaceContainerLow = card,
            surfaceContainerLowest = paper,
        )
    }

    fun tokens(): CognaraTokens = tokensFrom(
        scheme = scheme(),
        dark = dark,
        paper = paper,
        card = card,
        ink = ink,
        softInk = softInk,
        hairline = hairline,
        accent = accent,
        onAccent = onAccent,
        accentSoft = accentSoft,
        onAccentSoft = onAccentSoft,
        warm = warm,
        bubbleOut = bubbleOut,
        onBubbleOut = onBubbleOut,
    )

    fun palette(): ThemePalette = ThemePalette(scheme(), tokens())
}

object ThemePresets {
    const val DEFAULT_ID: String = "COGNARA"

    val all: List<ThemePreset> = listOf(
        ThemePreset(
            id = "COGNARA",
            label = "学术蓝",
            description = "雾白蓝纸面与深钴蓝，琥珀微光点缀（默认主题）",
            light = Spec(
                paper = Color(0xFFF4F7FC),
                card = Color(0xFFFFFFFF),
                ink = Color(0xFF162338),
                softInk = Color(0xFF5D6B82),
                hairline = Color(0xFFE1E8F2),
                accent = Color(0xFF1B56D6),
                onAccent = Color(0xFFF8FAFF),
                accentSoft = Color(0xFFE3ECFF),
                onAccentSoft = Color(0xFF123B9C),
                warm = Color(0xFFD9822B),
                bubbleOut = Color(0xFF1B56D6),
                onBubbleOut = Color(0xFFF8FAFF),
            ).palette(),
            dark = Spec(
                paper = Color(0xFF0C1320),
                card = Color(0xFF131C2D),
                ink = Color(0xFFEAEFF8),
                softInk = Color(0xFF97A6BF),
                hairline = Color(0xFF22314A),
                accent = Color(0xFF7DA6FF),
                onAccent = Color(0xFF0A1D4F),
                accentSoft = Color(0xFF19315E),
                onAccentSoft = Color(0xFFD4E2FF),
                warm = Color(0xFFF0B56B),
                bubbleOut = Color(0xFF1B56D6),
                onBubbleOut = Color(0xFFF4F7FF),
            ).palette(),
        ),
        ThemePreset(
            id = "TELEGRAM_BLUE",
            label = "克莱因蓝",
            description = "冷调雾灰纸面配高饱和钴蓝，理性清晰",
            light = Spec(
                paper = Color(0xFFF4F6F9),
                card = Color(0xFFFFFFFF),
                ink = Color(0xFF161D2B),
                softInk = Color(0xFF5D6778),
                hairline = Color(0xFFE2E7EF),
                accent = Color(0xFF1F4FE0),
                onAccent = Color(0xFFFFFFFF),
                accentSoft = Color(0xFFE4EBFF),
                onAccentSoft = Color(0xFF13369E),
                warm = Color(0xFF7A5AF8),
                bubbleOut = Color(0xFF1F4FE0),
                onBubbleOut = Color(0xFFFFFFFF),
            ).palette(),
            dark = Spec(
                paper = Color(0xFF0D121C),
                card = Color(0xFF141C2A),
                ink = Color(0xFFECEFF6),
                softInk = Color(0xFF98A3B7),
                hairline = Color(0xFF232F43),
                accent = Color(0xFF7FA2FF),
                onAccent = Color(0xFF0B1D4D),
                accentSoft = Color(0xFF1B2D5C),
                onAccentSoft = Color(0xFFD6E2FF),
                warm = Color(0xFFB4A3FF),
                bubbleOut = Color(0xFF1F4FE0),
                onBubbleOut = Color(0xFFFFFFFF),
            ).palette(),
        ),
        ThemePreset(
            id = "MINT",
            label = "薄荷青瓷",
            description = "青瓷灰绿与湖水青，轻盈通透",
            light = Spec(
                paper = Color(0xFFF2F7F5),
                card = Color(0xFFFFFFFF),
                ink = Color(0xFF142925),
                softInk = Color(0xFF5A716B),
                hairline = Color(0xFFDCEAE5),
                accent = Color(0xFF0B7A6F),
                onAccent = Color(0xFFFFFFFF),
                accentSoft = Color(0xFFD9F1EC),
                onAccentSoft = Color(0xFF07524B),
                warm = Color(0xFFD9894A),
                bubbleOut = Color(0xFF0B7A6F),
                onBubbleOut = Color(0xFFFFFFFF),
            ).palette(),
            dark = Spec(
                paper = Color(0xFF0C1715),
                card = Color(0xFF132320),
                ink = Color(0xFFE6F3F0),
                softInk = Color(0xFF92B0A8),
                hairline = Color(0xFF203B35),
                accent = Color(0xFF5AD6C2),
                onAccent = Color(0xFF032E28),
                accentSoft = Color(0xFF153F38),
                onAccentSoft = Color(0xFFB9F3E7),
                warm = Color(0xFFF0B27A),
                bubbleOut = Color(0xFF0E6E63),
                onBubbleOut = Color(0xFFEAFBF8),
            ).palette(),
        ),
        ThemePreset(
            id = "SUNSET",
            label = "落日赤陶",
            description = "陶土暖橘与可可棕，复古杂志色调",
            light = Spec(
                paper = Color(0xFFFAF4EE),
                card = Color(0xFFFFFCF8),
                ink = Color(0xFF2E201B),
                softInk = Color(0xFF7E6A60),
                hairline = Color(0xFFEEE1D6),
                accent = Color(0xFFB94F2B),
                onAccent = Color(0xFFFFF9F4),
                accentSoft = Color(0xFFF7E2D8),
                onAccentSoft = Color(0xFF7A2F15),
                warm = Color(0xFFD4972A),
                bubbleOut = Color(0xFFB94F2B),
                onBubbleOut = Color(0xFFFFF9F4),
            ).palette(),
            dark = Spec(
                paper = Color(0xFF1B1310),
                card = Color(0xFF261A16),
                ink = Color(0xFFF6ECE5),
                softInk = Color(0xFFB5A095),
                hairline = Color(0xFF3B2922),
                accent = Color(0xFFF08C63),
                onAccent = Color(0xFF3B1508),
                accentSoft = Color(0xFF462419),
                onAccentSoft = Color(0xFFFFD5C2),
                warm = Color(0xFFEAC076),
                bubbleOut = Color(0xFF9E4222),
                onBubbleOut = Color(0xFFFFF4EE),
            ).palette(),
        ),
        ThemePreset(
            id = "INK",
            label = "墨白",
            description = "纯粹黑白灰阶，无彩色干扰的专注排版",
            light = Spec(
                paper = Color(0xFFF6F6F4),
                card = Color(0xFFFFFFFF),
                ink = Color(0xFF141414),
                softInk = Color(0xFF686868),
                hairline = Color(0xFFE5E5E2),
                accent = Color(0xFF1B1B1B),
                onAccent = Color(0xFFFFFFFF),
                accentSoft = Color(0xFFEAEAE7),
                onAccentSoft = Color(0xFF141414),
                warm = Color(0xFF555555),
                bubbleOut = Color(0xFF1B1B1B),
                onBubbleOut = Color(0xFFFFFFFF),
            ).palette(),
            dark = Spec(
                paper = Color(0xFF0D0D0D),
                card = Color(0xFF171717),
                ink = Color(0xFFF2F2F0),
                softInk = Color(0xFFA0A09C),
                hairline = Color(0xFF2B2B2B),
                accent = Color(0xFFEDEDE8),
                onAccent = Color(0xFF121212),
                accentSoft = Color(0xFF282826),
                onAccentSoft = Color(0xFFF5F5F2),
                warm = Color(0xFFBDBDB8),
                bubbleOut = Color(0xFFEDEDE8),
                onBubbleOut = Color(0xFF121212),
            ).palette(),
        ),
    )

    fun byId(id: String?): ThemePreset =
        all.firstOrNull { it.id == id } ?: all.first { it.id == DEFAULT_ID }
}

private val LocalCognaraTokens = staticCompositionLocalOf {
    ThemePresets.byId(ThemePresets.DEFAULT_ID).light.tokens
}

@Composable
fun cognaraTokens(): CognaraTokens = LocalCognaraTokens.current

@Composable
fun cognaraHeroBrush(): Brush {
    val colors = cognaraTokens().heroColors
    return remember(colors) { Brush.linearGradient(colors = colors) }
}

private val AtelierTypography = Typography(
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
)

private val AtelierShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun CognaraTheme(
    themeMode: String,
    themePresetId: String = ThemePresets.DEFAULT_ID,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> isSystemInDarkTheme()
    }
    val preset = ThemePresets.byId(themePresetId)
    val palette = if (dark) preset.dark else preset.light
    val view = LocalView.current
    val lightBars = palette.tokens.topBar.luminance() > 0.5f
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = lightBars
        controller.isAppearanceLightNavigationBars = lightBars
    }
    CompositionLocalProvider(LocalCognaraTokens provides palette.tokens) {
        MaterialTheme(
            colorScheme = palette.scheme,
            typography = AtelierTypography,
            shapes = AtelierShapes,
            content = content,
        )
    }
}

private val CoverPalettes: List<List<Color>> = listOf(
    listOf(Color(0xFF1B56D6), Color(0xFF4A7BE8)),
    listOf(Color(0xFF2657B8), Color(0xFF5680D6)),
    listOf(Color(0xFF1E6BA8), Color(0xFF4E94CC)),
    listOf(Color(0xFF3A5AA8), Color(0xFF6780CA)),
    listOf(Color(0xFF2B5CA8), Color(0xFF5B89D4)),
    listOf(Color(0xFF1F4E96), Color(0xFF4C7EC4)),
    listOf(Color(0xFF3267B8), Color(0xFF5F90D8)),
    listOf(Color(0xFF3D66A8), Color(0xFF6B91CE)),
)

fun coverBrush(seed: Int): Brush {
    val palette = CoverPalettes[((seed % CoverPalettes.size) + CoverPalettes.size) % CoverPalettes.size]
    return Brush.linearGradient(colors = palette)
}

fun coverAccent(seed: Int): Color =
    CoverPalettes[((seed % CoverPalettes.size) + CoverPalettes.size) % CoverPalettes.size].first()
