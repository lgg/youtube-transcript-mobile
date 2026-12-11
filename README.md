<div align="center">

<img src="docs/logo.svg" width="128" alt="YouTube Transcript Mobile">

# YouTube Transcript Mobile

**Turn YouTube captions into text in a few taps**

A native mobile app with timestamps, local history and configurable provider fallback.

[![Quick Install](https://img.shields.io/badge/Quick%20Install-242424?style=for-the-badge&logo=githubpages&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/)

[![AltStore · One Click](https://img.shields.io/badge/AltStore%20%C2%B7%20One%20Click-242424?style=for-the-badge&logo=apple&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?install=altstore)  [![Obtainium · One Click](https://img.shields.io/badge/Obtainium%20%C2%B7%20One%20Click-242424?style=for-the-badge&logo=android&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?install=obtainium)

[![Download APK](https://img.shields.io/badge/Download%20APK-242424?style=for-the-badge&logo=android&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?download=apk)  [![Download IPA](https://img.shields.io/badge/Download%20IPA-242424?style=for-the-badge&logo=apple&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?download=ipa)

[![Release](https://img.shields.io/github/v/release/lgg/youtube-transcript-mobile?label=release&color=555555)](https://github.com/lgg/youtube-transcript-mobile/releases/latest)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
![iOS preview](https://img.shields.io/badge/iOS-16%2B%20preview-8A8A8A?logo=apple&logoColor=white)
![Providers](https://img.shields.io/badge/providers-18-555555)
![Languages](https://img.shields.io/badge/languages-EN%20%7C%20RU-555555)

[Features](#android-features) · [Installation](#installation) · [Providers](#providers) · [Documentation](#documentation) · [Русский](docs/README.ru.md)

</div>

---

## Android features

- **Get transcripts** from a YouTube URL, video ID or the YouTube share menu.
- **18 caption providers** — 16 without a personal API key and two with optional personal credentials.
- **Smart fallback** — save named profiles with up to 10 ordered providers, individual switches and configurable timeouts; stop at the first valid result.
- **Read and export** — plain text, timestamps when available, paginated long transcripts, full-text copy, TXT sharing and file export.
- **Local history** — search by video title, ID, provider or transcript text and revisit saved results.
- **Quick access** — clipboard, home screen widget, Quick Settings tile and launcher shortcuts.
- **Personalization** — light, dark and system themes, English and Russian, custom app name and launcher icons.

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
    <tr><td>iOS</td><td>iOS 16+</td><td><a href="https://lgg.github.io/youtube-transcript-mobile/?install=altstore">AltStore Classic</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/#ios">SideStore / Feather</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/?download=ipa">IPA (Preview)</a></td></tr>
  </tbody>
</table>

</div>

### iOS via AltStore Classic / SideStore (recommended)

Open the [quick install website](https://lgg.github.io/youtube-transcript-mobile/#ios) and choose your installer. The One Click button attempts to open the installed manager; if your browser blocks it, use the Add Source button on the website or copy the source manually.

In AltStore Classic or SideStore, open **Browse → Sources → +** and add the primary JSON:

```text
https://lgg.github.io/youtube-transcript-mobile/altstore.json
```

[Primary JSON (GitHub Pages)](https://lgg.github.io/youtube-transcript-mobile/altstore.json) · [Raw JSON fallback](https://raw.githubusercontent.com/lgg/youtube-transcript-mobile/master/altstore.json) · [iOS releases](https://github.com/lgg/youtube-transcript-mobile/releases?q=ios-v)

Install and update directly from the catalog without manually downloading IPA files. Feather uses the same source. AltStore PAL is not supported; periodic personal signing refresh still applies. iOS is currently a preview; see [instructions and limitations](ios/README.md).

### Android via Obtainium (recommended)

1. Install [Obtainium](https://github.com/ImranR98/Obtainium).
2. Tap [One Click — Add to Obtainium](https://lgg.github.io/youtube-transcript-mobile/?install=obtainium) to import the configuration with Android release and APK filters.
3. Confirm and install. If the deep link is blocked, the [quick install website](https://lgg.github.io/youtube-transcript-mobile/#android) provides manual instructions and copy buttons for all settings.

### Manual installation

[Download latest APK](https://lgg.github.io/youtube-transcript-mobile/?download=apk) · [Download latest IPA](https://lgg.github.io/youtube-transcript-mobile/?download=ipa)

The buttons select the latest published asset for each platform (stable Android, iOS including previews). If the GitHub API is unavailable, the website uses the catalog and saved release data. On Android, allow installation from this source if prompted; the IPA requires signing with a compatible installer. SHA-256 checksums are available in [GitHub Releases](https://github.com/lgg/youtube-transcript-mobile/releases).

Install updates over the existing app to preserve history and settings when signing identities are compatible.

---

## Usage

1. Share a video from YouTube or paste its link into the app.
2. Select a provider, or open **Settings → Providers → Use recommended chain** and enable sequential fallback.
3. Tap **Get transcript**, choose plain text or timestamps, then copy, share or save the result.

Manual provider selection is the initial mode. Selecting the recommended chain preserves existing custom profiles.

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

## Privacy

History is stored locally. Each attempted provider receives the video ID or public URL and only its own API key if required. Clipboard access is limited to configured entry points or explicit paste. Retrieve only content you are authorized to use.

[Privacy details](docs/privacy.md)

---

## Development

Built with Kotlin and Jetpack Compose. Requires JDK 17–26, Android SDK 36, Build Tools 36.0.0 and Gradle 9.6.0; target SDK 35.

```sh
cd android
./gradlew --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

On Windows use `gradlew.bat`. Android verification uses standard GitHub-hosted Windows runners on relevant pull requests or manual dispatch. Signed releases require the existing signing key in repository secrets. iOS uses standard GitHub-hosted macOS runners; see [iOS preview](ios/README.md).

---

## Documentation

| Resource | Description |
| --- | --- |
| [Changelog](CHANGELOG.md) | Release history |
| [Providers](docs/providers.md) | Integration contracts and limitations |
| [Privacy](docs/privacy.md) | Local data and network access |
| [Build and releases](docs/releases.md) | Build and signing workflow |
| [Contributing](CONTRIBUTING.md) | Development guidelines |
| [Issues](https://github.com/lgg/youtube-transcript-mobile/issues) | Bug reports and feature requests |

---

## Desktop companion

Use [YouTube Transcript for Flow Launcher](https://github.com/lgg/Flow.Launcher.Plugin.YouTubeTranscript) on Windows.
