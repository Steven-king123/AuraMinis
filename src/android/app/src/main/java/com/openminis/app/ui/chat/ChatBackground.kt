package com.openminis.app.ui.chat

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.openminis.app.R
import com.openminis.app.ui.settings.SettingsSection
import com.openminis.app.ui.settings.SettingsSwitchRow
import com.openminis.app.ui.settings.SettingsValueRow
import com.openminis.app.ui.settings.getAppearancePrefs
import com.openminis.app.ui.theme.MinisAppearance
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Local appearance only; never a bitmap or provider attachment. Resize and glass are independent. */
data class ChatBackgroundState(
    val file: File?,
    val dim: Float,
    val messageOpacity: Float = ChatBackgroundPolicy.DEFAULT_MESSAGE_OPACITY,
    val glassEnabled: Boolean = ChatBackgroundPolicy.DEFAULT_GLASS_ENABLED,
    val resizeWithInput: Boolean = ChatBackgroundPolicy.DEFAULT_RESIZE_WITH_INPUT,
    val bundledAsset: String? = null,
    /** Resolved slot, not image luminance; null when there is no matching image. */
    val wallpaperIsDark: Boolean? = null,
) {
    val hasImage: Boolean get() = file != null || bundledAsset != null
}

/**
 * Share the holder, not its value: appearance updates invalidate only consumers that read
 * State.value, rather than replacing a local for the entire chat subtree. No IME state lives here.
 */
internal val LocalChatBackgroundState = staticCompositionLocalOf<State<ChatBackgroundState>?> { null }

/** Mount once around a chat root; standalone settings/components retain their own observer. */
@Composable
fun ChatBackgroundStateProvider(state: State<ChatBackgroundState>, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalChatBackgroundState provides state) {
        content()
    }
}

/** Reuse a root's observation without touching preferences or launching another file check. */
@Composable
fun rememberChatBackgroundState(): State<ChatBackgroundState> {
    val sharedState = LocalChatBackgroundState.current
    if (sharedState != null) return sharedState
    return rememberOwnedChatBackgroundState()
}

@Composable
private fun rememberOwnedChatBackgroundState(): State<ChatBackgroundState> {
    val catalog = rememberWallpaperCatalog()
    return remember(catalog) { derivedStateOf { catalog.value.chatState() } }
}

/**
 * Draw in a fixed viewport sibling of IME-padded content when !state.resizeWithInput;
 * use the original adaptive content bounds when state.resizeWithInput.
 * This layer does not resize itself or consume input, and draws nothing without an image.
 * Register its region with chatGlassSource; never wrap glass controls in the same source.
 * Keep opaque chat-list backgrounds transparent when state.hasImage. Glass control
 * containers become transparent only when glassEnabled; otherwise preserve their colors.
 */
@Composable
fun ChatBackgroundLayer(modifier: Modifier = Modifier) {
    val state by rememberChatBackgroundState()
    Wallpaper(state.wallpaper(), state.dim, modifier)
}

private fun ChatBackgroundState.wallpaper() = ResolvedWallpaper(file, bundledAsset, wallpaperIsDark)

@Composable
internal fun Wallpaper(
    wallpaper: ResolvedWallpaper,
    dim: Float,
    modifier: Modifier,
    maskIsDark: Boolean? = wallpaper.isDark,
) {
    // If an on-disk image fails to decode, retry the bundled image for this slot only.
    var customFailed by remember(wallpaper) { mutableStateOf(false) }
    var bundledFailed by remember(wallpaper) { mutableStateOf(false) }
    val model: Any? = wallpaper.file?.takeUnless { customFailed } ?: wallpaper.bundledAsset?.takeUnless { bundledFailed }
    var loaded by remember(model) { mutableStateOf(false) }
    Box(modifier) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { loaded = true },
                onError = { if (model is File) customFailed = true else bundledFailed = true },
            )
            if (loaded) {
                if (maskIsDark == null) {
                    WallpaperMask(dim)
                } else {
                    MinisAppearance(darkTheme = maskIsDark) { WallpaperMask(dim) }
                }
            }
        }
    }
}

@Composable
private fun WallpaperMask(dim: Float) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = dim)))
}

