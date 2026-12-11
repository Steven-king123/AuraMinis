package com.openminis.app.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

private val ModelWallpaperFamily.entranceShape: WallpaperEntranceShape
    get() = when (this) {
        ModelWallpaperFamily.GEMINI -> WallpaperEntranceShape.GEMINI
        ModelWallpaperFamily.CHATGPT -> WallpaperEntranceShape.CHATGPT
        ModelWallpaperFamily.CLAUDE -> WallpaperEntranceShape.CLAUDE
        ModelWallpaperFamily.DEEPSEEK -> WallpaperEntranceShape.DEEPSEEK
    }

internal fun ModelWallpaperFamily.entranceAsset(): String =
    "file:///android_asset/wallpapers/model_entrance/${entranceShape.assetStem}.webp"

/**
 * Draws two registered, center-cropped wallpapers. The opaque part of the moving artwork
 * covers the only reveal boundary, including when it passes over the baked-in titles/faces.
 * The caller owns timing (700 ms), accessibility gating and the transition to the static layer.
 * Supply an opaque backdrop and the complete bundled sprite (including its transparent margins).
 */
@Composable
internal fun ModelWallpaperEntrance(
    from: ImageBitmap?,
    to: ImageBitmap,
    sprite: ImageBitmap,
    family: ModelWallpaperFamily,
    progress: State<Float>,
    backdrop: Color,
    fromScrim: Color,
    toScrim: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.drawWithCache {
        val shape = family.entranceShape
        val geometry = WallpaperEntranceGeometry(size.width, size.height, sprite.width, sprite.height, shape)
        val reveal = geometry.revealPath()
        val oldFrame = from?.let { centerCrop(it, size.width, size.height) }
        val newFrame = centerCrop(to, size.width, size.height)
        val rim = ColorFilter.tint(when (shape) {
            WallpaperEntranceShape.GEMINI -> Color(0xFFA7B4FF)
            WallpaperEntranceShape.CHATGPT -> Color(0xFFDAD6FB)
            WallpaperEntranceShape.CLAUDE -> Color(0xFFF3C895)
            WallpaperEntranceShape.DEEPSEEK -> Color(0xFF91BDEB)
        })
        val rimOffset = minOf(1.5.dp.toPx(), geometry.crossSize * .012f)

        onDrawBehind {
            if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
            val frame = progress.value.coerceIn(0f, 1f) // draw-phase read: no recomposition per frame
            clipRect {
                when {
                    frame >= 1f -> drawWallpaper(newFrame, backdrop, toScrim)
                    frame <= 0f -> drawWallpaper(oldFrame, backdrop, fromScrim)
                    else -> {
                        val motion = geometry.spriteAlong(frame)
                        drawWallpaper(oldFrame, backdrop, fromScrim)
                        // Move only the clip, not the incoming wallpaper or its scrim.
                        val dx = if (geometry.downward) 0f else motion
                        val dy = if (geometry.downward) motion else 0f
                        translate(dx, dy) {
                            clipPath(reveal) {
                                translate(-dx, -dy) { drawWallpaper(newFrame, backdrop, toScrim) }
                            }
                        }
                        val x = if (geometry.downward) geometry.spriteCross else motion
                        val y = if (geometry.downward) motion else geometry.spriteCross
                        // A small offset of the artwork's own alpha mask; no independent halo or wipe panel.
                        translate(x - rimOffset * .55f, y - rimOffset) {
                            scale(geometry.scale, geometry.scale, pivot = Offset.Zero) {
                                drawImage(sprite, alpha = .24f, colorFilter = rim)
                            }
                        }
                        translate(x, y) {
                            scale(geometry.scale, geometry.scale, pivot = Offset.Zero) {
                                drawImage(sprite)
                            }
                        }
                    }
                }
            }
        }
    }) { }
}

private fun WallpaperEntranceGeometry.revealPath() = Path().apply {
    if (downward) {
        moveTo(start.cross, start.along)
        for ((c1, c2, end) in segments) {
            cubicTo(c1.cross, c1.along, c2.cross, c2.along, end.cross, end.along)
        }
        lineTo(segments.last().end.cross, revealClosure)
        lineTo(start.cross, revealClosure)
    } else {
        moveTo(start.along, start.cross)
        for ((c1, c2, end) in segments) {
            cubicTo(c1.along, c1.cross, c2.along, c2.cross, end.along, end.cross)
        }
        lineTo(revealClosure, segments.last().end.cross)
        lineTo(revealClosure, start.cross)
    }
    close()
}

private data class WallpaperCrop(val bitmap: ImageBitmap, val size: IntSize, val offset: IntOffset)

private fun centerCrop(image: ImageBitmap, width: Float, height: Float): WallpaperCrop {
    val factor = max(width / image.width, height / image.height)
    val scaled = IntSize((image.width * factor).roundToInt(), (image.height * factor).roundToInt())
    val bounds = IntSize(width.roundToInt(), height.roundToInt())
    val offset = Alignment.Center.align(scaled, bounds, LayoutDirection.Ltr)
    return WallpaperCrop(image, scaled, offset)
}

private fun DrawScope.drawWallpaper(crop: WallpaperCrop?, backdrop: Color, scrim: Color) {
    drawRect(backdrop)
    if (crop != null) {
        drawImage(crop.bitmap, dstOffset = crop.offset, dstSize = crop.size, filterQuality = FilterQuality.Low)
        if (scrim.alpha > 0f) drawRect(scrim)
    }
}
