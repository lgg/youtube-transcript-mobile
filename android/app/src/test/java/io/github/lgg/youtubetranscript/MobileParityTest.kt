package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import okio.Buffer

class MobileParityTest {
    private val id="dQw4w9WgXcQ"
    private val profile=CustomProvider(name="Local captions",endpoint="https://server.example/transcript?lang=en")
    @Test fun inventoryAndCustomIdentity() {
        assertEquals(18,Provider.entries.size)
        assertEquals(16,Provider.entries.count { !it.requiresKey })
        assertEquals(10,defaultChainProviders.size)
        assertEquals(Provider.entries.toSet(),orderedProviders.toSet())
        val decoded=CustomProvider.decode(JSONObject(profile.encode().toString()))
        assertEquals(profile,decoded)
        assertEquals(profile.provider,profile.copy(name="Changed",authHeader="Authorization").provider)
        val chain=defaultChainProfiles(listOf(profile.provider,Provider.FREE),30)
        val roundtrip=decodeChainProfiles(encodeChainProfiles(chain)) { name ->
            if(name==profile.provider.name) profile.provider else Provider.entries.firstOrNull { it.name==name }
        }
        assertEquals(chain,roundtrip)
        assertEquals("Local captions",roundtrip!!.active.entries.first().provider.label)
    }
    @Test fun safeRequests() {
        val get=profile.request(id,"")
        assertEquals(Video.url(id),get.url.queryParameter("url"))
        assertEquals("en",get.url.queryParameter("lang"))
        val post=profile.copy(method="POST",sendId=true,parameter="video_id",authHeader="Authorization").request(id,"secret")
        assertEquals("Bearer secret",post.header("Authorization"))
        val buffer=Buffer()
        post.body!!.writeTo(buffer)
        assertEquals(id,JSONObject(buffer.readUtf8()).getString("video_id"))
        for(bad in listOf(profile.copy(endpoint="http://192.168.1.1/captions"),profile.copy(endpoint="https://user:pass@example.org"),profile.copy(authHeader="Host"))) {
            assertThrows(TranscriptException::class.java) { bad.request(id,"secret") }
        }
        assertThrows(TranscriptException::class.java) { profile.copy(authHeader="Authorization").request(id,"") }
    }
    @Test fun customResponseMapping() {
        val nested=profile.copy(responsePath="data.rows")
        val item=nested.parse(id,"""{"title":"Test","data":{"rows":[{"text":"First","start":0},{"text":"Second","start":1.5}]}}""","application/json")
        assertEquals("First\nSecond",item.plain)
        assertEquals("[00:00:00.000] First\n[00:00:01.500] Second",item.timed)
        assertEquals(profile.provider,item.provider)
        val noTimes=profile.parse(id,"""{"transcript":[{"text":"First","start":true},{"text":"Second"}]}""","application/json")
        assertNull(noTimes.timed)
        assertEquals("First\nSecond",noTimes.plain)
        assertThrows(TranscriptException::class.java) { profile.parse(id,"""{"partial":true,"transcript":"Hi"}""","application/json") }
        assertThrows(TranscriptException::class.java) { profile.parse(id,"""{"videoId":"wrong","transcript":"Hi"}""","application/json") }
        val text=profile.copy(format="text")
        assertEquals("Hello",text.parse(id,"Hello","text/plain; charset=utf-8").plain)
        assertThrows(TranscriptException::class.java) { text.parse(id,"<html>Error</html>","text/html") }
    }
    @Test fun officialRedirectsAndDeepLinks() {
        val encoded=java.net.URLEncoder.encode(Video.url(id),"UTF-8")
        assertEquals(id,Video.parse("https://www.youtube-nocookie.com/embed/$id"))
        assertEquals(id,Video.parse("https://www.youtube.com/redirect?q=$encoded"))
        assertEquals(id,Video.parse("https://www.google.com/url?url=$encoded"))
        assertEquals(id,Video.launchLink("youtubetranscript://transcript?url=$encoded"))
        assertNull(Video.launchLink("youtubetranscript://transcript?url=$encoded&url=$encoded"))
        assertNull(Video.launchLink("youtubetranscript://transcript?url=$encoded#bad"))
        assertNull(Video.parse("https://evil.example/redirect?q=$encoded"))
    }
}
