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

## One-time 1.3.0 release authorization (PR #15)

The proven 1.2.0/1.2.1 connector-triggered route is restored for **only** PR #15, head `develop/hosted-provider-fallback`, base `master`, same repository, repository-owner PR author and repository-owner event actor. No push, synchronize, open, schedule or tag trigger. Draft PR edits do not run jobs. After code/provider admission is complete, explicitly mark ready for review once to run Verify on the exact head; merge only after successful verification and review. Merging triggers Release on master, which refuses automatic publication if there is no successful verification of the identical source tree. No signing changes, no GitHub-hosted runner, no dependency-download opt-in changes. Restore manual-only workflow after publication or cancellation of the release. Manual dispatch remains available under its existing controls.

This authorization is scoped to the requested 1.3.0 release; it is not permission to start CI before the code is ready. As of this change PR #15 remains draft and no verification or release has been launched.
