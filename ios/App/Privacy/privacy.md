# Privacy

## Requests and providers

YouTube Transcript Mobile has no account, advertising, analytics SDK or project-operated backend. The app does not collect or transmit diagnostic logs, crash reports, analytics or telemetry.

A transcript request sends the validated public video ID or canonical URL to the selected provider, together with that provider's own API key if required. Sequential fallback sends the video reference to each configured provider attempted until a result succeeds. Providers have their own privacy policies and may cache results or maintain public archives. Do not submit private or sensitive video links. Testing a custom provider explicitly sends the chosen video reference; it does not save the test transcript. Custom endpoints and response mappings are stored locally; avoid credentials in endpoint URLs. The app does not send one provider's key to another provider.

If a fresh usable video title is unavailable, the main app can request public YouTube oEmbed metadata using only the video reference, without provider credentials. This lookup is independent of transcript retrieval.

## Local data and credentials

Settings, transcripts, video identifiers, providers, retrieval dates and automatic and manually edited titles are stored in app storage. API keys are stored separately: encrypted with Android Keystore or in iOS Keychain. Saved keys can be replaced or removed. Android excludes app data from backup and device transfer; iOS data is subject to the system's backup and file protection behavior.

Deleted history remains in local Trash until restored, permanently removed or individually expired. Retention defaults to 30 days and can be set to 7, 90 days or Never. Cleanup runs while the app is open. Unreadable history is not overwritten by ordinary operations.

## Clipboard, files and sharing

Optional clipboard inspection runs on the active Transcript screen, subject to system focus and paste permissions; explicit Paste also reads the clipboard. Only validated YouTube references are used for retrieval. Automatic retrieval and automatic result copying are separately controlled in Settings. Copying places transcript text in the system clipboard, where other permitted apps may read it.

Saving creates a TXT file at a location you select. Sharing creates a temporary file for the selected receiving app; the receiving app controls its own copy. Temporary share files are cleaned during later use. The app does not request broad file access.

## Automation and platform integrations

External automation channels are opt-in. Enabled channels may send validated requests to configured providers and return results to authorized callers or explicitly trusted callback URLs. Exact destination validation applies to trusted callbacks; system callback routes are separately controlled where supported. Requests opting out of history are not saved to history. Automation output may be copied to the clipboard when enabled.

On Android, local automation IPC and activity-result calls require a revocable access token. Supported plugin hosts require explicit authorization; long results may use read-only descriptors or temporary read-granted files. Temporary foreground-service permissions support enabled automation jobs; there is no permanent listener or network server. Selected custom icon images are reduced and stored locally, not sent to providers; a personal shortcut passes its icon to the launcher only when requested.

On iOS, native Shortcuts actions require activation in the main app. The Share Extension has independent retrieval and auto-fetch settings and uses public keyless providers rather than accessing main-app keys. With a supported App Group, it writes a protected local result envelope for the app to import; otherwise a user may export and import a JSON history file containing the transcript and its metadata. Pending history-enabled jobs and callback metadata are persisted locally to allow retry; execution is subject to OS suspension. Background results do not replace the foreground transcript. A configured completion shortcut receives status metadata and may receive text via the clipboard if enabled. Optional shortcut signing may send the bundled icon and configured launch URL, not history or provider keys. Custom local network providers may require iOS local network permission.