/** Drop directly into AppearanceScreen's SettingsScaffold content. No extra Scaffold/scroll. */
@Composable
fun ChatBackgroundSettings() {
    val context = LocalContext.current
    val application = context.applicationContext
    val catalog by rememberWallpaperCatalog()
    val state = catalog.chatState()
    val busy by ChatBackgroundStore.busy.collectAsState()
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var showModelPreview by rememberSaveable { mutableStateOf(false) }
    if (showModelPreview) ModelWallpaperPreview { showModelPreview = false }
    var pickingSlotName by rememberSaveable { mutableStateOf<String?>(null) }
    var draftDim by remember { mutableFloatStateOf(state.dim) }
    var dragging by remember { mutableStateOf(false) }
    var draftMessageOpacity by remember { mutableFloatStateOf(state.messageOpacity) }
    var draggingMessageOpacity by remember { mutableStateOf(false) }
    LaunchedEffect(state.dim) { if (!dragging) draftDim = state.dim }
    LaunchedEffect(state.messageOpacity) { if (!draggingMessageOpacity) draftMessageOpacity = state.messageOpacity }

    fun error(message: Int) {
        Toast.makeText(context, context.getString(message), Toast.LENGTH_LONG).show()
    }
    fun runOperation(block: suspend () -> Unit) {
        working = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ChatBackgroundImportException) {
                error(failure.messageRes)
            } catch (_: Exception) {
                error(R.string.chat_background_error_generic)
            } finally {
                working = false
                dragging = false
                draggingMessageOpacity = false
                draftMessageOpacity = ChatBackgroundPolicy.messageOpacity(getAppearancePrefs(application).getFloat(
                    ChatBackgroundPolicy.MESSAGE_OPACITY_KEY, ChatBackgroundPolicy.DEFAULT_MESSAGE_OPACITY))
                draftDim = ChatBackgroundPolicy.dim(
                    getAppearancePrefs(application).getFloat(ChatBackgroundPolicy.DIM_KEY, ChatBackgroundPolicy.DEFAULT_DIM),
                )
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val slot = WallpaperSlot.entries.firstOrNull { it.name == pickingSlotName }
        pickingSlotName = null
        if (uri != null && slot != null) runOperation { ChatBackgroundStore.importImage(application, slot, uri) }
    }
    val enabled = !busy && !working && pickingSlotName == null
    fun choose(slot: WallpaperSlot) {
        pickingSlotName = slot.name
        try {
            picker.launch("image/*")
        } catch (cancelled: CancellationException) {
            pickingSlotName = null
            throw cancelled
        } catch (_: Exception) {
            pickingSlotName = null
            error(R.string.chat_background_error_picker)
        }
    }
    val onMode: (WallpaperSurface, WallpaperMode) -> Unit = { surface, mode ->
        runOperation { ChatBackgroundStore.setWallpaperMode(application, surface, mode) }
    }
    val onRemove: (WallpaperSlot) -> Unit = { slot ->
        runOperation { ChatBackgroundStore.remove(application, slot) }
    }
    SettingsSection(
        header = stringResource(R.string.chat_background_title),
        footer = stringResource(R.string.chat_background_footer),
    ) {
        SettingsSwitchRow(
            title = stringResource(R.string.chat_glass_title),
            checked = state.glassEnabled,
            onCheckedChange = { value -> runOperation { ChatBackgroundStore.setGlassEnabled(application, value) } },
            enabled = enabled,
        )
        SettingsSwitchRow(
            title = stringResource(R.string.chat_background_resize_title),
            subtitle = stringResource(R.string.chat_background_resize_help),
            checked = state.resizeWithInput,
            onCheckedChange = { value -> runOperation { ChatBackgroundStore.setResizeWithInput(application, value) } },
            enabled = enabled,
        )
        SettingsSwitchRow(
            title = stringResource(R.string.chat_wallpaper_model_families_title),
            subtitle = stringResource(R.string.chat_wallpaper_model_families_help),
            checked = catalog.appearance.choices.modelFamiliesEnabled,
            onCheckedChange = { value -> runOperation { ChatBackgroundStore.setModelFamiliesEnabled(application, value) } },
            enabled = enabled,
        )
        SettingsSwitchRow(
            title = stringResource(R.string.chat_wallpaper_model_entrance_title),
            subtitle = stringResource(R.string.chat_wallpaper_model_entrance_help),
            checked = catalog.appearance.choices.modelEntranceEnabled,
            onCheckedChange = { value -> runOperation { ChatBackgroundStore.setModelEntranceEnabled(application, value) } },
            enabled = enabled && catalog.appearance.choices.modelFamiliesEnabled,
        )
        SettingsValueRow(stringResource(R.string.model_wallpaper_preview_title), value = "", onClick = { showModelPreview = true })
        WallpaperSlotSettings(WallpaperSurface.CHAT, catalog, enabled, busy || working, onMode, ::choose, onRemove)
        if (catalog.appearance.choices.modelFamiliesEnabled || catalog.hasAnyImage(WallpaperSurface.CHAT)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    stringResource(R.string.chat_background_dim, (draftDim * 100).roundToInt()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                val sliderDescription = stringResource(R.string.chat_background_dim_accessibility)
                Slider(
                    value = draftDim,
                    onValueChange = { dragging = true; draftDim = it },
                    onValueChangeFinished = {
                        val value = draftDim
                        runOperation { ChatBackgroundStore.setDim(application, value) }
                    },
                    enabled = enabled,
                    valueRange = 0f..1f,
                    modifier = Modifier.semantics { contentDescription = sliderDescription },
                )
                Text(stringResource(R.string.chat_message_opacity, (draftMessageOpacity * 100).roundToInt()),
                    style = MaterialTheme.typography.bodyMedium)
                val messageOpacityDescription = stringResource(R.string.chat_message_opacity_accessibility)
                Slider(
                    value = draftMessageOpacity,
                    onValueChange = { draggingMessageOpacity = true; draftMessageOpacity = it },
                    onValueChangeFinished = {
                        val value = draftMessageOpacity
                        runOperation { ChatBackgroundStore.setMessageOpacity(application, value) }
                    },
                    enabled = enabled, valueRange = 0f..1f,
                    modifier = Modifier.semantics { contentDescription = messageOpacityDescription },
                )
            }
        }
        // One shared preview for wallpaper, dim, message opacity, glass and resizing.
        ChatAppearancePreview(state, draftDim, draftMessageOpacity)
    }
    SettingsSection(header = stringResource(R.string.home_wallpaper_title)) {
        val followsChat = catalog.appearance.choices.homeFollowsChat
        SettingsSwitchRow(
            title = stringResource(R.string.home_wallpaper_follow_chat),
            checked = followsChat,
            onCheckedChange = { value -> runOperation { ChatBackgroundStore.setHomeFollowsChat(application, value) } },
            enabled = enabled,
            showDivider = !followsChat,
        )
        if (!followsChat) {
            WallpaperSlotSettings(WallpaperSurface.HOME, catalog, enabled, busy || working, onMode, ::choose, onRemove)
        }
    }
}

