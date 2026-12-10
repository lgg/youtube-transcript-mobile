# Changelog

## Android 1.0.0

- Initial native Android app, share target, Quick Settings tile and home screen widget.
- Three hosted caption providers with personal API keys where required.
- Plain and timestamped copying, local history, caching, refresh and deletion.
- Material 3 light/dark/system appearance and English/Russian resources.
- Explicit history and settings navigation, consistent theme colors and system-bar contrast.
- Strict response encoding, bounded parsing and matching in-memory/persisted history.
- Manual release workflow, paused by default, with a dedicated Windows runner only and signing verification.
- TXT export through the Android file picker, including long transcripts that exceed clipboard limits.
- Process recreation restores input and cached result; long text is readable in pages without truncation.
- API key replacement/removal without revealing stored secrets, explicit storage failures and export recovery.
- Explicit final verification and signed release pipeline; reuse successful checks for identical source trees.
- Adaptive launcher icon with themed icon support, page navigation and feedback for quick-access setup.
- Grouped settings, focused result actions with a format selector, searchable history with dates and delete confirmation, and native TXT sharing.
