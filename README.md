<div align="center">
  <img src="docs/logo.svg" width="88" alt="YouTube Transcript icon">
  <h1>YouTube Transcript Mobile</h1>
  <p>Turn a YouTube video into text — in a few taps.</p>
  <a href="https://github.com/lgg/youtube-transcript-mobile/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/lgg/youtube-transcript-mobile"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84">
  <img alt="Languages" src="https://img.shields.io/badge/languages-EN%20%2F%20RU-245A9A">
  <p><a href="https://github.com/lgg/youtube-transcript-mobile/releases/latest">Download for Android</a> · <a href="docs/README.ru.md">Русский</a></p>
</div>

## Android

- Share a YouTube link directly to the app, open the Quick Settings tile, or use the home screen widget or launcher icon.
- Paste a video link or ID, select a provider, and retrieve captions.
- Copy plain text or timestamped text when the provider supplies valid timestamps.
- Reuse local history, refresh captions, or delete saved items.
- Choose light, dark or system appearance; English and Russian are included.

No project-operated backend, account, analytics, overlay, background clipboard polling, or audio model is required. Existing captions are retrieved from the chosen provider. Videos without captions may not work.

## Install / update

Download the signed APK from [Releases](https://github.com/lgg/youtube-transcript-mobile/releases) and allow installation from that source if prompted. In Obtainium, add `https://github.com/lgg/youtube-transcript-mobile` and select the Android APK. The application ID is `io.github.lgg.youtubetranscript`. Releases are regular stable Android releases; iOS is planned, not shipped.

## Providers

| Provider | Requirements |
| --- | --- |
| TubeTranscript.com | Experimental web endpoint, no key; may stop working |
| YouTube Transcript AI | Personal API key |
| YTTranscript.ai | Personal API key, API-enabled plan |

Select and configure providers in Settings. There is no automatic fallback or hidden key. See [provider contracts](docs/providers.md).

## Development

```text
android/   Kotlin, Jetpack Compose, Android resources, tests
docs/      shared documentation and contracts
.github/   Android release workflow
```

JDK 17 and Android SDK 35 are required. From `android/`:

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

On Windows use `gradlew.bat`. The wrapper pins Gradle 8.11.1. See [contributing](CONTRIBUTING.md), [release setup](docs/releases.md) and [privacy](docs/privacy.md).

The desktop companion is [Flow Launcher YouTube Transcript](https://github.com/lgg/Flow.Launcher.Plugin.YouTubeTranscript).
