package com.openminis.app.ui.chat

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.openminis.app.R
import com.openminis.app.ui.theme.LocalChatPalette
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PREVIEW_ENTRANCE_MS = 700
private const val PREVIEW_ASPECT_RATIO = 720f / 1640f

/** An on-demand sample with no dependency on, or writes to, the active chat wallpaper. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModelWallpaperPreview(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val isDark = LocalChatPalette.current.isDark
    val colors = MaterialTheme.colorScheme
    var family by rememberSaveable { mutableStateOf(ModelWallpaperFamily.DEEPSEEK) }
    var request by remember(context, isDark) { mutableIntStateOf(0) }
    var frame by remember(context, isDark) { mutableStateOf<PreviewFrame?>(null) }
    var playback by remember(context, isDark, family, request) { mutableStateOf<PreviewPlayback?>(null) }
    var failed by remember(context, isDark, family, request) { mutableStateOf(false) }

    val targetFamily = family
    LaunchedEffect(context, isDark, targetFamily, request) {
        val previous = frame
        val target = if (previous != null && previous.family == targetFamily) {
            previous
        } else {
            val image = context.decodePreviewAsset(targetFamily.asset(isDark))
            if (image == null) {
                failed = true
                return@LaunchedEffect
            }
            PreviewFrame(targetFamily, previous?.to, image)
        }
        // Opening the dialog (or changing theme) shows a still. Play only after user input.
        val sprite = if (request != 0 && ValueAnimator.areAnimatorsEnabled()) {
            context.decodePreviewAsset(targetFamily.entranceAsset())
        } else null
        frame = target
        if (sprite != null && ValueAnimator.areAnimatorsEnabled()) {
            val progress = Animatable(0f)
            playback = PreviewPlayback(sprite, progress.asState())
            progress.animateTo(1f, tween(durationMillis = PREVIEW_ENTRANCE_MS, easing = LinearEasing))
            playback = null
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.model_wallpaper_preview_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.model_wallpaper_preview_help),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                FlowRow(
                    modifier = Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ModelWallpaperFamily.entries.forEach { option ->
                        FilterChip(
                            selected = family == option,
                            onClick = {
                                if (family != option || failed) {
                                    family = option
                                    request++
                                }
                            },
                            label = { Text(stringResource(option.previewLabel)) },
                        )
                    }
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val backdrop = colors.surfaceContainerHighest
                    Box(
                        modifier = Modifier.widthIn(max = 132.dp).fillMaxWidth().aspectRatio(PREVIEW_ASPECT_RATIO)
                            .clip(MaterialTheme.shapes.large).background(backdrop),
                        contentAlignment = Alignment.Center,
                    ) {
                        val displayed = frame
                        val active = playback
                        when {
                            failed || displayed == null -> Text(
                                stringResource(
                                    if (failed) R.string.model_wallpaper_preview_unavailable
                                    else R.string.model_wallpaper_preview_loading,
                                ),
                                modifier = Modifier.padding(12.dp),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            active != null -> ModelWallpaperEntrance(
                                from = displayed.from,
                                to = displayed.to,
                                sprite = active.sprite,
                                family = displayed.family,
                                progress = active.progress,
                                backdrop = backdrop,
                                fromScrim = Color.Transparent,
                                toScrim = Color.Transparent,
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> Image(
                                displayed.to,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    if (ValueAnimator.areAnimatorsEnabled()) {
                        TextButton(onClick = { request++ }, enabled = frame?.family == family && !failed) {
                            Text(stringResource(R.string.model_wallpaper_preview_replay))
                        }
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
                }
            }
        }
    }
}

private class PreviewFrame(val family: ModelWallpaperFamily, val from: ImageBitmap?, val to: ImageBitmap)

private class PreviewPlayback(val sprite: ImageBitmap, val progress: State<Float>)

private val ModelWallpaperFamily.previewLabel: Int
    get() = when (this) {
        ModelWallpaperFamily.DEEPSEEK -> R.string.model_wallpaper_preview_deepseek
        ModelWallpaperFamily.CHATGPT -> R.string.model_wallpaper_preview_chatgpt
        ModelWallpaperFamily.GEMINI -> R.string.model_wallpaper_preview_gemini
        ModelWallpaperFamily.CLAUDE -> R.string.model_wallpaper_preview_claude
    }

private suspend fun Context.decodePreviewAsset(asset: String): ImageBitmap? = withContext(Dispatchers.IO) {
    try {
        assets.open(asset.removePrefix("file:///android_asset/")).use { stream ->
            BitmapFactory.decodeStream(stream)?.asImageBitmap()
        }
    } catch (_: IOException) {
        null
    }
}
