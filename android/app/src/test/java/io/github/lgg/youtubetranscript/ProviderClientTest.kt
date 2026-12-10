package io.github.lgg.youtubetranscript

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class ProviderClientTest {
    private val id = "dQw4w9WgXcQ"

    private fun <T> serve(response: MockResponse, block: suspend (ProviderClient, MockWebServer) -> T): T {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(response)
            val client = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url(server.url("/fixture")).build())
            }.build()
            return runBlocking { block(ProviderClient(client),server) }
        }
    }

    @Test fun metadataDoesNotTransmitProviderKey() {
        serve(MockResponse().setBody("""{"title":"Example video"}""")) { client, server ->
            assertEquals("Example video",client.title(id))
            val req = server.takeRequest()
            assertNull(req.getHeader("Authorization"))
            assertNull(req.getHeader("Cookie"))
            assertEquals("GET",req.method)
        }
    }

    @Test fun metadataFailureDoesNotFailTranscript() {
        serve(MockResponse().setResponseCode(404)) { client, _ ->
            assertNull(client.title(id))
        }
    }

    @Test fun freeProviderUsesNoKey() {
        serve(MockResponse().setBody("""{"status":"READY","data":{"transcripts":[{"t":"hello","s":0,"e":1}]}}""")) { client, server ->
            assertEquals("hello",client.get(Provider.TUBE,id,"unused").plain)
            val req = server.takeRequest()
            assertNull(req.getHeader("Authorization"))
            assertTrue(req.body.readUtf8().contains(id))
        }
    }

    @Test fun mapsAuthenticationAndQuotaFailures() {
        for ((status, reason) in listOf(401 to Failure.AUTH, 403 to Failure.AUTH, 402 to Failure.PAYMENT, 429 to Failure.QUOTA, 206 to Failure.MISSING)) {
            serve(MockResponse().setResponseCode(status)) { client, _ ->
                val error = runCatching { client.get(Provider.AI,id,"key") }.exceptionOrNull() as TranscriptException
                assertEquals(reason,error.reason)
            }
        }
    }

    @Test fun invalidUtf8IsNotAccepted() {
        serve(MockResponse().setBody(Buffer().write(byteArrayOf(0xC3.toByte(),0x28)))) { client, _ ->
            val error = runCatching { client.get(Provider.TUBE,id,"") }.exceptionOrNull() as TranscriptException
            assertEquals(Failure.RESPONSE,error.reason)
        }
    }

    @Test fun redirectIsNotFollowed() {
        serve(MockResponse().setResponseCode(302).addHeader("Location","https://example.invalid")) { client, server ->
            val error = runCatching { client.get(Provider.AI,id,"key") }.exceptionOrNull() as TranscriptException
            assertEquals(Failure.UNAVAILABLE,error.reason)
            assertEquals(1,server.requestCount)
        }
    }

    @Test fun oversizedBodyRejected() {
        serve(MockResponse().setBody("x".repeat(8 * 1024 * 1024 + 1))) { client, _ ->
            val error = runCatching { client.get(Provider.TUBE,id,"") }.exceptionOrNull() as TranscriptException
            assertEquals(Failure.RESPONSE,error.reason)
        }
    }
}
