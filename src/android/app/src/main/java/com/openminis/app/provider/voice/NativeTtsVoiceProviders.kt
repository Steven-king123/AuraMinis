package com.openminis.app.provider.voice

import com.openminis.app.data.model.NativeTtsEndpoint
import com.openminis.app.speech.SpeechSentenceSplitter
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resumeWithException

/** Single synchronous MP3 request; the player splits and handles fallback per chunk. */
internal abstract class NativeTtsVoiceProvider(
    providerId: String,
    baseURL: String,
    apiKey: String?,
    private val maxInputLength: Int,
) : VoiceProvider(providerId, baseURL, apiKey) {
    fun chunks(text: String): List<String> = splitNativeTtsText(text, maxInputLength)

    protected fun speechPost(url: okhttp3.HttpUrl, json: JSONObject, auth: (String, Request.Builder) -> Unit): Request {
        // Reject invalid header values before OkHttp can include them in an exception.
        val key = apiKey?.trim()?.takeIf(::isValidTtsApiKey) ?: throw VoiceProviderException.Auth()
        return Request.Builder().url(url)
            .post(json.toString().toRequestBody("application/json".toMediaType()))
            .also { auth(key, it) }
            .build()
    }

    protected fun checkInput(text: String) {
        if (text.isBlank() || text.length > maxInputLength) {
            throw VoiceProviderException.Unsupported("Speech text must be non-blank and at most $maxInputLength UTF-16 units")
        }
    }

    override suspend fun synthesize(request: VoiceOutputRequest): ByteArray =
        executeNativeTts(httpClient, buildVoiceOutputRequest(request))
}

/** [Breeze API](https://docs.breezeblue.ai/api-reference/text-to-speech/convert-text-to-speech) */
internal class BreezeVoiceProvider(providerId: String, apiKey: String?) :
    NativeTtsVoiceProvider(providerId, NativeTtsEndpoint.BREEZE.origin, apiKey, 1_000) {

    override val supportsVoiceInput = false
    override fun usesChatBasedASR(model: com.openminis.app.data.model.LLMModel) = false

    override fun buildVoiceOutputRequest(request: VoiceOutputRequest): Request {
        checkInput(request.input)
        // In both read-aloud and Quick Test, the saved entry's model ID is the voice ID.
        val voiceId = (request.voice ?: request.model)?.trim()?.takeIf(::isValidBreezeVoiceId)
            ?: throw VoiceProviderException.Unsupported("Enter a Breeze Voice ID")
        val url = baseURL.toHttpUrl().newBuilder()
            .addPathSegments("v1/text-to-speech")
            .addPathSegment(voiceId)
            .addQueryParameter("output_format", "mp3")
            .build()
        // With zh and no model_id the server chooses breeze-tts-2. Playback
        // speed and gain are applied by the existing player, not by the vendor.
        val json = JSONObject().put("text", request.input).put("language_code", "zh")
        return speechPost(url, json) { key, builder -> builder.header("xi-api-key", key) }
    }
}

/** [SenseTime TokenPlan](https://token.sensetime.com/docs/api-reference/endpoint/tts/speech) */
internal class SenseTimeVoiceProvider(providerId: String, baseURL: String, apiKey: String?) :
    NativeTtsVoiceProvider(providerId, baseURL, apiKey, 10_000) {

    override fun defaultVoiceOutputModel() = "seed-tts-2.0"
    override fun defaultVoiceOutputVoice() = DEFAULT_SENSE_TIME_VOICE

    override fun buildVoiceOutputRequest(request: VoiceOutputRequest): Request {
        checkInput(request.input)
        val model = defaultVoiceOutputModel()
        // Existing model entries may be named after the fixed model instead of a voice.
        val voice = (request.voice ?: request.model)?.trim()
            ?.takeUnless { it.isEmpty() || it == model } ?: defaultVoiceOutputVoice()
        val url = "${NativeTtsEndpoint.SENSE_TIME.baseURL}/audio/speech".toHttpUrl()
        val json = JSONObject()
            .put("model", model)
            .put("input", request.input)
            .put("voice", voice)
            .put("response_format", "mp3")
        return speechPost(url, json) { key, builder -> builder.header("Authorization", "Bearer $key") }
    }
}

internal const val DEFAULT_SENSE_TIME_VOICE = "saturn_zh_female_keainvsheng_tob"

internal fun isValidTtsApiKey(key: String): Boolean = key.trim().let {
    it.isNotEmpty() && it.all { ch -> ch in '!'..'~' }
}

// The API calls this an opaque string. Don't assume a voc_ prefix, but reject
// whitespace, path separators and delimiters (including dot-only segments).
internal fun isValidBreezeVoiceId(id: String): Boolean = id.trim().let {
    it != "." && it != ".." && it.isNotEmpty() && it.all { ch ->
        ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in "-_.~"
    }
}

internal suspend fun executeNativeTts(client: OkHttpClient, request: Request): ByteArray =
    suspendCancellableCoroutine { continuation ->
        // Never forward custom auth headers to a redirect target.
        val call = client.newBuilder().followRedirects(false).build().newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(VoiceProviderException.Service("Speech synthesis network request failed"))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!continuation.isActive) return
                        // The error body can echo credentials or submitted text.
                        if (!it.isSuccessful) {
                            if (it.code == 401 || it.code == 403) throw VoiceProviderException.Auth()
                            throw VoiceProviderException.Http(it.code, null)
                        }
                        val audio = it.body ?: throw VoiceProviderException.NoAudioData()
                        val type = audio.contentType()?.toString()?.substringBefore(';')?.trim()?.lowercase()
                        if (type != "audio/mpeg" && type != "audio/mp3") {
                            throw VoiceProviderException.Parse("Expected MP3 audio")
                        }
                        audio.bytes().also { bytes ->
                            if (bytes.isEmpty()) throw VoiceProviderException.NoAudioData()
                        }
                    }
                }.recoverCatching {
                    if (it is IOException) throw VoiceProviderException.Service("Speech synthesis network request failed")
                    throw it
                }
                continuation.resumeWith(result)
            }
        })
    }

/** Bounded by UTF-16 units (conservative for Unicode character limits). */
internal fun splitNativeTtsText(text: String, limit: Int): List<String> = buildList {
    require(limit >= 2) { "The UTF-16 limit must allow supplementary characters" }
    var start = 0
    while (text.length - start > limit) {
        val remaining = text.length - start
        val count = 1 + (remaining - 1) / limit
        val target = start + 1 + (remaining - 1) / count
        val hardEnd = start + limit
        val slack = limit / 8
        val minEnd = maxOf(start + 1, text.length - (count - 1) * limit, target - slack)
        val maxEnd = target + minOf(slack, hardEnd - target)
        var pause = -1
        for (end in minEnd..maxEnd) {
            val ch = text[end - 1]
            if ((ch.isWhitespace() || ch in "。！？.!?；;，,、：:") &&
                !SpeechSentenceSplitter.isIntraNumberSeparator(text, end - 1) &&
                (pause < 0 || kotlin.math.abs(end - target) < kotlin.math.abs(pause - target))
            ) pause = end
        }
        val end = when {
            pause > 0 -> pause
            !text[target - 1].isHighSurrogate() || !text[target].isLowSurrogate() -> target
            target < hardEnd -> target + 1
            else -> target - 1
        }
        add(text.substring(start, end))
        start = end
    }
    if (start < text.length) add(text.substring(start))
}
