# Changelog

## 1.9.3 — Android and iOS

- Edit video titles in the transcript viewer or History, reset to automatic titles, and optionally share manual titles across provider entries. Preserve separate transcripts and title metadata through refresh, Trash, restoration and concurrent requests.
- Show retrieval date, time and actual provider in History and transcript details, plus deletion date and time in Trash. Recover missing iOS video titles.
- Both: native offline EN/RU Privacy pages, refined Settings descriptions and a quieter initial Transcript toolbar. Android retains swipe and accessible deletion without a persistent row delete icon.
- iOS: automatic clipboard takeover on return to the app without dropping in-flight work, copy-setting navigation and clarified trusted callback controls.
- Physical-device acceptance remains in #32 (task #54).

## 1.9.2 — Android and iOS

- iOS: quick switching between a stored fallback profile and any single provider directly on Transcript; preserve the active selection and settings. Give video titles the full width, move compact Refresh to the provider row, and hide branding while a result is shown.
- Android: remove the redundant text-format heading without changing Refresh or provider controls.
- Both: verified full-transcript manual Copy changes the button to a temporary accessible checkmark and resets automatically, including History and repeated taps; no manual success toast/alert. Preserve existing automatic-copy feedback on legacy Android. Provider changes and deletion invalidate stale iOS foreground state. Existing Save, Share, format availability and full clipboard payload remain. Android may still display system-managed clipboard confirmation.
- Device acceptance remains in #32.

## 1.9.1 — Android and iOS

