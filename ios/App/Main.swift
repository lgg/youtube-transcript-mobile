import SwiftUI
import UIKit
import Security
import UniformTypeIdentifiers
import CryptoKit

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
    @Published var input = "" {
        didSet {
            if oldValue != input { cancel(); result = nil; clipboardInspection = UUID() }
        }
    }
    @Published var result: Transcript?
    @Published var history: [Transcript] = []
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
        guard let id=LaunchLink.video(url) else { return false }
        clipboardInspection=UUID(); cancel(); result=nil; input=Video.url(id); return true
    }
    @Published var timeout = 30.0
    @Published var theme = "system"
    @Published var locale = "system"
    private var task: Task<Void,Never>?
    private var generation = UUID()
    private var clipboardChange: Int?
    private var clipboardInspection=UUID()
    func inspectClipboard() {
        let board = UIPasteboard.general
        let change = board.changeCount
        guard autoPaste, input.isEmpty, !busy, clipboardChange != change else { return }
        clipboardChange = change
        clipboardInspection=UUID()
        let inspection=clipboardInspection
        board.detectPatterns(for: [.probableWebURL]) { result in
            Task { @MainActor in
                guard self.clipboardInspection == inspection, case .success(let patterns) = result, patterns.contains(.probableWebURL),
                      self.autoPaste, self.input.isEmpty, board.changeCount == change,
                      let text = board.string, let id = Video.parse(text) else { return }
                self.input = Video.url(id)
            }
        }
    }
    func manualPaste() { clipboardInspection=UUID(); clipboardChange=UIPasteboard.general.changeCount; if let value=UIPasteboard.general.string, let id=Video.parse(value) { input=Video.url(id) } }
    func clearInput() {
        clipboardInspection=UUID()
        clipboardChange = UIPasteboard.general.changeCount
        input = ""
        cancel()
        result = nil
    }
    private let store = UserDefaults.standard
    private let path = FileManager.default.urls(for:.applicationSupportDirectory,in:.userDomainMask)[0].appendingPathComponent("history.json")
    init() {
        if FileManager.default.fileExists(atPath:path.path) {
            do { history = try JSONDecoder().decode([Transcript].self,from:Data(contentsOf:path)) }
            catch { historyReadFailed=true }
        }
        if let d=store.data(forKey:"customProviders"),let saved=try? JSONDecoder().decode([CustomProvider].self,from:d) { customProviders=saved }
        if let p = store.string(forKey:"provider").flatMap(Provider.init(rawValue:)), catalog.contains(p) { selected = p }
        if store.object(forKey:"chain") != nil { chain = store.bool(forKey:"chain") }
        if let a = store.stringArray(forKey:"order") { let p = a.compactMap(Provider.init(rawValue:)).filter { catalog.contains($0) }; if !p.isEmpty { order = Array(p.prefix(10)) } }
        if store.double(forKey:"timeout") >= 10 { timeout = min(90,store.double(forKey:"timeout")) }
        theme = store.string(forKey:"theme") ?? "system"; locale = store.string(forKey:"locale") ?? "system"
        autoPaste=store.object(forKey:"autoPaste")==nil || store.bool(forKey:"autoPaste")
        if let raw=store.data(forKey:"fallbackProfiles"), let values=try? JSONDecoder().decode([FallbackProfile].self,from:raw) { profiles=Array(values.prefix(20)).map {$0.normalized(catalog:catalog)} }
        if profiles.isEmpty { profiles=[FallbackProfile(name:"",order:order,timeout:timeout).normalized(catalog:catalog)] }
        let chosen=store.string(forKey:"activeProfile").flatMap(UUID.init(uuidString:))
        let p=profiles.first(where:{$0.id==chosen}) ?? profiles[0]
        activeProfile=p.id; order=p.order; timeout=p.timeout
    }
    func preferences() {
        guard !switchingProfile else { return }
        if let index=profiles.firstIndex(where:{$0.id==activeProfile}) { profiles[index].order=order; profiles[index].timeout=timeout }
        if let data=try? JSONEncoder().encode(profiles) { store.set(data,forKey:"fallbackProfiles") }
        store.set(activeProfile?.uuidString,forKey:"activeProfile"); store.set(autoPaste,forKey:"autoPaste")
        if let data=try? JSONEncoder().encode(customProviders) { store.set(data,forKey:"customProviders") }
        store.set(selected.rawValue,forKey:"provider"); store.set(chain,forKey:"chain"); store.set(order.map(\.rawValue),forKey:"order"); store.set(timeout,forKey:"timeout"); store.set(theme,forKey:"theme"); store.set(locale,forKey:"locale")
    }
    func retryHistory() {
        guard historyReadFailed else { persist(); return }
        do {
            let saved=try JSONDecoder().decode([Transcript].self,from:Data(contentsOf:path))
            var seen=Set<String>()
            history=(history+saved).sorted{$0.date>$1.date}.filter{seen.insert($0.id).inserted}
            historyReadFailed=false; persist()
        } catch { historyReadFailed=true }
    }
    func clearHistory() {
        cancel(); result=nil; history=[]; historyReadFailed=false; persist()
    }
    func persist() {
        guard !historyReadFailed else { return }
        do {
            try FileManager.default.createDirectory(at:path.deletingLastPathComponent(),withIntermediateDirectories:true)
            try JSONEncoder().encode(history).write(to:path,options:[.atomic,.completeFileProtectionUntilFirstUserAuthentication])
            historyWriteFailed=false
        } catch { historyWriteFailed=true }
    }
    func cancel() { generation = UUID(); task?.cancel(); task = nil; busy = false; status = "" }
    func run() {
        cancel()
        guard let id = Video.parse(input) else { status = translate("Invalid YouTube link or video ID."); return }
        result = nil; busy = true
        let token = generation, providers = chain ? Array(order.prefix(10)) : [selected], limit = chain ? timeout : 90
        let profiles=customProviders
        task = Task {
            var last = ""
            for p in providers {
                if Task.isCancelled || generation != token { return }
                status = name(p) + "…"
                do {
                    let t = try await Client.fetch(p,id:id,key:Keys.read(p),timeout:limit,custom:profiles.first{$0.provider==p})
                    guard !Task.isCancelled, generation == token else { return }
                    result = t; history.removeAll {$0.id == t.id}; history.insert(t,at:0)
                    if history.count > 200 { history = Array(history.prefix(200)) }
                    status = ""; busy = false; persist(); return
                } catch { last = name(p) + ": " + describe(error) }
            }
            guard !Task.isCancelled, generation == token else { return }
            busy = false; status = last.isEmpty ? translate("No provider selected.") : last
        }
    }
}
struct Home: View {
    @ObservedObject var model: Model
    @State private var timed = false
    @State private var page = 0
    @State private var export = false
    @State private var copied = false
    @FocusState private var inputFocused: Bool
    @Environment(\.scenePhase) private var scenePhase
    private var output: String { guard let t = model.result else { return "" }; return timed ? t.timed ?? t.plain : t.plain }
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
                        TextField("YouTube link or video ID",text:$model.input)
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
                    else { Button { inputFocused=false; model.run(); page=0; timed=false } label: {
                        Label("Get transcript",systemImage:"text.bubble").font(.headline).padding(.horizontal,18).padding(.vertical,4)
                    }.buttonStyle(.borderedProminent).tint(.primary).foregroundColor(Color(uiColor:.systemBackground)).disabled(model.input.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty).frame(maxWidth:.infinity) }
                    if !model.busy && !model.status.isEmpty { Text(model.status).foregroundStyle(.secondary).font(.footnote) }
                    if let t = model.result {
                        Divider()
                        Text(t.title).font(.title3.bold())
                        Text((t.providerName ?? model.name(t.provider)) + (t.language.map { " · "+$0 } ?? "")).font(.subheadline).foregroundStyle(.secondary)
                        if t.timed != nil { Picker("Format",selection:$timed) { Text("Plain").tag(false); Text("Timestamps").tag(true) }.pickerStyle(.segmented).onChange(of:timed) { _ in page=0 } }
                        HStack {
                            Button { UIPasteboard.general.string=output; copied=true } label: { Label("Copy all",systemImage:"doc.on.doc").frame(maxWidth:.infinity) }
                            Button { export=true } label: { Label("Export TXT",systemImage:"square.and.arrow.up").frame(maxWidth:.infinity) }
                        }.buttonStyle(.bordered).controlSize(.large)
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
            .toolbar { ToolbarItemGroup(placement:.keyboard) { Spacer(); Button("Done") { inputFocused=false } } }
        }.fileExporter(isPresented:$export,document:TextDocument(output),contentType:.plainText,defaultFilename:"YouTube-\(model.result?.video ?? "transcript")\(timed ? "-timed" : "").txt") { r in if case .failure(let e) = r { model.status=e.localizedDescription } }
        .alert("Copied",isPresented:$copied) { Button("OK",role:.cancel) {} }
        .onChange(of:model.result) { _ in page=0; timed=false; inputFocused=false }
        .onAppear { model.inspectClipboard() }
        .onChange(of:scenePhase) { phase in if phase == .active { model.inspectClipboard() } }
    }
}
struct HistoryView: View {
    @ObservedObject var model: Model
    var open: () -> Void
    @State private var search = ""
    @State private var confirmClear = false
    var body: some View {
        NavigationStack {
            List {
                if model.historyReadFailed || model.historyWriteFailed {
                    Section {
                        Text(model.historyReadFailed ? LocalizedStringKey("History could not be read. The saved file has not been overwritten.") : LocalizedStringKey("Could not save history."))
                        Button("Retry") { model.retryHistory() }
                    }
                }
                ForEach(model.history.filter { search.isEmpty || ($0.title + " " + $0.video + " " + ($0.providerName ?? model.name($0.provider)) + " " + $0.plain).localizedCaseInsensitiveContains(search) }) { t in
                    Button { model.cancel(); model.input=Video.url(t.video); model.result=t; open() } label: {
                        VStack(alignment:.leading) { Text(t.title).font(.headline); Text((t.providerName ?? model.name(t.provider))+" · "+t.date.formatted(date:.abbreviated,time:.omitted)).font(.caption).foregroundStyle(.secondary) }
                    }.swipeActions { Button(role:.destructive) { model.history.removeAll{$0.id==t.id}; model.persist() } label: { Label("Delete",systemImage:"trash") } }
                }
            }.searchable(text:$search,prompt:Text("Search history")).navigationTitle("History")
            .toolbar { Button("Clear history",role:.destructive) { confirmClear=true }.disabled(model.history.isEmpty && !model.historyReadFailed) }
            .confirmationDialog("Clear history?",isPresented:$confirmClear) { Button("Clear history",role:.destructive) {model.clearHistory()} }
        }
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
struct SettingsView: View {
    @ObservedObject var model: Model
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
            Form {
                Section("Appearance") {
                    Picker("Theme",selection:$model.theme) { Text("System").tag("system"); Text("Light").tag("light"); Text("Dark").tag("dark") }
                    Picker("Language",selection:$model.locale) { Text("System").tag("system"); Text("English").tag("en"); Text("Русский").tag("ru") }
                }
                Section("Quick access") {
                    Toggle("Automatically paste YouTube links",isOn:$model.autoPaste).tint(.green)
                }
                Section("Providers") {
                    Toggle("Sequential fallback",isOn:$model.chain).tint(.green)
                    if model.chain {
                        HStack { Text("Timeout per provider"); Spacer(); Text("\(Int(model.timeout)) s").foregroundStyle(.secondary).monospacedDigit() }
                        Slider(value:$model.timeout,in:10...90,step:5) { Text("Timeout per provider") }
                    } else {
                        HStack { Text("Single-provider timeout"); Spacer(); Text("90 s").foregroundStyle(.secondary) }
                    }
                }
                Section("Preset") {
                    Picker("Fallback profile",selection:Binding(get:{model.activeProfile},set:{if let id=$0 {model.selectProfile(id)}})) {
                        ForEach(model.profiles) { p in Text(p.name.isEmpty ? model.translate("Default profile") : p.name).tag(Optional(p.id)) }
                    }
                    Button("New profile") { profileName=""; renamingProfile=false; editingProfile=true }.disabled(model.profiles.count>=20)
                    Button("Rename profile") { profileName=model.profiles.first{$0.id==model.activeProfile}?.name ?? ""; renamingProfile=true; editingProfile=true }
                    Button("Delete profile",role:.destructive) { confirmProfileDelete=true }.disabled(model.profiles.count<=1)
                    Button { model.useRecommendedProfile() } label: { Label("Apply recommended chain",systemImage:"arrow.counterclockwise") }.disabled(model.profiles.count>=20 && !model.profiles.contains{$0.order==Provider.recommended})
                }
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
                Section("Custom providers") {
                    ForEach(model.customProviders) { p in
                        Button { customEditor=p } label: {
                            HStack { VStack(alignment:.leading) { Text(p.name); Text(p.endpoint).font(.caption).foregroundStyle(.secondary).lineLimit(1) }; Spacer(); Image(systemName:"chevron.right").foregroundStyle(.secondary) }
                        }
                    }
                    Button { customEditor=CustomProvider() } label: { Label("Add custom provider",systemImage:"plus.circle") }.disabled(model.customProviders.count>=30)
                }
                Section("About") {
                    HStack { Text("Version"); Spacer(); Text((Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "—") + " (" + (Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "—") + ")").foregroundStyle(.secondary) }
                    Link(destination:URL(string:"https://github.com/lgg/youtube-transcript-mobile")!) { Label("GitHub",systemImage:"arrow.up.right.square") }
                }
            }.navigationTitle("Settings").toolbar { Button { withAnimation { editMode = editMode == .active ? .inactive : .active } } label: { Text(editMode == .active ? LocalizedStringKey("Done") : LocalizedStringKey("Edit")) } }.environment(\.editMode,$editMode)
            .sheet(item:$keyProvider) { p in NavigationStack { Form { Section { KeyEditor(provider:p,onSave:{ model.keyRevision += 1; if addAfterKey && model.order.count<10 && !model.order.contains(p) { model.order.append(p); keyProvider=nil } },onDelete:{ model.keyRevision += 1 }) } }.navigationTitle(model.name(p)).toolbar { ToolbarItem(placement:.cancellationAction) { Button("Cancel") { keyProvider=nil } } } } }
            .sheet(item:$customEditor) { p in CustomProviderEditor(profile:p,model:model) }
            .alert(renamingProfile ? LocalizedStringKey("Rename profile") : LocalizedStringKey("New profile"),isPresented:$editingProfile) {
                TextField("Profile name",text:$profileName)
                Button("Save") { profileError = !(renamingProfile ? model.renameProfile(profileName) : model.saveProfile(profileName)) }
                Button("Cancel",role:.cancel) {}
            }
            .alert("Invalid or duplicate profile name",isPresented:$profileError) { Button("OK",role:.cancel) {} }
            .confirmationDialog("Delete profile",isPresented:$confirmProfileDelete) { Button("Delete",role:.destructive) {model.removeProfile()} }
            .onChange(of:model.autoPaste) { _ in model.preferences() }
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
    @AppStorage("guideMethod") private var method="direct"
    @AppStorage("containerLaunchURL") private var launch=""
    @State private var example=""
    @Environment(\.openURL) private var openURL
    @State private var copied=false
    @State private var signing=false
    @State private var confirmSigning=false
    @State private var shareShortcut=false
    @State private var signedURL: URL?
    @State private var signingError=false
    private var launchURL: URL? { LaunchLink.container(launch) }
    private var testURL: URL? {
        guard let id=Video.parse(example) else { return nil }
        return method=="container" ? LaunchLink.container(launch,videoID:id) : LaunchLink.guestURL(id:id)
    }
    private var sharePrefix: String? {
        guard let url=launchURL else { return nil }
        return url.absoluteString + "&open-url="
    }
    func copy(_ text: String) { UIPasteboard.general.string=text; copied=true }
    private func signShortcut() {
        let container=method=="container" ? launch : nil
        let share=shareShortcut
        signing=true; signedURL=nil
        Task {
            defer { signing=false }
            do {
                let raw=try ShortcutBuilder.build(container:container,share:share)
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
                        Text("Fallback: copy Shortcut Input to the clipboard, then open the saved launch URL. If the previous input is still present, tap Paste. Allow paste if prompted.")
                    } else {
                        Text("Create a shortcut, enable Show in Share Sheet and accept URLs or Text. URL Encode Shortcut Input, append to the guest URL prefix, then use Open URLs.")
                    }
                    Button { copy("youtubetranscript://transcript?url=") } label: { Label("Copy guest URL prefix",systemImage:"doc.on.doc") }
                    Link(destination:URL(string:"https://support.apple.com/guide/shortcuts/input-types-apd7644168e1/ios")!) { Text("Apple Shortcuts instructions") }
                    Button { if let url=URL(string:"shortcuts://") { openURL(url) } } label: { Label("Open Shortcuts",systemImage:"arrow.up.right.square") }
                    Text("Shortcuts must be signed for file import. These steps do not require a separate Apple signing account.")
                        .font(.caption).foregroundStyle(.secondary)
                }
                Section("Ready-made shortcuts") {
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
            }.navigationTitle("Guide")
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
    @StateObject private var model = Model()
    @State private var tab = 0
    var body: some Scene {
        WindowGroup {
            TabView(selection:$tab) {
                Home(model:model).tabItem { Label("Transcript",systemImage:"text.bubble") }.tag(0)
                HistoryView(model:model,open:{tab=0}).tabItem { Label("History",systemImage:"clock") }.tag(1)
                SettingsView(model:model).tabItem { Label("Settings",systemImage:"gearshape") }.tag(2)
                GuideView().tabItem { Label("Guide",systemImage:"book") }.tag(3)
            }.tint(.primary)
            .onOpenURL { url in if url.absoluteString=="youtubetranscript://launch" || model.acceptURL(url) { tab=0 } }
            .onChange(of:tab) { value in if value==0 { model.inspectClipboard() } }
            .preferredColorScheme(model.theme == "dark" ? .dark : model.theme == "light" ? .light : nil)
            .environment(\.locale,model.locale == "system" ? .current : Locale(identifier:model.locale))
            .id(model.locale)
            .onChange(of:model.locale) { _ in model.preferences() }
        }
    }
}
