# TVTracker — Android App (Native Kotlin + Compose)

## [TECH_STACK]

| Component | Version | Notes |
|---|---|---|
| Kotlin | 2.4.0 | Latest stable (Jun 2026) |
| AGP | 9.2.1 | Already configured |
| Gradle | 9.4.1 | Already configured |
| compileSdk / targetSdk | 36 | Already configured |
| minSdk | 24 | Already configured |
| Compose BOM | 2026.05.01 | Material3, Navigation, Lifecycle included |
| Room | 2.7.1 | Local database |
| Hilt | 2.59.2 | DI (compatible with AGP 9 ✓) |
| Retrofit | 3.0.0 | HTTP client (OkHttp 4.12 bundled) |
| Coil | 3.5.0 | Image loading |
| Kotlinx Serialization | 1.8.0 | JSON parsing |
| WorkManager | 2.10.0 | Background sync/notifications |
| DataStore | 1.1.3 | Preferences storage |
| Hilt Navigation Compose | 1.2.0 | DI + Nav integration |

### Build Dependencies (libs.versions.toml) — to be updated:
- Already present: `agp = "9.2.1"`, `coreKtx = "1.19.0"`, `appcompat = "1.7.1"`, `material = "1.14.0"`
- To add: kotlin, compose-bom, room, hilt, retrofit, coil, serialization, work, datastore

## [SYSTEM_FLOW]

```
┌──────────────┐     ┌─────────────────┐     ┌───────────────────────┐
│  Android App  │────→│  Cloudflare     │────→│  TMDB / OMDb / TVmaze│
│  (Kotlin)     │←────│  Worker (Proxy) │←────│  Trakt / Watchmode   │
│               │     │  [[path]].js    │     └───────────────────────┘
│  Retrofit     │     │                 │     ┌───────────────────────┐
│  Room         │────→│  Telegram API   │────→│  Telegram Channel    │
│  DataStore    │←────│  (backup/sync)  │←────│  (cloud storage)     │
└──────────────┘     └─────────────────┘     └───────────────────────┘
```

**Key principle:** ALL external API calls go through the SAME Cloudflare Worker as the website — zero backend changes needed. The app leverages the exact same proxy endpoints.

## [ARCHITECTURE]

### Package Layout (Feature-based)

```
com.ammar.tvtracker/
├── core/
│   ├── network/
│   │   ├── ApiClient.kt           — Retrofit singleton, base URL config
│   │   ├── TMDBApi.kt             — TMDB service interface
│   │   ├── OMDBApi.kt             — OMDb service interface
│   │   ├── TVMazeApi.kt           — TVmaze service interface
│   │   ├── TraktApi.kt            — Trakt service interface
│   │   ├── TelegramApi.kt         — Telegram backup service interface
│   │   ├── IMDbRatingsApi.kt      — IMDb ratings bucket files (100-partition proxy)
│   │   └── WorkerInterceptor.kt   — Adds base proxy URL routing
│   ├── database/
│   │   ├── AppDatabase.kt         — Room database (entities + DAOs)
│   │   ├── entity/                — Room entities (Rating, ListItem, Badge, etc.)
│   │   └── dao/                   — DAOs (RatingDao, ListDao, BadgeDao, etc.)
│   ├── datastore/
│   │   └── UserPreferences.kt     — DataStore for settings, theme
│   ├── di/
│   │   ├── NetworkModule.kt       — Hilt provider for Retrofit + APIs
│   │   ├── DatabaseModule.kt      — Hilt provider for Room
│   │   └── DataStoreModule.kt     — Hilt provider for DataStore
│   ├── model/
│   │   ├── MediaItem.kt           — Shared movie/TV domain model
│   │   ├── Rating.kt              — User rating model
│   │   ├── CustomList.kt          — User list model
│   │   └── Badge.kt               — Badge model
│   └── util/
│       ├── TVTrackerLogger.kt     — Simple async logging
│       └── Extensions.kt          — Common extensions
│
├── auth/
│   ├── AuthRepository.kt
│   ├── LoginScreen.kt
│   └── RegisterScreen.kt
│
├── browse/
│   ├── BrowseRepository.kt
│   ├── BrowseViewModel.kt
│   ├── BrowseScreen.kt
│   └── BrowseSearchBar.kt
│
├── details/
│   ├── DetailsRepository.kt
│   ├── DetailsScreen.kt
│   ├── DetailsViewModel.kt
│   ├── CastSection.kt
│   └── SeasonsSection.kt
│
├── profile/
│   ├── ProfileRepository.kt
│   ├── ProfileScreen.kt
│   ├── StatsSection.kt
│   ├── RatedListSection.kt
│   ├── WatchLaterSection.kt
│   └── CustomListsSection.kt
│
├── sync/
│   ├── SyncRepository.kt
│   └── SyncWorker.kt
│
├── notifications/
│   ├── NotifRepository.kt
│   ├── NotifWorker.kt
│   └── NotificationsScreen.kt
│
├── settings/
│   └── SettingsScreen.kt
│
└── navigation/
    ├── NavGraph.kt
    └── BottomNavBar.kt
```

