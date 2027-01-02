import Foundation

enum AutomationFormat: String, Codable { case text, timed, json }
enum AutomationStatus: String, Codable { case success, error, cancel }

/// Parsing and formatting are pure. Callers must separately authorize execution and destinations.
struct AutomationRequest: Codable, Equatable {
    let video: String
    var auto: Bool? = nil
    var copy: Bool? = nil
    var format: AutomationFormat = .text
    var provider: String? = nil
    var profile: String? = nil
    var timeout: Int? = nil
    var saveHistory: Bool? = nil
    var requestID: String? = nil
    var returnFocus: Bool? = nil
    var success: URL? = nil
    var error: URL? = nil
    var cancel: URL? = nil
    var hasCallbacks: Bool { success != nil || error != nil || cancel != nil }

    func render(_ item: Transcript) throws -> String {
        guard item.video == video else { throw TranscriptError.invalid }
        switch format {
        case .text: return item.plain
        case .timed:
            guard let text = item.usableTimedText else { throw TranscriptError.malformed }
            return text
        case .json:
            let value: [String:Any] = ["video_id":item.video, "provider":item.providerName ?? item.provider.rawValue,
                "title":item.displayTitle, "text":item.plain, "timed":item.usableTimedText as Any? ?? NSNull(),
                "language":item.language as Any? ?? NSNull(), "request_id":requestID as Any? ?? NSNull()]
            let data = try JSONSerialization.data(withJSONObject:value,options:[.sortedKeys])
            return String(decoding:data,as:UTF8.self)
        }
    }

    /// Oversized results require an explicit full-text fallback, never truncation.
    func callbackURL(_ status: AutomationStatus, payload: String = "", clipboard: Bool = false) -> URL? {
        let target: URL?
        switch status { case .success: target=success; case .error: target=error; case .cancel: target=cancel }
        guard let target, (try? Self.checkedCallback(target.absoluteString)) != nil,
              var c=URLComponents(url:target,resolvingAgainstBaseURL:false) else { return nil }
        var items=c.queryItems ?? []
        items.append(URLQueryItem(name:"status",value:status.rawValue))
        if let requestID { items.append(URLQueryItem(name:"request_id",value:requestID)) }
        if status == .success {
            if clipboard { items.append(URLQueryItem(name:"transport",value:"clipboard")) }
            else { items.append(URLQueryItem(name:"result",value:payload)) }
        }
        if status == .error { items.append(URLQueryItem(name:"error",value:payload)) }
        c.queryItems=items
        c.percentEncodedQuery=c.percentEncodedQuery?.replacingOccurrences(of:"+",with:"%2B")
        guard let url=c.url, url.absoluteString.utf8.count<=Self.maxCallbackURL else { return nil }
        return url
    }

    static func completionShortcut(_ name: String, status: AutomationStatus, requestID: String?, transport: String) -> URL? {
        let trimmed=name.trimmingCharacters(in:.whitespacesAndNewlines)
        guard !trimmed.isEmpty,trimmed.utf16.count<=100,clean(trimmed) else { return nil }
        var c=URLComponents(); c.scheme="shortcuts"; c.host="run-shortcut"
        let envelope=["status":status.rawValue,"request_id":requestID ?? "","transport":transport]
        guard let data=try? JSONSerialization.data(withJSONObject:envelope,options:[.sortedKeys]) else { return nil }
        c.queryItems=[URLQueryItem(name:"name",value:trimmed),URLQueryItem(name:"input",value:"text"),URLQueryItem(name:"text",value:String(decoding:data,as:UTF8.self))]
        c.percentEncodedQuery=c.percentEncodedQuery?.replacingOccurrences(of:"+",with:"%2B")
        return c.url
    }

    static func isSystemShortcutCallback(_ url: URL) -> Bool {
        guard let c=URLComponents(url:url,resolvingAgainstBaseURL:false),
              ["shortcuts","shortcuts-production"].contains(c.scheme ?? ""),
              c.host=="x-callback-url",c.query==nil,c.fragment==nil,
              c.user==nil,c.password==nil,c.port==nil else { return false }
        let segments=c.path.split(separator:"/",omittingEmptySubsequences:true)
        return segments.count==2 && ["ic-success","ic-error","ic-cancel"].contains(String(segments[0])) && UUID(uuidString:String(segments[1])) != nil
    }

