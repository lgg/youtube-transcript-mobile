package io.github.lgg.youtubetranscript
import org.junit.Assert.*
import org.junit.Test

class MetadataTest {
    @Test fun metadataTitleIsOptionalAndBounded() {
        val id = "jNQXAC9IVRw"
        assertEquals("Me at the zoo",parseVideoTitle("""{"title":"Me at the zoo"}""",id))
        assertNull(parseVideoTitle("not json",id))
        assertNull(parseVideoTitle("""{"title":123}""",id))
        assertNull(normalizedVideoTitle(id,id))
        assertEquals(500,normalizedVideoTitle("x".repeat(900),id)?.length)
    }
    @Test fun timestampPrefixRecognizesProviderFormats() {
        assertEquals(listOf("[00:00:01.200]","[01:23]","[1:02:03]"),timestampPrefix.findAll("[00:00:01.200] text\n[01:23] next\n[1:02:03] last").map { it.value }.toList())
    }
}
