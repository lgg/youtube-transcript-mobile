# Android release setup

The release is a non-debuggable Android APK. The application ID is retained from the first installed version, and publishing verifies its original SHA-256 signing certificate. This preserves existing settings and history. The initial local signing key was created by Android build tools; secure it and back it up privately. It is not a dedicated production key. A future transition to a dedicated key requires a deliberate signing-lineage migration or separate installation. The workflow never exports the existing key or generates a replacement.

Current CI uses standard GitHub-hosted Windows runners, JDK 21, the Gradle wrapper, Android SDK 36 and Build Tools 36.0.0. Dependencies are resolved on the ephemeral runner. Historical release records below refer to the former self-hosted configuration.

The owner-authorized one-time Verify and Release for 1.1.0 finished. Its event-trigger exception is removed. Relevant Android pull requests run verification; pushes, merges and schedules do not repeat it. For manual runs explicitly confirm `verify` or `release` in Actions. Release only operates on master, reuses successful exact-tree verification, and checks signing, package, version, non-debuggable status, asset uploads and checksum. No automatic artifact uploads; optional debug APK artifact expires in 24 hours.

If all four signing secrets are configured, their certificate must still match the installed app. The former local-key fallback cannot supply the original key on a hosted runner; configure all four original-key secrets before the next Android release. Partial credentials or a missing original key stop publication. Do not copy signing files into the repository or artifacts.

For Obtainium use the repository URL, stable releases, and APK regex `^YouTubeTranscript-Android-[0-9]+\.[0-9]+\.[0-9]+\.apk$`. Remove the old release title and preview-only APK filters.

Device acceptance: inspect phones/tablets, both themes, large font, TalkBack, English/Russian, appearance submenus, title and icon persistence, native Share, clipboard, tile, widget, pinned shortcut, provider keys, history, cancellation and exports. The user must verify launcher-specific icon refresh and live provider availability.

Permissions acceptance: open diagnostics, verify launcher support and counts, request pinning and check launcher confirmation; open Xiaomi Other permissions and return, verify refresh. No broad runtime permissions are required. Check title lookup, inline validation, name/icon routes and provider details on device.

The 1.2.0 Verify and Release jobs completed on the designated runner. Manual-only CI has been restored.

The 1.2.1 Verify and Release jobs completed on the designated runner. Manual-only CI has been restored.

The 1.3.0 Verify and Release jobs completed on the designated runner via owner-authorized PR #15. Unit tests, lint, debug/release assembly and signed APK publication passed. The stable release is [android-v1.3.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.3.0), source commit `05c74e4c3afe330673264d91b98a60a9a9ae1abf`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48526387815) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48526770868). Manual-only CI has been restored; the one-time PR event authorization is expired. Physical-device acceptance remains outstanding.

The 1.4.0 release completed via owner-authorized PR #17. Initial Verify found one failing fixture; the corrected commit passed all 65 unit tests, Android lint and both APK assemblies. Signed stable [android-v1.4.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.0) is published from `0bf08d44029498b543762d77e79ab5397fe0413b`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48539721074) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48540127189). Manual-only workflow restored; PR-specific authorization expired. Physical-device acceptance remains open in #16.

The 1.4.1 Verify and signed Release completed successfully via owner-authorized PR #18 on the designated runner. Unit tests, lint and APK assembly passed. Stable [android-v1.4.1](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.1) is published from `9b012903d0ce3e38ef547a85dc57d0ef231c287c`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48541960362) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48542210931). Manual-only workflow restored; PR-specific authorization expired. Device acceptance remains #16.

The 1.4.2 Verify and signed Release completed successfully via owner-authorized PR #19 on the designated runner. Unit tests, lint and APK assembly passed. Stable [android-v1.4.2](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.2) is published from `5b2ac2cf0817d7e89ca888d774fdfbc515eb99bb`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48544713222) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48544966601). Manual-only workflow restored; PR-specific authorization expired. Device acceptance remains #16.

The 1.4.3 Verify and signed Release completed successfully via owner-authorized PR #20 on the designated runner. Unit tests, lint and APK assembly passed. Stable [android-v1.4.3](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.3) is published from `a5c7ca249bd2286c6c4a5d0e0e0740617913c646`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48546852599) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48547122169). Manual-only workflow restored; PR-specific authorization expired. Device acceptance remains #16.

## iOS

See [native iOS preview and sideloading](../ios/README.md). The macOS PR check tests contracts, compiles an arm64 device app, validates and packages the IPA. After a same-repository PR merges with an identical tree, the release job reuses the verified one-day artifact and publishes a pre-release without changing Android's latest stable release. Physical device acceptance is tracked in #21.

### Shared iOS sideloading source

The official catalog is [altstore.json](../altstore.json), shared by AltStore Classic, SideStore and compatible clients. After iOS publication the reusable Ubuntu-only iOS source workflow verifies the existing release IPA and checksum, reads its Info.plist and signed entitlements, extracts its PNG icon, and generates the catalog in descending version order. It retains published preview releases, excludes Android, and never builds or signs an IPA. It also runs on manually published iOS releases and can be dispatched independently to recover a missing catalog. GitHub token-triggered releases explicitly call the reusable workflow because such events do not normally start other workflows. Each new iOS release must increment CFBundleShortVersionString (and build number) for compatible update detection. Published release assets must remain immutable. The catalog is committed directly to master by the Actions bot; only catalog and icon files are committed. The initial source setup does not invoke iOS or Android build CI.

### Quick install site

Static website: https://lgg.github.io/youtube-transcript-mobile/. The deploy workflow publishes only install assets from master on GitHub Actions. Source updates mirror the generated catalog at docs/altstore.json and explicitly invoke the Pages workflow; no app build is involved. Initial setup: repository Settings → Pages → Source → GitHub Actions if automatic enablement is unavailable. Raw catalog remains a fallback. Obtainium deep link uses the actual Android app ID and filters stable Android releases/APK filenames.

Pages can also be published from master / root: the repository root index redirects to the install site under docs/, while the custom deployment publishes the same site directly at the root. The workflow checks the Pages publishing mode and does not attempt a second deployment in branch mode. The installation page refreshes its displayed iOS version from the authoritative raw catalog; for automatic publication of the Pages JSON mirror after bot-generated release updates, choose GitHub Actions mode in Settings → Pages. The raw catalog always updates independently of Pages.

README installation badges use stable HTTPS routes on the quick install website: `?install=altstore`, `?install=obtainium`, `?download=apk`, and `?download=ipa`. Native deep links are attempted only on the matching device, with visible manual setup if blocked. Download routes resolve platform-specific assets using GitHub Releases and source metadata, including iOS previews, rather than the repository-wide latest release. GitHub Pages JSON is the primary user-facing source; raw GitHub remains a fallback.
