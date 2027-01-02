import SwiftUI
import UIKit

@main struct TranscriptApp: App {
    @StateObject private var model = Model.shared
    @State private var destination:MainDestination = .transcript
    @State private var settingsTab:SettingsTab = .general
    @State private var settingsQuery=""
    @State private var copySettingRequest:UUID?
    @State private var navigation=MainNavigationPreferences.decode(UserDefaults.standard.data(forKey:"navigationPreferencesV1"))
    @ViewBuilder private func destinationView(_ value:MainDestination) -> some View {
        let links=navigation.fallbacks(from:value)
        switch value {
        case .guide: GuideView(links:links,navigate:{destination=$0})
        case .transcript: Home(model:model,isSelected:destination == .transcript,links:links,navigate:{destination=$0},openCopySettings:{settingsTab = .features; settingsQuery=""; copySettingRequest=UUID(); destination = .settings})
        case .history: HistoryView(model:model,open:{destination = .transcript},isSelected:destination == .history,links:links,navigate:{destination=$0})
        case .settings: SettingsView(model:model,navigation:$navigation,openGuide:{destination = .guide},links:links,navigate:{destination=$0},activeTab:$settingsTab,query:$settingsQuery,copySettingRequest:$copySettingRequest)
        }
    }
    private var navigationRoot: some View {
        let presentation=navigation.barPresentation(for:destination)
        return Group {
            if presentation.usesNativeTabs {
                TabView(selection:$destination) {
                    ForEach(navigation.barItems(for:destination)) { item in
                        destinationView(item.destination).tabItem {
                            Label(LocalizedStringKey(item.accessibilityLabelKey),systemImage:item.destination.icon)
                        }.tag(item.destination)
                    }
                }
            } else {
                destinationView(destination).safeAreaInset(edge:.bottom,spacing:0) {
                    if presentation.showsCustomBar {
                        MainTabBar(items:navigation.barItems(for:destination),select:{destination=$0})
                    }
                }
            }
        }
    }
    @Environment(\.scenePhase) private var scenePhase
    var body: some Scene {
        WindowGroup {
            navigationRoot
            .tint(.primary)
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
            .onChange(of:model.completion) { _ in model.deliverCompletion(checkClipboard:destination == .transcript) }
            .onChange(of:destination) { value in
                if value != .transcript && scenePhase == .active { model.deliverCompletion() }
            }
            .onChange(of:scenePhase) { phase in
                if phase == .active {
                    model.deliverPendingManualCopy()
                    model.deliverCompletion(checkClipboard:destination == .transcript)
                }
            }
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
