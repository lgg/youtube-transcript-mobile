import XCTest
@testable import TranscriptCore
import Foundation

final class TranscriptWorkHistoryTests:XCTestCase {
    let a="dQw4w9WgXcQ", b="abcdefghijk"
    func job(_ video:String,request:AutomationRequest?=nil)->TranscriptWork {
        TranscriptWork(video:video,selection:FetchSelection(sources:[.free],perProviderTimeout:30),custom:[],request:request,channel:request==nil ? .manual : .link)
    }
    func item(_ video:String,date:Date=Date())->Transcript {
        Transcript(video:video,provider:.free,title:"Video",plain:"Captions",timed:nil,language:nil,date:date)
    }
    func testNewestForegroundAndBothCompletionOrders() {
        let first=job(a),second=job(b)
        for order in [[first,second],[second,first]] {
            var ledger=TranscriptWorkLedger()
            XCTAssertTrue(ledger.enqueue(first,foreground:true))
            XCTAssertTrue(ledger.enqueue(second,foreground:true))
            XCTAssertEqual(ledger.foreground,second.id)
            XCTAssertEqual(ledger.runnable(executing:[first.id]).map(\.id),[second.id])
            for work in order { XCTAssertEqual(ledger.remove(work.id),work.id==second.id) }
            XCTAssertTrue(ledger.pending.isEmpty)
        }
    }
    func testRevokedWorkDoesNotConsumeAvailableExecutionSlots() {
        var ledger=TranscriptWorkLedger()
        let revokedRunning=job(a,request:AutomationRequest(video:a))
        let allowedRunning=job(b)
        let allowedNext=job(a)
        let allowedAfter=job(b)
        let revokedForeground=job(b,request:AutomationRequest(video:b))
        for work in [revokedRunning,allowedRunning,allowedNext,allowedAfter,revokedForeground] {
            XCTAssertTrue(ledger.enqueue(work,foreground:true))
        }
        let plan=ledger.schedule(executing:[revokedRunning.id,allowedRunning.id]) { $0.channel == .manual }
        XCTAssertEqual(plan.rejected,[revokedRunning.id,revokedForeground.id])
        XCTAssertEqual(plan.runnable.map(\.id),[allowedNext.id,allowedAfter.id])

        // When an App Intent reserves one slot, only one new task may start.
        let reduced=ledger.schedule(executing:[revokedRunning.id,allowedRunning.id],limit:2) { $0.channel == .manual }
        XCTAssertEqual(reduced.runnable.map(\.id),[allowedNext.id])
        XCTAssertEqual(ledger.foreground,revokedForeground.id)
    }
    func testBoundedQueueRestorationAndPrivateRequests() throws {
        var ledger=TranscriptWorkLedger()
        for _ in 0..<TranscriptWorkLedger.maximumPending { XCTAssertTrue(ledger.enqueue(job(a),foreground:true)) }
        XCTAssertFalse(ledger.enqueue(job(b),foreground:true))
        XCTAssertEqual(ledger.runnable(executing:[]).count,3)
        XCTAssertEqual(ledger.runnable(executing:[]).first?.id,ledger.foreground)
        let encoded=try JSONEncoder().encode(ledger.persistent())
        var decoded=try JSONDecoder().decode(TranscriptWorkLedger.self,from:encoded)
        decoded.normalize(); XCTAssertEqual(ledger,decoded)
        var privateLedger=TranscriptWorkLedger()
        XCTAssertTrue(privateLedger.enqueue(job(a,request:AutomationRequest(video:a,saveHistory:false)),foreground:true))
        XCTAssertTrue(privateLedger.persistent().pending.isEmpty)
        XCTAssertNil(privateLedger.persistent().foreground)
    }
    func testCoordinatedArchiveAndIdempotentTransfer() throws {
        let directory=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at:directory) }
        let path=directory.appendingPathComponent("history.json")
        let empty=HistoryArchive()
        let first=item(a),second=item(b)
        let written=try HistoryRepository.commit(path:path,base:empty,local:HistoryArchive(history:[first]))
        let combined=try HistoryRepository.commit(path:path,base:empty,local:HistoryArchive(history:[second]))
        XCTAssertEqual(Set(combined.history.map(\.video)),Set([a,b]))
        let transfer=HistoryTransfer(transcript:second)
        let inbox=directory.appendingPathComponent("inbox")
        try SharedHistoryInbox.deposit(transfer,root:inbox)
        XCTAssertEqual(try HistoryTransfer.read(XCTUnwrap(SharedHistoryInbox.files(root:inbox).first)),transfer)
        let imported=try HistoryRepository.commit(path:path,base:written,local:written,transfers:[transfer])
        var deleted=imported; deleted.moveToTrash(second.id)
        let saved=try HistoryRepository.commit(path:path,base:imported,local:deleted)
        let replay=try HistoryRepository.commit(path:path,base:saved,local:saved,transfers:[transfer])
        XCTAssertEqual(replay.history.map(\.video),[a])
        XCTAssertEqual(replay.trash.count,1)
        XCTAssertEqual(replay.importedTransfers,[transfer.id])
    }
    func testCallbackBacklogPreservesUndeliveredResults() {
        var ledger=TranscriptWorkLedger()
        let request=AutomationRequest(video:a,success:URL(string:"test://result"))
        for _ in 0..<TranscriptWorkLedger.maximumPending {
            ledger.deferCompletion(AutomationCompletion(request:request,status:.success,payload:"result"))
        }
        XCTAssertFalse(ledger.enqueue(job(a,request:request),foreground:true))
        XCTAssertEqual(ledger.deferred.count,TranscriptWorkLedger.maximumPending)
        XCTAssertTrue(ledger.enqueue(job(b),foreground:true))
    }
    func testMalformedTransferAndGroupCandidates() throws {
        XCTAssertThrowsError(try HistoryTransfer.decode(Data("{}".utf8)))
        XCTAssertEqual(SharedHistoryInbox.groupCandidates(remapped:["unrelated","group.io.github.lgg.youtubetranscript.ios.TEAM"]),["group.io.github.lgg.youtubetranscript.ios.TEAM",SharedHistoryInbox.canonicalGroup])
        XCTAssertNil(ClipboardObservation.newVideo(in:Video.url(b),replacing:Video.url(a),manualDraft:true))
    }

    func testForegroundClipboardTakeoverWithCompletedOrPendingWorkAndCallbackIsolation() {
        let request=AutomationRequest(video:a,success:URL(string:"test://result"))
        for completed in [false,true] {
            var observation=ClipboardObservation()
            XCTAssertTrue(observation.begin(change:1,enabled:true))
            var ledger=TranscriptWorkLedger()
            let first=job(a,request:request),second=job(b)
            XCTAssertTrue(ledger.enqueue(first,foreground:true))
            let event=AutomationCompletion(request:request,status:.success,payload:"A")
            if completed { XCTAssertTrue(ledger.remove(first.id)) }
            // Foreground reentry must inspect the new revision before delivering A.
            XCTAssertFalse(observation.needsInspection(change:2,enabled:false))
            XCTAssertFalse(observation.needsInspection(change:2,enabled:true,manualDraft:true))
            XCTAssertTrue(observation.needsInspection(change:2,enabled:true))
            XCTAssertTrue(observation.begin(change:2,enabled:true))
            XCTAssertEqual(ClipboardObservation.newVideo(in:Video.url(b),replacing:Video.url(a)),b)
            ledger.detachForeground()
            if completed { ledger.deferCompletion(event) }
            XCTAssertTrue(ledger.enqueue(second,foreground:true))
            if !completed {
                XCTAssertFalse(ledger.remove(first.id))
                ledger.deferCompletion(event)
            }
            XCTAssertEqual(ledger.foreground,second.id)
            XCTAssertEqual(ledger.deferred.first?.event,event)
            XCTAssertFalse(observation.needsInspection(change:2,enabled:true))
            XCTAssertFalse(observation.begin(change:2,enabled:true))
            XCTAssertTrue(ledger.remove(second.id))
        }
    }

    func testAutoCopyOnReturnRequiresStillVisibleResultAndUnchangedClipboard() {
        XCTAssertTrue(ClipboardObservation.allowsResultCopy(startChange:1,currentChange:1,enabled:true,foreground:true))
        XCTAssertFalse(ClipboardObservation.allowsResultCopy(startChange:1,currentChange:2,enabled:true,foreground:true))
        XCTAssertFalse(ClipboardObservation.allowsResultCopy(startChange:1,currentChange:1,enabled:true,foreground:false))
        XCTAssertFalse(ClipboardObservation.allowsResultCopy(startChange:1,currentChange:1,enabled:false,foreground:true))
        XCTAssertFalse(ClipboardObservation.allowsResultCopy(startChange:nil,currentChange:1,enabled:true,foreground:true))
    }
}
