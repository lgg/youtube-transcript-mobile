import SwiftUI
import UIKit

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