private fun WallpaperCatalog.hasAnyImage(surface: WallpaperSurface): Boolean =
    listOf(surface.light, surface.dark).any { customFile(it) != null || bundledAssets[it] != null }

private val WallpaperMode.labelRes: Int
    get() = when (this) {
        WallpaperMode.SYSTEM -> R.string.wallpaper_mode_system
        WallpaperMode.LIGHT -> R.string.wallpaper_mode_light
        WallpaperMode.DARK -> R.string.wallpaper_mode_dark
    }

@Composable
private fun WallpaperSlotSettings(
    surface: WallpaperSurface,
    catalog: WallpaperCatalog,
    enabled: Boolean,
    saving: Boolean,
    onMode: (WallpaperSurface, WallpaperMode) -> Unit,
    onChoose: (WallpaperSlot) -> Unit,
    onRemove: (WallpaperSlot) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val mode = catalog.appearance.choices.mode(surface)
    Box {
        SettingsValueRow(
            title = stringResource(R.string.wallpaper_mode_title),
            value = stringResource(mode.labelRes),
            onClick = if (enabled) ({ menuOpen = true }) else null,
        )
        DropdownMenu(expanded = menuOpen && enabled, onDismissRequest = { menuOpen = false }) {
            WallpaperMode.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes)) },
                    onClick = {
                        menuOpen = false
                        if (mode != option) onMode(surface, option)
                    },
                )
            }
        }
    }
    for (slot in listOf(surface.light, surface.dark)) {
        val canRemove = slot in catalog.appearance.choices.filenames
        val hasBuiltIn = slot in catalog.bundledAssets
        val imageLabel = if (slot.isDark) R.string.wallpaper_choose_dark else R.string.wallpaper_choose_light
        SettingsValueRow(
            title = stringResource(imageLabel),
            subtitle = stringResource(R.string.chat_background_image_limit),
            value = stringResource(when {
                saving -> R.string.chat_background_working
                catalog.customFile(slot) != null -> R.string.chat_background_selected
                hasBuiltIn -> R.string.wallpaper_bundled
                else -> R.string.chat_background_none
            }),
            icon = Icons.Outlined.Image,
            onClick = if (enabled) ({ onChoose(slot) }) else null,
            showDivider = canRemove || !slot.isDark,
        )
        if (canRemove) {
            val resetLabel = when {
                hasBuiltIn && slot.isDark -> R.string.wallpaper_reset_dark
                hasBuiltIn -> R.string.wallpaper_reset_light
                slot.isDark -> R.string.wallpaper_remove_dark
                else -> R.string.wallpaper_remove_light
            }
            SettingsValueRow(
                title = stringResource(resetLabel),
                value = "",
                icon = Icons.Outlined.DeleteOutline,
                onClick = if (enabled) ({ onRemove(slot) }) else null,
                showDivider = !slot.isDark,
            )
        }
    }
}