### Architecture Rules
1. **Single file per screen** — no micro-splitting (sub-composables stay in same file)
2. **One Repository per feature** — no interface/implementation split unless testing requires it
3. **No premature abstraction** — domain models are `data class`, no `Result<T>` wrappers everywhere
4. **Shared code goes to `core/` ONLY if used in 2+ features**

## [IMPLEMENTATION STATUS]

### M1 — Core + Auth + Navigation (✅ COMPLETE)
| File | Status |
|---|---|
| `gradle/libs.versions.toml` | ✅ |
| `root build.gradle.kts` | ✅ |
| `app/build.gradle.kts` | ✅ |
| `AndroidManifest.xml` | ✅ |
| `res/values/strings.xml` (Arabic) | ✅ |
| `res/values/colors.xml` | ✅ |
| `res/values/themes.xml` | ✅ |
| `core/network/ApiClient.kt` | ✅ |
| `core/network/TMDBApi.kt` | ✅ |
| `core/network/OMDBApi.kt` | ✅ |
| `core/network/TVMazeApi.kt` | ✅ |
| `core/network/TraktApi.kt` | ✅ |
| `core/network/TelegramApi.kt` | ✅ |
| `core/database/entity/` (7 entities) | ✅ |
| `core/database/dao/` (7 DAOs) | ✅ |
| `core/database/AppDatabase.kt` | ✅ |
| `core/datastore/UserPreferences.kt` | ✅ |
| `core/di/DatabaseModule.kt` | ✅ |
| `core/di/NetworkApiModule.kt` | ✅ |
| `core/model/MediaItem.kt` | ✅ |
| `core/util/TVTrackerLogger.kt` | ✅ |
| `core/util/WorkerInterceptor.kt` | ➖ (handled in ApiClient.kt) |
| `core/ui/theme/Theme.kt` | ✅ |
| `core/ui/theme/Type.kt` | ✅ |
| `auth/AuthRepository.kt` | ✅ |
| `auth/AuthViewModel.kt` | ✅ |
| `auth/AuthScreen.kt` | ✅ |
| `auth/LoginScreen.kt` | ✅ |
| `auth/RegisterScreen.kt` | ✅ |
| `browse/BrowseRepository.kt` | ✅ |
| `browse/BrowseViewModel.kt` | ✅ |
| `browse/BrowseScreen.kt` | ✅ |
| `navigation/NavGraph.kt` | ✅ |
| `navigation/AppNavigation.kt` | ✅ |
| `sync/SyncRepository.kt` | ✅ |
| `TVTrackerApp.kt` | ✅ |
| `MainActivity.kt` | ✅ |