    static let maxCallbackURL = 8192
    private static let keys: Set<String> = ["url","auto","copy","format","timestamps","provider","profile","timeout","save_history","request_id","return_focus","x-success","x-error","x-cancel","callback"]
    private static let reserved: Set<String> = ["result","error","request_id","status","transport"]
    private static func clean(_ s: String) -> Bool { s.unicodeScalars.allSatisfy { !CharacterSet.controlCharacters.contains($0) } }
    private static func bool(_ value: String?) throws -> Bool? {
        switch value { case nil: return nil; case "1","true": return true; case "0","false": return false; default: throw TranscriptError.invalid }
    }
    private static func identifier(_ value: String?) throws -> String? {
        guard let value else { return nil }
        guard !value.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty, value.utf16.count<=100, clean(value) else { throw TranscriptError.invalid }
        return value
    }
    private static func checkedCallback(_ value: String?) throws -> URL? {
        guard let value else { return nil }
        guard value.utf16.count<=2048, clean(value), let c=URLComponents(string:value), let scheme=c.scheme?.lowercased(),
              !["http","https","file","content","javascript","data","intent","youtubetranscript","tel","sms","mailto"].contains(scheme),
              let host=c.host, !host.isEmpty, c.user==nil, c.password==nil, c.port==nil, c.fragment==nil,
              let url=c.url else { throw TranscriptError.invalid }
        let names=(c.queryItems ?? []).map(\.name)
        guard Set(names).count==names.count, reserved.isDisjoint(with:names) else { throw TranscriptError.invalid }
        return url
    }
    func url() -> URL? {
        guard Video.parse(video)==video else { return nil }
        var c=URLComponents(); c.scheme="youtubetranscript"; c.host="transcript"
        var items=[URLQueryItem(name:"url",value:Video.url(video))]
        func add(_ name: String,_ value: String?) { if let value { items.append(URLQueryItem(name:name,value:value)) } }
        add("auto",auto.map{$0 ? "1" : "0"}); add("copy",copy.map{$0 ? "1" : "0"})
        if format != .text { add("format",format.rawValue) }
        add("provider",provider); add("profile",profile); add("timeout",timeout.map{String($0)})
        add("save_history",saveHistory.map{$0 ? "1" : "0"}); add("request_id",requestID)
        add("return_focus",returnFocus.map{$0 ? "1" : "0"})
        add("x-success",success?.absoluteString); add("x-error",error?.absoluteString); add("x-cancel",cancel?.absoluteString)
        c.queryItems=items
        c.percentEncodedQuery=c.percentEncodedQuery?.replacingOccurrences(of:"+",with:"%2B")
        guard let link=c.url,Self.parse(link)==self else { return nil }
        return link
    }
    static func parse(_ url: URL) -> Self? {
        do { return try checked(url) } catch { return nil }
    }
    private static func checked(_ url: URL) throws -> Self {
        guard url.absoluteString.utf16.count<=32768, let c=URLComponents(url:url,resolvingAgainstBaseURL:false),
              c.scheme=="youtubetranscript", c.host=="transcript", c.path.isEmpty, c.user==nil, c.password==nil,
              c.port==nil, c.fragment==nil, let items=c.queryItems else { throw TranscriptError.invalid }
        var values=[String:String]()
        for item in items {
            guard keys.contains(item.name), values[item.name]==nil, let value=item.value,
                  !value.contains("\u{0}"), item.name=="url" || clean(value) else { throw TranscriptError.invalid }
            values[item.name]=value
        }
        guard let input=values["url"], let video=Video.parse(input),
              !(values["provider"] != nil && values["profile"] != nil),
              !(values["callback"] != nil && values["x-success"] != nil) else { throw TranscriptError.invalid }
        let timed=try bool(values["timestamps"])
        let format: AutomationFormat
        switch values["format"] {
        case nil: format=timed==true ? .timed : .text
        case "text","txt": format = .text
        case "timed": format = .timed
        case "json": format = .json
        default: throw TranscriptError.invalid
        }
        if let timed, format != .json, timed != (format == .timed) { throw TranscriptError.invalid }
        var timeout: Int?
        if let raw=values["timeout"] {
            guard let n=Int(raw), (1...900).contains(n) else { throw TranscriptError.invalid }
            timeout=n
        }
        if let id=values["request_id"], id.range(of:#"^[A-Za-z0-9._-]{1,80}$"#,options:.regularExpression)==nil { throw TranscriptError.invalid }
        return try Self(video:video,auto:bool(values["auto"]),copy:bool(values["copy"]),format:format,
            provider:identifier(values["provider"]),profile:identifier(values["profile"]),timeout:timeout,
            saveHistory:bool(values["save_history"]),requestID:values["request_id"],returnFocus:bool(values["return_focus"]),
            success:checkedCallback(values["x-success"] ?? values["callback"]),error:checkedCallback(values["x-error"]),cancel:checkedCallback(values["x-cancel"]))
    }
}
