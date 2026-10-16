# خطة تحسين الأداء — TVTracker

> الحالة: مسودة معتمدة على مسح معمّق للكود (2026-10-15).
> المبدأ: **القياس أولاً**، ثم إصلاح أعلى 20% التي تُنتج 80% من الأثر.

## حالة التنفيذ (تحديث 2026-10-15)

نُفِّذت المرحلتان A وB كاملتين تقريباً، مع أجزاء من C وD. البناء (`:app:assembleDebug`) واختبارات الوحدة (`testDebugUnitTest`) ناجحة.

| البند | الحالة | ملاحظة |
|---|---|---|
| A1 `buildDashboard`/`topPeople` | ✅ | `flowOn(Default)` + خريطة O(1) + تخطي فك JSON لغير المتتبَّع عبر `cacheKey`. مع اختبار جديد. |
| A2 نقل transforms عن Main | ✅ | `flowOn(Default)` في `DetailsRepositoryImpl.observeDetails`. |
| A3 `resortByRating` | ✅ | معاملة واحدة + تخطٍّ إن لم يتغيّر الترتيب. |
| A4 ذاكرة shards | ✅ | LRU محدود (3) + `Mutex`. وأُصلح سباق خيوط في `fetchShardRatings`. |
| B1 حسابات UiState في التركيب | ✅ | `remember` في `ProfileContent` و`LibraryContent`. |
| B2 تجميع الإشعارات | ✅ | `remember` خارج جسم التركيب. |
| B3 `SimpleDateFormat` | ✅ | استُبدل بـ `java.time.DateTimeFormatter` ثابت. |
| B4 `Modifier.composed` | ⏸️ مؤجّل | الدوال غير مستخدمة (كود ميت)؛ لا أثر أداء حالي. |
| B5 كتابة `ThemeState` أثناء التركيب | ✅ | `SideEffect` + `frostedGlass` عبر `composed`. |
| B6 المخطط اللوني الديناميكي | ✅ | `remember(context)`. |
| B7 استقرار UiState | ✅ | أُضيفت الأصناف صراحةً إلى `compose_compiler_config.conf`. |
| B8 lambdas الملاحة | ✅ | `remember` على `onAddToList` و`provider`. |
| C1 OkHttp cache | ⏸️ مؤجّل | التغطية الحالية عبر Room `ApiCacheStore`؛ يحتاج قرار TTL. |
| C2 تهيئة Coil | ⏸️ مؤجّل | الإعدادات الافتراضية (25% ذاكرة / ديسك) كافية حالياً. |
| C3 تسجيل HTTP في debug | ✅ | `BODY` → `BASIC` (Chucker يبقى يسجّل كامل الأجسام). |
| C4 إزالة تكرار الإثراء | ⏸️ مؤجّل | `resolve` مُخزَّن مؤقتاً؛ تحسين تحرّري مصحوب بمخاطر. |
| D1 Baseline Profile | ⏸️ | يتطلب جهازاً/محاكياً وتشغيل Macrobenchmark. |
| D2 Configuration Cache | ✅ | مُفعّل مع `problems=warn`. |
| D3 KSP/DEX audit | ⏸️ | يحتاج قياس حجم APK قبل/بعد. |
| D4 أسطر التتبّع في R8 | ✅ | `-keepattributes SourceFile,LineNumberTable,...`. |

> ملاحظة: بوابة `detekt` حمراء أصلاً في الشجرة الحالية (96 ملاحظة في 8 وحدات، معظمها من عمل قيد الإنجاز غير مُودَع). لم تُدخِل تعديلات هذه الخطة أي ملاحظة جديدة بعد إصلاح واحدة.

---

## 1. الأهداف والمؤشرات (KPIs)

| المؤشر | الوضع الحالي | الهدف |
|---|---|---|
| زمن الإقلاع البارد (Cold Start) | غير مقيس (لا Baseline Profile) | قياس عبر Macrobenchmark ثم تحسين ≥ 30% |
| Jank / إسقاط الإطارات | غير مقيس — توجد بؤر معروفة (Dashboard, ترتيب التقييمات) | 0 إطار متأخر > 16ms في الشاشات الرئيسية |
| إعادة التركيب (Recomposition) | حسابات `get()` ثقيلة داخل التركيب | تصفير الحسابات المتكررة؛ استعمال `remember`/`derivedStateOf` |
| استهلاك الذاكرة | ذاكرة shard غير محدودة (`shardMemory`) | سقف ثابت للتخزين المؤقت في الذاكرة |
| زمن استجابة الشبكة | لا HTTP cache؛ طلبات تحقق متكررة | تقليل الطلبات المتكررة عبر Cache + ضبط TTL |
| زمن البناء | Configuration Cache مُعطّل | تفعيله + قياس أثره |

