<div align="center">

<img src="logo.svg" width="128" alt="YouTube Transcript Mobile">

# YouTube Transcript Mobile

**Субтитры YouTube — в текст за пару нажатий**

Нативное мобильное приложение с таймкодами, локальной историей и гибкими цепочками провайдеров

[![Скачать APK](https://img.shields.io/badge/Android-Download%20APK-242424?style=for-the-badge&logo=android&logoColor=white)](https://github.com/lgg/youtube-transcript-mobile/releases/latest)
[![iOS Source](https://img.shields.io/badge/iOS-AltStore%20%2F%20SideStore-242424?style=for-the-badge&logo=apple&logoColor=white)](https://raw.githubusercontent.com/lgg/youtube-transcript-mobile/master/altstore.json)

[![Release](https://img.shields.io/github/v/release/lgg/youtube-transcript-mobile?label=release&color=555555)](https://github.com/lgg/youtube-transcript-mobile/releases/latest)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
![iOS preview](https://img.shields.io/badge/iOS-16%2B%20preview-8A8A8A?logo=apple&logoColor=white)
![Providers](https://img.shields.io/badge/providers-18-555555)
![Languages](https://img.shields.io/badge/languages-EN%20%7C%20RU-555555)

[Возможности](#возможности-android) · [Установка](#установка) · [Провайдеры](#провайдеры) · [Документация](#документация) · [English](../README.md)

</div>

---

## Возможности Android

- **Получение субтитров** по ссылке, ID видео или через меню «Поделиться» в YouTube.
- **18 провайдеров** — 16 без личного API-ключа и два с персональными ключами.
- **Гибкие цепочки** — именованные профили до 10 источников с заданным порядком, переключателями и таймаутами; остановка при первом валидном результате.
- **Просмотр и экспорт** — обычный текст, таймкоды при наличии, постраничный просмотр длинных транскриптов, копирование всего текста, отправка и сохранение TXT.
- **Локальная история** — поиск по названию, ID, провайдеру и тексту, повторный просмотр результатов.
- **Быстрый доступ** — буфер обмена, виджет, плитка в шторке и ярлыки.
- **Персонализация** — светлая, тёмная и системная темы, русский и английский языки, своё название и иконки приложения.

---

## Установка

**[Быстрая установка на телефон](https://lgg.github.io/youtube-transcript-mobile/)** — автоопределение платформы, добавление источника и ручная загрузка.

<details>
<summary>Открыть на телефоне / QR-код</summary>

<a href="https://lgg.github.io/youtube-transcript-mobile/"><img src="install-qr.svg" width="124" height="124" alt="QR-код быстрой установки"></a>

</details>

| Платформа | Статус |
| --- | --- |
| Android 10+ | [Доступен — подписанный APK](https://github.com/lgg/youtube-transcript-mobile/releases/latest) |
| iOS 16+ | [Доступна — Preview через AltStore / SideStore](#ios-через-altstore-classic--sidestore-рекомендуется) |

### iOS через AltStore Classic / SideStore (рекомендуется)

Один раз добавьте официальный источник: **Browse → Sources → +**, затем вставьте адрес:

```text
https://raw.githubusercontent.com/lgg/youtube-transcript-mobile/master/altstore.json
```

[Быстрая установка](https://lgg.github.io/youtube-transcript-mobile/) · [Открыть JSON](../altstore.json) · [Релизы iOS](https://github.com/lgg/youtube-transcript-mobile/releases?q=ios-v)

После этого приложение и новые версии доступны в каталоге без ручного скачивания IPA. Feather и другие клиенты с поддержкой AltStore Sources используют ту же ссылку. AltStore PAL не поддерживается. Продление личной подписи по-прежнему необходимо. Первый релиз — Preview; [инструкция и ограничения](../ios/README.md).

### Android через Obtainium (рекомендуется)

1. Установите [Obtainium](https://github.com/ImranR98/Obtainium).
2. Добавьте приложение по адресу репозитория:

   ```text
   https://github.com/lgg/youtube-transcript-mobile
   ```

3. Установите APK стабильного релиза. Obtainium сможет отслеживать обновления.

### Ручная установка

Скачайте подписанный файл `YouTubeTranscript-Android-<версия>.apk` из [последнего релиза](https://github.com/lgg/youtube-transcript-mobile/releases/latest) и откройте его на Android. При необходимости разрешите установку из этого источника. В релизе также доступна контрольная сумма SHA-256.

Для обновления устанавливайте APK поверх существующего приложения, чтобы сохранить историю и настройки.

---

## Как пользоваться

1. Поделитесь роликом из YouTube или вставьте ссылку в приложение.
2. Выберите провайдера либо откройте **Настройки → Провайдеры → Выбрать рекомендуемую цепочку** и включите последовательный режим.
3. Нажмите «Получить транскрипт», выберите формат текста и скопируйте, отправьте или сохраните результат.

Изначально используется ручной выбор. Рекомендуемая цепочка сохраняет существующие пользовательские профили.

---

## Провайдеры

Рекомендуемая цепочка без ключей использует источники в следующем порядке:

| № | Провайдер |
| :---: | --- |
| 1 | FreeTranscriptAPI |
| 2 | CleanTranscript |
| 3 | TubeTranscript.com |
| 4 | YouTubeTranscript.co |
| 5 | TranscriptNote |
| 6 | YouTuTranscript |
| 7 | TranscribeYouTube |
| 8 | YouTubeToTranscription |
| 9 | ScribeCue |
| 10 | YTTools.pro |

**Дополнительные источники без ключа:** TranscriptYouTube, TubeScribeAI, Chatzam (английские субтитры), CopyYouTubeTranscript (только архив), DataToll и YouTube2Text. Некоторые экспериментальные источники могут быть недоступны.

**Персональные API-ключи:** YouTube Transcript AI и YTTranscript.ai (может потребоваться тариф с доступом к API).

Приложение получает готовые субтитры, не скачивает аудио и не распознаёт речь. Доступность сторонних сервисов, лимиты и поддержка языков могут меняться; работа с каждым видео не гарантируется.

[Контракты провайдеров и ограничения](providers.md)

---

## Конфиденциальность

История хранится локально. Каждый используемый сервис получает ID или публичную ссылку видео и только собственный API-ключ, если он необходим. Буфер обмена читается через настроенные точки входа или при явной вставке. Получайте только разрешённый вам контент.

[Подробнее о конфиденциальности](privacy.md)

---

## Разработка

Kotlin и Jetpack Compose. Требуются JDK 17–26, Android SDK 36, Build Tools 36.0.0 и Gradle 9.6.0; целевой SDK — 35.

```sh
cd android
./gradlew --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

На Windows используйте `gradlew.bat`. Проверки Android выполняются на стандартном GitHub-hosted Windows-раннере для изменений Android или вручную. Для подписанного релиза нужен исходный ключ в secrets. iOS собирается на стандартном GitHub-hosted macOS-раннере; [инструкция AltStore](../ios/README.md).

---

## Документация

| Раздел | Описание |
| --- | --- |
| [История версий](../CHANGELOG.md) | Изменения в релизах |
| [Провайдеры](providers.md) | Контракты и ограничения |
| [Конфиденциальность](privacy.md) | Локальные данные и сетевой доступ |
| [Сборка и релизы](releases.md) | Сборка и подпись APK |
| [Участие в разработке](../CONTRIBUTING.md) | Правила разработки |
| [Issues](https://github.com/lgg/youtube-transcript-mobile/issues) | Ошибки и предложения |

---

## Версия для компьютера

[YouTube Transcript для Flow Launcher](https://github.com/lgg/Flow.Launcher.Plugin.YouTubeTranscript) на Windows.