### M2 — Details + Rating + Ratings Grid (✅ COMPLETE)
- [x] `details/DetailsRepository.kt` — TMDB JSON parsers (credits, seasons, videos, networks, providers, external IDs, images) + episode grid data: `allSeasonEpisodes()`, `enrichEpisodeRatings()`, `computeSeasonAverages()`, `computeTotalEpisodesRating()`, `topEpisodes()`, `worstEpisodes()`
- [x] `details/DetailsViewModel.kt` — UI state + rating/watch later interactions + episode grid state (`allEpisodes`, `seasonAverages`, `totalEpisodesRating`, `topEpisodes`, `worstEpisodes`)
- [x] `details/DetailsScreen.kt` — hero, quick stats, seasons (TV), **ratings grid (season×episode matrix with color-coded IMDb ratings)**, **total rating bar**, **featured episodes (top 3 / worst 3)**, platforms+networks, external links, cast, media gallery, rating dialog, FABs
- [x] `details/CastSection.kt` — actor circles
- [x] `details/SeasonsSection.kt` — season cards
- [x] `core/network/OMDBApi.kt` — added `getSeason()` endpoint + `OMDBSeasonResponse`/`OMDBEpisodeItem` models (OMDb returns 401, unused — TMDB ratings used instead)
- [x] Rating dialog (1-10 scale)
- [x] Watch later toggle
- [x] Ratings grid copied from `details.js`: color-coded season×episode matrix, season averages row, total average bar, top/worst featured episodes
- [x] ~~Custom list management~~ — تم الحذف بالكامل

### M3 — Profile + Telegram Sync + Badges (🔄 PROFILE + BADGES DONE, SYNC PENDING)
- [x] `profile/ProfileRepository.kt` — aggregates all Room DAOs (ratings, watch later, lists, badges, user) + stats gathering & badge unlock checking
- [x] `profile/ProfileViewModel.kt` — UI state combining reactive flows + content type/tabs/sort + delete/remove actions + badge auto-check on mutations
- [x] `profile/ProfileScreen.kt` — full website parity: cover image hero, circular avatar overlapping cover, action row (settings+share LEFT, badges+notif RIGHT), content type tabs, 3-stat bar (liked→watchLater→watched with dividers), watched thumbnails horizontal row, tab bar (rated/watch-later), sort dropdowns, badges trigger button → modal (تبويب lists محذوف)
- [x] Profile UX polish: skeleton shimmer loading (cover→avatar→tabs→stats→thumbnails→cards), `AnimatedContent` crossfade on tab switch, watched thumbnails 80×120dp, list cards with elevation+border
- [x] `BadgeCatalog.kt` — 24 badge definitions in 5 categories × 4 tiers (bronze/silver/gold/platinum) with Kotlin conditions + level system (5 levels up to 300pts)
- [x] `BadgesSheet.kt` — badges modal with hero (points circle + level + progress), category filter tabs (LazyRow), badge grid (3-column chunked), tier-colored icons, locked dimming (0.45 alpha)
- [x] `BadgeEntity` — added `tier` and `points` fields
- [x] `BadgeDao` — added `totalPoints()`, `getByKeys()`, `countByCategory()`, `countByTier()`, `deleteByKey()`
- [x] `RatingDao` / `WatchLaterDao` / `CustomListDao` / `CustomListItemDao` — added stats queries for badge conditions
- [x] Toast notification on newly unlocked badges
- [ ] `sync/SyncWorker.kt` — Telegram upload/download (PENDING)
- [ ] Full Telegram backup integration (PENDING)

### M7 — Browse UI Polish + Ratings Reliability + Lag Fixes (✅ COMPLETE, Jun 2026)

**المشاكل المستهدفة:**
1. UI freeze/lag لمدة 10-40 ثانية عند تحميل Browse (GC storms, 80 عنصراً بالتوازي)
2. شاشة خطأ "فشل في تحميل البيانات" عند أول تشغيل (`CancellationException` يُلتقط كخطأ)
3. OMDB معطل (401) — `normalizedRating` لا يظهر إلا عند توفر bucket
4. لا يوجد Skeleton loader للأقسام — المستخدم يرى شاشة بيضاء أو سبينر كامل
5. لا يوجد كاش للقرص — إعادة تحميل كل شيء بعد كل فتح للتطبيق
6. `enrichWithRatings` تسلسلي — 20 طلب bucket/OMDB متسلسل لكل قسم

