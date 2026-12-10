<img src="docs/logo.svg" width="64" alt="YouTube Transcript Mobile">

# YouTube Transcript Mobile

Get a YouTube video's captions on Android and copy them as text, with or without timestamps.

[Releases](https://github.com/lgg/youtube-transcript-mobile/releases) · [Русский](docs/README.ru.md)

## How it works

1. Share a video from YouTube, or open the app using its Quick Settings tile, home screen widget or launcher icon.
2. Paste or confirm the video link, then choose a provider.
3. Get the transcript, read it in the app (including long transcripts), then copy the text, share it as a TXT attachment, or save it to a file.

History is saved locally and can be searched by title, video ID, provider or transcript text. The app supports Android 10+, English and Russian, and neutral light, dark or system appearance.

## Providers

| Service | Access |
| --- | --- |
| FreeTranscriptAPI | Experimental, no key; browser smoke passed |
| CleanTranscript | Documented TXT |
| TubeTranscript.com | Experimental, no key |
| YouTubeTranscript.co | Experimental JSON |
| TranscriptNote | Experimental JSON |
| YouTuTranscript | Experimental HTML |
| TranscribeYouTube | Experimental, no key; short browser smoke passed |
| YouTubeToTranscription | Experimental, no key; short browser smoke passed |
| ScribeCue | Experimental, short probe |
| YTTools.pro | Experimental, short probe |
| TranscriptYouTube | Experimental HTML |
| TubeScribeAI | Experimental, short probe |
| Chatzam | Experimental, EN request |
| CopyYouTubeTranscript | Archive only, SRT |
| DataToll | Experimental, no key; last live probe HTTP 503 |
| YouTube2Text | Experimental, no key; last live probe HTTP 503 |
| YouTube Transcript AI | Personal API key |
| YTTranscript.ai | Personal API key and API-enabled plan |

The app uses existing captions through the selected service. There is no project-operated server, audio extraction, local model or overlay; optional sequential provider fallback is available with named saved chains, per-source switches and configurable timeouts. The recommended ten-source keyless chain is ordered as the first ten rows of the table; select it in provider settings without modifying saved profiles. Personal-key providers appear last. Caption availability and provider terms may vary. [Provider contracts](docs/providers.md) · [Privacy](docs/privacy.md).

## Installation

Signed stable APKs are published in [Releases](https://github.com/lgg/youtube-transcript-mobile/releases); add this repository to Obtainium to install and update. Use stable releases. The original installed application ID is preserved; see [signing and update continuity](docs/releases.md).

## Development

JDK 17–26, Android SDK 36, Build Tools 36.0.0 and Gradle 9.6.0 are required. The app still targets SDK 35 and runs on Android 10+.

```sh
cd android
./gradlew --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

On Windows use `gradlew.bat`. The [release workflow](docs/releases.md) is paused by default and supports only explicitly authorized runs on the designated self-hosted Windows runner. CI uses existing installed tools and cached dependencies by default; only the owner's explicit opt-in allows project dependency downloads. It never installs SDKs or bootstraps Gradle. See [contributing](CONTRIBUTING.md).

Desktop companion: [Flow Launcher YouTube Transcript](https://github.com/lgg/Flow.Launcher.Plugin.YouTubeTranscript).


Appearance settings provide neutral light/dark themes, display names, alternate launcher icons and local custom-image shortcuts. The installed package ID is retained for seamless updates.
