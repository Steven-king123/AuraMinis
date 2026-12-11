package com.openminis.app.ui.chat

internal enum class WallpaperMode {
    SYSTEM, LIGHT, DARK;

    fun isDark(systemIsDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemIsDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun parse(value: String?): WallpaperMode = entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

internal enum class WallpaperSlot(val fileKey: String, val assetStem: String, val isDark: Boolean) {
    CHAT_LIGHT("chat_wallpaper_light_file", "chat_light", false),
    CHAT_DARK("chat_wallpaper_dark_file", "chat_dark", true),
    HOME_LIGHT("home_wallpaper_light_file", "home_light", false),
    HOME_DARK("home_wallpaper_dark_file", "home_dark", true);

    val isChat: Boolean get() = this == CHAT_LIGHT || this == CHAT_DARK
}

internal enum class WallpaperSurface(val light: WallpaperSlot, val dark: WallpaperSlot, val modeKey: String) {
    CHAT(WallpaperSlot.CHAT_LIGHT, WallpaperSlot.CHAT_DARK, "chat_wallpaper_mode"),
    HOME(WallpaperSlot.HOME_LIGHT, WallpaperSlot.HOME_DARK, "home_wallpaper_mode");
}

/** Same-slot fallback only. Never borrow the other variant's artwork. */
internal data class WallpaperChoices(
    val filenames: Map<WallpaperSlot, String> = emptyMap(),
    val chatMode: WallpaperMode = WallpaperMode.SYSTEM,
    val homeMode: WallpaperMode = WallpaperMode.SYSTEM,
    val homeFollowsChat: Boolean = true,
    val modelFamiliesEnabled: Boolean = false,
    val modelEntranceEnabled: Boolean = false,
) {
    fun mode(surface: WallpaperSurface): WallpaperMode = when (surface) {
        WallpaperSurface.CHAT -> chatMode
        WallpaperSurface.HOME -> homeMode
    }

    fun activeSlot(surface: WallpaperSurface, systemIsDark: Boolean): WallpaperSlot {
        val effectiveSurface = if (surface == WallpaperSurface.HOME && homeFollowsChat) WallpaperSurface.CHAT else surface
        return if (mode(effectiveSurface).isDark(systemIsDark)) effectiveSurface.dark else effectiveSurface.light
    }
}

internal object WallpaperPreferencePolicy {
    const val HOME_FOLLOWS_CHAT_KEY = "home_wallpaper_follows_chat"
    const val MODEL_FAMILIES_KEY = "chat_wallpaper_model_families"
    const val MODEL_ENTRANCE_KEY = "chat_wallpaper_model_entrance"
    val keys = WallpaperSlot.entries.map { it.fileKey }.toSet() +
        WallpaperSurface.entries.map { it.modeKey } + HOME_FOLLOWS_CHAT_KEY + MODEL_FAMILIES_KEY + MODEL_ENTRANCE_KEY + ChatBackgroundPolicy.FILE_KEY

    /** Read-through upgrade: no startup write or file copy. Both untouched chat slots inherit the old image. */
    fun filenames(read: (String) -> String?): Map<WallpaperSlot, String> {
        val legacy = read(ChatBackgroundPolicy.FILE_KEY)
        return buildMap {
            for (slot in WallpaperSlot.entries) {
                val name = read(slot.fileKey) ?: legacy.takeIf { slot.isChat }
                if (name != null) put(slot, name)
            }
        }
    }

    /** On the first chat slot edit, keep the other slot's legacy reference in the same transaction. */
    fun fileEdits(slot: WallpaperSlot, name: String?, read: (String) -> String?): Map<String, String?> = buildMap {
        val legacy = read(ChatBackgroundPolicy.FILE_KEY)
        if (slot.isChat && legacy != null) {
            val other = if (slot == WallpaperSlot.CHAT_DARK) WallpaperSlot.CHAT_LIGHT else WallpaperSlot.CHAT_DARK
            if (read(other.fileKey) == null) put(other.fileKey, legacy)
            put(ChatBackgroundPolicy.FILE_KEY, null)
        }
        put(slot.fileKey, name)
    }
}
