package io.github.lgg.youtubetranscript

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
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
    @Test fun cancellationBetweenAttemptsPreventsNextCall() = runBlocking {
        val attempts=mutableListOf<Int>()
        val child=launch(start=kotlinx.coroutines.CoroutineStart.LAZY) {
            val context=kotlinx.coroutines.currentCoroutineContext()
            firstSuccessful(listOf(1,2),onFailure={_,_->context[kotlinx.coroutines.Job]!!.cancel()}) { source ->
                attempts.add(source)
                throw TranscriptException(Failure.NETWORK)
            }
        }
        child.start()
        child.join()
        assertTrue(child.isCancelled)
        assertEquals(listOf(1),attempts)
    }
    @Test fun invalidChainsRejected() = runBlocking {
        for (sources in listOf(emptyList(),listOf(1,1),(1..11).toList())) {
            assertTrue(runCatching { firstSuccessful(sources) { it } }.exceptionOrNull() is IllegalArgumentException)
        }
    }
    @Test fun noOverlapAndStopAfterSuccess() = runBlocking {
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
        Formats.parse(Provider.FREE,"dQw4w9WgXcQ","""{"language":"en","truncated":true,"transcript":[{"text":"hello","start":0,"duration":1}]}""")
    }
    @Test fun newPublicContractsAndNoSecrets() {
        val id="jNQXAC9IVRw"
        val client=ProviderClient()
        val a=client.request(Provider.TRANSCRIPTION,id,"unused")
        assertEquals("GET",a.method)
        assertEquals(id,a.url.queryParameter("v"))
        assertNull(a.header("Authorization"))
        assertNull(a.header("Cookie"))
        val result=Formats.parse(Provider.TRANSCRIPTION,id,"""{"videoId":"$id","title":"Sample","language":"en","cueCount":2,"cues":[{"text":"First","startMs":1500,"durationMs":1000},{"text":"Second","startMs":3000,"durationMs":2000}],"text":"First Second"}""")
        assertEquals("First\nSecond",result.plain)
        assertEquals("[00:00:01.500] First\n[00:00:03.000] Second",result.timed)
        val b=client.request(Provider.TRANSCRIBE,id,"unused")
        assertEquals("POST",b.method)
        assertNull(b.header("Authorization"))
        val body=okio.Buffer()
        b.body!!.writeTo(body)
        val json=org.json.JSONObject(body.readUtf8())
        assertEquals("auto",json.getString("lang"))
        assertEquals(Video.url(id),json.getString("url"))
        val actual=Formats.parse(Provider.TRANSCRIBE,id,"""{"ok":true,"videoId":"$id","selectedLang":"ru","transcript":[{"text":"First","start":1.5,"dur":1},{"text":"Second","start":3,"dur":2}]}""")
        assertEquals(result.timed,actual.timed)
        assertEquals("en",result.language)
        assertEquals("ru",actual.language)
    }
    @Test fun embeddedProviderErrorsMapped() {
        val id="jNQXAC9IVRw"
        for ((code,reason) in listOf("NO_CAPTIONS" to Failure.MISSING,"RATE_LIMITED" to Failure.QUOTA,"EXTRACTION_FAILED" to Failure.UNAVAILABLE)) {
            val error=runCatching { Formats.parse(Provider.TRANSCRIBE,id,"""{"ok":false,"error":"$code","transcript":[]}""") }.exceptionOrNull() as TranscriptException
            assertEquals(reason,error.reason)
        }
    }
    @Test(expected=TranscriptException::class) fun mismatchedNewProviderIdentityRejected() {
        Formats.parse(Provider.TRANSCRIPTION,"jNQXAC9IVRw","""{"videoId":"aircAruvnKk","language":"en","cueCount":1,"cues":[{"text":"hello","startMs":0,"durationMs":1000}],"text":"hello"}""")
    }
    @Test fun aggregateMismatchNeverStopsFallbackAsSuccess() = runBlocking {
        val id="jNQXAC9IVRw"
        val first="""{"videoId":"$id","language":"en","cueCount":1,"cues":[{"text":"First","startMs":0,"durationMs":1000}],"text":"First Second"}"""
        val second="""{"language":"en","transcript":[{"text":"First Second","start":0,"duration":2}]}"""
        val failures=mutableListOf<Failure>()
        val r=firstSuccessful(listOf(Provider.TRANSCRIPTION,Provider.FREE),onFailure={_,reason->failures.add(reason)}) { source ->
            Formats.parse(source,id,if(source==Provider.TRANSCRIPTION) first else second)
        }
        assertEquals(listOf(Failure.RESPONSE),failures)
        assertEquals(Provider.FREE,r?.provider)
        assertEquals("First Second",r?.plain)
    }
    @Test fun inconsistentExperimentalAggregatesAndNulRejected() {
        val id="jNQXAC9IVRw"
        val dig="""{"video_id":"$id","text":"hello world","segment_count":1,"segments":[{"text":"hello","start":0,"duration":1}]}"""
        val dat="""{"preview":true,"charged":false,"extractor":"youtube_transcript_intel","count":1,"items":[{"video_id":"$id","video_url":"https://www.youtube.com/watch?v=$id","is_live":false,"transcript_text":"hello world","segment_count":1,"segments":[{"text":"hello","start_ms":0,"duration_ms":1000}]}]}"""
        val nul="""{"language":"en","transcript":[{"text":"hello\u0000world","start":0,"duration":1}]}"""
        for((p,body) in listOf(Provider.DIGUARDIA to dig,Provider.DATATOLL to dat,Provider.FREE to nul)) {
            val failure=runCatching { Formats.parse(p,id,body) }.exceptionOrNull() as TranscriptException
            assertEquals(Failure.RESPONSE,failure.reason)
        }
    }
    @Test fun timingEndOutsideLimitKeepsPlain() {
        val result=Formats.parse(Provider.FREE,"jNQXAC9IVRw","""{"language":"en","transcript":[{"text":"hello","start":315360000,"duration":1}]}""")
        assertEquals("hello",result.plain)
        assertNull(result.timed)
    }
    @Test fun freeContract() {
        val id="dQw4w9WgXcQ"
        val req=ProviderClient().request(Provider.FREE,id,"unused")
        assertNull(req.header("Authorization"))
        assertEquals(id,req.url.queryParameter("video_url"))
        assertEquals("json",req.url.queryParameter("format"))
        val result=Formats.parse(Provider.FREE,id,"""{"language":"en","title":"Sample","transcript":[{"text":"Hello","start":0.0,"duration":2.1}]}""")
        assertEquals("Hello",result.plain)
        assertEquals("[00:00:00.000] Hello",result.timed)
    }
}
