package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test

class TimingAvailabilityTest {
    private val video="dQw4w9WgXcQ"
    @Test fun resultDataNotProviderMetadataControlsAvailability() {
        val result=Transcript(video,Provider.COPYARCHIVE,"Title","Hello","[00:00:00.000] Hello")
        assertNotNull(result.usableTimedText())
        assertNull(result.copy(timed="Hello").usableTimedText())
        assertNull(result.copy(timed="").usableTimedText())
        assertNull(result.copy(timed=null).usableTimedText())
    }
    @Test fun customTextOnlyRecognizesCompleteRealTimestamps() {
        assertEquals("Hello\nWorld" to "[00:01] Hello\n[00:02] World",splitTimestampedText("[00:01] Hello\n[00:02] World"))
        assertNull(splitTimestampedText("[00:01] Hello\nWorld"))
        assertNull(splitTimestampedText("[00:99] Hello"))
        assertNull(splitTimestampedText("[00:02] Hello\n[00:01] World"))
    }
}