- Android: compact icon-only Paste action with localized accessibility label; remove the empty-state subtitle's trailing period without moving the controls vertically (#49).
- iOS: consistent monochrome actions in both navigation modes and native green switches throughout the app; icon-only navigation bar hides all visible tab labels while retaining accessibility labels and preferences (#50).

## 1.9.0 — Android and iOS

- Synchronize stable platform versions; Android version code 18 and iOS build 7.
- Both platforms normalize video titles in saved/shared TXT filenames; preserve the case-sensitive video ID, missing-title fallback and timed-file suffix.
- Android reconciles individual history mutations across windows and native automation, refreshes other windows and preserves concurrent entries and trash operations.
- iOS has four native settings tabs, localized global search, customizable bottom navigation, explicit Refresh and grouped Copy, Save and Share TXT actions; the existing icon-only Paste and centered empty state are retained.
- iOS displays actual timestamp availability and never copies or exports plain text in place of timestamps.
- iOS keeps displaced transcription jobs independent of the current screen, displays progress and failed jobs in History, bounds concurrency and restores saved pending work after relaunch. Detached callbacks require explicit delivery so old jobs cannot unexpectedly change clipboard or focus.
- iOS native Share Extension writes local history envelopes when a signer-authorized group is available. The default IPA adds no required App Group entitlement; when unavailable, export a history JSON file and import it from History. No paid developer account is required for basic use.
- Device-specific integration and visual acceptance remain in #32. Background execution is subject to iOS suspension and signing/extension support.

## Android 1.8.3

- Configure single-provider timeout independently from chain presets; apply it to foreground and authorized background requests.
- Scroll the clipboard toggle to the top and pulse its outline three times after navigation from Transcript.
- Put diagnostics first in Features, align provider key help, and add a searchable language picker.
- Add an offline native installation and updates guide, clarify all automation controls and privacy disclosures.
- Preserve the signing identity, update source and existing settings; iOS unchanged.

## Android 1.8.2

- Isolate settings tab composition, unify General cards and remove duplicate automation switches from Guide.
- Embed Paste and delimit Change, center provider labels and enlarge Get transcript.
- Explain clipboard behavior and link to the highlighted copy setting; copy successful foreground manual results when enabled.
- Preserve the permanent Android signing identity and existing Obtainium source; iOS unchanged.

## Android 1.8.1

- Retain all Android 1.8.0 features and the existing package ID and Obtainium source.
- Build, test, sign and publish on GitHub-hosted Windows runners only.
- Use the permanent GitHub Secrets signing identity, with certificate validation before signing and publishing. No disposable key generation.
- One final migration from releases signed with disposable certificates is required; export important local data before uninstalling. Subsequent releases using the permanent identity support in-place updates.
- iOS remains unchanged.

## Android 1.8.0

- Four Settings tabs, global localized search and inline appearance, automation, profile and credential controls.
- Customizable bottom navigation: labels, order, individual visibility and an independent hidden-bar mode, with reachable core destinations and reset.
- Bounded foreground clipboard retries and revision tracking on resume/window focus; protect manually edited drafts and avoid duplicate requests.
- Refine the Transcript input, Paste, result metadata, Refresh, text format and Copy/Save/Share controls while retaining the centered empty-state layout.
- Use actual normalized timing data for availability; distinguish absent and unverified timed output and prevent copying or exporting empty or misleading timed text.
- Android-only release; unchanged package ID and existing Obtainium filters. The current disposable signing policy still requires reinstalling when the certificate differs. Export important local data first.

## 1.7.0 — Android and iOS

- Both platforms use the stable release channel, with plain version tags and stable-only update discovery.
- Synchronize package versions, installation links, catalog policy and release documentation. No application behavior changes relative to 1.6.0.
- Additional device/integration acceptance is consolidated in #32; it does not change release classification.

## 1.6.0 — Android and iOS

- Opt-in automation for incoming links, shares, automatic copying and trusted callbacks; structured request parameters and result formats.
- Android: token-protected on-demand Messenger IPC and Locale-compatible Tasker/MacroDroid actions; return long text via file instead of truncation.
- iOS: native App Intent and Share Extension targets for direct installation; LiveContainer nested URL forwarding and configurable completion shortcut. Share Extension uses keyless providers separately from the main app.
- Consistent product identity, localized metadata, Siri alternative names, website sharing metadata and documented discovery boundaries.
- Explicit activity-result integration, localized launcher discovery, compiled metadata checks and distribution catalog consistency. Physical-device acceptance is separate from build verification. See [#32](https://github.com/lgg/youtube-transcript-mobile/issues/32).

## 1.5.1 — Android and iOS

- Separate opt-in automatic transcript retrieval after allowed clipboard paste; detect different YouTube links even with a previous result, cancel stale requests and suppress repeat processing after clear.
- Guide / Transcript / History / Settings tab order; synchronized marketing version 1.5.1 without the internal build number, and GitHub mark with star link.
- One-tap history copy, text previews, red swipe-to-Trash, restore, confirmed permanent deletion and configurable per-item retention (30 days default).
- Migrate existing history without discarding it; preserve unreadable files. Experimental embedded shortcut icon with manual export fallback.
- Android: four bottom navigation tabs, centered transcript form, grouped provider settings with compact ordering controls, preserved personal keys and custom endpoints, and native Guide actions.
- Android: clipboard revision tracking while foreground, opt-in automatic retrieval, fast history copy, red swipe-to-Trash, lazy lists, restoration and individual retention. Remove previous silent history truncation.
- Build verification and physical-device acceptance are separate; Shortcuty custom icon behavior remains experimental.

## Android 1.5.0

- Center the empty-state form, use compact primary action and a clear-link icon; dismiss the keyboard on submission, result, outside tap and scrolling. Keep the full transcript reader and balance copy/export actions.
- Foreground clipboard detection, no repeated insertion after clear, and native Guide with Share/deep-link tests, shortcut, widget, tile and permission actions.
- Custom HTTPS providers with stable IDs, GET/POST, JSON/text response mapping, secure individual credentials, test connection and fallback profile integration. Preserve all 18 built-in adapters and existing stored settings.
- Build unsigned APK once; release after merge consumes the verified artifact and signs it without recompiling. The package ID is retained. GitHub Actions automatically signs each release with a disposable key. Existing installations with a different certificate require uninstall/reinstall; export important local data beforehand. No signing secrets or manual setup required.

## iOS 1.0.2

- Named fallback profiles with migration from the existing order, clipboard opt-out, cancellation on changed input and corrected saved-shortcut state.
- All 18 built-in request and response adapters covered by fixtures; stricter malformed time, response and launch URL validation. Bound network response downloads.
- Protect unreadable history, retry and explicit clear; display actual version and build, clarify experimental/archive-only provider status.
- Preserve optional Shortcuty signing, manual Shortcuts fallback and LiveContainer forwarding. Real iPhone import/install acceptance remains tracked separately.

## iOS 1.0.1

- Separate active fallback chain, recommended preset and available catalog; expose all 18 built-in providers and persistent Keychain credentials.
- Configure custom HTTPS or local API endpoints with GET/POST, response mapping and connection testing.
- Improve link input, clipboard detection, keyboard dismissal, transcript reading and controls.
- Add Guide with installation choices, launch and share deep links, LiveContainer URL builder and icon export. Optional Shortcuty signing and manual Shortcuts configuration; no unsigned shortcut import or native guest extension claim.
- Physical device acceptance of this update remains open (#23).

## iOS 1.0.0 preview

- Native SwiftUI initial implementation, 18 provider request/response adapters, configurable fallback, local history, Keychain, copying and TXT export.
- Standard GitHub-hosted iOS and Android CI; device IPA packaging for personal sideloading. Physical device acceptance pending (#21).

## 1.4.3

- Honor the configured whole-call timeout rather than OkHttp's shorter default phase timeout; bound all attempts.
- Save the exact active chain when toggling sequential mode, and prevent cancelled requests from publishing stale failure states.
- Fix profile-name normalization at the length boundary and never display `auto` as detected caption language.
- Regression tests for delayed responses, invalid deadlines, profile persistence and language metadata.

## 1.4.2

- Keep complete plain text when only timestamped output exceeds the size limit in the ten additional adapters; keep validating all later cues.
- Reject inconsistent aggregate/cue responses and embedded NUL data; validate timing end bounds.
- Honor per-provider HTTP 503 Retry-After cooldowns without blocking other sources; record HTTP 429 cooldown before reading the error body.
- Regression coverage for long/exact-boundary transcripts, mismatch-driven fallback, malformed data and provider-specific cooldowns.

## 1.4.1

- Rank all 18 providers consistently: ten recommended keyless sources, six additional keyless sources, then two personal-key services.
- Fresh optional chains use the recommended ten-source preset. Select it from settings without overwriting existing profiles, keys or manual selection; preserve custom order, timeout and enabled flags.
- Regression tests for complete registry ordering, profile limit, persistence and non-destructive preset selection. Ranking is preliminary, based on browser evidence rather than production telemetry.

## 1.4.0

- Ten additional opt-in hosted caption adapters (18 total, 16 keyless), including documented CleanTranscript TXT, observed JSON/HTML and archive-only SRT.
- Strict timing, source identity where available, consistency and empty/partial-response validation; no new dependencies or default-chain changes.
- Five further candidates remain held for access, completeness or missing native contract. See admission report.

## 1.3.0

- Optional ordered fallback, up to 10 distinct providers per named saved chain, per-source switches, configurable timeout, cancellation, progress and failure reasons.
- Five keyless hosted adapters: FreeTranscriptAPI, YouTubeToTranscription and TranscribeYouTube (browser smoke passed; long/multilingual coverage differs); experimental DataToll and YouTube2Text (live probes HTTP 503; Android acceptance pending).
- Show known transcript language, honor rate-limit cooldown, and prevent hidden HTTP retries. Preserve manual strategy and original package/signing policy. No local extraction or backend.

## 1.2.1

- Protect unreadable history against accidental overwrite; retry and merge recoverable records.
- Reuse known video titles across providers and refreshes.
- Keep existing personal shortcut branding in sync; avoid redundant launcher component changes.
- Add direct shortcut/tile actions and separate Xiaomi/system settings links; improve search and restoration.

## 1.2.0

- Dedicated permissions and launcher diagnostics, including MIUI/HyperOS guidance
- Compact appearance and provider submenus, inline link errors, clearer timestamps
- Best-effort public video title lookup for new and reopened transcripts
- Separate launcher entry activity and explicit icon change confirmation

## 1.1.0

- Neutral monochrome light and dark themes
- Appearance and language, quick access, provider and about submenus
- Display-name presets and custom name, three launcher icons, custom-image personal shortcuts and widgets
- Preserve existing install identity and remove testing suffix from visible branding and release filenames

## Android 1.0.0

- Initial native Android app, share target, Quick Settings tile and home screen widget.
- Three hosted caption providers with personal API keys where required.
- Plain and timestamped copying, local history, caching, refresh and deletion.
- Material 3 light/dark/system appearance and English/Russian resources.
- Explicit history and settings navigation, consistent theme colors and system-bar contrast.
- Strict response encoding, bounded parsing and matching in-memory/persisted history.
- Manual release workflow, paused by default, with a dedicated Windows runner only and signing verification.
- TXT export through the Android file picker, including long transcripts that exceed clipboard limits.
- Process recreation restores input and cached result; long text is readable in pages without truncation.
- API key replacement/removal without revealing stored secrets, explicit storage failures and export recovery.
- Explicit final verification and signed release pipeline; reuse successful checks for identical source trees.
- Adaptive launcher icon with themed icon support, page navigation and feedback for quick-access setup.
- Grouped settings, focused result actions with a format selector, searchable history with dates and delete confirmation, and native TXT sharing.
- Align the build toolchain with the existing Windows runner: AGP 9.4.0, Gradle 9.6.0, Kotlin 2.4.0, SDK 36; retain Android 10 support and target SDK 35. Disable automatic artifact uploads and use 24-hour retention for opt-in APK artifacts.
- Simplify the reader and history: source controls collapse when the result is available, one primary copy action, native history list with contextual menu. Separate device preview from production signing.
