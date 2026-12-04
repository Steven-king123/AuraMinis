package com.openminis.app.release

import java.net.URI
import java.net.URISyntaxException
import org.json.JSONObject

/** The notice recognizes only this fork's independent, stable vMAJOR.MINOR.PATCH tags. */
internal object AuraMinisReleasePolicy {
    const val APPLICATION_ID = "io.github.stevenking123.auraminis"
    private const val REPOSITORY = "Steven-king123/AuraMinis"
    const val RELEASES_URL = "https://github.com/$REPOSITORY/releases"
    const val LATEST_API_URL = "https://api.github.com/repos/$REPOSITORY/releases/latest"

    private const val SUCCESS_MS = 24 * 60 * 60 * 1000L
    private const val FAILURE_MS = 30 * 60 * 1000L
    private const val MANUAL_MS = 60 * 1000L
    private val versionPattern = Regex("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})")

    private const val MIRROR_PREFIX = "<!-- auraminis-123-share:"
    private val mirrorHosts = setOf("123pan.com", "www.123pan.com")
    private val sharePath = Regex("/s/[A-Za-z0-9_-]{1,100}")

    data class Release(val tag: String, val mirrorUrl: String?) {
        val versionName: String get() = tag.removePrefix("v")
        // Derive this from the validated tag; never open html_url or an asset URL from JSON.
        val githubUrl: String get() = "$RELEASES_URL/tag/$tag"
    }

    private data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
        override fun compareTo(other: Version): Int = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
    }

    private fun version(raw: String): Version? = versionPattern.matchEntire(raw)?.destructured?.let {
        (major, minor, patch) -> Version(major.toInt(), minor.toInt(), patch.toInt())
    }

    fun isNewer(tag: String, installedVersionName: String): Boolean {
        if (!tag.startsWith('v')) return false
        val remote = version(tag.removePrefix("v")) ?: return false
        val local = version(installedVersionName) ?: return false
        return remote > local
    }

    fun parseRelease(json: JSONObject): Release? {
        if (json.opt("draft") != false || json.opt("prerelease") != false) return null
        val tag = json.opt("tag_name") as? String ?: return null
        return validatedRelease(tag, mirrorFromNotes(json.opt("body") as? String))
    }

    /** Also used when rehydrating the cache; stored data never bypasses validation. */
    fun validatedRelease(tag: String, mirrorUrl: String?): Release? {
        if (!tag.startsWith('v') || version(tag.removePrefix("v")) == null) return null
        return Release(tag, mirrorUrl?.let(::validatedMirrorUrl))
    }

    private fun mirrorFromNotes(notes: String?): String? {
        val marker = notes?.lineSequence()?.map(String::trim)
            ?.filter { it.startsWith(MIRROR_PREFIX) }?.take(2)?.toList()?.singleOrNull() ?: return null
        if (!marker.endsWith("-->")) return null
        return marker.removePrefix(MIRROR_PREFIX).removeSuffix("-->").trim()
    }

    private fun validatedMirrorUrl(raw: String): String? {
        if (raw.length > 200) return null
        val uri = try {
            URI(raw)
        } catch (_: URISyntaxException) {
            return null
        }
        val host = uri.host?.lowercase() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || host !in mirrorHosts ||
            uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            (uri.port != -1 && uri.port != 443)
        ) return null
        // Enforce canonical authority and a single public share slug, not an API or direct download.
        val authority = if (uri.port == 443) "$host:443" else host
        if (!uri.rawAuthority.equals(authority, ignoreCase = true)) return null
        val path = uri.rawPath?.takeIf(sharePath::matches) ?: return null
        return "https://$host$path"
    }

    fun checkIsDue(now: Long, lastAttempt: Long, lastSucceeded: Boolean, manual: Boolean): Boolean {
        // Handle a clock rollback without suppressing checks indefinitely.
        if (lastAttempt <= 0 || now < lastAttempt) return true
        val interval = when {
            manual -> MANUAL_MS
            lastSucceeded -> SUCCESS_MS
            else -> FAILURE_MS
        }
        return now - lastAttempt >= interval
    }
}
