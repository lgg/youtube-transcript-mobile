<div align="center">

  <img src="docs/logo.svg" width="112" height="112" alt="YouTube Transcript Mobile logo">

  <h1>YouTube Transcript Mobile</h1>

  <p><strong>Turn YouTube captions into text in a few taps</strong></p>
  <p>A native mobile app with timestamps, local history and sequential provider fallback</p>

  <a href="https://github.com/lgg/youtube-transcript-mobile/releases/latest"><img src="https://img.shields.io/badge/Download-APK-242424?style=for-the-badge&logo=android&logoColor=white" alt="Download Android APK"></a>

  <p>
    <a href="https://github.com/lgg/youtube-transcript-mobile/releases/latest"><img src="https://img.shields.io/github/v/release/lgg/youtube-transcript-mobile?label=release" alt="Latest release"></a>
    <a href="https://github.com/lgg/youtube-transcript-mobile/releases/latest"><img src="https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white" alt="Android 10+"></a>
    <img src="https://img.shields.io/badge/iOS-planned-8A8A8A?logo=apple&logoColor=white" alt="iOS planned">
    <img src="https://img.shields.io/badge/Providers-18-555555" alt="18 providers">
    <img src="https://img.shields.io/badge/Languages-EN%20%7C%20RU-555555" alt="English and Russian">
  </p>

  <p><a href="docs/README.ru.md">Русский</a> · <a href="https://github.com/lgg/youtube-transcript-mobile/releases">All releases</a> · <a href="https://github.com/lgg/youtube-transcript-mobile/issues">Feedback</a></p>

</div>

## Features

- **Get captions** from a YouTube link or video ID, or share a video directly from YouTube.
- **18 hosted providers**, including 16 that do not require a personal API key.
- **Sequential fallback:** try up to 10 sources in order, stop at the first valid result, and save custom named chains with individual switches and timeouts.
- **Read and export:** plain text or timestamps when available, paginated long transcripts, copy all text, share a TXT attachment or save a file.
- **Local history:** search by title, video ID, provider or transcript text; revisit results without fetching them again.
- **Quick access:** clipboard, home screen widget, Quick Settings tile and launcher shortcuts.
- **Personalization:** light, dark and system themes, English and Russian, custom display name and launcher icons.

## Installation

### Android — available

Requires **Android 10 or later**.

**Recommended: Obtainium**

1. Install [Obtainium](https://github.com/ImranR98/Obtainium).
2. Add the repository as a new app:

   ```text
   https://github.com/lgg/youtube-transcript-mobile
   ```

3. Select the stable release APK and install. Obtainium can then track future updates.

**Manual installation:** open the [latest release](https://github.com/lgg/youtube-transcript-mobile/releases/latest), download the signed `YouTubeTranscript-Android-<version>.apk` file from Assets, and open it on Android. Allow installation from that source if prompted. For updates, install over the existing app to preserve settings and history. The release also includes a SHA-256 checksum.

### iOS — planned

An iOS version is planned. No iOS build is available yet.

## Usage

1. Share a video from YouTube or paste its link into the app.
2. Select a provider, or open **Settings → Providers → Use recommended chain** and enable sequential fallback.
3. Tap **Get transcript**, then choose plain text or timestamps and copy, share or save the result.

Manual provider selection remains the initial mode. Selecting the recommended chain does not overwrite your saved profiles.

## Providers

### Recommended keyless chain

The app offers the following preset, in this order:

| Priority | Provider |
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

### Other providers

| Service | Access |
| --- | --- |
| TranscriptYouTube | No key · experimental; device probe failed |
| TubeScribeAI | No key · experimental |
| Chatzam | No key · requests English captions |
| CopyYouTubeTranscript | No key · archived transcripts only |
| DataToll | No key · experimental; last device probe unavailable |
| YouTube2Text | No key · experimental; last device probe unavailable |
| YouTube Transcript AI | Personal API key |
| YTTranscript.ai | Personal API key and API-enabled plan |

The recommended order is based on available testing, not guaranteed availability. Third-party services may impose quotas, change their interfaces or fail on individual videos. The app uses existing captions; it does not download audio, run speech recognition or operate a transcription backend. See [provider contracts](docs/providers.md) for limitations and supported response formats.

## Privacy

Your history is stored locally. Each attempted service receives the video ID or public URL and its own API key only if required. Clipboard access is limited to the configured entry points or explicit paste. Use only content you are authorized to retrieve. [Privacy details](docs/privacy.md).

## Development

Built with Kotlin and Jetpack Compose. Requires JDK 17–26, Android SDK 36, Build Tools 36.0.0 and Gradle 9.6.0.

```sh
cd android
./gradlew --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

On Windows use `gradlew.bat`. The app targets SDK 35. CI and signed releases use the designated self-hosted Windows runner with explicit authorization; pushes and merges do not automatically rerun CI.

[Contributing](CONTRIBUTING.md) · [Release workflow](docs/releases.md) · [Changelog](CHANGELOG.md) · [Report an issue](https://github.com/lgg/youtube-transcript-mobile/issues)

## Desktop companion

Use [YouTube Transcript for Flow Launcher](https://github.com/lgg/Flow.Launcher.Plugin.YouTubeTranscript) on Windows.
