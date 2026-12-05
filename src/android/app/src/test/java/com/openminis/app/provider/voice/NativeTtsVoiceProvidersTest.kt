package com.openminis.app.provider.voice

import com.openminis.app.data.model.NativeTtsEndpoint
import com.openminis.app.speech.playReadAloudChunks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeTtsVoiceProvidersTest {
    private fun body(request: Request): JSONObject {
        val buffer = Buffer()
        checkNotNull(request.body).writeTo(buffer)
        return JSONObject(buffer.readUtf8())
    }

    @Test
    fun `Breeze uses the voice ID in the path and only the vendor key header`() {
        val provider = BreezeVoiceProvider("breeze", "fake-key")
        val req = provider.buildVoiceOutputRequest(VoiceOutputRequest("你好", voice = "voc-demo"))
        assertEquals("POST", req.method)
        assertEquals("https://api.breeze.blue/v1/text-to-speech/voc-demo?output_format=mp3", req.url.toString())
        assertEquals("fake-key", req.header("xi-api-key"))
        assertNull(req.header("Authorization"))
        val payload = body(req)
        assertEquals("你好", payload.getString("text"))
        assertEquals("zh", payload.getString("language_code"))
        assertFalse(payload.has("model_id"))
        assertThrows(VoiceProviderException.Unsupported::class.java) {
            provider.buildVoiceOutputRequest(VoiceOutputRequest("你好", voice = "../voice"))
        }
    }

    @Test
    fun `SenseTime uses its fixed engine and selection as voice`() {
        val provider = SenseTimeVoiceProvider("sense", "https://token.sensetime.com", "fake-key")
        val req = provider.buildVoiceOutputRequest(VoiceOutputRequest("你好", model = "custom-voice"))
        assertEquals("https://token.sensetime.com/api/v1/audio/speech", req.url.toString())
        assertEquals("Bearer fake-key", req.header("Authorization"))
        assertNull(req.header("xi-api-key"))
        val payload = body(req)
        assertEquals("seed-tts-2.0", payload.getString("model"))
        assertEquals("custom-voice", payload.getString("voice"))
        assertEquals("你好", payload.getString("input"))
        assertEquals("mp3", payload.getString("response_format"))
        val legacy = provider.buildVoiceOutputRequest(VoiceOutputRequest("你好", model = "seed-tts-2.0"))
        assertEquals(DEFAULT_SENSE_TIME_VOICE, body(legacy).getString("voice"))
    }

    @Test
    fun `routing requires an official HTTPS origin`() {
        val breeze = NativeTtsEndpoint.BREEZE
        assertTrue(breeze.matches("https://api.breeze.blue/"))
        assertFalse(breeze.matches("https://api.breeze.blue.invalid/"))
        assertFalse(breeze.matches("https://api.breeze.blue@invalid.example/"))
        assertFalse(breeze.matches("https://other@api.breeze.blue/"))
        assertFalse(breeze.matches("http://api.breeze.blue/"))
        assertFalse(breeze.matches("https://api.breeze.blue:444/"))
    }

    @Test
    fun `transport rejects redirects without forwarding the key or surfacing the response body`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", "/other").setBody("private echo"))
            val req = Request.Builder().url(server.url("/speech")).header("xi-api-key", "fake-key").build()
            val failure = assertThrows(VoiceProviderException.Http::class.java) {
                runBlocking { executeNativeTts(OkHttpClient(), req) }
            }
            assertEquals(307, failure.code)
            assertNull(failure.body)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `transport accepts audio and rejects empty or non-audio responses`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().addHeader("Content-Type", "audio/mpeg").setBody("mock audio"))
            server.enqueue(MockResponse().addHeader("Content-Type", "audio/mp3").setBody(""))
            server.enqueue(MockResponse().addHeader("Content-Type", "application/json").setBody("{}"))
            val req = Request.Builder().url(server.url("/speech")).build()
            val client = OkHttpClient()
            assertArrayEquals("mock audio".toByteArray(), runBlocking { executeNativeTts(client, req) })
            assertThrows(VoiceProviderException.NoAudioData::class.java) {
                runBlocking { executeNativeTts(client, req) }
            }
            assertThrows(VoiceProviderException.Parse::class.java) {
                runBlocking { executeNativeTts(client, req) }
            }
        }
    }

    @Test
    fun `splitting respects input caps without breaking Unicode`() {
        val text = "中𠮷".repeat(334)
        val chunks = splitNativeTtsText(text, 1000)
        assertEquals(text, chunks.joinToString(""))
        assertEquals(2, chunks.size)
        assertTrue(chunks.all { it.length in 499..503 })
        assertTrue(chunks.none { it.first().isLowSurrogate() || it.last().isHighSurrogate() })
        val longText = "甲𠮷".repeat(4001)
        val parts = splitNativeTtsText(longText, 4000)
        assertEquals(longText, parts.joinToString(""))
        assertTrue(parts.all { it.length in 1..4000 })
        assertTrue(parts.none { it.first().isLowSurrogate() || it.last().isHighSurrogate() })
    }

    @Test
    fun `fallback starts at the failed clip without replaying completed clips`() {
        val spoken = mutableListOf<String>()
        runBlocking {
            playReadAloudChunks(
                listOf("one", "two", "three"),
                playProvider = { chunk -> spoken.add("provider:$chunk"); chunk == "one" },
                playSystem = { chunk -> spoken.add("system:$chunk") },
            )
        }
        assertEquals(listOf("provider:one", "provider:two", "system:two", "system:three"), spoken)
    }

    @Test
    fun `cancellation does not start fallback`() {
        val spoken = mutableListOf<String>()
        assertThrows(CancellationException::class.java) {
            runBlocking {
                playReadAloudChunks(
                    listOf("one", "two"),
                    playProvider = { throw CancellationException("stop") },
                    playSystem = { spoken.add(it) },
                )
            }
        }
        assertTrue(spoken.isEmpty())
    }
}
