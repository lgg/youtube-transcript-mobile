<div align="center">

<img src="logo.svg" width="128" alt="YouTube Transcript Mobile">

# YouTube Transcript Mobile

**Субтитры YouTube — в текст за пару нажатий**

Нативное мобильное приложение с таймкодами, локальной историей и гибкими цепочками провайдеров

[![Быстрая установка](https://img.shields.io/badge/%D0%91%D1%8B%D1%81%D1%82%D1%80%D0%B0%D1%8F%20%D1%83%D1%81%D1%82%D0%B0%D0%BD%D0%BE%D0%B2%D0%BA%D0%B0-242424?style=for-the-badge&logo=githubpages&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/)

[![AltStore · One Click](https://img.shields.io/badge/AltStore%20%C2%B7%20One%20Click-242424?style=for-the-badge&logo=apple&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?install=altstore)  [![Obtainium · One Click](https://img.shields.io/badge/Obtainium%20%C2%B7%20One%20Click-242424?style=for-the-badge&logo=android&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?install=obtainium)

[![Скачать APK](https://img.shields.io/badge/%D0%A1%D0%BA%D0%B0%D1%87%D0%B0%D1%82%D1%8C%20APK-242424?style=for-the-badge&logo=android&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?download=apk)  [![Скачать IPA](https://img.shields.io/badge/%D0%A1%D0%BA%D0%B0%D1%87%D0%B0%D1%82%D1%8C%20IPA-242424?style=for-the-badge&logo=apple&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?download=ipa)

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

<div align="center">

**[Открыть сайт быстрой установки](https://lgg.github.io/youtube-transcript-mobile/)**

Рекомендуемый способ для Android и iOS: сайт автоматически определит платформу, предложит установку через Obtainium, AltStore Classic, SideStore или Feather и позволит скачать актуальный APK или IPA вручную.

<a href="https://lgg.github.io/youtube-transcript-mobile/"><img src="install-qr.svg" width="124" height="124" alt="QR-код сайта быстрой установки"></a>

<sub>Откройте ссылку на телефоне или отсканируйте QR-код с другого экрана</sub>

<table align="center">
  <thead><tr><th>Платформа</th><th>Требования</th><th>Установка</th></tr></thead>
  <tbody>
    <tr><td>Android</td><td>Android 10+</td><td><a href="https://lgg.github.io/youtube-transcript-mobile/?install=obtainium">Obtainium</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/?download=apk">APK</a></td></tr>
    <tr><td>iOS</td><td>iOS 16+</td><td><a href="https://lgg.github.io/youtube-transcript-mobile/?install=altstore">AltStore Classic</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/#ios">SideStore / Feather</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/?download=ipa">IPA (Preview)</a></td></tr>
  </tbody>
</table>

</div>

### iOS через AltStore Classic / SideStore (рекомендуется)

Откройте [сайт быстрой установки](https://lgg.github.io/youtube-transcript-mobile/#ios) и выберите установщик. Кнопка One Click попробует открыть установленный менеджер; если браузер заблокирует переход, нажмите кнопку добавления источника на сайте или скопируйте адрес вручную.

В AltStore Classic или SideStore откройте **Browse → Sources → +** и добавьте основной JSON:

```text
https://lgg.github.io/youtube-transcript-mobile/altstore.json
```

[Основной JSON (GitHub Pages)](https://lgg.github.io/youtube-transcript-mobile/altstore.json) · [Резервный Raw JSON](https://raw.githubusercontent.com/lgg/youtube-transcript-mobile/master/altstore.json) · [Релизы iOS](https://github.com/lgg/youtube-transcript-mobile/releases?q=ios-v)

После добавления приложение и новые версии доступны в каталоге без ручного скачивания IPA. Feather использует тот же источник. AltStore PAL не поддерживается; периодическое продление личной подписи остаётся обязательным. iOS пока доступна как Preview; [инструкция и ограничения](../ios/README.md).

### Android через Obtainium (рекомендуется)

1. Установите [Obtainium](https://github.com/ImranR98/Obtainium).
2. Нажмите [One Click — добавить в Obtainium](https://lgg.github.io/youtube-transcript-mobile/?install=obtainium) для готовой конфигурации с фильтрами Android-релизов и APK.
3. Подтвердите добавление и установите приложение. Если deep link не сработал, на [сайте установки](https://lgg.github.io/youtube-transcript-mobile/#android) есть инструкция и кнопки копирования всех параметров.

### Ручная установка

[Скачать актуальный APK](https://lgg.github.io/youtube-transcript-mobile/?download=apk) · [Скачать актуальный IPA](https://lgg.github.io/youtube-transcript-mobile/?download=ipa)

Кнопки выбирают последние опубликованные файлы для соответствующей платформы (стабильный Android, iOS включая Preview). При недоступности GitHub API сайт использует каталог и сохранённые данные релизов. Для Android разрешите установку из этого источника при необходимости; IPA требует подписи через совместимый установщик. Контрольные суммы SHA-256 находятся в [релизах GitHub](https://github.com/lgg/youtube-transcript-mobile/releases).

Для обновления устанавливайте новую версию поверх существующего приложения, чтобы сохранить историю и настройки (при совместимой подписи).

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
