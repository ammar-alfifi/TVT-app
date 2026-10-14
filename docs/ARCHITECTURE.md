# TVTracker — Architecture (living doc)

> يُملأ مع كل مرحلة من BUILD_PLAN.md — للميزات والقرارات انظر BUILD_PLAN.md.

## Layers

- `app` — Navigation 3 + Scaffold + DI تجميع + Deep links
- `core/domain` — نماذج + واجهات مستودعات (BrowseRepository، DetailsRepository، BrowseFilters…)
- `core/network` — وسيط `https://shownow.pages.dev/api` (لا مفاتيح داخل التطبيق) + DTOs لكل مزوّد
- `core/database` — Room 2.8.5 (v5): كيانات + DAOs + `browse_items` + `remote_keys` + `api_cache` + `detail_cache` + جداول المستخدم
- `core/data` — تنفيذ المستودعات + `BrowseRemoteMediator` + `ApiCacheStore` + `DetailsRepositoryImpl` + `LibraryRepositoryImpl` + `ProfileRepositoryImpl` + مبدّلات DTO→Domain
- `core/ui` — نظام التصميم (M3): ثيم + `TvMediaPosterCard` + `TvLibraryCard` + `TvStatCard` + `TvBadgeCard` + `TvStateSection` + `TvRemoteImage` + `TmdbImages`
- `feature/browse` — استكشف: تبويبات + فلاتر + ترقيم + بحث + شاشة شخص
- `feature/details` — التفاصيل: Backdrop + AppBar قابل للطي + إحصاءات + مواسم/حلقات + منصات + أزرار الحالة
- `feature/library` — مكتبتي: مشاهدة لاحقاً/تمت مشاهدته/تقييماتي/قوائمي + محرّر القوائم + سحب-وإفلات + تصدير
- `feature/profile` — حسابي: رأس + إحصاءات + تبويبات (ثابتة + قائمة لكل قائمة) + الشارات + المشاركة
- `core/notifications` — قنوات النظام + ناشِر الإشعارات + عامل WorkManager + الجدولة (`NotificationSchedule`)
- `feature/notifications` — مركز الإشعارات: سجل بقنواته + إعدادات الأنواع + «فحص الآن»

## Navigation (Nav3)

```kotlin
@Serializable sealed interface TvKey : NavKey
data object Home : TvKey                       // استكشف  (تبويب جذري)
data object Library : TvKey                    // مكتبتي (تبويب جذري)
data object Profile : TvKey                    // حسابي  (تبويب جذري)
data object Notifications : TvKey              // الإشعارات (تبويب جذري)
data class PersonDetails(val personId: Long)   // شاشة شخص
data class Details(val mediaType: String, val mediaId: Long)  // تفاصيل فيلم/مسلسل
data class CustomListDetail(val listId: Long)  // قائمة مخصّصة
data class CustomListEditor(val listId: Long?) // إنشاء/تعديل قائمة (null = إنشاء)
data object Badges : TvKey                     // شاشة الشارات
data class SharedProfile(val data: String)     // ملف مشترك (حمولة الرابط)
```

شريط التنقّل السفلي (`NavigationBar`) يظهر في الوجهات الجذرية الأربع (`Home`/`Library`/`Notifications`/`Profile`)
مع شارة غير المقروء على تبويب الإشعارات؛ اختيار تبويب يقصّ المكدّس إلى الجذر ثم يضيف الوجهة المطلوبة
(فيبقى زر الرجوع يعمل منطقياً).

Deep links تجريبية: `tvt://person?id=31`، `tvt://details?type=movie|tv&id=278` (وقد تحمل `&notif_id=NN`
من نقرة إشعار)، `tvt://profile?data=<base64url>` (تُحلَّل في `DeepLinks.kt`).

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

## Library pipeline (المرحلة 4)

```
LibraryViewModel
  observeStats ────► combine(6 عدّادات Room) ──► LibraryStats   (حيّ: يتبع كل كتابة)
  observeWatchlist(mediaType) ─┐
  observeWatched(mediaType)   ─┼──flatMapLatest(kind)──► الشبكات
  observeRated ────────────────┘        (تصفية/ترتيب في LibraryUiState.visibleRated)
  observeLists ──► CustomListSummary (قائمة + COUNT بعناصرها في استعلام واحد)

CustomListDetailViewModel
  observeListItems(listId) ──► LibraryItem(position)
  onMove(from,to) ──► moved() ──► optimistic state ──► reorderList() داخل معاملة

AddToListSheet ──► observeListIdsFor(mediaId) (عضوية) + createList/addToList
```

- **Room هو مصدر الحقيقة للترتيب**: السحب يكتب `custom_list_items.position` فوراً، لذا نجاة الترتيب من
  تدوير الشاشة (وموت العملية) مضمونة بنيوياً لا بحالة محفوظة في الـComposition.
