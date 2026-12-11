<div align="center">

  <img src="logo.svg" width="112" height="112" alt="YouTube Transcript Mobile logo">

  <h1>YouTube Transcript Mobile</h1>

  <p><strong>Субтитры YouTube — в текст за пару нажатий</strong></p>
  <p>Нативное приложение с таймкодами, локальной историей и цепочками провайдеров</p>

  <a href="https://github.com/lgg/youtube-transcript-mobile/releases/latest"><img src="https://img.shields.io/badge/Download-APK-242424?style=for-the-badge&logo=android&logoColor=white" alt="Скачать APK"></a>

  <p>
    <a href="https://github.com/lgg/youtube-transcript-mobile/releases/latest"><img src="https://img.shields.io/github/v/release/lgg/youtube-transcript-mobile?label=release" alt="Latest release"></a>
    <a href="https://github.com/lgg/youtube-transcript-mobile/releases/latest"><img src="https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white" alt="Android 10+"></a>
    <img src="https://img.shields.io/badge/iOS-planned-8A8A8A?logo=apple&logoColor=white" alt="iOS planned">
    <img src="https://img.shields.io/badge/Providers-18-555555" alt="18 providers">
    <img src="https://img.shields.io/badge/Languages-EN%20%7C%20RU-555555" alt="English and Russian">
  </p>

  <p><a href="../README.md">English</a> · <a href="https://github.com/lgg/youtube-transcript-mobile/releases">Все релизы</a> · <a href="https://github.com/lgg/youtube-transcript-mobile/issues">Обратная связь</a></p>

</div>

## Возможности

- **Получение субтитров** по ссылке или ID видео, в том числе через меню «Поделиться» в YouTube.
- **18 провайдеров**, из которых 16 не требуют личного API-ключа.
- **Последовательный fallback:** до 10 источников по порядку, остановка при первом валидном результате, именованные цепочки, индивидуальные переключатели и таймауты.
- **Просмотр и экспорт:** обычный текст или таймкоды при их наличии, постраничный просмотр длинных транскриптов, копирование всего текста, отправка и сохранение TXT.
- **Локальная история:** поиск по названию, ID, провайдеру и тексту, повторный просмотр без нового запроса.
- **Быстрый доступ:** буфер обмена, виджет, плитка в шторке и ярлыки.
- **Персонализация:** светлая, тёмная и системная темы, русский и английский языки, своё название и иконки.

## Установка

### Android — доступен

Требуется **Android 10 или новее**.

**Рекомендуемый способ: Obtainium**

1. Установите [Obtainium](https://github.com/ImranR98/Obtainium).
2. Добавьте приложение по адресу репозитория:

   ```text
   https://github.com/lgg/youtube-transcript-mobile
   ```

3. Выберите APK стабильного релиза и установите. Obtainium будет отслеживать обновления.

**Ручная установка:** откройте [последний релиз](https://github.com/lgg/youtube-transcript-mobile/releases/latest), скачайте подписанный файл `YouTubeTranscript-Android-<версия>.apk` из раздела Assets и откройте его на Android. При необходимости разрешите установку из этого источника. Для обновления устанавливайте APK поверх существующего приложения, чтобы сохранить историю и настройки. В релизе также доступна контрольная сумма SHA-256.

### iOS — запланирован

Версия для iOS запланирована. Готовой сборки пока нет.

## Как пользоваться

1. Поделитесь роликом из YouTube или вставьте ссылку в приложение.
2. Выберите провайдера либо откройте **Настройки → Провайдеры → Выбрать рекомендуемую цепочку** и включите последовательный режим.
3. Нажмите «Получить транскрипт», выберите формат текста и скопируйте, отправьте или сохраните результат.

Изначально используется ручной выбор. Рекомендуемая цепочка не перезаписывает пользовательские профили.

## Провайдеры

### Рекомендуемая цепочка без ключей

| Приоритет | Провайдер |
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

### Остальные провайдеры

| Сервис | Доступ |
| --- | --- |
| TranscriptYouTube | Без ключа · экспериментальный; проверка на телефоне не прошла |
| TubeScribeAI | Без ключа · экспериментальный |
| Chatzam | Без ключа · запрашивает английские субтитры |
| CopyYouTubeTranscript | Без ключа · только архивные транскрипты |
| DataToll | Без ключа · экспериментальный; при последней проверке недоступен |
| YouTube2Text | Без ключа · экспериментальный; при последней проверке недоступен |
| YouTube Transcript AI | Личный API-ключ |
| YTTranscript.ai | Личный API-ключ и тариф с доступом к API |

Приоритеты основаны на доступных проверках, но не гарантируют доступность. Сторонние сервисы могут ограничивать запросы, менять интерфейсы или не возвращать субтитры для отдельных видео. Приложение использует готовые субтитры: не скачивает аудио, не распознаёт речь и не содержит собственного сервера транскрипции. [Контракты провайдеров и ограничения](providers.md).

## Конфиденциальность

История хранится локально. Каждый используемый сервис получает ID или публичную ссылку видео и только собственный API-ключ, если он необходим. Буфер обмена читается через настроенные точки входа или при явной вставке. Получайте только разрешённый вам контент. [Подробнее](privacy.md).

## Разработка

Kotlin и Jetpack Compose. Требуются JDK 17–26, Android SDK 36, Build Tools 36.0.0 и Gradle 9.6.0.

```sh
cd android
./gradlew --continue :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

На Windows используйте `gradlew.bat`. Целевой SDK — 35. CI и подписанные релизы выполняются на выделенном Windows-раннере с явным разрешением; push и мерж не запускают повторный CI автоматически.

[Участие в разработке](../CONTRIBUTING.md) · [Сборка и релизы](releases.md) · [История версий](../CHANGELOG.md) · [Сообщить о проблеме](https://github.com/lgg/youtube-transcript-mobile/issues)

## Версия для компьютера

[YouTube Transcript для Flow Launcher](https://github.com/lgg/Flow.Launcher.Plugin.YouTubeTranscript) на Windows.
