# Automation / Автоматизация — 1.9.0

This describes the published [Android 1.7.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.7.0) and [iOS 1.7.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/ios-v1.7.0) from [#32](https://github.com/lgg/youtube-transcript-mobile/issues/32). Automated build and package verification passed; the owner confirmed basic Android/iOS operation. Additional integration acceptance remains in #32. Все каналы добровольные; включите нужные в Settings / Настройки → Features / Automation on iOS, or Automation on Android. No local HTTP server or persistent background daemon is required.

[Русская пошаговая инструкция](automation.ru.md)

## Choose an automation method

| Method | Where work happens | How the caller receives text |
| --- | --- | --- |
| Android Tasker / MacroDroid action | Temporary background/foreground service; app screen need not open | Host variable or full UTF-8 content URI |
| Android authenticated Messenger IPC | Bound service while a trusted client is connected | Messenger response or read-only file descriptor |
| Android activity result | Temporary visible activity | Activity result or read-granted content URI |
| Direct iOS Shortcuts action | System-managed App Intent, without opening the main app when the OS permits | Text value for the next action |
| Direct iOS Share Extension | Share sheet, independent of the main interface | Copy full text, or return text to a compatible host |
| Deep links on either platform | Main app opens and processes the request | UI, optional clipboard, or trusted callback |
| LiveContainer guest | Host opens the selected guest; not a headless service | Optional clipboard/callback/completion shortcut |

Background means an on-demand request, not a persistent server, clipboard watcher, or guaranteed execution after termination. Android may show a temporary notification. iOS can limit or cancel execution; a native action is different from opening a guest through a URL. The app retrieves existing captions, not audio transcription. Actual provider availability varies. Advanced integration and installer acceptance is tracked in [#32](https://github.com/lgg/youtube-transcript-mobile/issues/32); stable releases do not depend on a separate release channel.

## Quick setup: Android

1. Open Settings → Automation. For ordinary sharing enable **Automatically process shared links**; for custom URLs enable **Automatically process deep links**. Enable **Allow automatic result copy** only if you want results placed on the clipboard.
2. In YouTube choose Share → YouTube Transcript Mobile. With sharing enabled, a valid input starts retrieval. Without it, the input is prefilled and you can press Get transcript yourself. Use the same app's provider or fallback-profile settings.
3. For an automated host workflow, enable Tasker/MacroDroid actions in Automation. In Tasker create a task, add a plugin action and select Get YouTube Transcript. In MacroDroid add a Locale/Tasker plugin action if the installed host exposes it, then choose the same plugin. Enter a YouTube URL, ID or host-variable expression supported by the host; save the plugin configuration. Start with a literal URL, then substitute a host variable.
4. Configure the host to wait for completion. Consume %transcript in the next action if present. For a long result, use the host's supported content-URI/file reading action with %transcript_uri instead of assuming it contains text. Check %errmsg/error and the host's action status before proceeding; do not use a fixed sleep as completion detection. Android background-start restrictions or an unsupported host callback may prevent execution.
5. For a trusted custom Android client, enable authenticated background requests and reveal the access token. Use the Messenger protocol below to send a request and await the response without opening the main app. For a visible flow returning to the calling app, use Activity Result instead. Revoke configured actions or rotate the access token when needed. Do not share the token in public scripts, logs or URLs.

## Quick setup: direct iOS

1. Install the stable IPA with a compatible personal signer. Keep the Share Extension if the signer supports embedded extensions. Open YouTube Transcript Mobile once and configure a working provider or profile.
2. In Settings → Automation enable **Allow native Shortcuts actions**. In the Shortcuts app create a shortcut named Get transcript. In its details enable Show in Share Sheet, and accept URLs or Text.
3. Add the app action **Get YouTube Transcript**, assigning Shortcut Input to its YouTube URL or video ID field. Choose Plain text, Timestamped text or JSON, Save to history, and optionally a provider OR a profile. Leave both selectors empty to use the current app configuration. The timeout defaults to 90 seconds; iOS may impose a shorter execution limit.
4. Add Show Result, Copy to Clipboard, Save File, or another text-consuming action after the app action. This uses the returned value directly, not the clipboard or an arbitrary timer. Run once from Shortcuts with a known video, then use YouTube → Share → your shortcut. A direct native action can complete without opening the app UI, subject to system policy and signer registration. If the action is missing, verify signing and action registration; use the deep-link route below instead.
5. For the native Share Extension, select YT Transcript / the app in the system Share sheet if available. Enable retrieval in that extension, optionally enable automatic retrieval on share, and use Copy full transcript or Return text after completion. The extension has its own settings and uses public keyless providers, without the app's provider keys. With a signer-authorized common App Group, results are imported into app history; otherwise use Save history file and History → Import shared transcript. Return text works only in hosts accepting a returned item; Copy full transcript is the explicit clipboard route.

## Quick setup: LiveContainer

1. Open the desired guest/container, then copy its actual launch URL using LiveContainer. In the guest Guide select LiveContainer and enter that URL.
2. Enable automatic deep links in the guest; enable automatic shared-link handling as well if using the host Share Extension. For clipboard results enable automatic result copy. In Guide generate the Share Sheet shortcut with automatic processing enabled, then add/import it using the offered signing route, or follow the manual actions in the Guide. Use the shortcut from YouTube Share.
3. To return to a specific app, create another Shortcut with a distinct name (for example Transcript finished). Configure it to read the incoming JSON status, read clipboard only for success with transport=clipboard, then optionally Open App targeting your chosen app. In guest Settings → Automation enable trusted result callbacks, enter the exact completion shortcut name, and enable automatic copying if you need text via clipboard. Test without a fixed delay. A named completion shortcut is not guaranteed to resume the original shortcut or restore its previous screen.
4. A guest deep link opens the guest; it does not offer a guaranteed hidden native App Intent. Use the direct iOS installation for the native result-returning Shortcuts action. If your host cannot forward the URL, use the Guide's clipboard/manual launch fallback.

## Copyable link examples

Use a launcher or an automation action that opens custom URLs; browsers and messengers may refuse to make them clickable.

```text
youtubetranscript://transcript?url=dQw4w9WgXcQ
youtubetranscript://transcript?url=dQw4w9WgXcQ&auto=1&copy=1&format=text
youtubetranscript://transcript?url=https%3A%2F%2Fyoutu.be%2FdQw4w9WgXcQ&auto=1&format=timed&timeout=60
youtubetranscript://transcript?url=dQw4w9WgXcQ&auto=1&format=json&save_history=0&request_id=job-001
youtubetranscript://transcript?url=dQw4w9WgXcQ&auto=0&copy=0
```

These are sample video inputs, not guarantees of caption availability. A disabled channel only prefills valid input; with that channel enabled, auto=0 waits for manual retrieval. Enabled automatic copying also applies when copy is omitted; copy=0 opts out. For callbacks the exact decoded destination must be authorized before the request can run. For example, if your own receiver really registers myworkflow://done, put that exact URL in the allowlist and append &x-success=myworkflow%3A%2F%2Fdone to the request. This is a placeholder for your own receiver, not an installed app. Callback URLs are limited to 8192 characters; long results should use a native result transport or explicit clipboard fallback.

## Link contract / Формат диплинка

```text
youtubetranscript://transcript?url=dQw4w9WgXcQ&auto=1&format=text
```

Use a YouTube video ID or percent-encoded YouTube URL. Supported options: auto, copy, format (text/txt, timed, json), timestamps, provider, profile, timeout (1–900 s), save_history, request_id, return_focus, x-success, x-error, x-cancel (callback aliases x-success). Choose either provider or profile. Unknown keys, duplicates and invalid values are rejected. A timed result requires actual timestamps. Neither a URL nor a share can silently enable a disabled channel.

Callback destinations must be explicitly trusted in settings. Callback query contains status, request_id if supplied, result on success, error on failure. The URL size is bounded. Do not send sensitive results to unfamiliar apps. Android and iOS can send transport=clipboard when automatic copying is enabled and a URL result is too long; otherwise retain the full transcript in the UI for manual copying or export. Android copying is bounded (400,000 UTF-16 code units); prefer the file-based transport for large automated results.

## Android

Enable background IPC for explicit integration. Bind to the exported AutomationService component in the installed app package and use Android Messenger: ComponentName("io.github.lgg.youtubetranscript.preview", "io.github.lgg.youtubetranscript.AutomationService"). The historical package ID is intentional and unchanged. FETCH (what=1) accepts a Bundle with token, request_id and url (plain YouTube input or complete deep link). CANCEL (what=2) accepts the same token and request ID and is restricted to the requesting UID. RESULT (what=3) returns status, request_id and either error or result; long output is in a read-only ParcelFileDescriptor under file, with UTF-8 byte size. Read and close the descriptor. history_saved is present when a save was attempted. Unbind on completion. Background calls do not copy, launch arbitrary callbacks or start a permanent service.

Tasker / MacroDroid: enable plugin actions, choose Get YouTube Transcript in the host's Locale/plugin action picker, set the link or host variable, save and execute. The host can replace the URL variable. Result variables: %transcript (short result), %transcript_uri (read-granted full file for long results), %transcript_size (bytes), %transcript_history_saved when available, %errmsg on failure. The host must support synchronous completion, and Android may require a temporary foreground notification. Revoke plugin configurations in settings when no longer trusted. A rejected background service start is an error, not a successful empty transcript.

## Android activity result

Start the explicit component (installed package io.github.lgg.youtubetranscript.preview, class io.github.lgg.youtubetranscript.AutomationResultActivity) with action io.github.lgg.youtubetranscript.GET_TRANSCRIPT using an Activity Result launcher, pass token and url. It requires the authenticated background channel to be enabled. It returns RESULT_OK with status, request_id, size, optional history_saved and result; long text is returned as Intent.data (read-granted content URI). Open and read the complete UTF-8 file. RESULT_CANCELED carries a machine-readable error or cancel status. The transient activity closes normally to return to its caller. Do not use NEW_TASK with an activity-result request.

## Direct iOS installation

Retain the Share Extension when signing if the installer supports it. In Shortcuts, enable the native Get YouTube Transcript action in app settings, pass the YouTube URL and optional provider/profile, output format (plain text, timestamped text or JSON), timeout and history settings. The action returns text to the calling workflow. The system can execute it without the main app interface, subject to iOS execution limits. A Share Extension operates separately and currently retrieves captions with public keyless providers; it cannot assume access to main-app credentials or open the containing app using private APIs. It offers copying and returning text to the host where supported, with separate extension-local retrieval and automatic retrieval switches.

## LiveContainer

Copy the real guest launch URL from the selected container. The in-app Guide creates a share-sheet shortcut that URL-encodes the video, constructs the guest URL, Base64-encodes that complete URL, URL-encodes the Base64 and appends it to the host launch URL as open-url. Use LiveContainer Launch App when its extension is available, otherwise Open URLs. Preserve bundle-name and container-folder-name. For host Share Extension select the guest and enable automatic shared-link handling. The host forwards a web URL (or a file), not arbitrary plain text; use the generated Share Sheet shortcut for text containing a video link. Guest actions and native share extension cannot be assumed to be registered as independent system actions.

Return options, in descending preference:

1. Explicit trusted x-success/x-error/x-cancel callback. If using a Shortcuts Open X-Callback URL action with a direct install, enable scoped system callbacks and test the actual callback URL pattern. For LC the callback must be inside the encoded guest request, not appended only to the outer launch URL.
2. On iOS 18.2+, attempt Get Current App before opening the guest, and Open App only after confirmed completion and if the same shortcut actually resumes. The current app may be Shortcuts itself. Do not use a fixed delay as completion detection.
3. Create a separate named completion shortcut with an Open App action targeting your preferred app; enter its exact name in app settings and enable callbacks. The completion shortcut receives JSON status, request_id, transport. When transport=clipboard, read the full text from clipboard. Otherwise do not assume there is copied text. This fallback works with an explicit destination rather than universal previous-app restoration.
4. Copy/export manually if no return method succeeds. No forced process termination.

## Acceptance / Проверка

Before calling an integration supported, verify it on the target device and installer: cold/warm launch, invalid input, disabled channels, callback allowlist, multiple containers, cancellation, timeout, failure, long output and concurrent requests. Inspect the built APK/IPA, native action metadata, extension signing, search labels and installer catalogs. See [metadata audit](metadata-audit.md).

## Русский: быстрый старт

1. В настройках включите нужный канал автоматизации, отдельно разрешите автокопирование и доверенные callback при необходимости.
2. Android: для Tasker/MacroDroid выберите действие получения транскрипции, задайте ссылку или переменную. Для прямого IPC/Activity получите токен в настройках. Не передавайте токен недоверенным приложениям. Длинный результат приходит файлом, а не обрезанным текстом.
3. iOS напрямую: включите нативное действие Команд, выберите «Получить транскрипцию YouTube» и используйте возвращённый текст следующим действием. Расширение «Поделиться» работает с общедоступными провайдерами и имеет собственные настройки.
4. LiveContainer: скопируйте URL запуска нужного контейнера в Guide, создайте команду для меню «Поделиться» или выберите гостя в расширении самого LC. Для возврата задайте доверенный callback либо команду завершения с действием «Открыть приложение». Скопированный результат передаётся только при отдельном разрешении. На iOS 18.2+ можно проверить сценарий определения текущего приложения перед запуском; универсальный возврат к предыдущему экрану не гарантируется.
5. Проверьте тестовую ссылку в Guide; при ошибке используйте ручное копирование/экспорт. Сценарии, зависящие от подписи и версии iOS/LC, требуют проверки на устройстве.
