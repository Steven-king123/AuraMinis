package com.openminis.app.ui.chat

import org.junit.Assert.assertTrue
import org.junit.Test

class ModelWallpaperEntranceGeometryTest {
    @Test
    fun `wipe covers the short axis and closes outside the viewport`() {
        forEachGeometry { geometry, _, _ ->
            assertTrue(geometry.start.cross <= -1.99f)
            assertTrue(geometry.segments.last().end.cross >= geometry.crossSize + 1.99f)
            var previous = geometry.start
            for ((first, second, end) in geometry.segments) {
                assertTrue(previous.cross < first.cross)
                assertTrue(first.cross < second.cross)
                assertTrue(second.cross < end.cross)
                previous = end
            }
            for (step in 0..100) {
                val closure = geometry.revealClosure + geometry.spriteAlong(step / 100f)
                assertTrue(if (geometry.downward) closure < 0f else closure > geometry.alongSize)
            }
        }
    }

    @Test
    fun `entire sprite starts and finishes outside the viewport`() {
        forEachGeometry { geometry, width, height ->
            val spriteAlongSize = (if (geometry.downward) height else width) * geometry.scale
            val start = geometry.spriteAlong(0f)
            val end = geometry.spriteAlong(1f)
            if (geometry.downward) {
                assertTrue(start + spriteAlongSize < 0f)
                assertTrue(end > geometry.alongSize)
            } else {
                assertTrue(start > geometry.alongSize)
                assertTrue(end + spriteAlongSize < 0f)
            }
        }
    }

    private fun forEachGeometry(block: (WallpaperEntranceGeometry, Int, Int) -> Unit) {
        val sizes = listOf(1 to 1, 16 to 900, 900 to 16, 120 to 98, 360 to 800, 800 to 360, 2400 to 1080)
        for (shape in WallpaperEntranceShape.entries) {
            val (spriteWidth, spriteHeight) = when (shape) {
                WallpaperEntranceShape.GEMINI -> 759 to 960
                WallpaperEntranceShape.CHATGPT -> 960 to 931
                WallpaperEntranceShape.CLAUDE -> 960 to 811
                WallpaperEntranceShape.DEEPSEEK -> 960 to 703
            }
            for ((width, height) in sizes) {
                block(
                    WallpaperEntranceGeometry(width.toFloat(), height.toFloat(), spriteWidth, spriteHeight, shape),
                    spriteWidth,
                    spriteHeight,
                )
            }
        }
    }
}
