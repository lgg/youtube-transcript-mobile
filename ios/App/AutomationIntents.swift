import AppIntents
import Foundation

@available(iOS 16.0, *)
enum IntentOutputFormat: String, AppEnum {
    case text,timed,json
    static var typeDisplayRepresentation = TypeDisplayRepresentation(name:"Output format")
    static var caseDisplayRepresentations: [Self:DisplayRepresentation] = [.text:"Plain text",.timed:"Timestamped text",.json:"JSON"]
    var format: AutomationFormat { AutomationFormat(rawValue:rawValue)! }
}

@available(iOS 16.0, *)
struct GetTranscriptIntent: AppIntent {
    static var title: LocalizedStringResource = "Get YouTube Transcript"
    static var description = IntentDescription("Get existing YouTube captions as text.")
    static var openAppWhenRun = false

    @Parameter(title:"YouTube URL or video ID") var video: String
    @Parameter(title:"Output format",default:.text) var outputFormat: IntentOutputFormat
    @Parameter(title:"Save to history",default:true) var saveHistory: Bool
    @Parameter(title:"Provider (optional)") var provider: String?
    @Parameter(title:"Profile (optional)") var profile: String?
    @Parameter(title:"Timeout in seconds",default:90) var timeout: Int

    static var parameterSummary: some ParameterSummary {
        Summary("Get transcript for \(\.$video)") {
            \.$outputFormat
            \.$saveHistory
            \.$provider
            \.$profile
            \.$timeout
        }
    }

    @MainActor func perform() async throws -> some IntentResult & ReturnsValue<String> {
        guard let id=Video.parse(video), video.utf16.count<=32768, (1...900).contains(timeout),
              provider==nil || profile==nil else { throw TranscriptError.invalid }
        let request=AutomationRequest(video:id,format:outputFormat.format,
            provider:provider,profile:profile,timeout:timeout,saveHistory:saveHistory)
        let text=try await Model.shared.performIntent(request)
        return .result(value:text)
    }
}

@available(iOS 16.0, *)
struct TranscriptShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent:GetTranscriptIntent(),phrases:[
            "Get a YouTube transcript with \(.applicationName)",
            "Retrieve captions with \(.applicationName)"
        ],shortTitle:"Get YouTube Transcript",systemImageName:"text.bubble")
    }
}
