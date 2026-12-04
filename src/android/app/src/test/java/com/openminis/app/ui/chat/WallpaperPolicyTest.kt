package com.openminis.app.ui.chat

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperPolicyTest {
    @Test fun defaultsFollowOsAndHomeInheritsTheEffectiveChatSlot() {
        val choices = WallpaperChoices()
        assertEquals(WallpaperMode.SYSTEM, WallpaperMode.parse(null))
        assertEquals(WallpaperMode.SYSTEM, WallpaperMode.parse("obsolete"))
        assertEquals(WallpaperMode.LIGHT, WallpaperMode.parse("LIGHT"))
        assertEquals(WallpaperMode.DARK, WallpaperMode.parse("DARK"))
        for (surface in WallpaperSurface.entries) {
            assertEquals(WallpaperSlot.CHAT_LIGHT, choices.activeSlot(surface, systemIsDark = false))
            assertEquals(WallpaperSlot.CHAT_DARK, choices.activeSlot(surface, systemIsDark = true))
        }
    }

    @Test fun fixedModesIgnoreOsAndHomeCanUseItsOwnMode() {
        val choices = WallpaperChoices(chatMode = WallpaperMode.DARK, homeMode = WallpaperMode.LIGHT)
        for (systemIsDark in listOf(false, true)) {
            assertEquals(WallpaperSlot.CHAT_DARK, choices.activeSlot(WallpaperSurface.CHAT, systemIsDark))
            assertEquals(WallpaperSlot.CHAT_DARK, choices.activeSlot(WallpaperSurface.HOME, systemIsDark))
            assertEquals(WallpaperSlot.HOME_LIGHT,
                choices.copy(homeFollowsChat = false).activeSlot(WallpaperSurface.HOME, systemIsDark))
        }
        val independentHome = choices.copy(homeFollowsChat = false, homeMode = WallpaperMode.SYSTEM)
        assertEquals(WallpaperSlot.HOME_LIGHT, independentHome.activeSlot(WallpaperSurface.HOME, false))
        assertEquals(WallpaperSlot.HOME_DARK, independentHome.activeSlot(WallpaperSurface.HOME, true))
    }

    @Test fun legacyFileFillsBothChatSlotsUntilEachIsEdited() {
        val legacy = "wallpaper-a.jpg"
        val prefs = mutableMapOf(ChatBackgroundPolicy.FILE_KEY to legacy)
        fun edit(slot: WallpaperSlot, filename: String?) {
            WallpaperPreferencePolicy.fileEdits(slot, filename, prefs::get).forEach { (key, value) ->
                if (value == null) prefs.remove(key) else prefs[key] = value
            }
        }

        assertEquals(mapOf(WallpaperSlot.CHAT_LIGHT to legacy, WallpaperSlot.CHAT_DARK to legacy),
            WallpaperPreferencePolicy.filenames(prefs::get))
        edit(WallpaperSlot.HOME_LIGHT, "wallpaper-b.jpg")
        assertEquals(legacy, prefs[ChatBackgroundPolicy.FILE_KEY])
        edit(WallpaperSlot.CHAT_DARK, null)
        assertFalse(ChatBackgroundPolicy.FILE_KEY in prefs)
        assertEquals(mapOf(WallpaperSlot.CHAT_LIGHT to legacy, WallpaperSlot.HOME_LIGHT to "wallpaper-b.jpg"),
            WallpaperPreferencePolicy.filenames(prefs::get))
        edit(WallpaperSlot.CHAT_LIGHT, "wallpaper-c.jpg")
        assertFalse(legacy in WallpaperPreferencePolicy.filenames(prefs::get).values)
    }

    @Test fun editingLegacySlotDoesNotOverwriteAnExplicitOtherSlot() {
        val prefs = mapOf(ChatBackgroundPolicy.FILE_KEY to "wallpaper-a.jpg",
            WallpaperSlot.CHAT_DARK.fileKey to "wallpaper-b.jpg")
        val changes = WallpaperPreferencePolicy.fileEdits(WallpaperSlot.CHAT_LIGHT, null, prefs::get)
        assertFalse(WallpaperSlot.CHAT_DARK.fileKey in changes)
        assertTrue(ChatBackgroundPolicy.FILE_KEY in changes)
        assertNull(changes[ChatBackgroundPolicy.FILE_KEY])
    }

    @Test fun customAndBuiltInCandidatesNeverBorrowFromOtherSlots() {
        val name = "wallpaper-a.jpg"
        val file = File(name)
        val builtIns = bundledWallpaperModels(setOf("chat_dark.png", "chat_dark.webp", "home_light.jpg", "README.md"))
        assertEquals(setOf(WallpaperSlot.CHAT_DARK, WallpaperSlot.HOME_LIGHT), builtIns.keys)
        assertEquals("file:///android_asset/wallpapers/chat_dark.webp", builtIns[WallpaperSlot.CHAT_DARK])
        val choices = WallpaperChoices(filenames = mapOf(WallpaperSlot.CHAT_DARK to name), homeFollowsChat = false)
        val catalog = WallpaperCatalog(WallpaperAppearance(choices, 0.65f, 0.8f, false, false),
            systemIsDark = true, readableFiles = mapOf(name to file), bundledAssets = builtIns)

        assertEquals(file, catalog.chatState().file)
        assertEquals(true, catalog.chatState().wallpaperIsDark)
        assertEquals(builtIns[WallpaperSlot.CHAT_DARK], catalog.chatState().bundledAsset)
        assertEquals(ResolvedWallpaper(), catalog.resolve(WallpaperSurface.HOME))
        val withoutCustom = catalog.copy(readableFiles = emptyMap())
        assertEquals(ResolvedWallpaper(bundledAsset = builtIns[WallpaperSlot.CHAT_DARK], isDark = true),
            withoutCustom.resolve(WallpaperSurface.CHAT))
        val light = catalog.copy(systemIsDark = false)
        assertFalse(light.chatState().hasImage)
        assertNull(light.chatState().wallpaperIsDark)
        assertEquals(ResolvedWallpaper(bundledAsset = builtIns[WallpaperSlot.HOME_LIGHT], isDark = false),
            light.resolve(WallpaperSurface.HOME))
    }
}
