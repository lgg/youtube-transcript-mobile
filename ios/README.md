# iOS

Native SwiftUI app for iOS 16+ on arm64 devices. Foundation-based provider contracts, local history, Keychain credentials, configurable fallback, text and timed results, TXT export, system/light/dark appearance and English/Russian localization. The 1.0.2 update adds named fallback profiles, a clipboard opt-out, stale-request cancellation, bounded network responses, stronger provider validation, shortcut export state fixes and history recovery. The explicit provider catalog, custom endpoints and setup guide remain available.

Build and test on a standard GitHub-hosted macOS runner. Locally with Xcode: `bash scripts/ios-ci.sh` from the repository root. The generated IPA is ad-hoc signed only, with no Apple distribution certificate, provisioning profile or privileged entitlements. AltStore Classic / SideStore must re-sign it using your own Apple account.

## Install and receive updates

Open the [quick install page](https://lgg.github.io/youtube-transcript-mobile/) for direct AltStore Classic, SideStore and Feather links and the HTTPS JSON mirror. GitHub Pages is the primary catalog endpoint. If it is unavailable, the raw source URL remains a fallback.

The recommended method is to add the shared AltSource in AltStore Classic or SideStore under Browse → Sources → +, using this URL:

```text
https://lgg.github.io/youtube-transcript-mobile/altstore.json
```

[Raw JSON fallback](https://raw.githubusercontent.com/lgg/youtube-transcript-mobile/master/altstore.json)

You can then install the app from Browse and use My Apps to update it. Use the [One Click AltStore button](https://lgg.github.io/youtube-transcript-mobile/?install=altstore) or the direct links on the website; GitHub Markdown may sanitize custom-scheme hyperlinks. Direct source links for Safari:

- AltStore Classic: `altstore-classic://source?url=https://lgg.github.io/youtube-transcript-mobile/altstore.json`
- SideStore: `sidestore://source?url=https://lgg.github.io/youtube-transcript-mobile/altstore.json`

Feather and other compatible AltSource readers accept the same HTTPS JSON URL; Feather requires its own compatible signing certificate. No separate SideStore/Feather JSON is needed. AltStore PAL uses notarized distribution and is not supported.

Manual fallback: download the IPA from the stable iOS release in GitHub Releases, save it in Files, open AltStore Classic > My Apps > +, choose the IPA and follow the signing prompts. Enable Developer Mode if required. Refresh through your sideloading tool before the personal provisioning profile expires. AltStore PAL is not the arbitrary-IPA installer. Do not remove the previous installation when updating if you wish to preserve its local data.

Additional device acceptance is tracked in #32 and the 1.5.1 review in #30. The baseline [iOS 1.7.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/ios-v1.7.0) includes the automation additions and earlier review changes described below. Widgets, independent guest extension registration inside LiveContainer and provider-specific cooldowns remain unavailable. In 1.6.0 direct installations can retain the native Share Extension and Shortcuts action if the signer supports them. Android releases from 1.8.1 use a permanent signing identity; reinstall is only required when migrating from a different certificate. Third-party provider availability is not guaranteed.

## Automation and background requests

See the [step-by-step automation guide](../docs/automation.md) ([Русский](../docs/automation.ru.md)) for native Shortcuts, direct share extension, nested guest URL and completion callback configuration. Keep the extension when signing if the installer supports it; free profiles may limit the available app IDs and entitlements. The extension runs independently with keyless public providers and its own opt-in settings; the main app action uses the configured provider profile and history. No private API or paid membership is required by the app. Physical-device compatibility still needs acceptance.

## 1.5.1 review changes

Default tab order: Guide, Transcript, History, Settings; Transcript remains the default screen. Settings has General, Appearance, Features and Providers with global search. Appearance → Navigation controls order, visibility, labels and the entire tab bar; alternative navigation remains available. About shows the marketing version without the internal build number and a GitHub star link.

Under Settings → Quick access, automatic paste detects a new YouTube clipboard link when the Transcript tab is active, including when a previous link or result is still displayed. A distinct video replaces the input and cancels superseded work. Enable **Automatically get transcript after pasting** (off by default) to submit the validated link to the configured providers after iOS allows paste. This does not bypass Apple's clipboard permissions. Repeated observations of the same clipboard revision or current video do not start another request. Clearing the link suppresses the current clipboard revision until it changes. Incoming explicit deep links still prefill without automatically requesting a transcript.

History provides an instant plain-text copy button, a text preview, and a red swipe-to-Trash action. Deleted entries can be restored or permanently removed; emptying Trash requires confirmation. Settings → General → History offers 7, 30 (default), 90 days or Never. Retention is counted from each deletion timestamp, with cleanup on launch/foreground and while the app is active, not by a global monthly reset. Existing history is migrated into a single atomic archive; ordinary operations never overwrite an unreadable history file. Restoring a trashed entry for a video/provider already present retains the newer active transcript.

## Provider settings

All 18 built-in provider adapters are present; the recommended chain contains 10. The other six keyless adapters and two personal-key adapters remain visible in Available providers even when the chain is full. Remove one active entry to make room. Use the Edit button or up/down controls to change priority. Save, rename, select or remove up to 20 named fallback profiles; existing settings migrate to a default profile. In fallback mode, the timeout applies independently to each attempted provider (10–90 seconds); single-provider mode retains the existing fixed 90-second limit. Disabling or removing an API-key provider from the chain does not erase its Keychain entry. Tap the API/key control to manage it explicitly.

### Custom / self-hosted API

Create a profile under Settings → Custom providers. Use a URL endpoint that responds synchronously to a GET query parameter or POST JSON field containing either the video ID or the full canonical YouTube URL. Configure the parameter name and output format:

- JSON string at a dot-separated field path (e.g. data.transcript), or a root string using an empty path.
- JSON array of segment objects, with configurable text and start-time fields (seconds). Missing or invalid timing produces plain text only.
- Plain text with Content-Type: text/plain.

For an authenticated API, configure a header name and optionally a Bearer prefix. Enter the key in the secure field; it is stored in Keychain, not in the endpoint or preferences. Do not put credentials in the endpoint URL. HTTPS is required for credentials and external hosts. Local unqualified names, .local names and private IP addresses may use HTTP without credentials, subject to iOS local-network permission and ATS. Self-signed HTTPS certificates must be trusted by iOS; this app does not bypass TLS validation. No redirects are followed. Test connection with a YouTube link before adding to the active chain.

A specific third-party API is compatible only if its request and response match this contract; asynchronous transcription jobs, multipart uploads and proprietary streaming protocols are not supported by this generic adapter. No specific Vice/Vibe integration has been verified.

## Guide: Home Screen and sharing

Open the Guide tab and select direct installation or LiveContainer. TestFlight/App Store distribution is not currently offered.

### Direct installation

For a separate Home Screen icon, create an Apple Shortcut with Open App → YouTube Transcript, then Add to Home Screen; export the bundled icon from the Guide if desired.

For sharing a video: create a shortcut, enable Show in Share Sheet, receive URLs or Text. Use URL Encode on Shortcut Input; append the encoded input to `youtubetranscript://transcript?url=` and use Open URLs. The app validates the URL and prefills the input by default. Enable automatic deep links in Settings to retrieve immediately; explicit request options can override the default within the enabled channel.

### LiveContainer

Follow [LiveContainer’s official Home Screen guide](https://livecontainer.github.io/docs/guides/add-to-home-screen). Hold the guest app and copy its launch URL for the intended container; paste it in the Guide. Use LiveContainer's Launch App action if installed, or Open URLs, then Add to Home Screen with the saved app icon. The guide preserves the actual launch parameters rather than guessing container identifiers.

If the host's Share Extension is installed, share a YouTube URL to LiveContainer and select the guest. Alternatively, create a Share Sheet shortcut with the following actions:

1. Receive URLs or Text. URL Encode the Shortcut Input.
2. Build the guest link using the prefix above and the encoded input.
3. Base64 Encode the entire guest link without line breaks; URL Encode the Base64 result.
4. Append to the launch prefix copied from the Guide (ending in open-url=) and Open URLs.
5. Test using the Guide's test-link builder. If your LiveContainer version does not forward guest URLs, use Copy to Clipboard then Open URLs with your original launch link, and paste in the guest if iOS asks.

The native host extension and cold/warm launch forwarding require real-device verification on the installed LiveContainer version. Guest extensions generally cannot register separately inside LiveContainer. The 1.6.0 IPA includes a separate native Share Extension for compatible direct signing, not an independently registered LiveContainer guest extension. Signed Shortcuts are generated through optional Shortcuty signing below; unsigned file import is not promised. The in-app guide supplies exact copyable parameters, test links, the exported 1024px PNG icon and manual setup without a paid developer account. See [Apple Shortcuts input types](https://support.apple.com/guide/shortcuts/input-types-apd7644168e1/ios) and [Apple shortcut signing](https://support.apple.com/guide/shortcuts-mac/apd455c82f02/mac).

### Optional ready-made shortcuts

The Guide can generate a Home Screen or Share Sheet workflow for the selected installation method and request a signed .shortcut file from [Shortcuty](https://sign.shortcuty.app/). The explicit confirmation discloses that the generated workflow contains the configured LiveContainer launch URL and container identifier, if any; it does not send keys, history, transcripts or video links. The app checks returned format, signing mode, byte length and SHA-256 digests before making the file available to export. Save it to Files, open it in Shortcuts and add it. The 1.5.1 builder optionally embeds a 256px PNG in the workflow's legacy WFWorkflowIconImageData field before signing. This is experimental: current iOS may ignore the image when adding a Home Screen shortcut. Disable the option and regenerate if signing or importing fails; the separate 1024px icon export remains the fallback. No Apple account is needed for this optional service; manual setup remains available if signing is unavailable. Actual import and share forwarding on a physical iPhone still need acceptance testing.


## iOS 1.9.0: concurrent jobs and history handoff

When a new video replaces an active request, the old job remains in History and completes independently. Up to three requests run at once; additional jobs wait in a bounded queue. Unfinished saved jobs can restart when the app is launched again; iOS may suspend or terminate background execution. Explicitly private (`save_history=0`) requests are not persisted. Detached explicit callbacks are offered in History for deliberate delivery, not automatically opened over a newer request.

The native Share Extension uses its existing public keyless providers. With an authorized common App Group it saves a protected transfer envelope, imported on the next app activation. Otherwise choose **Save history file** in the extension and then **History → … → Import shared transcript** in the main app. This fallback does not require the App Group capability.

The default release IPA intentionally has no mandatory App Group entitlement, preserving the existing personal signing path. For a compatible signer/provisioning profile that supports a common group, build with `YT_TRANSCRIPT_ENABLE_APP_GROUP=1 bash scripts/ios-ci.sh` (macOS, Xcode) and sign both the app and extension with the same authorized group from `ios/App/HistorySharing.entitlements`. The app recognizes the canonical group and its matching AltStore-style remap. A signer may remove or reject group capabilities; this is installer-specific and must be checked on a device. No private APIs or unsupported direct app launch from Share Extension are used.
