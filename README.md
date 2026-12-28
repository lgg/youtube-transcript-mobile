<div align="center">

<img src="docs/logo.svg" width="128" alt="YouTube Transcript Mobile">

# YouTube Transcript Mobile

**Turn YouTube captions into text in a few taps**

A native app for Android and iOS with timestamps, local history and configurable provider fallback.

**Install once, automate your transcripts.** Send a YouTube link through Apple Shortcuts, Tasker or MacroDroid, retrieve captions without opening the main app when supported, and copy the full transcript to your clipboard or pass it to the next action. [Setup guide](docs/automation.md).

[![Quick Install](https://img.shields.io/badge/Quick%20Install-242424?style=for-the-badge&logo=githubpages&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/)

[![Obtainium · One Click](https://img.shields.io/badge/Obtainium%20%C2%B7%20One%20Click-242424?style=for-the-badge&logo=android&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?install=obtainium)  [![AltStore · One Click](https://img.shields.io/badge/AltStore%20%C2%B7%20One%20Click-242424?style=for-the-badge&logo=apple&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?install=altstore)

[![Download APK](https://img.shields.io/badge/Download%20APK-242424?style=for-the-badge&logo=android&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?download=apk)  [![Download IPA](https://img.shields.io/badge/Download%20IPA-242424?style=for-the-badge&logo=apple&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?download=ipa)

![Android 10+](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
![iOS](https://img.shields.io/badge/iOS-16%2B-242424?logo=apple&logoColor=white)
![Providers](https://img.shields.io/badge/providers-18-555555)
![Languages](https://img.shields.io/badge/languages-EN%20%7C%20RU-555555)

[Features](#features) · [Automation](docs/automation.md) · [Installation](#installation) · [Providers](#providers) · [Development](#development) · [Documentation](#documentation) · [Русский](docs/README.ru.md)

</div>

---

## Automation and background requests

Current releases: [GitHub Releases](https://github.com/lgg/youtube-transcript-mobile/releases) (stable Android and iOS tags).

Android supports opt-in automatic processing of shared links and deep links, trusted result callbacks, an authenticated local IPC service, an explicit activity-result contract and Locale-compatible Tasker/MacroDroid actions. Direct iOS builds include native Shortcuts and Share Extension targets; LiveContainer guests support nested request forwarding and optional completion shortcuts. See [step-by-step automation guide and API reference](docs/automation.md) · [Русская инструкция](docs/automation.ru.md). Choose Android background Tasker/MacroDroid or IPC, direct iOS Shortcuts, Share Extension, or LiveContainer; the guide explains which routes actually run without the main screen and how they deliver full text.

Both platforms use stable releases. Additional device and integration acceptance is tracked in [#32](https://github.com/lgg/youtube-transcript-mobile/issues/32).

## Features

Native clients for Android 10+ (stable) and iOS 16+ (stable), with the same core capabilities.

- **Get transcripts** from a YouTube URL or video ID.
- **18 caption providers** — 16 without a personal API key and two with personal credentials.
- **Smart fallback** — choose a single provider or try up to 10 ordered providers with a configurable timeout, stopping at the first valid result.
- **Read and export** — plain text, timestamps when available, paginated long transcripts, full-text copy and TXT export.
- **Local history** — search by video title, ID, provider or transcript text and revisit saved results.
- **Personalization** — light, dark and system themes; English and Russian.
- **Privacy** — history is stored locally; credentials use Android Keystore or iOS Keychain. Each selected third-party provider receives the video ID or public URL and only its own API key if required. The app retrieves existing captions rather than downloading audio or running speech recognition. [Android privacy details](docs/privacy.md) · [iOS details](ios/README.md).

**Android:** four bottom tabs, compact grouped provider settings, automatic retrieval of newly copied links, searchable history with instant copy and recoverable Trash. Native share target, widgets, Quick Settings tile, personalized shortcuts and launcher branding remain available.

**iOS:** four settings tabs with localized search, customizable bottom navigation, Refresh and Copy/Save/Share, optional automatic retrieval, independent transcription jobs with history and recovery, recoverable Trash, per-entry retention, and experimental embedded shortcut icon. Both platforms support 18 built-in providers, custom endpoints and named chains. See [iOS documentation](ios/README.md) and [device acceptance #32](https://github.com/lgg/youtube-transcript-mobile/issues/32).

### Usage

1. Paste a YouTube URL or video ID. On Android, you can also share a video directly from YouTube.
2. Select a provider or enable sequential fallback in Settings. Android starts in manual selection mode; iOS starts with the recommended chain.
3. Tap **Get transcript**, choose plain text or timestamps, then copy or export the result.

---

## Installation

<div align="center">

**[Open the quick install website](https://lgg.github.io/youtube-transcript-mobile/)**

The recommended way to install on Android and iOS: automatic platform detection, one-click setup for Obtainium, AltStore Classic, SideStore or Feather, and the latest APK and IPA downloads.

<a href="https://lgg.github.io/youtube-transcript-mobile/"><img src="docs/install-qr.svg" width="124" height="124" alt="Quick install website QR code"></a>

<sub>Open the website on your phone or scan this QR code from another screen</sub>

<table align="center">
  <thead><tr><th>Platform</th><th>Requirements</th><th>Install</th></tr></thead>
  <tbody>
    <tr><td>Android</td><td>Android 10+</td><td><a href="https://lgg.github.io/youtube-transcript-mobile/?install=obtainium">Obtainium</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/?download=apk">APK</a></td></tr>
    <tr><td>iOS</td><td>iOS 16+</td><td><a href="https://lgg.github.io/youtube-transcript-mobile/?install=altstore">AltStore Classic</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/#ios">SideStore / Feather</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/?download=ipa">IPA</a></td></tr>
    <tr><td>Windows</td><td>Windows 10/11 · Flow Launcher 2.1.4+</td><td><a href="https://github.com/lgg/Flow.Launcher.Plugin.YouTubeTranscript#installation">YouTube Transcript for Flow Launcher</a></td></tr>
  </tbody>
</table>

</div>

**Android signing:** APKs are automatically signed on GitHub Actions without manual key setup. Uninstall the previous version before installing an APK with a different signature (local data is erased); export important transcripts first. Android releases from 1.8.1 onward use the permanent signing identity; compatible releases update in place.

### Manual installation

[Download latest APK](https://lgg.github.io/youtube-transcript-mobile/?download=apk) · [Download latest IPA](https://lgg.github.io/youtube-transcript-mobile/?download=ipa)

The buttons select the latest published asset for each platform (stable Android and iOS). If the GitHub API is unavailable, the website uses the catalog and saved release data. On Android, allow installation from this source if prompted; the IPA requires signing with a compatible installer. SHA-256 checksums are available in [GitHub Releases](https://github.com/lgg/youtube-transcript-mobile/releases).

iOS: update over the existing installation when the signing identity is compatible. Android: uninstall before installing a release signed with a different certificate; export important local data first.

### Android via Obtainium (recommended)

1. Install [Obtainium](https://github.com/ImranR98/Obtainium).
2. Tap [One Click — Add to Obtainium](https://lgg.github.io/youtube-transcript-mobile/?install=obtainium) to import the configuration with Android release and APK filters.
3. Confirm and install. If the deep link is blocked, the [quick install website](https://lgg.github.io/youtube-transcript-mobile/#android) provides manual instructions and copy buttons for all settings.

### iOS via AltStore Classic / SideStore (recommended)

Open the [quick install website](https://lgg.github.io/youtube-transcript-mobile/#ios) and choose your installer. The One Click button attempts to open the installed manager; if your browser blocks it, use the Add Source button on the website or copy the source manually.

In AltStore Classic or SideStore, open **Browse → Sources → +** and add the primary JSON:

```text
https://lgg.github.io/youtube-transcript-mobile/altstore.json
```

[Primary JSON (GitHub Pages)](https://lgg.github.io/youtube-transcript-mobile/altstore.json) · [Raw JSON fallback](https://raw.githubusercontent.com/lgg/youtube-transcript-mobile/master/altstore.json) · [iOS releases](https://github.com/lgg/youtube-transcript-mobile/releases?q=ios-v)

Install and update directly from the catalog without manually downloading IPA files. Feather uses the same source. AltStore PAL is not supported; periodic personal signing refresh still applies. For compatible signing and installation, see [instructions and limitations](ios/README.md).

---

## Providers

The recommended keyless preset tries the following sources in order:

| # | Provider |
| :---: | --- |
| 1 | FreeTranscriptAPI |
| 2 | CleanTranscript |
| 3 | TubeTranscript.com |
| 4 | YouTubeTranscript.co |
| 5 | TranscriptNote |
| 6 | YouTuTranscript |
| 7 | TranscribeYouTube |
| 8 | YouTubeToTranscription |
| 9 | ScribeCue |
| 10 | YTTools.pro |

**Additional keyless sources:** TranscriptYouTube, TubeScribeAI, Chatzam (English captions), CopyYouTubeTranscript (archive only), DataToll and YouTube2Text. Some are experimental and may be unavailable.

**Personal API keys:** YouTube Transcript AI and YTTranscript.ai (an API-enabled plan may be required).

The app retrieves existing captions rather than downloading audio or running speech recognition. Third-party availability, quotas and language coverage vary; no provider is guaranteed to work for every video.

See [provider contracts and limitations](docs/providers.md) for technical details.

---

## Development

### Android

Kotlin and Jetpack Compose. Requires JDK 17–26 (CI uses JDK 21), Android SDK 36, Build Tools 36.0.0 and Gradle 9.6.0; minimum SDK 29, target SDK 35.

```sh
cd android
./gradlew --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

On Windows use `gradlew.bat`. GitHub Actions verifies changes on `windows-latest`; signed APK publication requires configured signing secrets. A compatible signing identity is required for in-place updates.

### iOS

Swift, SwiftUI and Foundation; iOS 16+, ARM64. Local builds require macOS with Xcode and the iPhoneOS SDK. From the repository root:

```sh
bash scripts/ios-ci.sh
```

This command includes tests, compilation, verification and IPA packaging. CI uses GitHub-hosted `macos-15`; the published IPA requires personal re-signing with AltStore Classic / SideStore. The sideloading source is updated independently of application builds.

[More about iOS development](ios/README.md) · [Build and releases](docs/releases.md)

---

## Documentation

| Resource | Description |
| --- | --- |
| [Changelog](CHANGELOG.md) | Release history |
| [Providers](docs/providers.md) | Integration contracts and limitations |
| [Android privacy](docs/privacy.md) | Local data and network access |
| [Build and releases](docs/releases.md) | Android and iOS builds, signing and publication |
| [iOS](ios/README.md) | Installation, development and limitations |
| [Contributing](CONTRIBUTING.md) | Development guidelines |
| [Issues](https://github.com/lgg/youtube-transcript-mobile/issues) | Bug reports and feature requests |
