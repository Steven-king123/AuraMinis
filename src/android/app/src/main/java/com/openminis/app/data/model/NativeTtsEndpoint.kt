package com.openminis.app.data.model

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Official origins recognized by the native TTS routes, never substring matches. */
internal enum class NativeTtsEndpoint(val origin: String, val baseURL: String = origin) {
    BREEZE("https://api.breeze.blue"),
    SENSE_TIME("https://token.sensetime.com", "https://token.sensetime.com/api/v1");

    private val host = requireNotNull(origin.toHttpUrlOrNull()).host

    fun matches(base: String?): Boolean {
        val url = base?.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.host == host && url.port == 443 &&
            url.username.isEmpty() && url.password.isEmpty()
    }
}
