package com.openminis.app.ui.chat

internal enum class ModelWallpaperFamily(private val stem: String) {
    DEEPSEEK("deepseek"), CHATGPT("chatgpt"), GEMINI("gemini"), CLAUDE("claude");

    fun asset(isDark: Boolean): String {
        val tone = if (isDark) "dark" else "light"
        return "file:///android_asset/wallpapers/model_families/${stem}_$tone.webp"
    }

    companion object {
        private val bedrockClaude = Regex("(?:(?:us|eu|apac|au|jp|global)\\.)?anthropic\\.(claude-.+)")
        private val openAiGpt = Regex("gpt-[0-9][a-z0-9]*(?:[.-][a-z0-9]+)*")
        private val openAiReasoning = Regex("o[134](?:-[a-z0-9]+)*")

        /** Use the API model ID, never an editable display name or the transport/provider label. */
        fun fromModelId(modelId: String?): ModelWallpaperFamily? {
            // OpenRouter/relays: vendor/model[:variant]; Gemini: models/model;
            // Bedrock: [region.]anthropic.claude-model-vN:0; Vertex: model@version.
            val leaf = modelId?.trim()?.lowercase()?.substringAfterLast('/')
                ?.substringBefore(':')?.substringBefore('@') ?: return null
            val id = bedrockClaude.matchEntire(leaf)?.groupValues?.get(1) ?: leaf
            fun matches(stem: String) = id == stem || id.startsWith("$stem-") && id.length > stem.length + 1
            return when {
                matches("deepseek") -> DEEPSEEK
                matches("gemini") -> GEMINI
                matches("claude") -> CLAUDE
                matches("chatgpt") || id == "codex-mini-latest" ||
                    openAiGpt.matches(id) || openAiReasoning.matches(id) -> CHATGPT
                else -> null
            }
        }
    }
}

/** Null flow value means startup binding is still resolving; a null ID here means no known model. */
internal data class ChatWallpaperSelection(val modelId: String?, val userRevision: Long = 0)

internal enum class WallpaperMotion { SNAP, FADE, ENTRANCE }

/** Only a committed selection or the first opening of a draft is allowed to animate. */
internal fun wallpaperMotion(
    newChatEntrance: Boolean,
    explicitFamilyChange: Boolean,
    hasFamily: Boolean,
    emptyChat: Boolean,
    entranceEnabled: Boolean,
    systemAnimations: Boolean,
): WallpaperMotion = when {
    !entranceEnabled || !systemAnimations -> WallpaperMotion.SNAP
    hasFamily && emptyChat && (newChatEntrance || explicitFamilyChange) -> WallpaperMotion.ENTRANCE
    explicitFamilyChange -> WallpaperMotion.FADE
    else -> WallpaperMotion.SNAP
}

// The binding's existing entry/model fields follow the execution route (and can be overwritten
// after a fallback). Keep the user-facing primary identity alongside them without changing routing.
private const val WALLPAPER_PRIMARY_MODEL_ID = "wallpaperPrimaryModelId"

internal fun readWallpaperPrimaryModelId(binding: String?): String? {
    if (binding.isNullOrEmpty()) return null
    return try {
        org.json.JSONObject(binding).optString(WALLPAPER_PRIMARY_MODEL_ID, "").takeIf {
            it.isNotBlank() && it != "null"
        }
    } catch (_: org.json.JSONException) {
        null
    }
}

internal fun String.withWallpaperPrimary(selection: ChatWallpaperSelection?): String {
    val modelId = selection?.modelId ?: return this
    return try {
        org.json.JSONObject(this).put(WALLPAPER_PRIMARY_MODEL_ID, modelId).toString()
    } catch (_: org.json.JSONException) {
        this
    }
}
