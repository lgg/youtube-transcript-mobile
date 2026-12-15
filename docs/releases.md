# CI and release policy

## Build once, reuse by content

The lightweight Ubuntu planner computes SHA-256 from the tracked build and test inputs of each platform (paths, file modes and Git blob IDs), plus its toolchain recipe. It does not hash the commit SHA, entire tree, README, other platform, catalog, signing script or publication workflow. Resources and test fixtures remain included even if their extension is Markdown. See [build-inputs.py](../scripts/build-inputs.py) for the precise scope. A toolchain policy change must update the corresponding recipe ID; build recipe files are hashed.

Only application-changing PRs or an explicit verify operation invoke the planner; CI infrastructure changes run the separate CI policy workflow. For a cache hit, macOS/Windows is skipped entirely. A content-key concurrency group and a second lookup after acquiring the group avoid duplicate builds. Artifacts are retained for 90 days and accepted only from a successful upload/build job in the expected workflow of this repository, excluding forks. Downloads are checksum-verified; signatures and package/version identity are checked before Android publication. Commit SHA is provenance, not a reuse condition.

- Android: relevant PR → tests/lint + unsigned release APK once. After a same-repository Android-changing PR merges with a new version, publication downloads, aligns, signs and publishes that APK, without Gradle. Manual Android → release with confirm on master is the recovery route. Existing version tags are no-ops. Optional debug APK and tool preflight are explicit independent operations.
- iOS: relevant PR → tests + IPA once. The merged-PR publication job or an explicit master release dispatch consumes the retained IPA. Neither invokes Swift or Xcode. Existing version tags are no-ops, not overwritten.
- Missing/expired artifacts: release stops with a specific message; never silently rebuilds. Dispatch verify once then release. Existing published releases are not rebuilt during migration. The old Android CI did not retain an unsigned release APK; the first future release without a compatible artifact needs one verification.
- Catalog/Pages: independently update only relevant public assets, no application tests. CI configuration and docs alone do not trigger application builds. For a failed Pages deployment, dispatch Pages directly.

## Android release setup

Android is distributed as a non-debuggable, signed sideload APK. Permanent signing requires a one-time owner-controlled provisioning of a private PKCS#12 keystore (alias `release`) into GitHub Actions environment `android-signing`:
- environment secret `ANDROID_RELEASE_KEYSTORE_BASE64`: base64 of the PKCS#12 file;
- environment secret `ANDROID_RELEASE_KEYSTORE_PASSWORD`: its password;
- environment variable `ANDROID_SIGNING_CERT_SHA256`: the SHA-256 of the DER-encoded public certificate, without separators.

Restrict this environment to the master branch. Keep a separate encrypted recovery backup outside the repository. Never commit private key material, upload it as an artifact, or use a CI cache as the signing authority. Only the release job receives the secrets; verification and PR builds remain unsigned. The job restores a temporary key file, verifies its certificate against the pinned fingerprint before signing, verifies the final APK certificate and removes temporary material. Missing secrets or a changed certificate stop publication; there is no automatic replacement key.

The package ID remains unchanged. Releases through Android 1.8.0 used disposable signing certificates. The first release using the permanent identity requires a one-time migration from those versions; uninstalling clears local data, so export important transcripts first. Subsequent versions using the same key can update in place via Obtainium. Do not overwrite an existing version or rotate the signing key for ordinary builds.

Publication is triggered by Android-changing or signing-script PR merges, or manual Android → release with confirm on master. It uses the retained verified APK, not Gradle. Android build and signing jobs use the dedicated existing `youtube-transcript-mobile-runner-win-ci` self-hosted Windows runner, JDK 21, Android SDK 36 and Build Tools 36.0.0. Lightweight artifact planning and Pages remain separate; no iOS build recipe is changed.

For Obtainium use the repository URL, stable releases, and APK regex `^YouTubeTranscript-Android-[0-9]+\.[0-9]+\.[0-9]+\.apk$`. Remove the old release title and preview-only APK filters.

Device acceptance: inspect phones/tablets, both themes, large font, TalkBack, English/Russian, appearance submenus, title and icon persistence, native Share, clipboard, tile, widget, pinned shortcut, provider keys, history, cancellation and exports. The user must verify launcher-specific icon refresh and live provider availability.

Permissions acceptance: open diagnostics, verify launcher support and counts, request pinning and check launcher confirmation; open Xiaomi Other permissions and return, verify refresh. No broad runtime permissions are required. Check title lookup, inline validation, name/icon routes and provider details on device.

The 1.2.0 Verify and Release jobs completed on the designated runner.

The 1.2.1 Verify and Release jobs completed on the designated runner.

The 1.3.0 Verify and Release jobs completed on the designated runner via owner-authorized PR #15. Unit tests, lint, debug/release assembly and signed APK publication passed. The stable release is [android-v1.3.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.3.0), source commit `05c74e4c3afe330673264d91b98a60a9a9ae1abf`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48526387815) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48526770868). Physical-device acceptance remains outstanding.

