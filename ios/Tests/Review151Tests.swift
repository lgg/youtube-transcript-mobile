import XCTest
@testable import TranscriptCore
import Foundation

final class Review151Tests: XCTestCase {
    let a="dQw4w9WgXcQ"
    let b="abcdefghijk"
    func item(_ video: String, date: Date) -> Transcript {
        Transcript(video:video,provider:.free,title:video,plain:"Transcript \(video)",timed:nil,language:nil,date:date)
    }
    func testClipboardRevisionAndReplacement() {
        var observation=ClipboardObservation()
        XCTAssertFalse(observation.begin(change:1,enabled:false))
        XCTAssertTrue(observation.begin(change:1,enabled:true))
        XCTAssertFalse(observation.begin(change:1,enabled:true))
        XCTAssertNil(ClipboardObservation.newVideo(in:Video.url(a),replacing:"https://youtu.be/\(a)"))
        XCTAssertNil(ClipboardObservation.newVideo(in:"not a YouTube URL",replacing:Video.url(a)))
        XCTAssertEqual(ClipboardObservation.newVideo(in:Video.url(b),replacing:Video.url(a)),b)
        observation.suppress(change:2)
        XCTAssertFalse(observation.begin(change:2,enabled:true))
        XCTAssertTrue(observation.begin(change:3,enabled:true))
    }

    func testMigrateHistoryAndTrashRoundtrip() throws {
        let start=Date(timeIntervalSince1970:1_000_000)
        let first=item(a,date:start)
        let second=item(b,date:start.addingTimeInterval(10))
        var archive=try HistoryArchive.decode(JSONEncoder().encode([second,first]))
        XCTAssertEqual(archive.history,[second,first])
        XCTAssertTrue(archive.trash.isEmpty)
        archive.moveToTrash(first.id,now:start)
        XCTAssertEqual(archive.history,[second])
        XCTAssertEqual(archive.trash.first?.transcript,first)
        archive=try HistoryArchive.decode(JSONEncoder().encode(archive))
        let deleted=try XCTUnwrap(archive.trash.first?.id)
        archive.restore(deleted)
        XCTAssertEqual(archive.history,[second,first])
        XCTAssertTrue(archive.trash.isEmpty)
        XCTAssertThrowsError(try HistoryArchive.decode(Data("{broken".utf8)))
        archive.moveAllToTrash(now:start)
        XCTAssertTrue(archive.history.isEmpty)
        XCTAssertEqual(archive.trash.count,2)
        archive.deletePermanently(try XCTUnwrap(archive.trash.first?.id))
        XCTAssertEqual(archive.trash.count,1)
    }

    func testRetentionIsMeasuredFromEachDeletionNotCreation() throws {
        let day: TimeInterval=86400
        let now=Date(timeIntervalSince1970:10_000_000)
        let first=item(a,date:now.addingTimeInterval(-100*day))
        let second=item(b,date:now.addingTimeInterval(-100*day))
        var archive=HistoryArchive(history:[first,second])
        archive.moveToTrash(first.id,now:now.addingTimeInterval(-30*day))
        archive.moveToTrash(second.id,now:now.addingTimeInterval(-day))
        XCTAssertFalse(archive.expire(retention:.never,now:now))
        XCTAssertEqual(archive.trash.count,2)
        XCTAssertTrue(archive.expire(retention:.thirty,now:now))
        XCTAssertEqual(archive.trash.map{$0.transcript},[second])
        XCTAssertFalse(archive.expire(retention:.thirty,now:now.addingTimeInterval(29*day-1)))
        XCTAssertTrue(archive.expire(retention:.thirty,now:now.addingTimeInterval(29*day)))
        XCTAssertTrue(archive.trash.isEmpty)
    }

    func testRestoreDoesNotOverwriteNewerTranscript() throws {
        let now=Date()
        let old=item(a,date:now.addingTimeInterval(-100))
        let fresh=item(a,date:now)
        var archive=HistoryArchive(history:[old])
        archive.moveToTrash(old.id,now:now)
        archive.insert(fresh)
        archive.restore(try XCTUnwrap(archive.trash.first?.id))
        XCTAssertEqual(archive.history,[fresh])
        XCTAssertTrue(archive.trash.isEmpty)
    }

    func testStaleWindowCannotResurrectDeletedOrReplaceNewerResult() {
        let start=Date(timeIntervalSince1970:1_000_000)
        var old=item(a,date:start)
        old.title="Historical";old.titleNeedsLookup=true
        old.manualTitle="Custom";old.manualTitleEdited=start
        let unrelated=item(b,date:start.addingTimeInterval(1))
        let base=HistoryArchive(history:[old])
        var trashed=base
        trashed.moveToTrash(old.id,now:start.addingTimeInterval(5))
        var fresh=old;fresh.title="Fresh";fresh.titleNeedsLookup=nil
        let enriched=HistoryArchive(history:[fresh])
        var expected=trashed;expected.trash[0].transcript=fresh
        XCTAssertEqual(enriched.reconciled(from:base,onto:trashed),expected)
        var removed=trashed;removed.trash.removeAll()
        XCTAssertEqual(enriched.reconciled(from:base,onto:removed),removed)
        var newest=Transcript(video:a,provider:old.provider,title:"Newest",plain:"new captions",timed:nil,language:nil,date:start.addingTimeInterval(10))
        newest.manualTitle=old.manualTitle;newest.manualTitleEdited=old.manualTitleEdited
        let durable=HistoryArchive(history:[newest,unrelated])
        XCTAssertEqual(enriched.reconciled(from:base,onto:durable),durable)
        let result=trashed.reconciled(from:base,onto:durable)
        XCTAssertEqual(result.history,durable.history)
        XCTAssertEqual(result.trash,trashed.trash)
    }

    func testEmbeddedShortcutIconPreservesWorkflowActions() throws {
        let image=Data([137,80,78,71,13,10,26,10,0])
        func plist(_ bytes: Data) throws -> [String:Any] {
            try XCTUnwrap(PropertyListSerialization.propertyList(from:bytes,options:[],format:nil) as? [String:Any])
        }
        let direct=try plist(ShortcutBuilder.build(container:nil,share:false,iconPNG:image))
        let icon=try XCTUnwrap(direct["WFWorkflowIcon"] as? [String:Any])
        XCTAssertEqual(icon["WFWorkflowIconImageData"] as? Data,image)
        let actions=try XCTUnwrap(direct["WFWorkflowActions"] as? [[String:Any]])
        XCTAssertEqual(actions.count,1)
        XCTAssertEqual(actions[0]["WFWorkflowActionIdentifier"] as? String,"is.workflow.actions.openurl")
        let standard=try plist(ShortcutBuilder.build(container:nil,share:false,iconPNG:Data("invalid".utf8)))
        XCTAssertNil((standard["WFWorkflowIcon"] as? [String:Any])?["WFWorkflowIconImageData"])
        let share=try plist(ShortcutBuilder.build(container:"livecontainer://livecontainer-launch?bundle-name=Example.app",share:true,iconPNG:image))
        XCTAssertEqual(share["WFWorkflowTypes"] as? [String],["ActionExtension"])
        XCTAssertEqual((share["WFWorkflowIcon"] as? [String:Any])?["WFWorkflowIconImageData"] as? Data,image)
    }
}
