# Android release setup

The release workflow runs on a GitHub-hosted runner, not on the owner's shared private Windows runner. It tests, lints and builds the version exactly once per run. It only publishes from master and never overwrites an existing published release. APKs must use a long-lived private signing key; generating a new key on each run would break Android updates.

One-time setup: generate a release key using JDK keytool (store the original keystore and passwords offline):

```sh
keytool -genkeypair -v -keystore youtube-transcript-release.jks -alias youtube-transcript -keyalg RSA -keysize 3072 -validity 10000
```

In repository Settings → Secrets and variables → Actions, set:
- ANDROID_KEYSTORE_B64 — base64 encoding of the keystore file (single line).
- ANDROID_KEYSTORE_PASSWORD — keystore password.
- ANDROID_KEY_ALIAS — alias.
- ANDROID_KEY_PASSWORD — key password.

Never commit the keystore or disclose passwords in issues or chat. On Linux use `base64 -w0 youtube-transcript-release.jks`; on PowerShell use `[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path 'youtube-transcript-release.jks')))` locally.

A missing signing configuration blocks publication. After the secrets are configured, rerun the final workflow from master. A successful run validates the signature, produces an APK and SHA-256 checksum, and publishes a normal stable GitHub Release tagged `android-v1.0.0` (version read from Gradle properties). Retain the same signing key for updates; increase appVersion and appVersionCode before releasing a new version.