The 1.4.0 release completed via owner-authorized PR #17. Initial Verify found one failing fixture; the corrected commit passed all 65 unit tests, Android lint and both APK assemblies. Signed stable [android-v1.4.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.0) is published from `0bf08d44029498b543762d77e79ab5397fe0413b`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48539721074) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48540127189). Physical-device acceptance remains open in #16.

The 1.4.1 Verify and signed Release completed successfully via owner-authorized PR #18 on the designated runner. Unit tests, lint and APK assembly passed. Stable [android-v1.4.1](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.1) is published from `9b012903d0ce3e38ef547a85dc57d0ef231c287c`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48541960362) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48542210931). Device acceptance remains #16.

The 1.4.2 Verify and signed Release completed successfully via owner-authorized PR #19 on the designated runner. Unit tests, lint and APK assembly passed. Stable [android-v1.4.2](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.2) is published from `5b2ac2cf0817d7e89ca888d774fdfbc515eb99bb`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48544713222) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48544966601). Device acceptance remains #16.

The 1.4.3 Verify and signed Release completed successfully via owner-authorized PR #20 on the designated runner. Unit tests, lint and APK assembly passed. Stable [android-v1.4.3](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.3) is published from `a5c7ca249bd2286c6c4a5d0e0e0740617913c646`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48546852599) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48547122169). Device acceptance remains #16.

## iOS

See [native iOS and sideloading](../ios/README.md). The macOS PR check tests contracts, compiles an arm64 device app, validates and packages the IPA. After an iOS-changing same-repository PR merges, publication finds a retained IPA with the same build-input fingerprint. It does not rebuild or retest. Existing versions are no-ops; for recovery dispatch iOS → release on master. All new iOS releases use stable tags ios-vX.Y.Z, without suffixes or prerelease flags. Additional device acceptance is tracked in #32 and does not change the release channel.

### Shared iOS sideloading source

The official catalog is [altstore.json](../altstore.json), shared by AltStore Classic, SideStore and compatible clients. After iOS publication the Ubuntu-only catalog workflow validates new or changed release assets and caches verified metadata by GitHub asset ID, digest, URL and size. Historical unchanged IPAs are not downloaded or inspected again. A one-time cache bootstrap validates existing releases. If asset digests are unavailable, inspection is necessary. It reads Info.plist, entitlements and icons, and generates the catalog in descending version order. It includes only published stable iOS releases with exact ios-vX.Y.Z tags, excludes Android and historical prereleases, and never builds or signs an IPA. Historical GitHub release assets remain unchanged. It also runs on manually published iOS releases and can be dispatched independently to recover a missing catalog. GitHub token-triggered releases explicitly call the reusable workflow because such events do not normally start other workflows. Each new iOS release must increment CFBundleShortVersionString (and build number) for compatible update detection. Published release assets must remain immutable. The catalog is committed directly to master by the Actions bot; only catalog, icon and verified metadata cache files are committed. The initial source setup does not invoke iOS or Android build CI.

### Quick install site

Static website: https://lgg.github.io/youtube-transcript-mobile/. The deploy workflow publishes only install assets from master on GitHub Actions. Source updates mirror the generated catalog at docs/altstore.json and invoke Pages only if public files changed. Android publication refreshes the committed stable Android download snapshot once, then invokes Pages explicitly because GITHUB_TOKEN release events do not start other workflows. The iOS and Android catalog writers share a concurrency group to avoid competing catalog pushes. Manual release events route by platform; no app build is involved. Initial setup: repository Settings → Pages → Source → GitHub Actions if automatic enablement is unavailable. Raw catalog remains a fallback. Obtainium deep link uses the actual Android app ID and filters stable Android releases/APK filenames.

Pages can also be published from master / root: the repository root index redirects to the install site under docs/, while the custom deployment publishes the same site directly at the root. A lightweight job checks the Pages publishing mode before requesting the protected deployment environment. Branch mode relies on GitHub's automatic publication of the committed snapshot; only workflow mode requests the deployment environment. The installation page refreshes its displayed iOS version from the authoritative raw catalog; for automatic publication of the Pages JSON mirror after bot-generated release updates, choose GitHub Actions mode in Settings → Pages. The raw catalog always updates independently of Pages.

README installation badges use stable HTTPS routes on the quick install website: `?install=altstore`, `?install=obtainium`, `?download=apk`, and `?download=ipa`. Native deep links are attempted only on the matching device, with visible manual setup if blocked. Download routes resolve platform-specific assets using GitHub Releases and source metadata, stable releases only, rather than the repository-wide latest release. GitHub Pages JSON is the primary user-facing source; raw GitHub remains a fallback.
