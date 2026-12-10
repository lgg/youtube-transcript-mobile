# Provider contracts

The Android client implements the hosted caption adapters from the desktop project's documented contracts. It does not ship a gateway, speech engine, FFmpeg or yt-dlp. A provider is chosen explicitly; no automatic fallback. All requests use HTTPS, with redirects and cookies disabled. The response is limited to 8 MiB, and requests time out after 90 seconds.

- **TubeTranscript.com:** experimental POST `https://yt-to-text.com/api/v1/Subtitles`, body `{"video_id":"ID"}`, public routing headers `x-app-version: 1` and `x-source: tubetranscript`. READY response includes `data.transcripts` segments with text `t` and start/end seconds `s/e`. A returned nonblank video identity must match. No browser cookies or bypass mechanisms.
- **YouTube Transcript AI:** GET `https://youtube-transcript.ai/transcript/ID.txt`, personal Bearer key. Markdown header and matching source URL followed by timestamped paragraphs.
- **YTTranscript.ai:** POST `https://yttranscript.ai/api/v1/transcripts`, personal Bearer key, body `{"ids":["ID"]}`. Matching video entry contains transcript segments with text and optional offsets in seconds. If timing is absent or invalid, only plain text is available.

Programmatic access may require a paid plan. Live availability and user-specific API credentials must be verified on a device; fixture tests validate parsing and request construction only. Never commit or distribute personal keys. Provider terms and availability may change independently of this app.
