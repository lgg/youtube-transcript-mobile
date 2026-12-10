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
    }
}
