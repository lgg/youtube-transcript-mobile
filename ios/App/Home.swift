import SwiftUI
import UIKit
import UniformTypeIdentifiers
import Combine

private struct TextDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.plainText] }
    var text = ""
    init(_ text: String) { self.text = text }
    init(configuration: ReadConfiguration) throws { text = String(data:configuration.file.regularFileContents ?? Data(),encoding:.utf8) ?? "" }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents:Data(text.utf8)) }
}

private struct TranscriptOutput {
    let text: String
    let filename: String
    init(transcript:Transcript,timed:Bool,text:String) {
        self.text=text
        filename=TranscriptFileName.make(video:transcript.video,title:transcript.displayTitle,timed:timed)
    }
}
private struct SharedTranscriptFile: Identifiable {
    let id=UUID()
    let url: URL
    static func make(_ output:TranscriptOutput) throws -> Self {
        let fm=FileManager.default
        let root=fm.temporaryDirectory.appendingPathComponent("transcript-share",isDirectory:true)
        try fm.createDirectory(at:root,withIntermediateDirectories:true)
        let cutoff=Date().addingTimeInterval(-86400)
        if let directories=try? fm.contentsOfDirectory(at:root,includingPropertiesForKeys:[.contentModificationDateKey]) {
            for directory in directories {
                if let date=try? directory.resourceValues(forKeys:[.contentModificationDateKey]).contentModificationDate,date<cutoff { try? fm.removeItem(at:directory) }
            }
        }
        let directory=root.appendingPathComponent(UUID().uuidString,isDirectory:true)
        try fm.createDirectory(at:directory,withIntermediateDirectories:false)
        let url=directory.appendingPathComponent(output.filename)
        do { try Data(output.text.utf8).write(to:url,options:[.atomic,.completeFileProtectionUntilFirstUserAuthentication]) }
        catch { try? fm.removeItem(at:directory); throw error }
        return Self(url:url)
    }
}
private struct TranscriptShareSheet: UIViewControllerRepresentable {
    let file:SharedTranscriptFile
    func makeUIViewController(context:Context) -> UIActivityViewController {
        UIActivityViewController(activityItems:[file.url],applicationActivities:nil)
    }
    func updateUIViewController(_ controller:UIActivityViewController,context:Context) {}
}
private struct TranscriptFormatPicker: UIViewRepresentable {
    @Binding var timed:Bool
    let availability:TimingAvailability
    let plainTitle:String
    let timedTitle:String
    final class Coordinator:NSObject {
        var selection:Binding<Bool>
        init(_ selection:Binding<Bool>) { self.selection=selection }
        @objc func changed(_ sender:UISegmentedControl) { selection.wrappedValue=sender.selectedSegmentIndex==1 }
    }
    func makeCoordinator() -> Coordinator { Coordinator($timed) }
    func makeUIView(context:Context) -> UISegmentedControl {
        let picker=UISegmentedControl(items:[plainTitle,timedTitle])
        picker.addTarget(context.coordinator,action:#selector(Coordinator.changed(_:)),for:.valueChanged)
        return picker
    }
    func updateUIView(_ picker:UISegmentedControl,context:Context) {
        context.coordinator.selection=$timed
        picker.setTitle(plainTitle,forSegmentAt:0); picker.setTitle(timedTitle,forSegmentAt:1)
        picker.setEnabled(availability != .unavailable,forSegmentAt:1)
        picker.selectedSegmentIndex=timed && availability != .unavailable ? 1 : 0
    }
}

struct Home: View {
    @ObservedObject var model: Model
    let isSelected: Bool
    var links: [MainDestination] = []
    var navigate: (MainDestination)->Void = {_ in}
    var openCopySettings: () -> Void = {}
    @State private var editingTitle: Transcript?
    @State private var titleDraft=""
    @State private var timed = false
    @State private var page = 0
    @State private var export = false
    @State private var exportSnapshot: TranscriptOutput?
    @State private var sharedFile: SharedTranscriptFile?
    @State private var feedback = CopyFeedbackState<TranscriptCopyTarget>()
    private var copied: Bool {
        guard let transcript=model.result else { return false }
        return feedback.target==TranscriptCopyTarget(transcript,timed:timed,text:output)
    }
    @State private var copyTask: Task<Void,Never>?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @FocusState private var inputFocused: Bool
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.locale) private var locale
    private var output: String { guard let t = model.result else { return "" }; return timed ? t.usableTimedText ?? "" : t.plain }
    private var canOutput: Bool { !output.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty }
    private var chunks: [String] {
        let text = output
        var pages:[String] = []; var start = text.startIndex
        while start < text.endIndex { let end = text.index(start,offsetBy:12000,limitedBy:text.endIndex) ?? text.endIndex; pages.append(String(text[start..<end])); start=end }
        return pages
    }
    private var empty: Bool { model.result == nil && !model.busy }

