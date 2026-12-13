import XCTest
@testable import TranscriptCore
import Foundation

final class ProviderParityTests: XCTestCase {
    let id = "dQw4w9WgXcQ"
    func testEveryBuiltInResponse() throws {
        func data(_ object: [String:Any]) throws -> Data { try JSONSerialization.data(withJSONObject:object) }
        let segment: [String:Any] = ["text":"Hello","start":0,"duration":2,"dur":2,"offset":0,"startMs":0,"endMs":2000,"durationMs":2000,"start_ms":0,"duration_ms":2000]
        let html="<ol class=\"transcript-list\"><li><a href=\"https://www.youtube.com/watch?v=\(id)&amp;t=0s\">0:00</a><p>Hello</p></li></ol>"
        let fixtures: [(Provider,Data)] = [
            (.free,try data(["language":"en","transcript":[segment]])),
            (.clean,Data(("# Title\n# URL: "+Video.url(id)+"\n[0:00] Hello").utf8)),
            (.tube,try data(["status":"READY","videoID":id,"data":["transcripts":[["t":"Hello","s":0,"e":2]]]])),
            (.co,try data(["metadata":["id":id,"title":"Title"],"transcript":[segment]])),
            (.note,try data(["videoId":id,"segments":[segment]])),
            (.youtu,Data(html.utf8)),
            (.transcribe,try data(["videoId":id,"ok":true,"selectedLang":"en","transcript":[segment]])),
            (.transcription,try data(["videoId":id,"language":"en","cueCount":1,"text":"Hello","cues":[segment]])),
            (.scribe,try data(["meta":["id":id],"segments":[["s":0,"t":"Hello","d":2]]])),
            (.tools,try data(["success":true,"data":["videoId":id,"fullText":"Hello","segments":[segment]]])),
            (.web,Data(html.utf8)),
            (.sub,try data(["videoId":id,"cues":[segment]])),
            (.chat,try data(["text":"Hello","segments":[segment]])),
            (.archive,Data("1\n00:00:00,000 --> 00:00:02,000\nHello".utf8)),
            (.data,try data(["extractor":"youtube_transcript_intel","charged":false,"preview":true,"count":1,"items":[["video_id":id,"video_url":Video.url(id),"is_live":false,"segment_count":1,"transcript_text":"Hello","segments":[segment]]]])),
            (.dig,try data(["video_id":id,"segment_count":1,"text":"Hello","segments":[segment]])),
            (.ai,Data(("# Transcript: Title\nSource video: "+Video.url(id)+"\n[0:00] Hello").utf8)),
            (.yt,try data(["success":true,"data":[["videoId":id,"transcript":[segment]]]]))
        ]
        XCTAssertEqual(Set(fixtures.map{$0.0}),Set(Provider.allCases))
        for (provider,body) in fixtures {
            let item=try Contracts.parse(provider,id:id,body:body)
            XCTAssertEqual(item.plain,"Hello",provider.rawValue)
            XCTAssertEqual(item.timed,"[00:00:00.000] Hello",provider.rawValue)
            XCTAssertThrowsError(try Contracts.parse(provider,id:id,body:Data("invalid".utf8)),provider.rawValue)
        }
    }

    func testMalformedTimesAndProfileMigration() throws {
        XCTAssertNil(Contracts.time(true))
        XCTAssertThrowsError(try Contracts.parse(.archive,id:id,body:Data("1\n00:broken:01 --> 00:00:02,000\nHello".utf8)))
        XCTAssertNil(LaunchLink.video(URL(string:"youtubetranscript://transcript?url=\(id)#bad")!))
        XCTAssertNil(LaunchLink.container("livecontainer://livecontainer-launch/extra?bundle-name=Example.app"))
        let custom=Provider.custom(UUID())
        let raw=FallbackProfile(name:"Saved",order:[.free,.free,custom,.clean],timeout:100)
        let normalized=raw.normalized(catalog:Provider.allCases)
        XCTAssertEqual(normalized.order,[.free,.clean])
        XCTAssertEqual(normalized.timeout,90)
        let encoded=try JSONEncoder().encode(normalized)
        XCTAssertEqual(try JSONDecoder().decode(FallbackProfile.self,from:encoded),normalized)
    }
}
