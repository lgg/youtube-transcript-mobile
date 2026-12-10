package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test

class TranscriptPagesTest {
    @Test fun allTextIsRetained() {
        val text = ("A long line\n" + "Привет 🌙\n").repeat(3000)
        val pages = transcriptPages(text)
        assertTrue(pages.size > 1)
        assertTrue(pages.all { it.length <= PREVIEW_PAGE_SIZE })
        assertEquals(text,pages.joinToString(""))
    }

    @Test fun surrogatePairsAreNotSplit() {
        val text = "a🌙bc🌙def"
        val pages = transcriptPages(text,2)
        assertEquals(text,pages.joinToString(""))
        assertTrue(pages.none { it.first().isLowSurrogate() || it.last().isHighSurrogate() })
    }

    @Test fun emptyAndShortText() {
        assertEquals(listOf(""),transcriptPages(""))
        assertEquals(listOf("hello"),transcriptPages("hello"))
    }

    @Test fun keyValidation() {
        assertTrue(validApiKey("a-B_123"))
        assertFalse(validApiKey(""))
        assertFalse(validApiKey("a b"))
        assertFalse(validApiKey("a\u007f"))
        assertFalse(validApiKey("a".repeat(4097)))
    }
}