    private var emptySpace: some View {
        Spacer(minLength: 0).contentShape(Rectangle()).onTapGesture { inputFocused=false }
    }

    @ViewBuilder private var heading: some View {
        HStack(spacing: 10) {
            Image(systemName:"text.bubble.fill").font(.title2)
            Text("YouTube Transcript").font(.title2.bold())
        }.frame(maxWidth:.infinity).onTapGesture { inputFocused=false }
        Text("Turn YouTube captions into text")
            .foregroundStyle(.secondary).multilineTextAlignment(.center).frame(maxWidth:.infinity)
    }

    private var inputField: some View {
        HStack {
            TextField("YouTube link or video ID",text:Binding(get:{model.input},set:model.setManualInput))
                .textInputAutocapitalization(.never).autocorrectionDisabled()
                .keyboardType(.URL).submitLabel(.go).focused($inputFocused)
                .onSubmit { inputFocused=false; model.run() }
            if !model.input.isEmpty {
                Button { model.clearInput(); inputFocused=false } label: {
                    Image(systemName:"xmark.circle.fill").foregroundStyle(.secondary)
                }.accessibilityLabel("Clear")
            }
            Button { model.manualPaste(); inputFocused=false } label: {
                Image(systemName:"clipboard")
            }.accessibilityLabel("Paste")
        }.padding(12).background(Color(uiColor:.secondarySystemBackground),in:RoundedRectangle(cornerRadius:14))
    }

    private var activeSource: String {
        guard model.chain else { return model.name(model.selected) }
        let profile=model.profiles.first{$0.id==model.activeProfile}
        return profile?.name.isEmpty == false ? (profile?.name ?? "") : model.translate("Default profile")
    }

    private var providerSelection: some View {
        Menu {
            Section("Fallback profile") {
                ForEach(model.profiles) { profile in
                    Button { inputFocused=false; model.selectQuickProfile(profile.id) } label: {
                        let name=profile.name.isEmpty ? model.translate("Default profile") : profile.name
                        if model.chain && model.activeProfile==profile.id { Label(name,systemImage:"checkmark") }
                        else { Text(name) }
                    }.accessibilityAddTraits(model.chain && model.activeProfile==profile.id ? .isSelected : [])
                }
            }
            Section("Provider") {
                ForEach(model.catalog) { provider in
                    Button { inputFocused=false; model.selectQuickProvider(provider) } label: {
                        if !model.chain && model.selected==provider { Label(model.name(provider),systemImage:"checkmark") }
                        else { Text(model.name(provider)) }
                    }.accessibilityAddTraits(!model.chain && model.selected==provider ? .isSelected : [])
                }
            }
        } label: {
            HStack(spacing:8) {
                VStack(alignment:.leading,spacing:3) {
                    (model.chain ? Text("Fallback · \(model.order.count) providers") : Text("Provider")).font(.caption).foregroundStyle(.secondary)
                    Text(activeSource).font(.subheadline.weight(.medium)).lineLimit(2)
                }
                Spacer(minLength:8)
                Image(systemName:"chevron.up.chevron.down").font(.caption.weight(.semibold))
            }.frame(maxWidth:.infinity,minHeight:44,alignment:.leading)
                .padding(.horizontal,12)
                .background(Color(uiColor:.secondarySystemBackground),in:RoundedRectangle(cornerRadius:12))
        }
        .accessibilityLabel(model.chain ? Text("Fallback profile") : Text("Provider"))
        .accessibilityValue(Text(activeSource))
    }

