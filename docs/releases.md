# Android release setup

The workflow is manual only. No push, pull request or tag starts CI. Use Actions → Android → Run workflow once the code is ready. Choose `verify` to test, lint and assemble a debug APK; choose `release` on master to test, lint, build and publish a signed stable APK in one run. Gradle uses `--continue` to collect independent task failures; publication requires success.

The default runner is GitHub-hosted Ubuntu. The optional `windows` choice requires a dedicated, trusted self-hosted Windows x64 runner labeled `youtube-transcript-android`, with PowerShell 7, JDK 17, Android SDK 35 / build-tools 35.0.0 (licenses accepted), Git and GitHub CLI installed and Android SDK environment variables configured. Do not attach a shared workstation runner to this public repository; use an isolated runner and restrict workflow execution to trusted code.

## Signing (one time)

Generate a long-lived key with JDK keytool and back up the original keystore and passwords offline:

```sh
keytool -genkeypair -v -keystore youtube-transcript-release.jks -alias youtube-transcript -keyalg RSA -keysize 3072 -validity 10000
```

In repository Settings → Secrets and variables → Actions, set:

- ANDROID_KEYSTORE_B64 — base64 encoding of the keystore (single line).
- ANDROID_KEYSTORE_PASSWORD — keystore password.
- ANDROID_KEY_ALIAS — alias.
- ANDROID_KEY_PASSWORD — key password.

On Linux use `base64 -w0 youtube-transcript-release.jks`; on PowerShell use `[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path 'youtube-transcript-release.jks')))` locally. Never commit signing material.

Missing signing configuration blocks release before compilation. The release step checks APK signature, package and version, publishes the versioned APK and SHA-256 checksum, and never overwrites an existing release. Keep the same signing key for updates and increment both version fields in `android/gradle.properties` for subsequent releases. The first release is `android-v1.0.0`.
