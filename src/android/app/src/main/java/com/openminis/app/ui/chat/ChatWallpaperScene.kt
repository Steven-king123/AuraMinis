package com.openminis.app.ui.chat

import android.animation.ValueAnimator
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import com.openminis.app.ui.theme.ChatColors
import com.openminis.app.ui.theme.MinisAppearance
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

private const val WALLPAPER_FADE_MS = 150
private const val WALLPAPER_ENTRANCE_MS = 700

internal data class ChatWallpaperRequest(
    val family: ModelWallpaperFamily?,
    val isDark: Boolean,
    // Null means the regular wallpaper lookup is still in progress, not that it has no artwork.
    val fallback: ResolvedWallpaper?,
) {
    val familyWallpaper: ResolvedWallpaper?
        get() = family?.let { ResolvedWallpaper(bundledAsset = it.asset(isDark), isDark = isDark) }
}

internal fun WallpaperCatalog.chatRequest(selection: ChatWallpaperSelection?): ChatWallpaperRequest? {
    if (appearance.choices.modelFamiliesEnabled && selection == null) return null
    val family = if (appearance.choices.modelFamiliesEnabled) {
        ModelWallpaperFamily.fromModelId(selection?.modelId)
    } else null
    val slot = appearance.choices.activeSlot(WallpaperSurface.CHAT, systemIsDark)
    return ChatWallpaperRequest(family, slot.isDark, resolve(WallpaperSurface.CHAT).takeIf { chatFallbackReady })
}

internal data class ReadyChatWallpaper(
    val family: ModelWallpaperFamily?,
    val isDark: Boolean,
    val wallpaper: ResolvedWallpaper,
    val image: BitmapDrawable?,
)

internal class ChatWallpaperScene(
    val backgroundState: State<ChatBackgroundState>,
    val displayed: State<ReadyChatWallpaper?>,
    val incoming: State<ReadyChatWallpaper?>,
    val fade: State<Float>,
    val sprite: State<BitmapDrawable?>,
    val emptyChat: Boolean,
)

/** One chat scene owns decoding and presentation. Nothing in the transcript owns a request. */
@Composable
internal fun rememberChatWallpaperScene(
    selection: StateFlow<ChatWallpaperSelection?>,
    emptyChat: Boolean,
    claimNewChatEntrance: () -> Boolean,
): ChatWallpaperScene {
    val context = LocalContext.current.applicationContext
    val catalog = rememberWallpaperCatalog()
    val committed = selection.collectAsState()
    val target = remember(catalog, committed) { derivedStateOf { catalog.value.chatRequest(committed.value) } }
    val request = target.value
    val revision = committed.value?.userRevision ?: 0L
    val latestEmpty by rememberUpdatedState(emptyChat)
    val claimIntro by rememberUpdatedState(claimNewChatEntrance)
    val entranceEnabled = catalog.value.appearance.choices.modelEntranceEnabled
    val displayed = remember(selection) { mutableStateOf<ReadyChatWallpaper?>(null) }
    val incoming = remember(selection) { mutableStateOf<ReadyChatWallpaper?>(null) }
    val sprite = remember(selection) { mutableStateOf<BitmapDrawable?>(null) }
    val fade = remember(selection) { Animatable(1f) }
    var presentedRevision by remember(selection) { mutableStateOf(revision) }
    var sawResolvedSelection by remember(selection) { mutableStateOf(false) }

    // Fallback discovery must not restart an already-loading family or its animation.
    val family = request?.family
    val isDark = request?.isDark
    val ordinary = request?.fallback?.takeIf { family == null }
    LaunchedEffect(selection, family, isDark, ordinary, revision, entranceEnabled) {
        if (isDark == null) return@LaunchedEffect
        val loader = context.imageLoader
        if (family == null && ordinary == null) return@LaunchedEffect
        val nextFamily = family?.let { ResolvedWallpaper(bundledAsset = it.asset(isDark), isDark = isDark) }
        val artwork = loader.decodeWallpaper(context, nextFamily?.bundledAsset)
        val next = if (artwork != null && nextFamily != null) {
            ReadyChatWallpaper(family, isDark, nextFamily, artwork)
        } else {
            val fallback = ordinary ?: snapshotFlow { target.value?.fallback }.first { it != null }
                ?: return@LaunchedEffect
            val image = loader.decodeWallpaper(context, fallback.file)
                ?: loader.decodeWallpaper(context, fallback.bundledAsset)
            ReadyChatWallpaper(null, isDark, fallback.takeIf { image != null } ?: ResolvedWallpaper(), image)
        }
        val previous = displayed.value
        val first = !sawResolvedSelection && selection.value != null
        val changedByChoice = revision != presentedRevision && previous != null &&
            previous.family != next.family && previous.isDark == next.isDark
        if (first) sawResolvedSelection = true
        // Claim only after the first real selection exists. Even if disabled or unknown,
        // opening settings later must not retroactively replay the draft's entrance.
        val initial = first && claimIntro()
        val motion = wallpaperMotion(initial, changedByChoice, next.family != null, latestEmpty,
            entranceEnabled, ValueAnimator.areAnimatorsEnabled())
        val foreground = if (motion == WallpaperMotion.ENTRANCE) {
            next.family?.let { loader.decodeWallpaper(context, it.entranceAsset()) }
        } else null
        val actualMotion = if (motion == WallpaperMotion.ENTRANCE && foreground == null) WallpaperMotion.SNAP else motion
        if (actualMotion != WallpaperMotion.SNAP) {
            fade.snapTo(0f)
            sprite.value = foreground
            incoming.value = next
            try {
                fade.animateTo(1f, tween(
                    durationMillis = if (actualMotion == WallpaperMotion.ENTRANCE) WALLPAPER_ENTRANCE_MS else WALLPAPER_FADE_MS,
                    easing = LinearEasing,
                ))
            } finally {
                // Cancellation by a newer selection keeps the last legible, committed frame.
                incoming.value = null
                sprite.value = null
            }
        }
        displayed.value = next
        presentedRevision = revision
    }

    val state = remember(catalog, displayed) {
        derivedStateOf { catalog.value.chatState(displayed.value?.wallpaper ?: ResolvedWallpaper()) }
    }
    return ChatWallpaperScene(state, displayed, incoming, fade.asState(), sprite, emptyChat)
}

