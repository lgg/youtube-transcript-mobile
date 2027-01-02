package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class AutomationTest {
    private val id="dQw4w9WgXcQ"
    private val base="youtubetranscript://transcript?url=$id"
    @Test fun legacyAndExpandedRequest() {
        assertEquals(AutomationRequest(id),AutomationRequest.parse(base))
        val r=AutomationRequest.parse(base+"&auto=1&copy=false&format=json&provider=FREE&timeout=45&save_history=0&request_id=test-1&return_focus=1&x-success=shortcuts%3A%2F%2Fcallback%3Ftoken%3Da%2Bb")!!
        assertEquals(id,r.video)
        assertEquals(true,r.auto)
        assertEquals(false,r.copy)
        assertEquals(AutomationFormat.JSON,r.format)
        assertEquals("FREE",r.provider)
        assertEquals(45,r.timeout)
        assertEquals(false,r.saveHistory)
        assertEquals(true,r.returnFocus)
        assertEquals("shortcuts://callback?token=a+b",r.success)
    }
    @Test fun rejectAmbiguousOrUnsafeInput() {
        for(extra in listOf("&url=$id","&auto=yes","&timeout=0","&timeout=901","&format=srt","&provider=FREE&profile=abc","&copy=1&copy=0","&unknown=yes","&timestamps=1&format=txt","&request_id=a%0Ab","&x-success=https%3A%2F%2Fexample.test","&x-success=youtubetranscript%3A%2F%2Flaunch","&x-success=app%3A%2F%2Fcallback%3Fresult%3Dold","&callback=app%3A%2F%2Fdone&x-success=app%3A%2F%2Fdone")) {
            assertNull(extra,AutomationRequest.parse(base+extra))
        }
    }
    @Test fun outputIsCompleteAndNeverInventsTimings() {
        val item=Transcript(id,Provider.FREE,"Test","x".repeat(500_000),null)
        assertEquals(item.plain,AutomationRequest(id).render(item))
        assertEquals(item.plain,JSONObject(AutomationRequest(id,format=AutomationFormat.JSON).render(item)).getString("text"))
        assertThrows(TranscriptException::class.java) { AutomationRequest(id,format=AutomationFormat.TIMED).render(item) }
    }
    @Test fun jsonUsesEffectiveTitleWithoutChangingIdentityOrCaptions() {
        val original=Transcript(id,Provider.FREE,"Automatic","text",null)
        val named=original.copy(manualTitle="Custom",manualTitleEdited=10)
        val request=AutomationRequest(id,format=AutomationFormat.JSON)
        val json=JSONObject(request.render(named))
        assertEquals("Custom",json.getString("title"))
        assertEquals(id,json.getString("video_id"))
        assertEquals(original.provider.label,json.getString("provider"))
        assertEquals(original.plain,json.getString("text"))
        assertEquals("Automatic",JSONObject(request.render(named.copy(manualTitle=null,manualTitleEdited=null))).getString("title"))
    }
    @Test fun explicitSelectionAndResultRequirements() {
        val plain=Transcript(id,Provider.FREE,"Test","text",null)
        val timed=plain.copy(timed="[00:00:00.000] text")
        assertTrue(AutomationRequest(id).accepts(plain))
        assertFalse(AutomationRequest(id,format=AutomationFormat.TIMED).accepts(plain))
        assertTrue(AutomationRequest(id,format=AutomationFormat.TIMED).accepts(timed))
        val profile=defaultChainProfiles(listOf(Provider.FREE,Provider.TUBE),30)
        val selected=resolveFetchSelection(AutomationRequest(id,provider="FREE"),Provider.TUBE,true,profile,Provider.entries)
        assertEquals(listOf(Provider.FREE),selected.sources)
        assertFalse(selected.sequential)
        assertThrows(IllegalArgumentException::class.java) {
            resolveFetchSelection(AutomationRequest(id,provider="unknown"),Provider.TUBE,false,profile,Provider.entries)
        }
        assertNull(AutomationRequest.parseExternal("x".repeat(32769)))
        assertEquals(id,AutomationRequest.parseExternal("https://youtu.be/"+id)?.video)
    }
    @Test fun singleProviderTimeoutIsIndependentOfChainPreset() {
        val profiles=defaultChainProfiles(listOf(Provider.FREE,Provider.TUBE),30)
        assertEquals(90L,resolveFetchSelection(null,Provider.TUBE,false,profiles,Provider.entries).perProviderTimeout)
        assertEquals(15L,resolveFetchSelection(null,Provider.TUBE,false,profiles,Provider.entries,15).perProviderTimeout)
        assertEquals(45L,resolveFetchSelection(AutomationRequest(id,provider="FREE"),Provider.TUBE,true,profiles,Provider.entries,45).perProviderTimeout)
        assertEquals(30L,resolveFetchSelection(null,Provider.TUBE,true,profiles,Provider.entries,90).perProviderTimeout)
        assertThrows(IllegalArgumentException::class.java) { resolveFetchSelection(null,Provider.TUBE,false,profiles,Provider.entries,0) }
    }
    @Test fun callbacksEncodeWithoutTruncationOrInjection() {
        val r=AutomationRequest(id,requestId="request-1",success="shortcuts://callback?token=abc",error="app://error",cancel="app://cancel")
        assertEquals("shortcuts://callback?token=abc&status=success&request_id=request-1&result=a%2Bb%26c%0A",r.callbackUrl(AutomationStatus.SUCCESS,"a+b&c\n"))
        assertEquals("app://error?status=error&request_id=request-1&error=missing",r.callbackUrl(AutomationStatus.ERROR,"missing"))
        assertEquals("app://cancel?status=cancel&request_id=request-1",r.callbackUrl(AutomationStatus.CANCEL))
        assertNull(r.callbackUrl(AutomationStatus.SUCCESS,"x".repeat(20_000)))
        assertEquals("shortcuts://callback?token=abc&status=success&request_id=request-1&transport=clipboard",r.callbackUrl(AutomationStatus.SUCCESS,clipboard=true))
        assertNull(AutomationRequest(id,success="file://local/path").callbackUrl(AutomationStatus.SUCCESS,"text"))
    }
}
