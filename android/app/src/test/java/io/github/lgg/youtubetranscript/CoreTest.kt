package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    @Test fun automaticLanguageSelectionIsNotAnActualLanguage() {
        assertNull(captionLanguage("auto"))
        assertNull(captionLanguage("AUTO"))
        assertEquals("ru",captionLanguage("ru"))
        assertEquals("zh-Hans",captionLanguage("zh-Hans"))
    }
    private val id = "dQw4w9WgXcQ"
    @Test fun links() {
        listOf(id,"https://youtu.be/$id?si=abc","https://www.youtube.com/watch?v=$id","https://youtube.com/shorts/$id","https://m.youtube.com/live/$id","Shared https://youtu.be/$id").forEach { assertEquals(id,Video.parse(it)) }
        listOf("https://youtube.com.evil/watch?v=$id","https://evil@youtube.com/watch?v=$id","https://youtube.com/playlist?list=$id","bad","https://youtu.be/$id/extra").forEach { assertNull(Video.parse(it)) }
    }
    @Test fun tube() {
        val result = Formats.parse(Provider.TUBE,id,"""{"status":"READY","videoID":"","data":{"transcripts":[{"t":"hello","s":0,"e":1},{"t":"world","s":"1.5","e":3}]}}""")
        assertEquals("hello world",result.plain)
        assertEquals("[00:00:00.000] hello\n[00:00:01.500] world",result.timed)
    }
    @Test fun markdown() {
        val result = Formats.parse(Provider.AI,id,"# Transcript: Test\nSource video: "+Video.url(id)+"\n\n[00:01] Hello\ncontinued\n[00:02] World")
        assertEquals("Hello\ncontinued\nWorld",result.plain)
        assertTrue(result.timed!!.startsWith("[00:01]"))
    }
    @Test fun partialTimings() {
        val result = Formats.parse(Provider.YT,id,"""{"success":true,"data":[{"videoId":"$id","transcript":[{"text":"hello","offset":0},{"text":"world"}]}]}""")
        assertEquals("hello\nworld",result.plain)
        assertNull(result.timed)
    }
    @Test(expected=TranscriptException::class) fun mismatchedId() {
        Formats.parse(Provider.TUBE,id,"""{"status":"READY","videoID":"different","data":{"transcripts":[]}}""")
    }
    @Test(expected=TranscriptException::class) fun missingKey() { ProviderClient().request(Provider.AI,id,"") }
    @Test fun requests() {
        val c=ProviderClient()
        assertNull(c.request(Provider.TUBE,id,"secret").header("Authorization"))
        assertEquals("Bearer personal",c.request(Provider.AI,id,"personal").header("Authorization"))
        assertEquals("yttranscript.ai",c.request(Provider.YT,id,"personal").url.host)
    }

    @Test fun invalidMarkdownTimingKeepsPlainText() {
        val item = Formats.parse(Provider.AI,id,"# Transcript: Test\nSource video: "+Video.url(id)+"\n[00:99] Hello\n[00:02] World")
        assertEquals("Hello\nWorld",item.plain)
        assertNull(item.timed)
    }
    @Test fun descendingMarkdownTimingKeepsPlainText() {
        val item = Formats.parse(Provider.AI,id,"# Transcript: Test\nSource video: "+Video.url(id)+"\n[00:10] Hello\n[00:02] World")
        assertNull(item.timed)
    }
    @Test(expected=TranscriptException::class) fun invalidTubeTiming() {
        Formats.parse(Provider.TUBE,id,"""{"status":"READY","data":{"transcripts":[{"t":"hello","s":2,"e":1}]}}""")
    }
    @Test(expected=TranscriptException::class) fun ambiguousYtIdentity() {
        Formats.parse(Provider.YT,id,"""{"success":true,"data":[{"videoId":"$id"},{"videoId":"$id"}]}""")
    }
    @Test(expected=IllegalArgumentException::class) fun invalidCanonicalId() { Video.url("bad") }
    @Test fun historyArchivePreservesRecordsBeyondPreviousLimits() {
        val records = List(100) { i -> Transcript(i.toString().padStart(11,'0'),Provider.TUBE,"Title $i","x".repeat(50_000),null,i.toLong()) }
        val merged=mergeHistory(emptyList(),records)
        assertEquals(100,merged.size)
        assertEquals(5_000_000,merged.sumOf { it.plain.length })
        val archive=HistoryArchive(merged).moveToTrash(null,1000L)
        assertEquals(100,archive.trash.size)
        assertEquals(5_000_000,archive.trash.sumOf { it.transcript.plain.length })
    }

    @Test fun oversizedTimedTextDoesNotDiscardPlainText() {
        val segments = org.json.JSONArray()
        repeat(30_000) { i -> segments.put(org.json.JSONObject().put("text","x".repeat(20)).put("offset",i)) }
        val data = org.json.JSONArray().put(org.json.JSONObject().put("videoId",id).put("transcript",segments))
        val root = org.json.JSONObject().put("success",true).put("data",data)
        val parsed = Formats.parse(Provider.YT,id,root.toString())
        assertEquals(629_999,parsed.plain.length)
        assertNull(parsed.timed)
    }

    @Test fun recoveryMergesWithoutDuplicateRecords() {
        val old = Transcript(id,Provider.TUBE,"Known title","old",null,10)
        val newer = old.copy(plain="new",created=20)
        val other = old.copy(provider=Provider.AI)
        assertEquals(listOf(newer,other),mergeHistory(listOf(newer),listOf(old,other)))
        val clockChanged = newer.copy(title="",created=5)
        val recovered = mergeHistory(listOf(clockChanged),listOf(old))
        assertEquals(listOf(clockChanged.copy(title="Known title",titleNeedsLookup=true)),recovered)
    }
    @Test fun knownTitlesAreReusedAcrossProvidersWithoutReplacingValidTitles() {
        val a = Transcript(id,Provider.TUBE,"","one",null)
        val b = a.copy(provider=Provider.AI,title="Known title")
        val c = a.copy(id="abcdefghijk")
        assertEquals("Known title",knownVideoTitle(listOf(a,b,c),id))
        assertEquals(a.copy(title="Known title",titleNeedsLookup=true),HistoryArchive(listOf(b,c)).retrieved(a,true))
    }
    @Test fun parserChecksCancellation() {
        var checks = 0
        val body = """{"status":"READY","data":{"transcripts":[{"t":"hello","s":0,"e":1},{"t":"world","s":1,"e":2}]}}"""
        Formats.parse(Provider.TUBE,id,body) { checks++ }
        assertEquals(2,checks)
    }
}
