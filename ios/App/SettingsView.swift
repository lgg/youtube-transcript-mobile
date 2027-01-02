import SwiftUI
import UIKit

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
    @Binding var activeTab:SettingsTab
    @Binding var query:String
    @Binding var copySettingRequest:UUID?
    @State private var highlightCopy=false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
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
        case .language: languageSection
        case .guide: guideSection
        case .retention: retentionSection
        case .about: aboutSection
        case .theme: themeSection
        case .navigation: navigationSection
        case .clipboard: clipboardSection
        case .automation: automationSection
        case .profile: profileSection
        case .providerMode: providerModeSection
        case .chain: chainSection
        case .availableProviders: availableProvidersSection
        case .customProviders: customProvidersSection
        }
    }

    private var languageSection: some View {
        Section("Language") {
            Picker("Language",selection:$model.locale) { Text("System").tag("system"); Text("English").tag("en"); Text("Русский").tag("ru") }
        }
    }

    private var guideSection: some View {
        Section("Guide") { Button(action:openGuide) { Label("Open guide",systemImage:"book") } }
    }

    private var retentionSection: some View {
        Section("History") {
            Picker("Automatically empty Trash",selection:$model.trashRetention) {
                Text("7 days").tag(TrashRetention.seven); Text("30 days").tag(TrashRetention.thirty); Text("90 days").tag(TrashRetention.ninety); Text("Never").tag(TrashRetention.never)
            }
            Text("Each item expires based on when it was deleted, not when the Trash was last emptied. Cleanup runs while the app is open").font(.caption).foregroundStyle(.secondary)
            NativeSwitch("Share manual video titles across providers",isOn:$model.shareManualTitles)
            Text("Apply manual title edits to entries for the same video across providers").font(.caption).foregroundStyle(.secondary)
        }
    }

    private var aboutSection: some View {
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
            NavigationLink("Privacy") { PrivacyView() }
        }
    }

    private var themeSection: some View {
        Section("Appearance") {
            Picker("Theme",selection:$model.theme) { Text("System").tag("system"); Text("Light").tag("light"); Text("Dark").tag("dark") }
        }
    }

    private var navigationSection: some View {
        Section("Navigation") {
            NativeSwitch("Show tab bar",isOn:$navigation.showBar)
            NativeSwitch("Show tab labels",isOn:$navigation.showLabels)
            ForEach(navigation.order) { destination in
                HStack(spacing:8) {
                    NativeSwitch(isOn:Binding(get:{navigation.visible.contains(destination)},set:{navigation.setVisible(destination,$0)})) {
                        Label(model.translate(destination.titleKey),systemImage:destination.icon)
                    }.disabled(navigation.visible.contains(destination) && navigation.visible.count<=2)
                    Button { navigation.move(destination,by:-1) } label: { Image(systemName:"chevron.up") }
                        .buttonStyle(.borderless).disabled(navigation.order.first==destination).accessibilityLabel("Move up")
                    Button { navigation.move(destination,by:1) } label: { Image(systemName:"chevron.down") }
                        .buttonStyle(.borderless).disabled(navigation.order.last==destination).accessibilityLabel("Move down")
                }
            }.onMove { navigation.reorder(from:$0,to:$1) }
            Text("Keep at least two tabs visible, or hide the entire tab bar").font(.caption).foregroundStyle(.secondary)
            Button("Reset navigation") { navigation=MainNavigationPreferences() }
        }
    }

    private var clipboardSection: some View {
        Section("Quick access") {
            NativeSwitch("Automatically paste YouTube links",isOn:$model.autoPaste)
            NativeSwitch("Automatically get transcript after pasting",isOn:$model.autoFetch).disabled(!model.autoPaste)
            Text("New clipboard links replace the current link. When automatic retrieval is enabled, the detected link is sent to your configured providers after you allow paste").font(.caption).foregroundStyle(.secondary)
        }
    }

    private var automationSection: some View {
        Section("Automation") {
            NativeSwitch("Allow native Shortcuts actions",isOn:$model.automationIntents)
            NativeSwitch("Automatically process deep links",isOn:$model.automationLinks)
            NativeSwitch("Automatically process shared links",isOn:$model.automationShares)
            NativeSwitch("Allow automatic result copy",isOn:$model.automationCopy)
                .id("copy-setting")
                .listRowBackground(highlightCopy ? Color(uiColor:.tertiarySystemFill) : Color(uiColor:.secondarySystemGroupedBackground))
            NativeSwitch("Allow trusted result callbacks",isOn:$model.automationCallbacks)
            Text("Return transcript results to Shortcuts or other trusted apps via callback URLs").font(.caption).foregroundStyle(.secondary)
            if model.automationCallbacks {
                NativeSwitch("Allow system Shortcuts callbacks",isOn:$model.automationSystemCallbacks)
                TextField("Completion shortcut name (optional)",text:$model.completionShortcutName)
                Text("A completion shortcut receives status metadata. Enable automatic copy to pass the full text through the clipboard. Configure Open App in that shortcut to return to a chosen app").font(.caption).foregroundStyle(.secondary)
                Text("Trusted callback URLs").font(.subheadline.weight(.medium))
                ZStack(alignment:.topLeading) {
                    TextEditor(text:$model.trustedCallbacks).frame(minHeight:70)
                        .accessibilityLabel("Trusted callback URLs")
                        .accessibilityHint("Enter one callback URL per line")
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                    if model.trustedCallbacks.isEmpty {
                        Text("Enter one callback URL per line").foregroundStyle(.tertiary).padding(.top,8).padding(.leading,5).allowsHitTesting(false).accessibilityHidden(true)
                    }
                }
                Text("One exact destination per line, including its query parameters. Only authorize apps and workflows you trust with transcript text").font(.caption).foregroundStyle(.secondary)
            }
        }
    }

    private var profileSection: some View {
        Section("Preset") {
            Picker("Fallback profile",selection:Binding(get:{model.activeProfile},set:{if let id=$0 {model.selectProfile(id)}})) {
                ForEach(model.profiles) { p in Text(p.name.isEmpty ? model.translate("Default profile") : p.name).tag(Optional(p.id)) }
            }
            Button("New profile") { profileName=""; renamingProfile=false; editingProfile=true }.disabled(model.profiles.count>=20)
            Button("Rename profile") { profileName=model.profiles.first{$0.id==model.activeProfile}?.name ?? ""; renamingProfile=true; editingProfile=true }
            Button("Delete profile",role:.destructive) { confirmProfileDelete=true }.tint(.red).disabled(model.profiles.count<=1)
            Button { model.useRecommendedProfile() } label: { Label("Apply recommended chain",systemImage:"arrow.counterclockwise") }.disabled(model.profiles.count>=20 && !model.profiles.contains{$0.order==Provider.recommended})
        }
    }

    private var providerModeSection: some View {
        Section("Providers") {
            NativeSwitch("Sequential fallback",isOn:Binding(get:{model.chain},set:model.setProviderMode))
            if model.chain {
                HStack { Text("Timeout per provider"); Spacer(); Text("\(Int(model.timeout)) s").foregroundStyle(.secondary).monospacedDigit() }
                Slider(value:Binding(get:{model.timeout},set:model.setProviderTimeout),in:10...90,step:5) { Text("Timeout per provider") }
            } else {
                HStack { Text("Single-provider timeout"); Spacer(); Text("90 s").foregroundStyle(.secondary) }
            }
        }
    }

    private var chainSection: some View {
        Section {
            ForEach(Array(model.order.enumerated()),id:\.element.id) { index,p in
                HStack(spacing:10) {
                    Text("\(index+1)").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                    Text(model.name(p))
                    Spacer(minLength:4)
                    if model.requiresKey(p) { Button { addAfterKey=false; keyProvider=p } label: { Text("API").font(.caption2.weight(.semibold)).padding(4).background(.quaternary,in:Capsule()) }.buttonStyle(.borderless).accessibilityLabel("Manage API key") }
                    Button { if index > 0 { var next=model.order; next.swapAt(index,index-1); model.setProviderOrder(next) } } label: { Image(systemName:"chevron.up") }.buttonStyle(.borderless).disabled(index==0).accessibilityLabel("Move up")
                    Button { if index+1 < model.order.count { var next=model.order; next.swapAt(index,index+1); model.setProviderOrder(next) } } label: { Image(systemName:"chevron.down") }.buttonStyle(.borderless).disabled(index+1>=model.order.count).accessibilityLabel("Move down")
                    Button { model.setProviderOrder(model.order.filter{$0 != p}) } label: { Image(systemName:"minus.circle").foregroundStyle(.red) }.buttonStyle(.borderless).disabled(model.order.count<=1).accessibilityLabel("Remove provider")
                }
            }.onMove { from,to in var next=model.order; next.move(fromOffsets:from,toOffset:to); model.setProviderOrder(next) }
        } header: {
            HStack { Text("Active chain"); Spacer(); Text("\(model.order.count)/10").monospacedDigit() }
        } footer: { Text("Providers are tried in order. Use Edit to drag and reorder") }
    }

    private var availableProvidersSection: some View {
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
                        else if model.order.count<10 { model.setProviderOrder(model.order+[p]) }
                    } label: { Image(systemName:"plus.circle").foregroundStyle(.green) }.buttonStyle(.borderless).disabled(model.order.count>=10).accessibilityLabel("Add provider")
                }
            }
        }
    }

    private var customProvidersSection: some View {
        Section("Custom providers") {
            ForEach(model.customProviders) { p in
                Button { customEditor=p } label: {
                    HStack { VStack(alignment:.leading) { Text(p.name); Text(p.endpoint).font(.caption).foregroundStyle(.secondary).lineLimit(1) }; Spacer(); Image(systemName:"chevron.right").foregroundStyle(.secondary) }
                }
            }
            Button { customEditor=CustomProvider() } label: { Label("Add custom provider",systemImage:"plus.circle") }.disabled(model.customProviders.count>=30)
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
    private var searchField: some View {
        HStack(spacing:8) {
            Image(systemName:"magnifyingglass").foregroundStyle(.secondary)
            TextField("Search settings",text:$query).autocorrectionDisabled()
            if !query.isEmpty {
                Button { query="" } label: { Image(systemName:"xmark.circle.fill").foregroundStyle(.secondary) }.accessibilityLabel("Clear")
            }
        }.padding(10).background(Color(uiColor:.secondarySystemBackground),in:RoundedRectangle(cornerRadius:12)).padding(.horizontal).padding(.top,8)
    }

    private var tabStrip: some View {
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
    }

    private var settingsForms: some View {
        ZStack {
            ForEach(SettingsTab.allCases) { tab in
                ScrollViewReader { proxy in
                    Form { ForEach(SettingsGroup.allCases.filter{$0.tab==tab}) { settingsSection($0) } }
                        .task(id:copySettingRequest) {
                            guard tab == .features,let request=copySettingRequest else { return }
                            defer {
                                // A cancelled or superseded navigation must not leave the row highlighted.
                                if copySettingRequest==request { highlightCopy=false; copySettingRequest=nil }
                            }
                            await Task.yield()
                            guard !Task.isCancelled,copySettingRequest==request else { return }
                            withAnimation(reduceMotion ? nil : .easeInOut) { proxy.scrollTo("copy-setting",anchor:.center); highlightCopy=true }
                            do { try await Task.sleep(nanoseconds:1_800_000_000) } catch { return }
                            guard copySettingRequest==request else { return }
                            withAnimation(reduceMotion ? nil : .easeInOut) { highlightCopy=false }
                        }
                }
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
    }

    private var settingsContent: some View {
        VStack(spacing:0) {
            searchField
            tabStrip
            settingsForms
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
        .sheet(item:$keyProvider) { p in NavigationStack { Form { Section { KeyEditor(provider:p,onSave:{ model.keyRevision += 1; if addAfterKey && model.order.count<10 && !model.order.contains(p) { model.setProviderOrder(model.order+[p]); keyProvider=nil } },onDelete:{ model.keyRevision += 1 }) } }.navigationTitle(model.name(p)).toolbar { ToolbarItem(placement:.cancellationAction) { Button("Cancel") { keyProvider=nil } } } }.tint(.primary) }
        .sheet(item:$customEditor) { p in CustomProviderEditor(profile:p,model:model).tint(.primary) }
        .alert(renamingProfile ? LocalizedStringKey("Rename profile") : LocalizedStringKey("New profile"),isPresented:$editingProfile) {
            TextField("Profile name",text:$profileName)
            Button("Save") { profileError = !(renamingProfile ? model.renameProfile(profileName) : model.saveProfile(profileName)) }
            Button("Cancel",role:.cancel) {}
        }
        .alert("Invalid or duplicate profile name",isPresented:$profileError) { Button("OK",role:.cancel) {} }
        .confirmationDialog("Delete profile",isPresented:$confirmProfileDelete) { Button("Delete",role:.destructive) {model.removeProfile()} }
    }

    private var observedAutomation: some View {
        settingsContent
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
    }

    private var observedContent: some View {
        observedAutomation
        .onChange(of:model.trashRetention) { _ in model.preferences(); model.expireTrash() }
        .onChange(of:model.theme) { _ in model.preferences() }
        .onChange(of:model.locale) { _ in model.preferences() }
    }

    var body: some View {
        NavigationStack { observedContent }
    }
}
