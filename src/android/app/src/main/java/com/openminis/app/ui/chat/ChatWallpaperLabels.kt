package com.openminis.app.ui.chat

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import com.openminis.app.ui.theme.ChatColors

@Immutable
internal data class ChatWallpaperLabelPalette(
    val name: Color,
    val thinking: Color,
    val shadow: Color,
)

private val LightWallpaperLabels = ChatWallpaperLabelPalette(
    name = Color(0xFF171426),
    thinking = Color(0xFF332B48),
    shadow = Color(0xE6FFFFFF),
)

private val DarkWallpaperLabels = ChatWallpaperLabelPalette(
    name = Color(0xFFF9F6FF),
    thinking = Color(0xFFF0E9FF),
    shadow = Color(0xE6000000),
)

internal fun chatWallpaperLabelPalette(wallpaperIsDark: Boolean?): ChatWallpaperLabelPalette? =
    when (wallpaperIsDark) {
        true -> DarkWallpaperLabels
        false -> LightWallpaperLabels
        null -> null
    }

@Immutable
internal data class ChatWallpaperLabelStyle(val color: Color, val textStyle: TextStyle)

@Composable
internal fun chatWallpaperLabelStyle(isThinking: Boolean): ChatWallpaperLabelStyle {
    // ChatScreen shares its resolved wallpaper. Sub-agent transcripts and
    // other surfaces without a wallpaper keep their original theme colors.
    val palette = chatWallpaperLabelPalette(LocalChatBackgroundState.current?.value?.wallpaperIsDark)
    val baseStyle = LocalTextStyle.current
    if (palette == null) {
        val color = if (isThinking) ChatColors.tertiaryText else MaterialTheme.colorScheme.onSurface
        return ChatWallpaperLabelStyle(color, baseStyle)
    }
    // A small opposite-tone edge helps against image details without adding
    // a persistent backplate or sampling the image on each message row.
    val shadow = Shadow(color = palette.shadow, offset = Offset(0f, 1f), blurRadius = 2.5f)
    return ChatWallpaperLabelStyle(
        color = if (isThinking) palette.thinking else palette.name,
        textStyle = baseStyle.copy(shadow = shadow),
    )
}
