package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test

class BrandingTest {
    @Test fun titleNormalization() {
        assertEquals(DEFAULT_TITLE,cleanTitle(" \n\t "))
        assertEquals("Custom name",cleanTitle("  Custom name  "))
        assertEquals("AB",cleanTitle("A\u202EB"))
        assertEquals(MAX_TITLE_LENGTH,cleanTitle("x".repeat(90)).length)
        assertFalse(cleanTitle("x".repeat(47)+"😀").last().isHighSurrogate())
    }
}
