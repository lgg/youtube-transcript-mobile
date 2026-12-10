package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class AdditionalFormatsTest {
    private val id="jNQXAC9IVRw"
    private val other="aircAruvnKk"
    private val plain="Hello & world"
    private val expected="[00:00:01.200] Hello & world"

    private fun parsed(p: Provider,body: String)=Formats.parse(p,id,body)
    private fun failure(p: Provider,body: String): Failure {
        val err=runCatching { parsed(p,body) }.exceptionOrNull()
        assertTrue("Expected TranscriptException for $p, got $err",err is TranscriptException)
        return (err as TranscriptException).reason
    }

    private fun clean(video: String=id)= """
        # Partial differential equations
        # Channel: Demo
        # URL: https://www.youtube.com/watch?v=$video
        # Source: https://cleantranscript.com/?v=$video
        [00:01] Hello & world
        [2:12:13] Last line
    """.trimIndent()
    private fun row(video:String=id, time:String="0:01",target:String="1",caption:String="Hello &amp; world",nested:Boolean=false): String =
        """<li class="line"><a class="timestamp" href="https://www.youtube.com/watch?v=$video&amp;t=""" + target + """s">$time</a>""" +
            (if(nested) """<div class="line-text"><p>$caption</p></div>""" else """<p>$caption</p>""")+"</li>"
    private fun html(rows:String)= """<!doctype html><html><head><title>Demo &amp; title</title></head><body><ol class="transcript-list">$rows</ol></body></html>"""
    private fun srt()= "1\r\n00:00:01,200 --> 00:00:02,300\r\nHello & world\r\n\r\n2\r\n02:12:13,800 --> 02:12:17,659\r\nLast\r\n"

    private fun fixtures(): Map<Provider,String> = mapOf(
        Provider.NOTE to """{"videoId":"$id","lang":"auto","segments":[{"start":1.2,"text":"$plain"}]}""",
        Provider.CO to """{"metadata":{"id":"$id","title":"Demo"},"transcript":[{"startMs":"1200","endMs":"2300","text":"$plain"}]}""",
        Provider.SCRIBECUE to """{"meta":{"id":"$id","title":"Demo"},"kind":"manual","lang":"en","segments":[{"s":1.2,"d":1.1,"t":"$plain"}]}""",
        Provider.CHATZAM to """{"title":"Demo","thumbnail":"https://i.ytimg.com/vi/$id/hqdefault.jpg","lang":"en","segments":[{"start":1.2,"dur":1.1,"text":"$plain"}],"text":"$plain"}""",
        Provider.TUBESCRIBE to """{"videoId":"$id","title":"Demo","language":"en","source":"youtube-transcript.ai","cues":[{"index":1,"startMs":1200,"endMs":2300,"text":"$plain"}]}""",
        Provider.YTTOOLS to """{"success":true,"data":{"videoId":"$id","language":"en","segments":[{"offset":1.2,"duration":1.1,"text":"$plain","lang":"en"}],"fullText":"$plain"},"meta":{}}"""
    )
    @Test fun allJsonContracts() {
        for((p,body) in fixtures()) {
            val r=parsed(p,body)
            assertEquals(p,r.provider); assertEquals(id,r.id)
            assertEquals(plain,r.plain); assertEquals(expected,r.timed)
        }
        assertNull(parsed(Provider.NOTE,fixtures().getValue(Provider.NOTE)).language)
        assertEquals("en",parsed(Provider.SCRIBECUE,fixtures().getValue(Provider.SCRIBECUE)).language)
    }
    @Test fun cleanTextAndLongTimestamp() {
        val r=parsed(Provider.CLEAN,clean())
        assertEquals("Partial differential equations",r.title)
        assertEquals("$plain\nLast line",r.plain)
        assertEquals("[00:00:01.000] $plain\n[02:12:13.000] Last line",r.timed)
        assertEquals(Failure.RESPONSE,failure(Provider.CLEAN,clean(other)))
        assertEquals(Failure.RESPONSE,failure(Provider.CLEAN,clean()+"\nnot a cue"))
        assertEquals(Failure.RESPONSE,failure(Provider.CLEAN,clean().replace("[2:12:13]","[00:00]")))
    }
    @Test fun serverRenderedHtmlAndNestedParagraph() {
        for(p in listOf(Provider.YOUTU,Provider.TRANSCRIPTWEB)) {
            val r=parsed(p,html(row(nested=p==Provider.TRANSCRIPTWEB)+row(time="2:12:13",target="7933",caption="&#1040;&#x1F600;")))
            assertEquals("$plain\nА😀",r.plain)
            assertEquals("[00:00:01.000] $plain\n[02:12:13.000] А😀",r.timed)
            assertEquals("Demo & title",r.title)
        }
    }
    @Test fun htmlRejectsWrongIdentityEmptyAndScript() {
        for(p in listOf(Provider.YOUTU,Provider.TRANSCRIPTWEB)) {
            assertEquals(Failure.MISSING,failure(p,html(row(video=other))))
            assertEquals(Failure.MISSING,failure(p,html(row(target="100"))))
            assertEquals(Failure.MISSING,failure(p,html("")))
            assertEquals(Failure.MISSING,failure(p,html("<script>"+row()+"</script>")))
            assertEquals(Failure.MISSING,failure(p,html(row()+row(video=other))))
            assertEquals(Failure.MISSING,failure(p,html(row()+"<li>incomplete")))
            assertEquals(Failure.MISSING,failure(p,html(row()+"<div>unexpected</div>")))
        }
    }
    @Test fun archiveSrtAndFailures() {
        val r=parsed(Provider.COPYARCHIVE,srt())
        assertEquals("$plain\nLast",r.plain)
        assertEquals("$expected\n[02:12:13.800] Last",r.timed)
        assertEquals(Failure.RESPONSE,failure(Provider.COPYARCHIVE,srt().replace("00:00:02,300","00:00:00,300")))
        assertEquals(Failure.RESPONSE,failure(Provider.COPYARCHIVE,srt().replace("\r\n2\r\n","\r\n3\r\n")))
        assertEquals(Failure.RESPONSE,failure(Provider.COPYARCHIVE,"<html>not a transcript</html>"))
    }
    @Test fun rejectsWrongIdentityPartialEmptyBadTimingAndInconsistentText() {
        for((p,body) in fixtures()) {
            assertEquals("Wrong identity: $p",Failure.RESPONSE,failure(p,body.replace(id,other)))
            val partial=JSONObject(body).put("truncated",true).toString()
            assertEquals(Failure.RESPONSE,failure(p,partial))
        }
        val partialMeta=JSONObject(fixtures().getValue(Provider.CO))
        partialMeta.getJSONObject("metadata").put("partial",true)
        assertEquals(Failure.RESPONSE,failure(Provider.CO,partialMeta.toString()))
        assertEquals(Failure.MISSING,failure(Provider.NOTE,"""{"videoId":"$id","segments":[]}"""))
        assertEquals(Failure.RESPONSE,failure(Provider.CO,fixtures().getValue(Provider.CO).replace("\"2300\"","\"100\"")))
        // Mutate the aggregate only; replacing all text fields would leave a valid consistent response.
        val inconsistent=JSONObject(fixtures().getValue(Provider.CHATZAM)).put("text","different")
        assertEquals(plain,inconsistent.getJSONArray("segments").getJSONObject(0).getString("text"))
        assertEquals(Failure.RESPONSE,failure(Provider.CHATZAM,inconsistent.toString()))
        assertEquals(Failure.RESPONSE,failure(Provider.YTTOOLS,fixtures().getValue(Provider.YTTOOLS).replace("\"fullText\":\"$plain\"","\"fullText\":\"different\"")))
    }
    @Test fun requestContractsNoSecretsAndTenRealSources() {
        val client=ProviderClient()
        val all=fixtures().keys+listOf(Provider.CLEAN,Provider.YOUTU,Provider.TRANSCRIPTWEB,Provider.COPYARCHIVE)
        assertEquals(10,all.size)
        val paths=mapOf(
            Provider.NOTE to "/api/transcript", Provider.CO to "/api/transcript",
            Provider.SCRIBECUE to "/api/transcript/",Provider.CHATZAM to "/api/transcript",
            Provider.TUBESCRIBE to "/api/transcript",Provider.YTTOOLS to "/api/youtube/transcript",
            Provider.CLEAN to "/transcript/$id.txt",Provider.YOUTU to "/transcript/$id",
            Provider.TRANSCRIPTWEB to "/watch",Provider.COPYARCHIVE to "/transcript/$id/download/srt/"
        )
        for(p in all) {
            val req=client.request(p,id,"never-send-this")
            assertEquals("https",req.url.scheme)
            assertEquals(paths.getValue(p),req.url.encodedPath)
            assertNull(req.header("Authorization"));assertNull(req.header("Cookie"))
            assertEquals(if(p in listOf(Provider.CO,Provider.CHATZAM)) "POST" else "GET",req.method)
            req.body?.let {
                val buf=okio.Buffer()
                it.writeTo(buf)
                val json=JSONObject(buf.readUtf8())
                assertEquals(Video.url(id),json.getString("url"))
                assertFalse(json.toString().contains("never-send-this"))
            }
        }
        assertEquals(18,Provider.entries.size)
        assertEquals(16,Provider.entries.count{!it.requiresKey})
        assertTrue(defaultChainProviders.none { it.requiresKey || it.probeFailed || it==Provider.COPYARCHIVE })
        val profile=ChainProfile("expanded","Expanded",all.map{ChainEntry(it)},30)
        assertTrue(profile.isValid())
        assertEquals(profile,decodeChainProfiles(encodeChainProfiles(ChainProfiles(profile.id,listOf(profile))))?.active)
    }
    @Test fun largeCaptionListsAreCompleteAndBounded() {
        val rows=(0 until 3130).joinToString("") { i ->
            val seconds=i*2
            val minute=seconds/60
            val sec=(seconds%60).toString().padStart(2,'0')
            row(time="$minute:$sec",target=seconds.toString(),caption="Реплика $i")
        }
        val htmlResult=parsed(Provider.YOUTU,html(rows))
        assertEquals(3130,htmlResult.plain.lines().size)
        assertTrue(htmlResult.plain.endsWith("Реплика 3129"))
        assertTrue(htmlResult.timed!!.endsWith("Реплика 3129"))
        val json=org.json.JSONArray()
        repeat(3130) { i -> json.put(JSONObject().put("text","Реплика $i").put("startMs",(i*2000).toString()).put("endMs",(i*2000+1500).toString())) }
        val result=parsed(Provider.CO,JSONObject().put("metadata",JSONObject().put("id",id)).put("transcript",json).toString())
        assertEquals(htmlResult.plain,result.plain)
        assertEquals(htmlResult.timed,result.timed)
    }
    @Test fun timestampOverheadKeepsCompletePlainTextButNotPartialTimedOutput() {
        val rows=org.json.JSONArray()
        val caption="x".repeat(90)
        repeat(10_000) { i -> rows.put(JSONObject().put("text",caption).put("start",i)) }
        val root=JSONObject().put("videoId",id).put("segments",rows)
        val r=parsed(Provider.NOTE,root.toString())
        assertEquals(909999,r.plain.length)
        assertEquals(10_000,r.plain.lines().size)
        assertNull(r.timed)
        // The entire result must still be validated after dropping the timed buffer.
        rows.getJSONObject(9999).put("start",-1)
        assertEquals(Failure.RESPONSE,failure(Provider.NOTE,root.toString()))
        rows.getJSONObject(9999).put("start",9999).put("text","x".repeat(100_000))
        assertEquals(Failure.RESPONSE,failure(Provider.NOTE,root.toString()))
    }
    @Test fun exactPlainTextLimitIsAccepted() {
        val text="x".repeat(1_000_000)
        val root=JSONObject().put("videoId",id).put("segments",org.json.JSONArray().put(JSONObject().put("text",text).put("start",0)))
        val r=parsed(Provider.NOTE,root.toString())
        assertEquals(text,r.plain)
        assertNull(r.timed)
    }
    @Test fun parserCancellationStopsProcessing() {
        var calls=0
        val error=runCatching { Formats.parse(Provider.CLEAN,id,clean()) { if(++calls==2) throw kotlinx.coroutines.CancellationException("cancel") } }.exceptionOrNull()
        assertTrue(error is kotlinx.coroutines.CancellationException)
        assertEquals(2,calls)
    }
}
