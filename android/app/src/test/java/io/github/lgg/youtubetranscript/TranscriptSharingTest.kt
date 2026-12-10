package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test

class TranscriptSharingTest {
    private val id = "dQw4w9WgXcQ"
    @Test fun safeFileNames() {
        assertEquals("YouTube-$id.txt",transcriptFileName(id,false))
        assertEquals("YouTube-$id-timed.txt",transcriptFileName(id,true))
        assertThrows(IllegalArgumentException::class.java) { transcriptFileName("../unsafe",false) }
    }
    @Test fun historySearchMatchesTitleTextAndProvider() {
        val first = Transcript(id,Provider.AI,"Music","A short transcript",null)
        val second = Transcript("abcdefghijk",Provider.TUBE,"Новости","Привет мир",null)
        val items = listOf(first,second)
        assertEquals(items,filterHistory(items," "))
        assertEquals(listOf(first),filterHistory(items," MUSIC "))
        assertEquals(listOf(second),filterHistory(items,"ПРИВЕТ"))
        assertEquals(listOf(first),filterHistory(items,"youtube transcript ai"))
        assertEquals(listOf(second),filterHistory(items,"abcdefghijk"))
        assertTrue(filterHistory(items,"missing").isEmpty())
    }
}
