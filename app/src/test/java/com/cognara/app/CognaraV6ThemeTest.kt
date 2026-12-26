package com.cognara.app

import androidx.compose.ui.graphics.luminance
import com.cognara.app.data.AppSettings
import com.cognara.app.ui.ThemePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.6.0 主题系统纯逻辑测试：预设清单、未知 id 回退、明暗亮度关系、
 * tokens 标记与气泡对比。只触 ThemePresets / AppSettings，不调用
 * Composable，纯 JVM 即可跑。
 */
class CognaraV6ThemeTest {

    @Test
    fun presetsAreFiveWithUniqueIds() {
        assertEquals(5, ThemePresets.all.size)
        val ids = ThemePresets.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(
            setOf("COGNARA", "TELEGRAM_BLUE", "MINT", "SUNSET", "INK"),
            ids.toSet(),
        )
        assertEquals("COGNARA", ThemePresets.DEFAULT_ID)
        ThemePresets.all.forEach { preset ->
            assertTrue(preset.label.isNotBlank())
            assertTrue(preset.description.isNotBlank())
        }
    }

    @Test
    fun byIdFallsBackToDefaultForUnknownOrNull() {
        assertEquals(ThemePresets.DEFAULT_ID, ThemePresets.byId(null).id)
        assertEquals(ThemePresets.DEFAULT_ID, ThemePresets.byId("").id)
        assertEquals(ThemePresets.DEFAULT_ID, ThemePresets.byId("NO_SUCH_THEME").id)
        ThemePresets.all.forEach { preset ->
            assertEquals(preset.id, ThemePresets.byId(preset.id).id)
        }
    }

    @Test
    fun lightBackgroundIsBrighterThanDarkForEveryPreset() {
        ThemePresets.all.forEach { preset ->
            assertTrue(
                "${preset.id} light background should be brighter than dark",
                preset.light.scheme.background.luminance() >
                    preset.dark.scheme.background.luminance(),
            )
            assertTrue(
                "${preset.id} light chat background should be brighter than dark",
                preset.light.tokens.chatBackground.luminance() >
                    preset.dark.tokens.chatBackground.luminance(),
            )
        }
    }

    @Test
    fun tokensDarkFlagMatchesVariant() {
        ThemePresets.all.forEach { preset ->
            assertFalse("${preset.id} light tokens.dark", preset.light.tokens.dark)
            assertTrue("${preset.id} dark tokens.dark", preset.dark.tokens.dark)
        }
    }

    @Test
    fun bubbleTextDiffersFromBubbleBackground() {
        ThemePresets.all.forEach { preset ->
            listOf(preset.light, preset.dark).forEach { palette ->
                assertNotEquals(palette.tokens.bubbleIn, palette.tokens.onBubbleIn)
                assertNotEquals(palette.tokens.bubbleOut, palette.tokens.onBubbleOut)
                assertNotEquals(palette.tokens.sendButton, palette.tokens.onSendButton)
                assertNotEquals(palette.tokens.topBar, palette.tokens.onTopBar)
                assertTrue(palette.tokens.heroColors.size >= 2)
            }
        }
    }

    @Test
    fun topBarBrightnessMatchesVariantForStatusIcons() {
        // Status-bar icon brightness is derived from topBar luminance:
        // light variants need a light top bar, dark variants a dark one.
        ThemePresets.all.forEach { preset ->
            assertTrue(
                "${preset.id} light topBar should be light",
                preset.light.tokens.topBar.luminance() > 0.5f,
            )
            assertTrue(
                "${preset.id} dark topBar should be dark",
                preset.dark.tokens.topBar.luminance() < 0.5f,
            )
        }
    }

    @Test
    fun appSettingsDefaultsToCognaraPreset() {
        assertEquals("COGNARA", AppSettings().themePresetId)
        assertEquals(ThemePresets.DEFAULT_ID, AppSettings().themePresetId)
    }
}
