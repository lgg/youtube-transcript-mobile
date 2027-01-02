package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test

class CopyFeedbackTest {
    @Test fun previousTimerCannotClearASecondTapOrDifferentRow() {
        val first=CopyFeedback<String>().record("row1",true)
        val repeated=first.record("row1",true)
        assertEquals("row1",repeated.expire(first.generation).target)
        val other=repeated.record("row2",true)
        assertEquals("row2",other.expire(repeated.generation).target)
        assertNull(other.expire(other.generation).target)
    }

    @Test fun failedCopyInvalidatesEarlierSuccessEvenOnSameTarget() {
        val first=CopyFeedback<String>().record("row",true)
        val failed=first.record("row",false)
        assertNull(failed.target)
        assertNull(failed.expire(first.generation).target)
        val next=failed.record("row",true)
        assertEquals("row",next.expire(first.generation).target)
    }

    @Test fun titleUpdatesDoNotResetFeedbackButChangedPayloadFormatOrResultDoes() {
        val t=Transcript("dQw4w9WgXcQ",Provider.FREE,"old","full text","[00:00] full text",created=1)
        val key=t.copyTarget(false,t.plain)
        assertEquals(key,t.copy(title="new",language="en").copyTarget(false,t.plain))
        val named=t.copy(manualTitle="Custom",manualTitleEdited=10)
        assertEquals(key,named.copyTarget(false,named.plain))
        assertEquals(key,named.copy(manualTitle=null,manualTitleEdited=null).copyTarget(false,named.plain))
        assertNotEquals(key,t.copyTarget(true,t.timed))
        assertNotEquals(key,t.copy(created=2).copyTarget(false,t.plain))
        assertNotEquals(key,t.copyTarget(false,"different text"))
        assertNotEquals(key,t.copy(provider=Provider.TUBE).copyTarget(false,t.plain))
    }

    @Test fun verifiesCompleteUnicodePayloadAndRepeatedSameText() {
        var board:String?=null
        val text="Язык 🎵\n"+ "x".repeat(90_000)
        repeat(2) { assertTrue(writeVerifiedClipboard(text,{ board=it },{ board })) }
        assertEquals(text,board)
        assertTrue(writeVerifiedClipboard("x".repeat(400_000),{board=it},{board}))
    }

    @Test fun silentDeniedTruncatedAndFailedClipboardWritesNeverReportSuccess() {
        assertFalse(writeVerifiedClipboard("new",{},{"old"}))
        assertFalse(writeVerifiedClipboard("new",{}, {null}))
        assertFalse(writeVerifiedClipboard("new",{},throwingRead()))
        assertFalse(writeVerifiedClipboard("new",{throw SecurityException()},{"new"}))
        var wrote=false
        assertFalse(writeVerifiedClipboard("x".repeat(400_001),{wrote=true},{null}))
        assertFalse(writeVerifiedClipboard("",{wrote=true},{null}))
        assertFalse(wrote)
    }

    private fun throwingRead(): () -> String? = { throw SecurityException() }

    @Test fun automaticConfirmationRemainsOnlyForVerifiedLegacyAutomaticCopies() {
        for(sdk in listOf(29,32,33,36)) {
            assertFalse(showAutomaticCopyConfirmation(false,sdk,true))
            assertFalse(showAutomaticCopyConfirmation(true,sdk,false))
            assertEquals(sdk<33,showAutomaticCopyConfirmation(true,sdk,true))
        }
    }
}
