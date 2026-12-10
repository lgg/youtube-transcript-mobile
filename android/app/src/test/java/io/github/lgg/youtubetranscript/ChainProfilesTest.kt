package io.github.lgg.youtubetranscript

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ChainProfilesTest {
    @Test fun persistenceKeepsProfileOrderDisabledEntriesAndTimeout() {
        val a=ChainProfile("a","Work",listOf(ChainEntry(Provider.FREE),ChainEntry(Provider.TUBE,false)),15)
        val b=ChainProfile("b","Other",listOf(ChainEntry(Provider.DATATOLL),ChainEntry(Provider.FREE)),45)
        val config=ChainProfiles("b",listOf(a,b))
        assertEquals(config,decodeChainProfiles(encodeChainProfiles(config)))
        assertEquals(listOf(Provider.FREE),a.enabledProviders)
        assertEquals(a,config.select("a").active)
        assertEquals(a,config.remove("b").active)
        assertEquals(config,config.select("unknown"))
    }
    @Test fun providerPriorityIsCompleteAndStable() {
        assertEquals(listOf(Provider.FREE,Provider.CLEAN,Provider.TUBE,Provider.CO,Provider.NOTE,
            Provider.YOUTU,Provider.TRANSCRIBE,Provider.TRANSCRIPTION,Provider.SCRIBECUE,Provider.YTTOOLS),defaultChainProviders)
        assertEquals(Provider.entries.size,orderedProviders.size)
        assertEquals(Provider.entries.toSet(),orderedProviders.toSet())
        assertEquals(16,orderedProviders.takeWhile { !it.requiresKey }.size)
        assertEquals(listOf(Provider.AI,Provider.YT),orderedProviders.takeLast(2))
        assertEquals(defaultChainProviders,defaultChainProfiles(emptyList(),30).active.enabledProviders)
        assertEquals(defaultChainProviders.size,MAX_CHAIN_ENTRIES)
    }
    @Test fun recommendedSelectionPreservesExistingProfilesAndDoesNotDuplicate() {
        val old=defaultChainProfiles(listOf(Provider.TUBE,Provider.FREE,Provider.TRANSCRIBE,Provider.TRANSCRIPTION),45)
        val custom=ChainProfile("custom","Recommended",listOf(ChainEntry(Provider.CLEAN,false),ChainEntry(Provider.TUBE)),15)
        val saved=ChainProfiles(custom.id,old.items+custom)
        val restored=decodeChainProfiles(encodeChainProfiles(saved))!!
        assertEquals(saved,restored)
        val updated=restored.withRecommendedProfile("Recommended","new")
        assertEquals(saved.items,updated.items.dropLast(1))
        assertEquals("new",updated.activeId)
        assertEquals("Recommended (2)",updated.active.name)
        assertEquals(defaultChainProviders,updated.active.enabledProviders)
        assertEquals(30,updated.active.timeoutSeconds)
        assertEquals(updated,updated.withRecommendedProfile("Recommended","other"))
        assertEquals(updated,decodeChainProfiles(encodeChainProfiles(updated)))
        assertEquals(updated,updated.select("custom").withRecommendedProfile("Recommended","other"))
    }
    @Test fun matchingActiveProfileKeepsItsOwnTimeout() {
        val first=ChainProfile("first","First",defaultChainProviders.map { ChainEntry(it) },15)
        val second=first.copy(id="second",name="Second",timeoutSeconds=90)
        val config=ChainProfiles(second.id,listOf(first,second))
        assertEquals(second,config.recommendedProfile())
        assertEquals(config,config.withRecommendedProfile("Recommended","new"))
    }
    @Test fun recommendedAtProfileLimitDoesNotOverwrite() {
        val profiles=(1..MAX_CHAIN_PROFILES).map { ChainProfile("p$it","P$it",listOf(ChainEntry(Provider.TUBE))) }
        val full=ChainProfiles(profiles.first().id,profiles)
        assertEquals(full,full.withRecommendedProfile("Recommended","new"))
        val recommended=profiles.last().copy(entries=defaultChainProviders.map { ChainEntry(it) })
        val withExisting=full.replace(recommended)
        assertEquals(recommended,withExisting.withRecommendedProfile("Recommended","new").active)
    }
    @Test fun invalidSettingsAreRejected() {
        val default=defaultChainProfiles(emptyList(),999)
        assertTrue(default.isValid())
        assertEquals(30,default.active.timeoutSeconds)
        assertEquals(default,default.remove(default.activeId))
        val bad=default.active.copy(entries=listOf(ChainEntry(Provider.FREE,false)))
        assertFalse(default.replace(bad).isValid())
        assertFalse(default.replace(bad.copy(entries=listOf(ChainEntry(Provider.FREE),ChainEntry(Provider.FREE)))).isValid())
        assertNull(decodeChainProfiles("broken"))
        assertNull(decodeChainProfiles("""{"profiles":[]}"""))
    }
    @Test fun unknownProviderDoesNotDestroyOtherEntries() {
        val root=JSONObject(encodeChainProfiles(defaultChainProfiles(listOf(Provider.FREE,Provider.TUBE),30)))
        val entries=root.getJSONArray("profiles").getJSONObject(0).getJSONArray("entries")
        entries.getJSONObject(0).put("provider","REMOVED")
        val decoded=decodeChainProfiles(root.toString())
        assertEquals(listOf(Provider.TUBE),decoded?.active?.enabledProviders)
    }
    @Test fun boundedNameDoesNotSplitSurrogate() {
        assertEquals("a".repeat(59),cleanChainName("a".repeat(59)+"😀"))
        assertEquals("abc",cleanChainName("  a\nbc  "))
        val boundary=cleanChainName("a".repeat(59)+" remaining")
        assertEquals("a".repeat(59),boundary)
        assertEquals(boundary,cleanChainName(boundary))
        val profile=ChainProfile("boundary",boundary,listOf(ChainEntry(Provider.FREE)))
        assertTrue(profile.isValid())
        val config=ChainProfiles(profile.id,listOf(profile))
        assertEquals(config,decodeChainProfiles(encodeChainProfiles(config)))
    }
}
