# Android release setup

The release is a non-debuggable Android APK. The application ID is retained from the first installed version, and publishing verifies its original SHA-256 signing certificate. This preserves existing settings and history. The initial local signing key was created by Android build tools; secure it and back it up privately. It is not a dedicated production key. A future transition to a dedicated key requires a deliberate signing-lineage migration or separate installation. The workflow never exports the existing key or generates a replacement.

CI uses only the designated Windows runner `youtube-transcript-mobile-runner-win-ci`, existing JBR/JDK 17–26, Gradle 9.6.0, Android SDK 36 and Build Tools 36.0.0. System tool installation, SDK/JDK auto-download and Gradle wrapper bootstrap are disabled. Project dependency resolution is offline unless the owner explicitly sets `ANDROID_DEPENDENCY_DOWNLOADS_ALLOWED=true`.

The owner-authorized one-time Verify and Release for 1.1.0 finished. Its event-trigger exception is removed. Pushes, pull requests, merges and schedules do not run CI. For future manual runs, set `ANDROID_CI_ENABLED=true` and explicitly confirm `verify` or `release` in Actions. Release only operates on master, reuses successful exact-tree verification, and checks signing, package, version, non-debuggable status, asset uploads and checksum. No automatic artifact uploads; optional debug APK artifact expires in 24 hours.

If all four signing secrets are configured, their certificate must still match the installed app. Otherwise the existing local key is found by certificate fingerprint. Partial credentials or a missing original key stop publication. Do not copy signing files into the repository or artifacts.

For Obtainium use the repository URL, stable releases, and APK regex `^YouTubeTranscript-Android-[0-9]+\.[0-9]+\.[0-9]+\.apk$`. Remove the old release title and preview-only APK filters.

Device acceptance: inspect phones/tablets, both themes, large font, TalkBack, English/Russian, appearance submenus, title and icon persistence, native Share, clipboard, tile, widget, pinned shortcut, provider keys, history, cancellation and exports. The user must verify launcher-specific icon refresh and live provider availability.

Permissions acceptance: open diagnostics, verify launcher support and counts, request pinning and check launcher confirmation; open Xiaomi Other permissions and return, verify refresh. No broad runtime permissions are required. Check title lookup, inline validation, name/icon routes and provider details on device.

The 1.2.0 Verify and Release jobs completed on the designated runner. Manual-only CI has been restored.

The 1.2.1 Verify and Release jobs completed on the designated runner. Manual-only CI has been restored.

The 1.3.0 Verify and Release jobs completed on the designated runner via owner-authorized PR #15. Unit tests, lint, debug/release assembly and signed APK publication passed. The stable release is [android-v1.3.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.3.0), source commit `05c74e4c3afe330673264d91b98a60a9a9ae1abf`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48526387815) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48526770868). Manual-only CI has been restored; the one-time PR event authorization is expired. Physical-device acceptance remains outstanding.

The 1.4.0 release completed via owner-authorized PR #17. Initial Verify found one failing fixture; the corrected commit passed all 65 unit tests, Android lint and both APK assemblies. Signed stable [android-v1.4.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.0) is published from `0bf08d44029498b543762d77e79ab5397fe0413b`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48539721074) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48540127189). Manual-only workflow restored; PR-specific authorization expired. Physical-device acceptance remains open in #16.

The 1.4.1 Verify and signed Release completed successfully via owner-authorized PR #18 on the designated runner. Unit tests, lint and APK assembly passed. Stable [android-v1.4.1](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.1) is published from `9b012903d0ce3e38ef547a85dc57d0ef231c287c`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48541960362) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48542210931). Manual-only workflow restored; PR-specific authorization expired. Device acceptance remains #16.

The 1.4.2 Verify and signed Release completed successfully via owner-authorized PR #19 on the designated runner. Unit tests, lint and APK assembly passed. Stable [android-v1.4.2](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.2) is published from `5b2ac2cf0817d7e89ca888d774fdfbc515eb99bb`. [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48544713222) · [Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48544966601). Manual-only workflow restored; PR-specific authorization expired. Device acceptance remains #16.

## One-time 1.4.3 release authorization (PR #20)

Owner-authorized same-repository PR #20 (`develop/request-lifecycle-1.4.3` → `master`) alone may run Verify on ready-for-review and Release on merged close, with the original Windows runner, signing and identical-tree verification. Draft and push events do not run jobs. Manual dispatch remains available under its original conditions. Restore manual-only workflow after signed publication. No CI is started by this code commit.
