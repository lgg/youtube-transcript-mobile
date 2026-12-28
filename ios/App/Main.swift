import SwiftUI
import UIKit
import Security
import UniformTypeIdentifiers
import CryptoKit
import Combine

enum Keys {
    static func query(_ p: Provider) -> [String:Any] {
        [kSecClass as String:kSecClassGenericPassword,kSecAttrService as String:"io.github.lgg.youtubetranscript",kSecAttrAccount as String:p.rawValue]
    }
    static func read(_ p: Provider) -> String {
        var q = query(p); q[kSecReturnData as String] = true; q[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary,&result) == errSecSuccess, let d = result as? Data else { return "" }
        return String(data:d,encoding:.utf8) ?? ""
    }
    static func save(_ p: Provider,_ key: String) -> Bool {
        let q = query(p)
        if key.isEmpty { let s = SecItemDelete(q as CFDictionary); return s == errSecSuccess || s == errSecItemNotFound }
        let d = Data(key.utf8)
        let status = SecItemUpdate(q as CFDictionary,[kSecValueData as String:d] as CFDictionary)
        if status == errSecSuccess { return true }
        if status != errSecItemNotFound { return false }
        var create = q; create[kSecValueData as String] = d; create[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        return SecItemAdd(create as CFDictionary,nil) == errSecSuccess
    }
}
struct TextDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.plainText] }
    var text = ""
    init(_ text: String) { self.text = text }
    init(configuration: ReadConfiguration) throws { text = String(data:configuration.file.regularFileContents ?? Data(),encoding:.utf8) ?? "" }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents:Data(text.utf8)) }
}
@MainActor final class Model: ObservableObject {
    static let shared = Model()
    @Published private(set) var input = "" {
        didSet {
            if oldValue != input { detachCurrent(); result = nil; clipboardInspection = UUID() }
        }
    }
    private var manualDraft=false
    func setManualInput(_ value:String) {
        manualDraft = !value.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty
        input=value
    }
    @Published var result: Transcript?
    @Published private(set) var archive = HistoryArchive()
    private var durableArchive=HistoryArchive()
    var history: [Transcript] { archive.history }
    var trash: [DeletedTranscript] { archive.trash }
    @Published var historyReadFailed = false
    @Published var historyWriteFailed = false
    @Published var status = ""
    @Published var busy = false
    @Published var selected: Provider = .free
    @Published var chain = true
    @Published var order = Provider.recommended
    @Published var profiles: [FallbackProfile] = []
    @Published var activeProfile: UUID?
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
    @Published var trashRetention = TrashRetention.thirty
    private var switchingProfile = false
    func selectProfile(_ id: UUID) {
        guard let p=profiles.first(where:{$0.id==id}) else { return }
        switchingProfile=true
        activeProfile=id; order=p.order; timeout=p.timeout
        switchingProfile=false; cancel(); result=nil; preferences()
    }
    func saveProfile(_ name: String) -> Bool {
        let title=String(name.trimmingCharacters(in:.whitespacesAndNewlines).prefix(60))
        guard !title.isEmpty, profiles.count<20, !profiles.contains(where:{$0.name.caseInsensitiveCompare(title) == .orderedSame}) else { return false }
        let p=FallbackProfile(name:title,order:order,timeout:timeout)
        profiles.append(p); selectProfile(p.id); return true
    }
    func renameProfile(_ name: String) -> Bool {
        let title=String(name.trimmingCharacters(in:.whitespacesAndNewlines).prefix(60))
        guard let i=profiles.firstIndex(where:{$0.id==activeProfile}), !title.isEmpty, !profiles.contains(where:{$0.id != activeProfile && $0.name.caseInsensitiveCompare(title) == .orderedSame}) else { return false }
        profiles[i].name=title; preferences(); return true
    }
    func useRecommendedProfile() {
        if let p=profiles.first(where:{$0.order==Provider.recommended}) { selectProfile(p.id); return }
        guard profiles.count<20 else { return }
        let base=translate("Recommended profile")
        var name=base, suffix=2
        while profiles.contains(where:{$0.name.caseInsensitiveCompare(name) == .orderedSame}) { name=base+" (\(suffix))"; suffix += 1 }
        let p=FallbackProfile(name:name,order:Provider.recommended)
        profiles.append(p); selectProfile(p.id)
    }
    func removeProfile() {
        guard profiles.count>1 else { return }
        profiles.removeAll {$0.id==activeProfile}
        if let next=profiles.first { selectProfile(next.id) }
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
        cancel(); result=nil; preferences()
    }
    func deleteCustom(_ p: CustomProvider) {
        customProviders.removeAll {$0.id==p.id}
        order.removeAll {$0==p.provider}
        if order.isEmpty { order=Provider.recommended }
        profiles=profiles.map { $0.normalized(catalog:catalog) }
        if selected == p.provider { selected = .free }
        // Disabling or removing from the active chain never deletes credentials.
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
    func deliverCompletion() {
        guard UIApplication.shared.applicationState == .active, let event=completion else { return }
        completion=nil
        let epoch=interactionEpoch
        let request=event.request
        let copied=event.status == .success && request.copy==true && automationCopy
        if copied { copyText(event.payload) }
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
    @Published var timeout = 30.0
    @Published var theme = "system"
    @Published var locale = "system"
    private var clipboardObservation = ClipboardObservation()
    private var clipboardInspection=UUID()
    func suspendClipboardInspection() { clipboardInspection=UUID() }
    func inspectClipboard() {
        let board = UIPasteboard.general
        let change = board.changeCount
        guard clipboardObservation.begin(change:change,enabled:autoPaste),!manualDraft else { return }
        clipboardInspection=UUID()
        let inspection=clipboardInspection
        board.detectPatterns(for: [.probableWebURL]) { result in
            Task { @MainActor in
                guard self.clipboardInspection == inspection, case .success(let patterns) = result, patterns.contains(.probableWebURL),
                      self.autoPaste, !self.manualDraft, board.changeCount == change,
                      let text = board.string, self.clipboardInspection == inspection,
                      board.changeCount == change,
                      let id = ClipboardObservation.newVideo(in:text,replacing:self.input,manualDraft:self.manualDraft) else { return }
                self.manualDraft=false; self.input = Video.url(id)
                if self.autoFetch { self.run() }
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
        detachCurrent(); manualDraft=false; input=Video.url(item.video); result=item
    }
    func copyText(_ text: String) {
        suspendClipboardInspection()
        UIPasteboard.general.string=text
        suspendClipboardInspection()
        clipboardObservation.suppress(change:UIPasteboard.general.changeCount)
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
        do { durableArchive=try HistoryRepository.read(path); archive=durableArchive }
        catch { historyReadFailed=true }
        if let d=store.data(forKey:"customProviders"),let saved=try? JSONDecoder().decode([CustomProvider].self,from:d) { customProviders=saved }
        if let p = store.string(forKey:"provider").flatMap(Provider.init(rawValue:)), catalog.contains(p) { selected = p }
        if store.object(forKey:"chain") != nil { chain = store.bool(forKey:"chain") }
        if let a = store.stringArray(forKey:"order") { let p = a.compactMap(Provider.init(rawValue:)).filter { catalog.contains($0) }; if !p.isEmpty { order = Array(p.prefix(10)) } }
        if store.double(forKey:"timeout") >= 10 { timeout = min(90,store.double(forKey:"timeout")) }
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
        trashRetention=store.object(forKey:"trashRetention").flatMap{($0 as? Int).flatMap(TrashRetention.init(rawValue:))} ?? .thirty
        if let raw=store.data(forKey:"fallbackProfiles"), let values=try? JSONDecoder().decode([FallbackProfile].self,from:raw) { profiles=Array(values.prefix(20)).map {$0.normalized(catalog:catalog)} }
        if profiles.isEmpty { profiles=[FallbackProfile(name:"",order:order,timeout:timeout).normalized(catalog:catalog)] }
        let chosen=store.string(forKey:"activeProfile").flatMap(UUID.init(uuidString:))
        let p=profiles.first(where:{$0.id==chosen}) ?? profiles[0]
        activeProfile=p.id; order=p.order; timeout=p.timeout
        expireTrash()
        loadWork()
    }
    func preferences() {
        guard !switchingProfile else { return }
        if let index=profiles.firstIndex(where:{$0.id==activeProfile}) { profiles[index].order=order; profiles[index].timeout=timeout }
        if let data=try? JSONEncoder().encode(profiles) { store.set(data,forKey:"fallbackProfiles") }
        store.set(automationLinks,forKey:"automationLinks"); store.set(automationShares,forKey:"automationShares")
        store.set(automationCopy,forKey:"automationCopy"); store.set(automationCallbacks,forKey:"automationCallbacks")
        store.set(automationSystemCallbacks,forKey:"automationSystemCallbacks"); store.set(String(completionShortcutName.prefix(100)),forKey:"completionShortcutName")
        store.set(automationIntents,forKey:"automationIntents"); store.set(String(trustedCallbacks.prefix(8192)),forKey:"trustedCallbacks")
        store.set(activeProfile?.uuidString,forKey:"activeProfile"); store.set(autoPaste,forKey:"autoPaste"); store.set(autoFetch,forKey:"autoFetch"); store.set(trashRetention.rawValue,forKey:"trashRetention")
        if let data=try? JSONEncoder().encode(customProviders) { store.set(data,forKey:"customProviders") }
        store.set(selected.rawValue,forKey:"provider"); store.set(chain,forKey:"chain"); store.set(order.map(\.rawValue),forKey:"order"); store.set(timeout,forKey:"timeout"); store.set(theme,forKey:"theme"); store.set(locale,forKey:"locale")
    }
    func retryHistory() {
        guard historyReadFailed else { if persist() { importSharedHistory() }; return }
        do {
            let saved=try HistoryRepository.read(path)
            durableArchive=saved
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
    @discardableResult func persist(transfers:[HistoryTransfer]=[]) -> Bool {
        guard !historyReadFailed else { return false }
        do {
            let committed=try HistoryRepository.commit(path:path,base:durableArchive,local:archive,transfers:transfers)
            durableArchive=committed; archive=committed; historyWriteFailed=false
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
        for work in workLedger.pending.filter({!channelAllowed($0) || !callbackAllowed($0)}) {
            cancelJob(work.id,pumpAfter:false,notify:false)
        }
        pump()
    }
    func cancel() {
        if let work=workLedger.current { cancelJob(work.id) }
        pendingAutomation=nil; busy=false; status=""
    }
    func cancelJob(_ id:UUID,pumpAfter:Bool=true,notify:Bool=true) {
        guard let work=workLedger.pending.first(where:{$0.id==id}) else { return }
        let visible=workLedger.remove(id)
        tasks.removeValue(forKey:id)?.cancel()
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
        if url==nil && event.status == .success && request.copy==true && automationCopy {
            copyText(event.payload); url=request.callbackURL(event.status,clipboard:true)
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
        manualDraft=false; if !refresh { result=nil }; busy=true; status=translate("Queued")
        pump()
    }
    private func pump() {
        guard workActivated,!workReadFailed else { return }
        let limit=TranscriptWorkLedger.maximumRunning-(intentBusy ? 1 : 0)
        for work in workLedger.runnable(executing:Set(tasks.keys),limit:limit) {
            guard channelAllowed(work),callbackAllowed(work) else {
                cancelJob(work.id,pumpAfter:false,notify:false); continue
            }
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
    private func finishWork(_ work:TranscriptWork,item:Transcript?,error:Error?) {
        guard workLedger.pending.contains(where:{$0.id==work.id}) else { return }
        let visible=workLedger.foreground==work.id
        var event:AutomationCompletion?
        if let item {
            if work.saveHistory {
                archive.insert(item)
                if !persist() { workLedger.recordFailure(work,message:"Could not save history.") }
            }
            if visible { result=item; status="" }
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
        let output=try request.render(item)
        if request.saveHistory != false { archive.insert(item); persist() }
        return output
    }
}
private struct TranscriptOutput {
    let text: String
    let filename: String
    init(transcript:Transcript,timed:Bool,text:String) {
        self.text=text
        filename=TranscriptFileName.make(video:transcript.video,title:transcript.title,timed:timed)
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
private struct DestinationActions: View {
    let destinations:[MainDestination]
    let open:(MainDestination)->Void
    var body: some View {
        ForEach(destinations) { destination in
            Button { open(destination) } label: { Image(systemName:destination.icon) }
                .accessibilityLabel(LocalizedStringKey(destination.titleKey))
        }
    }
}
struct Home: View {
    @ObservedObject var model: Model
    let isSelected: Bool
    var links: [MainDestination] = []
    var navigate: (MainDestination)->Void = {_ in}
    @State private var timed = false
    @State private var page = 0
    @State private var export = false
    @State private var exportSnapshot: TranscriptOutput?
    @State private var sharedFile: SharedTranscriptFile?
    @State private var copied = false
    @FocusState private var inputFocused: Bool
    @Environment(\.scenePhase) private var scenePhase
    private var output: String { guard let t = model.result else { return "" }; return timed ? t.usableTimedText ?? "" : t.plain }
    private var canOutput: Bool { !output.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty }
    private var chunks: [String] {
        var pages:[String] = []; var start = output.startIndex
        while start < output.endIndex { let end = output.index(start,offsetBy:12000,limitedBy:output.endIndex) ?? output.endIndex; pages.append(String(output[start..<end])); start=end }
        return pages
    }
    var body: some View {
        NavigationStack {
            GeometryReader { geometry in
            ScrollView {
                VStack(alignment:.leading,spacing:18) {
                    if model.result == nil && !model.busy { Spacer(minLength: 0).contentShape(Rectangle()).onTapGesture { inputFocused=false } }
                    HStack(spacing: 10) { Image(systemName:"text.bubble.fill").font(.title2); Text("YouTube Transcript").font(.title2.bold()) }.frame(maxWidth:.infinity).onTapGesture { inputFocused=false }
                    Text("Turn YouTube captions into text").foregroundStyle(.secondary).multilineTextAlignment(.center).frame(maxWidth:.infinity)
                    HStack {
                        TextField("YouTube link or video ID",text:Binding(get:{model.input},set:model.setManualInput))
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .keyboardType(.URL).submitLabel(.go).focused($inputFocused)
                            .onSubmit { inputFocused=false; model.run() }
                        if !model.input.isEmpty {
                            Button { model.clearInput(); inputFocused=false } label: { Image(systemName:"xmark.circle.fill").foregroundStyle(.secondary) }.accessibilityLabel("Clear")
                        }
                        Button { model.manualPaste(); inputFocused=false } label: { Image(systemName:"clipboard") }.accessibilityLabel("Paste")
                    }.padding(12).background(Color(uiColor:.secondarySystemBackground),in:RoundedRectangle(cornerRadius:14))
                    if !model.chain { Picker("Provider",selection:$model.selected) { ForEach(model.catalog) { Text(model.name($0)).tag($0) } }.onChange(of:model.selected) { _ in model.cancel(); model.result=nil; model.preferences() } }
                    else { Text("Fallback · \(model.order.count) providers").font(.footnote).foregroundStyle(.secondary).frame(maxWidth:.infinity) }
                    if model.busy { HStack { ProgressView(); Text(model.status); Spacer(); Button("Cancel") { model.cancel() } } }
                    else if model.result == nil { Button { inputFocused=false; model.run(); page=0; timed=false } label: {
                        Label("Get transcript",systemImage:"text.bubble").font(.headline).padding(.horizontal,18).padding(.vertical,4)
                    }.buttonStyle(.borderedProminent).tint(.primary).foregroundColor(Color(uiColor:.systemBackground)).disabled(model.input.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty).frame(maxWidth:.infinity) }
                    if !model.busy && !model.status.isEmpty { Text(model.status).foregroundStyle(.secondary).font(.footnote) }
                    if let t = model.result {
                        Divider()
                        HStack(alignment:.top) {
                            VStack(alignment:.leading,spacing:4) {
                                Text(t.title).font(.title3.bold())
                                Text((t.providerName ?? model.name(t.provider)) + (t.language.map { " · "+$0 } ?? "")).font(.subheadline).foregroundStyle(.secondary)
                            }
                            Spacer(minLength:8)
                            Button { inputFocused=false; model.run(refresh:true) } label: { Label("Refresh",systemImage:"arrow.clockwise") }
                                .buttonStyle(.bordered).disabled(model.busy)
                        }
                        TranscriptFormatPicker(timed:$timed,availability:t.timingAvailability,plainTitle:model.translate("Plain"),timedTitle:model.translate("Timestamps"))
                            .frame(height:34).onChange(of:timed) { _ in page=0 }
                        if t.timingAvailability == .unavailable {
                            Text("Timestamps are unavailable for this transcript.").font(.footnote).foregroundStyle(.secondary)
                        } else if t.timingAvailability == .unknown && timed {
                            Text("Timestamp availability could not be verified.").font(.footnote).foregroundStyle(.secondary)
                        }
                        HStack(spacing:8) {
                            Button { model.copyText(output); copied=true } label: { Label("Copy",systemImage:"doc.on.doc").frame(maxWidth:.infinity) }
                            Button {
                                exportSnapshot=TranscriptOutput(transcript:t,timed:timed,text:output); export=true
                            } label: { Label("Save",systemImage:"square.and.arrow.down").frame(maxWidth:.infinity) }
                            Button {
                                do { sharedFile=try SharedTranscriptFile.make(TranscriptOutput(transcript:t,timed:timed,text:output)) }
                                catch { model.status=model.translate("Could not share transcript.") }
                            } label: { Label("Share",systemImage:"square.and.arrow.up").frame(maxWidth:.infinity) }
                        }.buttonStyle(.bordered).controlSize(.regular).disabled(!canOutput)
                        if !chunks.isEmpty {
                            Text(chunks[min(page,chunks.count-1)]).font(.body).lineSpacing(5).textSelection(.enabled).frame(maxWidth:.infinity,alignment:.leading).padding(14).background(Color(uiColor:.secondarySystemBackground),in:RoundedRectangle(cornerRadius:16))
                            if chunks.count > 1 { HStack { Button("Previous") { page=max(0,page-1) }.disabled(page==0); Spacer(); Text("\(page+1) / \(chunks.count)").font(.caption); Spacer(); Button("Next") { page=min(chunks.count-1,page+1) }.disabled(page+1>=chunks.count) } }
                        }
                    }
                    if model.result == nil && !model.busy { Spacer(minLength: 0).contentShape(Rectangle()).onTapGesture { inputFocused=false } }
                }.frame(minHeight: max(0, geometry.size.height - 32)).padding()
                .background(Color.clear.contentShape(Rectangle()).onTapGesture { inputFocused=false })
            }.scrollDismissesKeyboard(.interactively)
            }.navigationTitle("Transcript").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItemGroup(placement:.navigationBarTrailing) { DestinationActions(destinations:links,open:navigate) }
                ToolbarItemGroup(placement:.keyboard) { Spacer(); Button("Done") { inputFocused=false } }
            }
        }.fileExporter(isPresented:$export,document:TextDocument(exportSnapshot?.text ?? ""),contentType:.plainText,defaultFilename:exportSnapshot?.filename ?? "YouTube-transcript.txt") { r in
            if case .failure(let e) = r { model.status=e.localizedDescription }
            exportSnapshot=nil
        }
        .sheet(item:$sharedFile) { file in TranscriptShareSheet(file:file) }
        .alert("Copied",isPresented:$copied) { Button("OK",role:.cancel) {} }
        .onChange(of:model.result) { _ in page=0; timed=false; inputFocused=false }
        .onChange(of:model.busy) { active in
            if active { inputFocused=false; page=0; timed=false }
            else if isSelected && scenePhase == .active { model.inspectClipboard() }
        }
        .onAppear { if isSelected && scenePhase == .active { model.inspectClipboard() } }
        .onDisappear { model.suspendClipboardInspection() }
        .onChange(of:isSelected) { selected in
            if selected && scenePhase == .active { model.inspectClipboard() }
            else { model.suspendClipboardInspection() }
        }
        .onChange(of:scenePhase) { phase in if phase == .active && isSelected { model.inspectClipboard() } }
        .onReceive(NotificationCenter.default.publisher(for:UIPasteboard.changedNotification)) { _ in
            if isSelected && scenePhase == .active { model.inspectClipboard() }
        }
    }
}
struct HistoryView: View {
    @ObservedObject var model: Model
    var open: () -> Void
    var links: [MainDestination] = []
    var navigate: (MainDestination)->Void = {_ in}
    @State private var search = ""
    @State private var confirmClear = false
    @State private var importFile=false
    @State private var copiedID: String?
    @State private var copyTask: Task<Void,Never>?
    private var filtered: [Transcript] {
        model.history.filter { search.isEmpty || ($0.title + " " + $0.video + " " + ($0.providerName ?? model.name($0.provider)) + " " + $0.plain).localizedCaseInsensitiveContains(search) }
    }
    var body: some View {
        NavigationStack {
            List {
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
                let pending=model.workLedger.pending.filter{$0.saveHistory && (search.isEmpty || $0.video.localizedCaseInsensitiveContains(search))}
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
                let failed=model.workLedger.failed.filter{search.isEmpty || $0.work.video.localizedCaseInsensitiveContains(search)}
                if !failed.isEmpty {
                    Section("Interrupted or failed") {
                        ForEach(failed) { failure in
                            VStack(alignment:.leading,spacing:6) {
                                Text(failure.work.video).font(.headline)
                                Text(model.translate(failure.message)).font(.caption).foregroundStyle(.secondary)
                                HStack {
                                    Button("Retry") { model.retryFailedWork(failure.id) }.buttonStyle(.borderless)
                                    Spacer()
                                    Button("Dismiss",role:.destructive) { model.removeFailedWork(failure.id) }.buttonStyle(.borderless)
                                }
                            }
                        }
                    }
                }
                let callbacks=model.workLedger.deferred.filter{search.isEmpty || $0.event.request.video.localizedCaseInsensitiveContains(search)}
                if !callbacks.isEmpty {
                    Section("Deferred callbacks") {
                        ForEach(callbacks) { callback in
                            HStack {
                                Text(callback.event.request.video).font(.caption)
                                Spacer()
                                Button("Deliver result") { model.deliverDeferred(callback.id) }.buttonStyle(.borderless)
                                Button("Dismiss",role:.destructive) { model.dismissDeferred(callback.id) }.buttonStyle(.borderless)
                            }
                        }
                    }
                }
                if filtered.isEmpty && pending.isEmpty && failed.isEmpty { Text(search.isEmpty ? LocalizedStringKey("No transcripts yet") : LocalizedStringKey("No matching transcripts")).foregroundStyle(.secondary) }
                ForEach(filtered) { t in
                    HStack(alignment:.center,spacing:12) {
                        Button {
                            model.copyText(t.plain)
                            copyTask?.cancel()
                            withAnimation(.easeInOut(duration:0.18)) { copiedID=t.id }
                            UIImpactFeedbackGenerator(style:.light).impactOccurred()
                            copyTask=Task {
                                try? await Task.sleep(nanoseconds:1_400_000_000)
                                if !Task.isCancelled { withAnimation { copiedID=nil } }
                            }
                        } label: {
                            Image(systemName:copiedID==t.id ? "checkmark" : "doc.on.doc")
                                .font(.system(size:17,weight:.semibold))
                                .foregroundStyle(copiedID==t.id ? Color.green : Color.primary)
                                .frame(width:44,height:44)
                                .background(Color(uiColor:.tertiarySystemFill),in:RoundedRectangle(cornerRadius:12))
                        }.buttonStyle(.borderless).accessibilityLabel("Copy transcript")
                        Button {
                            model.openHistory(t); open()
                        } label: {
                            VStack(alignment:.leading,spacing:5) {
                                Text(t.title).font(.headline).lineLimit(2)
                                Text(t.plain).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
                                Text((t.providerName ?? model.name(t.provider))+" · "+t.date.formatted(date:.abbreviated,time:.omitted)).font(.caption).foregroundStyle(.secondary)
                            }.frame(maxWidth:.infinity,alignment:.leading).contentShape(Rectangle())
                        }.buttonStyle(.borderless)
                    }.padding(.vertical,4)
                    .swipeActions(edge:.trailing,allowsFullSwipe:true) {
                        Button { withAnimation(.easeInOut(duration:0.25)) { model.trashItem(t.id) } } label: {
                            Label("Move to Trash",systemImage:"trash.fill")
                        }.tint(.red).disabled(model.historyReadFailed)
                    }
                }
            }.searchable(text:$search,prompt:Text("Search history")).navigationTitle("History")
            .toolbar {
                ToolbarItemGroup(placement:.navigationBarTrailing) {
                    DestinationActions(destinations:links,open:navigate)
                    NavigationLink { TrashView(model:model) } label: {
                        Image(systemName:model.trash.isEmpty ? "trash" : "trash.fill")
                    }.accessibilityLabel("Trash")
                    Menu {
                        Button { importFile=true } label: { Label("Import shared transcript",systemImage:"square.and.arrow.down") }
                        Button(role:.destructive) { confirmClear=true } label: { Label("Move all to Trash",systemImage:"trash") }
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
            .onAppear { model.expireTrash(); model.importSharedHistory() }
            .onDisappear { copyTask?.cancel(); copiedID=nil }
        }
    }
}
struct TrashView: View {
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
                        Text(entry.transcript.title).font(.headline).lineLimit(2)
                        Text(entry.transcript.plain).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
                        Text("Deleted \(entry.deletedAt.formatted(date:.abbreviated,time:.omitted))").font(.caption).foregroundStyle(.secondary)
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
struct KeyEditor: View {
    let provider: Provider
    @State private var key = ""
    @State private var message = ""
    var onSave: () -> Void = {}
    var onDelete: () -> Void = {}
    var body: some View {
        VStack(alignment:.leading) {
            SecureField(Keys.read(provider).isEmpty ? LocalizedStringKey("Enter API key") : LocalizedStringKey("Replace saved key"),text:$key).textInputAutocapitalization(.never).autocorrectionDisabled()
            HStack { Button("Save") { if Keys.save(provider,key) { message="Saved"; key=""; onSave() } else { message="Keychain error" } }.disabled(key.isEmpty || key.utf8.count>4096 || !key.utf8.allSatisfy{ (33...126).contains($0) }); Button("Delete API key",role:.destructive) { if Keys.save(provider,"") { message="Removed"; key=""; onDelete() } else { message="Keychain error" } } }.buttonStyle(.borderless)
            if !message.isEmpty { Text(LocalizedStringKey(message)).font(.caption) }
        }
    }
}
// GitHub Mark, derived from primer/octicons mark-github-16.svg (MIT; see bundled notices).
struct GitHubMark: Shape {
    func path(in rect: CGRect) -> Path {
        var p=Path()
        p.move(to:CGPoint(x:6.766,y:11.328))
        p.addCurve(to:CGPoint(x:3.25,y:7.672),control1:CGPoint(x:4.703,y:11.078),control2:CGPoint(x:3.25,y:9.594))
        p.addCurve(to:CGPoint(x:4,y:5.484),control1:CGPoint(x:3.25,y:6.891),control2:CGPoint(x:3.531,y:6.047))
        p.addCurve(to:CGPoint(x:4.063,y:3.422),control1:CGPoint(x:3.797,y:4.969),control2:CGPoint(x:3.828,y:3.875))
        p.addCurve(to:CGPoint(x:6.031,y:4.125),control1:CGPoint(x:4.688,y:3.344),control2:CGPoint(x:5.531,y:3.672))
        p.addCurve(to:CGPoint(x:8.016,y:3.844),control1:CGPoint(x:6.625,y:3.938),control2:CGPoint(x:7.25,y:3.844))
        p.addCurve(to:CGPoint(x:9.969,y:4.109),control1:CGPoint(x:8.781,y:3.844),control2:CGPoint(x:9.406,y:3.938))
        p.addCurve(to:CGPoint(x:11.938,y:3.422),control1:CGPoint(x:10.453,y:3.672),control2:CGPoint(x:11.313,y:3.344))
        p.addCurve(to:CGPoint(x:11.984,y:5.469),control1:CGPoint(x:12.156,y:3.844),control2:CGPoint(x:12.188,y:4.937))
        p.addCurve(to:CGPoint(x:12.75,y:7.672),control1:CGPoint(x:12.484,y:6.062),control2:CGPoint(x:12.75,y:6.859))
        p.addCurve(to:CGPoint(x:9.203,y:11.312),control1:CGPoint(x:12.75,y:9.594),control2:CGPoint(x:11.297,y:11.047))
        p.addCurve(to:CGPoint(x:10.093,y:13.266),control1:CGPoint(x:9.734,y:11.656),control2:CGPoint(x:10.093,y:12.406))
        p.addLine(to:CGPoint(x:10.093,y:14.891))
        p.addCurve(to:CGPoint(x:10.953,y:15.438),control1:CGPoint(x:10.093,y:15.359),control2:CGPoint(x:10.484,y:15.625))
        p.addCurve(to:CGPoint(x:16,y:8.03),control1:CGPoint(x:13.781,y:14.359),control2:CGPoint(x:16,y:11.53))
        p.addCurve(to:CGPoint(x:7.984,y:0),control1:CGPoint(x:16,y:3.61),control2:CGPoint(x:12.406,y:0))
        p.addCurve(to:CGPoint(x:0,y:8.031),control1:CGPoint(x:3.563,y:0),control2:CGPoint(x:0,y:3.61))
        p.addCurve(to:CGPoint(x:5.172,y:15.453),control1:CGPoint(x:-0.00922,y:11.34674),control2:CGPoint(x:2.05818,y:14.31354))
        p.addCurve(to:CGPoint(x:6,y:14.906),control1:CGPoint(x:5.594,y:15.609),control2:CGPoint(x:6,y:15.328))
        p.addLine(to:CGPoint(x:6,y:13.656))
        p.addCurve(to:CGPoint(x:5.25,y:13.812),control1:CGPoint(x:5.781,y:13.75),control2:CGPoint(x:5.5,y:13.812))
        p.addCurve(to:CGPoint(x:3.172,y:12.203),control1:CGPoint(x:4.219,y:13.812),control2:CGPoint(x:3.61,y:13.25))
        p.addCurve(to:CGPoint(x:2.453,y:11.484),control1:CGPoint(x:3,y:11.781),control2:CGPoint(x:2.812,y:11.531))
        p.addCurve(to:CGPoint(x:2.203,y:11.297),control1:CGPoint(x:2.266,y:11.469),control2:CGPoint(x:2.203,y:11.391))
        p.addCurve(to:CGPoint(x:2.828,y:10.969),control1:CGPoint(x:2.203,y:11.109),control2:CGPoint(x:2.516,y:10.969))
        p.addCurve(to:CGPoint(x:4.078,y:11.829),control1:CGPoint(x:3.281,y:10.969),control2:CGPoint(x:3.672,y:11.25))
        p.addCurve(to:CGPoint(x:5.109,y:12.484),control1:CGPoint(x:4.391,y:12.281),control2:CGPoint(x:4.718,y:12.484))
        p.addCurve(to:CGPoint(x:6.109,y:11.984),control1:CGPoint(x:5.5,y:12.484),control2:CGPoint(x:5.75,y:12.344))
        p.addCurve(to:CGPoint(x:6.766,y:11.328),control1:CGPoint(x:6.375,y:11.719),control2:CGPoint(x:6.579,y:11.484))
        p.closeSubpath()
        let scale=min(rect.width,rect.height)/16
        return p.applying(CGAffineTransform(scaleX:scale,y:scale)).applying(CGAffineTransform(translationX:rect.midX-8*scale,y:rect.midY-8*scale))
    }
}
struct SettingsView: View {
    @ObservedObject var model: Model
    @Binding var navigation: MainNavigationPreferences
    var openGuide: () -> Void
    var links: [MainDestination] = []
    var navigate: (MainDestination)->Void = {_ in}
    @State private var activeTab:SettingsTab = .general
    @State private var query=""
    @State private var index=SettingsSearchIndex()
    @State private var indexedLocales:[String]=[]
    @Environment(\.scenePhase) private var scenePhase
    private func refreshSearch() {
        let active=model.locale == "system" ? (Bundle.main.preferredLocalizations.first ?? "en") : model.locale
        let languages=SettingsSearchIndex.eligibleLocales(available:Bundle.main.localizations,preferred:Locale.preferredLanguages,active:active)
        guard languages != indexedLocales else { return }
        indexedLocales=languages
        index=SettingsSearchIndex(locales:languages) { key,language in
            guard let path=Bundle.main.path(forResource:language,ofType:"lproj"),let bundle=Bundle(path:path) else { return key }
            return bundle.localizedString(forKey:key,value:key,table:nil)
        }
    }
    @ViewBuilder private func settingsSection(_ group:SettingsGroup) -> some View {
        switch group {
        case .language:
                Section("Language") {
                    Picker("Language",selection:$model.locale) { Text("System").tag("system"); Text("English").tag("en"); Text("Русский").tag("ru") }
                }
        case .guide:
                Section("Guide") { Button(action:openGuide) { Label("Open guide",systemImage:"book") } }
        case .retention:
                Section("History") {
                    Picker("Automatically empty Trash",selection:$model.trashRetention) {
                        Text("7 days").tag(TrashRetention.seven); Text("30 days").tag(TrashRetention.thirty); Text("90 days").tag(TrashRetention.ninety); Text("Never").tag(TrashRetention.never)
                    }
                    Text("Each item expires based on when it was deleted, not when the Trash was last emptied. Cleanup runs while the app is open.").font(.caption).foregroundStyle(.secondary)
                }
        case .about:
                Section("About") {
                    HStack { Text("Version"); Spacer(); Text(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "—").foregroundStyle(.secondary) }
                    Link(destination:URL(string:"https://github.com/lgg/youtube-transcript-mobile")!) {
                        HStack(spacing:10) {
                            GitHubMark().fill(Color.primary).frame(width:23,height:23)
                            Text("Star Project on GitHub").fontWeight(.medium)
                            Spacer()
                            Image(systemName:"star").foregroundStyle(.secondary)
                            Image(systemName:"chevron.right").font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
                        }.foregroundStyle(.primary)
                    }
                    Link("Privacy",destination:URL(string:"https://github.com/lgg/youtube-transcript-mobile/blob/master/docs/privacy.md")!)
                }
        case .theme:
                Section("Appearance") {
                    Picker("Theme",selection:$model.theme) { Text("System").tag("system"); Text("Light").tag("light"); Text("Dark").tag("dark") }
                }
        case .navigation:
                Section("Navigation") {
                    Toggle("Show tab bar",isOn:$navigation.showBar)
                    Toggle("Show tab labels",isOn:$navigation.showLabels)
                    ForEach(navigation.order) { destination in
                        HStack(spacing:8) {
                            Toggle(isOn:Binding(get:{navigation.visible.contains(destination)},set:{navigation.setVisible(destination,$0)})) {
                                Label(model.translate(destination.titleKey),systemImage:destination.icon)
                            }.disabled(navigation.visible.contains(destination) && navigation.visible.count<=2)
                            Button { navigation.move(destination,by:-1) } label: { Image(systemName:"chevron.up") }
                                .buttonStyle(.borderless).disabled(navigation.order.first==destination).accessibilityLabel("Move up")
                            Button { navigation.move(destination,by:1) } label: { Image(systemName:"chevron.down") }
                                .buttonStyle(.borderless).disabled(navigation.order.last==destination).accessibilityLabel("Move down")
                        }
                    }.onMove { navigation.reorder(from:$0,to:$1) }
                    Text("Keep at least two tabs visible, or hide the entire tab bar.").font(.caption).foregroundStyle(.secondary)
                    Button("Reset navigation") { navigation=MainNavigationPreferences() }
                }
        case .clipboard:
                Section("Quick access") {
                    Toggle("Automatically paste YouTube links",isOn:$model.autoPaste).tint(.green)
                    Toggle("Automatically get transcript after pasting",isOn:$model.autoFetch).tint(.green).disabled(!model.autoPaste)
                    Text("New clipboard links replace the current link. When automatic retrieval is enabled, the detected link is sent to your configured providers after you allow paste.").font(.caption).foregroundStyle(.secondary)
                }
        case .automation:
                Section("Automation") {
                    Toggle("Allow native Shortcuts actions",isOn:$model.automationIntents)
                    Toggle("Automatically process deep links",isOn:$model.automationLinks)
                    Toggle("Automatically process shared links",isOn:$model.automationShares)
                    Toggle("Allow automatic result copy",isOn:$model.automationCopy)
                    Toggle("Allow trusted result callbacks",isOn:$model.automationCallbacks)
                    if model.automationCallbacks {
                        Toggle("Allow system Shortcuts callbacks",isOn:$model.automationSystemCallbacks)
                        TextField("Completion shortcut name (optional)",text:$model.completionShortcutName)
                        Text("A completion shortcut receives status metadata. Enable automatic copy to pass the full text through the clipboard. Configure Open App in that shortcut to return to a chosen app.").font(.caption).foregroundStyle(.secondary)
                        TextEditor(text:$model.trustedCallbacks).frame(minHeight:70)
                            .accessibilityLabel("Trusted callback URLs")
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                        Text("One exact destination per line, including its query parameters. Only authorize apps and workflows you trust with transcript text.").font(.caption).foregroundStyle(.secondary)
                    }
                }
        case .profile:
                Section("Preset") {
                    Picker("Fallback profile",selection:Binding(get:{model.activeProfile},set:{if let id=$0 {model.selectProfile(id)}})) {
                        ForEach(model.profiles) { p in Text(p.name.isEmpty ? model.translate("Default profile") : p.name).tag(Optional(p.id)) }
                    }
                    Button("New profile") { profileName=""; renamingProfile=false; editingProfile=true }.disabled(model.profiles.count>=20)
                    Button("Rename profile") { profileName=model.profiles.first{$0.id==model.activeProfile}?.name ?? ""; renamingProfile=true; editingProfile=true }
                    Button("Delete profile",role:.destructive) { confirmProfileDelete=true }.disabled(model.profiles.count<=1)
                    Button { model.useRecommendedProfile() } label: { Label("Apply recommended chain",systemImage:"arrow.counterclockwise") }.disabled(model.profiles.count>=20 && !model.profiles.contains{$0.order==Provider.recommended})
                }
        case .providerMode:
                Section("Providers") {
                    Toggle("Sequential fallback",isOn:$model.chain).tint(.green)
                    if model.chain {
                        HStack { Text("Timeout per provider"); Spacer(); Text("\(Int(model.timeout)) s").foregroundStyle(.secondary).monospacedDigit() }
                        Slider(value:$model.timeout,in:10...90,step:5) { Text("Timeout per provider") }
                    } else {
                        HStack { Text("Single-provider timeout"); Spacer(); Text("90 s").foregroundStyle(.secondary) }
                    }
                }
        case .chain:
                Section {
                    ForEach(Array(model.order.enumerated()),id:\.element.id) { index,p in
                        HStack(spacing:10) {
                            Text("\(index+1)").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                            Text(model.name(p))
                            Spacer(minLength:4)
                            if model.requiresKey(p) { Button { addAfterKey=false; keyProvider=p } label: { Text("API").font(.caption2.weight(.semibold)).padding(4).background(.quaternary,in:Capsule()) }.buttonStyle(.borderless).accessibilityLabel("Manage API key") }
                            Button { if index > 0 { model.order.swapAt(index,index-1) } } label: { Image(systemName:"chevron.up") }.buttonStyle(.borderless).disabled(index==0).accessibilityLabel("Move up")
                            Button { if index+1 < model.order.count { model.order.swapAt(index,index+1) } } label: { Image(systemName:"chevron.down") }.buttonStyle(.borderless).disabled(index+1>=model.order.count).accessibilityLabel("Move down")
                            Button { model.order.removeAll{$0==p} } label: { Image(systemName:"minus.circle").foregroundStyle(.red) }.buttonStyle(.borderless).disabled(model.order.count<=1).accessibilityLabel("Remove provider")
                        }
                    }.onMove { model.order.move(fromOffsets:$0,toOffset:$1) }
                } header: {
                    HStack { Text("Active chain"); Spacer(); Text("\(model.order.count)/10").monospacedDigit() }
                } footer: { Text("Providers are tried in order. Use Edit to drag and reorder.") }
        case .availableProviders:
                Section("Available providers") {
                    ForEach(model.catalog.filter{!model.order.contains($0)}) { p in
                        HStack {
                            VStack(alignment:.leading,spacing:4) {
                                Text(model.name(p))
                                if model.requiresKey(p) { Text(Keys.read(p).isEmpty ? LocalizedStringKey("API key required") : LocalizedStringKey("API key saved")).font(.caption).foregroundStyle(.secondary) }
                                else if p.isCustom { Text("Self-hosted").font(.caption).foregroundStyle(.secondary) }
                                else if p.probeFailed { Text("Previous probes failed").font(.caption).foregroundStyle(.secondary) }
                                else if p.archiveOnly { Text("Archive only").font(.caption).foregroundStyle(.secondary) }
                                else if !Provider.recommended.contains(p) { Text("Experimental").font(.caption).foregroundStyle(.secondary) }
                            }
                            Spacer()
                            if model.requiresKey(p) { Button { addAfterKey=false; keyProvider=p } label: { Image(systemName:"key").foregroundStyle(.secondary) }.buttonStyle(.borderless).accessibilityLabel("Manage API key") }
                            Button {
                                if model.requiresKey(p) && Keys.read(p).isEmpty { addAfterKey=true; keyProvider=p }
                                else if model.order.count<10 { model.order.append(p) }
                            } label: { Image(systemName:"plus.circle").foregroundStyle(.green) }.buttonStyle(.borderless).disabled(model.order.count>=10).accessibilityLabel("Add provider")
                        }
                    }
                }
        case .customProviders:
                Section("Custom providers") {
                    ForEach(model.customProviders) { p in
                        Button { customEditor=p } label: {
                            HStack { VStack(alignment:.leading) { Text(p.name); Text(p.endpoint).font(.caption).foregroundStyle(.secondary).lineLimit(1) }; Spacer(); Image(systemName:"chevron.right").foregroundStyle(.secondary) }
                        }
                    }
                    Button { customEditor=CustomProvider() } label: { Label("Add custom provider",systemImage:"plus.circle") }.disabled(model.customProviders.count>=30)
                }
        }
    }
    @State private var keyProvider: Provider?
    @State private var addAfterKey=false
    @State private var editMode: EditMode = .inactive
    @State private var customEditor: CustomProvider?
    @State private var profileName = ""
    @State private var editingProfile = false
    @State private var renamingProfile = false
    @State private var profileError = false
    @State private var confirmProfileDelete = false
    var body: some View {
        NavigationStack {
            VStack(spacing:0) {
                HStack(spacing:8) {
                    Image(systemName:"magnifyingglass").foregroundStyle(.secondary)
                    TextField("Search settings",text:$query).autocorrectionDisabled()
                    if !query.isEmpty {
                        Button { query="" } label: { Image(systemName:"xmark.circle.fill").foregroundStyle(.secondary) }.accessibilityLabel("Clear")
                    }
                }.padding(10).background(Color(uiColor:.secondarySystemBackground),in:RoundedRectangle(cornerRadius:12)).padding(.horizontal).padding(.top,8)
                ScrollView(.horizontal,showsIndicators:false) {
                    HStack(spacing:6) {
                        ForEach(SettingsTab.allCases) { tab in
                            Button {
                                activeTab=tab
                                editMode = .inactive
                            } label: {
                                Text(model.translate(tab.titleKey)).font(.subheadline.weight(.medium))
                                    .fixedSize().padding(.horizontal,12).padding(.vertical,9)
                                    .background(activeTab==tab ? Color(uiColor:.tertiarySystemFill) : Color.clear,in:Capsule())
                            }.buttonStyle(.plain)
                             .accessibilityAddTraits(activeTab==tab ? .isSelected : [])
                        }
                    }.padding(.horizontal)
                }.padding(.vertical,8)
                ZStack {
                    ForEach(SettingsTab.allCases) { tab in
                        Form { ForEach(SettingsGroup.allCases.filter{$0.tab==tab}) { settingsSection($0) } }
                            .opacity(query.isEmpty && tab==activeTab ? 1 : 0)
                            .allowsHitTesting(query.isEmpty && tab==activeTab)
                            .accessibilityHidden(!query.isEmpty || tab != activeTab)
                    }
                    if !query.isEmpty {
                        let results=index.results(query:query,preferred:activeTab)
                        Form {
                            if results.isEmpty { Text("No matching settings").foregroundStyle(.secondary) }
                            ForEach(results) { group in
                                Text(model.translate(group.tab.titleKey)+" · "+model.translate(group.titleKey))
                                    .font(.caption).foregroundStyle(.secondary)
                                settingsSection(group)
                            }
                        }
                    }
                }
            }.navigationTitle("Settings").toolbar {
                ToolbarItemGroup(placement:.navigationBarTrailing) {
                    DestinationActions(destinations:links,open:navigate)
                    if activeTab == .providers || activeTab == .appearance || !query.isEmpty {
                        Button { withAnimation { editMode = editMode == .active ? .inactive : .active } } label: {
                            Text(editMode == .active ? LocalizedStringKey("Done") : LocalizedStringKey("Edit"))
                        }
                    }
                }
            }.environment(\.editMode,$editMode)
            .onAppear { refreshSearch() }
            .onChange(of:scenePhase) { value in if value == .active { refreshSearch() } }
            .sheet(item:$keyProvider) { p in NavigationStack { Form { Section { KeyEditor(provider:p,onSave:{ model.keyRevision += 1; if addAfterKey && model.order.count<10 && !model.order.contains(p) { model.order.append(p); keyProvider=nil } },onDelete:{ model.keyRevision += 1 }) } }.navigationTitle(model.name(p)).toolbar { ToolbarItem(placement:.cancellationAction) { Button("Cancel") { keyProvider=nil } } } } }
            .sheet(item:$customEditor) { p in CustomProviderEditor(profile:p,model:model) }
            .alert(renamingProfile ? LocalizedStringKey("Rename profile") : LocalizedStringKey("New profile"),isPresented:$editingProfile) {
                TextField("Profile name",text:$profileName)
                Button("Save") { profileError = !(renamingProfile ? model.renameProfile(profileName) : model.saveProfile(profileName)) }
                Button("Cancel",role:.cancel) {}
            }
            .alert("Invalid or duplicate profile name",isPresented:$profileError) { Button("OK",role:.cancel) {} }
            .confirmationDialog("Delete profile",isPresented:$confirmProfileDelete) { Button("Delete",role:.destructive) {model.removeProfile()} }
            .onChange(of:model.autoPaste) { enabled in if !enabled { model.suspendClipboardInspection() }; model.preferences() }
            .onChange(of:model.autoFetch) { _ in model.preferences() }
            .onChange(of:model.automationLinks) { _ in model.preferences() }
            .onChange(of:model.automationShares) { _ in model.preferences() }
            .onChange(of:model.automationCopy) { _ in model.preferences() }
            .onChange(of:model.automationCallbacks) { _ in model.preferences() }
            .onChange(of:model.automationIntents) { _ in model.preferences() }
            .onChange(of:model.trustedCallbacks) { _ in model.preferences() }
            .onChange(of:model.automationSystemCallbacks) { _ in model.preferences() }
            .onChange(of:model.completionShortcutName) { _ in model.preferences() }
            .onChange(of:model.trashRetention) { _ in model.preferences(); model.expireTrash() }
            .onChange(of:model.theme) { _ in model.preferences() }
            .onChange(of:model.locale) { _ in model.preferences() }
            .onChange(of:model.chain) { _ in model.cancel(); model.result=nil; model.preferences() }
            .onChange(of:model.order) { _ in model.cancel(); model.result=nil; model.preferences() }
            .onChange(of:model.timeout) { _ in model.preferences() }
        }
    }
}
struct CustomProviderEditor: View {
    @State var profile: CustomProvider
    @ObservedObject var model: Model
    @Environment(\.dismiss) private var dismiss
    @State private var testInput=""
    @State private var testStatus=""
    @State private var testing=false
    @State private var token=""
    @State private var deleteConfirm=false
    @State private var testTask: Task<Void,Never>?
    private var existing: Bool { model.customProviders.contains{$0.id==profile.id} }
    private var key: String { token.isEmpty ? Keys.read(profile.provider) : token }
    private var valid: Bool { (try? profile.request(id:"dQw4w9WgXcQ",key:key)) != nil }
    var body: some View {
        NavigationStack {
            Form {
                Section("Endpoint") {
                    TextField("Name",text:$profile.name)
                    TextField("https://server.example/transcript",text:$profile.endpoint).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    Picker("Method",selection:$profile.method) { Text("GET").tag("GET"); Text("POST").tag("POST") }
                    TextField("Parameter name",text:$profile.parameter).textInputAutocapitalization(.never).autocorrectionDisabled()
                    Toggle("Send video ID instead of URL",isOn:$profile.sendID)
                    Text("HTTPS recommended. HTTP is limited to local addresses without credentials.").font(.caption).foregroundStyle(.secondary)
                }
                Section("Response") {
                    Picker("Format",selection:$profile.format) { Text("JSON").tag("json"); Text("Plain text").tag("text") }
                    if profile.format=="json" {
                        TextField("Response path (e.g. data.transcript)",text:$profile.responsePath).textInputAutocapitalization(.never).autocorrectionDisabled()
                        TextField("Segment text field",text:$profile.textField).textInputAutocapitalization(.never).autocorrectionDisabled()
                        TextField("Segment start field (seconds)",text:$profile.startField).textInputAutocapitalization(.never).autocorrectionDisabled()
                        Text("Use an empty path for a root JSON string or array.").font(.caption).foregroundStyle(.secondary)
                    }
                }
                Section("Authentication") {
                    TextField("Header (empty = no authentication)",text:$profile.authHeader).textInputAutocapitalization(.never).autocorrectionDisabled()
                    if profile.requiresKey {
                        Toggle("Bearer token",isOn:$profile.bearer)
                        SecureField(Keys.read(profile.provider).isEmpty ? LocalizedStringKey("Enter API key") : LocalizedStringKey("Replace saved key"),text:$token).textInputAutocapitalization(.never).autocorrectionDisabled()
                    }
                    if existing && !Keys.read(profile.provider).isEmpty {
                        Button("Delete API key",role:.destructive) { if Keys.save(profile.provider,"") { token=""; testStatus="Removed"; model.keyRevision += 1 } else { testStatus="Keychain error" } }.disabled(testing)
                    }
                }
                Section("Test connection") {
                    TextField("YouTube link or video ID",text:$testInput).textInputAutocapitalization(.never).autocorrectionDisabled()
                    Button("Test connection") {
                        guard let id=Video.parse(testInput) else { return }
                        testing=true; testStatus=""
                        let p=profile, k=key
                        testTask=Task {
                            defer { testing=false }
                            do {
                                let transcript=try await Client.fetch(p.provider,id:id,key:k,timeout:model.timeout,custom:p)
                                if !Task.isCancelled { testStatus="OK · \(transcript.plain.count)" }
                            } catch { if !Task.isCancelled { testStatus=model.describe(error) } }
                        }
                    }.disabled(!valid || Video.parse(testInput)==nil || testing)
                    if testing { ProgressView() }
                    if !testStatus.isEmpty { Text(LocalizedStringKey(testStatus)).font(.caption) }
                }
                if existing { Section { Button("Delete provider",role:.destructive) { deleteConfirm=true } } }
            }.disabled(testing)
            .navigationTitle("Custom provider")
            .toolbar {
                ToolbarItem(placement:.cancellationAction) { Button("Cancel") { testTask?.cancel(); dismiss() } }
                ToolbarItem(placement:.confirmationAction) {
                    Button("Save") {
                        if !token.isEmpty && !Keys.save(profile.provider,token) { testStatus="Keychain error"; return }
                        model.saveCustom(profile); model.keyRevision += 1; dismiss()
                    }.disabled(!valid || testing)
                }
            }
            .confirmationDialog("Delete provider",isPresented:$deleteConfirm,titleVisibility:.visible) {
                Button("Delete provider and API key",role:.destructive) { if Keys.save(profile.provider,"") { model.deleteCustom(profile); dismiss() } else { testStatus="Keychain error" } }
            } message: { Text("This permanently removes the custom profile and its saved key. To keep them, remove the provider only from the active chain.") }
            .onDisappear { testTask?.cancel() }
        }
    }
}

enum ShortcutSigner {
    struct Response: Decodable {
        let success: Bool
        let file: SignedFile?
    }
    struct SignedFile: Decodable {
        let content_base64: String
        let format: String
        let signing_mode: String
        let size: Int
        let input_sha256: String
        let signed_sha256: String
    }
    static func digest(_ data: Data) -> String {
        SHA256.hash(data:data).map{String(format:"%02x",$0)}.joined()
    }
    static func sign(_ raw: Data, share: Bool) async throws -> URL {
        let filename=share ? "YouTube Transcript - Share.shortcut" : "YouTube Transcript.shortcut"
        var req=URLRequest(url:URL(string:"https://sign.shortcuty.app/api/v1/sign?response=json")!)
        req.httpMethod="POST"; req.httpBody=raw; req.timeoutInterval=90
        req.setValue("application/octet-stream",forHTTPHeaderField:"Content-Type")
        req.setValue(filename,forHTTPHeaderField:"X-Filename")
        let config=URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies=false; config.urlCache=nil
        let session=URLSession(configuration:config,delegate:NoRedirect(),delegateQueue:nil)
        defer { session.finishTasksAndInvalidate() }
        let (data,response)=try await Client.boundedData(session,request:req,limit:8*1024*1024)
        guard let http=response as? HTTPURLResponse,(200...299).contains(http.statusCode),data.count<=8*1024*1024 else { throw TranscriptError.malformed }
        let decoded=try JSONDecoder().decode(Response.self,from:data)
        guard decoded.success,let file=decoded.file,file.format=="AEA1",file.signing_mode=="anyone",
              let signed=Data(base64Encoded:file.content_base64),signed.count==file.size,
              signed.starts(with:Data("AEA1".utf8)),digest(raw)==file.input_sha256.lowercased(),
              digest(signed)==file.signed_sha256.lowercased() else { throw TranscriptError.malformed }
        let folder=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString,isDirectory:true)
        try FileManager.default.createDirectory(at:folder,withIntermediateDirectories:true)
        let url=folder.appendingPathComponent(filename)
        try signed.write(to:url,options:.atomic)
        return url
    }
}

struct GuideView: View {
    var links: [MainDestination] = []
    var navigate: (MainDestination)->Void = {_ in}
    @AppStorage("guideMethod") private var method="direct"
    @AppStorage("containerLaunchURL") private var launch=""
    @State private var example=""
    @State private var testAuto=false
    @State private var testCopy=false
    @State private var testCallback=""
    @State private var testReturn=false
    @Environment(\.openURL) private var openURL
    @State private var copied=false
    @State private var signing=false
    @State private var confirmSigning=false
    @State private var shareShortcut=false
    @State private var signedURL: URL?
    @AppStorage("shortcutEmbeddedIcon") private var includeIcon=true
    @AppStorage("shortcutAutoProcess") private var autoProcess=false
    @State private var signingError=false
    private var launchURL: URL? { LaunchLink.container(launch) }
    private var testURL: URL? {
        guard let id=Video.parse(example) else { return nil }
        let callback=testCallback.trimmingCharacters(in:.whitespacesAndNewlines)
        guard callback.isEmpty || URL(string:callback) != nil else { return nil }
        let request=AutomationRequest(video:id,auto:testAuto,copy:testCopy,returnFocus:testReturn,success:callback.isEmpty ? nil : URL(string:callback))
        guard let guest=request.url() else { return nil }
        return method=="container" ? LaunchLink.container(launch,guest:guest) : guest
    }
    private var sharePrefix: String? {
        guard let url=launchURL else { return nil }
        return url.absoluteString + "&open-url="
    }
    func copy(_ text: String) { UIPasteboard.general.string=text; copied=true }
    private static func embeddedIcon() -> Data? {
        guard let url=Bundle.main.url(forResource:"ShortcutIcon",withExtension:"png"),
              let image=UIImage(contentsOfFile:url.path) else { return nil }
        let format=UIGraphicsImageRendererFormat()
        format.scale=1
        return UIGraphicsImageRenderer(size:CGSize(width:256,height:256),format:format).image { _ in
            image.draw(in:CGRect(x:0,y:0,width:256,height:256))
        }.pngData()
    }
    private func signShortcut() {
        let container=method=="container" ? launch : nil
        let share=shareShortcut
        let embed=includeIcon
        let automate=autoProcess
        signing=true; signedURL=nil
        Task {
            defer { signing=false }
            do {
                let png: Data? = embed ? Self.embeddedIcon() : nil
                let raw=try ShortcutBuilder.build(container:container,share:share,iconPNG:png,automate:automate)
                signedURL=try await ShortcutSigner.sign(raw,share:share)
            } catch { signingError=true }
        }
    }
    var body: some View {
        NavigationStack {
            Form {
                Section("Installation method") {
                    Picker("Installation method",selection:$method) { Text("Direct / AltStore / SideStore / Feather").tag("direct"); Text("LiveContainer").tag("container") }.disabled(signing)
                    Link(destination:URL(string:"https://lgg.github.io/youtube-transcript-mobile/#ios")!) { Label("Installation and updates",systemImage:"arrow.up.right.square") }
                    Text("TestFlight and App Store distribution are not currently available.").font(.caption).foregroundStyle(.secondary)
                }
                if method=="container" {
                    Section("Home screen icon") {
                        Text("In LiveContainer, hold the app, choose Add to Home Screen, then Copy Launch URL and Save App Icon.")
                        TextField("LiveContainer launch URL",text:$launch).disabled(signing).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                        Button { launch=UIPasteboard.general.string ?? "" } label: { Label("Paste",systemImage:"clipboard") }.disabled(signing)
                        if let url=launchURL {
                            Button { copy(url.absoluteString) } label: { Label("Copy launch URL",systemImage:"doc.on.doc") }
                            Button { openURL(url) } label: { Label("Test launch",systemImage:"play.circle") }
                        } else if !launch.isEmpty { Text("Invalid LiveContainer launch URL").foregroundStyle(.red) }
                        Text("Create a shortcut using Open URLs, or LiveContainer’s Launch App action if available. Paste the copied URL and test it. Choose Add to Home Screen and select the saved icon.")
                        Link(destination:URL(string:"https://livecontainer.github.io/docs/guides/add-to-home-screen")!) { Text("LiveContainer instructions") }
                    }
                } else {
                    Section("Home screen icon") { Text("A directly installed app already has a Home Screen icon. To create another, use Open App in Shortcuts and add it to the Home Screen.") }
                }
                Section("Share from YouTube") {
                    if method=="container" {
                        Text("If LiveContainer appears in the share sheet, choose it and select YouTube Transcript. Otherwise create a shortcut using the following actions.")
                        Text("Enable Show in Share Sheet and accept URLs or Text. Encode Shortcut Input for the URL query, build the guest URL, Base64 Encode it without line breaks, URL Encode that result, append it to the launch prefix and use Open URLs.")
                        if let prefix=sharePrefix { Button { copy(prefix) } label: { Label("Copy launch prefix",systemImage:"doc.on.doc") } }
                        Text("Fallback: copy Shortcut Input to the clipboard, then open the saved launch URL. A new YouTube link replaces the current one when automatic paste is enabled. Allow paste if prompted.")
                    } else {
                        Text("When retained during signing, the native share extension appears in Share. It uses public providers and can copy the full transcript. Use a Shortcut with Get YouTube Transcript to use your saved profile.")
                        Text("Create a shortcut, enable Show in Share Sheet and accept URLs or Text. URL Encode Shortcut Input, append to the guest URL prefix, then use Open URLs.")
                    }
                    Button { copy("youtubetranscript://transcript?url=") } label: { Label("Copy guest URL prefix",systemImage:"doc.on.doc") }
                    Link(destination:URL(string:"https://support.apple.com/guide/shortcuts/input-types-apd7644168e1/ios")!) { Text("Apple Shortcuts instructions") }
                    Button { if let url=URL(string:"shortcuts://") { openURL(url) } } label: { Label("Open Shortcuts",systemImage:"arrow.up.right.square") }
                    Text("Shortcuts must be signed for file import. These steps do not require a separate Apple signing account.")
                        .font(.caption).foregroundStyle(.secondary)
                }
                Section("Automation and return") {
                    Text("For direct installation, use Get YouTube Transcript in Shortcuts. For LiveContainer, enable automatic deep links and configure a completion shortcut in Settings. Copy the full text only if desired.")
                    Text("On iOS 18.2 or newer, try Get Current App before opening the guest and Open App after a successful callback. If it captures Shortcuts or cannot resume, choose a fixed return app in the completion shortcut instead. Test on your device.")
                    Link(destination:URL(string:"https://github.com/lgg/youtube-transcript-mobile/blob/master/docs/automation.md")!) { Text("Automation guide") }
                }
                Section("Ready-made shortcuts") {
                    Toggle("Automatically process shared video",isOn:$autoProcess).disabled(signing)
                    Text("Enable automatic deep links in Settings first. The shortcut does not force the app to close.").font(.caption).foregroundStyle(.secondary)
                    Toggle("Include app icon (experimental)",isOn:$includeIcon).tint(.green).disabled(signing)
                    Text("The icon is embedded in the shortcut before signing. iOS may ignore custom shortcut images for Home Screen icons. If signing or importing fails, turn this option off and regenerate.").font(.caption).foregroundStyle(.secondary)
                    Button { shareShortcut=false; confirmSigning=true } label: { Label("Generate Home Screen shortcut",systemImage:"plus.app") }
                        .disabled(signing || (method=="container" && launchURL==nil))
                    Button { shareShortcut=true; confirmSigning=true } label: { Label("Generate Share Sheet shortcut",systemImage:"square.and.arrow.up") }
                        .disabled(signing || (method=="container" && launchURL==nil))
                    if signing { ProgressView("Signing shortcut…") }
                    if let file=signedURL {
                        ShareLink(item:file) { Label("Export signed shortcut",systemImage:"square.and.arrow.up") }
                        Text("Save to Files, open the shortcut, and choose Add Shortcut. For a Home Screen icon, open its details and choose Add to Home Screen.")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                    Text("Optional online signing by Shortcuty. Manual setup above works without it.")
                        .font(.caption).foregroundStyle(.secondary)
                }
                Section("Test link forwarding") {
                    TextField("YouTube link or video ID",text:$example).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    Toggle("Automatically process test link",isOn:$testAuto)
                    Toggle("Copy test result",isOn:$testCopy)
                    Toggle("Return to completion shortcut",isOn:$testReturn)
                    TextField("Success callback URL (optional)",text:$testCallback).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    if let url=testURL {
                        Button { copy(url.absoluteString) } label: { Label("Copy test URL",systemImage:"doc.on.doc") }
                        Button { openURL(url) } label: { Label("Test launch",systemImage:"play.circle") }
                    }
                }
                Section("App icon") {
                    if let imageURL=Bundle.main.url(forResource:"ShortcutIcon",withExtension:"png") {
                        ShareLink(item:imageURL) { Label("Export app icon",systemImage:"square.and.arrow.up") }
                    } else { Text("For LiveContainer, use Save App Icon in its app menu.") }
                }
            }.navigationTitle("Guide").toolbar {
                ToolbarItemGroup(placement:.navigationBarTrailing) { DestinationActions(destinations:links,open:navigate) }
            }
            .onChange(of:includeIcon) { _ in signedURL=nil }
            .onChange(of:autoProcess) { _ in signedURL=nil }
            .onChange(of:method) { _ in signedURL=nil }
            .onChange(of:launch) { _ in signedURL=nil }
            .alert("Copied",isPresented:$copied) { Button("OK",role:.cancel) {} }
            .confirmationDialog("Sign via Shortcuty?",isPresented:$confirmSigning,titleVisibility:.visible) {
                Button("Send and sign") { signShortcut() }
                Button("Cancel",role:.cancel) {}
            } message: { Text("The generated workflow, including your LiveContainer launch URL and container identifier if configured, will be sent to Shortcuty. No API keys, transcripts or video links are sent.") }
            .alert("Signing failed",isPresented:$signingError) { Button("OK",role:.cancel) {} } message: { Text("Try again or use the manual Shortcuts instructions.") }
        }
    }
}
@main struct TranscriptApp: App {
    @StateObject private var model = Model.shared
    @State private var destination:MainDestination = .transcript
    @State private var navigation=MainNavigationPreferences.decode(UserDefaults.standard.data(forKey:"navigationPreferencesV1"))
    @ViewBuilder private func destinationView(_ value:MainDestination) -> some View {
        let links=navigation.fallbacks(from:value)
        switch value {
        case .guide: GuideView(links:links,navigate:{destination=$0})
        case .transcript: Home(model:model,isSelected:destination == .transcript,links:links,navigate:{destination=$0})
        case .history: HistoryView(model:model,open:{destination = .transcript},links:links,navigate:{destination=$0})
        case .settings: SettingsView(model:model,navigation:$navigation,openGuide:{destination = .guide},links:links,navigate:{destination=$0})
        }
    }
    @Environment(\.scenePhase) private var scenePhase
    var body: some Scene {
        WindowGroup {
            Group {
                if navigation.showBar && navigation.visible.contains(destination) {
                    TabView(selection:$destination) {
                        ForEach(navigation.visibleOrder) { value in
                            destinationView(value).tabItem {
                                if navigation.showLabels { Label(LocalizedStringKey(value.titleKey),systemImage:value.icon) }
                                else { Image(systemName:value.icon).accessibilityLabel(LocalizedStringKey(value.titleKey)) }
                            }.tag(value)
                        }
                    }.tint(.primary)
                } else {
                    destinationView(destination).safeAreaInset(edge:.bottom,spacing:0) {
                        if navigation.showBar {
                            VStack(spacing:0) {
                                Divider()
                                HStack {
                                    ForEach(navigation.visibleOrder) { value in
                                        Button { destination=value } label: {
                                            VStack(spacing:4) {
                                                Image(systemName:value.icon).font(.system(size:22))
                                                if navigation.showLabels { Text(LocalizedStringKey(value.titleKey)).font(.caption2) }
                                            }.frame(maxWidth:.infinity).padding(.vertical,7)
                                        }.buttonStyle(.plain).accessibilityLabel(LocalizedStringKey(value.titleKey))
                                    }
                                }.background(.bar)
                            }
                        }
                    }
                }
            }
            .onChange(of:navigation) { value in
                if let data=try? JSONEncoder().encode(value) { UserDefaults.standard.set(data,forKey:"navigationPreferencesV1") }
            }
            .onChange(of:navigation.showBar) { enabled in if !enabled { destination = .transcript } }
            .onOpenURL { url in
                if url.absoluteString=="youtubetranscript://launch" {
                    destination = .transcript
                    if scenePhase == .active { model.inspectClipboard() }
                } else if model.acceptURL(url) { destination = .transcript }
            }
            .onChange(of:model.completion) { _ in model.deliverCompletion() }
            .onChange(of:scenePhase) { phase in if phase == .active { model.deliverCompletion() } }
            .task(id:scenePhase) {
                guard scenePhase == .active else { return }
                model.resumeWork()
                model.expireTrash()
                while !Task.isCancelled {
                    do { try await Task.sleep(nanoseconds:60_000_000_000) } catch { return }
                    model.expireTrash()
                }
            }
            .preferredColorScheme(model.theme == "dark" ? .dark : model.theme == "light" ? .light : nil)
            .environment(\.locale,model.locale == "system" ? .current : Locale(identifier:model.locale))
            .id(model.locale)
            .onChange(of:model.locale) { _ in model.preferences() }
        }
    }
}
