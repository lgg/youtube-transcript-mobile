import Foundation
import XCTest
@testable import TranscriptCore

final class HistoryTitlesTests:XCTestCase {
    let video="abcdefghijk",other="dQw4w9WgXcQ"
    func date(_ t:Double)->Date { Date(timeIntervalSince1970:t) }
    func item(_ p:Provider,_ title:String="Original",_ time:Double=10,video:String?=nil)->Transcript {
        Transcript(video:video ?? self.video,provider:p,title:title,plain:"Captions \(p.rawValue)",timed:nil,language:nil,date:date(time))
    }
    func testTubeTitleUsesValidNestedMetadataInsteadOfPlaceholder() throws {
        let data=Data("""
        {"status":"READY","title":"\(video)","data":{"title":"Nested title","transcripts":[{"t":"hello","s":0,"e":1}]}}
        """.utf8)
        let transcript=try Contracts.parse(.tube,id:video,body:data)
        XCTAssertEqual(transcript.displayTitle,"Nested title")
    }
    func testFreshAndHistoricalAutomaticTitlesIgnoreManual() {
        let a=item(.tube)
        var archive=HistoryArchive(history:[a])
        archive.setTitle(a,value:"Custom",sharing:true,now:date(20))
        let fresh=archive.resolved(item(.free,"Renamed",30),sharing:true)
        XCTAssertEqual(fresh.title,"Renamed")
        XCTAssertEqual(fresh.displayTitle,"Custom")
        XCTAssertEqual(fresh.manualTitleEdited,date(20))
        XCTAssertEqual(archive.history.first?.title,"Original")
        let fallback=archive.resolved(item(.clean,video,40),sharing:false)
        XCTAssertEqual(fallback.displayTitle,"Original")
        XCTAssertEqual(fallback.titleNeedsLookup,true)
        XCTAssertNil(fallback.manualTitle)
        archive.insert(fresh)
        archive.insert(fallback)
        XCTAssertTrue(archive.enrich(fallback,title:"Fresh lookup"))
        XCTAssertEqual(archive.history.first{$0.id==fallback.id}?.title,"Fresh lookup")
        XCTAssertEqual(archive.history.first{$0.id==fresh.id}?.title,"Renamed")
    }
    func testExistingEntryPreservesManualEvenWhenSharingIsEnabled() {
        let a=item(.tube),b=item(.free,"Destination",20)
        var archive=HistoryArchive(history:[a,b])
        archive.setTitle(a,value:"Independent",sharing:false,now:date(30))
        let refreshed=archive.resolved(item(.free,video,40),sharing:true)
        XCTAssertNil(refreshed.manualTitle)
        XCTAssertEqual(refreshed.displayTitle,"Destination")
        let original=archive.resolved(item(.tube,"New",50),sharing:false)
        XCTAssertEqual(original.title,"New")
        XCTAssertEqual(original.displayTitle,"Independent")
        XCTAssertEqual(original.manualTitleEdited,date(30))
    }
    func testInheritanceConflictResolutionAndNoSharing() {
        var a=item(.tube,"A",100),b=item(.free,"B",20),c=item(.clean,"C",200)
        a.manualTitle="Old edit"; a.manualTitleEdited=date(10)
        b.manualTitle="New edit"; b.manualTitleEdited=date(11)
        c.manualTitle="Unknown"
        let incoming=item(.yt)
        let archive=HistoryArchive(history:[a,b,c])
        XCTAssertEqual(archive.resolved(incoming,sharing:true).manualTitle,"New edit")
        XCTAssertEqual(archive.resolved(incoming,sharing:true).manualTitleEdited,date(11))
        XCTAssertNil(archive.resolved(incoming,sharing:false).manualTitle)
        b.manualTitleEdited=date(10)
        XCTAssertEqual(HistoryArchive(history:[a,b]).resolved(incoming,sharing:true).manualTitle,"Old edit")
        a.manualTitleEdited=nil
        XCTAssertEqual(HistoryArchive(history:[a,c]).resolved(incoming,sharing:true).manualTitle,"Unknown")
        XCTAssertNil(HistoryArchive(history:[a,c]).resolved(incoming,sharing:true).manualTitleEdited)
        var tied=item(.free,"Other",100)
        tied.manualTitle="Tie"; tied.manualTitleEdited=date(10)
        a.manualTitleEdited=date(10)
        XCTAssertEqual(HistoryArchive(history:[tied,a]).resolved(incoming,sharing:true).manualTitle,"Old edit")
    }
    func testGroupTrashResetAndLegacyRoundTrip() throws {
        let a=item(.tube),b=item(.free,"Other automatic",20),c=item(.clean,video:other)
        var archive=HistoryArchive(history:[a,b,c])
        archive.moveToTrash(b.id,now:date(30))
        let before=archive
        archive.setTitle(a,value:"Shared",sharing:true,now:date(40))
        XCTAssertEqual(archive.trash[0].transcript.manualTitle,"Shared")
        XCTAssertEqual(archive.trash[0].transcript.manualTitleEdited,date(40))
        XCTAssertEqual(archive.trash[0].transcript.title,"Other automatic")
        XCTAssertEqual(archive.trash[0].deletedAt,date(30))
        XCTAssertEqual(archive.history.first{$0.id==c.id},c)
        XCTAssertEqual(try HistoryArchive.decode(JSONEncoder().encode(archive)),archive)
        archive.setTitle(a,value:" ",sharing:true,now:date(50))
        XCTAssertEqual(archive.trash[0].transcript.manualTitle,"Shared")
        archive.setTitle(a,value:nil,sharing:true)
        XCTAssertEqual(archive,before)
        archive.restore(archive.trash[0].id)
        XCTAssertEqual(archive.history.first{$0.id==b.id},b)
        let legacy=try HistoryArchive.decode(JSONEncoder().encode([a,b]))
        XCTAssertEqual(legacy.history,[a,b])
        XCTAssertNil(legacy.history[0].manualTitle)
    }
    func testStaleRefreshAndMetadataCannotUndoReset() {
        var a=item(.tube)
        a.manualTitle="Manual";a.manualTitleEdited=date(20)
        let base=HistoryArchive(history:[a])
        var reset=base;reset.setTitle(a,value:nil,sharing:true,now:date(30))
        var refreshed=base
        let newItem=refreshed.resolved(item(.tube,"Fresh",40),sharing:true)
        refreshed.insert(newItem)
        let committed=refreshed.reconciled(from:base,onto:reset)
        XCTAssertNil(committed.history[0].manualTitle)
        XCTAssertNil(committed.history[0].manualTitleEdited)
        XCTAssertEqual(committed.history[0].displayTitle,"Fresh")
        var stale=base; XCTAssertTrue(stale.enrich(a,title:"Late title"))
        XCTAssertEqual(stale.reconciled(from:base,onto:committed),committed)
    }
    func testNewProviderCommitDoesNotResurrectAnInheritedOverrideAfterReset() {
        var a=item(.tube)
        a.manualTitle="Shared";a.manualTitleEdited=date(20)
        let base=HistoryArchive(history:[a])
        var local=base,reset=base
        let pending=base.resolved(item(.free,"Fresh",40),sharing:true)
        local.insert(pending)
        reset.setTitle(a,value:nil,sharing:true,now:date(30))
        let committed=local.reconciled(from:base,onto:reset)
        XCTAssertEqual(committed.history.count,2)
        XCTAssertTrue(committed.history.allSatisfy{$0.manualTitle==nil && $0.manualTitleEdited==nil})
    }
    func testLegacyFallbackRemainsEligibleForFreshLookup() {
        let a=item(.tube,video),b=item(.free,"Historical")
        var archive=HistoryArchive(history:[a,b])
        XCTAssertTrue(archive.recoverKnownTitles())
        XCTAssertEqual(archive.history[0].displayTitle,"Historical")
        XCTAssertEqual(archive.history[0].titleNeedsLookup,true)
        XCTAssertTrue(archive.enrich(a,title:"New"))
        XCTAssertEqual(archive.history[0].displayTitle,"New")
        XCTAssertEqual(archive.history[1],b)
    }

