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
    @Test fun noOverlapAndCancellationBetweenAttempts() = runBlocking {
        var active=0
        val order=mutableListOf<Int>()
        val result=firstSuccessful(listOf(1,2,3)) { p ->
            assertEquals(0,active)
            active++
            try {
                order.add(p)
                kotlinx.coroutines.delay(1)
                if (p==2) p else throw TranscriptException(Failure.TIMEOUT)
            } finally { active-- }
        }
        assertEquals(2,result)
        assertEquals(listOf(1,2),order)
        assertEquals(0,active)
    }
    @Test fun unknownFailureContinuesAndTimeoutChoicesAreBounded() = runBlocking {
        val failures=mutableListOf<Failure>()
        val result=firstSuccessful(listOf(1,2),onFailure={_,reason->failures.add(reason)}) { p ->
            if(p==1) throw java.io.IOException() else "ok"
        }
        assertEquals("ok",result)
        assertEquals(listOf(Failure.NETWORK),failures)
        assertTrue(validChainTimeout(30))
        assertFalse(validChainTimeout(0))
        assertFalse(validChainTimeout(1000))
    }
    @Test fun documentedExperimentalContracts() {
        val id="dQw4w9WgXcQ"
        val client=ProviderClient()
        val d=client.request(Provider.DATATOLL,id,"unused")
        assertNull(d.header("Authorization"))
        assertEquals("GET",d.method)
        assertEquals(id,d.url.queryParameter("video"))
        val data=Formats.parse(Provider.DATATOLL,id,"""{"preview":true,"charged":false,"extractor":"youtube_transcript_intel","count":1,"items":[{"video_id":"$id","video_url":"https://www.youtube.com/watch?v=$id","is_live":false,"title":"Sample","transcript_text":"hello","segment_count":1,"segments":[{"text":"hello","start_ms":1500,"duration_ms":1000}]}]}""")
        assertEquals("[00:00:01.500] hello",data.timed)
        val g=client.request(Provider.DIGUARDIA,id,"unused")
        assertNull(g.header("Authorization"))
        assertEquals("POST",g.method)
        val dig=Formats.parse(Provider.DIGUARDIA,id,"""{"video_id":"$id","text":"hello","segment_count":1,"segments":[{"text":"hello","start":1.5,"duration":1.0}]}""")
        assertEquals(data.timed,dig.timed)
    }
    @Test(expected=TranscriptException::class) fun mismatchedSegmentCountRejected() {
        Formats.parse(Provider.DIGUARDIA,"dQw4w9WgXcQ","""{"video_id":"dQw4w9WgXcQ","text":"hello","segment_count":2,"segments":[{"text":"hello","start":0,"duration":1}]}""")
    }
    @Test(expected=TranscriptException::class) fun partialFreeResultRejected() {
        Formats.parse(Provider.FREE,"dQw4w9WgXcQ","""{"truncated":true,"transcript":[{"text":"hello","start":0,"duration":1}]}""")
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
