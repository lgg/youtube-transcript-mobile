package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test

class NavigationPreferencesTest {
    @Test fun defaultsAndHiddenBarRestore() {
        val initial=NavigationPreferences()
        assertEquals(defaultNavigationOrder,initial.tabs)
        val changed=initial.move("settings",0).toggle("guide",false).copy(showLabels=false)
        val hidden=changed.copy(showBar=false)
        assertTrue(hidden.tabs.isEmpty())
        assertEquals(changed,NavigationPreferences.decode(hidden.encode()).copy(showBar=true))
    }
    @Test fun everySubsetRetainsTwoTabs() {
        for(mask in 0 until 16) {
            var prefs=NavigationPreferences()
            defaultNavigationOrder.forEachIndexed { index,route -> prefs=prefs.toggle(route,mask and (1 shl index)!=0) }
            assertTrue(prefs.tabs.size>=2)
            assertEquals(prefs,NavigationPreferences.decode(prefs.encode()))
        }
    }
    @Test fun allAllowedLayoutsHaveCoreFallbacks() {
        for(mask in 0 until 16) {
            val visible=defaultNavigationOrder.filterIndexed {index,_ -> mask and (1 shl index)!=0}.toSet()
            if(visible.size<2) continue
            for(showBar in listOf(false,true)) {
                val prefs=NavigationPreferences(visible=visible,showBar=showBar)
                assertTrue("history" in prefs.tabs || "history" in prefs.headerRoutes("main"))
                assertTrue("settings" in prefs.tabs || "settings" in prefs.headerRoutes("main"))
                for(route in defaultNavigationOrder.filter {it!="main"}) {
                    assertTrue("main" in prefs.tabs || "main" in prefs.headerRoutes(route))
                }
            }
        }
    }
    @Test fun invalidPersistenceRecovers() {
        assertEquals(NavigationPreferences(),NavigationPreferences.decode("broken"))
        assertEquals(4,NavigationPreferences.decode("unknown|main|true|true").tabs.size)
    }
    @Test fun manualDraftNotOverwrittenAndRevisionDeduplicates() {
        val observation=ClipboardObservation()
        val clip=ClipRevision(42,"dQw4w9WgXcQ")
        assertNull(observation.observe(clip,"https://youtu.be/other",true))
        assertNull(observation.observe(clip,""))
        assertEquals(clip.video,observation.observe(clip.copy(timestamp=43),""))
    }
}
