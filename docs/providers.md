# Provider contracts

The Android client ports the three hosted caption adapters from [Flow Launcher YouTube Transcript](https://github.com/lgg/Flow.Launcher.Plugin.YouTubeTranscript/tree/master/src/Core). Desktop-only audio extraction and user-operated speech endpoints are deliberately excluded. It does not ship a gateway, speech engine, FFmpeg or yt-dlp. A provider is chosen explicitly by default. The opt-in ordered fallback chain tries at most ten configured providers, 30 seconds per attempt, stopping at first successful transcript. All requests use HTTPS, with redirects and cookies disabled. The response is limited to 8 MiB, and requests time out after 90 seconds.

- **TubeTranscript.com:** experimental POST `https://yt-to-text.com/api/v1/Subtitles`, body `{"video_id":"ID"}`, public routing headers `x-app-version: 1` and `x-source: tubetranscript`. READY response includes `data.transcripts` segments with text `t` and start/end seconds `s/e`. A returned nonblank video identity must match. No browser cookies or bypass mechanisms.
- **FreeTranscriptAPI:** experimental keyless GET `https://api.freetranscriptapi.com/v1/transcript?video_url=ID`; documented JSON `transcript` array (`text`, `start`, `duration`), title and language. Documented 20 requests/hour/IP, subject to global limits. No identity in documented response; optional returned identity is checked. Live device verification pending. [Reference](https://freetranscriptapi.com/docs).
- **YouTube Transcript AI:** GET `https://youtube-transcript.ai/transcript/ID.txt`, personal Bearer key. Markdown header and matching source URL followed by timestamped paragraphs. Invalid or descending timing disables timestamped copying without discarding valid plain text.
- **YTTranscript.ai:** POST `https://yttranscript.ai/api/v1/transcripts`, personal Bearer key, body `{"ids":["ID"]}`. Matching video entry contains transcript segments with text and optional offsets in seconds. If timing is absent or invalid, only plain text is available.

Programmatic access may require a paid plan. Live availability and user-specific API credentials must be verified on a device; fixture tests validate parsing and request construction only. Never commit or distribute personal keys. Provider terms and availability may change independently of this app.

Timestamped text is omitted if it would exceed the per-transcript limit while the plain text remains usable. The client never invents missing timestamps.

## Provider expansion research

See [hosted provider research and next-release plan](research/hosted-transcript-providers.md), including the A-tier integration queue and proposed sequential fallback mode. These are planned capabilities, not current app behavior. Tracking: [#13](https://github.com/lgg/youtube-transcript-mobile/issues/13), [#14](https://github.com/lgg/youtube-transcript-mobile/issues/14).
