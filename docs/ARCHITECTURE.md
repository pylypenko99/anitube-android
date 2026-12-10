# Архітектура AniTube Android

## Дерево пакетів

Корінь коду: `app/src/main/java/io/github/pylypenko99/anitube/`

```text
├── AniTubeApp.kt                        # Application, AppContainer (DI), ImageLoader
├── MainActivity.kt                      # Точка входу, NavHost та нижня навігація
├── data/
│   ├── AppPreferences.kt                # SharedPreferences: тема, розкладка, автоперехід, історія пошуку
│   ├── BookmarkStore.kt                 # Локальне сховище закладок (bookmarks.json)
│   ├── HistoryStore.kt                  # Локальне сховище історії перегляду (history.json) + експорт/імпорт
│   ├── Models.kt                        # Доменні моделі даних і винятки (SiteException, SiteConstants)
│   ├── SessionStore.kt                  # Збереження сесії авторизації (session.json)
│   ├── SiteClient.kt                    # HTTP-клієнт до anitube.in.ua, заголовки сесії, desktop UA
│   ├── SiteParser.kt                    # Парсинг HTML/JSON сторінок та плейлистів через Jsoup
│   └── hosts/
│       ├── Hosts.kt                     # Маршрутизація embed URL до екстракторів і допоміжні функції
│       ├── AshdiHost.kt
│       ├── FenixHost.kt
│       ├── FourSharedHost.kt
│       ├── GdriveHost.kt
│       ├── MegaHost.kt
│       ├── MegaProxy.kt                 # Локальний HTTP-проксі для потокового дешифрування MEGA
│       ├── MonstroHost.kt
│       ├── MoonHost.kt
│       ├── Mp4UploadHost.kt
│       ├── PeerTubeHost.kt
│       ├── SibnetHost.kt
│       ├── TortugaHost.kt
│       ├── UfdubHost.kt
│       ├── UnimayHost.kt
│       └── VttShifter.kt                # Коригування таймкодів WebVTT-субтитрів
├── notifications/
│   ├── EpisodeNotificationScheduler.kt  # Планування WorkManager та канал сповіщень
│   └── NewEpisodeWorker.kt              # Перевірка нових серій у закладках «Дивлюся»
├── player/
│   ├── ExternalPlayer.kt                # Запуск потоку в сторонньому плеєрі через Intent
│   ├── PlayerActivity.kt                # Окрема Activity плеєра (landscape, PiP)
│   ├── PlayerScreen.kt                  # UI плеєра (контроли, жести, блокування, список серій)
│   └── PlayerViewModel.kt               # Завантаження потоку, ExoPlayer state, автоперехід, історія
└── ui/
    ├── Components.kt                    # Спільні Compose-компоненти
    ├── account/
    │   ├── AccountSheet.kt              # Нижній лист налаштувань, акаунта та історії
    │   └── LoginScreen.kt               # Вхід через WebView із десктопним User-Agent
    ├── bookmarks/
    │   └── BookmarksScreen.kt           # Екран закладок за статусами
    ├── catalog/
    │   ├── CatalogScreen.kt             # Список / сітка каталогу з пагінацією
    │   └── CatalogViewModel.kt
    ├── detail/
    │   ├── AnimeDetailScreen.kt         # Деталі тайтлу, сезони, трейлер, скріншоти, серії
    │   └── AnimeDetailViewModel.kt
    ├── history/
    │   └── HistoryScreen.kt             # Історія перегляду
    ├── search/
    │   ├── SearchScreen.kt              # Пошук і історія запитів
    │   └── SearchViewModel.kt
    └── theme/
        └── Theme.kt                     # Material 3 теми (Авто, Світла, Темна, AMOLED)
```

## Залежності та `AppContainer`

