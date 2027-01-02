import UIKit
import SwiftUI
import UniformTypeIdentifiers

final class ShareViewController: UIViewController {
    private var inputTask: Task<Void,Never>?
    override func viewDidLoad() {
        super.viewDidLoad()
        let providers=(extensionContext?.inputItems as? [NSExtensionItem] ?? []).flatMap{$0.attachments ?? []}
        inputTask=Task { @MainActor [weak self] in
            var videos=Set<String>()
            for provider in providers {
                if Task.isCancelled { return }
                if let url=await Self.load(provider,type:.url), let id=Video.parse(url) { videos.insert(id) }
                else if let text=await Self.load(provider,type:.plainText), let id=Video.parse(text) { videos.insert(id) }
            }
            guard let self, !Task.isCancelled else { return }
            let host=UIHostingController(rootView:ShareTranscriptView(video:videos.count==1 ? videos.first : nil,
                finish:{ [weak self] text in
                    let items: [NSExtensionItem]?
                    if let text {
                        let item=NSExtensionItem()
                        item.attachments=[NSItemProvider(object:text as NSString)]
                        items=[item]
                    } else { items=nil }
                    self?.extensionContext?.completeRequest(returningItems:items)
                }))
            self.addChild(host)
            host.view.translatesAutoresizingMaskIntoConstraints=false
            self.view.addSubview(host.view)
            NSLayoutConstraint.activate([
                host.view.leadingAnchor.constraint(equalTo:self.view.leadingAnchor),
                host.view.trailingAnchor.constraint(equalTo:self.view.trailingAnchor),
                host.view.topAnchor.constraint(equalTo:self.view.topAnchor),
                host.view.bottomAnchor.constraint(equalTo:self.view.bottomAnchor)
            ])
            host.didMove(toParent:self)
        }
    }
    deinit { inputTask?.cancel() }

    private static func load(_ provider: NSItemProvider,type: UTType) async -> String? {
        guard provider.hasItemConformingToTypeIdentifier(type.identifier) else { return nil }
        return await withCheckedContinuation { continuation in
            provider.loadItem(forTypeIdentifier:type.identifier,options:nil) { item,_ in
                let value: String?
                if let url=item as? URL { value=url.absoluteString }
                else if let text=item as? String { value=text }
                else { value=nil }
                continuation.resume(returning:value.flatMap{$0.utf16.count<=32768 ? $0 : nil})
            }
        }
    }
}

private struct HistoryTransferDocument:FileDocument {
    static var readableContentTypes:[UTType] { [.json] }
    let bytes:Data
    init(_ bytes:Data) { self.bytes=bytes }
    init(configuration:ReadConfiguration) throws {
        guard let bytes=configuration.file.regularFileContents else { throw TranscriptError.malformed }
        _=try HistoryTransfer.decode(bytes); self.bytes=bytes
    }
    func fileWrapper(configuration:WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents:bytes) }
}
private struct ShareTranscriptView: View {
    let video: String?
    let finish: (String?)->Void
    @State private var task: Task<Void,Never>?
    @State private var result: Transcript?
    @State private var status=""
    @State private var busy=false
    @State private var timed=false
    @AppStorage("shareAutoFetch") private var autoFetch=false
    @AppStorage("shareEnabled") private var enabled=true
    @State private var autoStarted=false
    @State private var transfer:HistoryTransfer?
    @State private var deliveredToInbox=false
    @State private var exportHistory=false
    @State private var historyDocument:HistoryTransferDocument?
    @State private var historyMessage=""