---

## 2. المرحلة 0 — التأسيس: القياس قبل التحسين

بدون أرقام لا يمكن إثبات التحسين. تُنفَّذ أولاً وتبقى مفعّلة في CI.

| # | المهمة | الملفات | معيار القبول |
|---|---|---|---|
| M1 | تفعيل Compose Compiler metrics/reports (الخاصيتان معرّفتان وغير مفعّلتين) | `gradle.properties` ← `enableComposeCompilerMetrics=true`, `enableComposeCompilerReports=true` | تولّد تقارير stability/recomposition في `build/compose_compiler/` |
| M2 | إضافة `androidx.profileinstaller` + `androidx.benchmark:baselineprofile` (مخطط مسبقاً في BUILD_PLAN N5) | `gradle/libs.versions.toml`, وحدة `:baselineprofile` جديدة | ملف Baseline Profile يُولَّد بنجاح |
| M3 | وحدة Macrobenchmark: قياس Cold/Hot Startup + Scroll (FrameTimingMetric) | `:macrobenchmark` | أرقام قابلة للتكرار على جهاز/محاكي واحد موثّق |
| M4 | قياس إعادة التركيب: Layout Inspector counters + `RecomposeHighlighter` في الـ debug builds | `core/ui` | قائمة مرتبة بالكوسبوز الأعلى إعادة تركيب |
| M5 | جلسة تشخيص نظيفة: StrictMode (مفعّل debug) + LeakCanary — توثيق أي مخالفات متبقية | — | 0 مخالفة main-thread / تسريب |

---

## 3. المرحلة A — الحرجة: مسارات البيانات الثقيلة (أعلى أثر على السلاسة)

### A1 — `buildDashboard` و`topPeople` (الأولوية القصوى)
**المشكلة:** `ProfileRepositoryImpl.observeDashboard()` يُعيد بناء لوحة التحكم عند **كل** كتابة في `user_media`/`episodes`، ويشمل:
- فك JSON لكل صفوف `detail_cache` (`topPeople`) داخل `Flow.map` → يعمل على **Main thread**.
- بحث `episodes.sumOf { rows.firstOrNull { … } }` ← تعقيد O(episodes × rows).

**الحل:**
1. `flowOn(Dispatchers.Default)` على خط الـ transform كله.
2. استبدال `firstOrNull` بـ `associateBy(mediaId)` — O(n+m).
3. إخراج `topPeople` من مسار كل كتابة: إمّا (أ) حسابه في استعلام Room مجمّع، أو (ب) حسابه عند تغيّر `detail_cache` فقط (`flatMapLatest` على ذلك الجدول)، أو (ج) تخزين النتيجة في كيان ماديّ (جدول ملخّص) يُعاد حسابه في خيط خلفي.
4. تجميع ما أمكن في استعلامات SQL (COUNT/SUM/ORDER BY) بدل تحميل الجداول كاملة إلى الذاكرة.

**الملفات:** `core/data/.../repository/ProfileRepositoryImpl.kt`, `core/database/.../dao/UserMediaDao.kt`, `DetailCacheDao.kt`.
**القبول:** لا عمل JSON-decode على Main؛ زمن `buildDashboard` على بيانات 500 عنصر < 16ms على خيط خلفي.

### A2 — نقل transforms الثقيلة عن Main thread
**المشكلة:** `DetailsRepositoryImpl.observeDetails` يفك JSON كامل payload في `Flow.map` بدون `flowOn` → على Main مع كل انبعاث Room.
**الحل:** `flowOn(Dispatchers.Default)` لكل decode/aggregate transform في `core/data` (تفتيش شامل للمستودعات). معيار: صفر `map`/`transform` ثقيلة بدون `flowOn` في `core/data`.

### A3 — `resortByRating` وعاصفة إبطال Room
**المشكلة:** بعد كل صفحة إثراء، `RatingsRepositoryImpl.resortByRating` يحمّل **كامل** تسمية التصفح، يرتّب في الذاكرة، ثم يستدعي `updateBrowseOrder` **لكل صف على حدة** → عشرات الكتابات → انبعاثات تكرارية وإعادة تركيب لشبكة التصفح.
**الحل:**
1. تجميع التحديثات في `withTransaction { … }` واحد، أو استعلام `UPDATE` مرتّب واحد.
2. تخطّي إعادة الترتيب إذا لم يتغيّر الترتيب فعلياً (مقارنة قبل الكتابة).
3. تقييد إعادة الترتيب إلى حالات تغيّر التقييم فعلاً.