    @ViewBuilder private var requestControls: some View {
        if model.busy {
            HStack { ProgressView(); Text(model.status); Spacer(); Button("Cancel") { model.cancel() } }
        } else if model.result == nil {
            Button { inputFocused=false; model.run(); page=0; timed=false } label: {
                Label("Get transcript",systemImage:"text.bubble").font(.headline).padding(.horizontal,18).padding(.vertical,4)
            }.buttonStyle(.borderedProminent).tint(.primary).foregroundColor(Color(uiColor:.systemBackground))
                .disabled(model.input.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
                .frame(maxWidth:.infinity)
            if model.automationCopy {
                Text("The result will be automatically copied to the clipboard when ready.").font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center).frame(maxWidth:.infinity)
            } else {
                let hint=model.translate("The result will be displayed when ready. Enable automatic clipboard copying in [Settings](transcript-settings://copy)")
                Text((try? AttributedString(markdown:hint)) ?? AttributedString(hint))
                    .font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center).frame(maxWidth:.infinity)
                    .environment(\.openURL,OpenURLAction { url in
                        guard url.absoluteString=="transcript-settings://copy" else { return .discarded }
                        inputFocused=false; openCopySettings(); return .handled
                    })
            }
        }
        if !model.busy && !model.status.isEmpty {
            Text(model.status).foregroundStyle(.secondary).font(.footnote)
        }
    }

    private func resultHeader(_ transcript: Transcript) -> some View {
        let source = transcript.providerName ?? model.name(transcript.provider)
        let language = transcript.language.map { " · " + $0 } ?? ""
        return VStack(alignment:.leading,spacing:4) {
            HStack(spacing:4) {
                Button { titleDraft=transcript.displayTitle; editingTitle=transcript } label: {
                    Image(systemName:"pencil").foregroundStyle(.secondary).frame(width:44,height:44)
                }.buttonStyle(.plain).accessibilityLabel("Edit video title").disabled(model.historyReadFailed)
                Text(transcript.displayTitle).font(.title3.bold())
                    .frame(maxWidth:.infinity,alignment:.leading)
                    .fixedSize(horizontal:false,vertical:true)
                    .accessibilityAddTraits(.isHeader)
            }
            HStack(alignment:.center,spacing:8) {
                VStack(alignment:.leading,spacing:4) {
                    Text(source + language).font(.subheadline).foregroundStyle(.secondary)
                    (Text("Retrieved") + Text(" · "+historyTimestamp(transcript.date,locale:locale))).font(.caption).foregroundStyle(.secondary)
                }.frame(maxWidth:.infinity,alignment:.leading)
                Button { inputFocused=false; model.run(refresh:true) } label: {
                    Label("Refresh",systemImage:"arrow.clockwise")
                        .font(.footnote.weight(.medium)).foregroundStyle(.secondary)
                        .padding(.horizontal,6).frame(minHeight:44)
                        .contentShape(Rectangle())
                }.buttonStyle(.plain).disabled(model.busy)
            }
        }
    }

    @ViewBuilder private func formatControls(_ transcript: Transcript) -> some View {
        TranscriptFormatPicker(timed:$timed,availability:transcript.timingAvailability,
                               plainTitle:model.translate("Plain"),timedTitle:model.translate("Timestamps"))
            .frame(height:34).onChange(of:timed) { _ in page=0; resetCopyFeedback() }
        if transcript.timingAvailability == .unavailable {
            Text("Timestamps are unavailable for this transcript.").font(.footnote).foregroundStyle(.secondary)
        } else if transcript.timingAvailability == .unknown && timed {
            Text("Timestamp availability could not be verified.").font(.footnote).foregroundStyle(.secondary)
        }
    }

    private var copyAnimation: Animation? { reduceMotion ? nil : .easeInOut(duration:0.18) }

    private func resetCopyFeedback() {
        copyTask?.cancel(); copyTask=nil
        withAnimation(copyAnimation) { feedback.reset() }
    }

    private func copyResult() {
        copyTask?.cancel(); copyTask=nil
        guard let transcript=model.result else { resetCopyFeedback(); return }
        let target=TranscriptCopyTarget(transcript,timed:timed,text:output)
        let success=model.copyText(target.text)
        withAnimation(copyAnimation) { feedback.record(target,succeeded:success) }
        guard success else {
            model.status=model.translate("Could not copy transcript.")
            UIAccessibility.post(notification:.announcement,argument:model.status)
            return
        }
        if model.status == model.translate("Could not copy transcript.") { model.status="" }
        UIAccessibility.post(notification:.announcement,argument:model.translate("Copied"))
        let token=feedback.generation
        copyTask=Task { @MainActor in
            do { try await Task.sleep(nanoseconds:1_400_000_000) } catch { return }
            guard !Task.isCancelled,feedback.generation==token else { return }
            withAnimation(copyAnimation) { feedback.expire(token) }
            copyTask=nil
        }
    }

    private func resultActions(_ transcript: Transcript) -> some View {
        HStack(spacing:8) {
            Button(action:copyResult) {
                ZStack {
                    Label("Copy",systemImage:"doc.on.doc").opacity(copied ? 0 : 1).accessibilityHidden(true)
                    if copied {
                        Image(systemName:"checkmark").font(.body.weight(.semibold))
                            .transition(reduceMotion ? .identity : .opacity.combined(with:.scale(scale:0.85)))
                            .accessibilityHidden(true)
                    }
                }.frame(maxWidth:.infinity)
            }.accessibilityLabel("Copy").accessibilityValue(copied ? Text("Copied") : Text(""))
            Button {
                exportSnapshot=TranscriptOutput(transcript:transcript,timed:timed,text:output); export=true
            } label: { Label("Save",systemImage:"square.and.arrow.down").frame(maxWidth:.infinity) }
            Button {
                do { sharedFile=try SharedTranscriptFile.make(TranscriptOutput(transcript:transcript,timed:timed,text:output)) }
                catch { model.status=model.translate("Could not share transcript.") }
            } label: { Label("Share",systemImage:"square.and.arrow.up").frame(maxWidth:.infinity) }
        }.buttonStyle(.bordered).controlSize(.regular).disabled(!canOutput)
    }

    @ViewBuilder private var resultPages: some View {
        let pages = chunks
        if !pages.isEmpty {
            Text(pages[min(page,pages.count-1)]).font(.body).lineSpacing(5).textSelection(.enabled)
                .frame(maxWidth:.infinity,alignment:.leading).padding(14)
                .background(Color(uiColor:.secondarySystemBackground),in:RoundedRectangle(cornerRadius:16))
            if pages.count > 1 {
                HStack {
                    Button("Previous") { page=max(0,page-1) }.disabled(page==0)
                    Spacer()
                    Text("\(page+1) / \(pages.count)").font(.caption)
                    Spacer()
                    Button("Next") { page=min(pages.count-1,page+1) }.disabled(page+1>=pages.count)
                }
            }
        }
    }

    @ViewBuilder private func resultSection(_ transcript: Transcript) -> some View {
        Divider()
        resultHeader(transcript)
        formatControls(transcript)
        resultActions(transcript)
        resultPages
    }

    private func scrollContent(height: CGFloat) -> some View {
        VStack(alignment:.leading,spacing:18) {
            if empty { emptySpace }
            if model.result == nil { heading }
            inputField
            providerSelection
            requestControls
            if let transcript = model.result { resultSection(transcript) }
            if empty { emptySpace }
        }.frame(minHeight:max(0,height-32)).padding()
            .background(Color.clear.contentShape(Rectangle()).onTapGesture { inputFocused=false })
    }

    private var navigationContent: some View {
        NavigationStack {
            GeometryReader { geometry in
                ScrollView { scrollContent(height:geometry.size.height) }
                    .scrollDismissesKeyboard(.interactively)
            }.navigationTitle(model.result==nil ? Text("") : Text("Transcript")).navigationBarTitleDisplayMode(.inline)
            .toolbar(.visible,for:.navigationBar)
            .toolbar {
                ToolbarItemGroup(placement:.navigationBarTrailing) { DestinationActions(destinations:links,open:navigate) }
                ToolbarItemGroup(placement:.keyboard) { Spacer(); Button("Done") { inputFocused=false } }
            }
        }
    }

    private var exportContent: some View {
        navigationContent.fileExporter(isPresented:$export,document:TextDocument(exportSnapshot?.text ?? ""),contentType:.plainText,defaultFilename:exportSnapshot?.filename ?? "YouTube-transcript.txt") { r in
            if case .failure(let e) = r { model.status=e.localizedDescription }
            exportSnapshot=nil
        }
        .sheet(item:$sharedFile) { file in TranscriptShareSheet(file:file) }
        .sheet(item:$editingTitle) { item in
            NavigationStack {
                Form {
                    TextField("Video title",text:$titleDraft)
                    Button("Reset to automatic title") { model.editTitle(item,value:nil); editingTitle=nil }
                }.navigationTitle("Edit video title").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement:.cancellationAction) { Button("Cancel") { editingTitle=nil } }
                    ToolbarItem(placement:.confirmationAction) { Button("Save") { model.editTitle(item,value:titleDraft); editingTitle=nil }.disabled(titleDraft.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty) }
                }
            }
        }
    }

    var body: some View {
        exportContent
        .onChange(of:model.result.map { TranscriptCopyTarget($0,timed:false,text:$0.plain) }) { _ in resetCopyFeedback(); page=0; timed=false; inputFocused=false }
        .onChange(of:model.busy) { active in
            if active { resetCopyFeedback(); inputFocused=false; page=0; timed=false }
            else if isSelected && scenePhase == .active { model.inspectClipboard() }
        }
        .onAppear { if isSelected && scenePhase == .active { model.inspectClipboard() } }
        .onDisappear { resetCopyFeedback(); model.suspendClipboardInspection() }
        .onChange(of:isSelected) { selected in
            if selected && scenePhase == .active { model.inspectClipboard() }
            else { resetCopyFeedback(); model.suspendClipboardInspection() }
        }
        .onChange(of:scenePhase) { phase in
            if phase == .active && isSelected { model.inspectClipboard() }
            else { resetCopyFeedback(); model.suspendClipboardInspection() }
        }
        .onReceive(NotificationCenter.default.publisher(for:UIApplication.didBecomeActiveNotification)) { _ in
            if isSelected { model.inspectClipboard() }
        }
        .onReceive(NotificationCenter.default.publisher(for:UIPasteboard.changedNotification)) { _ in
            if isSelected && scenePhase == .active { model.inspectClipboard() }
        }
    }
}
