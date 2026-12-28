# Mobile 1.9.0 source review

Scope: #44, #45, #46, #47. Android #35 was shipped separately and its manual checks are consolidated in #32.

| Requirement | Source and regression coverage |
| --- | --- |
| Common TXT filenames | Kotlin and Swift filename helpers; lowercase title, safe Unicode, underscores, unchanged video ID, timed suffix, missing title and byte limit; both save and share routes. |
| Android history durability | Process-wide storage transaction, base/local/durable reconciliation, mutation revision, pending automation acknowledgement, reload on resume, noncancellable save; tests cover independent changes and delete/trash reconciliation. |
| iOS settings and navigation | SettingsNavigation.swift and Main.swift; four tabs, search with eligible localizations and typo tolerance, reordered/hidden tabs, labels, zero-tab mode, reachable hidden screens; tests exercise visibility subsets, reorder, locales and queries. |
| iOS transcript | Existing icon-only Paste and centered empty state retained. Dedicated Refresh keeps existing result until replacement; copy/save/share use selected actual format. Timestamp availability is independent of plain text; no fabricated timed output. |
| Independent iOS jobs | TranscriptWorkLedger and Model; up to 3 running and 16 pending, newest foreground, detached jobs complete into history, journal restores unfinished opted-in jobs, explicit delivery for detached callbacks, no stale callback fallback over a newer interaction. Tests cover completion order, queue, recovery, private jobs and callback backlog. |
| Share Extension history | Validated atomic transfer envelopes in signer-authorized App Group; otherwise explicit JSON export/import. Coordinated archive reconciliation, bounded receipts and trash-aware duplicate handling. Tests cover merge, repeated import, malformed input and App Group remap. Default IPA does not mandate new entitlements. |
| Release | Android 1.9.0 / code 18 and iOS 1.9.0 / build 7; existing identifiers, permanent Android signing and personal iOS signing workflow retained. |

This is a source review and authored regression suite, not a claim of passing builds. Final compilation, automated tests, package verification and signing checks are CI gates. Device/installer behavior, especially App Group authorization, background suspension, and actual UI interaction, belongs in #32. iOS cannot guarantee continued execution while the OS suspends or terminates the app. No private API, paid account, or permanent background service is required by the default release. A common App Group is optional at build/signing time; manual history transfer is always available when the native extension itself is supported.
