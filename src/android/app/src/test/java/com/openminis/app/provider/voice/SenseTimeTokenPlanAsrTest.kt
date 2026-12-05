package com.openminis.app.provider.voice

import com.openminis.app.data.model.LLMModel
import com.openminis.app.data.model.ModelEntry
import com.openminis.app.data.model.ProviderCredential
import com.openminis.app.data.model.ProviderInstance
import com.openminis.app.data.model.ProviderType
import com.openminis.app.data.model.SenseTimeTokenPlan
import kotlinx.coroutines.runBlocking
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class SenseTimeTokenPlanAsrTest {
    private val wav = VoiceProvider.wrapPcm16InWav(byteArrayOf(0, 0, 1, 0), 16_000)
    private val provider = SenseTimeVoiceProvider("sense", "https://token.sensetime.com", "fake-key")
    private val input = VoiceInputRequest(audioData = wav, language = "zh-Hans-CN")

    @Test
    fun `factory routes the official origin and transcribes with the same bearer key as TTS`() {
        for (base in listOf("https://token.sensetime.com", "https://token.sensetime.com/api/v1/")) {
            val instance = instance(base)
            val routed = VoiceProviderFactory.make(instance, "fake-key") as SenseTimeVoiceProvider
            assertTrue(routed.supportsVoiceInput)
            assertTrue(routed.supportsVoiceOutput)
            assertFalse(routed.usesChatBasedASR(LLMModel(id = "seed-asr-2.0", displayName = "ASR", provider = "sensetime")))
            val asr = routed.buildVoiceInputRequest(input)
            val tts = routed.buildVoiceOutputRequest(VoiceOutputRequest("你好"))
            assertEquals("POST", asr.method)
            assertEquals("https://token.sensetime.com/api/v1/audio/transcriptions", asr.url.toString())
            assertEquals("https://token.sensetime.com/api/v1/audio/speech", tts.url.toString())
            assertEquals("Bearer fake-key", asr.header("Authorization"))
            assertEquals(asr.header("Authorization"), tts.header("Authorization"))
            assertFalse(
                VoiceProviderFactory.make(instance.copy(customBaseURL = "https://token.sensetime.com.invalid/api/v1"), "fake-key")
                    is SenseTimeVoiceProvider,
            )
        }
    }

    @Test
    fun `request sends exact recorded WAV and documented form fields only`() {
        val body = provider.buildVoiceInputRequest(input.copy(model = "seed-asr-2.0", prompt = "Not a TokenPlan field"))
            .body as MultipartBody
        assertEquals("multipart", body.type.type)
        assertEquals("form-data", body.type.subtype)
        val parts = body.parts.associateBy { part ->
            part.headers?.get("Content-Disposition")?.substringAfter("name=\"")?.substringBefore('"')
        }
        assertEquals(setOf("model", "file", "response_format", "language"), parts.keys)
        assertEquals("seed-asr-2.0", parts.getValue("model").body.readUtf8())
        assertEquals("json", parts.getValue("response_format").body.readUtf8())
        assertEquals("zh", parts.getValue("language").body.readUtf8())
        val file = parts.getValue("file")
        assertEquals("form-data; name=\"file\"; filename=\"voice.wav\"", file.headers?.get("Content-Disposition"))
        assertEquals("audio/wav", file.body.contentType().toString())
        val buffer = Buffer()
        file.body.writeTo(buffer)
        assertArrayEquals(wav, buffer.readByteArray())
        val noHint = provider.buildVoiceInputRequest(input.copy(language = null)).body as MultipartBody
        assertEquals(3, noHint.parts.size)
    }

    @Test
    fun `unsupported model format size and missing key fail before making a request`() {
        assertThrows(VoiceProviderException.Unsupported::class.java) {
            provider.buildVoiceInputRequest(input.copy(model = "whisper-1"))
        }
        assertThrows(VoiceProviderException.Unsupported::class.java) {
            provider.buildVoiceInputRequest(input.copy(responseFormat = VoiceInputFormat.SRT))
        }
        assertThrows(VoiceProviderException.Unsupported::class.java) {
            provider.buildVoiceInputRequest(input.copy(audioData = ByteArray(10_000_001)))
        }
        assertThrows(VoiceProviderException.NoAudioData::class.java) {
            provider.buildVoiceInputRequest(input.copy(audioData = ByteArray(0)))
        }
        assertThrows(VoiceProviderException.Auth::class.java) {
            SenseTimeVoiceProvider("sense", "https://token.sensetime.com", null).buildVoiceInputRequest(input)
        }
    }

    @Test
    fun `only a JSON string transcript is accepted and empty text means no match`() {
        assertEquals("你好", provider.parseVoiceInputResponse("""{"text":"你好"}""".toByteArray(), input).text)
        assertEquals("", provider.parseVoiceInputResponse("""{"text":""}""".toByteArray(), input).text)
        for (bad in listOf("<html>proxy error</html>", "{}", """{"text":null}""", """{"text":42}""")) {
            assertThrows(VoiceProviderException.Parse::class.java) {
                provider.parseVoiceInputResponse(bad.toByteArray(), input)
            }
        }
    }

    @Test
    fun `mock transport returns a transcript and distinguishes authentication from entitlement`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().addHeader("Content-Type", "application/json").setBody("""{"text":"你好"}"""))
            server.enqueue(MockResponse().setResponseCode(401).setBody("private echo"))
            server.enqueue(MockResponse().setResponseCode(403).setBody("private echo"))
            server.enqueue(MockResponse().setResponseCode(429).setBody("private echo"))
            server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", "/redirect"))
            val client = OkHttpClient()
            suspend fun transcribe(): VoiceInputResponse {
                val request = provider.buildVoiceInputRequest(input).newBuilder()
                    .url(server.url("/api/v1/audio/transcriptions")).build()
                return executeSenseTimeTranscription(client, request) { provider.parseVoiceInputResponse(it, input) }
            }
            assertEquals("你好", runBlocking { transcribe() }.text)
            val recorded = server.takeRequest()
            assertEquals("/api/v1/audio/transcriptions", recorded.path)
            assertEquals("Bearer fake-key", recorded.getHeader("Authorization"))
            assertThrows(VoiceProviderException.Auth::class.java) { runBlocking { transcribe() } }
            for (status in listOf(403, 429, 307)) {
                val error = assertThrows(VoiceProviderException.Http::class.java) { runBlocking { transcribe() } }
                assertEquals(status, error.code)
                assertNull(error.body)
            }
            assertEquals(5, server.requestCount)
        }
    }

    @Test
    fun `legacy native voice gets one paired input entry without replacing the output voice`() {
        val instance = instance("https://token.sensetime.com/api/v1")
        val voice = legacyVoice(instance.id)
        val inputEntry = checkNotNull(SenseTimeTokenPlan.missingTranscriptionEntry(instance, listOf(voice)))
        assertEquals(instance.id, inputEntry.providerInstanceId)
        assertEquals("seed-asr-2.0", inputEntry.baseModel.id)
        assertTrue(inputEntry.isCustom)
        assertEquals(listOf("audio"), inputEntry.model.inputModalities)
        assertEquals(listOf("text"), inputEntry.model.outputModalities)
        assertTrue(SenseTimeTokenPlan.isConfiguredVoiceOnly(instance, listOf(voice)))
        assertTrue(SenseTimeTokenPlan.isConfiguredVoiceOnly(instance, listOf(voice, inputEntry)))
        assertNull(SenseTimeTokenPlan.missingTranscriptionEntry(instance, listOf(voice, inputEntry)))
    }

    @Test
    fun `chat and nonofficial endpoints are not treated as native TokenPlan setups`() {
        val instance = instance("https://token.sensetime.com/api/v1")
        val voice = legacyVoice(instance.id)
        val chat = ModelEntry(
            providerInstanceId = instance.id,
            baseModel = LLMModel(id = "sensenova-6.8-flash", displayName = "SenseNova", provider = "sensenova"),
        )
        assertFalse(SenseTimeTokenPlan.isConfiguredVoiceOnly(instance, listOf(voice, chat)))
        assertNull(SenseTimeTokenPlan.missingTranscriptionEntry(instance, listOf(voice, chat)))
        assertNull(SenseTimeTokenPlan.missingTranscriptionEntry(instance, emptyList()))
        assertNull(SenseTimeTokenPlan.missingTranscriptionEntry(
            instance.copy(customBaseURL = "https://token.sensetime.com.invalid/api/v1"), listOf(voice),
        ))
    }

    private fun legacyVoice(providerId: String) = ModelEntry(
        providerInstanceId = providerId,
        baseModel = LLMModel(
            id = DEFAULT_SENSE_TIME_VOICE, displayName = "Saved voice", provider = "sensetime",
            inputModalities = listOf("text"), outputModalities = listOf("audio"),
        ),
        isCustom = true,
    )

    private fun instance(base: String) = ProviderInstance(
        id = "sense", label = "TokenPlan", providerType = ProviderType.openAI,
        credentialType = ProviderCredential.apiKey, customBaseURL = base, appendV1Suffix = false,
    )

    private fun okhttp3.RequestBody.readUtf8() = Buffer().also { writeTo(it) }.readUtf8()
}
