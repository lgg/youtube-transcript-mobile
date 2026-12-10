# Android design review — 1.0.0 candidate

Method: Impeccable 4.13.1 (native audit, critique rubric, Android, polish, operate, craft floor) and Android Material/Compose accessibility guidance. This is a source review, not a visual or device pass. No Android emulator or real-device screenshots were available at the time of this review.

## Direction

Native Material 3 utility, not a promotional screen. Retain the quiet blue/neutral light and dark schemes, system type, standard navigation and controls. The task is to get text and use it, not to showcase chrome. Avoid decorative cards, gradients, hero labels, gratuitous animation, and redundant actions.

## Findings and changes

| Priority | Finding | Source change |
| --- | --- | --- |
| P1 | The result was buried below the full input form | Collapse source controls after retrieval, allow explicit editing and refresh; title and copy action lead the reader |
| P1 | Three full-width actions competed with the transcript | One filled primary copy action and two wrapping secondary actions |
| P2 | History repeated large cards and two buttons per item | Native clickable list rows, dates, preview, contextual deletion, confirmation |
| P2 | Reader heading used a decorative eyebrow | Remove redundant label and use a semantic heading |
| P2 | Settings need clear reading order and accessible group headings | Semantic headings and consistent native controls |
| P2 | Long labels, narrow devices and keyboard | Bounded content width, wrapping action rows, scroll and IME insets, default scalable Material typography |

## Acceptance

Source-level review: native controls, hierarchy, localization parity and error paths improved. Not a substitute for rendering. Before calling the UI polished on devices, inspect the installed preview at phone/tablet widths and both orientations, with large font scale, TalkBack, light/dark, Russian/English. Exercise cold launch, Share, clipboard, Quick Settings, widget, every provider with appropriate credentials, history/search/delete, refresh/cancel, paging and copy/share/export. No claim of device, contrast-runtime, performance or live-provider acceptance until actual observations exist.

## 1.1.0

Impeccable native audit / polish: remove blue roles from Material, XML theme, widget and icon assets; use charcoal, off-white and neutral gray, reserving red for errors. Replace long settings scroll with an ordered menu: appearance and language, quick access, providers, about. Main-screen provider errors navigate directly to provider settings. Presets and custom display name persist; launcher aliases support three built-in icons, custom image supports widget and pinned shortcut. The Android package and signing certificate are preserved for update continuity. Source review only: device screenshots and launcher-specific behavior still require verification.

The separate settings routes are reviewed for Back, localization, touch targets, bounded content width and scrolling. History rows now keep separators inside a single compact group rather than inheriting the outer section spacing. Custom image decoding is limited to 8 MB input and a 192-pixel private output. No new dependencies introduced.

## 1.2.0 — follow-up to Redmi device review

Separate appearance name/icon routes and provider detail routes; reduce section spacing; show invalid URL feedback inline; distinguish timestamps typographically without changing exported text. Add permissions diagnostics with launcher support and counts, Xiaomi instructions and return-to-screen refresh. Use a short-lived stable launcher forwarding activity to decouple alias changes from the main task; Xiaomi-specific restart remains a device acceptance item. Metadata title lookup is best-effort, independent of transcript retrieval. Verify on real hardware after release.

## 1.2.1 source audit

Protect unreadable history, avoid stale search results, persist entry generation across process restoration, reuse known titles, update existing personal shortcuts without creating new ones, and expose direct quick-access actions and distinct Xiaomi/system settings links. No new dependencies or permissions. Real-device acceptance remains required for MIUI launcher behavior.
