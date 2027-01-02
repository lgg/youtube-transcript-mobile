package io.github.lgg.youtubetranscript

import org.junit.Assert.*
import org.junit.Test

class HistoryTitlesTest {
    private val video="abcdefghijk"
    private val other="dQw4w9WgXcQ"
    private fun item(provider:Provider, title:String="Original", created:Long=10, id:String=video)=
        Transcript(id,provider,title,"captions ${provider.name}",null,created)

    @Test fun codecPreservesLegacyAndSeparateTitleFields() {
        val source=item(Provider.TUBE)
        val legacy=encodeHistoryItem(source).apply { remove("manualTitle"); remove("manualTitleEdited"); remove("titleNeedsLookup") }
        val decode:(org.json.JSONObject)->Transcript={decodeHistoryItem(it) { name -> Provider.entries.firstOrNull { p -> p.name==name } }}
        assertEquals(source,decode(legacy))
        val changed=source.copy(manualTitle="Custom",manualTitleEdited=42,titleNeedsLookup=true)
        assertEquals(changed,decode(encodeHistoryItem(changed)))
        assertEquals(source,decode(encodeHistoryItem(source)))
    }

    @Test fun freshTitlePrecedesHistoricalAndManualDoesNotBecomeAutomatic() {
        val source=item(Provider.TUBE)
        val edited=HistoryArchive(listOf(source)).editTitle(source,"Manual",true,20)
        val fresh=edited.retrieved(item(Provider.FREE,"Renamed",30),true)
        assertEquals("Renamed",fresh.title)
        assertEquals("Manual",fresh.displayTitle)
        assertEquals(20L,fresh.manualTitleEdited)
        assertEquals("Original",edited.history.single().title)
        val fallback=edited.retrieved(item(Provider.CLEAN,video,40),false)
        assertEquals("Original",fallback.displayTitle)
        assertTrue(fallback.titleNeedsLookup)
        assertNull(fallback.manualTitle)
    }

    @Test fun existingDestinationKeepsItsOwnManualStateAndAutomaticFallback() {
        val a=item(Provider.TUBE,"Old",10)
        val b=item(Provider.FREE,"Destination",20)
        val archive=HistoryArchive(listOf(a,b)).editTitle(a,"Custom",false,30)
        val refreshed=archive.retrieved(item(Provider.FREE,"",40),true)
        assertEquals("Destination",refreshed.displayTitle)
        assertNull(refreshed.manualTitle)
        val sameProvider=archive.retrieved(item(Provider.TUBE,"Fresh",50),false)
        assertEquals("Fresh",sameProvider.title)
        assertEquals("Custom",sameProvider.displayTitle)
        assertEquals(30L,sameProvider.manualTitleEdited)
    }

    @Test fun inheritanceUsesExplicitEditTimeThenRetrievalAndProvider() {
        val a=item(Provider.TUBE,created=100).copy(manualTitle="Older edit",manualTitleEdited=10)
        val b=item(Provider.FREE,created=20).copy(manualTitle="Newer edit",manualTitleEdited=11)
        val c=item(Provider.AI,created=200).copy(manualTitle="Unknown")
        val archive=HistoryArchive(listOf(c,a,b))
        val newEntry=item(Provider.CLEAN)
        assertEquals("Newer edit",archive.retrieved(newEntry,true).manualTitle)
        assertEquals(11L,archive.retrieved(newEntry,true).manualTitleEdited)
        assertNull(archive.retrieved(newEntry,false).manualTitle)
        assertEquals("Older edit",HistoryArchive(listOf(a,b.copy(manualTitleEdited=10))).retrieved(newEntry,true).manualTitle)
        assertEquals("Unknown",HistoryArchive(listOf(c,a.copy(manualTitleEdited=null))).retrieved(newEntry,true).manualTitle)
        val tied=b.copy(created=a.created,manualTitleEdited=a.manualTitleEdited)
        assertEquals("Older edit",HistoryArchive(listOf(tied,a)).retrieved(newEntry,true).manualTitle)
    }

    @Test fun groupEditsAndResetIncludeTrashWithoutChangingDeletionOrOtherVideos() {
        val a=item(Provider.TUBE)
        val b=item(Provider.FREE,"Other automatic",20)
        val c=item(Provider.CLEAN,id=other)
        val archived=HistoryArchive(listOf(a,b,c)).moveToTrash(b,30)
        val edited=archived.editTitle(a,"Shared",true,40)
        assertEquals(b.copy(manualTitle="Shared",manualTitleEdited=40),edited.trash.single().transcript)
        assertEquals(30L,edited.trash.single().deletedAt)
        assertEquals(archived.trash.single().id,edited.trash.single().id)
        assertEquals(c,edited.history.first{it.id==other})
        val reset=edited.editTitle(a,null,true,50)
        assertEquals(archived,reset)
        val restored=reset.restore(reset.trash.single().id)
        assertEquals(b,restored.history.first{it.provider==Provider.FREE})
        assertEquals(archived.trash,archived.editTitle(a,"Independent",false,60).trash)
        assertEquals(edited,edited.editTitle(a,"  ",true,60))
    }

    @Test fun staleRefreshAndMetadataCannotUndoGroupResetOrReplaceNewerCaptions() {
        val a=item(Provider.TUBE).copy(manualTitle="Manual",manualTitleEdited=20)
        val base=HistoryArchive(listOf(a))
        val reset=base.editTitle(a,null,true,30)
        val refreshed=base.copy(history=listOf(a.copy(title="Fresh",plain="new captions",created=40)))
        val committed=reconcileHistoryArchive(base,refreshed,reset)
        val latest=committed.history.single()
        assertNull(latest.manualTitle)
        assertNull(latest.manualTitleEdited)
        assertEquals("Fresh",latest.displayTitle)
        val stale=base.copy(history=listOf(a.copy(title="Late title")))
        assertEquals(committed,reconcileHistoryArchive(base,stale,committed))
    }

    @Test fun newProviderCommitDoesNotResurrectAnInheritedOverrideAfterReset() {
        val a=item(Provider.TUBE).copy(manualTitle="Shared",manualTitleEdited=20)
        val base=HistoryArchive(listOf(a))
        val pending=base.retrieved(item(Provider.FREE,created=40),true)
        val local=base.copy(history=listOf(pending,a))
        val reset=base.editTitle(a,null,true,30)
        val committed=reconcileHistoryArchive(base,local,reset,true)
        assertTrue(committed.history.all { it.manualTitle==null && it.manualTitleEdited==null })
        assertEquals(2,committed.history.size)
    }

    @Test fun staleRestoreUsesUpdatedTrashTitle() {
        val a=item(Provider.TUBE)
        val b=item(Provider.FREE).copy(manualTitle="Before",manualTitleEdited=15)
        val base=HistoryArchive(listOf(a,b)).moveToTrash(b,30)
        val reset=base.editTitle(a,null,true,40)
        val restored=reconcileHistoryArchive(base,base.restore(base.trash.single().id),reset)
        assertNull(restored.history.first{it.provider==Provider.FREE}.manualTitle)
        assertTrue(restored.trash.isEmpty())
    }
}