- **`user_media.isWatched`/`watchedAt`**: العلم على مستوى العمل (مقابل `watched_<id>`/`watch_date_<id>` في
  الويب)، يُكتب من زر «شوهد» في التفاصيل ويظهر في تبويب «تمت مشاهدته» وإحصاء «تمت مشاهدته».
- **`episodes.seasonTotal`**: يُخزَّن عند تعليم حلقة (من عدد حلقات الموسم المحمَّل) ليتيح عدّ «المواسم المكتملة»
  بلا استعلامات شبكة: `HAVING COUNT(*) >= MAX(seasonTotal)`.
- **التصدير نقيّ في Domain**: `LibraryExportFormatter` (JSON مهرَّب + نص مرقَّم بروابط TMDB) — نفس الدالة
  المُختبرة هي التي تُعرض في المعاينة وتُشارَك/تُنسخ.
- **ورقة «أضف إلى قائمة»** تُستضاف في `:app` (لا اعتماد بين `feature:browse`/`feature:details` و`feature:library`):
  الشبكة تفتحها بالضغط المطوّل والتفاصيل بزر «قائمة».

## قرارات معمارية (المرحلة 4)

| القرار | السبب |
|---|---|
| إضافة `isWatched`/`watchedAt` إلى `user_media` | الويب يملك علماً مستقلاً لكل عمل وإحصاء «تمت مشاهدته»؛ نموذج §4 لم يكن يشمله |
| `seasonTotal` في `episodes` | عدّ «المواسم المكتملة» محلياً بلا جلب مواسم كاملة |
| `moved(from, to)` كدالة نقية في Domain | منطق الترتيب قابل للاختبار بلا Compose/DB، والـViewModel يبقى رقيقاً |
| `CustomListSummary` (projection) | بطاقات القوائم تحتاج عدد العناصر: استعلام واحد بدل N |
| غلاف القائمة = رابط صورة فقط | لا مسار رفع في الوسيط المُنشَر + قاعدة «بلا مفاتيح داخل التطبيق» |
| تصدير عبر `ACTION_SEND` نصي + حافظة | يكفي لـJSON/نص بلا FileProvider ولا ملفات مؤقتة |

## Profile & badges pipeline (المرحلة 5)

```
ProfileRepositoryImpl
  observeBadgeStats ── combine(Room×9) ──► BadgeStats   (نفس gatherStats للويب)
       │
       ├─► BadgesEvaluator.evaluate(stats, unlockedIds) ──► BadgesCatalog (24 شارة)
       │        │
       │        └─► checkBadges(): كتابة BadgeEntity + إرجاع الجديد
       │
  observeStats ────────► ProfileStats (رأس الشاشة)
  observeBadges ───────► UnlockedBadge(tier, unlockedAt)
  observeProfile ──────► UserProfile  (DataStore profile_prefs)

BadgeWatcherViewModel (:app) ── observeBadgeStats.distinctUntilChanged() ──► checkBadges()
                                        └── SharedFlow<BadgeDefinition> ──► Snackbar عام

ShareProfileDialog ── ShareProfileCard داخل GraphicsLayer ──► Bitmap ──► PNG في cacheDir
                              └── FileProvider ──► ACTION_SEND (image/png)
                     └── shareLink(): JSON مضغوط ──► base64url ──► tvt://profile?data=…
                                                        └── SharedProfileRoute (قراءة فقط)
```

- **الفحص «عند كل كتابة» بلا ربط `setItem`**: الويب يرقّع `localStorage.setItem` ويؤجّل الفحص؛ هنا لقطة
  الإحصاءات تدفّق Room، فأي كتابة (تقييم/قائمة/مفضّل شخص/اشتراك) تُعيد الإصدار تلقائياً — نفس العقد بلا مؤقّت.
- **الشارات تُخزَّن لا تُحسب**: `badges(badgeId, tier, unlockedAt)` سجلّ دائم، فتاريخ الفتح يبقى بعد إعادة التشغيل.
- **`old_school` بلا شبكة**: `user_media.releaseDate` يُلتقط عند أول تفاعل مع العمل، فيصبح عدّ «ما قبل 1990»
  استعلاماً محلياً بدل فحص TMDB لكل فيلم مشاهد كما يفعل الويب.
- **الرابط المشارك**: حمولة JSON بمفاتيح قصيرة (`n,p,l,w,r,q,k,s,e,g,b`) بلا `gzip` — الرابط الناتج ~230 حرفاً،
  و`SharedProfileRoute` يقرؤه بلا إنترنت. الرابط السحابي المتوافق مع الويب يأتي مع المرحلة 7.
- **صورة المشاركة بلا صور شبكية**: البطاقة أيقونات ونصوص فقط، فتوليد الـBitmap فوري وحتمي (Coil لم يكن لينتهي).

## قرارات معمارية (المرحلة 5)

