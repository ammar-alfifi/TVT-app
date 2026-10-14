# TVTracker — Architecture (living doc)

> يُملأ مع كل مرحلة من BUILD_PLAN.md — للميزات والقرارات انظر BUILD_PLAN.md.

## Layers

- `app` — Navigation 3 + Scaffold + DI تجميع + Deep links
- `core/domain` — نماذج + واجهات مستودعات (BrowseRepository، DetailsRepository، BrowseFilters…)
- `core/network` — وسيط `https://shownow.pages.dev/api` (لا مفاتيح داخل التطبيق) + DTOs لكل مزوّد
- `core/database` — Room 2.8.5: كيانات + DAOs + `browse_items` + `remote_keys` + `api_cache` + `detail_cache` + جداول المستخدم
- `core/data` — تنفيذ المستودعات + `BrowseRemoteMediator` + `ApiCacheStore` + `DetailsRepositoryImpl` + مبدّلات DTO→Domain
- `core/ui` — نظام التصميم (M3): ثيم + `TvMediaPosterCard` + `TvStateSection` + `TvRemoteImage` + `TmdbImages`
- `feature/browse` — استكشف: تبويبات + فلاتر + ترقيم + بحث + شاشة شخص
- `feature/details` — التفاصيل: Backdrop + AppBar قابل للطي + إحصاءات + مواسم/حلقات + منصات + أزرار الحالة

## Navigation (Nav3)

```kotlin
@Serializable sealed interface TvKey : NavKey
data object Home : TvKey                       // استكشف
data class PersonDetails(val personId: Long)   // شاشة شخص
data class Details(val mediaType: String, val mediaId: Long)  // تفاصيل فيلم/مسلسل
```

Deep links تجريبية: `tvt://person?id=31` و`tvt://details?type=movie|tv&id=278` (يُحلَّلان في `AppNavigation`).

## Browse pipeline (المرحلة 2)

```
BrowseViewModel
  filters: StateFlow<BrowseFilters> ──flatMapLatest──► Pager
  refreshToken ─────────────────────────────────────────┘
        │
        ▼
  Pager(config=20, remoteMediator=BrowseRemoteMediator, pagingSourceFactory=room.pagingSource(label))
        │                                              ▲
        │                                              │ Room هو مصدر الحقيقة
        ▼                                              │
  LazyPagingItems ──► LazyVerticalGrid (أعمدة تكيّفية 3/5/7)
```

- **مفتاح الكاش** = `BrowseFilters.label` (حتمي، يشمل النوع/الوضع/الأنواع/السنة/الترتيب/الأصوات/المنصات/المنطقة/اللغة).
- **RemoteMediator**: `initialize` يتخطّى التحديث إذا كان الجدول ممتلئاً (تشغيل أوفلاين بلا شبكة)، و`load` يجلب صفحة واحدة ويكتبها مع المؤشر داخل معاملة واحدة (`TransactionRunner`).
- **Pull-to-refresh**: `refresh(filters)` يمسح صفوف المفتاح + المؤشر ثم يُبنى Pager جديد → `LAUNCH_INITIAL_REFRESH`.
- **Metadata** (أنواع/منصات): تُخزَّن في `api_cache` بمهلة 24 ساعة.

## قرارات معمارية (المرحلة 2)

| القرار | السبب |
|---|---|
| `TransactionRunner` كواجهة `fun interface` | فصل `withTransaction` لاختبار RemoteMediator دون Room/Robolectric |
| `BrowsePreferences` كواجهة فوق DataStore | قابلية الاختبار (Fake في اختبارات ViewModel) |
| أعمدة تكيّفية عبر `BoxWithConstraints` (3/5/7) | نقطة توقف Compact/Medium/Expanded دون تبعية adaptive إضافية |
| **إسقاط Trakt للتبويب «رائج»** | مسار `trakt/*` في الوسيط المُنشَر يعيد 404، وصور Trakt روابط مطلقة غير متوافقة مع بناء بوسترات TMDB — لذا «رائج» = TMDB trending (movie/tv week) عبر نفس خط الأنابيب |
| البحث كشاشة داخل الميزة (Overlay) + `BackHandler` | تفادي تعقيد وجهة تنقّل منفصلة؛ الحالة محفوظة في `SearchViewModel` |
| فلاتر في DataStore بدل URL | المكافئ الأندرويدي لمزامنة URL في الويب: نجاة من موت العملية |

## Details pipeline (المرحلة 3)

```
DetailsViewModel
  observeDetails ──► detail_cache (JSON) ──► MediaDetails   (يُعرض فوراً، حتى أوفلاين)
  refreshDetails ──► TMDB details ─┐
                     IMDb rating ──┼─► CachedDetailsPayload ──► detail_cache
                     providers ────┤        (+ روابط Watchmode)
                     watchmode ────┘
  observeUserState ──► user_media   (مشاهدة لاحقاً/إعجاب/تقييم/مراجعة)
  observeEpisodeStates ──► episodes (شوهد/تقييم الحلقة)
```

- **كاش التفاصيل لا ينتهي**: على عكس `api_cache` (6 ساعات)، تُخدَم حمولة `detail_cache` دائماً
  ليعمل «زيارة أولى ثم أوفلاين». `fetchedAt` يقود **تحديثاً خلفياً** فقط بعد 24 ساعة؛ وعند فشل
  الشبكة يبقى الكاش معروضاً بلا خطأ.
- **نجاح جزئي**: تقييم IMDb يُجلب داخل `runCatching` — فشله (أو غياب `imdb_id`) لا يُسقط التجميع،
  وكذلك `watch/providers` وWatchmode. الحقول الناقصة تبقى `null` والواجهة تتكيّف.
- **الأزرار الشخصية** تكتب مباشرة في Room (`user_media` / `episodes`) فينعكس «شوهد» على المكتبة
  والإحصاءات في المراحل التالية.
- **الروابط الخارجية** (TMDB/YouTube/المعرض/المنصات) تُفتح في **Custom Tab** لا داخل مهمة التطبيق.

## قرارات معمارية (المرحلة 3)

| القرار | السبب |
|---|---|
| تخزين **حمولة DTO** في `detail_cache` بدل نموذج Domain | إبقاء `core:domain` بلا تبعية تسلسل؛ المخطّطات الشبكية هي @Serializable أصلاً |
| `TransactionRunner`/fakes بدل Robolectric | اختبار المستودع بلا قاعدة بيانات حقيقية |
| تحليل الـDeep link بـ`java.net.URI` | قابلية الاختبار على JVM (بلا `android.net.Uri`) |
| `rememberPosterTint` (Palette + Coil، `allowHardware(false)`) | صبغة Header مشتقة من البوستر (N6) مع تراجع آمن عند الفشل |
| تقييم النجوم 5 نجوم → مقياس 0–5 | مطابق لمقياس الويب الافتراضي (`personalRatingScale=5`)؛ نصف النجمة يأتي مع إعداد المقياس (المرحلة 8) |

## Package

`com.alfifi.tvtracker.*` عبر جميع الوحدات.
