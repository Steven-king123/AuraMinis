package com.openminis.app.release

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraMinisReleasePolicyTest {
    private val policy = AuraMinisReleasePolicy

    @Test fun comparesNumericVersionsAndOnlyOffersNewer() {
        assertTrue(policy.isNewer("v1.10.0", "1.9.9"))
        assertTrue(policy.isNewer("v2.0.0", "1.99.99"))
        assertTrue(policy.isNewer("v1.0.1", "1.0.0"))
        assertFalse(policy.isNewer("v1.0.0", "1.0.0"))
        assertFalse(policy.isNewer("v1.0.0", "1.0.1"))
        assertFalse(policy.isNewer("v2.0.0", "unknown"))
    }

    @Test fun rejectsLegacyMalformedAndNonStableTags() {
        for (tag in listOf("1.15", "1.0.1", "0-beta-build42", "v1.0.1-beta", "v1.0.1+4", "v01.0.1",
            "v1.1", "v1.0.1/../../assets", "v1000000000.0.0", " v1.0.1", "v1.0.1\n")) {
            assertNull(tag, policy.parseRelease(release(tag = tag)))
        }
        assertNull(policy.parseRelease(release().put("draft", true)))
        assertNull(policy.parseRelease(release().put("prerelease", true)))
        assertNull(policy.parseRelease(release().put("prerelease", "false")))
        assertNull(policy.parseRelease(release().apply { remove("draft") }))
    }

    @Test fun githubPageIsDerivedAndNeverUsesRemoteLinks() {
        val latest = policy.parseRelease(release().put("html_url", "https://example.invalid/untrusted"))!!
        assertEquals("1.1.0", latest.versionName)
        assertEquals("https://github.com/Steven-king123/AuraMinis/releases/tag/v1.1.0", latest.githubUrl)
        assertNull(latest.mirrorUrl)
    }

    @Test fun mirrorIsExplicitPerReleaseAndDoesNotReplaceGithub() {
        val link = "https://www.123pan.com/s/TestSlug-1"
        val latest = policy.parseRelease(release(body = "Notes\r\n<!-- auraminis-123-share: $link -->\r\n"))!!
        assertEquals(link, latest.mirrorUrl)
        assertTrue(latest.githubUrl.startsWith(policy.RELEASES_URL))
        assertEquals("https://123pan.com/s/slug", mirror("https://123pan.com:443/s/slug"))
        assertNull(policy.parseRelease(release(body = "Ordinary release note: $link"))!!.mirrorUrl)
        assertNull(policy.parseRelease(release(body = "<!-- auraminis-123-share: $link -->\n<!-- auraminis-123-share: $link -->"))!!.mirrorUrl)
        assertNull(policy.parseRelease(release(body = "<!-- auraminis-123-share: $link"))!!.mirrorUrl)
    }

    @Test fun mirrorAllowlistRejectsUnsafeOrUnexpectedUrls() {
        for (url in listOf("http://www.123pan.com/s/slug", "https://www.123pan.com.evil.example/s/slug",
            "https://www.123pan.com@evil.example/s/slug", "https://x@www.123pan.com/s/slug",
            "https://www.123pan.com:444/s/slug", "https://www.123pan.com:/s/slug",
            "https://www.123pan.com/s/%2Fslug", "https://www.123pan.com/s/slug?pwd=1234",
            "https://www.123pan.com/s/slug#frag", "https://www.123pan.com/s/../dl", "https://www.123pan.com/api/download",
            "//www.123pan.com/s/slug", "https://www.123pan.com./s/slug", "https://www.123pan.com/s/slug.apk")) {
            assertNull(url, mirror(url))
            assertNull(url, policy.validatedRelease("v1.1.0", url)!!.mirrorUrl)
        }
        assertNotNull(policy.parseRelease(release(body = "<!-- auraminis-123-share: http://invalid -->")))
    }

    @Test fun autoSuccessFailureAndManualHaveIndependentCooldowns() {
        val stamp = 100_000L
        val day = 86_400_000L
        val halfHour = 1_800_000L
        assertFalse(policy.checkIsDue(stamp + day - 1, stamp, lastSucceeded = true, manual = false))
        assertTrue(policy.checkIsDue(stamp + day, stamp, lastSucceeded = true, manual = false))
        assertFalse(policy.checkIsDue(stamp + halfHour - 1, stamp, lastSucceeded = false, manual = false))
        assertTrue(policy.checkIsDue(stamp + halfHour, stamp, lastSucceeded = false, manual = false))
        for (success in listOf(true, false)) {
            assertFalse(policy.checkIsDue(stamp + 59_999, stamp, lastSucceeded = success, manual = true))
            assertTrue(policy.checkIsDue(stamp + 60_000, stamp, lastSucceeded = success, manual = true))
        }
        assertTrue(policy.checkIsDue(stamp, 0, lastSucceeded = false, manual = false))
        assertTrue(policy.checkIsDue(stamp - 1, stamp, lastSucceeded = true, manual = false))
    }

    private fun release(tag: String = "v1.1.0", body: String = "Release notes") = JSONObject()
        .put("tag_name", tag).put("draft", false).put("prerelease", false).put("body", body)

    private fun mirror(url: String) = policy.parseRelease(release(body = "<!-- auraminis-123-share: $url -->"))!!.mirrorUrl
}