| القرار | السبب |
|---|---|
| نقل `TvStatCard` إلى `core:ui` | المكتبة والحساب يعرضان نفس البطاقة تماماً |
| `ProfileHeaderStore` خلف واجهة | `ProfileRepositoryImpl` يُختبر بالكامل على JVM بلا DataStore |
| `badges.tier` نصّية | الصف يوصف نفسه (bronze/silver/gold/platinum) كما أسماء الويب |
| لون «مفتوح» بلون الثيم لا بلون الطبقة | يطابق الويب (`--accent`) ويُبقي نصّ البلاتيني مقروءاً |
| `tvt://profile?data=` بدل رابط سحابي | لا سحابة قبل المرحلة 7؛ نفس نقطة الدخول ستنتقل إليها |
| `unlocked` صريحة في `TvBadgeCard` | الملف المشترك يحمل معرّفات الشارات بلا تواريخ فتح |

## Notifications pipeline (المرحلة 6)

```
NotificationSchedule (WorkManager)
  schedulePeriodic(1..24h) ── قيود: شبكة + بطارية غير منخفضة
  runCheckNow() ───────────── مُعجَّل، قيود: شبكة فقط (شرط WorkManager للمُعجَّل)
        │
        └─► NotificationsWorker ─► NotificationRepository.checkNow(force)
                                     │  بوابة الفاصل الزمني (notification_last_check)
                                     ▼
                              NotificationEngine.run(settings)
   subscriptions ─► TMDB tv/{id} ─► NotificationRules.evaluateSubscription ─┐
   favorite_people ─► person credits ─► نافذة -30..90 ─────────────────────┤
   trending ─► discover(SA, flatrate|free) ─► تبريد 72س ───────────────────┤
   recommendations ─► أعلى 5 تقييمات ─► /recommendations ─► تبريد 7 أيام ───┤
   daily_discovery ─► trending/all/day ─► مفتاح اليوم ─────────────────────┤
   passive_watched ─► مشاهَد غير مشترَك ─► سقف 2/يوم ──────────────────────┤
                                                                           ▼
                        INSERT OR IGNORE (dedupKey فريد) ─► AppNotification
                                     │
                    NotificationPoster.post() ─► قناة النظام ─► ACTION_VIEW
                                     │                             tvt://details?…&notif_id=
                                     └─► السجل في Room ─► شارة الشريط السفلي
```

- **الفصل نقي/غير نقي:** كل قرار في `NotificationRules` (دوال خالصة تأخذ `now` و`zone` والمصادر وتُرجع
  `SubscriptionOutcome`)، و`NotificationEngine` يوفّر البيانات ويكتب النتائج فقط — فالمنطق كله يُختبر بساعة
  ثابتة وبلا شبكة، والتنفيذ لا يحمل أي شرط قابل للاختبار.
- **إلغاء التكرار مفروض بقاعدة البيانات:** فهرس فريد على `dedupKey` + `INSERT OR IGNORE`، بدل
  `history.some(n => n.id === id)` في الويب — لا يمكن أن يُسجَّل حدث مرتين حتى عبر عمليتين.
- **التبريد لكل وسيط:** `countRecentForMedia` يعادل `hasRecentNotificationForMedia` (72س للرائج، 7 أيام للتوصيات).
- **الاشتراك غير مُهيّأ أول مرة:** `lastKnownSeason = null` ⇒ أول فحص يسجّل خط الأساس بصمت، فلا يُعلن عن
  حلقة عُرضت قبل الاشتراك (الويب يبذر `S1E1` فيُعلن آخر حلقة).
- **قناة صامتة للرائج:** `IMPORTANCE_LOW` + `setSilent` للأولوية المنخفضة (مشاهدة سلبية)، فلا تهتزّ أبداً.
- **Doze بلا استثناءات:** لا يُطلب أي إعفاء من تحسين البطارية؛ تُشرح النتيجة للمستخدم في بطاقة الإعدادات،
  و«فحص الآن» يوفّر التحقق الفوري.

## قرارات معمارية (المرحلة 6)

| القرار | السبب |
|---|---|
| `NotificationSchedule` بواجهة | الشاشة واختباراتها لا تعرف WorkManager؛ `WorkInfo` يبقى داخل التنفيذ |
| القيود مفصولة (دورية/مُعجَّلة) | `build()` يرفض أي قيد غير الشبكة/التخزين للعمل المُعجَّل (عطل حقيقي أُصلح) |
| `notification_state` في Room لا DataStore | خرائط `passive_last_season_*`/`last_status_*` مفتاحية، والاستعلامات أسهل |
| `Scheduled` في `Application` لا في ViewModel | الجدولة تتبع الإعدادات لعمر العملية، لا لعمر شاشة |
| نصوص الإشعارات عربية في `core:domain` | محتوى منتج كالويب (نفس قرار كتالوج الشارات) |

## Package

`com.alfifi.tvtracker.*` عبر جميع الوحدات.
