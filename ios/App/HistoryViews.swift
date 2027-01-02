import SwiftUI
import UIKit
import UniformTypeIdentifiers

func historyTimestamp(_ date:Date,locale:Locale = .current) -> String {
    let formatter=DateFormatter()
    formatter.locale=locale; formatter.dateStyle = .medium; formatter.timeStyle = .none
    let day=formatter.string(from:date)
    formatter.dateStyle = .none; formatter.timeStyle = .short
    if let format=DateFormatter.dateFormat(fromTemplate:"jmm",options:0,locale:.autoupdatingCurrent) { formatter.dateFormat=format }
    return day+" · "+formatter.string(from:date)
}

struct HistoryView: View {
    @Environment(\.locale) private var locale
    @ObservedObject var model: Model
    var open: () -> Void
    var isSelected: Bool = true
    var links: [MainDestination] = []
    var navigate: (MainDestination)->Void = {_ in}
    @State private var search = ""
    @State private var confirmClear = false
    @State private var importFile=false
    @State private var feedback=CopyFeedbackState<TranscriptCopyTarget>()
    @State private var copyFailure: TranscriptCopyTarget?
    @State private var copyTask: Task<Void,Never>?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase
    private var copyAnimation: Animation? { reduceMotion ? nil : .easeInOut(duration:0.18) }

    private func resetCopyFeedback() {
        copyTask?.cancel(); copyTask=nil; copyFailure=nil
        withAnimation(copyAnimation) { feedback.reset() }
    }

    private func copyRow(_ target: TranscriptCopyTarget) {
        copyTask?.cancel(); copyTask=nil
        let success=model.copyText(target.text)
        withAnimation(copyAnimation) { feedback.record(target,succeeded:success) }
        copyFailure=success ? nil : target
        guard success else {
            UIAccessibility.post(notification:.announcement,argument:model.translate("Could not copy transcript."))
            return
        }
        UIAccessibility.post(notification:.announcement,argument:model.translate("Copied"))
        if !reduceMotion { UIImpactFeedbackGenerator(style:.light).impactOccurred() }
        let token=feedback.generation
        copyTask=Task { @MainActor in
            do { try await Task.sleep(nanoseconds:1_400_000_000) } catch { return }
            guard !Task.isCancelled,feedback.generation==token else { return }
            withAnimation(copyAnimation) { feedback.expire(token) }
            copyTask=nil
        }
    }
    private var filtered: [Transcript] {
        guard !search.isEmpty else { return model.history }
        return model.history.filter { transcript in
            let provider = transcript.providerName ?? model.name(transcript.provider)
            return [transcript.displayTitle,transcript.video,provider,transcript.plain]
                .joined(separator:" ").localizedCaseInsensitiveContains(search)
        }
    }

    private var pending: [TranscriptWork] {
        model.workLedger.pending.filter { $0.saveHistory && (search.isEmpty || $0.video.localizedCaseInsensitiveContains(search)) }
    }

    private var failed: [FailedTranscriptWork] {
        model.workLedger.failed.filter { search.isEmpty || $0.work.video.localizedCaseInsensitiveContains(search) }
    }

    private var callbacks: [DeferredTranscriptCompletion] {
        model.workLedger.deferred.filter { search.isEmpty || $0.event.request.video.localizedCaseInsensitiveContains(search) }
    }

    @ViewBuilder private var storageWarnings: some View {
        if model.historyReadFailed || model.historyWriteFailed {
            Section {
                Text(model.historyReadFailed ? LocalizedStringKey("History could not be read. The saved file has not been overwritten.") : LocalizedStringKey("Could not save history."))
                Button("Retry") { model.retryHistory() }
            }
        }
        if model.workReadFailed || model.workWriteFailed {
            Section {
                Text("Could not save pending transcriptions.").foregroundStyle(.secondary)
                Button("Retry") { model.retryWorkStorage() }
            }
        }
        if !model.historyTransferMessage.isEmpty { Text(model.historyTransferMessage).font(.footnote).foregroundStyle(.secondary) }
    }

