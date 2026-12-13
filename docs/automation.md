# Automation / Автоматизация — 1.6.0

This describes the development branch for [#32](https://github.com/lgg/youtube-transcript-mobile/issues/32), not a published release. Device and build acceptance are pending. Все каналы добровольные; включите нужные в Settings / Настройки → Automation / Автоматизация. No local HTTP server or persistent background daemon is required.

## Link contract / Формат диплинка

```text
youtubetranscript://transcript?url=dQw4w9WgXcQ&auto=1&format=text
```

Use a YouTube video ID or percent-encoded YouTube URL. Supported options: auto, copy, format (text/txt, timed, json), timestamps, provider, profile, timeout (1–900 s), save_history, request_id, return_focus, x-success, x-error, x-cancel (callback aliases x-success). Choose either provider or profile. Unknown keys, duplicates and invalid values are rejected. A timed result requires actual timestamps. Neither a URL nor a share can silently enable a disabled channel.

Callback destinations must be explicitly trusted in settings. Callback query contains status, request_id if supplied, result on success, error on failure. The URL size is bounded. Do not send sensitive results to unfamiliar apps. iOS clipboard fallback sends transport=clipboard when enabled; otherwise retain the full transcript in the UI for manual copying or export.

## Android

Enable background IPC for explicit integration. Bind to the exported AutomationService component in the installed app package and use Android Messenger. FETCH (what=1) accepts a Bundle with token, request_id and url (plain YouTube input or complete deep link). CANCEL (what=2) accepts the same token and request ID and is restricted to the requesting UID. RESULT (what=3) returns status, request_id and either error or result; long output is in a read-only ParcelFileDescriptor under file, with UTF-8 byte size. Read and close the descriptor. history_saved is present when a save was attempted. Unbind on completion. Background calls do not copy, launch arbitrary callbacks or start a permanent service.

Tasker / MacroDroid: enable plugin actions, choose Get YouTube Transcript in the host's Locale/plugin action picker, set the link or host variable, save and execute. The host can replace the URL variable. Result variables: %transcript (short result), %transcript_uri (read-granted full file for long results), %transcript_size (bytes), %transcript_history_saved when available, %errmsg on failure. The host must support synchronous completion, and Android may require a temporary foreground notification. Revoke plugin configurations in settings when no longer trusted. A rejected background service start is an error, not a successful empty transcript.

## Direct iOS installation

Retain the Share Extension when signing if the installer supports it. In Shortcuts, enable the native Get YouTube Transcript action in app settings, pass the YouTube URL and optional provider/profile, timestamps, timeout and history settings. The action returns text to the calling workflow. The system can execute it without the main app interface, subject to iOS execution limits. A Share Extension operates separately and currently retrieves captions with public keyless providers; it cannot assume access to main-app credentials or open the containing app using private APIs. It offers copying and returning text to the host where supported.

## LiveContainer

Copy the real guest launch URL from the selected container. The in-app Guide creates a share-sheet shortcut that URL-encodes the video, constructs the guest URL, Base64-encodes that complete URL, URL-encodes the Base64 and appends it to the host launch URL as open-url. Use LiveContainer Launch App when its extension is available, otherwise Open URLs. Preserve bundle-name and container-folder-name. For host Share Extension select the guest and enable automatic shared-link handling. Guest actions and native share extension cannot be assumed to be registered as independent system actions.

Return options, in descending preference:

1. Explicit trusted x-success/x-error/x-cancel callback. If using a Shortcuts Open X-Callback URL action with a direct install, enable scoped system callbacks and test the actual callback URL pattern. For LC the callback must be inside the encoded guest request, not appended only to the outer launch URL.
2. On iOS 18.2+, attempt Get Current App before opening the guest, and Open App only after confirmed completion and if the same shortcut actually resumes. The current app may be Shortcuts itself. Do not use a fixed delay as completion detection.
3. Create a separate named completion shortcut with an Open App action targeting your preferred app; enter its exact name in app settings and enable callbacks. The completion shortcut receives JSON status, request_id, transport. When transport=clipboard, read the full text from clipboard. Otherwise do not assume there is copied text. This fallback works with an explicit destination rather than universal previous-app restoration.
4. Copy/export manually if no return method succeeds. No forced process termination.

## Acceptance / Проверка

Before calling an integration supported, verify it on the target device and installer: cold/warm launch, invalid input, disabled channels, callback allowlist, multiple containers, cancellation, timeout, failure, long output and concurrent requests. Inspect the built APK/IPA, native action metadata, extension signing, search labels and installer catalogs. See [metadata audit](metadata-audit.md).
