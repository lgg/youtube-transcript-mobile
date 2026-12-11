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
    private var output: String { guard let t = model.result else { return "" }; return timed ? t.timed ?? t.plain : t.plain }
    private var chunks: [String] {
        var pages:[String] = []; var start = output.startIndex
        while start < output.endIndex { let end = output.index(start,offsetBy:12000,limitedBy:output.endIndex) ?? output.endIndex; pages.append(String(output[start..<end])); start=end }
        return pages
    }
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment:.leading,spacing:18) {
                    HStack { Image(systemName:"text.bubble.fill").font(.title2); Text("YouTube Transcript").font(.title2.bold()); Spacer() }
                    Text("Turn YouTube captions into text").foregroundStyle(.secondary)
                    HStack {
                        TextField("YouTube link or video ID",text:$model.input).textFieldStyle(.roundedBorder).textInputAutocapitalization(.never).autocorrectionDisabled()
                        Button { model.input = UIPasteboard.general.string ?? "" } label: { Image(systemName:"clipboard") }.accessibilityLabel("Paste")
                    }
                    if !model.chain { Picker("Provider",selection:$model.selected) { ForEach(Provider.allCases) { Text($0.rawValue).tag($0) } }.onChange(of:model.selected) { _ in model.preferences() } }
                    else { Text("Fallback · \(model.order.count) providers").font(.footnote).foregroundStyle(.secondary) }
                    if model.busy { HStack { ProgressView(); Text(model.status); Spacer(); Button("Cancel") { model.cancel() } } }
                    else { Button { model.run(); page=0; timed=false } label: { Text("Get transcript").frame(maxWidth:.infinity) }.buttonStyle(.borderedProminent).tint(.primary.opacity(0.85)).foregroundColor(Color(uiColor:.systemBackground)) }
                    if !model.busy && !model.status.isEmpty { Text(model.status).foregroundStyle(.secondary).font(.footnote) }
                    if let t = model.result {
                        Divider()
                        Text(t.title).font(.headline)
                        Text(t.provider.rawValue + (t.language.map { " · "+$0 } ?? "")).font(.caption).foregroundStyle(.secondary)
                        if t.timed != nil { Picker("Format",selection:$timed) { Text("Plain").tag(false); Text("Timestamps").tag(true) }.pickerStyle(.segmented).onChange(of:timed) { _ in page=0 } }
                        HStack {
                            Button { UIPasteboard.general.string=output; copied=true } label: { Label("Copy all",systemImage:"doc.on.doc") }
                            Spacer()
                            Button { export=true } label: { Label("Export TXT",systemImage:"square.and.arrow.up") }
                        }.buttonStyle(.bordered)
                        if !chunks.isEmpty {
                            Text(chunks[min(page,chunks.count-1)]).textSelection(.enabled).frame(maxWidth:.infinity,alignment:.leading)
                            if chunks.count > 1 { HStack { Button("Previous") { page=max(0,page-1) }.disabled(page==0); Spacer(); Text("\(page+1) / \(chunks.count)").font(.caption); Spacer(); Button("Next") { page=min(chunks.count-1,page+1) }.disabled(page+1>=chunks.count) } }
                        }
                    }
                }.padding()
            }.navigationTitle("Transcript").navigationBarTitleDisplayMode(.inline)
        }.fileExporter(isPresented:$export,document:TextDocument(output),contentType:.plainText,defaultFilename:"YouTube-\(model.result?.video ?? "transcript")\(timed ? "-timed" : "").txt") { r in if case .failure(let e) = r { model.status=e.localizedDescription } }
        .alert("Copied",isPresented:$copied) { Button("OK",role:.cancel) {} }
        .onChange(of:model.result) { _ in page=0; timed=false }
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
    var body: some View {
        VStack(alignment:.leading) {
            SecureField(Keys.read(provider).isEmpty ? "Enter API key" : "Replace saved key",text:$key).textInputAutocapitalization(.never).autocorrectionDisabled()
            HStack { Button("Save") { message=Keys.save(provider,key) ? "Saved" : "Keychain error"; key="" }.disabled(key.isEmpty); Button("Remove",role:.destructive) { message=Keys.save(provider,"") ? "Removed" : "Keychain error"; key="" } }
            if !message.isEmpty { Text(message).font(.caption) }
        }
    }
}
struct SettingsView: View {
    @ObservedObject var model: Model
    var body: some View {
        NavigationStack {
            Form {
                Section("Appearance") {
                    Picker("Theme",selection:$model.theme) { Text("System").tag("system"); Text("Light").tag("light"); Text("Dark").tag("dark") }
                    Picker("Language",selection:$model.locale) { Text("System").tag("system"); Text("English").tag("en"); Text("Русский").tag("ru") }
                }
                Section("Providers") {
                    Toggle("Sequential fallback",isOn:$model.chain)
                    Button("Recommended chain") { model.order=Provider.recommended }
                    ForEach(model.order) { p in HStack { Text(p.rawValue); Spacer(); Button { model.order.removeAll{$0==p} } label: { Image(systemName:"minus.circle") }.buttonStyle(.borderless).disabled(model.order.count<=1) } }.onMove { model.order.move(fromOffsets:$0,toOffset:$1) }
                    if model.order.count<10 { Menu("Add provider") { ForEach(Provider.allCases.filter{!model.order.contains($0)}) { p in Button(p.rawValue) { model.order.append(p) } } } }
                    Slider(value:$model.timeout,in:10...90,step:5) { Text("Timeout") }
                    Text("Timeout: \(Int(model.timeout)) s").font(.caption)
                }
                Section("Personal API keys") { ForEach(Provider.allCases.filter(\.needsKey)) { p in VStack(alignment:.leading) { Text(p.rawValue); KeyEditor(provider:p) } } }
                Section("About") { Text("iOS 1.0.0 preview"); Text("Caption availability depends on third-party providers. History and API keys stay on this device.") }
            }.navigationTitle("Settings").toolbar { EditButton() }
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