/** Isolated render state: never samples the real chat or another settings preview. */
@Composable
private fun ChatAppearancePreview(state: ChatBackgroundState, dim: Float, messageOpacity: Float) {
    var keyboardVisible by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(stringResource(R.string.chat_background_preview),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(bottom = 8.dp))
        SettingsSwitchRow(
            title = stringResource(R.string.chat_background_preview_keyboard),
            checked = keyboardVisible,
            onCheckedChange = { keyboardVisible = it },
            showDivider = false,
        )
        ChatGlassHost(enabled = state.glassEnabled) {
            Box(Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface)) {
                // The outer frame remains fixed; only adaptive mode crops to input space.
                Box(Modifier.fillMaxSize()
                    .padding(bottom = if (state.resizeWithInput && keyboardVisible) 88.dp else 0.dp)
                    .chatGlassSource(zIndex = 0f)) {
                    Wallpaper(state.wallpaper(), dim, Modifier.fillMaxSize())
                }
                val resolvedPreviewStyle = resolveMessageBackplateStyle(state.hasImage,
                    state.wallpaperIsDark ?: (MaterialTheme.colorScheme.background.luminance() < 0.5f), messageOpacity)
                val previewStyle = if (state.hasImage) resolvedPreviewStyle else resolvedPreviewStyle.copy(
                    background = androidx.compose.ui.graphics.Color.Transparent,
                    text = MaterialTheme.colorScheme.onSurface,
                )
                // Message opacity is manual and entirely independent of glass.
                Column(Modifier.fillMaxWidth().padding(top = 50.dp, start = 12.dp, end = 12.dp)
                    .chatGlassSource(zIndex = 1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.chat_message_preview_user), color = previewStyle.text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.align(Alignment.End)
                            .background(previewStyle.background, RoundedCornerShape(16.dp)).padding(12.dp))
                    Text(stringResource(R.string.chat_message_preview_thinking), color = previewStyle.text,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.background(previewStyle.background, RoundedCornerShape(16.dp)).padding(12.dp))
                    Text(stringResource(R.string.chat_background_preview_message), color = previewStyle.text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.background(previewStyle.background, RoundedCornerShape(16.dp)).padding(12.dp))
                }
                // All effects are siblings of sources: none can capture itself.
                Text(stringResource(R.string.chat_glass_preview_toolbar),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .chatGlassSurface(RoundedCornerShape(0.dp), MaterialTheme.colorScheme.surface).padding(12.dp))
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    Text(stringResource(R.string.chat_glass_preview_status),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp)
                            .chatGlassSurface(RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 14.dp, vertical = 6.dp))
                    Text(stringResource(R.string.chat_glass_preview_input),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(8.dp)
                            .chatGlassSurface(RoundedCornerShape(24.dp), MaterialTheme.colorScheme.surfaceContainer)
                            .padding(14.dp))
                    if (keyboardVisible) {
                        Box(Modifier.fillMaxWidth().height(88.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.chat_background_preview_keyboard_label),
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