**التغييرات:**
- [x] **Skeleton Shimmer**: `SkeletonBrowseContent()` composable يعرض 4 أقسام وهمية (بـ shimmer) عند `sectionsLoaded == 0`، ويتحول كل قسم إلى محتوى حقيقي عند تحميله
- [x] **إصلاح عنوان IMDbRatingsApi Retrofit**: Retrofit منفصل مع base URL `https://shownow.pages.dev/` (بدون `/api/`)
- [x] **إعادة `enrichWithRatings`** إلى جميع مسارات التحميل (pinned, Trakt-trending, discover fallback) بدلاً من الاعتماد على `voteAverage` من TMDB
- [x] **إزالة TMDB `voteAverage` fallback** من MediaCard — يُعرض `normalizedRating` فقط
- [x] **Details ratings**: `DetailsUiState` يحمل `normalizedRating`/`normalizedVotes`, `DetailsRepository` يحقن `IMDbRatingsApi` و يعرض التقييم الطبيعي في `QuickStatsBar` (مع fallback إلى TMDB voteAverage)
- [x] **Room disk cache**: `BrowseCacheEntity`/`BrowseCacheDao` مع `deleteExpired` (7 أيام), إضافة إلى `AppDatabase` (version 7→8) و `DatabaseModule`
- [x] **إصلاح `loadContent()` المكرر**: السبب كان DataStore يرسل القيمة الافتراضية ثم الفعلية — الحل `Flow.drop(1)` على كلا `titleLanguage` و `posterLanguage`
- [x] **توازي `enrichWithRatings`**: `needEnrich.map { ... lookupRating(imdbId) ... }` تغير من تسلسلي إلى `coroutineScope { needEnrich.map { async { ... } }.awaitAll() }`
- [x] **`async(Dispatchers.IO)`** على جميع أقسام `loadContent()` — نقل عمليات Retrofit/Room/JSON عن Main thread
- [x] **`withContext(Dispatchers.IO)`** في `reloadPosters()` — لنفس الغرض
- [x] **تحميل تسلسلي للأقسام**: pinned movies → pinned TV → trending movies → trending TV. كل قسم يكتمل تحميلاً + enrich + تحديث UI قبل التالي — يقلل GC storms والذاكرة من 80 عنصراً بالتوازي
- [x] **إصلاح `CancellationException`**: `loadJob?.cancel()` قبل `loadContent` جديد يمنع التشغيل المتزامن. `catch (e: CancellationException) { throw e }` يمنع اعتبار الإلغاء خطأ. `initialLoadDone` أزيل لصالح `loadJob`.
- [x] **تحميل متوازي على مرحلتين** في `loadContent()`: الأقسام المثبتة (movies + TV) تُحمّل بالتوازي، ثم الرائجة (movies + TV) تُحمّل بالتوازي — 2x تسريع بدلاً من التسلسل الكامل، مع تجنب GC storms بتحديث UI تسلسلي
- [x] **بحث متوازي متعدد اللغات** في `searchMultiLanguage`: لغات متعددة تُستقصى بالتوازي عبر `coroutineScope { async { ... }.awaitAll() }` بدلاً من حلقة `for` تسلسلية — يضاعف سرعة البحث عند وجود لغتين
- [x] **تقسيم `loadPinned` إلى دفعات 5** بدلاً من 20 دفعة واحدة — يقلل ضغط الذاكرة من استدعاءات `findByImdbId` المتزامنة
- [x] **تقسيم `enrichWithRatings` (`lookupRating`) إلى دفعات 10** — يمنع 20-40 استدعاء bucket متزامن يسبب GC
- [x] **العودة إلى تحميل تسلسلي كامل** للأقسام بعد أن تبيّن أن التوازي يضاعف GC
- [x] **لغة التحميل: سكيليتون كامل عند تغيير اللغة** — `loadContent(showSkeletonUntilAllReady=true)` يُظهر الهيكل العظمي حتى تكتمل جميع الأقسام بدلاً من الظهور التدريجي
- [x] **البحث: العنوان/البوستر بلغة المستخدم + الوصف بالعربية** — `linkedSetOf(primary)` أولاً لحفظ العنوان الأصلي، ثم Arabic results تُستخدم فقط لاستبدال `overview` بالعربي، فيبقى العنوان والبوستر حسب تفضيل المستخدم
- [x] **كاش Browse 24 ساعة** — `BrowseContent` يُسلسل إلى JSON ويُخزن في Room عبر `BrowseCacheDao`، يُستعاد تلقائياً عند إعادة فتح التطبيق

