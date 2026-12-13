<div align="center">

<img src="logo.svg" width="128" alt="YouTube Transcript Mobile">

# YouTube Transcript Mobile

**Субтитры YouTube — в текст за пару нажатий**

Нативное приложение для Android и iOS с таймкодами, локальной историей и гибкими цепочками провайдеров

**Установи один раз — получай транскрипты автоматически.** Передавай ссылки YouTube через Команды (Apple Shortcuts), Tasker или MacroDroid, получай субтитры в фоне без открытия основного интерфейса там, где это поддерживается, и копируй полный текст в буфер обмена или передавай его следующему действию. [Инструкция по настройке](automation.ru.md).

[![Быстрая установка](https://img.shields.io/badge/%D0%91%D1%8B%D1%81%D1%82%D1%80%D0%B0%D1%8F%20%D1%83%D1%81%D1%82%D0%B0%D0%BD%D0%BE%D0%B2%D0%BA%D0%B0-242424?style=for-the-badge&logo=githubpages&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/)

[![Obtainium · One Click](https://img.shields.io/badge/Obtainium%20%C2%B7%20One%20Click-242424?style=for-the-badge&logo=android&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?install=obtainium)  [![AltStore · One Click](https://img.shields.io/badge/AltStore%20%C2%B7%20One%20Click-242424?style=for-the-badge&logo=apple&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?install=altstore)

[![Скачать APK](https://img.shields.io/badge/%D0%A1%D0%BA%D0%B0%D1%87%D0%B0%D1%82%D1%8C%20APK-242424?style=for-the-badge&logo=android&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?download=apk)  [![Скачать IPA](https://img.shields.io/badge/%D0%A1%D0%BA%D0%B0%D1%87%D0%B0%D1%82%D1%8C%20IPA-242424?style=for-the-badge&logo=apple&logoColor=white)](https://lgg.github.io/youtube-transcript-mobile/?download=ipa)

![Android 10+](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
![iOS](https://img.shields.io/badge/iOS-16%2B-242424?logo=apple&logoColor=white)
![Providers](https://img.shields.io/badge/providers-18-555555)
![Languages](https://img.shields.io/badge/languages-EN%20%7C%20RU-555555)

[Возможности](#возможности) · [Автоматизация](automation.ru.md) · [Установка](#установка) · [Провайдеры](#провайдеры) · [Разработка](#разработка) · [Документация](#документация) · [English](../README.md)

</div>

---

## Автоматизация и фоновые запросы

Актуальные релизы: [Android 1.7.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.7.0) · [iOS 1.7.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/ios-v1.7.0).

Android: отключаемая обработка ссылок, доверенные обратные вызовы, авторизованный локальный IPC, возврат результата вызывающей Activity, действия Tasker/MacroDroid. iOS при прямой установке: нативное действие Команд и расширение «Поделиться». LiveContainer: передача параметров гостю и настраиваемая команда завершения. [Подробная пошаговая инструкция на русском](automation.ru.md) — Android (Tasker, MacroDroid, IPC), iOS (Команды, «Поделиться»), LiveContainer, диплинки и получение результата без основного интерфейса. [English / технический контракт](automation.md).

Обе платформы выпускаются как стабильные релизы. Дополнительная ручная приёмка и проверка интеграций — [#32](https://github.com/lgg/youtube-transcript-mobile/issues/32).

## Возможности

Нативные клиенты для Android 10+ (стабильный релиз) и iOS 16+ (стабильный релиз) с общим набором основных возможностей.

- **Получение субтитров** — по ссылке YouTube или ID видео.
- **18 провайдеров** — 16 без личного API-ключа и два с персональными ключами.
- **Гибкая цепочка** — ручной выбор источника или последовательная проверка до 10 провайдеров в заданном порядке с настраиваемым таймаутом и остановкой при первом валидном результате.
- **Просмотр и экспорт** — обычный текст, таймкоды при наличии, постраничный просмотр длинных транскриптов, копирование всего текста и экспорт TXT.
- **Локальная история** — поиск по названию, ID, провайдеру или тексту, повторный просмотр сохранённых результатов.
- **Персонализация** — светлая, тёмная и системная темы; английский и русский языки.
- **Конфиденциальность** — история хранится локально; ключи защищены Android Keystore или iOS Keychain. Каждый выбранный сторонний сервис получает ID или публичную ссылку видео и только собственный API-ключ, если он необходим. Приложение получает готовые субтитры, не скачивает аудио и не распознаёт речь. [Подробнее о конфиденциальности Android](privacy.md) · [Особенности iOS](../ios/README.md).

**Android:** четыре нижние вкладки, компактные сгруппированные настройки провайдеров, автополучение транскрипта новой ссылки, быстрое копирование из истории и корзина. Системное меню «Поделиться», виджеты, плитка и персональные ярлыки сохранены.

**iOS:** единый порядок вкладок, отключаемое автополучение, быстрое копирование, корзина с индивидуальным сроком хранения и экспериментальная встроенная иконка Команд. На обеих платформах доступны 18 адаптеров, свои API и именованные цепочки. Подробнее — [документация iOS](../ios/README.md) и [приёмка #32](https://github.com/lgg/youtube-transcript-mobile/issues/32).

### Как пользоваться

1. Вставьте ссылку или ID видео; на Android также можно поделиться роликом непосредственно из YouTube.
2. Выберите провайдера или включите последовательную цепочку в настройках. Android изначально использует ручной выбор; iOS — рекомендуемую цепочку.
3. Нажмите «Получить транскрипт» (Get transcript), выберите обычный текст или таймкоды, затем скопируйте или экспортируйте результат.

---

## Установка

**Подпись Android:** ключ автоматически генерируется в GitHub Actions для каждого релиза. Перед установкой версии с другой подписью удалите предыдущую. Удаление стирает локальные настройки, историю и ключи; заранее экспортируйте важные тексты. Ручная настройка подписи не требуется.

<div align="center">

**[Открыть сайт быстрой установки](https://lgg.github.io/youtube-transcript-mobile/)**

Рекомендуемый способ для Android и iOS: сайт автоматически определит платформу, предложит установку через Obtainium, AltStore Classic, SideStore или Feather и позволит скачать актуальный APK или IPA вручную.

<a href="https://lgg.github.io/youtube-transcript-mobile/"><img src="install-qr.svg" width="124" height="124" alt="QR-код сайта быстрой установки"></a>

<sub>Откройте ссылку на телефоне или отсканируйте QR-код с другого экрана</sub>

<table align="center">
  <thead><tr><th>Платформа</th><th>Требования</th><th>Установка</th></tr></thead>
  <tbody>
    <tr><td>Android</td><td>Android 10+</td><td><a href="https://lgg.github.io/youtube-transcript-mobile/?install=obtainium">Obtainium</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/?download=apk">APK</a></td></tr>
    <tr><td>iOS</td><td>iOS 16+</td><td><a href="https://lgg.github.io/youtube-transcript-mobile/?install=altstore">AltStore Classic</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/#ios">SideStore / Feather</a> · <a href="https://lgg.github.io/youtube-transcript-mobile/?download=ipa">IPA</a></td></tr>
    <tr><td>Windows</td><td>Windows 10/11 · Flow Launcher 2.1.4+</td><td><a href="https://github.com/lgg/Flow.Launcher.Plugin.YouTubeTranscript#installation">YouTube Transcript для Flow Launcher</a></td></tr>
  </tbody>
</table>

</div>

### Ручная установка

[Скачать актуальный APK](https://lgg.github.io/youtube-transcript-mobile/?download=apk) · [Скачать актуальный IPA](https://lgg.github.io/youtube-transcript-mobile/?download=ipa)

Кнопки выбирают последние опубликованные файлы для соответствующей платформы (стабильные Android и iOS). При недоступности GitHub API сайт использует каталог и сохранённые данные релизов. Для Android разрешите установку из этого источника при необходимости; IPA требует подписи через совместимый установщик. Контрольные суммы SHA-256 находятся в [релизах GitHub](https://github.com/lgg/youtube-transcript-mobile/releases).

На iOS обновляйтесь поверх существующей установки при совместимой подписи. На Android при другой подписи сначала удалите предыдущую версию; заранее экспортируйте важные данные.

### Android через Obtainium (рекомендуется)

1. Установите [Obtainium](https://github.com/ImranR98/Obtainium).
2. Нажмите [One Click — добавить в Obtainium](https://lgg.github.io/youtube-transcript-mobile/?install=obtainium) для готовой конфигурации с фильтрами Android-релизов и APK.
3. Подтвердите добавление и установите приложение. Если deep link не сработал, на [сайте установки](https://lgg.github.io/youtube-transcript-mobile/#android) есть инструкция и кнопки копирования всех параметров.

### iOS через AltStore Classic / SideStore (рекомендуется)

Откройте [сайт быстрой установки](https://lgg.github.io/youtube-transcript-mobile/#ios) и выберите установщик. Кнопка One Click попробует открыть установленный менеджер; если браузер заблокирует переход, нажмите кнопку добавления источника на сайте или скопируйте адрес вручную.

В AltStore Classic или SideStore откройте **Browse → Sources → +** и добавьте основной JSON:

```text
https://lgg.github.io/youtube-transcript-mobile/altstore.json
```

[Основной JSON (GitHub Pages)](https://lgg.github.io/youtube-transcript-mobile/altstore.json) · [Резервный Raw JSON](https://raw.githubusercontent.com/lgg/youtube-transcript-mobile/master/altstore.json) · [Релизы iOS](https://github.com/lgg/youtube-transcript-mobile/releases?q=ios-v)

После добавления приложение и новые версии доступны в каталоге без ручного скачивания IPA. Feather использует тот же источник. AltStore PAL не поддерживается; периодическое продление личной подписи остаётся обязательным. Для совместимой подписи и установки — [инструкция и ограничения](../ios/README.md).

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

## Разработка

### Android

Kotlin и Jetpack Compose. Требуются JDK 17–26 (CI использует JDK 21), Android SDK 36, Build Tools 36.0.0 и Gradle 9.6.0; минимальный SDK — 29, целевой SDK — 35.

```sh
cd android
./gradlew --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

На Windows используйте `gradlew.bat`. GitHub Actions выполняет проверки на `windows-latest`; для публикации подписанного APK нужны настроенные секреты подписи. Совместимость ключа необходима для обновления без переустановки.

### iOS

Swift, SwiftUI и Foundation; iOS 16+, ARM64. Для локальной сборки нужен macOS с Xcode и iPhoneOS SDK; из корня репозитория:

```sh
bash scripts/ios-ci.sh
```

Эта команда включает тесты, компиляцию, проверку и упаковку IPA. CI использует GitHub-hosted `macos-15`; опубликованный IPA устанавливается после личной переподписи в AltStore Classic / SideStore. Каталог источника обновляется отдельно от сборки приложения.

[Подробнее о разработке iOS](../ios/README.md) · [Сборка и релизы](releases.md)

---

## Документация

| Раздел | Описание |
| --- | --- |
| [История версий](../CHANGELOG.md) | Изменения в релизах |
| [Провайдеры](providers.md) | Контракты и ограничения |
| [Конфиденциальность Android](privacy.md) | Локальные данные и сетевой доступ |
| [Сборка и релизы](releases.md) | Сборка, подпись и публикация Android и iOS |
| [iOS](../ios/README.md) | Установка, разработка и ограничения |
| [Участие в разработке](../CONTRIBUTING.md) | Правила разработки |
| [Issues](https://github.com/lgg/youtube-transcript-mobile/issues) | Ошибки и предложения |
