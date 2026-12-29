import Foundation
import XCTest
@testable import TranscriptCore

final class CopyFeedbackTests:XCTestCase {
    func testRepeatedCopyAndSwitchingRowsRejectOldExpiry() {
        var state=CopyFeedbackState<String>()
        let first=state.record("row1",succeeded:true)
        let repeated=state.record("row1",succeeded:true)
        state.expire(first)
        XCTAssertEqual(state.target,"row1")
        let other=state.record("row2",succeeded:true)
        state.expire(repeated)
        XCTAssertEqual(state.target,"row2")
        state.expire(other)
        XCTAssertNil(state.target)
    }

    func testFailureAndScreenResetInvalidatePriorSuccess() {
        var state=CopyFeedbackState<String>()
        let first=state.record("row",succeeded:true)
        state.record("row",succeeded:false)
        XCTAssertNil(state.target)
        state.record("other",succeeded:true)
        state.expire(first)
        XCTAssertEqual(state.target,"other")
        let beforeReset=state.generation
        state.reset()
        XCTAssertNil(state.target)
        state.record("new",succeeded:true)
        state.expire(beforeReset)
        XCTAssertEqual(state.target,"new")
    }

    func testTargetKeepsPayloadAndFormatNotTitle() {
        let t=Transcript(video:"dQw4w9WgXcQ",provider:.free,title:"Old",plain:"text",timed:"[00:00] text",language:"en",date:Date(timeIntervalSince1970:1))
        let original=TranscriptCopyTarget(t,timed:false,text:t.plain)
        let renamed=Transcript(video:t.video,provider:t.provider,title:"New",plain:t.plain,timed:t.timed,language:t.language,date:t.date)
        XCTAssertEqual(original,TranscriptCopyTarget(renamed,timed:false,text:renamed.plain))
        XCTAssertNotEqual(original,TranscriptCopyTarget(t,timed:true,text:t.timed ?? ""))
        XCTAssertNotEqual(original,TranscriptCopyTarget(t,timed:false,text:"changed"))
    }
}