У [AniTubeApp.kt](file:///home/andriy/Projects/anitube-android/app/src/main/java/io/github/pylypenko99/anitube/AniTubeApp.kt) створюється `AppContainer`, доступний через `Context.appContainer`:

- `httpClient`: спільний `OkHttpClient` із таймаутами (30 с connect/write, 60 с read), редиректами та інтерсептором дефолтного `SiteConstants.USER_AGENT`.
- `SingletonImageLoader.Factory`: налаштовує Coil 3 поверх спільного `httpClient`.
- `megaProxy`: екземпляр `MegaProxy(httpClient)`.
- Локальні сховища у `context.filesDir`: `SessionStore` (`session.json`), `HistoryStore` (`history.json`), `BookmarkStore` (`bookmarks.json`).
- `AppPreferences`: обгортка над `SharedPreferences("anitube_prefs")`.
- `siteClient`: `SiteClient(httpClient, sessionStore, megaProxy)`.
- `activePlayback`: `@Volatile var activePlayback: PlaybackRequest?` для передачі плейлиста в `PlayerActivity`.

Під час `AniTubeApp.onCreate()` синхронізується розклад фонових сповіщень через `EpisodeNotificationScheduler.syncSchedule(...)`.

## Навігація

[MainActivity.kt](file:///home/andriy/Projects/anitube-android/app/src/main/java/io/github/pylypenko99/anitube/MainActivity.kt) використовує type-safe маршрути Navigation Compose:

- `CatalogRoute` — головний каталог;
- `SearchRoute` — пошук та історія запитів;
- `BookmarksRoute` — закладки;
- `HistoryRoute` — історія перегляду;
- `AnimeDetailRoute(url, title, posterUrl)` — сторінка конкретного аніме.

Додатково керуються модальний лист налаштувань/акаунта (`AccountSheet`), екран авторизації (`LoginScreen`) і перехід у `PlayerActivity` (`screenOrientation="sensorLandscape"`, `supportsPictureInPicture="true"` в `AndroidManifest.xml`).

## Мережевий шар і парсинг

- **`SiteClient`**:
  - Виконує HTTP-запити до `anitube.in.ua` для каталогу, пошуку, деталей аніме, потоків серій та перевірки авторизації (`identify`, `logout`).
  - Підставляє кукі лише для власного домену (`isOwnUrl`).
  - Використовує `SiteClient.desktopUserAgent(...)` у `applySessionHeaders`, `identify` та `logout`, замінюючи мобільний/Android `User-Agent` на `SiteConstants.USER_AGENT`, щоб DLE CMS завжди віддавала десктопну версію сторінки замість мобільного скіна `smartphone`.
- **`SiteParser`**:
  - Парсить списки каталогу/пошуку, деталі аніме, клікабельні посилання на рік та жанри, трейлер, скріншоти та блок усіх сезонів/франшизи.
  - Отримує `data-news_id` із `#playlists-ajax` або резервного селектора `.playlists-ajax[data-news_id]` і будує дерево груп/серій з AJAX-відповіді плейлиста.

## Екстрактори відеохостингів (`data/hosts/`)

`Hosts.resolve(client, embed, megaProxy)` визначає хостинг за доменом або шаблоном peerTube URL у `Hosts.hostOf(...)` і делегує витягування потоку відповідному `*Host`-екстрактору (13 хостів). Окремі утиліти:

- `MegaProxy`: піднімає локальний HTTP-сервер, який розшифровує потік із `mega.nz` / `mega.co.nz` на льоту для ExoPlayer або зовнішнього плеєра.
- `VttShifter`: зміщує часові мітки у файлах субтитрів WebVTT за потреби синхронізації.

## Плеєр (`player/`)

- **`PlayerActivity` / `PlayerScreen` / `PlayerViewModel`**: керують життєвим циклом `ExoPlayer`, завантаженням `Stream` через `SiteClient.stream(...)`, перемиканням серій, автопереходом, збереженням прогресу в `HistoryStore`, блокуванням екрану, жестами яскравості/гучності/перемотки, масштабуванням, швидкістю відтворення та режимом PiP.
- **`ExternalPlayer`**: формує `Intent.ACTION_VIEW` із MIME-типом відео та заголовками (`Referer` / `User-Agent`) для відкриття потоку у зовнішньому плеєрі.

## Локальне збереження даних

- `filesDir/session.json` (`SessionStore`) — ім'я користувача, профіль, `User-Agent`, cookies.
- `filesDir/history.json` (`HistoryStore`) — переглянуті аніме, серії та таймкоди; підтримує `exportJson` / `importJson`.
- `filesDir/bookmarks.json` (`BookmarkStore`) — закладки з `BookmarkStatus` і лічильником відомих серій (`lastKnownEpisodes`).
- `SharedPreferences("anitube_prefs")` (`AppPreferences`) — `autoplay`, `use_external_player`, `theme_mode`, `catalog_layout`, `notifications_enabled`, `search_history`.

## Фонові сповіщення (`notifications/`)

- **`EpisodeNotificationScheduler`**: створює канал сповіщень `new_episodes` (`NotificationManager.IMPORTANCE_DEFAULT`) і планує `PeriodicWorkRequest` для `NewEpisodeWorker` з інтервалом 6 годин за умови `NetworkType.CONNECTED`.
- **`NewEpisodeWorker`**: перевіряє тайтли зі статусом `BookmarkStatus.WATCHING` і надсилає сповіщення при появі нових серій.

## Тестування

Юніт-тести розташовані в `app/src/test/java/io/github/pylypenko99/anitube/`:

- `SiteParserTest` (13 тестів) — парсинг каталогу, пошуку, деталей, плейлистів, сезонів, селектора `.playlists-ajax[data-news_id]` та `SiteClient.desktopUserAgent`.
- `HostsTest` (10 тестів) — розпізнавання доменів, витягування потоків на HTML/JSON фікстурах, `VttShifter`.
- `HistoryAndAuthTest` (7 тестів) — збереження/сортування/експорт-імпорт історії, позначення попередніх серій, `SessionStore`.

Тестові фікстури знаходяться у `app/src/test/resources/fixtures/`.
