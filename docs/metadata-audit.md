# Application identity and discoverability audit

Scope: Mobile 1.6.0, issue [#32](https://github.com/lgg/youtube-transcript-mobile/issues/32). This document records source-level findings, not device acceptance. Update it with implementation and artifact evidence before release.

## Identity policy

- Canonical product and installer name: **YouTube Transcript Mobile**.
- A short system bundle name or deliberately compact UI label may be **YT Transcript**. The executable, package ID and bundle ID are not branding strings and must remain stable.
- Android package: `io.github.lgg.youtubetranscript.preview`; iOS bundle: `io.github.lgg.youtubetranscript.ios`; URL scheme: `youtubetranscript`. Preserve these values during the 1.6.0 update.
- Descriptions must say the app retrieves existing captions. It does not record audio or perform speech recognition.

## Initial source audit

| Consumer | Finding / decision | Verification still needed |
| --- | --- | --- |
| Android package/launcher | EN and RU resources already use canonical name. Add localized application description and productivity category. Existing icon aliases, widget, tile, SEND and VIEW filters retained. | Actual APK badging, MIUI/stock launcher rendering, shortcut/action discovery. |
| Direct iOS | Root Info.plist previously used shortened display name. Use canonical CFBundleDisplayName and compact CFBundleName, localized for RU; keep executable and ID unchanged. URL type role describes viewing input. | Inspect signed/re-signed IPA, Home Screen truncation, search and extensions. |
| LiveContainer list, share picker, web clips | Upstream LCAppInfo.m reads raw Info.plist CFBundleDisplayName, falling back to CFBundleName and executable; version uses CFBundleShortVersionString then CFBundleVersion; URL schemes read CFBundleURLTypes. ShareExtensionViewModel.swift also reads raw display name. No separate guest marketing name needed for these paths. LCAppInfo.plist stores host-created state; do not inject it. | Inspect current supported host release; cold/warm launch, import, names, icons, versions and containers. |
| Apple Spotlight/Siri | App Intents + localized App Shortcuts expose searchable actions; Core Spotlight indexes app-owned items, not arbitrary package keywords. Siri alternate names are a documented Siri feature, not a universal Spotlight keyword list. Existing raw swiftc packaging needs explicit App Intents metadata extraction review. | Implement #32 native intent registration and verify extraction, search and spoken phrases on direct install. Do not expose private transcripts by default. |
| Android discovery | Android shortcuts expose labels, descriptions, categories and intents. Android App Actions have separate platform/distribution prerequisites; Android searchable configuration is not a universal launcher keyword registry. | Implement supported launcher/action integrations and test actual consumer. |
| AltStore/SideStore/Feather | Current generated raw and Pages catalogs already include canonical name, developer, category, icon, version list, size, SHA-256, minimum OS, legacy fields and declared permissions; screenshots arrays empty. Descriptions reflect 1.5.1, not pending 1.6.0 functionality. | Check current consumer schemas, add real screenshots, regenerate actual metadata after release and test import. |
| Obtainium | Import config uses exact package ID and stable Android release/APK filters. Ephemeral signing requires reinstall; not a metadata problem. | Verify actual import, asset resolution and install/update; preserve current signing policy. |
| Install website | Add canonical URL, application name, accurate description and Open Graph/social preview fields using existing icon. | Validate published page and links; update feature descriptions after implementation. |

## Upstream references

- [Apple bundle keys](https://developer.apple.com/library/archive/documentation/General/Reference/InfoPlistKeyReference/Articles/CoreFoundationKeys.html)
- [Apple App Shortcuts discovery](https://developer.apple.com/documentation/appintents/acceleratingappinteractionswithappintents)
- [Siri alternate names](https://developer.apple.com/documentation/sirikit/specifying-synonyms-for-your-app-name)
- [Core Spotlight](https://developer.apple.com/documentation/corespotlight/adding-your-app-s-content-to-spotlight-indexes)
- [Android shortcuts](https://developer.android.com/develop/ui/compose/system/shortcuts/creating-shortcuts)
- [Android App Actions schema](https://developer.android.com/develop/devices/assistant/action-schema)
- [LiveContainer app info implementation](https://github.com/LiveContainer/LiveContainer/blob/main/LiveContainerSwiftUI/Models/LCAppInfo.m)
- [LiveContainer share picker implementation](https://github.com/LiveContainer/LiveContainer/blob/main/ShareExtension/ShareExtensionViewModel.swift)
- [AltStore source schema](https://faq.altstore.io/developers/make-a-source)
- [Obtainium developer guide](https://github.com/ImranR98/Obtainium/blob/main/docs/DEVELOPER_GUIDE.md)

## Release gate

All M01–M08 criteria in #32 remain open until their applicable implementation, source/compiled artifact checks and consumer acceptance are recorded. No catalog should advertise an unimplemented feature or an unpublished version. Preserve historical asset identity, existing signature policy and CI content-key reuse.

## Source implementation checkpoint

- M01/M03: canonical iOS display name, preserved IDs, localized metadata, Siri alternatives, App Shortcuts action and Share Extension source. Xcode project generation replaces raw Swift executable compilation; the build must check embedded extension and App Intents metadata. No private transcript content is indexed.
- M02: existing launcher/widget/shortcut branding remains; Android now declares the authenticated IPC and Locale plugin channels. Real Tasker/MacroDroid and launcher discovery still need verification.
- M04: inspected upstream LCAppInfo, LaunchAppIntent and share extension code. Pass the entire guest request in URL-encoded Base64 through the host open-url field, not by adding guest query parameters to the host URL. A named completion shortcut is a fallback; exact system callback shape and prior-app restoration require device acceptance.
- M05–M08: source marketing versions set to 1.6.0, Android build 12 and iOS build 5. Historical release catalogs must remain unchanged until real assets exist. Catalog schema and packaging checks, real screenshots, installer acceptance and final CI remain open.

## M01–M08 implementation and acceptance matrix

| Gate | Source-level outcome | Remaining evidence |
| --- | --- | --- |
| M01 | Canonical APK/IPA identity, localized labels, compact shortcut label and unchanged install IDs. | Final package badging and actual launcher rendering. |
| M02 | Dynamic Android action with localized short/long labels; existing aliases, tiles, widgets and pinned personal shortcut retained; native activity-result/IPC/plugin declarations. Google Assistant App Actions distribution prerequisites and launcher-specific keyword indexing do not justify adding store-only metadata. | Physical launcher search and Tasker/MacroDroid acceptance. |
| M03 | Siri alternate names, AppEnum output, localized App Shortcuts, standalone Share Extension; Xcode metadata extraction and package verification required. No private Spotlight indexing. | Actual registration after personal re-signing. |
| M04 | Upstream host LaunchAppIntent reads nested Base64 open-url, container-folder-name, bundle-name. Host share path forwards URL/file only. Guest URL builder rejects conflicting container fields and preserves options. Named completion fallback and scoped callback candidate, no private APIs. | LC cold/warm/multi-container and return acceptance. |
| M05 | AltStore official source schema and SideStore permission/version types checked; Feather source parser consumes legacy screenshotURLs and modern versions/appPermissions. Add legacy network permission disclosure and current-version description in generator. All embedded executable entitlements inspected. No marketplaceID/PAL metadata. Screenshots optional; no authentic current screenshots in repository, so none fabricated. | Real screenshots and importer/signing acceptance. |
| M06 | Obtainium upstream GitHub source supports title filter and APK filter; exact package ID supplied since Kotlin Gradle inference is not guaranteed. Tests verify matched APK/excluded IPA and checksum. Disposable signing remains documented. | Actual install/update acceptance. |
| M07 | EN/RU docs, privacy, Guide, canonical site metadata and current published fallback links; GitHub repository description is stale and connector has no repository metadata mutation endpoint. | Published site and repository About metadata. |
| M08 | Both versions 1.6.0; monotonic build numbers and compiled package metadata verifier included in content-key CI; no historical catalog rewrite. | Final CI, published artifacts/checksums/catalog and device acceptance. |

References: [AltStore source](https://faq.altstore.io/developers/make-a-source), [SideStore app fields](https://github.com/SideStore/sidestore-source-types/blob/main/types/app.d.ts), [Feather parser](https://github.com/CLARATION/Feather/blob/main/AltSourceKit/Sources/AltSourceKit/Models/ASRepository.swift), [Obtainium GitHub source](https://github.com/ImranR98/Obtainium/blob/main/lib/app_sources/github.dart). The current repository contains no real screen capture assets other than the application icon. Do not use a generated mockup as a screenshot.
