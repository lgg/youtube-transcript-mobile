import Foundation
import CoreFoundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

struct Provider: RawRepresentable, CaseIterable, Codable, Hashable, Identifiable {
    let rawValue: String
    private init(builtin: String) { rawValue = builtin }
    static let free = Provider(builtin: "FreeTranscriptAPI")
    static let clean = Provider(builtin: "CleanTranscript")
    static let tube = Provider(builtin: "TubeTranscript.com")
    static let co = Provider(builtin: "YouTubeTranscript.co")
    static let note = Provider(builtin: "TranscriptNote")
    static let youtu = Provider(builtin: "YouTuTranscript")
    static let transcribe = Provider(builtin: "TranscribeYouTube")
    static let transcription = Provider(builtin: "YouTubeToTranscription")
    static let scribe = Provider(builtin: "ScribeCue")
    static let tools = Provider(builtin: "YTTools.pro")
    static let web = Provider(builtin: "TranscriptYouTube")
    static let sub = Provider(builtin: "TubeScribeAI")
    static let chat = Provider(builtin: "Chatzam")
    static let archive = Provider(builtin: "CopyYouTubeTranscript")
    static let data = Provider(builtin: "DataToll")
    static let dig = Provider(builtin: "YouTube2Text")
    static let ai = Provider(builtin: "YouTube Transcript AI")
    static let yt = Provider(builtin: "YTTranscript.ai")
    static let allCases: [Provider] = [.free, .clean, .tube, .co, .note, .youtu, .transcribe, .transcription, .scribe, .tools, .web, .sub, .chat, .archive, .data, .dig, .ai, .yt]
    static let recommended = Array(allCases.prefix(10))
    init?(rawValue: String) {
        guard Self.allCases.contains(where: { $0.rawValue == rawValue }) ||
            (rawValue.hasPrefix("custom:") && UUID(uuidString: String(rawValue.dropFirst(7))) != nil) else { return nil }
        self.rawValue = rawValue
    }
    static func custom(_ id: UUID) -> Provider { Provider(rawValue: "custom:" + id.uuidString)! }
    var id: String { rawValue }
    var isCustom: Bool { rawValue.hasPrefix("custom:") }
    var needsKey: Bool { self == .ai || self == .yt }
    var probeFailed: Bool { self == .data || self == .dig }
    var archiveOnly: Bool { self == .archive }
    init(from decoder: Decoder) throws {
        let c = try decoder.singleValueContainer()
        let value = try c.decode(String.self)
        guard let provider = Provider(rawValue: value) else { throw DecodingError.dataCorruptedError(in: c, debugDescription: "Unknown provider") }
        self = provider
    }
    func encode(to encoder: Encoder) throws { var c = encoder.singleValueContainer(); try c.encode(rawValue) }
}
struct FallbackProfile: Codable, Equatable, Identifiable {
    var id = UUID()
    var name: String
    var order: [Provider]
    var timeout: Double = 30
    func normalized(catalog: [Provider]) -> FallbackProfile {
        var copy=self
        var seen=Set<Provider>()
        copy.order=Array(order.filter { catalog.contains($0) && seen.insert($0).inserted }.prefix(10))
        if copy.order.isEmpty { copy.order=Provider.recommended }
        copy.timeout=timeout.isFinite ? min(90,max(10,timeout)) : 30
        return copy
    }
}
struct CustomProvider: Codable, Equatable, Identifiable {
    var id = UUID()
    var name = ""
    var endpoint = ""
    var method = "GET"
    var parameter = "url"
    var sendID = false
    var format = "json"
    var responsePath = "transcript"
    var textField = "text"
    var startField = "start"
    var authHeader = ""
    var bearer = true
    var provider: Provider { .custom(id) }
    var requiresKey: Bool { !authHeader.isEmpty }
    func request(id: String, key: String) throws -> URLRequest {
        guard Video.parse(id) == id, !name.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty, name.count <= 80, endpoint.count <= 2048,
              [responsePath,textField,startField].allSatisfy({$0.count<=160}),
              var u = URLComponents(string:endpoint), let host = u.host?.lowercased(), !host.isEmpty,
              u.user == nil, u.password == nil, u.fragment == nil,
              ["GET","POST"].contains(method), ["json","text"].contains(format),
              parameter.range(of:#"^[A-Za-z0-9_.-]{1,80}$"#,options:.regularExpression) != nil else { throw TranscriptError.invalid }
        let octets=host.split(separator:".",omittingEmptySubsequences:false)
        let parts=octets.compactMap{ UInt8($0) }
        let privateIPv4=octets.count==4 && parts.count==4 && (parts[0]==10 || parts[0]==127 || (parts[0]==192 && parts[1]==168) || (parts[0]==172 && (16...31).contains(parts[1])) || (parts[0]==169 && parts[1]==254))
        let ipv6=host.trimmingCharacters(in:CharacterSet(charactersIn:"[]"))
        let privateIPv6=ipv6=="::1" || (ipv6.contains(":") && (ipv6.hasPrefix("fc") || ipv6.hasPrefix("fd") || ipv6.hasPrefix("fe80:")))
        let local = host.hasSuffix(".local") || (!host.contains(".") && !host.contains(":")) || privateIPv4 || privateIPv6
        guard u.scheme?.lowercased() == "https" || (u.scheme?.lowercased() == "http" && local && !requiresKey) else { throw TranscriptError.invalid }
        let value = sendID ? id : Video.url(id)
        if method == "GET" {
            var items = u.queryItems ?? []
            items.removeAll { $0.name == parameter }
            items.append(URLQueryItem(name:parameter,value:value)); u.queryItems=items
        }
        guard let url = u.url else { throw TranscriptError.invalid }
        var req = URLRequest(url:url)
        req.httpMethod=method
        req.setValue(format == "json" ? "application/json" : "text/plain",forHTTPHeaderField:"Accept")
        if method == "POST" {
            req.httpBody=try JSONSerialization.data(withJSONObject:[parameter:value])
            req.setValue("application/json",forHTTPHeaderField:"Content-Type")
        }
        if requiresKey {
            guard authHeader.range(of:#"^[A-Za-z0-9-]{1,80}$"#,options:.regularExpression) != nil,
                  !["host","content-length","content-type","accept","connection","transfer-encoding","cookie"].contains(authHeader.lowercased()),
                  !key.isEmpty, key.utf8.count <= 4096, key.utf8.allSatisfy({ (33...126).contains($0) }) else { throw TranscriptError.missingKey }
            req.setValue(bearer ? "Bearer " + key : key,forHTTPHeaderField:authHeader)
        }
        return req
    }
    func parse(id: String, body: Data, mimeType: String?) throws -> Transcript {
        guard body.count <= 8*1024*1024 else { throw TranscriptError.tooLarge }
        var title = id, language: String?, plain: String, timed: String?
        var timingAbsent = true
        if format == "text" {
            guard mimeType?.lowercased() == "text/plain", let raw=String(data:body,encoding:.utf8) else { throw TranscriptError.malformed }
            plain=try Contracts.text(raw)
        } else {
            var value = try JSONSerialization.jsonObject(with:body,options:[.fragmentsAllowed])
            if let root=value as? [String:Any] {
                try Contracts.check(root,id:id)
                if let t=root["title"] as? String { title=String(t.unicodeScalars.filter{!CharacterSet.controlCharacters.contains($0)}.prefix(500)) }
                language=Contracts.language(root["language"] ?? root["lang"])
            }
            if !responsePath.isEmpty {
                for part in responsePath.split(separator:".") {
                    guard let next=(value as? [String:Any])?[String(part)] else { throw TranscriptError.malformed }; value=next
                }
            }
            if let t=value as? String { plain=try Contracts.text(t) }
            else if let rows=value as? [[String:Any]], !rows.isEmpty {
                var lines=[String](), stamps=[String](), count=0, timedCount=0, previous = -1.0, complete=true
                for row in rows {
                    try Task.checkCancellation()
                    if let start = row[startField], !(start is NSNull) { timingAbsent=false }
                    guard let raw=row[textField] as? String else { throw TranscriptError.malformed }
                    let t=try Contracts.text(raw); count += t.utf16.count+1
                    guard count<=1_000_001 else { throw TranscriptError.tooLarge }; lines.append(t)
                    if complete, let start=Contracts.time(row[startField]), start>=previous {
                        previous=start; let line=Contracts.stamp(start)+" "+t; timedCount += line.utf16.count+1
                        if timedCount<=1_000_001 { stamps.append(line) } else { complete=false }
                    } else { complete=false }
                }
                plain=try Contracts.text(lines.joined(separator:"\n"))
                if complete { timed=try Contracts.text(stamps.joined(separator:"\n")) }
            } else { throw TranscriptError.malformed }
        }
        return Transcript(video:id,provider:provider,title:title.isEmpty ? id : title,plain:plain,timed:timed,language:language,date:Date(),providerName:name,timingAbsent:timingAbsent)
    }
}
enum LaunchLink {
    static let scheme = "youtubetranscript"
    static func video(_ url: URL) -> String? {
        if url.scheme?.lowercased() == "https" || url.scheme?.lowercased() == "http" { return Video.parse(url.absoluteString) }
        return AutomationRequest.parse(url)?.video
    }
    static func guestURL(id: String) -> URL? { AutomationRequest(video:id).url() }
    static func container(_ input: String, videoID: String? = nil) -> URL? {
        if let id=videoID {
            guard let guest=guestURL(id:id) else { return nil }
            return container(input,guest:guest)
        }
        return container(input,guest:nil)
    }
    static func container(_ input: String, guest: URL?) -> URL? {
        guard var c=URLComponents(string:input.trimmingCharacters(in:.whitespacesAndNewlines)),
              let scheme=c.scheme?.lowercased(), ["livecontainer","livecontainer2","livecontainer3"].contains(scheme),
              c.host == "livecontainer-launch", c.path.isEmpty, c.user == nil, c.password == nil, c.port == nil, c.fragment == nil,
              var items=c.queryItems, items.filter({$0.name=="bundle-name"}).count==1,
              let bundle=items.first(where:{$0.name=="bundle-name"})?.value, !bundle.isEmpty, bundle != "ui" else { return nil }
        items.removeAll { $0.name == "open-url" }
        guard Set(items.map(\.name)).count==items.count,
              items.allSatisfy({ $0.value != nil && $0.name.utf16.count<=80 && ($0.value?.utf16.count ?? 0)<=2048 }),
              input.utf16.count<=32768 else { return nil }
        if let guest {
            guard AutomationRequest.parse(guest) != nil else { return nil }
            items.append(URLQueryItem(name:"open-url",value:Data(guest.absoluteString.utf8).base64EncodedString()))
        }
        c.queryItems=items
        c.percentEncodedQuery=c.percentEncodedQuery?.replacingOccurrences(of:"+",with:"%2B")
        return c.url
    }
}

enum ShortcutBuilder {
    static func build(container: String?, share: Bool, iconPNG: Data? = nil, automate: Bool = false) throws -> Data {
        let launch: URL?
        if let container=container {
            guard let url=LaunchLink.container(container) else { throw TranscriptError.invalid }
            launch=url
        } else { launch=nil }
        var actions=[[String:Any]]()
        func action(_ name: String,_ parameters: [String:Any]) -> String {
            let id=UUID().uuidString
            var p=parameters; p["UUID"]=id
            actions.append(["WFWorkflowActionIdentifier":"is.workflow.actions."+name,"WFWorkflowActionParameters":p])
            return id
        }
        func output(_ id: String,_ name: String) -> [String:Any] {
            ["Type":"ActionOutput","OutputUUID":id,"OutputName":name]
        }
        func token(_ prefix: String,_ ref: [String:Any]) -> [String:Any] {
            ["WFSerializationType":"WFTextTokenString","Value":["string":prefix+"\u{FFFC}","attachmentsByRange":["{\(prefix.utf16.count), 1}":ref]]]
        }
        if share {
            let encoded=action("urlencode",["WFEncodeMode":"Encode","WFInput":token("",["Type":"ExtensionInput"])])
            let guest=action("gettext",["WFTextActionText":token(automate ? "youtubetranscript://transcript?auto=1&url=" : "youtubetranscript://transcript?url=",output(encoded,"URL Encoded Text"))])
            var target=output(guest,"Text")
            if let launch=launch {
                let b64=action("base64encode",["WFEncodeMode":"Encode","WFBase64LineBreakMode":"None","WFInput":["WFSerializationType":"WFTextTokenAttachment","Value":target]])
                let encoded64=action("urlencode",["WFEncodeMode":"Encode","WFInput":token("",output(b64,"Base64 Encoded"))])
                let link=action("gettext",["WFTextActionText":token(launch.absoluteString+"&open-url=",output(encoded64,"URL Encoded Text"))])
                target=output(link,"Text")
            }
            _=action("openurl",["WFInput":token("",target)])
        } else {
            _=action("openurl",["WFInput":launch?.absoluteString ?? "youtubetranscript://launch"])
        }
        var icon: [String:Any] = ["WFWorkflowIconStartColor":4282601983 as Int,"WFWorkflowIconGlyphNumber":61440]
        if let png=iconPNG, png.count<=1_048_576, png.starts(with:[137,80,78,71,13,10,26,10]) {
            // Legacy workflow image field; current iOS may ignore it for Home Screen shortcuts.
            icon["WFWorkflowIconImageData"]=png
        }
        let workflow: [String:Any]=[
            "WFWorkflowMinimumClientVersionString":"900","WFWorkflowMinimumClientVersion":900,
            "WFWorkflowClientVersion":"3612.0.1.3",
            "WFWorkflowIcon":icon,
            "WFWorkflowActions":actions,"WFWorkflowHasOutputFallback":false,
            "WFWorkflowOutputContentItemClasses":[String](),
            "WFWorkflowInputContentItemClasses":share ? ["WFURLContentItem","WFStringContentItem"] : [],
            "WFWorkflowImportQuestions":[String](),"WFWorkflowTypes":share ? ["ActionExtension"] : [],
            "WFQuickActionSurfaces":[String](),"WFWorkflowHasShortcutInputVariables":share
        ]
        return try PropertyListSerialization.data(fromPropertyList:workflow,format:.binary,options:0)
    }
}

enum TranscriptError: LocalizedError {
    case invalid, malformed, missingKey, http(Int), tooLarge, exhausted
    var errorDescription: String? {
        switch self {
        case .invalid: return "Invalid YouTube link or video ID."
        case .malformed: return "Invalid or incomplete transcript response."
        case .missingKey: return "A personal API key is required."
        case .http(let status): return "Provider returned HTTP \(status)."
        case .tooLarge: return "Transcript exceeds the size limit."
        case .exhausted: return "No provider returned a valid transcript."
        }
    }
}
struct Transcript: Codable, Identifiable, Equatable {
    let video: String
    let provider: Provider
    var title: String
    let plain: String
    let timed: String?
    let language: String?
    let date: Date
    var providerName: String? = nil
    var timingAbsent: Bool? = nil
    var manualTitle: String? = nil
    var manualTitleEdited: Date? = nil
    var titleNeedsLookup: Bool? = nil
    var displayTitle: String { manualTitle.flatMap { $0.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty ? nil : $0 } ?? automaticTitle ?? video }
    var automaticTitle: String? { Self.normalizeTitle(title,video:video) }
    static func normalizeTitle(_ value:String,video:String) -> String? {
        let cleaned=String(value.unicodeScalars.filter{!CharacterSet.controlCharacters.contains($0) && $0.properties.generalCategory != .format}.prefix(500)).trimmingCharacters(in:.whitespacesAndNewlines)
        return cleaned.isEmpty || cleaned==video ? nil : cleaned
    }
    var id: String { video + "|" + provider.rawValue }
    var usableTimedText: String? {
        guard let timed, !timed.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty,
              timed.range(of:#"^\[\d+:\d{2}:\d{2}\.\d{3}\]\s+\S"#,options:.regularExpression) != nil else { return nil }
        return timed
    }
    var timingAvailability: TimingAvailability {
        if usableTimedText != nil { return .available }
        return timingAbsent == true && timed == nil ? .unavailable : .unknown
    }
}
enum TimingAvailability: Equatable { case available, unavailable, unknown }
enum Video {
    static func parse(_ input: String) -> String? { parse(input,depth:0) }
    private static func parse(_ input: String, depth: Int) -> String? {
        guard depth<=2 else { return nil }
        let s = input.trimmingCharacters(in: .whitespacesAndNewlines)
        func valid(_ x: String) -> Bool { x.range(of: #"^[A-Za-z0-9_-]{11}$"#, options: .regularExpression) != nil }
        if valid(s) { return s }
        let source = String(s.prefix(32768))
        let regex = try! NSRegularExpression(pattern: #"https?://[^\s<>"']+"#, options: .caseInsensitive)
        for match in regex.matches(in: source, range: NSRange(source.startIndex..., in: source)) {
            guard let range = Range(match.range, in: source) else { continue }
            let raw = String(source[range]).trimmingCharacters(in: CharacterSet(charactersIn: ".,)]}!"))
            guard let u = URLComponents(string: raw), u.user == nil, u.password == nil, u.port == nil,
                  let host = u.host?.lowercased() else { continue }
            let p = u.path.split(separator: "/").map(String.init)
            var candidate: String?
            if host == "youtu.be", p.count == 1 { candidate = p[0] }
            if ["youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com"].contains(host) {
                if p == ["watch"] { candidate = u.queryItems?.first(where: { $0.name == "v" })?.value }
                if p.count == 2, ["shorts", "live", "embed", "v"].contains(p[0]) { candidate = p[1] }
            }
            if ["youtube-nocookie.com","www.youtube-nocookie.com"].contains(host), p.count==2, p[0]=="embed" { candidate=p[1] }
            if let candidate = candidate, valid(candidate) { return candidate }
            let youtubeRedirect = ["youtube.com","www.youtube.com","m.youtube.com"].contains(host) && p==["redirect"]
            let googleRedirect = ["google.com","www.google.com"].contains(host) && p==["url"]
            if youtubeRedirect || googleRedirect {
                if let target=u.queryItems?.first(where:{["q","url"].contains($0.name)})?.value,
                   let targetURL=URLComponents(string:target), ["http","https"].contains(targetURL.scheme?.lowercased() ?? ""),
                   let id=parse(target,depth:depth+1) { return id }
            }
        }
        return nil
    }
    static func url(_ id: String) -> String { "https://www.youtube.com/watch?v=" + id }
}
enum Contracts {
    static func request(_ p: Provider, id: String, key: String = "") throws -> URLRequest {
        guard Video.parse(id) == id else { throw TranscriptError.invalid }
        if p.needsKey && (key.isEmpty || key.utf8.count > 4096 || !key.utf8.allSatisfy({ (33...126).contains($0) })) { throw TranscriptError.missingKey }
        let video = Video.url(id)
        var endpoint: String
        var query: [URLQueryItem] = []
        var payload: [String: Any]?
        var accept = "application/json"
        func q(_ name: String, _ value: String) -> URLQueryItem { URLQueryItem(name: name, value: value) }
        switch p {
        case .free: endpoint = "https://api.freetranscriptapi.com/v1/transcript"; query = [q("video_url",id),q("format","json")]
        case .clean: endpoint = "https://cleantranscript.com/transcript/\(id).txt"; accept = "text/plain"
        case .tube: endpoint = "https://yt-to-text.com/api/v1/Subtitles"; payload = ["video_id":id]
        case .co: endpoint = "https://yt-transcript-worker.info-3dproductlab.workers.dev/api/transcript"; payload = ["url":video]
        case .note: endpoint = "https://transcriptnote.com/api/transcript"; query = [q("url",video),q("lang","")]
        case .youtu: endpoint = "https://yoututranscript.com/transcript/\(id)"; accept = "text/html"
        case .transcribe: endpoint = "https://transcribeyoutube.com/api/transcript"; payload = ["url":video,"lang":"auto"]
        case .transcription: endpoint = "https://youtubetotranscription.com/api/transcript"; query = [q("v",id)]
        case .scribe: endpoint = "https://scribecue.com/api/transcript/"; query = [q("v",id)]
        case .tools: endpoint = "https://yttools.pro/api/youtube/transcript"; query = [q("v",id)]
        case .web: endpoint = "https://transcriptyoutube.com/watch"; query = [q("v",id)]; accept = "text/html"
        case .sub: endpoint = "https://tubescribeai.com/api/transcript"; query = [q("v",id)]
        case .chat: endpoint = "https://chatzam.com/api/transcript"; payload = ["url":video,"lang":"en"]
        case .archive: endpoint = "https://copyyoutubetranscript.com/transcript/\(id)/download/srt/"; accept = "text/plain, application/x-subrip"
        case .data: endpoint = "https://datatoll.app/v1/extract/youtube-transcript-intel"; query = [q("video",id),q("max_videos","1")]
        case .dig: endpoint = "https://youtube2text.diguardia.org/api/transcript"; payload = ["url":video,"lang":"en"]
        case .ai: endpoint = "https://youtube-transcript.ai/transcript/\(id).txt"; accept = "text/plain"
        case .yt: endpoint = "https://yttranscript.ai/api/v1/transcripts"; payload = ["ids":[id]]
        default: throw TranscriptError.invalid
        }
        guard var u = URLComponents(string: endpoint) else { throw TranscriptError.invalid }
        if !query.isEmpty { u.queryItems = query }
        guard let url = u.url else { throw TranscriptError.invalid }
        var req = URLRequest(url: url)
        req.setValue(accept, forHTTPHeaderField: "Accept")
        if let payload = payload {
            req.httpMethod = "POST"
            req.httpBody = try JSONSerialization.data(withJSONObject: payload)
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        if p.needsKey { req.setValue("Bearer " + key, forHTTPHeaderField: "Authorization") }
        if p == .tube { req.setValue("1",forHTTPHeaderField:"x-app-version"); req.setValue("tubetranscript",forHTTPHeaderField:"x-source") }
        return req
    }

    typealias Object = [String: Any]
    static func object(_ x: Any?) throws -> Object {
        guard let o = x as? Object else { throw TranscriptError.malformed }
        return o
    }
    static func list(_ x: Any?) throws -> [Object] {
        guard let a = x as? [Object], !a.isEmpty else { throw TranscriptError.malformed }
        return a
    }
    static func check(_ o: Object, id: String, identity: String? = nil, preview: Bool = false) throws {
        if o["partial"] as? Bool == true || o["incomplete"] as? Bool == true || o["truncated"] as? Bool == true || (!preview && o["preview"] as? Bool == true) { throw TranscriptError.malformed }
        for f in ["success","ok"] where o[f] != nil { if o[f] as? Bool != true { throw TranscriptError.malformed } }
        if let e = o["error"], !(e is NSNull), e as? Bool != false, e as? String != "" { throw TranscriptError.malformed }
        for f in ["videoId","video_id"] where o[f] != nil { if o[f] as? String != id { throw TranscriptError.malformed } }
        if let f = identity, o[f] as? String != id { throw TranscriptError.malformed }
    }
    static func validTime(_ x: Double) -> Bool { x.isFinite && x >= 0 && x <= 315360000 }
    static func time(_ x: Any?, divisor: Double = 1, allowString: Bool = false) -> Double? {
        let n: Double?
        if let x = x as? NSNumber, CFGetTypeID(x) != CFBooleanGetTypeID() { n = x.doubleValue }
        else if allowString, let s = x as? String { n = Double(s) }
        else { n = nil }
        guard let v = n.map({ $0 / divisor }), validTime(v) else { return nil }; return v
    }
    static func stamp(_ s: Double) -> String {
        let n = Int64((s * 1000).rounded())
        return String(format:"[%02lld:%02lld:%02lld.%03lld]", n/3600000, n/60000%60, n/1000%60, n%1000)
    }
    static func text(_ s: String) throws -> String {
        let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty, !t.contains("\0"), t.utf16.count <= 1_000_000 else { throw TranscriptError.malformed }; return t
    }
    static func normalized(_ s: String) -> String { s.filter { !$0.isWhitespace } }
    static func language(_ x: Any?) -> String? {
        guard let s = x as? String, s.lowercased() != "auto", s.count <= 35,
              s.range(of: #"^[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8})*$"#, options: .regularExpression) != nil else { return nil }
        return s
    }
    static func parse(_ p: Provider, id: String, body: Data) throws -> Transcript {
        guard Video.parse(id) == id else { throw TranscriptError.invalid }
        guard body.count <= 8*1024*1024, let raw = String(data:body,encoding:.utf8), !raw.contains("\0") else { throw TranscriptError.tooLarge }
        let s = raw.trimmingCharacters(in: CharacterSet(charactersIn:"\u{FEFF}"))
        var title = "", lang: String?, plain: [String] = [], timed: [String] = []
        var timing = true, previous = -1.0, count = 0, timedCount = 0
        var timingFieldsSeen = false
        func add(_ value: String, _ start: Double?, _ end: Double? = nil, strict: Bool = true, needsEnd: Bool = false) throws {
            try Task.checkCancellation()
            let v = value.trimmingCharacters(in:.whitespacesAndNewlines)
            if start != nil { timingFieldsSeen=true }
            let valid = start.map { validTime($0) && $0 >= previous && (!needsEnd || end != nil) && (end.map { validTime($0) } ?? true) && (end.map { $0 >= (start ?? 0) } ?? true) } ?? false
            if !valid { if strict { throw TranscriptError.malformed }; timing = false }
            if let start = start, valid { previous = start }
            if v.isEmpty { return }
            count += v.utf16.count + 1
            guard count <= 1_000_001 else { throw TranscriptError.tooLarge }
            plain.append(try text(v))
            if timing, let start = start {
                let line = stamp(start) + " " + v
                timedCount += line.utf16.count + 1
                if timedCount <= 1_000_001 { timed.append(line) } else { timing = false; timed.removeAll() }
            }
        }
        func seconds(_ s: String) -> Double? {
            let parts = s.split(separator:":",omittingEmptySubsequences:false)
            let pieces = parts.compactMap { Double($0.replacingOccurrences(of:",",with:".")) }
            guard pieces.count == parts.count, (2...3).contains(pieces.count), pieces.allSatisfy({$0 >= 0}), pieces.last! < 60, pieces.count != 3 || pieces[1] < 60 else { return nil }
            let total = pieces.reduce(0) { $0 * 60 + $1 }
            return validTime(total) ? total : nil
        }
        func segments(_ a: [Object], start: String, value: String = "text", duration: String? = nil, end: String? = nil, scale: Double = 1, strict: Bool = true, strings: Bool = false) throws {
            for o in a {
                guard let v = o[value] as? String else { throw TranscriptError.malformed }
                if let value=o[start], !(value is NSNull) { timingFieldsSeen=true }
                let t = time(o[start],divisor:scale,allowString:strings)
                var finish: Double?
                if let e = end { finish = time(o[e],divisor:scale,allowString:strings) }
                if let d = duration, let t = t, let delta = time(o[d],divisor:scale,allowString:strings) { finish = t+delta }
                try add(v,t,finish,strict:strict,needsEnd:duration != nil || end != nil)
            }
        }
        var aggregate: String?
        func requireAggregate(_ x: Any?) throws { guard let a = x as? String else { throw TranscriptError.malformed }; aggregate = a }
        func requireCount(_ x: Any?, _ size: Int) throws { guard let n = x as? NSNumber, CFGetTypeID(n) != CFBooleanGetTypeID(), n.doubleValue == Double(size) else { throw TranscriptError.malformed } }
        let lines = s.replacingOccurrences(of:"\r\n",with:"\n").components(separatedBy:"\n")
        if p == .clean || p == .ai {
            let prefix = p == .clean ? "# URL: " : "Source video: "
            guard lines.prefix(12).contains(prefix + Video.url(id)), let first = lines.first, p != .ai || first.hasPrefix("# Transcript:") else { throw TranscriptError.malformed }
            title = first.replacingOccurrences(of:"# Transcript:",with:"").trimmingCharacters(in:CharacterSet(charactersIn:"# "))
            let rx = try NSRegularExpression(pattern: #"^\[(\d+:\d{2}(?::\d{2})?)\]\s+(.+)$"#)
            var started = false
            for line in lines {
                if let m = rx.firstMatch(in:line,range:NSRange(line.startIndex...,in:line)), let a = Range(m.range(at:1),in:line), let b = Range(m.range(at:2),in:line) {
                    started = true; try add(String(line[b]),seconds(String(line[a])),strict:p == .clean)
                } else if started && !line.trimmingCharacters(in:.whitespaces).isEmpty {
                    if p == .clean { throw TranscriptError.malformed }
                    try add(line,nil,strict:false)
                }
            }
        } else if p == .archive {
            let blocks = s.replacingOccurrences(of:"\r\n",with:"\n").trimmingCharacters(in:.whitespacesAndNewlines).components(separatedBy:"\n\n")
            for (index, block) in blocks.enumerated() {
                let l = block.components(separatedBy:"\n")
                guard l.count >= 3, Int(l[0]) == index+1 else { throw TranscriptError.malformed }
                let t = l[1].components(separatedBy:" --> ")
                guard t.count == 2, let end = seconds(t[1]) else { throw TranscriptError.malformed }
                try add(l.dropFirst(2).joined(separator:"\n"),seconds(t[0]),end)
            }
        } else if p == .youtu || p == .web {
            func matches(_ pattern: String, _ input: String) throws -> [[String]] {
                let regex = try NSRegularExpression(pattern:pattern)
                return regex.matches(in:input,range:NSRange(input.startIndex...,in:input)).map { m in
                    (0..<m.numberOfRanges).map { Range(m.range(at:$0),in:input).map { String(input[$0]) } ?? "" }
                }
            }
            func decode(_ value: String) throws -> String {
                var out = value
                let entities = try matches(#"&(#x[0-9a-fA-F]+|#[0-9]+|[A-Za-z]+);"#,value)
                for e in entities {
                    let common = ["amp":"&","lt":"<","gt":">","quot":"\"","apos":"'","nbsp":" ","ndash":"–","mdash":"—","hellip":"…","rsquo":"’","lsquo":"‘","rdquo":"”","ldquo":"“"]
                    var decoded = common[e[1]]
                    if decoded == nil, e[1].hasPrefix("#") {
                        let hex = e[1].hasPrefix("#x")
                        if let n = UInt32(e[1].dropFirst(hex ? 2 : 1),radix:hex ? 16 : 10), n != 0, let scalar = UnicodeScalar(n) { decoded = String(scalar) }
                    }
                    guard let d = decoded else { throw TranscriptError.malformed }
                    out = out.replacingOccurrences(of:e[0],with:d)
                }
                return out
            }
            let visible = s.replacingOccurrences(of:#"(?is)<(script|style|template)\b[^>]*>.*?</\1\s*>|<!--.*?-->"#,with:"",options:.regularExpression)
            let lists = try matches(#"(?is)<ol\b([^>]{0,2048})>(.*?)</ol>"#,visible)
            var candidates: [[(String,Double)]] = []
            for l in lists where p != .web || l[1].contains("transcript-list") {
                let rows = try matches(#"(?is)<li\b[^>]{0,2048}>(.*?)</li>"#,l[2])
                let remainder = l[2].replacingOccurrences(of:#"(?is)<li\b[^>]{0,2048}>.*?</li>"#,with:"",options:.regularExpression)
                if rows.isEmpty || !remainder.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty { continue }
                var result: [(String,Double)] = []
                for row in rows {
                    let m = try matches(#"(?is)^\s*<a\b([^>]+)>([^<]+)</a>\s*<(p|div)\b[^>]*>(.*?)</\3>\s*$"#,row[1])
                    guard let a = m.first, let href = try matches(#"(?i)\bhref\s*=\s*["']([^"']+)["']"#,a[1]).first else { result=[]; break }
                    let url = try decode(href[1])
                    guard Video.parse(url) == id, let t = seconds(try decode(a[2]).trimmingCharacters(in:.whitespaces)), let q = URLComponents(string:url)?.queryItems?.first(where:{$0.name=="t"})?.value, let target = Double(q.hasSuffix("s") ? String(q.dropLast()) : q), abs(t-target)<=1 else { result=[]; break }
                    var v = a[4].replacingOccurrences(of:#"(?is)^\s*<p\b[^>]*>(.*?)</p>\s*$"#,with:"$1",options:.regularExpression)
                    v = v.replacingOccurrences(of:#"(?i)<br\s*/?>"#,with:"\n",options:.regularExpression)
                    guard !v.contains("<") else { result=[]; break }
                    result.append((try decode(v),t))
                }
                if result.count == rows.count { candidates.append(result) }
            }
            guard candidates.count == 1 else { throw TranscriptError.malformed }
            for (v,t) in candidates[0] { try add(v,t) }
        } else {
            let root = try object(JSONSerialization.jsonObject(with:body))
            try check(root,id:id,preview:p == .data)
            title = root["title"] as? String ?? ""
            lang = language(root["language"] ?? root["lang"])
            switch p {
            case .free: guard lang != nil else { throw TranscriptError.malformed }; try segments(list(root["transcript"]),start:"start",duration:"duration",strict:false)
            case .tube:
                guard root["status"] as? String == "READY", root["videoID"] == nil || root["videoID"] as? String == id || root["videoID"] as? String == "" else { throw TranscriptError.malformed }
                let d = try object(root["data"]); try check(d,id:id)
                if Transcript.normalizeTitle(title,video:id)==nil { title = d["title"] as? String ?? "" }
                try segments(list(d["transcripts"]),start:"s",value:"t",end:"e",strings:true)
            case .co:
                let m = try object(root["metadata"]); try check(m,id:id,identity:"id")
                title = m["title"] as? String ?? ""; lang = language(m["language"])
                try segments(list(root["transcript"]),start:"startMs",end:"endMs",scale:1000,strings:true)
            case .note: try check(root,id:id,identity:"videoId"); try segments(list(root["segments"]),start:"start")
            case .transcribe:
                try check(root,id:id,identity:"videoId"); lang = language(root["selectedLang"])
                guard root["ok"] as? Bool == true, lang != nil else { throw TranscriptError.malformed }
                try segments(list(root["transcript"]),start:"start",duration:"dur",strict:false)
            case .transcription:
                try check(root,id:id,identity:"videoId"); guard lang != nil else { throw TranscriptError.malformed }
                let a = try list(root["cues"]); try requireCount(root["cueCount"],a.count); try requireAggregate(root["text"])
                try segments(a,start:"startMs",duration:"durationMs",scale:1000,strict:false)
            case .scribe:
                let m = try object(root["meta"]); try check(m,id:id,identity:"id"); title = m["title"] as? String ?? ""
                try segments(list(root["segments"]),start:"s",value:"t",duration:"d")
            case .tools:
                guard root["success"] as? Bool == true else { throw TranscriptError.malformed }
                let d = try object(root["data"]); try check(d,id:id,identity:"videoId"); title = d["title"] as? String ?? ""; lang = language(d["language"])
                try requireAggregate(d["fullText"]); try segments(list(d["segments"]),start:"offset",duration:"duration")
            case .sub: try check(root,id:id,identity:"videoId"); try segments(list(root["cues"]),start:"startMs",end:"endMs",scale:1000)
            case .chat:
                if let thumbnail=root["thumbnail"] as? String, let u=URLComponents(string:thumbnail), ["i.ytimg.com","img.youtube.com"].contains(u.host ?? "") {
                    let parts=u.path.split(separator:"/")
                    if parts.count>=2, ["vi","vi_webp"].contains(parts[0]), parts[1] != id { throw TranscriptError.malformed }
                }
                try requireAggregate(root["text"]); try segments(list(root["segments"]),start:"start",duration:"dur")
            case .dig:
                try check(root,id:id,identity:"video_id"); let a = try list(root["segments"]); try requireCount(root["segment_count"],a.count); try requireAggregate(root["text"])
                try segments(a,start:"start",duration:"duration",strict:false)
            case .data:
                guard root["extractor"] as? String == "youtube_transcript_intel", root["charged"] as? Bool == false, root["preview"] as? Bool == true else { throw TranscriptError.malformed }
                let items = try list(root["items"]); try requireCount(root["count"],items.count)
                guard items.count == 1 else { throw TranscriptError.malformed }
                let d = items[0]; try check(d,id:id,identity:"video_id")
                guard d["is_live"] as? Bool == false, Video.parse(d["video_url"] as? String ?? "") == id else { throw TranscriptError.malformed }
                title = d["title"] as? String ?? ""; lang = language(d["language_code"])
                let a = try list(d["segments"]); try requireCount(d["segment_count"],a.count); try requireAggregate(d["transcript_text"])
                try segments(a,start:"start_ms",duration:"duration_ms",scale:1000,strict:false)
            case .yt:
                guard root["success"] as? Bool == true else { throw TranscriptError.malformed }
                let a = try list(root["data"]).filter {$0["videoId"] as? String == id}
                guard a.count == 1 else { throw TranscriptError.malformed }
                let d = a[0]; try check(d,id:id); title = d["title"] as? String ?? ""
                try segments(list(d["transcript"]),start:"offset",strict:false)
            default: throw TranscriptError.malformed
            }
        }
        let output = try text(plain.joined(separator:p == .tube ? " " : "\n"))
        if let aggregate = aggregate, normalized(try text(aggregate)) != normalized(output) { throw TranscriptError.malformed }
        let cleanTitle = String(title.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) }.prefix(500))
        return Transcript(video:id,provider:p,title:cleanTitle.isEmpty ? id : cleanTitle,plain:output,timed:timing ? try text(timed.joined(separator:"\n")) : nil,language:lang,date:Date(),timingAbsent:!timingFieldsSeen)
    }
}
final class NoRedirect: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
}
struct Client {
    static func boundedData(_ session: URLSession, request: URLRequest, limit: Int) async throws -> (Data, URLResponse) {
        #if canImport(FoundationNetworking)
        let (data,response)=try await session.data(for:request)
        guard data.count<=limit else { throw TranscriptError.tooLarge }
        return (data,response)
        #else
        let (bytes,response)=try await session.bytes(for:request)
        guard response.expectedContentLength<=Int64(limit) else { throw TranscriptError.tooLarge }
        var data=Data()
        for try await byte in bytes {
            if data.count>=limit { throw TranscriptError.tooLarge }
            data.append(byte)
        }
        return (data,response)
        #endif
    }
    static func title(_ id:String) async -> String? {
        guard Video.parse(id)==id else { return nil }
        var url=URLComponents(string:"https://www.youtube.com/oembed")!
        url.queryItems=[URLQueryItem(name:"url",value:Video.url(id)),URLQueryItem(name:"format",value:"json")]
        guard let endpoint=url.url else { return nil }
        let config=URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies=false; config.httpCookieStorage=nil; config.urlCache=nil
        config.timeoutIntervalForRequest=5; config.timeoutIntervalForResource=5
        let session=URLSession(configuration:config,delegate:NoRedirect(),delegateQueue:nil)
        defer { session.invalidateAndCancel() }
        guard let (data,response)=try? await boundedData(session,request:URLRequest(url:endpoint),limit:64*1024),
              (response as? HTTPURLResponse)?.statusCode==200,
              let json=(try? JSONSerialization.jsonObject(with:data)) as? [String:Any],let title=json["title"] as? String else { return nil }
        return Transcript.normalizeTitle(title,video:id)
    }
    static func fetch(_ p: Provider, id: String, key: String, timeout: Double, custom: CustomProvider? = nil) async throws -> Transcript {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpCookieStorage = nil
        config.urlCache = nil
        config.timeoutIntervalForRequest = timeout
        config.timeoutIntervalForResource = timeout
        let session = URLSession(configuration:config,delegate:NoRedirect(),delegateQueue:nil)
        defer { session.invalidateAndCancel() }
        var req = try custom.map { try $0.request(id:id,key:key) } ?? Contracts.request(p,id:id,key:key); req.timeoutInterval = timeout
        let (body,response) = try await boundedData(session,request:req,limit:8*1024*1024)
        guard let status = (response as? HTTPURLResponse)?.statusCode else { throw TranscriptError.malformed }
        guard status == 200 else { throw TranscriptError.http(status) }
        try Task.checkCancellation()
        if let custom=custom { return try custom.parse(id:id,body:body,mimeType:response.mimeType) }
        return try Contracts.parse(p,id:id,body:body)
    }
}


// Track each clipboard revision once, even if permission is declined or its contents are invalid.
struct ClipboardObservation {
    private(set) var lastChange: Int?
    func needsInspection(change:Int,enabled:Bool,manualDraft:Bool=false) -> Bool {
        enabled && !manualDraft && lastChange != change
    }
    mutating func begin(change: Int, enabled: Bool) -> Bool {
        guard needsInspection(change:change,enabled:enabled) else { return false }
        lastChange=change
        return true
    }
    mutating func suppress(change: Int) { lastChange=change }
    static func allowsResultCopy(startChange:Int?,currentChange:Int,enabled:Bool,foreground:Bool) -> Bool {
        enabled && foreground && startChange==currentChange
    }
    static func newVideo(in text: String, replacing input: String, manualDraft: Bool = false) -> String? {
        guard !manualDraft, let id=Video.parse(text), Video.parse(input) != id else { return nil }
        return id
    }
}

enum TrashRetention: Int, Codable, CaseIterable {
    case seven = 7, thirty = 30, ninety = 90, never = 0
    var duration: TimeInterval? { self == .never ? nil : Double(rawValue)*86400 }
}

struct DeletedTranscript: Codable, Identifiable, Equatable {
    let id: UUID
    var transcript: Transcript
    let deletedAt: Date
    init(transcript: Transcript, deletedAt: Date) {
        id=UUID(); self.transcript=transcript; self.deletedAt=deletedAt
    }
}

// One atomic document keeps active and deleted entries consistent during migration and restoration.
struct HistoryArchive: Codable, Equatable {
    var history: [Transcript] = []
    var trash: [DeletedTranscript] = []
    var importedTransfers: [UUID]? = nil
    static func decode(_ data: Data) throws -> Self {
        let decoder=JSONDecoder()
        if let archive=try? decoder.decode(Self.self,from:data) { return archive }
        return Self(history:try decoder.decode([Transcript].self,from:data))
    }
    func knownTitle(_ video:String) -> String? {
        history.filter{$0.video==video}.sorted{$0.date==$1.date ? $0.id<$1.id : $0.date>$1.date}.compactMap(\.automaticTitle).first
    }
    func resolved(_ item:Transcript,sharing:Bool) -> Transcript {
        let existing=history.first{$0.id==item.id}
        let inherited=existing ?? (sharing ? history.filter{$0.video==item.video && !($0.manualTitle ?? "").trimmingCharacters(in:.whitespacesAndNewlines).isEmpty}.max { a,b in
            if (a.manualTitleEdited==nil) != (b.manualTitleEdited==nil) { return a.manualTitleEdited==nil }
            if let x=a.manualTitleEdited,let y=b.manualTitleEdited,x != y { return x<y }
            if a.date != b.date { return a.date<b.date }
            return a.id<b.id
        } : nil)
        var next=item
        next.title=(item.titleNeedsLookup==true ? nil : item.automaticTitle) ?? existing?.automaticTitle ?? knownTitle(item.video) ?? item.video
        next.titleNeedsLookup=item.automaticTitle==nil || item.titleNeedsLookup==true ? true : nil
        next.manualTitle=inherited?.manualTitle; next.manualTitleEdited=inherited?.manualTitleEdited
        return next
    }
    mutating func setTitle(_ item:Transcript,value:String?,sharing:Bool,now:Date=Date()) {
        if let value,value.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty { return }
        let title=value.map{String($0.trimmingCharacters(in:.whitespacesAndNewlines).prefix(500))}.flatMap{$0.isEmpty ? nil : $0}
        func matches(_ t:Transcript)->Bool { t.video==item.video && (sharing || t.id==item.id) }
        func update(_ t:inout Transcript) { t.manualTitle=title; t.manualTitleEdited=title==nil ? nil : now }
        for i in history.indices where matches(history[i]) { update(&history[i]) }
        if sharing { for i in trash.indices where matches(trash[i].transcript) { update(&trash[i].transcript) } }
    }
    @discardableResult mutating func recoverKnownTitles() -> Bool {
        let original=history
        for i in history.indices where history[i].automaticTitle==nil {
            if let title=knownTitle(history[i].video) { history[i].title=title; history[i].titleNeedsLookup=true }
        }
        return history != original
    }
    @discardableResult mutating func enrich(_ item:Transcript,title:String) -> Bool {
        guard let title=Transcript.normalizeTitle(title,video:item.video) else { return false }
        let original=self
        for i in history.indices where history[i].id==item.id && history[i].date==item.date {
            history[i].title=title; history[i].titleNeedsLookup=nil
        }
        for i in trash.indices where trash[i].transcript.id==item.id && trash[i].transcript.date==item.date {
            trash[i].transcript.title=title; trash[i].transcript.titleNeedsLookup=nil
        }
        return self != original
    }
    mutating func insert(_ item: Transcript) {
        guard !history.contains(where:{$0.id==item.id && $0.date>item.date}) else { return }
        history.removeAll{$0.id==item.id}
        history.append(item)
        history.sort{$0.date>$1.date}
    }
    mutating func moveToTrash(_ id: String, now: Date = Date()) {
        guard let item=history.first(where:{$0.id==id}) else { return }
        history.removeAll{$0.id==id}
        trash.insert(DeletedTranscript(transcript:item,deletedAt:now),at:0)
    }
    mutating func moveAllToTrash(now: Date = Date()) {
        trash.insert(contentsOf:history.map{DeletedTranscript(transcript:$0,deletedAt:now)},at:0)
        history.removeAll()
    }
    mutating func restore(_ id: UUID) {
        guard let entry=trash.first(where:{$0.id==id}) else { return }
        if !history.contains(where:{$0.id==entry.transcript.id && $0.date>=entry.transcript.date}) {
            insert(entry.transcript)
        }
        trash.removeAll{$0.id==id}
    }
    mutating func deletePermanently(_ id: UUID) { trash.removeAll{$0.id==id} }
    @discardableResult mutating func expire(retention: TrashRetention, now: Date = Date()) -> Bool {
        guard let duration=retention.duration else { return false }
        let count=trash.count
        trash.removeAll{ now.timeIntervalSince($0.deletedAt)>=duration }
        return count != trash.count
    }
    mutating func mergeRecovered(_ saved: Self) {
        var seen=Set<String>()
        history=(history+saved.history).sorted{$0.date>$1.date}.filter{seen.insert($0.id).inserted}
        var deleted=Set<UUID>()
        trash=(trash+saved.trash).sorted{$0.deletedAt>$1.deletedAt}.filter{deleted.insert($0.id).inserted}
        var receipts=Set<UUID>()
        let combined=((importedTransfers ?? [])+(saved.importedTransfers ?? [])).filter{receipts.insert($0).inserted}
        importedTransfers=combined.isEmpty ? nil : Array(combined.suffix(512))
    }
}
