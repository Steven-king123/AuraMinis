package com.openminis.app.ui.chat

import com.openminis.app.ProductionSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source guards for composition ownership, not a substitute for Compose runtime tests.
 * Keep observation/IO behind the standalone fallback and distribute the State holder
 * unchanged so every message can subscribe without owning another preference listener.
 */
class ChatBackgroundSharedStateSourceTest {
    private val background = ProductionSources.read("ui/chat/ChatBackground.kt")
    private val backplate = ProductionSources.read("ui/chat/ChatMessageBackplate.kt")
    private val catalog = ProductionSources.read("ui/chat/WallpaperAppearance.kt")
    private val policy = ProductionSources.read("ui/chat/WallpaperPolicy.kt")
    private val scene = ProductionSources.read("ui/chat/ChatWallpaperScene.kt")

    private fun section(start: String, end: String): String {
        val from = background.indexOf(start)
        assertTrue("missing section: $start", from >= 0)
        val to = background.indexOf(end, from + start.length)
        assertTrue("missing end: $end", to > from)
        return background.substring(from, to)
    }

    @Test fun localIsNullableAndCarriesTheStableHolderNotASnapshot() {
        assertTrue(background.contains(
            "LocalChatBackgroundState = staticCompositionLocalOf<State<ChatBackgroundState>?> { null }",
        ))
        val provider = section("fun ChatBackgroundStateProvider(", "fun rememberChatBackgroundState()")
        assertTrue(provider.contains("state: State<ChatBackgroundState>"))
        assertTrue(provider.contains("content: @Composable () -> Unit"))
        assertTrue(provider.contains("CompositionLocalProvider(LocalChatBackgroundState provides state)"))
        assertTrue(provider.contains("content()"))
        assertFalse("provider must not subscribe to every value update", provider.contains("state.value"))
        assertFalse("provider must not own observation", provider.contains("rememberOwnedChatBackgroundState("))
        assertFalse("no high-frequency keyboard state in the local provider", provider.contains("WindowInsets"))
    }

    @Test fun sharedPathReturnsBeforeAnyOwnedObservation() {
        val lookup = section("fun rememberChatBackgroundState()", "private fun rememberOwnedChatBackgroundState()")
        val read = lookup.indexOf("val sharedState = LocalChatBackgroundState.current")
        val reuse = lookup.indexOf("if (sharedState != null) return sharedState")
        val fallback = lookup.indexOf("return rememberOwnedChatBackgroundState()")
        assertTrue(read >= 0 && reuse > read && fallback > reuse)
        listOf("LocalContext.current", "getAppearancePrefs(", "DisposableEffect(",
            "LaunchedEffect(", "state.value", "rememberChatBackgroundState()\n").forEach {
            assertFalse("shared path must not perform or copy $it", lookup.contains(it))
        }
    }

    @Test fun onlyTheCatalogOwnsAndDisposesPreferenceObservation() {
        val owned = section("private fun rememberOwnedChatBackgroundState()", "fun ChatBackgroundLayer(")
        assertTrue(owned.contains("val catalog = rememberWallpaperCatalog()"))
        assertFalse(owned.contains("rememberChatBackgroundState("))
        val register = "prefs.registerOnSharedPreferenceChangeListener(listener)"
        val unregister = "prefs.unregisterOnSharedPreferenceChangeListener(listener)"
        assertFalse(background.contains(register))
        assertEquals(1, catalog.split(register).size - 1)
        assertEquals(1, catalog.split(unregister).size - 1)
        val registration = catalog.indexOf(register)
        assertTrue(catalog.indexOf("appearance.value = prefs.readWallpaperAppearance()", registration) > registration)
        assertTrue(catalog.contains("onDispose { $unregister }"))
    }

    @Test fun fileAndBundledValidationRemainCancellableIoWithoutClobberingAppearance() {
        assertTrue(catalog.contains("LaunchedEffect(context, filenames)"))
        assertTrue(catalog.contains("withContext(Dispatchers.IO) {"))
        assertTrue(catalog.contains("ChatBackgroundStore.readableFile(context, name)"))
        assertTrue(catalog.contains("context.assets.list(BUNDLED_FOLDER)"))
        assertTrue(catalog.contains("WallpaperCatalog(current, systemIsDark.value, readableFiles.value, assets.orEmpty(),"))
        assertTrue(catalog.contains("assets != null && validatedNames.value.containsAll(currentChatNames)"))
        assertTrue(scene.contains("takeIf { chatFallbackReady }"))
        assertTrue(catalog.contains("readableFiles[appearance.choices.filenames[slot]]"))
    }

    @Test fun clearAndEveryAppearancePreferenceStillPropagate() {
        assertTrue(catalog.contains("key == null || key in observedWallpaperKeys"))
        assertTrue(catalog.contains("observedWallpaperKeys = WallpaperPreferencePolicy.keys"))
        assertTrue(policy.contains("+ ChatBackgroundPolicy.FILE_KEY"))
        listOf("DIM_KEY", "MESSAGE_OPACITY_KEY", "GLASS_ENABLED_KEY", "RESIZE_WITH_INPUT_KEY").forEach {
            assertTrue(catalog.contains("read[ChatBackgroundPolicy.$it]"))
        }
    }

    @Test fun wallpaperAndMessageConsumersReadValueAtTheirOwnCompositionScope() {
        val layer = section("fun ChatBackgroundLayer(", "internal fun Wallpaper(")
        assertTrue(layer.contains("val state by rememberChatBackgroundState()"))
        assertTrue(layer.contains("Wallpaper(state.wallpaper(), state.dim, modifier)"))
        assertTrue(backplate.contains("val state by rememberChatBackgroundState()"))
        assertTrue(backplate.contains("hasImage = state.hasImage"))
        assertTrue(backplate.contains("opacity = state.messageOpacity"))
        assertFalse(backplate.contains("getAppearancePrefs("))
        assertFalse(backplate.contains("ChatBackgroundStore.file("))
    }

    @Test fun standaloneSettingsKeepObservationAndPreviewKeepsExplicitDrafts() {
        val settings = section("fun ChatBackgroundSettings()", "private fun ChatAppearancePreview(")
        assertTrue(settings.contains("val catalog by rememberWallpaperCatalog()"))
        assertTrue(settings.contains("val state = catalog.chatState()"))
        assertTrue(settings.contains("ChatAppearancePreview(state, draftDim, draftMessageOpacity)"))
        val preview = background.substring(background.indexOf("private fun ChatAppearancePreview("))
        assertTrue(preview.contains("state: ChatBackgroundState, dim: Float, messageOpacity: Float"))
        assertTrue(preview.contains("Wallpaper(state.wallpaper(), dim, Modifier.fillMaxSize())"))
        assertTrue(preview.contains("state.wallpaperIsDark ?:"))
        assertFalse("preview must use the explicit snapshot", preview.contains("rememberWallpaperCatalog("))
        assertFalse("preview must not own another observer", preview.contains("rememberChatBackgroundState("))
    }
}