**الملفات:** `core/data/.../repository/RatingsRepositoryImpl.kt`, `RatingsDao.kt`.
**القبول:** كتابة Room واحدة لكل عملية إعادة ترتيب (transaction)؛ لا إعادة تركيب ملحوظة للشبكة أثناء التمرير.

### A4 — ذاكرة التخزين المؤقت للـ shards
**المشكلة:** `shardMemory = mutableMapOf<String, …>` غير محدودة (تنمو بلا حد)، وغير آمنة للخيوط (تُكتب من نطاق Default متعدد الخيوط).
**الحل:** `LinkedHashMap` محدود بـ LRU (مثل 3 shards) داخل `Mutex`، أو `ConcurrentHashMap` مع حذف الأقدم عند الحد الأقصى.
**القبول:** سقف ذاكرة ثابت موثّق؛ لا تنبيهات سباق خيوط في الفحوصات.

---

## 4. المرحلة B — إعادة التركيب في Compose (السلاسة البصرية)

| # | المهمة | الملفات | معيار القبول |
|---|---|---|---|
| B1 | تحويل حسابات UiState الثقيلة من `get()` المتكرر إلى قيم محسوبة في ViewModel أو `remember`/`derivedStateOf` — خصوصاً: `ProfileUiState` (visibleRated/visibleWatchlist/tabs/points/level/unlockedIds), `LibraryUiState.visibleRated`, `NotificationsUiState.visible` | `feature/profile/.../ProfileUiState.kt`, `ProfileContent.kt` (827 سطر — **صفر `remember`**), `feature/library/.../LibraryUiState.kt`, `LibraryContent.kt:363`, `NotificationsContent.kt:174` | حساب واحد لكل تغيّر بيانات، لا لكل إعادة تركيب |
| B2 | تجميع الإشعارات `groupBy { notificationDayGroup(...) }` داخل التركيب → `remember(state.visible)` أو تجميع في ViewModel | `feature/notifications/.../NotificationsContent.kt:174` | لا groupBy في جسم التركيب |
| B3 | إزالة تخصيص `SimpleDateFormat` في كل استدعاء داخل التركيب → `java.time.format.DateTimeFormatter` (الـ desugaring مفعّل) ثابت عبر `remember`/كائن رفيق | `core/ui/component/TvBadgeCard.kt:123`, `feature/notifications/.../NotificationVisuals.kt:65` | صفر تخصيص formatter داخل التركيب |
| B4 | استبدال `Modifier.composed` (clickableOnce/fade/shimmer) بدوال Modifier عادية أو ModifierNode — تجنّب تكلفة المصنع لكل عنصر في القوائم | `core/ui/extension/ViewExtensions.kt` | لا `Modifier.composed` في مسارات القوائم |
| B5 | إصلاح `ThemeState.darkModeState.value = …` أثناء التركيب في MainActivity + قراءته داخل مصنع `Modifier.frostedGlass` (خارج التركيب — لا يضمن إعادة التركيب) | `app/.../MainActivity.kt`, `core/ui/theme/ThemeState.kt`, `core/ui/extension/ViewExtensions.kt` | الكتابة في `SideEffect`؛ القراءة ضمن تركيب مستقر |
| B6 | تذكّر `dynamicDark/LightColorScheme(context)` داخل `BaseTheme` | `core/ui/theme/Theme.kt` | لا إعادة بناء الثيم في كل إعادة تركيب |
| B7 | توسيع `compose_compiler_config.conf` ليشمل UiState classes (أو تعليمها `@Immutable`) — أضف `com.alfifi.tvtracker.feature.**UiState` وما يُعاد من mappers كأنواع مستقرة | `compose_compiler_config.conf` + تدقيق تقرير M1 | 0 كلاس "غير مستقر" في تقرير الـ compiler في المسارات الحارة |
| B8 | تذكّر الـ lambdas المتغيّرة في `tvEntryProvider` (`onAddToList = { … }` جديد كل إعادة تركيب) | `app/.../navigation/AppNavigation.kt` | `remember` على الـ callbacks المشتقة |

---

## 5. المرحلة C — الشبكة والصور

