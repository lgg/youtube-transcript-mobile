import Foundation
import UIKit
import Combine

@MainActor final class Model: ObservableObject {
    static let shared = Model()
    @Published private(set) var input = "" {
        didSet {
            if oldValue != input { detachCurrent(); result = nil; suspendClipboardInspection() }
        }
    }
    private var manualDraft=false
    func setManualInput(_ value:String) {
        manualDraft = !value.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty
        input=value
    }
    @Published var result: Transcript?
    @Published private(set) var archive = HistoryArchive()
    private var queuedArchive=HistoryArchive()
    private var pendingHistoryChanges:[HistoryChange]=[]
    private func captureHistoryChange(_ edit:HistoryTitleEdit?=nil) {
        if archive != queuedArchive || edit != nil {
            pendingHistoryChanges.append(HistoryChange(base:queuedArchive,local:archive,titleEdit:edit))
            queuedArchive=archive
        }
    }
    var history: [Transcript] { archive.history }
    var trash: [DeletedTranscript] { archive.trash }
    @Published var historyReadFailed = false
    @Published var historyWriteFailed = false
    @Published var status = ""
    @Published var busy = false
    @Published private var providerSelection=ProviderSelectionState()
    var selected: Provider { providerSelection.selected }
    var chain: Bool { providerSelection.chain }
    var order: [Provider] { providerSelection.order }
    var profiles: [FallbackProfile] { providerSelection.profiles }
    var activeProfile: UUID? { providerSelection.activeProfile }
    var timeout: Double { providerSelection.timeout }
    @Published var autoPaste = true
    @Published var autoFetch = false
    @Published var automationLinks = false { didSet { if !automationLinks { cancelChannel(fromShare:false) } } }
    @Published var automationShares = false { didSet { if !automationShares { cancelChannel(fromShare:true) } } }
    @Published var automationCopy = false
    @Published var automationCallbacks = false
    @Published var automationIntents = false
    @Published var trustedCallbacks = ""
    @Published var automationSystemCallbacks = false
    @Published var completionShortcutName = ""
    @Published private(set) var completion: AutomationCompletion?
    private var pendingAutomation: AutomationRequest?
    private var pendingFromShare=false
    @Published private(set) var workLedger=TranscriptWorkLedger()
    @Published private(set) var workStatuses:[UUID:String]=[:]
    @Published private(set) var workReadFailed=false
    @Published private(set) var workWriteFailed=false
    @Published private(set) var historyTransferMessage=""
    private var tasks:[UUID:Task<Void,Never>]=[:]
    private var intentBusy=false
    private var workActivated=false
    private var interactionEpoch=UUID()
    private func cancelChannel(fromShare: Bool) {
        if pendingFromShare==fromShare { pendingAutomation=nil }
        let channel:TranscriptWorkChannel=fromShare ? .share : .link
        for work in workLedger.pending.filter({$0.channel==channel}) { cancelJob(work.id,pumpAfter:false) }
        pump()
    }
    @Published var shareManualTitles=true { didSet { store.set(shareManualTitles,forKey:"shareManualTitles") } }
    @Published var trashRetention = TrashRetention.thirty
    private func invalidateProviderResult() {
        cancel(); result=nil
    }
    private func applyProviderSelection(_ next:ProviderSelectionState,invalidate:Bool) {
        guard next != providerSelection else { return }
        providerSelection=next
        if invalidate { cancel() } // The displayed transcript belongs to its actual provider; Refresh uses the new selection.
        preferences()
    }
    func selectProfile(_ id: UUID) {
        var next=providerSelection
        if next.selectProfile(id) { applyProviderSelection(next,invalidate:true) }
    }
    // Both Settings and the quick menu mutate the same persisted state, not view-local observers.
    func selectQuickProvider(_ provider: Provider) {
        var next=providerSelection
        if next.selectProvider(provider,catalog:catalog) { cancel(); applyProviderSelection(next,invalidate:false) }
    }
    func selectQuickProfile(_ id: UUID) {
        var next=providerSelection
        if next.selectProfile(id,enableFallback:true) { cancel(); applyProviderSelection(next,invalidate:false) }
    }
    func setProviderMode(_ enabled:Bool) {
        var next=providerSelection
        if next.setMode(enabled) { cancel(); applyProviderSelection(next,invalidate:false) }
    }
    func setProviderOrder(_ values:[Provider]) {
        var next=providerSelection
        if next.replaceOrder(values,catalog:catalog) { applyProviderSelection(next,invalidate:true) }
    }
    func setProviderTimeout(_ value:Double) {
        var next=providerSelection
        if next.setTimeout(value) { applyProviderSelection(next,invalidate:false) }
    }
    func saveProfile(_ name: String) -> Bool {
        var next=providerSelection
        guard next.addProfile(name) else { return false }
        applyProviderSelection(next,invalidate:true); return true
    }
    func renameProfile(_ name: String) -> Bool {
        var next=providerSelection
        guard next.renameProfile(name) else { return false }
        applyProviderSelection(next,invalidate:false); return true
    }
    func useRecommendedProfile() {
        if let p=profiles.first(where:{$0.order==Provider.recommended}) { selectProfile(p.id); return }
        guard profiles.count<20 else { return }
        let base=translate("Recommended profile")
        var name=base, suffix=2
        while profiles.contains(where:{$0.name.caseInsensitiveCompare(name) == .orderedSame}) { name=base+" (\(suffix))"; suffix += 1 }
        var next=providerSelection
        if next.addProfile(name,order:Provider.recommended) { applyProviderSelection(next,invalidate:true) }
    }
    func removeProfile() {
        var next=providerSelection
        if next.deleteActiveProfile() { applyProviderSelection(next,invalidate:true) }
    }
    @Published var customProviders: [CustomProvider] = []
    @Published var keyRevision=0
    var catalog: [Provider] { Provider.allCases + customProviders.map(\.provider) }
    func config(_ p: Provider) -> CustomProvider? { customProviders.first { $0.provider == p } }
    func name(_ p: Provider) -> String { config(p)?.name ?? p.rawValue }
    func translate(_ key: String) -> String {
        let language = locale == "system" ? (Bundle.main.preferredLocalizations.first ?? "en") : locale
        if let path=Bundle.main.path(forResource:language,ofType:"lproj"),let bundle=Bundle(path:path) { return bundle.localizedString(forKey:key,value:key,table:nil) }
        return key
    }
    func describe(_ error: Error) -> String {
        if let error=error as? TranscriptError, case .http(let code)=error { return String(format:translate("Provider returned HTTP %d."),code) }
        return translate(error.localizedDescription)
    }
    func requiresKey(_ p: Provider) -> Bool { p.needsKey || config(p)?.requiresKey == true }
    func saveCustom(_ p: CustomProvider) {
        if let index=customProviders.firstIndex(where:{$0.id==p.id}) { customProviders[index]=p }
        else { customProviders.append(p) }
        invalidateProviderResult(); preferences()
    }
    func deleteCustom(_ p: CustomProvider) {
        guard customProviders.contains(where:{$0.id==p.id}) else { return }
        let usedByForeground=workLedger.current?.selection.sources.contains(p.provider)==true || result?.provider==p.provider
        customProviders.removeAll {$0.id==p.id}
        var next=providerSelection
        let changedSelection=next.deleteProvider(p.provider,catalog:catalog)
        providerSelection=next
        // Explicit provider overrides may use this provider even when absent from the active chain.
        if changedSelection || usedByForeground { invalidateProviderResult() }
        preferences()
    }
    func acceptURL(_ url: URL) -> Bool {
        let request: AutomationRequest
        let fromShare: Bool
        if let parsed=AutomationRequest.parse(url) {
            request=parsed; fromShare=false
        } else if let scheme=url.scheme?.lowercased(), ["https","http"].contains(scheme), let id=Video.parse(url.absoluteString) {
            request=AutomationRequest(video:id); fromShare=true
        } else { return false }
        suspendClipboardInspection(); clipboardObservation.suppress(change:UIPasteboard.general.changeCount)
        if let current=workLedger.current,current.video==request.video,
           current.channel==(fromShare ? .share : .link) {
            var normalized=request
            normalized.copy=automationCopy && (request.copy ?? true)
            if current.request==normalized { return true }
        }
        detachCurrent(); manualDraft=false; result=nil; input=Video.url(request.video)
        guard fromShare ? automationShares : automationLinks else { return true }
        guard !request.hasCallbacks || [request.success,request.error,request.cancel].compactMap({$0}).allSatisfy({isAllowedCallback($0)}) else {
            status=translate("Untrusted callback destination."); return true
        }
        var safe=request
        safe.copy=automationCopy && (request.copy ?? true)
        pendingFromShare=fromShare
        pendingAutomation=safe
        if safe.auto != false { run() }
        return true
    }
    private func isAllowedCallback(_ destination: URL) -> Bool {
        guard automationCallbacks else { return false }
        return trustedCallbacks.components(separatedBy:.newlines)
            .map{$0.trimmingCharacters(in:.whitespacesAndNewlines)}.contains(destination.absoluteString)
            || (automationSystemCallbacks && AutomationRequest.isSystemShortcutCallback(destination))
    }
    func deliverCompletion(checkClipboard:Bool=false) {
        guard UIApplication.shared.applicationState == .active, let event=completion else { return }
        if checkClipboard && clipboardObservation.needsInspection(change:UIPasteboard.general.changeCount,enabled:autoPaste,manualDraft:manualDraft) {
            inspectClipboard()
            return
        }
        completion=nil
        let epoch=interactionEpoch
        let request=event.request
        let copied=event.status == .success && request.copy==true && automationCopy && copyText(event.payload)
        let destination: URL?
        switch event.status { case .success: destination=request.success; case .error: destination=request.error; case .cancel: destination=request.cancel }
        if let destination, isAllowedCallback(destination) {
            let url=request.callbackURL(event.status,payload:event.payload)
                ?? (copied ? request.callbackURL(event.status,clipboard:true) : nil)
            if let url {
                UIApplication.shared.open(url) { ok in
                    if !ok { Task { @MainActor in self.runCompletionShortcut(event,copied:copied,epoch:epoch) } }
                }
                return
            }
            status=translate("Result is too large for a URL callback. Copy or export the full result.")
        }
        runCompletionShortcut(event,copied:copied,epoch:epoch)
    }
    private func runCompletionShortcut(_ event: AutomationCompletion,copied: Bool,epoch:UUID) {
        guard interactionEpoch==epoch else { workLedger.deferCompletion(event); persistWork(); return }
        guard automationCallbacks,event.request.returnFocus != false,
              let url=AutomationRequest.completionShortcut(completionShortcutName,status:event.status,
                  requestID:event.request.requestID,transport:copied ? "clipboard" : "none") else {
            if event.request.hasCallbacks && status.isEmpty { status=translate("Could not open the callback destination.") }
            return
        }
        UIApplication.shared.open(url) { ok in
            if !ok { Task { @MainActor in
                if self.interactionEpoch==epoch { self.status=self.translate("Could not open the callback destination.") }
                self.workLedger.deferCompletion(event); self.persistWork()
            } }
        }
    }
    @Published var theme = "system"
    @Published var locale = "system"
    private var clipboardObservation = ClipboardObservation()
    private var clipboardInspection=UUID()
    private var clipboardInspectionChange:Int?
    private var manualCopyRevisions:[UUID:Int]=[:]
    private var pendingManualCopy:(item:Transcript,revision:Int)?
    func deliverPendingManualCopy() {
        guard UIApplication.shared.applicationState == .active,let pending=pendingManualCopy else { return }
        pendingManualCopy=nil
        let stillVisible=result.map{$0.id==pending.item.id && $0.date==pending.item.date} ?? false
        guard ClipboardObservation.allowsResultCopy(startChange:pending.revision,currentChange:UIPasteboard.general.changeCount,enabled:automationCopy,foreground:stillVisible) else { return }
        _=copyText(pending.item.plain)
    }
    func suspendClipboardInspection() {
        clipboardInspection=UUID(); clipboardInspectionChange=nil
    }
    func inspectClipboard() {
        let board = UIPasteboard.general
        let change = board.changeCount
        guard UIApplication.shared.applicationState == .active,
              clipboardObservation.needsInspection(change:change,enabled:autoPaste,manualDraft:manualDraft),
              clipboardInspectionChange != change else { return }
        clipboardInspection=UUID(); clipboardInspectionChange=change
        let inspection=clipboardInspection
        board.detectPatterns(for: [.probableWebURL]) { result in
            Task { @MainActor in
                guard self.clipboardInspection == inspection else { return }
                self.clipboardInspectionChange=nil
                guard self.autoPaste,!self.manualDraft,UIApplication.shared.applicationState == .active else { return }
                guard board.changeCount == change else { self.inspectClipboard(); return }
                guard case .success(let patterns)=result else { self.deliverCompletion(); return }
                guard patterns.contains(.probableWebURL) else {
                    _=self.clipboardObservation.begin(change:change,enabled:true)
                    self.deliverCompletion(); return
                }
                // Reading may present the system's paste permission prompt. Do not
                // consume the revision before a still-current, active inspection.
                let text=board.string
                guard self.clipboardInspection == inspection,self.autoPaste,!self.manualDraft,
                      UIApplication.shared.applicationState == .active else { return }
                guard board.changeCount == change else { self.inspectClipboard(); return }
                guard self.clipboardObservation.begin(change:change,enabled:true) else { self.deliverCompletion(); return }
                if let text,let id=ClipboardObservation.newVideo(in:text,replacing:self.input,manualDraft:self.manualDraft) {
                    self.manualDraft=false; self.input = Video.url(id)
                    if self.autoFetch { self.run() }
                }
                // A new foreground request detaches any old completion before it
                // can modify the newly copied link or open a stale callback.
                self.deliverCompletion()
            }
        }
    }
    func manualPaste() {
        suspendClipboardInspection()
        let board=UIPasteboard.general
        clipboardObservation.suppress(change:board.changeCount)
        if let value=board.string, let id=Video.parse(value) {
            manualDraft=false
            guard Video.parse(input) != id else { return }
            input=Video.url(id)
            if autoPaste && autoFetch { run() }
        }
    }
    func openHistory(_ item: Transcript) {
        suspendClipboardInspection()
        clipboardObservation.suppress(change:UIPasteboard.general.changeCount)
        if archive.recoverKnownTitles() { persist() }
        let current=history.first{$0.id==item.id} ?? item
        detachCurrent(); manualDraft=false; input=Video.url(current.video); result=current
        var next=providerSelection; next.selectHistoryProvider(current.provider,catalog:catalog); applyProviderSelection(next,invalidate:false)
        enrichTitle(current)
    }
    @discardableResult
    func copyText(_ text: String) -> Bool {
        guard !text.isEmpty else { return false }
        suspendClipboardInspection()
        let board=UIPasteboard.general
        board.string=text
        // The setter has no error return. Verify the full owned pasteboard value,
        // including repeated copies of identical text, rather than a page or prefix.
        let copied=board.string==text
        suspendClipboardInspection()
        clipboardObservation.suppress(change:board.changeCount)
        return copied
    }
    func clearInput() {
        suspendClipboardInspection()
        clipboardObservation.suppress(change:UIPasteboard.general.changeCount)
        manualDraft=false; input = ""
        detachCurrent()
        result = nil
    }
    private let store = UserDefaults.standard
    private let path = FileManager.default.urls(for:.applicationSupportDirectory,in:.userDomainMask)[0].appendingPathComponent("history.json")
    private let workPath=FileManager.default.urls(for:.applicationSupportDirectory,in:.userDomainMask)[0].appendingPathComponent("transcript-work-v1.json")
    init() {
        do { archive=try HistoryRepository.read(path); queuedArchive=archive; _=archive.recoverKnownTitles() }
        catch { historyReadFailed=true }
        if let d=store.data(forKey:"customProviders"),let saved=try? JSONDecoder().decode([CustomProvider].self,from:d) { customProviders=saved }
        providerSelection=ProviderSelectionState(store:store,catalog:catalog)
        theme = store.string(forKey:"theme") ?? "system"; locale = store.string(forKey:"locale") ?? "system"
        autoPaste=store.object(forKey:"autoPaste")==nil || store.bool(forKey:"autoPaste")
        autoFetch=store.bool(forKey:"autoFetch")
        automationLinks=store.bool(forKey:"automationLinks")
        automationShares=store.bool(forKey:"automationShares")
        automationCopy=store.bool(forKey:"automationCopy")
        automationCallbacks=store.bool(forKey:"automationCallbacks")
        automationIntents=store.bool(forKey:"automationIntents")
        automationSystemCallbacks=store.bool(forKey:"automationSystemCallbacks")
        completionShortcutName=String((store.string(forKey:"completionShortcutName") ?? "").prefix(100))
        trustedCallbacks=String((store.string(forKey:"trustedCallbacks") ?? "").prefix(8192))
        shareManualTitles=store.object(forKey:"shareManualTitles")==nil || store.bool(forKey:"shareManualTitles")
        trashRetention=store.object(forKey:"trashRetention").flatMap{($0 as? Int).flatMap(TrashRetention.init(rawValue:))} ?? .thirty
        expireTrash()
        loadWork()
    }
    func preferences() {
        providerSelection.persist(to:store)
        store.set(automationLinks,forKey:"automationLinks"); store.set(automationShares,forKey:"automationShares")
        store.set(automationCopy,forKey:"automationCopy"); store.set(automationCallbacks,forKey:"automationCallbacks")
        store.set(automationSystemCallbacks,forKey:"automationSystemCallbacks"); store.set(String(completionShortcutName.prefix(100)),forKey:"completionShortcutName")
        store.set(automationIntents,forKey:"automationIntents"); store.set(String(trustedCallbacks.prefix(8192)),forKey:"trustedCallbacks")
        store.set(autoPaste,forKey:"autoPaste"); store.set(autoFetch,forKey:"autoFetch"); store.set(trashRetention.rawValue,forKey:"trashRetention")
        if let data=try? JSONEncoder().encode(customProviders) { store.set(data,forKey:"customProviders") }
        store.set(theme,forKey:"theme"); store.set(locale,forKey:"locale")
    }
    func retryHistory() {
        guard historyReadFailed else { if persist() { importSharedHistory() }; return }
        do {
            let saved=try HistoryRepository.read(path)
            queuedArchive=saved; pendingHistoryChanges.removeAll()
            archive.mergeRecovered(saved)
            historyReadFailed=false
            _=archive.expire(retention:trashRetention)
            persist()
            importSharedHistory()
        } catch { historyReadFailed=true }
    }
    func trashItem(_ id: String) {
        guard !historyReadFailed else { return }
        archive.moveToTrash(id); persist()
    }
    func clearHistory() {
        guard !historyReadFailed else { return }
        archive.moveAllToTrash(); persist()
    }
    func restoreItem(_ id: UUID) {
        guard !historyReadFailed else { return }
        archive.restore(id); persist()
    }
    func deleteTrashItem(_ id: UUID) {
        guard !historyReadFailed else { return }
        archive.deletePermanently(id); persist()
    }
    func emptyTrash() {
        guard !historyReadFailed else { return }
        archive.trash.removeAll(); persist()
    }
    func expireTrash() {
        guard !historyReadFailed else { return }
        if archive.expire(retention:trashRetention) { persist() }
    }
    @discardableResult func persist(transfers:[HistoryTransfer]=[],titleEdit:HistoryTitleEdit?=nil) -> Bool {
        guard !historyReadFailed else { return false }
        captureHistoryChange(titleEdit)
        do {
            let committed=try HistoryRepository.commit(path:path,changes:pendingHistoryChanges,transfers:transfers,sharing:shareManualTitles)
            pendingHistoryChanges.removeAll(); queuedArchive=committed
            archive=committed; historyWriteFailed=false
            if let visible=result,let saved=history.first(where:{$0.id==visible.id && $0.date==visible.date}),saved != visible { result=saved }
            return true
        } catch { historyWriteFailed=true; return false }
    }
    func importSharedHistory() {
        guard !historyReadFailed,let root=SharedHistoryInbox.root() else { return }
        do {
            let files=try SharedHistoryInbox.files(root:root)
            var transfers:[HistoryTransfer]=[],accepted:[URL]=[]
            var invalid=false
            for file in files.prefix(64) {
                do {
                    let transfer=try HistoryTransfer.read(file)
                    guard transfer.id.uuidString.caseInsensitiveCompare(file.deletingPathExtension().lastPathComponent) == .orderedSame else { throw TranscriptError.malformed }
                    transfers.append(transfer); accepted.append(file)
                } catch { invalid=true }
            }
            if !transfers.isEmpty && persist(transfers:transfers) {
                for file in accepted { try? FileManager.default.removeItem(at:file) }
            }
            if invalid { historyTransferMessage=translate("Some shared transcripts could not be imported.") }
        } catch { historyTransferMessage=translate("Some shared transcripts could not be imported.") }
    }
    func importHistoryFile(_ url:URL) {
        let scoped=url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let transfer=try HistoryTransfer.read(url)
            guard persist(transfers:[transfer]) else { throw CocoaError(.fileWriteUnknown) }
            historyTransferMessage=translate("Shared transcript imported.")
        } catch { historyTransferMessage=translate("Could not import shared transcript.") }
    }
    func reportHistoryImportError() { historyTransferMessage=translate("Could not import shared transcript.") }

    private func loadWork() {
        guard FileManager.default.fileExists(atPath:workPath.path) else { workReadFailed=false; return }
        do {
            let data=try Data(contentsOf:workPath)
            var saved=try JSONDecoder().decode(TranscriptWorkLedger.self,from:data)
            saved.normalize()
            if let current=saved.current { input=Video.url(current.video); manualDraft=false }
            workLedger=saved; workReadFailed=false
            busy=saved.current != nil
            if busy { status=translate("Queued") }
        } catch { workReadFailed=true }
    }
    @discardableResult private func persistWork() -> Bool {
        guard !workReadFailed else { return false }
        do {
            try HistoryFiles.write(JSONEncoder().encode(workLedger.persistent()),to:workPath)
            workWriteFailed=false; return true
        } catch { workWriteFailed=true; return false }
    }
    func retryWorkStorage() {
        if workReadFailed { loadWork() }
        else { persistWork() }
        if !workReadFailed { pump() }
    }
    private func detachCurrent() {
        interactionEpoch=UUID()
        pendingManualCopy=nil
        let hadForeground=workLedger.foreground != nil
        let hadCompletion=completion != nil
        if let event=completion {
            workLedger.deferCompletion(event); completion=nil
        }
        workLedger.detachForeground(); pendingAutomation=nil; busy=false; status=""
        if hadForeground || hadCompletion { persistWork() }
    }
    private func channelAllowed(_ work:TranscriptWork) -> Bool {
        switch work.channel {
        case .manual:return true
        case .share:return automationShares
        case .link:return automationLinks
        }
    }
    private func callbackAllowed(_ work:TranscriptWork) -> Bool {
        guard let request=work.request, request.hasCallbacks else { return true }
        return [request.success,request.error,request.cancel].compactMap{$0}.allSatisfy{isAllowedCallback($0)}
    }
    func resumeWork() {
        workActivated=true
        if !historyReadFailed { persist(); importSharedHistory() }
        pump()
    }
    func cancel() {
        if let work=workLedger.current { cancelJob(work.id) }
        pendingAutomation=nil; busy=false; status=""
    }
    func cancelJob(_ id:UUID,pumpAfter:Bool=true,notify:Bool=true) {
        guard let work=workLedger.pending.first(where:{$0.id==id}) else { return }
        let visible=workLedger.remove(id)
        tasks.removeValue(forKey:id)?.cancel(); manualCopyRevisions.removeValue(forKey:id)
        workStatuses.removeValue(forKey:id)
        if visible { busy=false; status="" }
        if notify,let request=work.request {
            let event=AutomationCompletion(request:request,status:.cancel)
            if visible { completion=event } else { workLedger.deferCompletion(event) }
        }
        persistWork()
        if pumpAfter { pump() }
    }
    func removeFailedWork(_ id:UUID) {
        workLedger.failed.removeAll{$0.id==id}; persistWork()
    }
    func retryFailedWork(_ id:UUID) {
        guard let failed=workLedger.failed.first(where:{$0.id==id}),channelAllowed(failed.work),callbackAllowed(failed.work) else {
            historyTransferMessage=translate("Automation is disabled in Settings."); return
        }
        var work=failed.work; work.id=UUID(); work.created=Date()
        let previous=workLedger
        guard workLedger.enqueue(work,foreground:false) else {
            historyTransferMessage=translate("Too many pending transcriptions."); return
        }
        workLedger.failed.removeAll{$0.id==id}
        guard persistWork() else { workLedger=previous; return }
        pump()
    }
    func dismissDeferred(_ id:UUID) {
        workLedger.deferred.removeAll{$0.id==id}; persistWork()
    }
    func deliverDeferred(_ id:UUID) {
        guard let value=workLedger.deferred.first(where:{$0.id==id}) else { return }
        let event=value.event,request=event.request
        let destination:URL?
        switch event.status { case .success:destination=request.success;case .error:destination=request.error;case .cancel:destination=request.cancel }
        guard let destination,isAllowedCallback(destination) else {
            historyTransferMessage=translate("Untrusted callback destination."); return
        }
        var url=request.callbackURL(event.status,payload:event.payload)
        if url==nil && event.status == .success && request.copy==true && automationCopy && copyText(event.payload) {
            url=request.callbackURL(event.status,clipboard:true)
        }
        guard let url else { historyTransferMessage=translate("Result is too large for a URL callback. Copy or export the full result."); return }
        UIApplication.shared.open(url) { success in
            Task { @MainActor in
                if success { self.dismissDeferred(id) }
                else { self.historyTransferMessage=self.translate("Could not open the callback destination.") }
            }
        }
    }

    private func selection(_ request: AutomationRequest?) throws -> FetchSelection {
        try FetchSelection.resolve(request,selected:selected,chain:chain,order:order,timeout:timeout,profiles:profiles,catalog:catalog,custom:customProviders)
    }

    func run(refresh:Bool=false) {
        workActivated=true
        let request=pendingAutomation
        let channel:TranscriptWorkChannel=request==nil ? .manual : (pendingFromShare ? .share : .link)
        guard let id=Video.parse(input) else { status=translate("Invalid YouTube link or video ID."); return }
        if workLedger.current?.video==id { return }
        detachCurrent()
        let plan:FetchSelection
        do { plan=try selection(request) }
        catch {
            status=translate("Invalid provider or profile.")
            if let request { completion=AutomationCompletion(request:request,status:.error,payload:"invalid_selection") }
            return
        }
        let work=TranscriptWork(video:id,selection:plan,custom:customProviders,request:request,channel:channel)
        let previous=workLedger
        guard workLedger.enqueue(work,foreground:true) else {
            status=translate("Too many pending transcriptions.")
            if let request { completion=AutomationCompletion(request:request,status:.error,payload:"busy") }
            return
        }
        guard persistWork() else {
            workLedger=previous; status=translate("Could not save pending transcriptions.")
            if let request { completion=AutomationCompletion(request:request,status:.error,payload:"storage") }
            return
        }
        if channel == .manual { manualCopyRevisions[work.id]=UIPasteboard.general.changeCount }
        manualDraft=false; if !refresh { result=nil }; busy=true; status=translate("Queued")
        pump()
    }
    private func pump() {
        guard workActivated,!workReadFailed else { return }
        let limit=TranscriptWorkLedger.maximumRunning-(intentBusy ? 1 : 0)
        let plan=workLedger.schedule(executing:Set(tasks.keys),limit:limit) {
            self.channelAllowed($0) && self.callbackAllowed($0)
        }
        for id in plan.rejected { cancelJob(id,pumpAfter:false,notify:false) }
        for work in plan.runnable {
            workStatuses[work.id]=translate("Processing")
            let token=work.id
            tasks[token]=Task {
                do {
                    let item=try await fetchTranscript(id:work.video,selection:work.selection,custom:work.custom,totalTimeout:work.request?.timeout,
                        key:Keys.read,onAttempt:{ provider in
                            guard self.workLedger.pending.contains(where:{$0.id==token}) else { return }
                            let message=self.name(provider)+"…"
                            self.workStatuses[token]=message
                            if self.workLedger.foreground==token { self.status=message }
                        },accepts:{ item in work.request?.format != .timed || item.usableTimedText != nil })
                    try Task.checkCancellation()
                    guard self.workLedger.pending.contains(where:{$0.id==token}) else { return }
                    self.finishWork(work,item:item,error:nil)
                } catch {
                    guard !Task.isCancelled,self.workLedger.pending.contains(where:{$0.id==token}) else { return }
                    self.finishWork(work,item:nil,error:error)
                }
            }
        }
    }
    private var titleWork=Set<String>()
    private var historyTitleRecovery:Task<Void,Never>?
    func recoverHistoryTitles() {
        guard historyTitleRecovery==nil,!historyReadFailed else { return }
        if archive.recoverKnownTitles() { persist() }
        historyTitleRecovery=Task {
            defer { historyTitleRecovery=nil }
            for item in history where item.automaticTitle==nil || item.titleNeedsLookup==true {
                await enrichTitleNow(item)
            }
        }
    }
    func editTitle(_ item:Transcript,value:String?) {
        guard !historyReadFailed else { return }
        if let value,value.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty { return }
        captureHistoryChange()
        let now=Date()
        let edit=HistoryTitleEdit(item:item,value:value,sharing:shareManualTitles,now:now)
        archive=edit.applying(to:archive)
        if var visible=result,visible.video==item.video && (shareManualTitles || visible.id==item.id) {
            if let stored=history.first(where:{$0.id==visible.id && $0.date==visible.date}) { visible=stored }
            else { visible.manualTitle=value.map{String($0.trimmingCharacters(in:.whitespacesAndNewlines).prefix(500))}; visible.manualTitleEdited=value==nil ? nil : now }
            result=visible
        }
        persist(titleEdit:edit)
    }
    private func enrichTitle(_ item:Transcript) {
        Task { await enrichTitleNow(item) }
    }
    private func enrichTitleNow(_ item:Transcript) async {
        guard item.titleNeedsLookup==true || item.automaticTitle==nil else { return }
        let key=item.id+"|"+String(item.date.timeIntervalSinceReferenceDate)
        guard titleWork.insert(key).inserted else { return }
        defer { titleWork.remove(key) }
        guard let title=await Client.title(item.video) else { return }
        if archive.enrich(item,title:title) { persist() }
        if var visible=result,visible.id==item.id && visible.date==item.date {
            visible.title=title; visible.titleNeedsLookup=nil; result=visible
        }
    }
    private func finishWork(_ work:TranscriptWork,item:Transcript?,error:Error?) {
        guard workLedger.pending.contains(where:{$0.id==work.id}) else { return }
        let visible=workLedger.foreground==work.id
        let copyRevision=manualCopyRevisions.removeValue(forKey:work.id)
        var event:AutomationCompletion?
        if let fetched=item {
            var item=archive.resolved(fetched,sharing:shareManualTitles)
            if work.saveHistory {
                archive.insert(item)
                if !persist() { workLedger.recordFailure(work,message:"Could not save history.") }
                if let saved=history.first(where:{$0.id==item.id && $0.date==item.date}) { item=saved }
            }
            if visible {
                result=item; status=""
                if work.channel == .manual,automationCopy,let copyRevision {
                    // Preserve intentional auto-copy if A finishes while inactive,
                    // but discard it if another link/clipboard revision takes over.
                    pendingManualCopy=(item,copyRevision)
                    deliverPendingManualCopy()
                }
            }
            if work.saveHistory || visible { enrichTitle(item) }
            if let request=work.request {
                do { event=AutomationCompletion(request:request,status:.success,payload:try request.render(item)) }
                catch { event=AutomationCompletion(request:request,status:.error,payload:automationErrorCode(error)) }
            }
        } else if let error {
            let message=describe(error)
            if visible { status=message }
            workLedger.recordFailure(work,message:message)
            if let request=work.request { event=AutomationCompletion(request:request,status:.error,payload:automationErrorCode(error)) }
        }
        workLedger.remove(work.id)
        tasks.removeValue(forKey:work.id); workStatuses.removeValue(forKey:work.id)
        if visible {
            busy=false
            if let event { completion=event }
        } else if let event { workLedger.deferCompletion(event) }
        persistWork()
        pump()
    }

    func performIntent(_ request: AutomationRequest) async throws -> String {
        guard automationIntents else { throw AutomationExecutionError.disabled }
        guard !intentBusy,tasks.count<TranscriptWorkLedger.maximumRunning else { throw AutomationExecutionError.busy }
        let plan=try selection(request)
        intentBusy=true
        defer { intentBusy=false; pump() }
        let item=try await fetchTranscript(id:request.video,selection:plan,custom:customProviders,
            totalTimeout:request.timeout,key:Keys.read,onAttempt:{ _ in },accepts:{ item in request.format != .timed || item.usableTimedText != nil })
        try Task.checkCancellation()
        guard automationIntents else { throw AutomationExecutionError.disabled }
        var resolved=archive.resolved(item,sharing:shareManualTitles)
        if request.saveHistory != false {
            archive.insert(resolved); persist()
            if let saved=history.first(where:{$0.id==resolved.id && $0.date==resolved.date}) { resolved=saved }
            enrichTitle(resolved)
        }
        return try request.render(resolved)
    }
}
