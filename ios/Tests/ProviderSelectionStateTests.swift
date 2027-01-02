import Foundation
import XCTest
@testable import TranscriptCore

final class ProviderSelectionStateTests:XCTestCase {
    func testProfileAndSingleSelectionPersistWithOriginalKeys() throws {
        let suite="ProviderSelectionStateTests-"+UUID().uuidString
        let store=try XCTUnwrap(UserDefaults(suiteName:suite))
        defer { store.removePersistentDomain(forName:suite) }
        let catalog=Provider.allCases
        var state=ProviderSelectionState()
        XCTAssertTrue(state.replaceOrder([.tube,.free],catalog:catalog))
        XCTAssertTrue(state.setTimeout(45))
        XCTAssertTrue(state.addProfile("My Chain"))
        let profile=try XCTUnwrap(state.activeProfile)
        let original=state.profiles
        XCTAssertTrue(state.selectProvider(.clean,catalog:catalog))
        XCTAssertFalse(state.chain)
        XCTAssertEqual(state.selected,.clean)
        XCTAssertFalse(state.selectProvider(.clean,catalog:catalog))
        state.persist(to:store)
        XCTAssertEqual(store.string(forKey:"provider"),Provider.clean.rawValue)
        XCTAssertFalse(store.bool(forKey:"chain"))
        var relaunched=ProviderSelectionState(store:store,catalog:catalog)
        XCTAssertEqual(relaunched,state)
        XCTAssertTrue(relaunched.selectProfile(profile,enableFallback:true))
        XCTAssertTrue(relaunched.chain)
        XCTAssertEqual(relaunched.order,[.tube,.free])
        XCTAssertEqual(relaunched.timeout,45)
        XCTAssertEqual(relaunched.profiles,original)
        relaunched.persist(to:store)
        XCTAssertEqual(ProviderSelectionState(store:store,catalog:catalog),relaunched)
    }

    func testOpeningHistorySelectsActualProviderWithoutReplacingFallbackConfiguration() {
        var state=ProviderSelectionState()
        let catalog=Provider.allCases
        XCTAssertTrue(state.replaceOrder([.tube,.free],catalog:catalog))
        XCTAssertTrue(state.setTimeout(45))
        let original=state
        state.selectHistoryProvider(.clean,catalog:catalog)
        XCTAssertEqual(state.selected,.clean)
        XCTAssertEqual(state.chain,original.chain)
        XCTAssertEqual(state.profiles,original.profiles)
        XCTAssertEqual(state.activeProfile,original.activeProfile)
        XCTAssertEqual(state.order,original.order)
        XCTAssertEqual(state.timeout,original.timeout)
        XCTAssertTrue(state.setMode(false))
        state.selectHistoryProvider(.tube,catalog:catalog)
        XCTAssertEqual(state.selected,.tube)
        XCTAssertFalse(state.chain)
        XCTAssertEqual(state.order,original.order)
    }

    func testDeletingActiveCustomSingleProviderNotInChainRequiresInvalidation() {
        let custom=Provider.custom(UUID())
        var state=ProviderSelectionState()
        let catalog=Provider.allCases+[custom]
        XCTAssertTrue(state.selectProvider(custom,catalog:catalog))
        XCTAssertFalse(state.order.contains(custom))
        XCTAssertTrue(state.deleteProvider(custom,catalog:Provider.allCases))
        XCTAssertEqual(state.selected,.free)
        XCTAssertFalse(state.chain)
        XCTAssertFalse(state.selectProvider(custom,catalog:Provider.allCases))
    }

    func testRemovingProviderNormalizesAllProfilesAndPreservesOtherSettings() {
        let custom=Provider.custom(UUID())
        let catalog=Provider.allCases+[custom]
        var state=ProviderSelectionState()
        XCTAssertTrue(state.replaceOrder([custom],catalog:catalog))
        XCTAssertTrue(state.setTimeout(55))
        XCTAssertTrue(state.addProfile("Backup"))
        XCTAssertTrue(state.replaceOrder([.tube,custom],catalog:catalog))
        XCTAssertTrue(state.deleteProvider(custom,catalog:Provider.allCases))
        XCTAssertEqual(state.order,[.tube])
        XCTAssertEqual(state.timeout,55)
        XCTAssertEqual(state.profiles.count,2)
        XCTAssertFalse(state.profiles.contains{$0.order.contains(custom)})
        XCTAssertEqual(state.profiles.first?.order,Provider.recommended)
        XCTAssertFalse(state.deleteProvider(custom,catalog:Provider.allCases))
    }

    func testSettingsEditsAndInvalidSelectionsDoNotCorruptActiveProfile() {
        var state=ProviderSelectionState()
        let original=state
        XCTAssertFalse(state.selectProfile(UUID(),enableFallback:true))
        XCTAssertFalse(state.replaceOrder([],catalog:Provider.allCases))
        XCTAssertFalse(state.replaceOrder([.tube,.tube],catalog:Provider.allCases))
        XCTAssertFalse(state.setTimeout(.infinity))
        XCTAssertEqual(state,original)
        XCTAssertTrue(state.setMode(false))
        XCTAssertTrue(state.replaceOrder([.free,.tube],catalog:Provider.allCases))
        XCTAssertTrue(state.setTimeout(20))
        XCTAssertTrue(state.addProfile("Test"))
        XCTAssertFalse(state.chain)
        XCTAssertTrue(state.deleteActiveProfile())
        XCTAssertFalse(state.chain)
        XCTAssertEqual(state.order,[.free,.tube])
        XCTAssertEqual(state.timeout,20)
    }
}
