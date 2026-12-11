package com.openminis.app.ui.chat

import android.content.SharedPreferences
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.openminis.app.ui.settings.getAppearancePrefs
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val BUNDLED_FOLDER = "wallpapers"

/** Coil loads only the selected local image; this snapshot holds no decoded image data. */
internal data class ResolvedWallpaper(
    val file: File? = null,
    val bundledAsset: String? = null,
    val isDark: Boolean? = null,
) {
    val hasImage: Boolean get() = file != null || bundledAsset != null
}

internal data class WallpaperAppearance(
    val choices: WallpaperChoices,
    val dim: Float,
    val messageOpacity: Float,
    val glassEnabled: Boolean,
    val resizeWithInput: Boolean,
)

internal data class WallpaperCatalog(
    val appearance: WallpaperAppearance,
    val systemIsDark: Boolean,
    val readableFiles: Map<String, File>,
    val bundledAssets: Map<WallpaperSlot, String>,
    val chatFallbackReady: Boolean = true,
) {
    fun customFile(slot: WallpaperSlot): File? = readableFiles[appearance.choices.filenames[slot]]

    fun resolve(surface: WallpaperSurface): ResolvedWallpaper {
        val slot = appearance.choices.activeSlot(surface, systemIsDark)
        val file = customFile(slot)
        val bundled = bundledAssets[slot]
        return ResolvedWallpaper(file, bundled, slot.isDark.takeIf { file != null || bundled != null })
    }

    fun chatState(): ChatBackgroundState {
        return chatState(resolve(WallpaperSurface.CHAT))
    }

    fun chatState(wallpaper: ResolvedWallpaper): ChatBackgroundState {
        return ChatBackgroundState(
            file = wallpaper.file,
            dim = appearance.dim,
            messageOpacity = appearance.messageOpacity,
            glassEnabled = appearance.glassEnabled,
            resizeWithInput = appearance.resizeWithInput,
            bundledAsset = wallpaper.bundledAsset,
            wallpaperIsDark = wallpaper.isDark,
        )
    }
}

internal fun bundledWallpaperModels(names: Set<String>): Map<WallpaperSlot, String> = buildMap {
    for (slot in WallpaperSlot.entries) {
        val name = listOf("webp", "jpg", "png").asSequence()
            .map { "${slot.assetStem}.$it" }.firstOrNull { it in names }
        if (name != null) put(slot, "file:///android_asset/$BUNDLED_FOLDER/$name")
    }
}

/** One observer per wallpaper owner, never per image or message. No migration or bitmap IO at startup. */
@Composable
internal fun rememberWallpaperCatalog(): State<WallpaperCatalog> {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { getAppearancePrefs(context) }
    // MainActivity's theme override changes Compose palettes, not Android's uiMode.
    val systemIsDark = rememberUpdatedState(isSystemInDarkTheme())
    val appearance = remember(prefs) { mutableStateOf(prefs.readWallpaperAppearance()) }
    val readableFiles = remember(context) { mutableStateOf(emptyMap<String, File>()) }
    val validatedNames = remember(context) { mutableStateOf(emptySet<String>()) }
    val bundledAssets = remember(context) { mutableStateOf<Map<WallpaperSlot, String>?>(null) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in observedWallpaperKeys) appearance.value = prefs.readWallpaperAppearance()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        appearance.value = prefs.readWallpaperAppearance()
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val filenames = appearance.value.choices.filenames.values.toSet()
    LaunchedEffect(context, filenames) {
        readableFiles.value = if (filenames.isEmpty()) emptyMap() else withContext(Dispatchers.IO) {
            buildMap {
                for (name in filenames) {
                    ChatBackgroundStore.readableFile(context, name)?.let { put(name, it) }
                }
            }
        }
        validatedNames.value = filenames
    }
    LaunchedEffect(context) {
        bundledAssets.value = withContext(Dispatchers.IO) {
            val names = try {
                context.assets.list(BUNDLED_FOLDER)?.toSet().orEmpty()
            } catch (_: IOException) {
                emptySet()
            }
            bundledWallpaperModels(names)
        }
    }
    return remember(appearance, readableFiles, validatedNames, bundledAssets, systemIsDark) {
        derivedStateOf {
            val current = appearance.value
            val assets = bundledAssets.value
            val currentChatNames = listOfNotNull(
                current.choices.filenames[WallpaperSlot.CHAT_LIGHT],
                current.choices.filenames[WallpaperSlot.CHAT_DARK],
            )
            WallpaperCatalog(current, systemIsDark.value, readableFiles.value, assets.orEmpty(),
                assets != null && validatedNames.value.containsAll(currentChatNames))
        }
    }
}

private val observedWallpaperKeys = WallpaperPreferencePolicy.keys + setOf(
    ChatBackgroundPolicy.DIM_KEY, ChatBackgroundPolicy.MESSAGE_OPACITY_KEY,
    ChatBackgroundPolicy.GLASS_ENABLED_KEY, ChatBackgroundPolicy.RESIZE_WITH_INPUT_KEY,
)

private fun SharedPreferences.readWallpaperAppearance(): WallpaperAppearance {
    val read = all // One snapshot: even a multi-key legacy upgrade is observed atomically.
    return WallpaperAppearance(
        choices = WallpaperChoices(
            filenames = WallpaperPreferencePolicy.filenames { read[it] as? String },
            chatMode = WallpaperMode.parse(read[WallpaperSurface.CHAT.modeKey] as? String),
            homeMode = WallpaperMode.parse(read[WallpaperSurface.HOME.modeKey] as? String),
            homeFollowsChat = read[WallpaperPreferencePolicy.HOME_FOLLOWS_CHAT_KEY] as? Boolean ?: true,
            modelFamiliesEnabled = read[WallpaperPreferencePolicy.MODEL_FAMILIES_KEY] as? Boolean ?: false,
            modelEntranceEnabled = read[WallpaperPreferencePolicy.MODEL_ENTRANCE_KEY] as? Boolean ?: false,
        ),
        dim = ChatBackgroundPolicy.dim(read[ChatBackgroundPolicy.DIM_KEY] as? Float ?: ChatBackgroundPolicy.DEFAULT_DIM),
        messageOpacity = ChatBackgroundPolicy.messageOpacity(
            read[ChatBackgroundPolicy.MESSAGE_OPACITY_KEY] as? Float ?: ChatBackgroundPolicy.DEFAULT_MESSAGE_OPACITY,
        ),
        glassEnabled = read[ChatBackgroundPolicy.GLASS_ENABLED_KEY] as? Boolean ?: ChatBackgroundPolicy.DEFAULT_GLASS_ENABLED,
        resizeWithInput = read[ChatBackgroundPolicy.RESIZE_WITH_INPUT_KEY] as? Boolean
            ?: ChatBackgroundPolicy.DEFAULT_RESIZE_WITH_INPUT,
    )
}
