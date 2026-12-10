# AniTube Android

Android-клієнт для сайту `anitube.in.ua` з інтерфейсом Material Design 3 (Jetpack Compose), портований на основі `anitube-tui-zig`.

Детальний опис архітектури та структури коду дивіться у [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Основні можливості

- **Навігація по 4 вкладках**: Каталог, Пошук, Закладки, Історія.
- **Каталог**: перемикання вигляду «Список» / «Сітка» (`CatalogLayout`), пагінація, вибірки за роком або жанром.
- **Пошук**: пошук тайтлів зі збереженням історії запитів (до 15 останніх запитів, видалення окремих записів або повне очищення).
- **Сторінка аніме**:
  - Постер, опис, клікабельні теги року й жанрів (відкривають відповідний каталог).
  - Трейлер і галерея скріншотів.
  - Блок усіх сезонів / франшизи з переходом між пов'язаними частинами.
  - Дерево груп озвучки та плеєрів, сортування серій, розбиття на діапазони серій, кнопка позначення всіх попередніх серій переглянутими.
- **Вбудований плеєр** (`PlayerActivity` на базі Media3 ExoPlayer):
  - Відтворення HLS і MP4, підтримка субтитрів (включно зі зсувом через `VttShifter`).
  - Жести: подвійний тап (`±10 с`), вертикальні свайпи яскравості зліва та гучності справа.
  - Блокування екрану від випадкових натискань.
  - Масштабування (`Fit` / `Fill` / `Zoom`), вибір швидкості відтворення, швидкий список серій поверх плеєра, режим Picture-in-Picture (`PiP`) та автоперехід до наступної серії.
- **Зовнішній плеєр** (`ExternalPlayer`): відкриття потоку у VLC, MX Player, mpv чи іншому системному плеєрі, плюс перемикач режиму за замовчуванням у налаштуваннях.
- **Закладки** (`BookmarkStore`): 5 статусів — «Дивлюся», «Заплановано», «Переглянуто», «Улюблені», «Кинуто».
- **Історія перегляду** (`HistoryStore`): збереження позиції та переглянутих серій, експорт та імпорт `history.json`.
- **Фонові сповіщення** (`WorkManager`): періодична перевірка нових серій кожні 6 годин для тайтлів зі статусом «Дивлюся» (канал `new_episodes`).
- **Акаунт `anitube.in.ua`**: авторизація через `WebView` із примусовим десктопним `User-Agent`, локальне збереження сесії.
- **Теми оформлення** (`ThemeMode`): «Авто», «Світла», «Темна», «AMOLED».

## Підтримувані відеохостинги

| Позначка | Хост / домен | Реалізація |
| --- | --- | --- |
| `ASHDI` | `ashdi.vip` | `AshdiHost` |
| `FENIX` | `fenixplay.xyz` | `FenixHost` |
| `4SHARED` | `4shared.com` | `FourSharedHost` |
| `GG` | `drive.google.com` | `GdriveHost` |
| `MEGA` | `mega.nz`, `mega.co.nz` | `MegaHost` + локальний `MegaProxy` |
| `МОНСТР` | `monstro.online`, `monstro.site` | `MonstroHost` |
| `MOON` | `moonanime.net` | `MoonHost` |
| `MP4` | `mp4upload.com` | `Mp4UploadHost` |
| `PeerTube` | `/videos/embed/`, `/videos/watch/` | `PeerTubeHost` |
| `SIB` | `video.sibnet.ru` | `SibnetHost` |
| `TRG` | `tortuga.tw` | `TortugaHost` |
| `UFDUB` | `ufdub.com` | `UfdubHost` |
| `Unimay` | `unimay.media` | `UnimayHost` |

## Технічний стек та вимоги

- **Package / applicationId**: `io.github.pylypenko99.anitube`
- **Android SDK**: `minSdk = 26`, `compileSdk = 37`, `targetSdk = 37`, `versionName = "1.0.0"` (`versionCode = 1`)
- **Інструменти та бібліотеки**:
  - Kotlin `2.2.10`, AGP `8.13.0`
  - Jetpack Compose BOM `2026.06.01`, Material 3, Navigation Compose `2.9.8`
  - Media3 ExoPlayer / HLS / OkHttp / UI `1.11.1`
  - Coil `3.4.0`, OkHttp `5.3.2`, Jsoup `1.17.2`
  - AndroidX WorkManager `2.10.5`, kotlinx.serialization `1.9.0`
- **Вимоги для збірки**:
  - JDK 17 (наприклад, `JAVA_HOME=/usr/lib/jvm/java-17-openjdk`)
  - Android SDK, вказаний у `local.properties`

## Збірка, тести та встановлення

Запуск модульних тестів (30 тестів у `HistoryAndAuthTest`, `HostsTest`, `SiteParserTest`):

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew :app:testDebugUnitTest
```

Збірка `debug` та `release` APK:

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew :app:assembleDebug :app:assembleRelease
```

Встановлення на пристрій через ADB:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

> Примітка: у `app/build.gradle.kts` для `release`-збірки налаштовано підпис `debug`-ключем для персонального sideload-встановлення.