### M6 — Search Comprehensive Overhaul (✅ COMPLETE, Jun 2026)
- [x] **BrowseRepository**: 
  - `SearchPageResult(items, totalPages)` return type → tracks TMDB `totalPages` across all 4 language/media-type calls
  - `searchContent()` + `searchMultiLanguage()` accept `page` param, return `SearchPageResult`
  - `enrichWithRatings` optimized: skips already-enriched items (`normalizedRating != null`), only processes remaining
- [x] **BrowseViewModel**:
  - `searchQuery`, `searchTotalPages`, `searchError` added to `BrowseUiState`
  - `onSearch(query, immediate)`: `immediate=true` (keyboard action) skips 500ms debounce
  - **No immediate `searchResults = emptyList()`** → old results stay visible during debounce (no flash)
  - `searchExhausted` flag → prevents infinite `loadMore` retries after exhaustion
- [x] **BrowseScreen**:
  - `trailingIcon` clear (X) button in SearchBar → calls `onSearch("")` to reset
  - `SearchLoadingState`: spinner + "جاري البحث..." during debounce (instead of wrong "لا توجد نتائج")
  - `SearchErrorState`: "تعذر إكمال البحث" message on failure
  - Result count header: "نتائج البحث عن \"$query\": $count" at top of list
  - Scroll-to-bottom pagination via `LaunchedEffect(nearEnd)` triggers `loadMoreSearch`

### M5 — Browse Data Layer Overhaul (✅ COMPLETE, Jun 2026)
<div dir="rtl">

- [x] **IMDbRatingsApi.kt** (جديد) — جلب ملفات `ratings/{suffix}.json` من البروكسي (100 دلو حسب رقمي IMDb ID الأخيرين)
- [x] **TMDBApi.kt** — إضافة `findByImdbId` (للمحتوى المثبّت)، `externalIds` (ربط TMDB→IMDb)، `discover(@QueryMap)`، `movieSimple`/`tvSimple` (دون append_to_response)، و `minVotes` إلى `discoverMovies`/`discoverTV`
- [x] **TraktApi.kt** — إضافة `trendingMovies`/`trendingShows` endpoint يعيد القائمة حسب عدد المشاهدين (watchers)
- [x] **MediaItem.kt** — إضافة `imdbId` و `normalizedRating` و `normalizedVotes` لحمل بيانات التقييم من IMDb
- [x] **NetworkApiModule.kt** — تسجيل `IMDbRatingsApi` و `TraktApi` في Hilt

**BrowseRepository.kt** — إعادة كتابة بالكامل:
- [x] **المحتوى المثبّت** (`loadPinnedMovies`/`loadPinnedTV`): يجلب 46 فيلم + 18 مسلسل من IMDb IDs الثابتة عبر `findByImdbId`، مقسمة دفعات 10
- [x] **الرائج حالياً** (`loadTrendingNowMovies`/`loadTrendingNowTV`): يسحب من Trakt trending → TMDB detail (بوستر+خلفية) → إثراء تقييمات
- [x] **البحث متعدد اللغات** (`searchContent`): يبحث بالعربية دائماً ويضيف الإنجليزية إذا كان النص لاتينياً، مع احتساب Score الصلة (تطابق تام → بداية → كلمة → تجزئة) وفلترة بالحد الأدنى للأصوات
- [x] **إثراء التقييمات** (`enrichWithRatings`): يحصل على IMDb ID لكل عنصر (من `item.imdbId` أو `external_ids` API مع كاش `imdbIdCache`)، ثم يبحث في دلائل IMDb المقسمة (100 ملف JSON مخزنة في `ratingsCache`) أو OMDb كاحتياطي
- [x] مرشّحات الصلة: يزيد Score للتقييم العالي والملصق (poster) الموجود

**BrowseViewModel.kt** — تعديل:
- [x] `loadContent()`: popularMovies/popularTV من `loadPinned`، trendingMovies/trendingTV من `loadTrendingNow`
- [x] `onSearch()`: يستخدم `repository.searchContent()` مع debounce 500ms
- [x] **BrowseScreen.kt بقي دون تغيير** — التسميات فقط: "الأكثر مشاهدة" → "الرائج حالياً"، وكل المربعات والطباعة كما هي

