# Android release setup

No automatic CI runs on ordinary pushes or pull request updates. Use one explicit verification after the coding pass: mark an internal draft PR ready for review (hosted Linux), or select **Actions → Android → Run workflow → verify**. Do not do both for the same source. The workflow runs unit tests, lint, debug assembly and unsigned release assembly with Gradle `--continue` to collect independent failures. External fork pull requests do not start this verification automatically.

For a stable release, merge the verified source into master and run **release** once. The release step looks for a successful Verify job in this workflow for an identical Git tree. If the actual test/lint/assembly step also succeeded, it does not rerun tests or lint; it assembles and validates the signed APK. If no matching successful verification can be established, the complete checks run before publication. No existing release is overwritten.

## Runner

The default is GitHub-hosted Ubuntu. It uses the SDK already provided by the runner, installing only the missing explicit platform/build-tools packages. The optional `windows` choice requires a dedicated, trusted self-hosted Windows x64 runner labeled `youtube-transcript-android`, with PowerShell 7, JDK 17, Android SDK 35 / build-tools 35.0.0 (licenses accepted), Git and GitHub CLI installed and Android SDK environment variables configured. Windows is restricted to master, not PR branches. Do not attach a shared workstation runner to this public repository; isolate it and restrict access to trusted code.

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

Download the debug APK from the successful Verify run (artifact `android-debug-apk`). Before publishing the first stable version, verify on Android 10+ and a recent Android version: cold launch, share target, Quick Settings tile and widget, keyboard and screen rotation, English/Russian, system/light/dark themes, all three provider contracts with your own credentials where required, cancellation, offline error, history, plain/timestamped copy, and TXT export. Fixture tests do not guarantee live provider availability.

## Compatibility baseline

The initial release deliberately targets SDK 35 with the existing compatible pinned Gradle/AndroidX versions. Lint's newer-target and newer-dependency notices are tracked as upgrade work, not disabled. Android 10–13 use the original Quick Settings tile API behind a strict SDK guard; Android 14+ uses the PendingIntent overload. Synchronous preference writes retain their commit result so storage failures can be reported.
