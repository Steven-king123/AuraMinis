package com.openminis.app.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBackgroundLabelContrastTest {
    @Test fun noWallpaperKeepsTheThemeColors() {
        assertNull(chatWallpaperLabelPalette(null))
    }

    @Test fun lightWallpaperUsesDarkOpaqueLabelsAndLightShadow() {
        val palette = requireNotNull(chatWallpaperLabelPalette(false))
        assertTrue(palette.name.alpha == 1f && palette.thinking.alpha == 1f)
        assertTrue(contrast(palette.name, Color(0xFFDED8E9)) >= 4.5f)
        assertTrue(contrast(palette.thinking, Color(0xFFDED8E9)) >= 4.5f)
        assertTrue(palette.shadow.luminance() > 0.9f)
    }

    @Test fun darkWallpaperUsesLightOpaqueLabelsAndDarkShadow() {
        val palette = requireNotNull(chatWallpaperLabelPalette(true))
        assertTrue(palette.name.alpha == 1f && palette.thinking.alpha == 1f)
        assertTrue(contrast(palette.name, Color(0xFF49405C)) >= 4.5f)
        assertTrue(contrast(palette.thinking, Color(0xFF49405C)) >= 4.5f)
        assertTrue(palette.shadow.luminance() < 0.1f)
    }

    private fun contrast(a: Color, b: Color): Float {
        val first = a.luminance()
        val second = b.luminance()
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }
}
