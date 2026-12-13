# Privacy

No account, analytics SDK, project-operated backend or advertising. Android grants only INTERNET permission. Clipboard text is inspected in the foreground on app entry (optional) or explicit Paste; only a validated YouTube ID is used, not unrelated clipboard contents. The chosen provider receives the video ID (or canonical public watch URL) and its personal API key, if required. If the optional sequential strategy is enabled, each explicitly selected provider may receive the ID/URL, one after another until the first success. No provider receives another provider's credentials. The provider operates under its own privacy policy. YouTubeToTranscription documents temporary transcript caching. YouTube2Text offers a public transcript archive; avoid sending sensitive or non-public video URLs. The app does not fetch private or restricted video data.

Keys are encrypted using Android Keystore AES-GCM. Settings never display a previously saved key; you can replace or remove it. Only a validated video reference and export selection are restored after process recreation, not arbitrary draft text, the full transcript or credentials. Settings and cached transcripts are stored in private app storage; Android backup is disabled. Up to 50 transcripts and four million cached text characters are kept; the same bound applies to the visible history. Delete history in the app or clear application data to remove local records. Copying sends transcript text to the system clipboard, where Android and other permitted apps may access it.
Saving a TXT file writes the selected transcript to a location you choose through Android's document picker. The app does not request broad file access.

Cloud backup and device transfer exclude app data, including history and encrypted provider credentials; the older Android backup mechanism is disabled as well.

When you explicitly share a transcript, the app creates a temporary TXT file in its private cache and grants read access to the selected receiving app. Files older than 24 hours are cleaned on the next launch or share; Android may clear the cache earlier. The receiving app controls its own copy. No transcript is sent automatically.

Custom icon images are read only after the user selects one, reduced to a 192-pixel private PNG, and stored locally. No image is transmitted to transcript providers. The Android launcher receives the selected image only when the user requests a personal shortcut.

If a provider does not return a usable video title, the app requests public metadata from YouTube oEmbed for that video ID only, without sending provider credentials. This lookup runs separately from transcript retrieval; failure does not block the transcript. Existing records are enriched when opened.

Unreadable local history is not overwritten by ordinary operations; retry reading or explicitly confirm clearing it. Existing known video titles are reused across providers for the same video ID before contacting YouTube.

Additional providers receive only the public video ID or canonical URL. Some use a shared public cache or archive (notably TubeScribeAI and CopyYouTubeTranscript); do not submit private or sensitive content. No browser session, cookie, or personal key is sent to these new providers. Use only material you are authorized to retrieve.

Custom provider settings store endpoint and response mapping locally; optional API keys remain encrypted separately. Do not put credentials in the endpoint URL or query. Custom Android endpoints require trusted HTTPS, including LAN servers. Testing a connection explicitly sends the selected video ID or public URL to that endpoint without saving the returned transcript. The Guide uses a public test video URL for local forwarding/share testing, without automatically starting a transcript request.

## iOS 1.5.1 (pending release)

When enabled, clipboard inspection runs only with the Transcript tab active. The optional automatic retrieval setting is off by default; enabling it allows a newly validated public YouTube link to be sent to configured providers after iOS grants paste access. Unrelated clipboard content is not submitted. iOS Keychain credentials remain separate. History and Trash are stored together locally, protected by the app's file protection policy. Moving a transcript to Trash does not erase it until it is permanently deleted or its individual retention period expires (30 days by default). The user can restore entries or permanently clear Trash. Automatic cleanup occurs on launch or while active, not as guaranteed background execution. Optional Shortcuty signing may include the bundled application icon and configured launch URL; it never includes transcript history or provider credentials.