    func testExplicitGroupOperationsReachUnseenDurableHistoryAndTrashEvenWhenSourceAlreadyBlank() throws {
        let a=item(.tube),unrelated=item(.ai,video:other)
        var b=item(.free,"B",20),c=item(.clean,"C",30)
        b.manualTitle="Old"; b.manualTitleEdited=date(15)
        c.manualTitle="Other"; c.manualTitleEdited=date(25)
        let base=HistoryArchive(history:[a])
        var durable=HistoryArchive(history:[a,b,c,unrelated])
        durable.moveToTrash(c.id,now:date(40))
        let directory=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at:directory) }
        let path=directory.appendingPathComponent("history.json")
        try HistoryFiles.write(JSONEncoder().encode(durable),to:path)
        let reset=HistoryTitleEdit(item:a,value:nil,sharing:true,now:date(50))
        let committed=try HistoryRepository.commit(path:path,changes:[HistoryChange(base:base,local:reset.applying(to:base),titleEdit:reset)],sharing:false)
        XCTAssertNil(committed.history.first{$0.id==b.id}?.manualTitle)
        XCTAssertNil(committed.trash[0].transcript.manualTitleEdited)
        XCTAssertEqual(committed.trash[0].transcript.title,"C")
        XCTAssertEqual(committed.trash[0].id,durable.trash[0].id)
        XCTAssertEqual(committed.trash[0].deletedAt,date(40))
        XCTAssertEqual(committed.history.first{$0.id==unrelated.id},unrelated)
        let edit=HistoryTitleEdit(item:a,value:"Shared",sharing:true,now:date(60))
        let edited=try HistoryRepository.commit(path:path,changes:[HistoryChange(base:base,local:edit.applying(to:base),titleEdit:edit)],sharing:false)
        XCTAssertTrue(edited.history.filter{$0.video==video}.allSatisfy{$0.manualTitle=="Shared" && $0.manualTitleEdited==date(60)})
        XCTAssertEqual(edited.trash[0].transcript.manualTitle,"Shared")
        let individual=HistoryTitleEdit(item:a,value:"Only A",sharing:false,now:date(70))
        let independent=try HistoryRepository.commit(path:path,changes:[HistoryChange(base:base,local:individual.applying(to:base),titleEdit:individual)],sharing:true)
        XCTAssertEqual(independent.history.first{$0.id==a.id}?.manualTitle,"Only A")
        XCTAssertEqual(independent.history.first{$0.id==b.id}?.manualTitle,"Shared")
        XCTAssertEqual(independent.trash,edited.trash)
        XCTAssertEqual(try HistoryRepository.read(path),independent)
    }

    func testCommitUsesCurrentPreferenceAndFreshestAutomaticFallback() {
        var a=item(.tube);a.manualTitle="Shared";a.manualTitleEdited=date(20)
        let base=HistoryArchive(history:[a])
        let raw=item(.free,video,40)
        var local=base,newer=base
        local.insert(base.resolved(raw,sharing:true))
        var fresh=item(.tube,"New automatic",30);fresh.manualTitle=a.manualTitle;fresh.manualTitleEdited=a.manualTitleEdited
        newer.insert(fresh)
        let committed=HistoryChange(base:base,local:local).applying(to:newer,sharing:false)
        XCTAssertNil(committed.history.first{$0.id==raw.id}?.manualTitle)
        XCTAssertEqual(committed.history.first{$0.id==raw.id}?.title,"New automatic")
        var localOff=base;localOff.insert(base.resolved(raw,sharing:false))
        let enabled=HistoryChange(base:base,local:localOff).applying(to:base,sharing:true)
        XCTAssertEqual(enabled.history.first{$0.id==raw.id}?.manualTitle,"Shared")
    }

    func testLateFreshMetadataFollowsSameRetrievalThroughTrashAndRestore() {
        var a=item(.tube,video);a.titleNeedsLookup=true
        let base=HistoryArchive(history:[a])
        var moved=base;moved.moveToTrash(a.id,now:date(30))
        var fresh=a;fresh.title="Fresh";fresh.titleNeedsLookup=nil
        let updated=HistoryChange(base:base,local:HistoryArchive(history:[fresh])).applying(to:moved,sharing:true)
        XCTAssertEqual(updated.trash[0].transcript,fresh)
        XCTAssertEqual(updated.trash[0].deletedAt,moved.trash[0].deletedAt)
        var updatedTrash=moved;updatedTrash.trash[0].transcript=fresh
        var restored=moved;restored.restore(moved.trash[0].id)
        XCTAssertEqual(HistoryChange(base:moved,local:updatedTrash).applying(to:restored,sharing:true).history,[fresh])
        var removed=moved;removed.trash.removeAll()
        XCTAssertEqual(HistoryChange(base:moved,local:restored).applying(to:removed,sharing:true),removed)
        var fallback=base;fallback.history[0].title="Old fallback"
        let durable=HistoryArchive(history:[fresh])
        XCTAssertEqual(HistoryChange(base:base,local:fallback).applying(to:durable,sharing:true),durable)
    }

    func testQueuedGroupEditThenRetrievalWithSharingOffDoesNotRenameNewProvider() {
        let a=item(.tube)
        let base=HistoryArchive(history:[a])
        let edit=HistoryTitleEdit(item:a,value:"Shared",sharing:true,now:date(20))
        let edited=edit.applying(to:base)
        let b=edited.resolved(item(.free,"B",30),sharing:false)
        var local=edited;local.insert(b)
        let changes=[HistoryChange(base:base,local:edited,titleEdit:edit),HistoryChange(base:edited,local:local)]
        let committed=changes.reduce(base){$1.applying(to:$0,sharing:false)}
        XCTAssertEqual(committed.history.first{$0.id==a.id}?.manualTitle,"Shared")
        XCTAssertNil(committed.history.first{$0.id==b.id}?.manualTitle)
    }
}
