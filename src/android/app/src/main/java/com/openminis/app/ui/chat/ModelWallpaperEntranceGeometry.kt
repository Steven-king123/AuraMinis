package com.openminis.app.ui.chat

import kotlin.math.max

/** Artwork-space curves, measured against the shipped WebPs' alpha=255 interiors. */
internal enum class WallpaperEntranceShape(
    val assetStem: String,
    val portrait: List<SpinePoint>,
    val landscape: List<SpinePoint>,
) {
    GEMINI(
        "gemini",
        listOf(p(.115f, .504f), p(.25f, .49f), p(.50f, .515f), p(.75f, .509f), p(.885f, .502f)),
        listOf(p(.10f, .50f), p(.22f, .49f), p(.50f, .53f), p(.76f, .50f), p(.90f, .501f)),
    ),
    CHATGPT(
        "chatgpt",
        listOf(p(.10f, .45f), p(.31f, .50f), p(.59f, .54f), p(.78f, .51f), p(.90f, .47f)),
        listOf(p(.10f, .47f), p(.33f, .53f), p(.58f, .54f), p(.77f, .49f), p(.90f, .46f)),
    ),
    CLAUDE(
        "claude",
        listOf(p(.10f, .61f), p(.30f, .57f), p(.51f, .65f), p(.74f, .66f), p(.90f, .59f)),
        listOf(p(.10f, .79f), p(.18f, .73f), p(.29f, .65f), p(.47f, .55f), p(.70f, .51f), p(.90f, .48f)),
    ),
    DEEPSEEK(
        "deepseek",
        listOf(p(.10f, .842f), p(.15f, .825f), p(.17f, .807f), p(.19f, .745f), p(.20f, .70f),
            p(.22f, .65f), p(.245f, .615f), p(.32f, .566f), p(.47f, .48f), p(.64f, .35f),
            p(.78f, .24f), p(.91f, .135f)),
        listOf(p(.10f, .86f), p(.23f, .76f), p(.40f, .61f), p(.56f, .46f), p(.65f, .335f),
            p(.71f, .22f), p(.76f, .18f), p(.82f, .145f), p(.855f, .105f)),
    ),
}

private fun p(cross: Float, along: Float) = SpinePoint(cross, along)

/** Cross is X on a downward sweep and Y on a leftward sweep. Along is the other axis. */
internal data class SpinePoint(val cross: Float, val along: Float)

internal data class SpineSegment(val control1: SpinePoint, val control2: SpinePoint, val end: SpinePoint)

internal class WallpaperEntranceGeometry(
    width: Float,
    height: Float,
    spriteWidth: Int,
    spriteHeight: Int,
    shape: WallpaperEntranceShape,
) {
    val downward = height >= width
    val crossSize = if (downward) width else height
    val alongSize = if (downward) height else width
    private val knots = if (downward) shape.portrait else shape.landscape
    private val crossSpan = knots.last().cross - knots.first().cross
    private val crossPixels = if (downward) spriteWidth else spriteHeight
    private val alongPixels = if (downward) spriteHeight else spriteWidth
    // Keep the curve endpoints outside the clip, and don't minify the verified opaque
    // margin to a subpixel even in a very small resizable scene.
    val scale = max((crossSize + 4f) / (crossSpan * crossPixels), 160f / crossPixels)
    private val spriteCrossSize = crossPixels * scale
    private val spriteAlongSize = alongPixels * scale
    val spriteCross = (crossSize - spriteCrossSize * (knots.first().cross + knots.last().cross)) * .5f

    private fun place(point: SpinePoint) = SpinePoint(
        spriteCross + point.cross * spriteCrossSize,
        point.along * spriteAlongSize,
    )

    val start = place(knots.first())
    // Each cubic advances at constant speed across its interval. The small tangent
    // softens kinks, especially between the whale's fluke and body.
    val segments = knots.zipWithNext().mapIndexed { i, (a, b) ->
        val before = knots.getOrElse(i - 1) { a }
        val after = knots.getOrElse(i + 2) { b }
        val third = (b.cross - a.cross) / 3f
        val tangent = .72f * third
        val m0 = (b.along - before.along) / (b.cross - before.cross)
        val m1 = (after.along - a.along) / (after.cross - a.cross)
        SpineSegment(
            place(p(a.cross + third, a.along + tangent * m0)),
            place(p(b.cross - third, b.along - tangent * m1)),
            place(b),
        )
    }

    private val outsideBefore = -spriteAlongSize - 2f
    private val outsideAfter = alongSize + 2f

    // This closing edge moves with the spine but must never enter the viewport.
    val revealClosure = if (downward) -outsideAfter - 2f else alongSize - outsideBefore + 2f

    fun spriteAlong(progress: Float): Float {
        val fraction = if (downward) progress else 1f - progress
        return outsideBefore + (outsideAfter - outsideBefore) * fraction
    }
}
