import XCTest
@testable import TranscriptCore
import Foundation

final class Roadmap23Tests: XCTestCase {
    let id = "dQw4w9WgXcQ"
    func testBuiltInInventoryAndLegacyEncoding() throws {
        XCTAssertEqual(Provider.allCases.count,18)
        XCTAssertEqual(Provider.recommended.count,10)
        XCTAssertEqual(Provider.allCases.filter(\.needsKey).count,2)
        XCTAssertEqual(Set(Provider.allCases).count,18)
        XCTAssertEqual(try JSONDecoder().decode(Provider.self,from:Data("\"FreeTranscriptAPI\"".utf8)),.free)
        XCTAssertEqual(String(data:try JSONEncoder().encode(Provider.free),encoding:.utf8),"\"FreeTranscriptAPI\"")
        let p=Provider.custom(UUID())
        XCTAssertEqual(try JSONDecoder().decode(Provider.self,from:JSONEncoder().encode(p)),p)
        XCTAssertNil(Provider(rawValue:"unknown"))
    }
    func testCustomRequestAndCredentials() throws {
        var p=CustomProvider()
        p.name="My server"; p.endpoint="https://example.test/api?lang=en"
        let request=try p.request(id:id,key:"")
        let items=URLComponents(url:try XCTUnwrap(request.url),resolvingAgainstBaseURL:false)?.queryItems
        XCTAssertEqual(items?.first{$0.name=="url"}?.value,Video.url(id))
        XCTAssertEqual(items?.first{$0.name=="lang"}?.value,"en")
        p.method="POST"; p.sendID=true; p.parameter="video_id"; p.authHeader="Authorization"
        XCTAssertThrowsError(try p.request(id:id,key:""))
        let post=try p.request(id:id,key:"abc")
        XCTAssertEqual(post.httpMethod,"POST")
        XCTAssertEqual(post.value(forHTTPHeaderField:"Authorization"),"Bearer abc")
        let json=try JSONSerialization.jsonObject(with:XCTUnwrap(post.httpBody)) as? [String:String]
        XCTAssertEqual(json?["video_id"],id)
        p.endpoint="http://192.168.1.20/api"
        XCTAssertThrowsError(try p.request(id:id,key:"abc"))
        p.authHeader=""
        XCTAssertNoThrow(try p.request(id:id,key:""))
        p.endpoint="http://example.test/api"
        XCTAssertThrowsError(try p.request(id:id,key:""))
        p.endpoint="https://name:password@example.test/api"
        XCTAssertThrowsError(try p.request(id:id,key:""))
    }
    func testCustomResponsesAndHistoryRoundTrip() throws {
        var p=CustomProvider(); p.name="My server"; p.responsePath="data.captions"
        let body=Data(#"{"title":"Test","data":{"captions":[{"text":"First","start":0},{"text":"Second","start":1.5}]}}"#.utf8)
        let result=try p.parse(id:id,body:body,mimeType:"application/json")
        XCTAssertEqual(result.plain,"First\nSecond")
        XCTAssertEqual(result.timed,"[00:00:00.000] First\n[00:00:01.500] Second")
        XCTAssertEqual(result.providerName,p.name)
        XCTAssertEqual(try JSONDecoder().decode(Transcript.self,from:JSONEncoder().encode(result)),result)
        XCTAssertThrowsError(try p.parse(id:id,body:Data(#"{"error":"unavailable"}"#.utf8),mimeType:"application/json"))
        p.format="text"
        XCTAssertThrowsError(try p.parse(id:id,body:Data("<html>error</html>".utf8),mimeType:"text/html"))
        XCTAssertEqual(try p.parse(id:id,body:Data("Hello".utf8),mimeType:"text/plain").plain,"Hello")
    }
    func testOfficialLinksAndGuestForwarding() throws {
        XCTAssertEqual(Video.parse("https://www.youtube-nocookie.com/embed/"+id),id)
        var redirect=URLComponents(string:"https://www.youtube.com/redirect")!
        redirect.queryItems=[URLQueryItem(name:"q",value:Video.url(id))]
        XCTAssertEqual(Video.parse(try XCTUnwrap(redirect.url).absoluteString),id)
        XCTAssertNil(Video.parse("https://evil.example/redirect?q=https%3A%2F%2Fyoutu.be%2F"+id))
        let guest=try XCTUnwrap(LaunchLink.guestURL(id:id))
        XCTAssertEqual(LaunchLink.video(guest),id)
        XCTAssertNil(LaunchLink.video(URL(string:"youtubetranscript://other?url="+id)!))
        XCTAssertNil(LaunchLink.video(URL(string:"youtubetranscript://transcript?url="+id+"&url="+id)!))
        let launch="livecontainer://livecontainer-launch?bundle-name=Example.app&container-folder-name=ABC&open-url=obsolete"
        let forwarded=try XCTUnwrap(LaunchLink.container(launch,videoID:id))
        let items=try XCTUnwrap(URLComponents(url:forwarded,resolvingAgainstBaseURL:false)?.queryItems)
        XCTAssertEqual(items.first{$0.name=="container-folder-name"}?.value,"ABC")
        let encoded=try XCTUnwrap(items.first{$0.name=="open-url"}?.value)
        XCTAssertEqual(String(data:try XCTUnwrap(Data(base64Encoded:encoded)),encoding:.utf8),guest.absoluteString)
        XCTAssertNil(LaunchLink.container("https://example.test"))
    }
    func testShortcutWorkflows() throws {
        let launch="livecontainer://livecontainer-launch?bundle-name=Example.app&container-folder-name=ABC"
        for container in [nil,launch] as [String?] {
            for share in [false,true] {
                let data=try ShortcutBuilder.build(container:container,share:share)
                let plist=try XCTUnwrap(try PropertyListSerialization.propertyList(from:data,options:[],format:nil) as? [String:Any])
                let actions=try XCTUnwrap(plist["WFWorkflowActions"] as? [[String:Any]])
                XCTAssertEqual(actions.count,share ? (container==nil ? 3 : 6) : 1)
                XCTAssertEqual(plist["WFWorkflowTypes"] as? [String],share ? ["ActionExtension"] : [])
                XCTAssertEqual(actions.last?["WFWorkflowActionIdentifier"] as? String,"is.workflow.actions.openurl")
                if !share {
                    let p=try XCTUnwrap(actions.last?["WFWorkflowActionParameters"] as? [String:Any])
                    XCTAssertEqual(p["WFInput"] as? String,container==nil ? "youtubetranscript://launch" : launch)
                }
            }
        }
        XCTAssertThrowsError(try ShortcutBuilder.build(container:"https://example.test",share:true))
    }
}
