import XCTest
@testable import TranscriptCore
import Foundation

final class SettingsNavigationTests:XCTestCase {
    func testVisibilityAndFallbacksAcrossSubsets() throws {
        for mask in 0..<16 {
            var prefs=MainNavigationPreferences()
            for (i,value) in MainDestination.allCases.enumerated() where mask & (1<<i)==0 { prefs.setVisible(value,false) }
            XCTAssertGreaterThanOrEqual(prefs.visible.count,2)
            for current in MainDestination.allCases {
                for target in [MainDestination.transcript,.history,.settings] where target != current {
                    XCTAssertTrue(prefs.visible.contains(target) || prefs.fallbacks(from:current).contains(target))
                }
            }
            let saved=prefs.visible
            prefs.showBar=false
            XCTAssertEqual(Set(prefs.fallbacks(from:.transcript)),Set([.history,.settings]))
            prefs.showBar=true
            XCTAssertEqual(prefs.visible,saved)
            XCTAssertEqual(MainNavigationPreferences.decode(try JSONEncoder().encode(prefs)),prefs)
        }
    }
    func testBarPresentationLabelsSelectionAndPersistence() throws {
        for mask in 0..<16 {
            for order in [MainDestination.allCases,Array(MainDestination.allCases.reversed())] {
                var prefs=MainNavigationPreferences()
                prefs.order=order
                prefs.visible=Set(order.enumerated().filter { mask & (1 << $0.offset) != 0 }.map { $0.element })
                prefs.normalize()
                for showBar in [false,true] {
                    for showLabels in [false,true] {
                        prefs.showBar=showBar; prefs.showLabels=showLabels
                        let restored=MainNavigationPreferences.decode(try JSONEncoder().encode(prefs))
                        XCTAssertEqual(restored,prefs)
                        for current in MainDestination.allCases {
                            let items=restored.barItems(for:current)
                            let presentation=restored.barPresentation(for:current)
                            if !showBar {
                                XCTAssertEqual(presentation,.hidden)
                                XCTAssertTrue(items.isEmpty)
                            } else {
                                XCTAssertEqual(items.map(\.destination),restored.visibleOrder)
                                XCTAssertEqual(items.map(\.accessibilityLabelKey),restored.visibleOrder.map(\.titleKey))
                                XCTAssertEqual(items.filter(\.isSelected).map(\.destination),restored.visible.contains(current) ? [current] : [])
                                if showLabels {
                                    XCTAssertEqual(items.compactMap(\.visibleLabelKey),restored.visibleOrder.map(\.titleKey))
                                    XCTAssertEqual(presentation,restored.visible.contains(current) ? .nativeLabels : .customLabels)
                                } else {
                                    XCTAssertEqual(presentation,.customIcons)
                                    XCTAssertTrue(items.allSatisfy { $0.visibleLabelKey == nil })
                                }
                            }
                            for target in [MainDestination.transcript,.history,.settings] where target != current {
                                XCTAssertTrue(items.contains { $0.destination == target } || restored.fallbacks(from:current).contains(target))
                            }
                        }
                    }
                }
            }
        }
        let reset=MainNavigationPreferences()
        XCTAssertEqual(reset.barPresentation(for:.settings),.nativeLabels)
        XCTAssertEqual(reset.barItems(for:.settings).compactMap(\.visibleLabelKey).count,4)
    }

