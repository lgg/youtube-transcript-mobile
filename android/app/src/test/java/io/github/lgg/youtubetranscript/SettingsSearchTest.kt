package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class SettingsSearchTest {
    @Test fun onlyEligibleLocalesAndActiveOverride() {
        assertEquals(listOf("ru","en"),eligibleSettingsLocales(listOf("en","ru","fr"),listOf(Locale.US,Locale.KOREAN),Locale("ru","RU")))
        assertEquals(listOf("fr","en"),eligibleSettingsLocales(listOf("en","ru","fr"),listOf(Locale.US,Locale.KOREAN),Locale.FRANCE))
    }
    @Test fun searchMixedScriptAndTypos() {
        val docs=listOf(SearchDocument("paste",2,listOf("Clipboard","Буфер обмена")),SearchDocument("history",0,listOf("History","История")))
        assertEquals(listOf("paste"),rankSettings("CLIP",0,docs))
        assertEquals(listOf("paste"),rankSettings("clipbord буфер",0,docs))
        assertEquals(listOf("history"),rankSettings("история",2,docs))
        assertTrue(rankSettings("unrelated",0,docs).isEmpty())
    }
    @Test fun unsupportedLocalesAndScriptVariantsDoNotExpandIndex() {
        val supported=listOf("en","ru","zh-Hans","zh-Hant")+List(130){"qaa-x-test"+it}
        val resolved=eligibleSettingsLocales(supported,listOf(Locale.forLanguageTag("zh-Hant-HK"),Locale.KOREAN,Locale.US),Locale("ru"))
        assertEquals(listOf("ru","zh-Hant","en"),resolved)
        assertEquals(listOf("en"),eligibleSettingsLocales(supported,listOf(Locale.KOREAN),Locale.KOREAN))
    }
    @Test fun selectedTabWinsEquivalentMatch() {
        val docs=listOf(SearchDocument("a",0,listOf("Name")),SearchDocument("b",1,listOf("Name")))
        assertEquals(listOf("b","a"),rankSettings("name",1,docs))
    }
}
