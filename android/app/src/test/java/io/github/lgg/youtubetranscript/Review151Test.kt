package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test

class Review151Test {
    private val first="dQw4w9WgXcQ"
    private val second="abcdefghijk"
    private fun item(id: String, created: Long)=Transcript(id,Provider.FREE,id,"captions",null,created)

    @Test fun overlappingWindowSnapshotsKeepBothResultsInEitherOrder() {
        val a=item(first,1).copy(title="First")
        val b=item(second,2).copy(title="Second")
        val empty=HistoryArchive()
        for ((one,two) in listOf(a to b,b to a)) {
            val firstWrite=reconcileHistoryArchive(empty,HistoryArchive(listOf(one)),empty)
            val secondWrite=reconcileHistoryArchive(empty,HistoryArchive(listOf(two)),firstWrite)
            assertEquals(listOf(b,a),secondWrite.history)
            assertEquals(secondWrite,reconcileHistoryArchive(firstWrite,firstWrite,secondWrite))
        }
    }
    @Test fun staleWindowCannotResurrectDeletedOrReplaceNewerResult() {
        // A historical fallback is still eligible for delayed fresh metadata (#54).
        val a=item(first,1).copy(title="First",titleNeedsLookup=true,manualTitle="Custom",manualTitleEdited=3)
        val b=item(second,2).copy(title="Second")
        val base=HistoryArchive(listOf(a))
        val trashed=base.moveToTrash(a,5)
        val fresh=a.copy(title="Title",titleNeedsLookup=false)
        val enriched=base.copy(history=listOf(fresh))
        // Same retrieval in Trash gets only its fresh automatic title; it must
        // stay deleted, retaining the deletion ID/time, manual title and captions.
        val expectedTrash=trashed.copy(trash=listOf(trashed.trash.single().copy(transcript=fresh)))
        assertEquals(expectedTrash,reconcileHistoryArchive(base,enriched,trashed))

        // A permanently deleted row is not resurrected by the same late response.
        val removed=trashed.copy(trash=emptyList())
        assertEquals(removed,reconcileHistoryArchive(base,enriched,removed))

        // Neither late enrichment nor a stale deletion replaces a newer retrieval.
        val newest=a.copy(created=10,plain="new captions",title="Newest",titleNeedsLookup=false)
        val durable=HistoryArchive(listOf(newest,b))
        assertEquals(durable,reconcileHistoryArchive(base,enriched,durable))
        val result=reconcileHistoryArchive(base,trashed,durable)
        assertEquals(listOf(newest,b),result.history)
        assertEquals(trashed.trash,result.trash)
    }
    @Test fun independentTrashMutationsAndRestoreArePreserved() {
        val a=item(first,1).copy(title="First")
        val b=item(second,2).copy(title="Second")
        val base=HistoryArchive(listOf(a,b))
        val ta=base.moveToTrash(a,3)
        val tb=base.moveToTrash(b,4)
        val combined=reconcileHistoryArchive(base,tb,ta)
        assertTrue(combined.history.isEmpty())
        assertEquals(setOf(a,b),combined.trash.map { it.transcript }.toSet())
        val restored=reconcileHistoryArchive(ta,ta.restore(ta.trash.single().id),combined)
        assertEquals(listOf(a),restored.history)
        assertEquals(listOf(b),restored.trash.map { it.transcript })
    }
    @Test fun clipboardRevisionAndNewVideoReplaceCurrentInput() {
        val observation=ClipboardObservation()
        assertNull(observation.observe(ClipRevision(1,first),Video.url(first)))
        assertNull(observation.observe(ClipRevision(1,first),""))
        assertEquals(second,observation.observe(ClipRevision(2,second),Video.url(first)))
        observation.suppress(ClipRevision(3,first))
        assertNull(observation.observe(ClipRevision(3,first),""))
        assertEquals(first,observation.observe(ClipRevision(4,first),Video.url(second)))
        assertNull(observation.observe(ClipRevision(5,null),Video.url(first)))
    }
    @Test fun expirationIsIndividualAndRelativeToDeletionNotCreation() {
        val day=86_400_000L
        val now=100*day
        val a=item(first,0)
        val b=item(second,0)
        val archive=HistoryArchive(listOf(a,b)).moveToTrash(a,now-30*day).moveToTrash(b,now-day)
        assertTrue(archive.history.isEmpty())
        assertEquals(2,archive.expire(0,now).trash.size)
        val expired=archive.expire(30,now)
        assertEquals(listOf(b),expired.trash.map { it.transcript })
        assertEquals(1,expired.expire(30,now+29*day-1).trash.size)
        assertTrue(expired.expire(30,now+29*day).trash.isEmpty())
    }
    @Test fun restoreDoesNotReplaceNewerTranscriptAndMoveAllIsRecoverable() {
        val a=item(first,1).copy(title="First")
        val b=item(second,2).copy(title="Second")
        val archived=HistoryArchive(listOf(a,b)).moveToTrash(a,10)
        val newer=a.copy(plain="new",created=20)
        val recovered=archived.copy(history=listOf(newer,b)).restore(archived.trash.single().id)
        assertEquals(listOf(newer,b),recovered.history)
        assertTrue(recovered.trash.isEmpty())
        val deleted=recovered.moveToTrash(null,100)
        assertEquals(2,deleted.trash.size)
        assertTrue(deleted.history.isEmpty())
        assertEquals(newer,deleted.restore(deleted.trash.first().id).history.single())
    }
}
