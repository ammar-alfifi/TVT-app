# TVTracker — Architecture (living doc)

> يُملأ مع كل مرحلة من BUILD_PLAN.md — للميزات والقرارات انظر BUILD_PLAN.md.

## Layers

- `app` — Navigation 3 + Scaffold + DI تجميع + Deep links
- `core/domain` — نماذج + واجهات مستودعات (BrowseRepository، BrowseFilters…)
- `core/network` — وسيط `https://shownow.pages.dev/api` (لا مفاتيح داخل التطبيق) + DTOs لكل مزوّد
- `core/database` — Room 2.8.5: كيانات + DAOs + `browse_items` + `remote_keys` + `api_cache`
- `core/data` — تنفيذ المستودعات + `BrowseRemoteMediator` + `ApiCacheStore` + مبدّلات DTO→Domain
- `core/ui` — نظام التصميم (M3): ثيم + `TvMediaPosterCard` + `TvStateSection` + `TvRemoteImage` + `TmdbImages`
- `feature/browse` — استكشف: تبويبات + فلاتر + ترقيم + بحث + شاشة شخص

## Navigation (Nav3)

```kotlin
@Serializable sealed interface TvKey : NavKey
data object Home : TvKey                       // استكشف
data class PersonDetails(val personId: Long)   // شاشة شخص
```

Deep link تجريبي: `tvt://person?id=31` → يفتح الشاشة على الشخص مباشرة (يُقرأ في `MainActivity`).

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

## Package

`com.alfifi.tvtracker.*` عبر جميع الوحدات.
