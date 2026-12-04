package com.openminis.app.release

import android.content.Context
import android.content.SharedPreferences
import com.openminis.app.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject

/** Metadata-only check. Does not share networking, preferences or APK code with the legacy updater. */
internal object AuraMinisReleaseNotice {
    private const val PREFS = "auraminis_release_notice"
    private const val AUTO = "auto_enabled"
    private const val LAST_ATTEMPT = "last_attempt_ms"
    private const val LAST_SUCCEEDED = "last_succeeded"
    private const val TAG = "latest_tag"
    private const val MIRROR = "latest_mirror"
    private const val MAX_JSON_BYTES = 256 * 1024L

    data class State(
        val autoEnabled: Boolean? = null,
        val release: AuraMinisReleasePolicy.Release? = null,
        val checking: Boolean = false,
    )

    enum class Result { NEWER, CURRENT, NO_RELEASE, FAILED, TOO_SOON, BUSY, DISABLED }

    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()
    private val preferenceLock = Any()
    private val requestMutex = Mutex()
    private val client by lazy {
        OkHttpClient.Builder()
            .callTimeout(8, TimeUnit.SECONDS)
            .connectTimeout(4, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    fun isAuraMinis(context: Context): Boolean =
        context.packageName == AuraMinisReleasePolicy.APPLICATION_ID

    suspend fun load(context: Context): Unit = withContext(Dispatchers.IO) {
        if (!isAuraMinis(context)) return@withContext
        synchronized(preferenceLock) { publish(prefs(context)) }
    }

    suspend fun setAutoEnabled(context: Context, enabled: Boolean): Unit = withContext(Dispatchers.IO) {
        if (!isAuraMinis(context)) return@withContext
        synchronized(preferenceLock) {
            val prefs = prefs(context)
            prefs.edit().putBoolean(AUTO, enabled).commit()
            publish(prefs)
        }
    }

    suspend fun check(context: Context, manual: Boolean = false): Result = withContext(Dispatchers.IO) {
        if (!isAuraMinis(context)) return@withContext Result.DISABLED
        if (!requestMutex.tryLock()) return@withContext Result.BUSY
        try {
            val prefs = prefs(context)
            val skipped = synchronized(preferenceLock) {
                publish(prefs)
                beginAttempt(prefs, manual)
            }
            if (skipped != null) return@withContext skipped

            mutableState.update { it.copy(checking = true) }
            val latest = requestLatest()
            if (latest == Latest.Failed) return@withContext Result.FAILED
            val release = (latest as? Latest.Found)?.release
            synchronized(preferenceLock) {
                prefs.edit().putBoolean(LAST_SUCCEEDED, true)
                    .putString(TAG, release?.tag)
                    .putString(MIRROR, release?.mirrorUrl)
                    .commit()
                publish(prefs)
            }
            when {
                release == null -> Result.NO_RELEASE
                isNewer(release) -> Result.NEWER
                else -> Result.CURRENT
            }
        } finally {
            mutableState.update { it.copy(checking = false) }
            requestMutex.unlock()
        }
    }

    private fun beginAttempt(prefs: SharedPreferences, manual: Boolean): Result? {
        if (!manual && !prefs.getBoolean(AUTO, true)) return Result.DISABLED
        val now = System.currentTimeMillis()
        if (!AuraMinisReleasePolicy.checkIsDue(
                now, prefs.getLong(LAST_ATTEMPT, 0), prefs.getBoolean(LAST_SUCCEEDED, false), manual,
            )
        ) return Result.TOO_SOON
        // Persist before sending so closing the app mid-check cannot bypass the cooldown.
        val recorded = prefs.edit().putLong(LAST_ATTEMPT, now).putBoolean(LAST_SUCCEEDED, false).commit()
        return if (recorded) null else Result.FAILED
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun isNewer(release: AuraMinisReleasePolicy.Release): Boolean =
        AuraMinisReleasePolicy.isNewer(release.tag, BuildConfig.VERSION_NAME)

    private fun publish(prefs: SharedPreferences) {
        val tag = prefs.getString(TAG, null)
        val release = tag?.let { AuraMinisReleasePolicy.validatedRelease(it, prefs.getString(MIRROR, null)) }
        mutableState.update { it.copy(autoEnabled = prefs.getBoolean(AUTO, true), release = release?.takeIf(::isNewer)) }
    }

    private sealed interface Latest {
        data class Found(val release: AuraMinisReleasePolicy.Release) : Latest
        data object Empty : Latest
        data object Failed : Latest
    }

    private suspend fun requestLatest(): Latest = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder()
            .url(AuraMinisReleasePolicy.LATEST_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "AuraMinis-Release-Notice")
            .build()
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resume(Latest.Failed)

            override fun onResponse(call: Call, response: Response) {
                val latest = try {
                    response.use(::readLatest)
                } catch (_: IOException) {
                    Latest.Failed
                } catch (_: JSONException) {
                    Latest.Failed
                }
                continuation.resume(latest)
            }
        })
    }

    private fun readLatest(response: Response): Latest {
        if (response.code == 404) return Latest.Empty // GitHub has no published stable release.
        if (response.code != 200) return Latest.Failed
        val body = response.body ?: return Latest.Failed
        if (body.contentLength() > MAX_JSON_BYTES) return Latest.Failed
        val source = body.source()
        if (source.request(MAX_JSON_BYTES + 1)) return Latest.Failed // Cap even chunked/gzip bodies.
        val json = JSONObject(source.readUtf8())
        if (json.opt("tag_name") !is String || json.opt("draft") !is Boolean || json.opt("prerelease") !is Boolean) {
            return Latest.Failed
        }
        return AuraMinisReleasePolicy.parseRelease(json)?.let { Latest.Found(it) } ?: Latest.Empty
    }
}