    @ViewBuilder private var pendingSection: some View {
        if !pending.isEmpty {
            Section("In progress") {
                ForEach(pending) { work in
                    HStack {
                        ProgressView()
                        VStack(alignment:.leading) {
                            Text(work.video).font(.headline)
                            Text(model.workStatuses[work.id] ?? model.translate("Queued")).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button("Cancel") { model.cancelJob(work.id) }.buttonStyle(.borderless)
                    }
                }
            }
        }
    }

    @ViewBuilder private var failedSection: some View {
        if !failed.isEmpty {
            Section("Interrupted or failed") {
                ForEach(failed) { failure in
                    VStack(alignment:.leading,spacing:6) {
                        Text(failure.work.video).font(.headline)
                        Text(model.translate(failure.message)).font(.caption).foregroundStyle(.secondary)
                        HStack {
                            Button("Retry") { model.retryFailedWork(failure.id) }.buttonStyle(.borderless)
                            Spacer()
                            Button("Dismiss",role:.destructive) { model.removeFailedWork(failure.id) }.buttonStyle(.borderless).tint(.red)
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder private var callbackSection: some View {
        if !callbacks.isEmpty {
            Section("Deferred callbacks") {
                ForEach(callbacks) { callback in
                    HStack {
                        Text(callback.event.request.video).font(.caption)
                        Spacer()
                        Button("Deliver result") { model.deliverDeferred(callback.id) }.buttonStyle(.borderless)
                        Button("Dismiss",role:.destructive) { model.dismissDeferred(callback.id) }.buttonStyle(.borderless).tint(.red)
                    }
                }
            }
        }
    }

    private func transcriptRow(_ t: Transcript) -> some View {
        let provider = t.providerName ?? model.name(t.provider)
        let date = historyTimestamp(t.date,locale:locale)
        let target=TranscriptCopyTarget(t,timed:false,text:t.plain)
        let copied=feedback.target==target
        let failed=copyFailure==target
        return HStack(alignment:.center,spacing:12) {
            Button { copyRow(target) } label: {
                ZStack {
                    Image(systemName:"doc.on.doc").opacity(copied ? 0 : 1)
                    if copied {
                        Image(systemName:"checkmark").foregroundStyle(Color.green)
                            .transition(reduceMotion ? .identity : .opacity.combined(with:.scale(scale:0.85)))
                    }
                }.font(.system(size:17,weight:.semibold))
                    .frame(width:44,height:44)
                    .background(Color(uiColor:.tertiarySystemFill),in:RoundedRectangle(cornerRadius:12))
            }.buttonStyle(.borderless).accessibilityLabel("Copy transcript")
                .accessibilityValue(copied ? Text("Copied") : failed ? Text("Could not copy transcript.") : Text(""))
            Button {
                model.openHistory(t); open()
            } label: {
                VStack(alignment:.leading,spacing:5) {
                    Text(t.displayTitle).font(.headline).lineLimit(2)
                    Text(t.plain).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
                    Text(date + " · " + provider).font(.caption).foregroundStyle(.secondary).lineLimit(1).truncationMode(.tail)
                    if failed { Text("Could not copy transcript.").font(.caption).foregroundStyle(.secondary) }
                }.frame(maxWidth:.infinity,alignment:.leading).contentShape(Rectangle())
            }.buttonStyle(.borderless)
        }.padding(.vertical,4)
        .swipeActions(edge:.trailing,allowsFullSwipe:true) {
            Button { withAnimation(.easeInOut(duration:0.25)) { model.trashItem(t.id) } } label: {
                Label("Move to Trash",systemImage:"trash.fill")
            }.tint(.red).disabled(model.historyReadFailed)
        }
    }

    private var historyList: some View {
        List {
            storageWarnings
            pendingSection
            failedSection
            callbackSection
            if filtered.isEmpty && pending.isEmpty && failed.isEmpty { Text(search.isEmpty ? LocalizedStringKey("No transcripts yet") : LocalizedStringKey("No matching transcripts")).foregroundStyle(.secondary) }
            ForEach(filtered) { t in transcriptRow(t) }
        }
    }

    var body: some View {
        NavigationStack {
            historyList.searchable(text:$search,prompt:Text("Search history")).navigationTitle("History")
            .toolbar {
                ToolbarItemGroup(placement:.navigationBarTrailing) {
                    DestinationActions(destinations:links,open:navigate)
                    NavigationLink { TrashView(model:model) } label: {
                        Image(systemName:model.trash.isEmpty ? "trash" : "trash.fill")
                    }.accessibilityLabel("Trash")
                    Menu {
                        Button { importFile=true } label: { Label("Import shared transcript",systemImage:"square.and.arrow.down") }
                        Button(role:.destructive) { confirmClear=true } label: { Label("Move all to Trash",systemImage:"trash") }.tint(.red)
                            .disabled(model.history.isEmpty || model.historyReadFailed)
                    } label: { Image(systemName:"ellipsis.circle") }
                }
            }
            .confirmationDialog("Move all history to Trash?",isPresented:$confirmClear,titleVisibility:.visible) {
                Button("Move all to Trash",role:.destructive) {withAnimation{model.clearHistory()}}
            } message: { Text("You can restore deleted transcripts from Trash.") }
            .fileImporter(isPresented:$importFile,allowedContentTypes:[.json]) { result in
                switch result { case .success(let url):model.importHistoryFile(url); case .failure:model.reportHistoryImportError() }
            }
            .onAppear { model.expireTrash(); model.importSharedHistory(); if isSelected { model.recoverHistoryTitles() } }
            .onDisappear { resetCopyFeedback() }
            .onChange(of:isSelected) { if !$0 { resetCopyFeedback() } else { model.recoverHistoryTitles() } }
            .onChange(of:scenePhase) { if $0 != .active { resetCopyFeedback() } }
        }
    }
}

struct TrashView: View {
    @Environment(\.locale) private var locale
    @ObservedObject var model: Model
    @State private var confirmEmpty=false
    @State private var pendingDelete: DeletedTranscript?
    @State private var confirmDelete=false
    var body: some View {
        List {
            if model.historyReadFailed || model.historyWriteFailed {
                Section {
                    Text(model.historyReadFailed ? LocalizedStringKey("History could not be read. The saved file has not been overwritten.") : LocalizedStringKey("Could not save history."))
                    Button("Retry") { model.retryHistory() }
                }
            }
            if model.trash.isEmpty {
                VStack(spacing:10) {
                    Image(systemName:"trash").font(.largeTitle).foregroundStyle(.secondary)
                    Text("Trash is empty").font(.headline)
                }.frame(maxWidth:.infinity).padding(.vertical,30)
            }
            Section {
                ForEach(model.trash) { entry in
                    VStack(alignment:.leading,spacing:6) {
                        Text(entry.transcript.displayTitle).font(.headline).lineLimit(2)
                        Text(entry.transcript.plain).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
                        (Text("Deleted") + Text(" · "+historyTimestamp(entry.deletedAt,locale:locale))).font(.caption).foregroundStyle(.secondary)
                        HStack {
                            Button { withAnimation { model.restoreItem(entry.id) } } label: { Label("Restore",systemImage:"arrow.uturn.backward") }.buttonStyle(.borderless).tint(.primary)
                            Spacer()
                            Button { pendingDelete=entry; confirmDelete=true } label: { Image(systemName:"trash.fill").frame(minWidth:44,minHeight:44) }.buttonStyle(.borderless).tint(.red).accessibilityLabel("Delete permanently")
                        }.disabled(model.historyReadFailed)
                    }.padding(.vertical,4)
                    .swipeActions(edge:.trailing,allowsFullSwipe:false) {
                        Button { pendingDelete=entry; confirmDelete=true } label: { Label("Delete permanently",systemImage:"trash.fill") }.tint(.red).disabled(model.historyReadFailed)
                    }
                }
            } footer: {
                if model.trashRetention == .never { Text("Automatic deletion is off.") }
                else { Text("Items are permanently removed \(model.trashRetention.rawValue) days after their own deletion date.") }
            }
        }.navigationTitle("Trash")
        .toolbar {
            Button("Empty Trash",role:.destructive) { confirmEmpty=true }.disabled(model.trash.isEmpty || model.historyReadFailed).tint(.red)
        }
        .confirmationDialog("Permanently empty Trash?",isPresented:$confirmEmpty,titleVisibility:.visible) {
            Button("Empty Trash",role:.destructive) {withAnimation{model.emptyTrash()}}
        } message: { Text("This cannot be undone.") }
        .alert("Delete permanently?",isPresented:$confirmDelete) {
            Button("Delete permanently",role:.destructive) { if let entry=pendingDelete { withAnimation { model.deleteTrashItem(entry.id) } }; pendingDelete=nil }
            Button("Cancel",role:.cancel) {pendingDelete=nil}
        } message: { Text("This cannot be undone.") }
        .onAppear {model.expireTrash()}
    }
}
