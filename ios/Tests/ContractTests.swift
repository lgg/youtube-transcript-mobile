import Foundation
import XCTest
@testable import TranscriptCore
final class ContractTests: XCTestCase {
    let id = "dQw4w9WgXcQ"
    func testTranscriptFileNames() {
        XCTAssertEqual(TranscriptFileName.make(video:id,title:"My Video TITLE",timed:false),"YouTube-my_video_title-\(id).txt")
        XCTAssertEqual(TranscriptFileName.make(video:id,title:"ПРИВЕТ МИР",timed:true),"YouTube-привет_мир-\(id)-timed.txt")
        XCTAssertEqual(TranscriptFileName.make(video:id,title:"A :/?* B",timed:false),"YouTube-a_b-\(id).txt")
        XCTAssertEqual(TranscriptFileName.make(video:id,title:id,timed:false),"YouTube-\(id).txt")
        XCTAssertEqual(TranscriptFileName.make(video:id,title:" /?* ",timed:false),"YouTube-\(id).txt")
        let long = TranscriptFileName.make(video:id,title:String(repeating:"😀",count:300),timed:false)
        XCTAssertLessThanOrEqual(long.utf8.count,200)
        XCTAssertTrue(long.hasSuffix("-\(id).txt"))
        XCTAssertFalse(long.contains("\u{FFFD}"))
    }
    func testFileNameFollowsManualTitleAndReset() {
        var item=Transcript(video:id,provider:.free,title:"Automatic",plain:"Original captions",timed:nil,language:nil,date:Date())
        item.manualTitle="Custom title";item.manualTitleEdited=Date(timeIntervalSince1970:10)
        XCTAssertEqual(TranscriptFileName.make(video:item.video,title:item.displayTitle,timed:false),"YouTube-custom_title-\(id).txt")
        item.manualTitle=nil;item.manualTitleEdited=nil
        XCTAssertEqual(TranscriptFileName.make(video:item.video,title:item.displayTitle,timed:false),"YouTube-automatic-\(id).txt")
    }
    func testTimingAvailabilityUsesActualNormalizedContent() throws {
        let plain=Data(#"{"language":"en","transcript":[{"text":"Hello"}]}"#.utf8)
        let absent=try Contracts.parse(.free,id:id,body:plain)
        XCTAssertEqual(absent.timingAvailability,.unavailable)
        let partial=Data(#"{"language":"en","transcript":[{"text":"Hello","start":0,"duration":2},{"text":"World"}]}"#.utf8)
        let unknown=try Contracts.parse(.free,id:id,body:partial)
        XCTAssertEqual(unknown.timingAvailability,.unknown)
        XCTAssertNil(unknown.usableTimedText)
        let complete=Data(#"{"language":"en","transcript":[{"text":"Hello","start":0,"duration":2}]}"#.utf8)
        let available=try Contracts.parse(.free,id:id,body:complete)
        XCTAssertEqual(available.timingAvailability,.available)
        XCTAssertEqual(available.usableTimedText,"[00:00:00.000] Hello")
        XCTAssertThrowsError(try AutomationRequest(video:id,format:.timed).render(unknown))
    }
    func testURL() {
        XCTAssertEqual(Video.parse("https://youtu.be/"+id),id)
        XCTAssertEqual(Video.parse("https://www.youtube.com/shorts/"+id),id)
        XCTAssertNil(Video.parse("https://youtube.com.evil.example/watch?v="+id))
        XCTAssertNil(Video.parse("https://user@youtube.com/watch?v="+id))
    }
    func testRegistryAndCredentials() throws {
        XCTAssertEqual(Provider.allCases.count,18)
        XCTAssertEqual(Provider.recommended.count,10)
        for p in Provider.allCases {
            let r = try Contracts.request(p,id:id,key:"secret")
            XCTAssertEqual(r.url?.scheme,"https")
            XCTAssertEqual(r.value(forHTTPHeaderField:"Authorization"),p.needsKey ? "Bearer secret" : nil)
        }
        XCTAssertThrowsError(try Contracts.request(.ai,id:id))
    }
    func testFree() throws {
        let data = Data(#"{"language":"en","transcript":[{"text":"Hello","start":0,"duration":2},{"text":"World","start":2.5,"duration":1}]}"#.utf8)
        let t = try Contracts.parse(.free,id:id,body:data)
        XCTAssertEqual(t.plain,"Hello\nWorld")
        XCTAssertEqual(t.timed,"[00:00:00.000] Hello\n[00:00:02.500] World")
    }
    func testMismatchAndPartial() {
        for s in [#"{"videoId":"wrong","language":"en","transcript":[{"text":"Hi","start":0,"duration":1}]}"#,#"{"partial":true,"language":"en","transcript":[{"text":"Hi","start":0,"duration":1}]}"#] {
            XCTAssertThrowsError(try Contracts.parse(.free,id:id,body:Data(s.utf8)))
        }
    }
    func testCleanAndArchive() throws {
        let clean = "# Title\n# URL: "+Video.url(id)+"\n[0:00] Hello\n[0:02] World"
        XCTAssertEqual(try Contracts.parse(.clean,id:id,body:Data(clean.utf8)).plain,"Hello\nWorld")
        let srt = "1\n00:00:01,000 --> 00:00:02,000\nHello\n\n2\n00:00:02,500 --> 00:00:03,000\nWorld"
        XCTAssertEqual(try Contracts.parse(.archive,id:id,body:Data(srt.utf8)).plain,"Hello\nWorld")
    }
    func testAggregate() throws {
        let data = Data(("{\"videoId\":\""+id+"\",\"language\":\"en\",\"cueCount\":1,\"text\":\"wrong\",\"cues\":[{\"text\":\"hello\",\"startMs\":0,\"durationMs\":1000}]}").utf8)
        XCTAssertThrowsError(try Contracts.parse(.transcription,id:id,body:data))
    }
}