    private var text: String { timed ? result?.usableTimedText ?? "" : result?.plain ?? "" }
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment:.leading,spacing:16) {
                    if let video {
                        Text(Video.url(video)).font(.caption).foregroundStyle(.secondary).textSelection(.enabled)
                        Text("Share extension uses public, keyless providers. For your saved provider profile, use the app or its Shortcuts action.").font(.caption)
                        Toggle("Allow retrieval in share extension",isOn:$enabled)
                        Toggle("Automatically retrieve on share",isOn:$autoFetch).disabled(!enabled)
                        if busy { ProgressView(); Text(status).font(.caption) }
                        else if let result {
                            Toggle("Include timestamps",isOn:$timed).disabled(result.timingAvailability == .unavailable)
                            if result.timingAvailability == .unavailable { Text("Timestamps are unavailable for this transcript.").font(.caption).foregroundStyle(.secondary) }
                            if result.timingAvailability == .unknown && timed { Text("Timestamp availability could not be verified.").font(.caption).foregroundStyle(.secondary) }
                            Text(String(text.prefix(12_000))).textSelection(.enabled)
                            if text.count>12_000 { Text("Preview only. Copy returns the complete text.").font(.caption).foregroundStyle(.secondary) }
                            Button("Copy full transcript") { UIPasteboard.general.string=text; finish(text) }.buttonStyle(.borderedProminent).disabled(text.isEmpty)
                            Button("Return text") { finish(text) }.disabled(text.isEmpty)
                            if deliveredToInbox {
                                Label("Saved for import into app history.",systemImage:"checkmark.circle").font(.caption).foregroundStyle(.secondary)
                            } else if let transfer {
                                Text("Shared history is unavailable with this installation. Save a history file and import it from History in the app.").font(.caption).foregroundStyle(.secondary)
                                Button {
                                    do { historyDocument=HistoryTransferDocument(try transfer.encoded()); exportHistory=true }
                                    catch { historyMessage=String(localized:"Could not export history file.") }
                                } label: { Label("Save history file",systemImage:"square.and.arrow.down") }.buttonStyle(.bordered)
                            }
                            if !historyMessage.isEmpty { Text(historyMessage).font(.caption).foregroundStyle(.secondary) }
                        } else {
                            Button("Get YouTube Transcript") { fetch(video) }.buttonStyle(.borderedProminent).disabled(!enabled)
                            if !status.isEmpty { Text(status).foregroundStyle(.secondary) }
                        }
                    } else { Text("Invalid or ambiguous YouTube link.") }
                }.frame(maxWidth:.infinity,alignment:.leading).padding()
            }
            .navigationTitle("YT Transcript")
            .toolbar { ToolbarItem(placement:.cancellationAction) { Button("Close") { task?.cancel(); finish(nil) } } }
        }.fileExporter(isPresented:$exportHistory,document:historyDocument,contentType:.json,
                       defaultFilename:transfer.map { String(TranscriptFileName.make(video:$0.transcript.video,title:$0.transcript.displayTitle,timed:false).dropLast(4))+"-history.json" } ?? "YouTube-history.json") { result in
            if case .failure = result { historyMessage=String(localized:"Could not export history file.") }
            else { historyMessage=String(localized:"Import the saved file from History in the app.") }
            historyDocument=nil
        }.onAppear {
            if !autoStarted, enabled, autoFetch, let video { autoStarted=true; fetch(video) }
        }.onChange(of:enabled) { value in
            if !value { task?.cancel(); result=nil; transfer=nil; timed=false }
        }
         .onDisappear { task?.cancel() }
    }

    private func fetch(_ video: String) {
        guard enabled,!busy else { return }
        busy=true; status=""; transfer=nil; deliveredToInbox=false; historyMessage=""; timed=false
        task=Task { @MainActor in
            defer { busy=false; task=nil }
            do {
                let item=try await fetchTranscript(id:video,
                    selection:FetchSelection(sources:Provider.recommended,perProviderTimeout:15),
                    custom:[],totalTimeout:60,key:{_ in ""},onAttempt:{ status=$0.rawValue+"…" })
                try Task.checkCancellation()
                guard enabled else { return }
                let handoff=HistoryTransfer(transcript:item)
                transfer=handoff
                if let root=SharedHistoryInbox.root() {
                    do { try SharedHistoryInbox.deposit(handoff,root:root); deliveredToInbox=true }
                    catch { deliveredToInbox=false }
                }
                result=item
            } catch {
                if !Task.isCancelled { status=error.localizedDescription }
            }
        }
    }
}
