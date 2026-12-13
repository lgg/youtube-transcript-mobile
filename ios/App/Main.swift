import SwiftUI
import UIKit
import Security
import UniformTypeIdentifiers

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
    @Published var input = ""
    @Published var result: Transcript?
    @Published var history: [Transcript] = []
    @Published var status = ""
    @Published var busy = false
    @Published var selected: Provider = .free
    @Published var chain = true
    @Published var order = Provider.recommended
    @Published var timeout = 30.0
    @Published var theme = "system"
    @Published var locale = "system"
    private var task: Task<Void,Never>?
    private var generation = UUID()
    private var clipboardChange: Int?
    func inspectClipboard() {
        let board = UIPasteboard.general
        let change = board.changeCount
        guard input.isEmpty, clipboardChange != change else { return }
        clipboardChange = change
        board.detectPatterns(for: [.probableWebURL]) { result in
            Task { @MainActor in
                guard case .success(let patterns) = result, patterns.contains(.probableWebURL),
                      self.input.isEmpty, board.changeCount == change,
                      let text = board.string, let id = Video.parse(text) else { return }
                self.input = Video.url(id)
            }
        }
    }
    func clearInput() {
        clipboardChange = UIPasteboard.general.changeCount
        input = ""
        cancel()
        result = nil
    }
    private let store = UserDefaults.standard
    private let path = FileManager.default.urls(for:.applicationSupportDirectory,in:.userDomainMask)[0].appendingPathComponent("history.json")
    init() {
        if let d = try? Data(contentsOf:path), let a = try? JSONDecoder().decode([Transcript].self,from:d) { history = a }
        if let p = store.string(forKey:"provider").flatMap(Provider.init(rawValue:)) { selected = p }
        if store.object(forKey:"chain") != nil { chain = store.bool(forKey:"chain") }
        if let a = store.stringArray(forKey:"order") { let p = a.compactMap(Provider.init(rawValue:)); if !p.isEmpty { order = Array(p.prefix(10)) } }
        if store.double(forKey:"timeout") >= 10 { timeout = min(90,store.double(forKey:"timeout")) }
        theme = store.string(forKey:"theme") ?? "system"; locale = store.string(forKey:"locale") ?? "system"
    }
    func preferences() {
        store.set(selected.rawValue,forKey:"provider"); store.set(chain,forKey:"chain"); store.set(order.map(\.rawValue),forKey:"order"); store.set(timeout,forKey:"timeout"); store.set(theme,forKey:"theme"); store.set(locale,forKey:"locale")
    }
    func persist() {
        do {
            try FileManager.default.createDirectory(at:path.deletingLastPathComponent(),withIntermediateDirectories:true)
            try JSONEncoder().encode(history).write(to:path,options:[.atomic,.completeFileProtectionUntilFirstUserAuthentication])
        } catch { status = "Could not save history." }
    }
    func cancel() { generation = UUID(); task?.cancel(); task = nil; busy = false; status = "" }
    func run() {
        cancel()
        guard let id = Video.parse(input) else { status = "Invalid YouTube link or video ID."; return }
        result = nil; busy = true
        let token = generation, providers = chain ? Array(order.prefix(10)) : [selected], limit = chain ? timeout : 90
        task = Task {
            var last = ""
            for p in providers {
                if Task.isCancelled || generation != token { return }
                status = p.rawValue + "…"
                do {
                    let t = try await Client.fetch(p,id:id,key:Keys.read(p),timeout:limit)
                    guard !Task.isCancelled, generation == token else { return }
                    result = t; history.removeAll {$0.id == t.id}; history.insert(t,at:0)
                    if history.count > 200 { history = Array(history.prefix(200)) }
                    status = ""; busy = false; persist(); return
                } catch { last = p.rawValue + ": " + error.localizedDescription }
            }
            guard !Task.isCancelled, generation == token else { return }
            busy = false; status = last.isEmpty ? "No provider selected." : last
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
                    if model.result == nil && !model.busy { Spacer(minLength: 0) }
                    HStack(spacing: 10) { Image(systemName:"text.bubble.fill").font(.title2); Text("YouTube Transcript").font(.title2.bold()) }.frame(maxWidth:.infinity)
                    Text("Turn YouTube captions into text").foregroundStyle(.secondary).multilineTextAlignment(.center).frame(maxWidth:.infinity)
                    HStack {
                        TextField("YouTube link or video ID",text:$model.input)
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .keyboardType(.URL).submitLabel(.go).focused($inputFocused)
                            .onSubmit { inputFocused=false; model.run() }
                        if !model.input.isEmpty {
                            Button { model.clearInput(); inputFocused=false } label: { Image(systemName:"xmark.circle.fill").foregroundStyle(.secondary) }.accessibilityLabel("Clear")
                        }
                        Button { if let value = UIPasteboard.general.string { model.input = value }; inputFocused=false } label: { Image(systemName:"clipboard") }.accessibilityLabel("Paste")
                    }.padding(12).background(Color(uiColor:.secondarySystemBackground),in:RoundedRectangle(cornerRadius:14))
                    if !model.chain { Picker("Provider",selection:$model.selected) { ForEach(Provider.allCases) { Text($0.rawValue).tag($0) } }.onChange(of:model.selected) { _ in model.preferences() } }
                    else { Text("Fallback · \(model.order.count) providers").font(.footnote).foregroundStyle(.secondary).frame(maxWidth:.infinity) }
                    if model.busy { HStack { ProgressView(); Text(model.status); Spacer(); Button("Cancel") { model.cancel() } } }
                    else { Button { inputFocused=false; model.run(); page=0; timed=false } label: {
                        Label("Get transcript",systemImage:"text.bubble").font(.headline).padding(.horizontal,18).padding(.vertical,4)
                    }.buttonStyle(.borderedProminent).tint(.primary).foregroundColor(Color(uiColor:.systemBackground)).disabled(model.input.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty).frame(maxWidth:.infinity) }
                    if !model.busy && !model.status.isEmpty { Text(model.status).foregroundStyle(.secondary).font(.footnote) }
                    if let t = model.result {
                        Divider()
                        Text(t.title).font(.title3.bold())
                        Text(t.provider.rawValue + (t.language.map { " · "+$0 } ?? "")).font(.subheadline).foregroundStyle(.secondary)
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
                    if model.result == nil && !model.busy { Spacer(minLength: 0) }
                }.frame(minHeight: max(0, geometry.size.height - 32)).padding()
                .contentShape(Rectangle()).onTapGesture { inputFocused=false }
            }.scrollDismissesKeyboard(.interactively)
            }.navigationTitle("Transcript").navigationBarTitleDisplayMode(.inline)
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
    var body: some View {
        NavigationStack {
            List {
                ForEach(model.history.filter { search.isEmpty || ($0.title+" "+$0.video+" "+$0.provider.rawValue+" "+$0.plain).localizedCaseInsensitiveContains(search) }) { t in
                    Button { model.cancel(); model.result=t; model.input=Video.url(t.video); open() } label: {
                        VStack(alignment:.leading) { Text(t.title).font(.headline); Text(t.provider.rawValue+" · "+t.date.formatted(date:.abbreviated,time:.omitted)).font(.caption).foregroundStyle(.secondary) }
                    }.swipeActions { Button(role:.destructive) { model.history.removeAll{$0.id==t.id}; model.persist() } label: { Label("Delete",systemImage:"trash") } }
                }
            }.searchable(text:$search).navigationTitle("History")
        }
    }
}
struct KeyEditor: View {
    let provider: Provider
    @State private var key = ""
    @State private var message = ""
    var onSave: () -> Void = {}
    var body: some View {
        VStack(alignment:.leading) {
            SecureField(Keys.read(provider).isEmpty ? "Enter API key" : "Replace saved key",text:$key).textInputAutocapitalization(.never).autocorrectionDisabled()
            HStack { Button("Save") { if Keys.save(provider,key) { message="Saved"; key=""; onSave() } else { message="Keychain error" } }.disabled(key.isEmpty); Button("Delete API key",role:.destructive) { message=Keys.save(provider,"") ? "Removed" : "Keychain error"; key="" } }
            if !message.isEmpty { Text(message).font(.caption) }
        }
    }
}
struct SettingsView: View {
    @ObservedObject var model: Model
    @State private var keyProvider: Provider?
    var body: some View {
        NavigationStack {
            Form {
                Section("Appearance") {
                    Picker("Theme",selection:$model.theme) { Text("System").tag("system"); Text("Light").tag("light"); Text("Dark").tag("dark") }
                    Picker("Language",selection:$model.locale) { Text("System").tag("system"); Text("English").tag("en"); Text("Русский").tag("ru") }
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
                    Button { model.order=Provider.recommended } label: { Label("Apply recommended chain",systemImage:"arrow.counterclockwise") }
                }
                Section {
                    ForEach(Array(model.order.enumerated()),id:\.element.id) { index,p in
                        HStack(spacing:10) {
                            Text("\(index+1)").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                            Text(p.rawValue)
                            Spacer(minLength:4)
                            if p.needsKey { Text("API").font(.caption2.weight(.semibold)).padding(4).background(.quaternary,in:Capsule()) }
                            Button { if index > 0 { model.order.swapAt(index,index-1) } } label: { Image(systemName:"chevron.up") }.buttonStyle(.borderless).disabled(index==0).accessibilityLabel("Move up")
                            Button { if index+1 < model.order.count { model.order.swapAt(index,index+1) } } label: { Image(systemName:"chevron.down") }.buttonStyle(.borderless).disabled(index+1>=model.order.count).accessibilityLabel("Move down")
                            Button { model.order.removeAll{$0==p} } label: { Image(systemName:"minus.circle").foregroundStyle(.red) }.buttonStyle(.borderless).disabled(model.order.count<=1).accessibilityLabel("Remove provider")
                        }
                    }.onMove { model.order.move(fromOffsets:$0,toOffset:$1) }
                } header: {
                    HStack { Text("Active chain"); Spacer(); Text("\(model.order.count)/10").monospacedDigit() }
                } footer: { Text("Providers are tried in order. Use Edit to drag and reorder.") }
                Section("Available providers") {
                    ForEach(Provider.allCases.filter{!model.order.contains($0)}) { p in
                        HStack {
                            VStack(alignment:.leading,spacing:4) {
                                Text(p.rawValue)
                                if p.needsKey { Text(Keys.read(p).isEmpty ? "API key required" : "API key saved").font(.caption).foregroundStyle(.secondary) }
                                else if !Provider.recommended.contains(p) { Text("Experimental").font(.caption).foregroundStyle(.secondary) }
                            }
                            Spacer()
                            Button {
                                if p.needsKey && Keys.read(p).isEmpty { keyProvider=p }
                                else if model.order.count<10 { model.order.append(p) }
                            } label: { Image(systemName:"plus.circle").foregroundStyle(.green) }.buttonStyle(.borderless).disabled(model.order.count>=10).accessibilityLabel("Add provider")
                        }
                    }
                }
                Section("Personal API keys") {
                    ForEach(Provider.allCases.filter(\.needsKey)) { p in
                        DisclosureGroup { KeyEditor(provider:p) } label: {
                            VStack(alignment:.leading) { Text(p.rawValue); Text(Keys.read(p).isEmpty ? "API key required" : "API key saved").font(.caption).foregroundStyle(.secondary) }
                        }
                    }
                }
                Section("About") {
                    HStack { Text("Version"); Spacer(); Text(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "—").foregroundStyle(.secondary) }
                    Link(destination:URL(string:"https://github.com/lgg/youtube-transcript-mobile")!) { Label("GitHub",systemImage:"arrow.up.right.square") }
                }
            }.navigationTitle("Settings").toolbar { EditButton() }
            .sheet(item:$keyProvider) { p in NavigationStack { Form { Section { KeyEditor(provider:p,onSave:{ if model.order.count<10 && !model.order.contains(p) { model.order.append(p) }; keyProvider=nil }) } }.navigationTitle(p.rawValue).toolbar { ToolbarItem(placement:.cancellationAction) { Button("Cancel") { keyProvider=nil } } } } }
            .onChange(of:model.theme) { _ in model.preferences() }
            .onChange(of:model.locale) { _ in model.preferences() }
            .onChange(of:model.chain) { _ in model.preferences() }
            .onChange(of:model.order) { _ in model.preferences() }
            .onChange(of:model.timeout) { _ in model.preferences() }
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
            }.tint(.primary)
            .preferredColorScheme(model.theme == "dark" ? .dark : model.theme == "light" ? .light : nil)
            .environment(\.locale,model.locale == "system" ? .current : Locale(identifier:model.locale))
        }
    }
}
