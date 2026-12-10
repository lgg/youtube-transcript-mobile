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

    @Test fun quotaCooldownDoesNotRepeatRequest() {
        serve(MockResponse().setResponseCode(429).addHeader("Retry-After","60")) { client, server ->
            repeat(2) {
                val error=runCatching { client.get(Provider.FREE,id,"") }.exceptionOrNull() as TranscriptException
                assertEquals(Failure.QUOTA,error.reason)
            }
            assertEquals(1,server.requestCount)
        }
    }

    @Test fun jsonQuotaWindowDoesNotRepeatRequest() {
        serve(MockResponse().setBody("""{"ok":false,"error":"RATE_LIMITED","retryAfter":600,"transcript":[]}""")) { client, server ->
            repeat(2) {
                val error=runCatching { client.get(Provider.TRANSCRIBE,id,"") }.exceptionOrNull() as TranscriptException
                assertEquals(Failure.QUOTA,error.reason)
            }
            assertEquals(1,server.requestCount)
        }
    }

    @Test fun serviceUnavailableIsNotRetriedEvenWithRetryAfterZero() {
        serve(MockResponse().setResponseCode(503).addHeader("Retry-After","0")) { client, server ->
            val error=runCatching { client.get(Provider.FREE,id,"") }.exceptionOrNull() as TranscriptException
            assertEquals(Failure.UNAVAILABLE,error.reason)
            assertEquals(1,server.requestCount)
        }
    }

    @Test fun unavailableCooldownHonorsRetryAfterWithoutBlockingOtherProvider() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(503).addHeader("Retry-After","60"))
            server.enqueue(MockResponse().setBody("# Demo\n# URL: "+Video.url(id)+"\n[00:01] Complete"))
            val http=OkHttpClient.Builder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url(server.url("/fixture")).build())
            }.build()
            val client=ProviderClient(http)
            runBlocking {
                repeat(2) {
                    val error=runCatching { client.get(Provider.FREE,id,"") }.exceptionOrNull() as TranscriptException
                    assertEquals(Failure.UNAVAILABLE,error.reason)
                }
                assertEquals(1,server.requestCount)
                val result=client.get(Provider.CLEAN,id,"")
                assertEquals("Complete",result.plain)
                assertEquals(2,server.requestCount)
            }
        }
    }
    @Test fun timeoutFallsThroughToNextHttpProvider() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE))
            server.enqueue(MockResponse().setBody("""{"language":"en","title":"Sample","transcript":[{"text":"ok","start":0,"duration":1}]}"""))
            val http=OkHttpClient.Builder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url(server.url("/fixture")).build())
            }.build()
            val client=ProviderClient(http)
            val failures=mutableListOf<Failure>()
            val item=runBlocking {
                firstSuccessful(listOf(Provider.TUBE,Provider.FREE),onFailure={_,reason->failures.add(reason)}) { source ->
                    client.get(source,id,"",if(source==Provider.TUBE) 1 else 5)
                }
            }
            assertEquals(listOf(Failure.TIMEOUT),failures)
            assertEquals(Provider.FREE,item?.provider)
            assertEquals("ok",item?.plain)
            assertEquals(2,server.requestCount)
        }
    }

    @Test fun selectedCallDeadlineIsNotCutShortByPhaseTimeout() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setHeadersDelay(250,java.util.concurrent.TimeUnit.MILLISECONDS)
                .setBodyDelay(250,java.util.concurrent.TimeUnit.MILLISECONDS)
                .setBody("""{"language":"en","transcript":[{"text":"complete","start":0,"duration":1}]}"""))
            val http=OkHttpClient.Builder()
                .readTimeout(50,java.util.concurrent.TimeUnit.MILLISECONDS)
                .addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().url(server.url("/fixture")).build())
                }.build()
            val client=ProviderClient(http)
            val result=runBlocking { client.get(Provider.FREE,id,"",5) }
            assertEquals("complete",result.plain)
            assertEquals(1,server.requestCount)
        }
    }
    @Test fun invalidCallTimeoutCannotSendRequest() {
        serve(MockResponse().setResponseCode(500)) { client,server ->
            for(seconds in listOf(0L,-1L,91L)) {
                assertTrue(runCatching { client.get(Provider.FREE,id,"",seconds) }.exceptionOrNull() is IllegalArgumentException)
            }
            assertEquals(0,server.requestCount)
        }
    }
    @Test fun retryAfterParsing() {
        assertEquals(60L,retryDelaySeconds("60",null,0))
        assertEquals(120L,retryDelaySeconds("1","120",0))
        assertEquals(60L,retryDelaySeconds("Thu, 01 Jan 1970 00:01:00 GMT",null,0))
        assertEquals(1L,retryDelaySeconds("bad",null,0))
    }

    @Test fun tenActualProvidersFallbackSequentiallyToLast() {
        MockWebServer().use { server ->
            server.start()
            repeat(9) { server.enqueue(MockResponse().setResponseCode(503)) }
            server.enqueue(MockResponse().setBody("# Demo\n# URL: "+Video.url(id)+"\n[00:01] Complete"))
            val order=mutableListOf<String>()
            val http=OkHttpClient.Builder().addInterceptor { chain ->
                order.add(chain.request().url.host)
                chain.proceed(chain.request().newBuilder().url(server.url("/fixture")).build())
            }.build()
            val client=ProviderClient(http)
            val providers=listOf(Provider.NOTE,Provider.CO,Provider.YOUTU,Provider.SCRIBECUE,Provider.CHATZAM,
                Provider.TUBESCRIBE,Provider.YTTOOLS,Provider.TRANSCRIPTWEB,Provider.COPYARCHIVE,Provider.CLEAN)
            val failures=mutableListOf<Provider>()
            val result=runBlocking {
                firstSuccessful(providers,onFailure={source,_->failures.add(source)}) { source -> client.get(source,id,"",5) }
            }
            assertEquals(Provider.CLEAN,result?.provider)
            assertEquals("Complete",result?.plain)
            assertEquals(providers.take(9),failures)
            assertEquals(providers.map { client.request(it,id,"").url.host },order)
            assertEquals(10,server.requestCount)
        }
    }

    @Test fun oversizedBodyRejected() {
        serve(MockResponse().setBody("x".repeat(8 * 1024 * 1024 + 1))) { client, _ ->
            val error = runCatching { client.get(Provider.TUBE,id,"") }.exceptionOrNull() as TranscriptException
            assertEquals(Failure.RESPONSE,error.reason)
        }
    }
}