**مصادر التقييمات**:
- المصدر الأساسي: `shownow.pages.dev/ratings/{suffix}.json` (100 دلو مقسمة)
- الاحتياطي: OMDb API (`?i={imdbId}&plot=short`)
- تنسيق الدلو: `{"tt0111161": [9.3, 3500000], ...}` (تقييم، عدد الأصوات)

**الخط**:
- [x] اكتمل تحديث `Type.kt` و `Theme.kt` لتطبيق خط Alexandria كخط أساسي (يماثل تصميم Cairo)
</div>

### M4 — Notifications + Settings + Polish (⬜ MOSTLY DONE)
- [x] `settings/SettingsScreen.kt` — full settings screen
- [x] `settings/SettingsViewModel.kt` — wraps `UserPreferences` DataStore
- [x] `UserPreferences.kt` — added `ratingScale` preference
- [x] `MainActivity.kt` — injects `UserPreferences`, wires `isDarkMode` to `TVTrackerTheme`
- [x] `NavGraph.kt` — had `Routes.SETTINGS` + `Routes.NOTIFICATIONS`
- [x] `notifications/NotifRepository.kt` + `NotifViewModel.kt` + `NotificationsScreen.kt`
- [x] `getRelativeDate()` — `internal` visibility for cross-package use
- [x] **Remove Lists Feature** (تم في جلسة سابقة): حذف كل ملفات القوائم المخصصة (`listdetail/` بالكامل، `CustomListEntity`, `CustomListItemEntity`, `CustomListDao`, `CustomListItemDao`). أزيلت كل الإشارات من `AppDatabase`, `DatabaseModule`, `NavGraph`, `ProfileRepository/ViewModel/Screen`, `DetailsRepository/ViewModel/Screen`, و `BadgeCatalog`. حذف 4 تعريفات شارات lists و `customLists`/`maxItemsInList` من `BadgeStats`. ProfileScreen الآن تبويبان فقط.
- [ ] Dark/Light theme toggle
- [ ] RTL support verification
- [ ] Error handling pass

## [KNOWN ISSUES & RISKS]
- **ApiClient.kt** uses Retrofit 3.0.0 (kotlinx.serialization converter) — verify `create()` syntax matches Retrofit 3 API
- **WorkerInterceptor.kt** is defined in architecture but needs confirmation on proxy URL rewrites
- **Telegram backup** in M3 must match website's localStorage JSON key format exactly: `ratings`, `lists`, `listItems`, `badges`, `watchLater`, `notifications`
- **Room ↔ Telegram JSON compatibility**: the JSON stored in Telegram is the same structure as Room entities, but we need a serialization adapter layer in M3
- **TMDB image URLs** are constructed manually — consider using Coil's built-in TMDB integration instead
- **Browse ratings enrichment** depends on IMDb bucket files (100 JSON files, ~300KB each) hosted on Cloudflare — must confirm the proxy serves them with correct `Content-Type: application/json` headers
- **Trakt trending → TMDB detail** chain makes N+1 API calls (1 Trakt + N TMDB) — currently 40 parallel calls, could hit rate limits; consider caching or reducing limit
- **OMDB returns HTTP 401** on every request — only bucket API (`shownow.pages.dev/ratings/{suffix}.json`) works for ratings; OMDB is a dead fallback

### Build Status — ✅ `assembleDebug` PASSES
| Issue | Fix |
|---|---|
| Room KSP generates Arabic-Indic digits (`٠` `١`) | `gradle.properties`: `-Duser.language=en -Duser.country=US` |
| Hilt rejects Kotlin 2.4.0 metadata | `ksp(libs.kotlin.metadata.jvm)` override |
| `BuildConfig` unresolved | `buildFeatures { buildConfig = true }` |
| `compileSdk 36 < 37` | Bumped to `compileSdk = targetSdk = 37` |
| `PaddingValues` API wrong | Changed to `PaddingValues(start, top, end, bottom)` |

