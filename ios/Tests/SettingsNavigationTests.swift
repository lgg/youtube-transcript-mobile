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
}
