package io.github.lgg.youtubetranscript

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ProviderChainTest {
    @Test fun firstMiddleLastAndExhaustion() = runBlocking {
        for (winner in listOf(1,5,10,11)) {
            val attempts = mutableListOf<Int>()
            val failures = mutableListOf<Int>()
            val result = firstSuccessful((1..10).toList(), onFailure={p,_-> failures.add(p)}) { p ->
                attempts.add(p)
                if (p == winner) p else throw TranscriptException(Failure.TIMEOUT)
            }
            assertEquals(if(winner==11) null else winner,result)
            assertEquals((1..winner.coerceAtMost(10)).toList(),attempts)
            assertEquals((1 until winner).toList(),failures)
        }
    }
    @Test fun cancellationStopsChain() = runBlocking {
        val attempts = mutableListOf<Int>()
        try {
            firstSuccessful(listOf(1,2,3)) { p ->
                attempts.add(p)
                if(p==2) throw CancellationException() else throw TranscriptException(Failure.NETWORK)
            }
            fail("Cancellation expected")
        } catch (_: CancellationException) { assertEquals(listOf(1,2),attempts) }
    }
    @Test fun invalidChainsRejected() = runBlocking {
        for (sources in listOf(emptyList(),listOf(1,1),(1..11).toList())) {
            assertTrue(runCatching { firstSuccessful(sources) { it } }.exceptionOrNull() is IllegalArgumentException)
        }
    }
    @Test fun freeContract() {
        val id="dQw4w9WgXcQ"
        val req=ProviderClient().request(Provider.FREE,id,"unused")
        assertNull(req.header("Authorization"))
        assertEquals(id,req.url.queryParameter("video_url"))
        val result=Formats.parse(Provider.FREE,id,"""{"language":"en","title":"Sample","transcript":[{"text":"Hello","start":0.0,"duration":2.1}]}""")
        assertEquals("Hello",result.plain)
        assertEquals("[00:00:00.000] Hello",result.timed)
    }
}
