# Automation / Автоматизация — 1.7.0

This describes the published [Android 1.7.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.7.0) and [iOS 1.7.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/ios-v1.7.0) from [#32](https://github.com/lgg/youtube-transcript-mobile/issues/32). Automated build and package verification passed; the owner confirmed basic Android/iOS operation. Additional integration acceptance remains in #32. Все каналы добровольные; включите нужные в Settings / Настройки → Automation / Автоматизация. No local HTTP server or persistent background daemon is required.

## Link contract / Формат диплинка

```text
youtubetranscript://transcript?url=dQw4w9WgXcQ&auto=1&format=text
```

Use a YouTube video ID or percent-encoded YouTube URL. Supported options: auto, copy, format (text/txt, timed, json), timestamps, provider, profile, timeout (1–900 s), save_history, request_id, return_focus, x-success, x-error, x-cancel (callback aliases x-success). Choose either provider or profile. Unknown keys, duplicates and invalid values are rejected. A timed result requires actual timestamps. Neither a URL nor a share can silently enable a disabled channel.

Callback destinations must be explicitly trusted in settings. Callback query contains status, request_id if supplied, result on success, error on failure. The URL size is bounded. Do not send sensitive results to unfamiliar apps. iOS clipboard fallback sends transport=clipboard when enabled; otherwise retain the full transcript in the UI for manual copying or export.

## Android

Enable background IPC for explicit integration. Bind to the exported AutomationService component in the installed app package and use Android Messenger. FETCH (what=1) accepts a Bundle with token, request_id and url (plain YouTube input or complete deep link). CANCEL (what=2) accepts the same token and request ID and is restricted to the requesting UID. RESULT (what=3) returns status, request_id and either error or result; long output is in a read-only ParcelFileDescriptor under file, with UTF-8 byte size. Read and close the descriptor. history_saved is present when a save was attempted. Unbind on completion. Background calls do not copy, launch arbitrary callbacks or start a permanent service.

Tasker / MacroDroid: enable plugin actions, choose Get YouTube Transcript in the host's Locale/plugin action picker, set the link or host variable, save and execute. The host can replace the URL variable. Result variables: %transcript (short result), %transcript_uri (read-granted full file for long results), %transcript_size (bytes), %transcript_history_saved when available, %errmsg on failure. The host must support synchronous completion, and Android may require a temporary foreground notification. Revoke plugin configurations in settings when no longer trusted. A rejected background service start is an error, not a successful empty transcript.

## Android activity result

Start the explicit AutomationResultActivity component with action io.github.lgg.youtubetranscript.GET_TRANSCRIPT using an Activity Result launcher, pass token and url. It requires the authenticated background channel to be enabled. It returns RESULT_OK with status, request_id, size, optional history_saved and result; long text is returned as Intent.data (read-granted content URI). Open and read the complete UTF-8 file. RESULT_CANCELED carries a machine-readable error or cancel status. The transient activity closes normally to return to its caller. Do not use NEW_TASK with an activity-result request.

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