    /// Source-level wiring regression guard; not a substitute for rendering on iOS.
    func testApplicationAppearanceWiring() throws {
        let app=URL(fileURLWithPath:#filePath).deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("App")
        func source(_ name:String) throws -> String {
            try String(contentsOf:app.appendingPathComponent(name),encoding:.utf8)
        }
        let root=try source("Main.swift")
        XCTAssertTrue(root.contains("navigationRoot\n            .tint(.primary)"))
        XCTAssertTrue(root.contains("if presentation.usesNativeTabs"))
        XCTAssertTrue(root.contains("MainTabBar(items:navigation.barItems(for:destination)"))
        let switchSource=try source("AppAppearance.swift")
        XCTAssertTrue(switchSource.contains(".toggleStyle(.switch)"))
        XCTAssertTrue(switchSource.contains(".tint(Color(uiColor:.systemGreen))"))
        let files=try FileManager.default.contentsOfDirectory(at:app,includingPropertiesForKeys:nil)
        for file in files where file.pathExtension=="swift" && file.lastPathComponent != "AppAppearance.swift" {
            let code=try String(contentsOf:file,encoding:.utf8)
            XCTAssertNil(code.range(of:#"\bToggle\s*\("#,options:.regularExpression),"Use NativeSwitch in \(file.lastPathComponent)")
        }
        for screen in ["SettingsView.swift","ProviderEditor.swift","GuideView.swift"] {
            XCTAssertTrue(try source(screen).contains("NativeSwitch("),screen)
        }
        let bar=try source("MainTabBar.swift")
        XCTAssertTrue(bar.contains("if let label=item.visibleLabelKey"))
        XCTAssertTrue(bar.contains(".accessibilityLabel(LocalizedStringKey(item.accessibilityLabelKey))"))
        XCTAssertTrue(bar.contains(".accessibilityAddTraits(item.isSelected ? .isSelected : [])"))
    }

    func testReorderAndNormalization() throws {
        var prefs=MainNavigationPreferences()
        prefs.move(.settings,by:-1)
        XCTAssertEqual(prefs.order,[.guide,.transcript,.settings,.history])
        prefs.reorder(from:IndexSet(integer:2),to:0)
        XCTAssertEqual(prefs.order,[.settings,.guide,.transcript,.history])
        prefs.order=[.history,.history]; prefs.visible=[.history]
        prefs.normalize()
        XCTAssertEqual(Set(prefs.order),Set(MainDestination.allCases))
        XCTAssertEqual(prefs.order.count,4)
        XCTAssertEqual(prefs.visible.count,2)
    }
    func testEligibleLocalesAndSearch() {
        let locales=SettingsSearchIndex.eligibleLocales(available:["en","ru","fr"],preferred:["ru-RU","ko-KR"],active:"en")
        XCTAssertEqual(locales,["ru","en"])
        XCTAssertEqual(SettingsSearchIndex.eligibleLocales(available:["zh-Hans","zh-Hant","en"],preferred:["zh-Hant-TW"],active:"en"),["zh-Hant","en"])
        let index=SettingsSearchIndex(locales:locales) { key,locale in
            if locale=="ru" && key=="Clipboard paste copy auto fetch" { return "буфер обмена автовставка" }
            return locale=="en" ? key : ""
        }
        XCTAssertEqual(index.results(query:"буфер",preferred:.general).first,.clipboard)
        XCTAssertEqual(index.results(query:"clipbord",preferred:.features).first,.clipboard)
        XCTAssertTrue(index.results(query:"qzxvbnm",preferred:.general).isEmpty)
        XCTAssertEqual(index.results(query:"API key",preferred:.providers).first?.tab,.providers)
    }

    /// Source guard for native UI/clipboard wiring. Rendering and real clipboard acceptance remain in #32.
    func testTranscriptQuickSelectionAndCopyWiring() throws {
        let app=URL(fileURLWithPath:#filePath).deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("App")
        func source(_ name:String) throws -> String {
            try String(contentsOf:app.appendingPathComponent(name),encoding:.utf8)
        }
        let home=try source("Home.swift")
        let model=try source("Model.swift")
        XCTAssertTrue(home.contains("model.selectQuickProvider(provider)"))
        XCTAssertTrue(home.contains("model.selectQuickProfile(profile.id)"))
        XCTAssertTrue(model.contains("next.selectProvider(provider,catalog:catalog)"))
        XCTAssertTrue(model.contains("next.selectProfile(id,enableFallback:true)"))
        // Selection changes cancel obsolete work, but retain the displayed
        // transcript so Refresh can use the newly selected provider/profile (#54).
        let selectionStart=try XCTUnwrap(model.range(of:"private func applyProviderSelection("))
        let selectionEnd=try XCTUnwrap(model.range(of:"func selectProfile(",range:selectionStart.upperBound..<model.endIndex))
        let selection=String(model[selectionStart.lowerBound..<selectionEnd.lowerBound])
        XCTAssertTrue(selection.contains("providerSelection=next"))
        XCTAssertTrue(selection.contains("if invalidate { cancel() }"))
        XCTAssertTrue(selection.contains("preferences()"))
        XCTAssertFalse(selection.contains("invalidateProviderResult()"))
        XCTAssertFalse(selection.contains("result=nil"))
        // Explicit deletion of an active custom provider still invalidates its result.
        XCTAssertTrue(model.contains("if changedSelection || usedByForeground { invalidateProviderResult() }"))
        XCTAssertTrue(model.contains("providerSelection.persist(to:store)"))
        let settings=try source("SettingsView.swift")
        XCTAssertTrue(settings.contains("set:model.setProviderMode"))
        XCTAssertTrue(settings.contains("model.setProviderOrder(next)"))
        XCTAssertFalse(settings.contains(".onChange(of:model.chain)"))
        XCTAssertTrue(home.contains("if model.result == nil { heading }"))
        XCTAssertTrue(home.contains("model.run(refresh:true)"))
        XCTAssertTrue(model.contains("if !refresh { result=nil }"))
        XCTAssertTrue(home.contains("TranscriptFormatPicker(timed:$timed"))
        XCTAssertTrue(home.contains("let success=model.copyText(target.text)"))
        XCTAssertTrue(home.contains("feedback.record(target,succeeded:success)"))
        XCTAssertTrue(home.contains("feedback.expire(token)"))
        XCTAssertTrue(home.contains("accessibilityAddTraits("))
        XCTAssertTrue(model.contains("let copied=board.string==text"))
        // These are integration guards; actual lifecycle/clipboard access is checked on devices.
        let root=try source("Main.swift")
        XCTAssertTrue(root.contains("model.deliverCompletion(checkClipboard:destination == .transcript)"))
        XCTAssertTrue(root.contains("model.deliverPendingManualCopy()"))
        XCTAssertTrue(model.contains("clipboardInspectionChange != change"))
        XCTAssertTrue(model.contains("ClipboardObservation.allowsResultCopy("))
        XCTAssertTrue(home.contains("TranscriptFileName.make(video:transcript.video,title:transcript.displayTitle"))

        XCTAssertFalse(home.contains(".alert(\"Copied\""))
        XCTAssertTrue(home.contains("copyTask?.cancel()"))
        XCTAssertTrue(home.contains("Task.sleep(nanoseconds:1_400_000_000)"))
        XCTAssertTrue(home.contains("accessibilityReduceMotion"))
        XCTAssertTrue(home.contains("UIAccessibility.post(notification:.announcement"))
        XCTAssertTrue(home.contains("resetCopyFeedback(); page=0"))
        XCTAssertTrue(home.contains("resetCopyFeedback(); model.suspendClipboardInspection()"))
        let history=try source("HistoryViews.swift")
        XCTAssertTrue(history.contains("feedback.record(target,succeeded:success)"))
        XCTAssertTrue(history.contains("[transcript.displayTitle,transcript.video,provider,transcript.plain]"))
        XCTAssertTrue(history.contains("feedback.expire(token)"))
        XCTAssertTrue(history.contains("accessibilityReduceMotion"))
        XCTAssertTrue(history.contains("UIAccessibility.post(notification:.announcement"))
        let ru=try String(contentsOf:app.appendingPathComponent("ru.lproj/Localizable.strings"),encoding:.utf8)
        for key in ["Copied","Could not copy transcript.","Default profile","Fallback profile","Provider"] {
            XCTAssertTrue(ru.contains("\"\(key)\" = "),key)
        }
    }
}