private suspend fun ImageLoader.decodeWallpaper(context: android.content.Context, model: Any?): BitmapDrawable? {
    if (model == null) return null
    // Bundled images and the store's re-encoded JPEGs are bounded static bitmaps.
    val request = ImageRequest.Builder(context).data(model).size(Size.ORIGINAL)
        .allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()
    return (execute(request) as? SuccessResult)?.drawable as? BitmapDrawable
}

@Composable
internal fun ChatBackgroundLayer(scene: ChatWallpaperScene, modifier: Modifier = Modifier) {
    val displayed by scene.displayed
    val incoming by scene.incoming
    val sprite by scene.sprite
    val state by scene.backgroundState
    val target = incoming
    val overlay = sprite
    fun dim(frame: ReadyChatWallpaper?) = if (scene.emptyChat && frame?.family != null) 0f else state.dim
    Box(modifier) {
        if (target?.family != null && target.image != null && overlay != null) {
            val source = displayed
            val fromBitmap = remember(source?.image) { source?.image?.bitmap?.asImageBitmap() }
            val toBitmap = remember(target.image) { target.image.bitmap.asImageBitmap() }
            val spriteBitmap = remember(overlay) { overlay.bitmap.asImageBitmap() }
            val fromScrim = wallpaperScrim(source, dim(source))
            val toScrim = wallpaperScrim(target, dim(target))
            ModelWallpaperEntrance(fromBitmap, toBitmap, spriteBitmap, target.family, scene.fade,
                ChatColors.background, fromScrim, toScrim, Modifier.fillMaxSize())
        } else {
            displayed?.takeIf { it.image != null }?.let { WallpaperFrame(it, dim(it), Modifier.fillMaxSize()) }
            target?.let {
                WallpaperFrame(it, dim(it), Modifier.fillMaxSize().graphicsLayer { alpha = scene.fade.value })
            }
        }
    }
}

@Composable
private fun wallpaperScrim(frame: ReadyChatWallpaper?, dim: Float): Color {
    if (frame?.image == null || dim <= 0f) return Color.Transparent
    return com.openminis.app.ui.theme.wallpaperSurfaceColor(frame.isDark).copy(alpha = dim)
}

@Composable
private fun WallpaperFrame(frame: ReadyChatWallpaper, dim: Float, modifier: Modifier) {
    Box(modifier) {
        val image = frame.image
        if (image == null) {
            Box(Modifier.fillMaxSize().background(ChatColors.background))
        } else {
            val bitmap = remember(image) { image.bitmap.asImageBitmap() }
            Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            MinisAppearance(darkTheme = frame.isDark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = dim)))
            }
        }
    }
}
