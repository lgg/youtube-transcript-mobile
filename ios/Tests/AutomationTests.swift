import Foundation
import XCTest
@testable import TranscriptCore

final class AutomationTests: XCTestCase {
    let id="dQw4w9WgXcQ"
    var base: String { "youtubetranscript://transcript?url="+id }
    func testLegacyAndExpandedRequest() throws {
        XCTAssertEqual(AutomationRequest.parse(URL(string:base)!),AutomationRequest(video:id))
        let r=try XCTUnwrap(AutomationRequest.parse(URL(string:base+"&auto=1&copy=false&format=json&provider=FreeTranscriptAPI&timeout=45&save_history=0&request_id=test-1&return_focus=1&x-success=shortcuts%3A%2F%2Fcallback%3Ftoken%3Da%2Bb")!))
        XCTAssertEqual(r.video,id)
        XCTAssertEqual(r.auto,true)
        XCTAssertEqual(r.copy,false)
        XCTAssertEqual(r.format,.json)
        XCTAssertEqual(r.provider,"FreeTranscriptAPI")
        XCTAssertEqual(r.timeout,45)
        XCTAssertEqual(r.saveHistory,false)
        XCTAssertEqual(r.returnFocus,true)
        XCTAssertEqual(r.success?.absoluteString,"shortcuts://callback?token=a+b")
    }
    func testRejectAmbiguousOrUnsafeInput() {
        for extra in ["&url="+id,"&auto=yes","&timeout=0","&timeout=901","&format=srt","&provider=FREE&profile=abc","&copy=1&copy=0","&unknown=yes","&timestamps=1&format=txt","&request_id=a%0Ab","&x-success=https%3A%2F%2Fexample.test","&x-success=youtubetranscript%3A%2F%2Flaunch","&x-success=app%3A%2F%2Fcallback%3Fresult%3Dold","&callback=app%3A%2F%2Fdone&x-success=app%3A%2F%2Fdone"] {
            XCTAssertNil(AutomationRequest.parse(URL(string:base+extra)!),extra)
        }
    }
    func testOutputNeverTruncatesOrInventsTimings() throws {
        let item=Transcript(video:id,provider:.free,title:"Test",plain:String(repeating:"x",count:500_000),timed:nil,language:nil,date:Date())
        XCTAssertEqual(try AutomationRequest(video:id).render(item),item.plain)
        let json=try AutomationRequest(video:id,format:.json).render(item)
        let object=try XCTUnwrap(JSONSerialization.jsonObject(with:Data(json.utf8)) as? [String:Any])
        XCTAssertEqual(object["text"] as? String,item.plain)
        XCTAssertThrowsError(try AutomationRequest(video:id,format:.timed).render(item))
    }
    func testJSONUsesEffectiveTitleWithoutChangingIdentityOrCaptions() throws {
        var item=Transcript(video:id,provider:.free,title:"Automatic",plain:"text",timed:nil,language:nil,date:Date())
        item.manualTitle="Custom";item.manualTitleEdited=Date(timeIntervalSince1970:10)
        let request=AutomationRequest(video:id,format:.json)
        func json(_ transcript:Transcript) throws -> [String:Any] {
            let output=try request.render(transcript)
            return try XCTUnwrap(JSONSerialization.jsonObject(with:Data(output.utf8)) as? [String:Any])
        }
        let named=try json(item)
        XCTAssertEqual(named["title"] as? String,"Custom")
        XCTAssertEqual(named["video_id"] as? String,id)
        XCTAssertEqual(named["provider"] as? String,item.provider.rawValue)
        XCTAssertEqual(named["text"] as? String,item.plain)
        item.manualTitle=nil;item.manualTitleEdited=nil
        XCTAssertEqual(try json(item)["title"] as? String,"Automatic")
    }
    func testShortcutFallbackAndScopedCallback() throws {
        let id="00000000-0000-0000-0000-000000000001"
        XCTAssertTrue(AutomationRequest.isSystemShortcutCallback(URL(string:"shortcuts-production://x-callback-url/ic-success/"+id)!))
        XCTAssertFalse(AutomationRequest.isSystemShortcutCallback(URL(string:"shortcuts://run-shortcut?name=Other")!))
        XCTAssertFalse(AutomationRequest.isSystemShortcutCallback(URL(string:"shortcuts://x-callback-url/ic-success/"+id+"?extra=1")!))
        let fallback=try XCTUnwrap(AutomationRequest.completionShortcut("My + Workflow",status:.success,requestID:"abc",transport:"clipboard"))
        XCTAssertEqual(URLComponents(url:fallback,resolvingAgainstBaseURL:false)?.queryItems?.first{$0.name=="name"}?.value,"My + Workflow")
        let r=AutomationRequest(video:self.id,success:URL(string:"app://done"))
        XCTAssertEqual(r.callbackURL(.success,clipboard:true)?.absoluteString,"app://done?status=success&transport=clipboard")
    }
    func testSelectionUsesExplicitProviderOrProfile() throws {
        let profile=FallbackProfile(name:"My chain",order:[.free,.tube],timeout:15)
        let args=Provider.allCases
        let single=try FetchSelection.resolve(AutomationRequest(video:id,provider:Provider.tube.rawValue),
            selected:.free,chain:true,order:Provider.recommended,timeout:30,profiles:[profile],catalog:args,custom:[])
        XCTAssertEqual(single.sources,[.tube])
        let chain=try FetchSelection.resolve(AutomationRequest(video:id,profile:profile.id.uuidString),
            selected:.free,chain:false,order:Provider.recommended,timeout:30,profiles:[profile],catalog:args,custom:[])
        XCTAssertEqual(chain.sources,[.free,.tube])
        XCTAssertEqual(chain.perProviderTimeout,15)
        XCTAssertThrowsError(try FetchSelection.resolve(AutomationRequest(video:id,provider:"unknown"),
            selected:.free,chain:false,order:Provider.recommended,timeout:30,profiles:[profile],catalog:args,custom:[]))
    }
    func testNestedContainerPreservesFullRequest() throws {
        let r=AutomationRequest(video:id,auto:true,copy:false,format:.json,profile:"My + profile",timeout:45,
            saveHistory:false,requestID:"nested-1",returnFocus:true,success:URL(string:"app://done?token=a%2Bb"))
        let guest=try XCTUnwrap(r.url())
        XCTAssertEqual(AutomationRequest.parse(guest),r)
        let outer=try XCTUnwrap(LaunchLink.container("livecontainer2://livecontainer-launch?bundle-name=YT.app&container-folder-name=ABC",guest:guest))
        let items=try XCTUnwrap(URLComponents(url:outer,resolvingAgainstBaseURL:false)?.queryItems)
        let data=try XCTUnwrap(Data(base64Encoded:try XCTUnwrap(items.first{$0.name=="open-url"}?.value)))
        XCTAssertEqual(String(decoding:data,as:UTF8.self),guest.absoluteString)
        XCTAssertEqual(items.first{$0.name=="container-folder-name"}?.value,"ABC")
        XCTAssertNil(LaunchLink.container("livecontainer://livecontainer-launch?bundle-name=YT.app&container-folder-name=A&container-folder-name=B",guest:guest))
    }
    func testCallbacksEncodeWithoutTruncationOrInjection() throws {
        let r=AutomationRequest(video:id,requestID:"request-1",success:URL(string:"shortcuts://callback?token=abc"),error:URL(string:"app://error"),cancel:URL(string:"app://cancel"))
        let url=try XCTUnwrap(r.callbackURL(.success,payload:"a+b&c\n"))
        let items=try XCTUnwrap(URLComponents(url:url,resolvingAgainstBaseURL:false)?.queryItems)
        XCTAssertEqual(items.first{$0.name=="result"}?.value,"a+b&c\n")
        XCTAssertEqual(items.first{$0.name=="request_id"}?.value,"request-1")
        XCTAssertEqual(items.first{$0.name=="token"}?.value,"abc")
        XCTAssertEqual(r.callbackURL(.error,payload:"missing")?.absoluteString,"app://error?status=error&request_id=request-1&error=missing")
        XCTAssertEqual(r.callbackURL(.cancel)?.absoluteString,"app://cancel?status=cancel&request_id=request-1")
        XCTAssertNil(r.callbackURL(.success,payload:String(repeating:"x",count:20_000)))
        XCTAssertNil(AutomationRequest(video:id,success:URL(string:"file://local/path")).callbackURL(.success,payload:"text"))
    }
}