| # | المهمة | التفاصيل | معيار القبول |
|---|---|---|---|
| C1 | تقييم/إضافة `okhttp3.Cache` | اليوم لا يوجد HTTP cache إطلاقاً؛ التغطية عبر Room `ApiCacheStore` فقط. أضف cache ديسك محدود (10–20MB) مع `Cache-Control` من الخادم حيث أمكن، أو وثّق قرار عدم الحاجة إليه | الطلبات المتكررة (تفاصيل/أنواع/مزوّدون) تُخدَم من الكاش؛ سقف حجم موثّق |
| C2 | تكوين Coil `ImageLoader` مخصص | اليوم إعدادات Coil الافتراضية: حجم الذاكرة/الديسك cache غير مضبوط، `crossfade(true)` في كل مكان. اضبط أحجام الكاش، واستعمل `size()` مطابقاً لأبعاد العرض (`TmdbImages` مضبوط جيداً — استمر) | تقليل إعادة تحميل الصور عند التمرير للخلف؛ توثيق الأحجام |
| C3 | تخفيف debug BODY logging في `HttpLoggingInterceptor` أثناء التمرير المكثف (حدّه BASIC أو اجعله قابلاً للتبديل) | `core/network/.../BaseHttpClient.kt` | قياس قبل/بعد في الـ debug builds |
| C4 | مراجعة تدفق الإثراء (IMDb fan-out) | `MAX_ID_CONCURRENCY = 3` + `MAX_SHARD_CONCURRENCY = 2` بعد كل صفحة وبعد كل انبعاث في المكتبة — تحقّق من عدم تكرار الإثراء لنفس العناصر ووجود إلغاء واضح (`transformLatest` بدل `onEach` إن لزم) | لا طلبات إثراء مكررة لعناصر مُثرية سلفاً |

---

## 6. المرحلة D — البناء والإصدار (أداء التطوير وحجم APK)

| # | المهمة | الملفات | معيار القبول |
|---|---|---|---|
| D1 | **Baseline Profile** (يغطي: الإقلاع، التصفح، التفاصيل، المكتبة، الملف الشخصي) — مُخطط أصلًا في BUILD_PLAN §9/N5 | `:baselineprofile` | تحسين زمن الإقلاع ≥ 30% في Macrobenchmark |
| D2 | تفعيل Configuration Cache | `gradle.properties` ← `org.gradle.configuration-cache=true` | بناء ثانٍ أسرع بوضوح؛ 0 مشاكل عدم التوافق |
| D3 | تفعيل KSP incremental + مراجعة أثر `material-icons-extended` وLottie على DEX (R8 يخفّفهما في release — تحقّق من مخرجات `mapping.txt`) | `gradle.properties`, `core/ui/build.gradle.kts` | حجم APK release موثّق قبل/بعد |
| D4 | إصلاح `proguard-rules.pro`: إلغاء تعليق `-keepattributes SourceFile,LineNumberNumber` لاستعادة أسطر التتبع في الإصدارات | `app/proguard-rules.pro` | تتبع حادثة release مقروء |

---

## 7. الترتيب الزمني المقترح

```
الأسبوع 1:  المرحلة 0 (M1–M5)          ← القياس + خط الأساس
الأسبوع 2:  المرحلة A (A1–A4)           ← أعلى أثر: سلاسة البيانات
الأسبوع 3:  المرحلة B (B1–B8)           ← إعادة التركيب
الأسبوع 4:  المرحلة C + D1 (C1–C4, D1)  ← الشبكة + Baseline Profile
الأسبوع 5:  D2–D4 + إعادة القياس وتوثيق الفروقات
```

كل مرحلة تُقفل بتقرير قياس **قبل/بعد** (نفس الجهاز، نفس البيانات، 3 تشغيلات متوسّطة).

---

## 8. المخاطر

| المخاطر | التخفيف |
|---|---|
| نقل العمل لخلفية الأخطاء قد يغيّر ترتيب الانبعاثات (timing) | الاعتماد على Room SSOT واختبارات التكامل الحالية |
| تعديل `resortByRating` قد يؤثر على منطق النسخ الاحتياطي/الترتيب المرئي | اختبارات وحدة للترتيب قبل/بعد + snapshot |
| Baseline Profile يضيف تعقيد بناء | نسخة أولى تغطي شاشتين فقط ثم توسعة |
| HTTP cache قد يخدم بيانات قديمة (TTL عبر Room حالياً) | ضبط `max-age` منسجم مع TTL الحالية (6h/24h) أو الالتزام بـ `no-network` + الكاش الحالي |
| R8 + قواعد جديدة (D4) | تجربة release build واختبار تنفيذي قبل الدمج |

---

## 9. كيف نقيس (الأدوات)

- **Macrobenchmark** (StartupTimingMetric, FrameTimingMetric) — إقلاع وتمرير.
- **Perfetto / App Performance Profiler** في Android Studio — خيوط Main أثناء التمرير.
- **Compose Compiler reports** — استقرار الأنواع.
- **Layout Inspector → Recomposition Counters** — عدد عمليات إعادة التركيب لكل composable.
- **LeakCanary + StrictMode** (debug) — تسريبات ومخالفات main-thread.
- **Chucker** — مراجعة الطلبات المتكررة.

---

*مرجع معماري: `BUILD_PLAN.md` (المرحلة 9 — «تحصين الجودة والأداء») و`docs/ARCHITECTURE.md`.*
