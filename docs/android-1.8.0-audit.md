# Android 1.8.0 — issue #35 verification scope

## Settings inventory

| Area | Retained functionality / destination |
| --- | --- |
| General | App language (system or supported locale), guide, permissions/launcher diagnostics, history/trash retention, app version, GitHub and privacy |
| Appearance | Theme, built-in/custom app name, built-in/custom icon, personal shortcut, tab bar, labels, order, visibility, reset |
| Features | Clipboard auto-paste and dependent auto-fetch, automation links, shares, copy, callbacks, trusted callers, background mode, plugin support, token and revocation, quick tile, widget and shortcut |
| Providers | Active profile/presets, creation/rename/deletion, chain enable and timeout, ordering/addition/removal, provider details and credentials, custom HTTPS providers and their existing editor |

Search indexes supported device locales plus the resolved application locale, using cached normalized terms. Results retain tab context and expose independent switches; other settings navigate to their group or detail screen. No settings storage keys were intentionally removed. Navigation preferences have independent persistent bar/label flags and a minimum of two selected tabs when the bar is shown.

## Functional review

- Default destinations and ordering remain unchanged. With the bar hidden, the main header provides history and settings; Guide is available in General. With individual tabs hidden, destination fallback routes remain available. Reorder includes both drag and button alternatives.
- Foreground clipboard checks are bounded to lifecycle/focus events, including a deferred check when busy. Manual drafts and consumed clipboard contents are protected.
- The transcript keeps the centered initial layout, with explicit paste, refresh, segmented format selection, grouped copy/save/share actions, and a distinct unavailable or uncertain timed state. No fabricated timed content and no automatic scrolling were added.
- Automated tests cover navigation invariants, search normalization/locale filtering, clipboard decisions and timestamp availability. Gradle compilation, unit tests and Android lint are required before publication.

## Acceptance boundaries

Static source/layout review is not a substitute for a physical device visual or clipboard integration test. Live Android/MIUI, TalkBack, launcher behavior, portrait/landscape, enlarged font, real provider responses and Obtainium installation must not be reported as verified without direct evidence. Existing release signing generates disposable certificates; an in-place update from a different certificate is not possible. Export data before any manual reinstall; never uninstall automatically. The application ID and existing stable Android Obtainium selection rules remain unchanged. iOS files, build recipe and release remain unchanged.
