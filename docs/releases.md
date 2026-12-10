# Android release setup

CI is paused by default. There are no ordinary push, pull request, merge, or schedule build triggers. The owner explicitly authorized a one-time exception for the internal branch `release/android-1.0.0-device-ready`: ready-for-review runs Verify once, and merging that verified PR runs Release only. Jobs require the owner and the matching repository/branch. Remove this one-time exception after the release attempt. Other branches and ordinary merges remain manual. GitHub-hosted runners are not configured. To inspect the existing Windows environment without building, choose the manual `preflight` operation on master and explicitly check `confirm`; this does not require the CI opt-in variable. To enable CI when a dedicated runner is ready, set repository Actions variable `ANDROID_CI_ENABLED` to `true`, then choose **Actions → Android → Run workflow → verify** on a trusted branch and explicitly check `confirm`. Run verification once after the coding pass. The workflow runs unit tests, lint, debug assembly and unsigned release assembly with Gradle `--continue` to collect independent failures.

For a stable release, merge the verified source into master and run **release** once. The release step looks for a successful Verify job in this workflow for an identical Git tree. If the actual test/lint/assembly step also succeeded, it does not rerun tests or lint; it assembles and validates the signed APK. If no matching successful verification can be established, the complete checks run before publication. No existing release is overwritten. For the runner-policy-only transition, the previously successful run 48469604555 may also be reused when the complete `android/` Git subtree is identical to its verified source; all other runs require an identical complete Git tree.

## Runner

Only a dedicated, trusted self-hosted Windows x64 runner labeled `youtube-transcript-mobile-runner-win-ci` is supported. The runner must already have PowerShell 7, JDK 17, Android SDK 35 / build-tools 35.0.0 (licenses accepted), Git, and Gradle 8.11.1 (in the existing Gradle wrapper cache, GRADLE_HOME or PATH). GitHub CLI is required for release only. Configure the environment variables for the existing tools. The workflow never installs system tools, invokes sdkmanager, accepts SDK licenses, or bootstraps Gradle. Gradle builds use offline mode and disable SDK/JDK auto-download; missing project dependencies in the existing Gradle cache stop the build. Ask the runner owner before provisioning anything. The standard checkout/artifact actions still exchange repository files and build artifacts with GitHub. Verification is manually dispatched on trusted repository branches; release remains restricted to master. Do not attach a shared workstation runner to this public repository; isolate it and restrict access to trusted code. Leave `ANDROID_CI_ENABLED` unset or false until the runner is ready.

## Signing (one time)

Generate a long-lived key with JDK keytool and back up the original keystore and passwords offline:

```sh
keytool -genkeypair -v -keystore youtube-transcript-release.jks -alias youtube-transcript -keyalg RSA -keysize 3072 -validity 10000
```

In repository Settings → Secrets and variables → Actions, set:

- ANDROID_KEYSTORE_B64 — base64 encoding of the keystore file (single line).
- ANDROID_KEYSTORE_PASSWORD — keystore password.
- ANDROID_KEY_ALIAS — alias.
- ANDROID_KEY_PASSWORD — key password.

On Linux use `base64 -w0 youtube-transcript-release.jks`; on PowerShell use `[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path 'youtube-transcript-release.jks')))` locally. Never commit signing material.

Missing signing configuration blocks publication. The release step checks APK signature, package and version, publishes a versioned APK and SHA-256 checksum, and confirms the uploaded release assets and their sizes. It never overwrites an existing release. Keep the same signing key for updates and increment both version fields in `android/gradle.properties` for subsequent releases. The first release is `android-v1.0.0`.

## Device acceptance

Download the debug APK from the successful Verify run (artifact `android-debug-apk`). Before publishing the first stable version, verify on Android 10+ and a recent Android version: cold launch, share target, Quick Settings tile and widget, keyboard and screen rotation, English/Russian, system/light/dark themes, all three provider contracts with your own credentials where required, cancellation, offline error, history, plain/timestamped copy, TXT export and sharing through the system share sheet. Check the three screens at narrow and tablet widths, large font sizes and both orientations; verify empty/loading/error/history search states and both themes in both languages. Fixture tests do not guarantee live provider availability.

## Compatibility baseline

The initial release deliberately targets SDK 35 with the existing compatible pinned Gradle/AndroidX versions. Lint's newer-target and newer-dependency notices are tracked as upgrade work, not disabled. Android 10–13 use the original Quick Settings tile API behind a strict SDK guard; Android 14+ uses the PendingIntent overload. Synchronous preference writes retain their commit result so storage failures can be reported.
