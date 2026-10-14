# TVTracker — خطة البناء الشاملة
## Android · Kotlin · Jetpack Compose · Material 3

| | |
|---|---|
| **التاريخ** | 2026-10-12 |
| **المصدر (هندسة عكسية)** | `github.com/ammar-alfifi/tvt-web` (TVTracker / ShowNow / mlib) — تحليل REA ثابت |
| **القالب الأساس** | MVVMTemplate (Drjacky) الموجود في هذا المستودع — Clean Architecture + MVVM متعدد الوحدات |
| **الحالة** | **تنفيذ جارٍ — المرحلة 0 ✅ والمرحلة 1 ✅ والمرحلة 2 ✅ والمرحلة 3 ✅ والمرحلة 4 ✅ والمرحلة 5 ✅ والمرحلة 6 ✅؛ التالي: المرحلة 7 (المزامنة السحابية عبر تيليغرام)** |
| **القرارات المعتمدة** | منصة Android + Compose + M3 · إعادة استخدام الوسيط `shownow.pages.dev/api` كما هو · نفس نظام تيليغرام لاستمرارية البيانات |

---

## الفهرس

- [0) الملخص التنفيذي](#0-الملخص-التنفيذي)
- [1) نتائج الهندسة العكسية (REA)](#1-نتائج-الهندسة-العكسية-rea)
- [2) تنقيح وتصفية المزايا](#2-تنقيح-وتصفية-المزايا)
- [3) المعمارية المستهدفة](#3-المعمارية-المستهدفة)
- [4) نموذج البيانات (Room 3 + DataStore)](#4-نموذج-البيانات-room-3--datastore)
- [5) طبقة الشبكة والوسيط](#5-طبقة-الشبكة-والوسيط)
- [6) نظام التصميم Material 3](#6-نظام-التصميم-material-3)
- [7) خطة التنفيذ المرحلية (0 → 10)](#7-خطة-التنفيذ-المرحلية)
- [8) الاختبار وجودة الكود](#8-الاختبار-وجودة-الكود)
- [9) CI/CD والنشر](#9-cicd-والنشر)
- [10) سجل المخاطر](#10-سجل-المخاطر)
- [11) الجدول الزمني والتسليمات](#11-الجدول-الزمني-والتسليمات)
- [الملحق أ) خريطة مفاتيح localStorage → جداول Room](#الملحق-أ-خريطة-مفاتيح-localstorage--جداول-room)
- [الملحق ب) خريطة صفحات الويب → شاشات Android](#الملحق-ب-خريطة-صفحات-الويب--شاشات-android)
- [الملحق ج) خريطة مسارات الوسيط → خدمات Retrofit](#الملحق-ج-خريطة-مسارات-الوسيط--خدمات-retrofit)

---

## 0) الملخص التنفيذي

**الهدف:** إعادة بناء تطبيق **TVTracker** (متتبّع وتقييم الأفلام والمسلسلات، عربي RTL) كتطبيق **Android أصلي** بتصميم **Material 3** كاملاً، فوق القالب الموجود في هذا المستودع (MVVMTemplate)، مع:

1. **استمرارية كاملة للبيانات** — نفس نظام النسخ الاحتياطي عبر بوت تيليغرام وصيغة الحمولة نفسها، فيستعيد المستخدم بياناته من نسخة الويب فوراً.
2. **نفس الوسيط السحابي** — كل الطلبات عبر `https://shownow.pages.dev/api` بدون أي مفاتيح داخل التطبيق. لا تغيير على مستودع tvt-web.
3. **تصفية المزايا** — إبقاء نواة القيمة (تصفّح/تفاصيل/تتبّع/تقييم/قوائم/إشعارات/ملف شخصي/نسخ احتياطي)، وتعديل كل ما هو خاص بالويب إلى مقابلته الأندرويدية الأصلية، وإسقاط الميت/المكرر.
4. **حل ديون UX الموثقة** — قائمة `UX_PLAN.md` في نسخة الويب (12 عيباً موثقاً) تُحل **بنيوياً** بـ M3: حالات فارغة/خطأ موحّدة، تركيز لوحة مفاتيح، وصولية نوافذ، احترام تقليل الحركة، هوية لونية واحدة، تنقّل موحّد، نقاط توقف تكيفية، أهداف لمس 48dp.

**المخرج النهائي:** `TVTracker v1.0.0` — AAB موقّع على Google Play (مسار: Internal → Closed → Staged Rollout)، بواجهة عربية RTL أولاً مع دعم الإنجليزية، Dynamic Color (Material You)، عمل أوفلاين عبر Room، وإشعارات عبر WorkManager.

---

## 1) نتائج الهندسة العكسية (REA)

### 1.1 هوية التحليل والأدلة

| البند | القيمة |
|---|---|
| **أداة التحليل** | REA — `analyze_javascript_application` (تحليل ثابت AST، بلا تنفيذ) |
| **معرّف الدليل (Evidence)** | `ev_14cec1c91193f361b5909e2422fa6e43de9d2808524cd5095642f25a39bfff26` |
| **بصمة جذر الشجرة (SHA-256)** | `b1762e94813e1e83a9237f547a8ae8630a9a72b8b1a85ef58924001236b4e704` |
| **المدخل** | `/tmp/opencode/tvt-web` — `format: directory`، سياسة السلامة `record-and-continue` |
| **تصدير الدليل الكامل** | `/tmp/opencode/tvt-web-rea-evidence.json` (100.1 MB، سجل واحد) |
| **مرجع الرؤية** | JavaScript Application Graph + JavaScript Semantic Relation Graph |

### 1.2 إحصاءات التحليل

| المقياس | القيمة |
|---|---|
| ملفات ذات صلة | **42** |
| ملفات JavaScript مفروغة (AST) | **31** — بلا أي فشل فراغ |
| بايتات نصية مقروءة | 994,741 |
| عُقد AST مُزارَة | **86,903** |
| نتائج (findings) | **469** |
| وحدات في مخطط التطبيق | 117 عقدة (`javascript-asset` / `javascript-module`) |
| كيانات Electron | **صفر** (تطبيق ويب خالص — ليس Electron) |

**تغطية المخطط الدلالي (علاقات محتفظ بها):** data-flow **33,310** · object-flow **6,240** · closure **2,621** · call-flow **1,667** · boundary **248** · request **235** · promise-ownership **593** · timer **59** · event **10** · configuration **17** — مع **19,863 مجهولاً دلالياً** (علاقات ديناميكية غير قابلة للحسم ثابتياً).

### 1.3 أبرز النتائج المعمارية (من الأدلة + التوثيق المرجعي داخل الشجرة)

1. **MPA بلا إطار عمل ولا نظام وحدات في العميل** — إحصاء REA يظهر `modules: 0`؛ كل ملفات `js/*.js` نصوص تشارك الحالة عبر `window`/`globalThis` (`window.config`, `globalThis.idbHelper`, `window.registerAction`, `window.Toast`, `window.omdbClient`, `class TelegramBackup`…). ترتيب التحميل عبر `<script defer>` حرج.
2. **وسيط API موحّد** — `functions/api/[[path]].js` (Cloudflare Pages Function): مسارات `tmdb/*`, `telegram/*`, `telegram-file/*`, `trakt/*`, `watchmode/*`, `tvmaze/*`, `imdb-media/*`, `imdb-rating`, `omdb`, `imgbb`, `mdblist`, `gotiny`/`shorten`. لا مفاتيح في العميل إطلاقاً. CORS مقيّد بنطاقات مسموحة (لا يؤثر على عميل أندرويد — CORS فرض متصفحي فقط).
3. **تخزين مزدوج مبعثر** — بيانات المستخدم في `localStorage` بمفاتيح مسبوقة بالنوع (`rating_*`/`rating_tv_*`, `watched_*`, `mlate`/`tvlate`…) وكاش API في IndexedDB (`Show3DB`/`apiCache`) بصيغة SWR وTTL 6 ساعات، مع اعتراض `window.fetch` عالمي ومهلة افتراضية 30s.
4. **نسخ احتياطي عبر تيليغرام** — `class TelegramBackup` في `js/database.js`: `register`/`login` عبر رسالة فهرس، `backup()` يجمع كل مفاتيح `localStorage` (باستثناء قائمة استبعاد مؤقتات الكاش) + كتلة `_profile {username, passwordHash, profileImage, updatedAt}`، يرفعها `sendDocument`، و`syncCode = message_id`؛ `restore()` عبر `telegram-file/`؛ تجزئة كلمة المرور PBKDF2-HMAC-SHA256 (150k تكرار + ملح)؛ حفظ تلقائي debounced وقفل مؤقت بعد الاستعادة.
5. **إشعارات بولينية (سحب)** — `class NotificationManager` في `js/notifications.js` بأنواع: `new_season`, `new_episodes`, `season_complete`, `countdown`, `favorite_people`, `trending` (SA عبر discover مع `watch_region=SA`)، `recommendation` — عبر فحص دوري و`BroadcastChannel`، لا يوجد Push.
6. **PWA كامل** — `sw.js` (إصدار كاش يرفعه CI، استراتيجيات CACHE_FIRST/NETWORK_FIRST/STALE_REVALIDATE)، `manifest.json`، `offline.html`.
7. **ميت ومُنظف upstream** — Stremio والتشغيل المجاني (TorBox/Torrentio) أُزيلت في آخر التزام (`def0ca1`)؛ التطبيق متتبّع/تقييم فقط.
8. **بناء ويب غير قابل للنقل إلى أندرويد** — تشويش `javascript-obfuscator` + تصغير HTML/CSS + `server.mjs` (خادم LAN بوكيل + حرس CSRF) + `update_ratings.js` (دلاء تقييمات IMDb الثابتة 00..99.json بتحديث CI يومي).
9. **ديون UX موثقة ذاتياً** — `UX_PLAN.md` يسجّل 12 عيباً (حالات فارغة بلا تنسيق، بلا `:focus-visible`، نوافذ بلا `role`/حبس تركيز، `prefers-reduced-motion` معطّل عمداً، هويتان لونيتان متضاربتان `#D4A347` مقابل أبيض/أسود، `apple-touch-icon` SVG، سلّم `z-index` شاذ حتى `99999999999`، شريط سفلي مكرر في 3 صفحات فقط، وسيطان فقط للـ media queries، ثيم لا يتابع النظام حياً، نصوص أخطاء إنجليزية، أهداف لمس < 44px).

### 1.4 حدود التحليل (تُحترم في كل الاستنتاجات)

- تحليل REA **ثابت** — فُرغ HTML/JS كنص خام ولم يُنفَّذ أي كود bootstrap.
- العلاقات الدلالية «مرشّحة» لا مُثبتة تنفيذاً؛ 19,863 مجهولاً دلالياً (نداءات ديناميكية) تبقى دون حسم.
- التغطية `partial` — غياب واقعة في الرسم البياني لا يعني غيابها في السلوك.
- تفاصيل صيغ قيم مفاتيح `localStorage` (ترميز المصفوفات/التواريخ داخل القيم) ستُوثَّق أثناء التنفيذ من كود الويب مباشرة (مهمة WP-7.1) لأن REA لا يعيد صيغ القيم النصية للمفاتيح الديناميكية.

---

## 2) تنقيح وتصفية المزايا

### 2.1 مبادئ التنقيح المعتمدة

1. **نواة القيمة أولاً:** كل ما يخص التتبّع/التقييم/الاكتشاف يُحافظ عليه.
2. **الويبي يُستبدل بالأصيل:** كل ميزة قائمة على تقنية ويب تُنقل لمقابلتها الأندرويدية القياسية، لا تُقلَّد.
3. **الميت يُسقط:** ما أُزيل أو تجاوزه الزمن (Stremio، تقصير روابط، دلاء IMDb الثابتة…) لا يُنقل.
4. **استمرارية البيانات خط أحمر:** صيغة النسخ الاحتياطي عبر تيليغرام يجب أن تبقى متوافقة ثنائية الاتجاه مع نسخة الويب.
5. **M3 يحل بنيوياً:** لا تُنقل أعراض UX — تُحل أسبابها بنظام التصميم.

### 2.2 مصفوفة القرارات

#### أ) يبقى كما هو (KEEP) — 14 ميزة

| # | الميزة | المصدر في الويب |
|---|---|---|
| K1 | تصفّح أفلام/مسلسلات بفلاتر (نوع/سنة/مزوّدو مشاهدة/ترتيب) + ترقيم لانهائي | `browse.html` + `js/browse*.js` |
| K2 | البحث في الأعمال والأشخاص | `js/browse-search.js` |
| K3 | تفاصيل العمل: إحصاءات، معرض، طاقم، مواسم/حلقات، منصات مشاهدة قانونية (Watchmode)، توصيات/مشابه | `details.html` + `js/details*.js` |
| K4 | تقييم نجوم + مراجعة نصية لكل عمل **ولكل حلقة** | `rating_*`/`review_*` |
| K5 | قائمة المشاهدة لاحقاً (أفلام/مسلسلات) | `mlate`/`tvlate` |
| K6 | القوائم المخصّصة: إنشاء/تحرير/ترتيب سحب وإفلات/تصدير | `create.html`/`list.html` + `js/list*.js` |
| K7 | تتبّع الحلقات المشاهدة مع تاريخ المشاهدة | `watched_*`/`watched_date_tv_` |
| K8 | الملف الشخصي: إحصاءات، تبويبات، صورة غلاف | `index.html` + `js/profile*.js` |
| K9 | نظام الشارات والإنجازات | `js/badges.js` (BADGES_CATALOG) |
| K10 | الإشعارات بأنواعها الثمانية + الاشتراكات + السجل | `js/notifications.js` |
| K11 | النسخ الاحتياطي/الاستعادة السحابي عبر تيليغرام (نفس النظام والصيغة) | `js/database.js` |
| K12 | مشاركة الملف الشخصي (رابط عام ببيانات مستعادة) | `fetchPublicData` |
| K13 | لغة البوستر/العنوان (ar/en) — إعداد TMDB | `posterLanguage`/`titleLanguage` |
| K14 | تقييم IMDb + سقوط إلى OMDb | `/api/imdb-rating` ثم `omdb` |

#### ب) يُعدَّل (MODIFY) — 14 تحويلاً

| # | في الويب | في Android (M3) |
|---|---|---|
| M1 | PWA + Service Worker + `offline.html` | **أوفلاين أصيل:** Room مصدر حقيقة وحيد + RemoteMediator؛ لا SW ولا صفحة أوفلاين |
| M2 | `localStorage` المبعثر بمفاتيح مسبوقة | **جداول Room منظّمة** + طبقة `BackupCodec` تحوّل ثنائي الاتجاه إلى صيغة مفاتيح الويب (ملحق أ) |
| M3 | `toast.js` يستبدل alert/confirm/prompt | **M3 Snackbar + AlertDialog + ModalBottomSheet** بوصولية مدمجة |
| M4 | شريط سفلي مكرر في 3 صفحات فقط + وميض | **NavigationSuiteScaffold** — مصدر تنقّل واحد: شريط سفلي (Compact) / Rail (Medium) / Drawer (Expanded) |
| M5 | ثيم مخصص (غلاف + فاتح/غامق) لا يتابع النظام | **M3 Dynamic Color** افتراضياً (S+) + scheme علامة تجارية احتياطي + متابعة `NIGHT_MODE` فورية |
| M6 | Font Awesome عبر CDN | **Material Icons** مضمّنة (لا اعتماد شبكة للواجهة) |
| M7 | إشعارات بفحص دوري عبر `BroadcastChannel` | **WorkManager** دوري (افتراضي كل 6 ساعات) + قنوات إشعارات أندرويد + `POST_NOTIFICATIONS` (API 33+) + «فحص الآن» يدوي |
| M8 | مشاركة صورة عبر `html2canvas` CDN + تقصير روابط | **ShareSheet أصلية** + توليد Bitmap من Compose (Canvas) — بلا تقصير روابط |
| M9 | دلاء تقييمات IMDb الثابتة (100 دلو + CI يومي) | طلب مباشر من `imdb-rating` عبر الوسيط مع كاش Room (TTL) — يُسقط `update_ratings.js` وCI اليومي من مسار الأندرويد |
| M10 | RTL ملتصق بالعربية | **i18n سليم:** العربية افتراضية RTL + الإنجليزية LTR كاملة، بمصادر نصوص `values-ar`/`values-en` |
| M11 | تقييد معدل OMDb (120ms) يدوي | **OkHttp Interceptor** لتقييد المعدل والتهذيب (backoff) |
| M12 | `animations.js` مخصص + bfcache hacks | **حركة M3** الرسمية + انتقالات العناصر المشتركة (بوستر → تفاصيل) + Predictive Back |
| M13 | كاش IndexedDB عبر اعتراض `window.fetch` عالمياً | **كاش صريح في Room** (`api_cache`) داخل المستودعات — بلا سحر عالمي |
| M14 | رفع صورة الغلاف عبر ImgBB (رابط يُخزّن في النسخة) | يُبقى **كما هو** (متطلب توافق حمولة `_profile`) مع اختيار صورة عبر Photo Picker الأصلي |

#### ج) يُسقط (DROP) — 11 إسقاطاً

| # | المُسقط | السبب |
|---|---|---|
| D1 | Stremio/التشغيل المجاني | أُزيل upstream أصلاً (`def0ca1`) |
| D2 | التشويش `javascript-obfuscator` + تصغير HTML/CSS | R8/ProGuard يقومان بالعمل في أندرويد |
| D3 | `manifest.json` + `sw.js` + صفحات PWA | تطبيق أصيل — لا مقابل مطلوب |
| D4 | `gotiny`/`shorten` (تقصير الروابط) | قيمة منخفضة على الجوال ومصدر أعطال إضافي |
| D5 | `server.mjs` (خادم LAN + حرس CSRF) | الوسيط منشور ويُستخدم مباشرة |
| D6 | `apple-touch-icon` وأيقونات PWA | Adaptive Icon أندرويد من أيقونة `icon-512` |
| D7 | دلاء `ratings/*.json` + CI اليومي | غطّاه M9 |
| D8 | تعطيل `prefers-reduced-motion` | يُحترم «إزالة الحركة» من إعدادات النظام |
| D9 | `google_access_token` وما بقي من تكامل Drive قديم | ميت في قائمة الاستبعاد نفسها |
| D10 | شاشة Choose + المسار المزدوج RxJava (من القالب) | يُبقى مسار Coroutines/Flow فقط (~15 ملفاً يُبسَّط) |
| D11 | عينة Rick & Morty (`feature:products` بالكامل) | تُستبدل بميزات TVTracker |

#### د) إضافات جديدة (NEW) — مكاسب أندرويد أصلية

| # | الإضافة |
|---|---|
| N1 | تخطيطات تكيّفية: قائمة-تفاصيل على الأجهزة Medium/Expanded (قوائم ↔ تفاصيل جنباً إلى جنب) |
| N2 | Pull-to-refresh (M3) على كل الشبكات |
| N3 | سجل بحث + اقتراحات (Room `search_history`) |
| N4 | Widget شاشة رئيسية «اكتشاف اليوم» (Glance) — اختياري، بعد v1.0 |
| N5 | Baseline Profile لتحسين الإقلاع |
| N6 | استخراج لون بوستر التفاصيل عبر Palette (موجود في القالب) لصبغ شريط التفاصيل — امتداد طبيعي لهوية M3 التكيفية |

### 2.3 خريطة ديون UX (نسخة الويب) → الحل البنيوي في M3

| دين الويب (UX_PLAN.md) | الحل في Android M3 |
|---|---|
| `.empty` بلا تنسيق | مكون موحّد `TvEmptyState` (أيقونة + عنوان + وصف + زر) في `core:ui` — مطلب على كل الشاشات |
| بلا `:focus-visible` | إدارة تركيز M3/Compose القياسية (حلقات تركيز تلقائية لكل العناصر التفاعلية) |
| نوافذ بلا `role`/حبس تركيز/Escape | `AlertDialog` M3 — دلالات حوار + تركيز محبوس + إغلاق back مدمج |
| `prefers-reduced-motion` معطّل | احترام «إزالة الحركات» من النظام (`Settings.Global.ANIMATOR_DURATION_SCALE == 0`) + مفتاح إضافي في الإعدادات |
| هويتان لونيتان (#D4A347 مقابل أبيض/أسود) | مصدر حقيقة واحد: Dynamic Color أو scheme العلامة — لا قيم صلبة |
| `apple-touch-icon` SVG | Adaptive Icon (Foreground/Background/Monochrome من `icon-512.png`) |
| عناوين صفحات غير متسقة | `app_name` واحد + عناوين شاشات من مصادر نصية موحّدة |
| سلّم `z-index` فوضوي | غير موجود في Compose — ترتيب الرسم بنيوي |
| شريط سفلي مكرر في 3 صفحات | `TvAppScaffold` واحد في `:app` يخدم كل الرسم البياني |
| وسيطان للـ media queries | `WindowSizeClass` (Compact/Medium/Expanded) |
| ثيم لا يتابع النظام حياً | `isSystemInDarkTheme()` تفاعلي فوراً + `AppCompatDelegate` |
| أهداف لمس < 44px | حد M3 الأدنى 48dp تلقائياً في المكونات |

### 2.4 النطاق النهائي لـ v1.0.0

كل ما في «يبقى» و«يُعدَّل» أعلاه + الإضافات N1–N3 وN6. عنصر N4 (Widget) مؤجل إلى v1.1، وN5 يُدمج في مرحلة الجودة قبل الإطلاق.

---

## 3) المعمارية المستهدفة

### 3.1 بنية الوحدات (Gradle multi-module)

```
TVT_App/
├── app/                          # com.alfifi.tvtracker — MainActivity, TvAppScaffold, مخطط Navigation3, تجميع DI
├── build-logic/                  # إضافات الصنعة (موجودة) + إضافة Room/WorkManager حيث يلزم
├── core/
│   ├── common/                   # Result, DispatchersProvider, أدوات وقت/تواريخ, Result→UIState
│   ├── domain/                   # نماذج المجال + واجهات المستودعات + حالات الاستخدام (fun-interface حيث يناسب)
│   ├── network/                  # Retrofit/OkHttp/Chucker + DTOs لكل مزوّد (Tmdb, Trakt, Watchmode, Tvmaze, Omdb, Imdb, Telegram, Imgbb, Mdblist)
│   ├── database/                 # Room 3: كيانات, DAOs, محوّلات, قاعدة البيانات, remote_keys, api_cache
│   ├── data/                     # تنفيذ المستودعات + RemoteMediator + مبدّلات DTO→Domain
│   ├── sync/                     # TelegramBackup: BackupCodec (توافق الويب), التسجيل/الدخول/الفهرسة, رفع ImgBB, WorkManager الحفظ التلقائي
│   ├── notifications/            # NotificationChecker (WorkManager) + القنوات + المشغّل اليدوي
│   ├── designsystem/ (يوسّع core:ui) # ثيم M3, Typo عربي, مكونات مشتركة (PosterCard, RatingBar, TvEmptyState…)
│   └── testing/                  # Fakes, TestDispatcherRule, Golden fixtures للنسخ الاحتياطي, بيانات اختبار
└── feature/
    ├── browse/                   # استكشف: تبويبات أفلام/مسلسلات/رائج + فلاتر + بحث (Paging)
    ├── details/                  # تفاصيل العمل + المواسم/الحلقات + المعرض + الطاقم + المنصات
    ├── library/                  # مكتبتي: مشاهدة لاحقاً + قوائم مخصّصة + تقييماتي + سجل الحلقات
    ├── profile/                 # الحساب: إحصاءات, تبويبات, شارات, مشاركة الملف
    ├── notifications/            # مركز الإشعارات: سجل + اشتراكات + إعدادات سريعة
    ├── settings/                # الإعدادات الكاملة (ثيم/لغة/نسخ احتياطي/إشعارات/بيانات)
    └── auth/                     # تسجيل/دخول تيليغرام + استعادة + ربط الصورة
```

**قواعد الاعتماد (تُفرض بـ convention plugins):** `feature/*` → `core:{domain, designsystem, common}` فقط · `core:data` → `core:{domain, database, network, sync}` · لا يعود أي اعتماد من core إلى feature · `:app` هو الوحيد الذي يعرف كل شيء (يجمع DI ويستضيف الرسم البياني للتنقل).

### 3.2 الهوية والتسمية

| البند | القيمة |
|---|---|
| اسم التطبيق | **TVTracker** (تسمية عربية: «مُتتبِّع») |
| `applicationId` / حزمة الجذر | `com.alfifi.tvtracker` |
| `rootProject.name` | `TVTracker` |
| minSdk / targetSdk / compileSdk | 24 / 37 / 37 (كما في القالب) |
| لغة الواجهة الافتراضية | العربية (RTL) + الإنجليزية |

### 3.3 كتالوج الإصدارات (تعديلات `gradle/libs.versions.toml`)

يُحتفظ بكل إصدارات القالب (AGP 9.2.0 · Kotlin 2.3.21 · KSP 2.3.7 · Compose BOM 2026.01.01 · Hilt 2.59.2 · Retrofit 3.0.0 · kotlinx-serialization 1.9.0 · Paging 3.3.6 · Coil 2.7.0 · Lottie 6.6.2 · DataStore 1.1.4 · Palette 1.0.0 · Detekt 2.0.0-alpha.1) وتُضاف:

| المكتبة | الإصدار المستهدف | الغرض |
|---|---|---|
| `androidx.room3` (room-runtime, room-ktx, room-paging, room3-testing) | 3.0.3 | التخزين — مع `BundledSQLiteDriver` و`@ColumnTypeConverter` (وفق دليل المهارة؛ الاحتياط: `androidx.room` 2.8.x إن لم يحلّ الملف) |
| `androidx.work:work-runtime-ktx` + `androidx.hilt:hilt-work` | 2.10.x / 1.2.0 | الحفظ التلقائي + فاحص الإشعارات الدوري |
| `kotlinx-datetime` | 0.6.x | تواريخ/مواعيد الحلقات والإصدارات |
| `androidx.compose.material3:material3-adaptive` + `material3-adaptive-navigation-suite` | المحاذي لـ BOM | NavigationSuiteScaffold + ListDetailPaneScaffold |
| `androidx.compose.material:material-icons-extended` | المحاذي لـ BOM | الأيقونات (بديل Font Awesome) |
| `androidx.profileinstaller` + baselineprofile | 1.4.x | N5 |
| Glance (appwidget) | 1.1.x — مؤجل v1.1 | N4 |

**إزالات من الكتالوج:** كل عناصر RxJava (`rxjava`, `rxkotlin`, `rxandroid`, `rxbinding`, `paging-rxjava3`, محوّل Retrofit Rx) — يرافقها حذف `RxJavaCustomCallAdapter` من `core:network`.

### 3.4 تدفّق البيانات المستهدف

```
UI (feature/*, Compose M3)
   │  StateFlow<UiState> / PagingData<*>      ▲
   ▼                                           │ Domain models
ViewModel (@HiltViewModel)                     │
   │                                            │
   ▼                                            │
UseCase (core:domain) ──► Repository (core:domain واجهة)
                            │
                            ▼
                     التنفيذ (core:data)
              ┌──────────────┴───────────────┐
              ▼                              ▼
        Room (core:database)          Retrofit (core:network)
   مصدر الحقيقة الوحيد + كاش        ──► https://shownow.pages.dev/api
              ▲                              │
              └────── RemoteMediator ─────────┘   (تصفّح مُرقّم أوفلاين أولاً)
              
Sync (core:sync): Room ◄──BackupCodec──► حمولة مفاتيح الويب ──► بوت تيليغرام (عبر الوسيط)
```

---

## 4) نموذج البيانات (Room 3 + DataStore)

### 4.1 جداول بيانات المستخدم (مصدر الحقيقة)

| الجدول | الأعمدة الأساسية | مقابلها في الويب |
|---|---|---|
| `user_media` | `mediaId`, `mediaType (MOVIE/SERIES)`, `title`, `posterPath`, `backdropPath`, `userRating REAL?`, `review TEXT?`, `isLiked BOOL`, `watchlist BOOL`, `isWatched BOOL`, `watchedAt?`, `releaseDate?`, `createdAt`, `updatedAt` | `rating_*`, `review_*`, `like_*`, `watched_*`/`watch_date_*`, `mlate`/`tvlate` |
| `episodes` | `episodeId`, `showId`, `season`, `episode`, `isWatched`, `watchedAt?`, `userRating REAL?`, `seasonTotal?` | `watched_tv_*`, `watched_date_tv_`, تقييم الحلقات |
| `custom_lists` | `id`, `name`, `description`, `coverUrl?`, `createdAt`, `sortOrder` | قوائم `customTabsManager` (الصيغة تُوثَّق في WP-7.1) |
| `custom_list_items` | `listId`, `mediaId`, `mediaType`, `position`, `addedAt`, `titleSnapshot`, `posterSnapshot` | عناصر القوائم |
| `favorite_people` | `personId`, `name`, `profilePath`, `addedAt` | `favorite_people` |
| `subscriptions` | `mediaId`, `mediaType`, `title`, `posterPath`, `lastKnownSeason?`, `lastKnownEpisode?` (رمز `S2E3`)، `lastAnnouncedSeason?`, `notifyNewSeason`, `notifyNewEpisodes`, `createdAt` | `notification_subscriptions` |
| `notification_history` | `id`, `dedupKey` (فريد)، `type`, `mediaId?`, `mediaType?`, `title`, `body`, `posterPath?`, `priority`, `receivedAt`, `isRead` | `notification_history` |
| `notification_state` | `key`, `value`, `updatedAt` | مفاتيح `passive_last_season_*` / `last_status_*` / `last_daily_discovery_date` |
| `badges` | `badgeId`, `tier`, `unlockedAt` | بادئة مفاتيح الشارات |
| `search_history` | `query`, `searchedAt` | `search_results_` (مؤقت في الويب — يصبح دائماً) |
| `media_snapshot` | `mediaId`, `mediaType`, `title`, `posterPath`, `summary`, `voteAverage`, `releaseDate` — لقطة تُستخدم في المكتبة دون الشبكة | كاش تفاصيل الويب |

### 4.2 جداول الكاش والترقيم

| الجدول | الغرض |
|---|---|
| `api_cache` | `key` (بصمة URL+معاملات), `payload` (JSON خام), `fetchedAt`, `expiresAt` — بديل IndexedDB `apiCache` (TTL 6 ساعات للمصادر الجارية، قابل للتهيئة) |
| `remote_keys` | `label` (بصمة مجموعة الفلاتر), `nextPage`, `createdAt` — دعم RemoteMediator |

### 4.3 DataStore (تفضيلات، لا بيانات قابلة للنسخ جزئياً)

`themeMode (SYSTEM/LIGHT/DARK)`, `useDynamicColor`, `language (ar/en)`, `posterLanguage`, `titleLanguage`, `personalRatingScale`, `notificationsEnabled`, `notificationsPerType Map<String,Boolean>`, `notificationsIntervalHours`, `reduceAnimations`, `lastNotificationsCheckAt`, `cloudUsername`, `cloudPasswordHash`, `cloudProfileImage`, `telegramSyncCode`.

> ملاحظة توافق: مفاتيح الجلسة السحابية تُدرج في `BackupCodec` بنفس أسماء الويب (`telegram_sync_code`, `cloud_username`, `cloud_password_hash`, `cloud_profile_image`) لضمان استعادة متبادلة.

---

## 5) طبقة الشبكة والوسيط

### 5.1 القاعدة

- `BASE_URL = https://shownow.pages.dev/api/` (BuildConfig في `core:network`؛ مسار dev قابل للتوجيه إلى `http://10.0.2.2:8788` لـ `wrangler pages dev`).
- **لا مفاتيح داخل التطبيق إطلاقاً.** المهلة الافتراضية 30s (تعادل الويب)، Retry/تهذيب بسيط، Chucker في debug فقط (كما في القالب).
- اعتراض `RateLimitInterceptor` بمسافة 120ms بين نداءات OMDb (تعادل الويب).

### 5.2 خدمات Retrofit (التفصيل في الملحق ج)

`TmdbApi` (discover/details/credits/recommendations/similar/season/external_ids/search/trending/genres/watch-providers) · `TraktApi` (trending) · `WatchmodeApi` (sources per title) · `TvmazeApi` (صور عالية الدقة عبر المساعد) · `OmdbApi` (تقييم + تقييمات مواسم/حلقات) · `ImdbApi` (imdb-rating, imdb-media) · `MdblistApi` · `TelegramApi` (sendMessage/sendDocument/editMessageText/getMessages… عبر الوسيط مع حرس الدوال المسموحة) · `TelegramFileApi` (تنزيل الملفات مع دعم Range) · `ImgbbApi` (multipart).

### 5.3 جسر تيليغرام — التوافق ثنائي الاتجاه مع الويب (حرج)

**القاعدة الذهبية:** التطبيق الأندرودي **ينتج ويستهلك** نفس حمولة `backup_*.json` التي ينتجها الويب، وإلا انكسرت الاستمرارية.

حمولة الويب (موثقة من `js/database.js` في الشجرة):

```jsonc
{
  "<مفتاح localStorage>": "<قيمة نصية>",   // كل المفاتيح عدا قائمة الاستبعاد
  ...
  "_profile": {
    "username": "...", "passwordHash": "...",   // PBKDF2-HMAC-SHA256, 150k تكرار + ملح
    "profileImage": "https://i.ibb.co/...", "updatedAt": "ISO-8601"
  }
}
```

- **الاستبعاد (لا تُرفع):** كل المسبوقات `movie_details_`, `series_details_`, `episode_details_`, `season_details_`, `person_details_`, `person_movie_details_`, `person_series_details_`, `series_summary_`, `trakt_`, `omdb_`, `omdb_v2_`, `cached_`, `search_results_`, `find_imdb_`, `telegram_sync_code`, `profile_data_changed`, `profile_last_type`, `profile_last_tab`, `google_*`, `badges_last_check`.
- **الفهرسة:** رسالة فهرس تربط `username → message_id` الأحدث؛ `syncCode = message_id`؛ التسجيل والدخول يقرآن الفهرس؛ الاستعادة تنزّل المستند عبر `telegram-file/`.
- **حساب كلمة المرور:** PBKDF2-HMAC-SHA256 بـ 150,000 تكرار + ملح — **يجب مطابقة صيغة الويب حرفياً** (نص الترميز والملح يُستخرجان في WP-7.1 من `hashPassword`).
- **قفل الاستعادة:** يُمنع الحفظ التلقائي تلقائياً لفترة بعد الاستعادة (تعادل `restoreLockUntil`).
- **الحفظ التلقائي:** WorkManager `BackupWorker` (OneTime, Expedited) بمُزيل تكرار (debounce) بعد كل كتابة على جداول المستخدم، مع خيار «حفظ الآن» يدوي.

**مهمة توثيق الصيغ (WP-7.1):** قبل كتابة `BackupCodec`، تُستخرج من كود الويب (`js/list-core.js`, `js/profile-tabs.js`, `js/notifications.js`, `js/database.js`, `js/omdb.client.js`) **صيَغ القيم الدقيقة** لكل مفتاح (مصفوفات JSON؟ أزواج «موسم:حلقة»؟ تواريخ ISO؟) وتُثبَّت كـ **golden fixtures** في `core/testing/fixtures/*.json`. كل سلوك الكود يُختبر ضدها ذهاباً وإياباً.

---

## 6) نظام التصميم Material 3

### 6.1 الهوية والثيم

- **Dynamic Color افتراضياً** (Android 12+) عبر `dynamicLightColorScheme/dark` — كما في `BaseTheme` بالقالب.
- **Scheme العلامة التجارية** (للأجهزة < S أو عند إطفاء Dynamic): يُولَّد من **البذرة الذهبية `#D4A347`** (هوية الويب الأصلية — قرار P0-5 من UX_PLAN يحسم أخيراً: الذهبي يُعتمد مصدراً) عبر Material Theme Builder، وتُثبَّت ألوانه في `core/designsystem/theme/Color.kt` للوضعين.
- `ThemeMode`: SYSTEM/LIGHT/DARK — متابعة فورية للنظام (يحل P1-7).
- إطفاء Dynamic Color = إعداد مستخدم يعيد اللون البرتقالي للبروتوكول إلى Scheme العلامة.

### 6.2 الخطوط والطباعة (عربي أولاً)

- خط عربي أساس مضغوط في التطبيق: **Cairo** (Variable) — أوزان 400/500/700/900 (أو Noto Sans Arabic كبديل إن قررنا تقليل الحجم).
- `TvTypography`: مقياس M3 كامل (Display/Headline/Title/Body/Label × Large/Medium/Small) بارتفاعات أسطر عربية مضبوطة يدوياً.
- الأرقام والتقييمات: Western digits للاتساق مع TMDB.
- `LocalLayoutDirection` من اللغة — انعكاس كامل تلقائي.

### 6.3 الأشكال والمسافات والأيقونات

- أشكال M3 الافتراضية مع تمييز: بوسترات `rounded 12dp`، أوراق الفلاتر `28dp` (extraLarge).
- شبكة مسافات 8dp موثقة كثوابت (`core/designsystem/Spacing.kt`) — تحل P1-2.
- Material Icons فقط (مضمّنة) — بديل Font Awesome CDN (يحل اعتماد شبكة الواجهة أوفلاين).

### 6.4 كتالوج المكونات المشتركة (`core/designsystem`)

| المكون | الوصف |
|---|---|
| `TvPosterCard` | بطاقة 2:3، Coil + shimmer placeholder، قناع تدرّج للعنوان، شارة تقييم، حالة «شوهد» |
| `TvRatingBar` | نجوم/سلايدر بمقياس شخصي (يقرأ `personalRatingScale`) |
| `TvEmptyState` / `TvErrorState` / `TvLoadingState` | الحالة الموحدة (يحل P0-1/P1-6) مع زر «إعادة المحاولة» وLottie اختيارياً |
| `TvFilterSheet` | ModalBottomSheet + `FilterChip`s (نوع/سنة/مزوّد/ترتيب/حد أصوات) |
| `TvSearchBar` | M3 SearchBar + سجل Room + اقتراحات |
| `TvMediaCarousel` | HorizontalMultiBrowseCarousel (معرض/توصيات/طاقم) |
| `TvEpisodeRow` | صف حلقة: رقم/عنوان/تاريخ/تقييم/تشغيل حالة «شوهد» |
| `TvSeasonTabs` | PrimaryTabRow للمواسم |
| `TvBadgeChip` | شارات الإنجازات بألوان طبقاتها |
| `TvStatCard` | بطاقات إحصاءات الملف الشخصي |
| `TvSnackbarHost` | مضيف M3 Snackbar (بديل toast.js) |
| `TvAppScaffold` | NavigationSuiteScaffold (تصفح/مكتبتي/إشعارات/حساب) + قائمة-تفاصيل تكيّفية |

### 6.5 التكيّف (WindowSizeClass)

| الفئة | التنقّل | نماذج |
|---|---|---|
| Compact (< 600dp) | NavigationBar سفلي (4 عناصر) | هاتف |
| Medium (600–840dp) | NavigationRail + شبكات أعمدة أكثر | طيّار مفتوح/تابلت 7" |
| Expanded (> 840dp) | PermanentDrawer + **ListDetailPaneScaffold** في المكتبة والتصفّح | تابلت |

### 6.6 الحركة

- حركة M3 الرسمية (tween/emphasized) فقط — لا حركات مخصصة متفرقة (يحل P0-4 جزئياً).
- **Shared Element Transition**: البوستر في الشبكة ↔ تفاصيل العمل.
- **Predictive Back** مفعّل (edge-to-edge موجود بالقالب).
- احترام «إزالة الحركات» بالنظام عبر فحص مقياس المحرك = 0 لتعطيل حركات الجمالية (لا الوظيفية).

### 6.7 الوصولية و RTL

- كل عنصر تفاعلي ≥ 48dp (يحل P2-5).
- `contentDescription` عربية دلالية لكل صورة («بوستر {العنوان}»)، `heading()` للعناوين، `liveRegion` للأخطاء، تنقّل TalkBack منطقي.
- تباين AA التحقق في مراجعة الجودة (ديناميكية الألوان تستوفيه افتراضياً في الأغلب).
- سلايدر التقييم له وصف قيمة منطوقة («تقييم 8 من 10»).
- نصوص عربية كاملة من `values-ar/` (+ `values-en/`) مع plurals حيث يلزم (يحل P1-5 أيضاً: لا نصوص إنجليزية ظاهرة).

---

## 7) خطة التنفيذ المرحلية

> اصطلاح لكل مرحلة: **الهدف → المهام التفصيلية (مسارات ملفات) → معيار القبول → الاختبارات → المدة التقديرية.**
> كل مرحلة تُغلق بـ: `./gradlew help && :app:assembleDebug` (وفق دليل المهارة) + `detekt` + `testDebugUnitTest` خضراء + التزام بـ `docs/ARCHITECTURE.md` المُحدَّث.

### المرحلة 0 — إعادة التسمية وتنظيف القالب (Rebrand & Clean)

**الهدف:** قالب نظيف باسم TVTracker، بلا RxJava ولا عينة Rick & Morty.

المهام:
1. `settings.gradle.kts`: `rootProject.name = "TVTracker"` + حذف `include(":feature:products")`.
2. نقل/إعادة تسمية الحزم: `com.alfifi.tvtracker.*` → `com.alfifi.tvtracker.*` عبر Android Studio refactor (أو سكربت + `git mv`) — يشمل `app/`, `core/*`, وتبقية `feature/` حتى إنشائها.
3. `app/build.gradle.kts`: `applicationId`, `namespace`, إزالة وسيط KSP المتروك `room.schemaLocation` (سيُعاد لاحقاً مع Room فعلياً في المرحلة 1).
4. حذف `feature/products/` بالكامل + عقدته في `app/navigation/AppNavigation.kt` + `Choose*`.
5. إزالة RxJava: `RxJavaCustomCallAdapter*`, أذرع `.flowable` في المستودعات/APIs/ViewModels، وأعمدة الكتالوج Rx (`rxjava`, `rxkotlin`, `rxandroid`, `rxbinding`, `paging-rxjava3`, محوّل retrofit-rx).
6. `compose_compiler_config.conf`: تحديث أنماط الاستقرار إلى `com.alfifi.tvtracker.**`.
7. `core/network/build.gradle.kts`: `BASE_URL` يصبح `https://shownow.pages.dev/api/` (مؤقتاً — يُنظّم في المرحلة 1).
8. أيقونات: توليد Adaptive Icon (`mipmap-anydpi-v26` + خلفية/مقدمة/رسم أحادي) من `tvt-web/icon-512.png`، وتسمية `strings`: app_name = «مُتتبِّع» / TVTracker.
9. تحديث `README.md` (عربي، هوية المشروع الجديد) وإنشاء `docs/ARCHITECTURE.md` هيكل فارغ يُملأ تدريجياً.

**معيار القبول:** المشروع يُبنى ويعمل بشاشة فارغة واحدة؛ `grep -r "drjackycv\|rxjava\|products" --include="*.kt" --include="*.kts"` يعود نظيفاً (عدا تعليقات).
**الاختبارات:** إبقاء `test/unit` الحية فقط بعد حذف عينة المنتجات؛ لا فشل ترجمة.
**المدة:** 1–2 يوم عمل.

### المرحلة 1 — الأساس: شبكة + قاعدة بيانات + إعدادات + نظام تصميم

**الهدف:** كل الطبقات الأساسية تعمل من طرف إلى طرف بطلب حقيقي واحد (توليد TMDB) مخزّن في Room ويعمل أوفلاين.

المهام:
1. `core/network`:
   - `TvResult`/توحيد أخطاء (إعادة استخدام `NetworkResponse` بالقالب).
   - `TmdbApi` v1: `discover/movie|tv`, `trending`, `search/multi`, `genre/list`.
   - `RateLimitInterceptor` + `CacheHeaderInterceptor` الشكلي؛ مهلة 30s.
2. `core/database` (Room 3):
   - الكيانات: `user_media`, `episodes`, `api_cache`, `remote_keys` أولاً؛ البقية تُنشأ الآن كسكيما كاملة (`media_snapshot`, `custom_lists`, … من §4) لتقليل الترحيل لاحقاً.
   - DAOs Flow/suspend + `@ColumnTypeConverter` للقوائم/ال enums.
   - `TvDatabase` + `BundledSQLiteDriver` + تصدير Schemas (`room.schemaLocation` KSP arg يُعاد هنا بحق).
   - `room3-testing` في `core/testing`.
3. `core/data`: `MediaRepositoryImpl` (discover عبر كاش + ترقيم يدوي أولي)، `ApiCacheStore` (قراءة/كتابة بTTL 6 ساعات).
4. `core/common`: `DispatchersProvider`, امتدادات Flow, `asUiState()` (من `Result` الموجود).
5. `core/designsystem`: نقل الثيم من `core/ui` وتوسيعه: Dynamic Color + Scheme ذهبي، Cairo، Spacing، المكونات الجذرية الأربعة الأولى (`TvPosterCard`, `TvEmptyState`, `TvErrorState`, `TvLoadingState`).
6. DataStore (`core/common/DataStoreManager`): كل تفضيلات §4.3 + `Context<Unit>` يدعم `language` يُبدّل `AppCompatDelegate.setApplicationLocales`.
7. `:app`: `TvAppScaffold` بـ NavigationSuiteScaffold (عناصر نائبة) + `MainActivity` edge-to-edge + RTL افتراضي.

**معيار القبول:** بناء أول شاشة استكشاف بدائية (شبكة أفلام رائجة) تعمل بالاتصال، وتظل البيانات ظاهرة بعد إطفاء الاتصال (من الكاش).
**الاختبارات:** DAOs (Room in-memory)، مستودع بـ FakeApi، `BackupCodec` لم يبدأ بعد — تخطى؛ Golden fixture واحد للـ `api_cache`.
**المدة:** 3–5 أيام.

**حالة التنفيذ (المرحلة 2 — مكتملة):**
- ✅ `core/database`: جدول `browse_items` (مفتاح مركّب + فهرس `label,orderIndex`) + `BrowseDao` (PagingSource + count + clear/deleteFrom)، وترقية `TvDatabase` إلى v2.
- ✅ `core/data`: `BrowseRemoteMediator` (refresh/append/end-of-pagination/خطأ) + `TransactionRunner` (فصل `withTransaction` للاختبار) + `BrowseRepositoryImpl` (Paging + أنواع/منصات بمهلة 24س في `api_cache` + بحث multi + تفاصيل شخص).
- ✅ `core:domain`: `BrowseFilters` (label حتمي)، `MediaKind/BrowseMode/SortOption`، `Genre/WatchProvider/PersonSummary/PersonDetail/SearchResult`، `BrowseRepository`.
- ✅ `core:network`: توسعة `TmdbApi` (discover بكل الفلاتر + genre/list + watch/providers + search/multi + person/combined_credits) وDTOs بـ`@SerialName`.
- ✅ `feature/browse` (وحدة جديدة): `BrowseScreen` بتبويبات أفلام/مسلسلات/رائج، `TvFilterSheet`، `SearchRoute`، `PersonRoute`، ترقيم لا نهائي + Pull-to-refresh، أعمدة تكيّفية 3/5/7، RTL.
- ✅ `:app`: ربط `BrowseRoute` كوجهة رئيسية + وجهة `PersonDetails` + Deep link `tvt://person?id=NN`.
- ✅ مزامنة الفلاتر عبر DataStore (`BrowsePreferences`) — مكافئ URL sync، ونجاة من موت العملية.
- ✅ الاختبارات: 6 اختبارات RemoteMediator (نجاح/فشل/انتهاء ترقيم/تهيئة/مسح) + 6 اختبارات ViewModel (Turbine: فلاتر→طلب، تبويبات، استمرارية، تحديث) + 4 اختبارات `BrowseFilters`.
- ⚠️ **تعديل عن الخطة:** تبويب «رائج» يستخدم TMDB trending بدل Trakt — مسار `trakt/*` في الوسيط المُنشَر يعيد 404، وصور Trakt غير متوافقة مع بناء بوسترات TMDB (تفصيل في ARCHITECTURE.md).
- ⚠️ **تأجيل:** اختبار UI للفلاتر (instrumented) — يُنفَّذ مع أول شاشة تفاصيل في المرحلة 3 حيث يكتمل مسار النقر.
- 🔎 **تحقق على الجهاز:** خط الأنابيب الكامل يعمل (40 صفاً في `browse_items` لمفتاح discover-movie + مؤشر `nextPage=3` + كاش الأنواع/المنصات)، وعند التشغيل البارد مع وجود بيانات **لم يُجرَ أي طلب شبكة** (الرسم من Room = أوفلاين أولاً).

### المرحلة 2 — ميزة الاستكشاف (Browse) كاملة

**الهدف:** مكافئ `browse.html` + `browse-*.js` بكل الفلاتر والترقيم اللا نهائي والبحث.

المهام:
1. `core/data`: `BrowseRemoteMediator` (RemoteMediator: `api_cache` + `remote_keys`، تسمية label = hash(مجموعة الفلاتر)) + `BrowsePagingSource` من Room.
2. `feature/browse`:
   - `BrowseScreen` بتبويبات `PrimaryTabRow`: أفلام | مسلسلات | رائج.
   - `BrowseViewModel`: `StateFlow<BrowseUiState>` (فلاتر/لغة بوستر/نوع)، `cachedIn(viewModelScope)`.
   - `TvFilterSheet`: أنواع (استثناء الأنيميشن 16 افتراضياً كما الويب)، سنة، مزوّدو مشاهدة (TMDB watch/providers بالمنطقة SA)، ترتيب، حد أصوات.
   - رائج: `TraktApi` للشرائح الرائجة + سقوط TMDB trending.
   - `TvSearchBar`: بحث multi + سجل بحث واقتراحات.
   - Pull-to-refresh (M3) + LazyVerticalStaggeredGrid/Grid أعمدة تكيّفية (Compact=3، Medium=5، Expanded=7+) — يحل P2-2/P2-3.
   - شاشة شخص (`PersonScreen` مبدئية) من نتائج البحث.
3. مزامنة الفلاتر مع حالة التنقل (تعادل `browse-search.js` URL sync) عبر NavKey قابل للحفظ.
4. Deep link تجريبي `tvt://browse`.

**معيار القبول:** تصفّح بلا انكسار أوفلاين بعد أول تحميل ناجح؛ تغيير فلتر يعيد نتيجة صحيحة فورية؛ لا تسريب ذاكرة عند تبديل التبويبات السريع (LeakCanary).
**الاختبارات:** وحدة في ViewModel بTurbine (فلاتر→طلب)، RemoteMediator بنجاح/فشل/انتهاء ترقيم، UI test للفلاتر.
**المدة:** 3–5 أيام.

**حالة التنفيذ (المرحلة 2 — مكتملة):**
- ✅ `core/database`: جدول `browse_items` (مفتاح مركّب + فهرس `label,orderIndex`) + `BrowseDao` (PagingSource + count + clear/deleteFrom)، وترقية `TvDatabase` إلى v2.
- ✅ `core/data`: `BrowseRemoteMediator` (refresh/append/end-of-pagination/خطأ) + `TransactionRunner` (فصل `withTransaction` للاختبار) + `BrowseRepositoryImpl` (Paging + أنواع/منصات بمهلة 24س في `api_cache` + بحث multi + تفاصيل شخص).
- ✅ `core:domain`: `BrowseFilters` (label حتمي)، `MediaKind/BrowseMode/SortOption`، `Genre/WatchProvider/PersonSummary/PersonDetail/SearchResult`، `BrowseRepository`.
- ✅ `core:network`: توسعة `TmdbApi` (discover بكل الفلاتر + genre/list + watch/providers + search/multi + person/combined_credits) وDTOs بـ`@SerialName`.
- ✅ `feature/browse` (وحدة جديدة): `BrowseScreen` بتبويبات أفلام/مسلسلات/رائج، `TvFilterSheet`، `SearchRoute`، `PersonRoute`، ترقيم لا نهائي + Pull-to-refresh، أعمدة تكيّفية 3/5/7، RTL.
- ✅ `:app`: ربط `BrowseRoute` كوجهة رئيسية + وجهة `PersonDetails` + Deep link `tvt://person?id=NN`.
- ✅ مزامنة الفلاتر عبر DataStore (`BrowsePreferences`) — مكافئ URL sync، ونجاة من موت العملية.
- ✅ الاختبارات: 6 اختبارات RemoteMediator (نجاح/فشل/انتهاء ترقيم/تهيئة/مسح) + 6 اختبارات ViewModel (Turbine: فلاتر→طلب، تبويبات، استمرارية، تحديث) + 4 اختبارات `BrowseFilters`.
- ⚠️ **تعديل عن الخطة:** تبويب «رائج» يستخدم TMDB trending بدل Trakt — مسار `trakt/*` في الوسيط المُنشَر يعيد 404، وصور Trakt غير متوافقة مع بناء بوسترات TMDB (تفصيل في ARCHITECTURE.md).
- ⚠️ **تأجيل:** اختبار UI للفلاتر (instrumented) — يُنفَّذ مع أول شاشة تفاصيل في المرحلة 3 حيث يكتمل مسار النقر.
- 🔎 **تحقق على الجهاز:** خط الأنابيب الكامل يعمل (40 صفاً في `browse_items` لمفتاح discover-movie + مؤشر `nextPage=3` + كاش الأنواع/المنصات)، وعند التشغيل البارد مع وجود بيانات **لم يُجرَ أي طلب شبكة** (الرسم من Room = أوفلاين أولاً).

### المرحلة 3 — ميزة التفاصيل (Details) كاملة

**الهدف:** مكافئ `details.html` + `details*.js`.

المهام:
1. `core/network`: توسعة `TmdbApi` (credits, recommendations, similar, external_ids, season/{n}, images, videos), `WatchmodeApi`, `ImdbApi` (imdb-rating ببديل omdb), `TvmazeApi` (صور عالية).
2. `core/data`: مستودع التفاصيل — تجميع TMDB + IMDb rating + المنصات في `DetailAggregate` Domain، مع كاش كامل.
3. `feature/details`:
   - `DetailsScreen`: خلفية Backdrop + **LargeTopAppBar** قابل للطي + Shared Element من البوستر.
   - إحصاءات سريعة (تقييم IMDb، مواسم/حلقات، حالة)، سرد عربي.
   - `TvMediaCarousel`: معرض (صور/فيديو عبر imdb-media/tvmaze) + توصيات + مشابه + الطاقم أفقياً.
   - `TvSeasonTabs` + قائمة `TvEpisodeRow` مع أزرار: شوهد/إلغاء، تقييم حلقة، مراجعة.
   - منصات المشاهدة القانونية (Watchmode) كصفقات Chip/بطاقات.
   - أزرار الحالة: مشاهدة لاحقاً / إعجاب / تقييم نجوم / مراجعة — تكتب فوراً في `user_media` (تُشغّل حفظاً تلقائياً في المرحلة 7).
   - Palette من البوستر لصبغ Header بدرجة لونية مشتقة (N6).
   - `PersonScreen` كاملة: أعمال الشخص + مفضّل.
4. تقصير/فتح روابط خارجية عبر Custom Tabs.

**معيار القبول:** تفاصيل أي عمل تُعرض أوفلاين بعد زيارة أولى؛ تفعيل «شوهد» ينعكس في المكتبة (بعد المرحلة 4) وفي الإحصاءات؛ الروابط الخارجية آمنة.
**الاختبارات:** مستودع التجميع بـ fakes (نجاح جزئي: سقوط IMDb→OMDb)، UI test لأزرار الحالة، اختبار Deep link للتفاصيل.
**المدة:** 5–7 أيام.

**حالة التنفيذ (المرحلة 3 — مكتملة):**
- ✅ `core:network`: توسعة `TmdbApi` (تفاصيل فيلم/مسلسل بـ`append_to_response` يشمل credits/توصيات/مشابه/فيديو/صور/شبكات + `tv/{id}/season/{n}` + `{kind}/{id}/watch/providers`) + `ImdbRatingApi` (وسيط `imdb-rating` الذي يجرّب IMDb ثم OMDb ثم MDBList خلف الكواليس) + `WatchmodeApi` (بحث بالـIMDb + مصادر منطقة SA) + DTOs بـ`@SerialName`.
- ✅ `core:domain`: نماذج التجميع (`MediaDetails`, `CastMember`, `CrewMember`, `VideoItem`, `ImageItem`, `ProviderOffer`, `SeasonSummary`, `SeasonDetails`, `EpisodeItem`, `ExternalIds`, `ImdbRating`, `UserMediaState`, `EpisodeWatchState`) + واجهة `DetailsRepository`.
- ✅ `core:database`: جدول `detail_cache` (حمولة JSON لكل عنوان وموسم) + `DetailCacheDao`، وترقية `TvDatabase` إلى v3.
- ✅ `core:data`: `DetailsRepositoryImpl` — تجميع TMDB + تقييم IMDb + منصات المنطقة (+ روابط Watchmode المباشرة) في حمولة واحدة. **أوفلاين أولاً**: الكاش يُعرض دائماً (بلا انتهاء) ويُحدَّث في الخلفية بعد 24 ساعة، ويُحتفظ به عند فشل الشبكة (لا خطأ إن وُجد كاش).
- ✅ `feature:details` (وحدة جديدة): `DetailsRoute` بـ`LargeTopAppBar` قابل للطي فوق خلفية Backdrop + صبغة مستخرجة من البوستر (Palette)، إحصاءات (IMDb/TMDB/سنة/مدة/مواسم/تقدّم المشاهدة)، أزرار الحالة (مشاهدة لاحقاً/إعجاب/تقييم نجوم/مراجعة) تكتب فوراً في `user_media`، طاقم التمثيل، المقاطع (YouTube)، المعرض، التوصيات/المشابه، منصات المشاهدة حسب الفئة (اشتراك/مجاني/إعلانات/إيجار/شراء)، ومواسم + حلقات بأزرار «شوهد» وتقييم الحلقة (تُكتب في `episodes`).
- ✅ شاشة الشخص: زر المفضّلة (`favorite_people`) + تنقّل الطاقم/البحث → التفاصيل → الشخص.
- ✅ `:app`: وجهة `Details` + ربط كل النقرات + Deep link `tvt://details?type=movie|tv&id=NN` (تحليل عبر `java.net.URI` ليبقى قابلاً للاختبار) + فتح الروابط الخارجية عبر **Custom Tabs**.
- ✅ الاختبارات: 4 لتخطيط التجميع (`DetailsMappersTest`)، 7 لمستودع التفاصيل بfakes (كاش/TTL/أوفلاين/فشل IMDb = نجاح جزئي/موسم/كتابة المستخدم/الحلقات)، 7 لـ`DetailsViewModel` (Turbine)، 5 لـDeep link — **إجمالي المشروع 40 اختباراً، 0 فشل**.
- ⚠️ **تعديل عن الخطة:** أُسقط `TvmazeApi` (معرض TMDB وملفات الشخصيات تكفي؛ TVmaze يضيف صور ممثلين فقط) وأُسقطت تعليقات Trakt (المسار يعيد 404 على الوسيط المُنشَر — كما وُثّق في المرحلة 2).
- ✅ **التحقق على المحاكي (at35/x86_64):** تم — تفاصيل فيلم (IMDb 5.7 عبر الوسيط + منصات Stream)، تفاصيل مسلسل (9 مواسم + تبويبات + حلقات)، أزرار (مشاهدة لاحقاً/تقييم 4 نجوم/شوهد/مفضّلة الشخص) تُحفظ فوراً في Room، Deep link `tvt://details?type=movie&id=278`، و**عرض كامل أوفلاين في وضع الطيران** بعد زيارة أولى. صفر أعطال في logcat.

### المرحلة 4 — مكتبتي: التتبّع والقوائم

**الهدف:** مكافئ `list.html` + `create.html` + `list-*.js` (سحب وإفلات/تصدير).

المهام:
1. `feature/library`:
   - تبويبات: مشاهدة لاحقاً (أفلام/مسلسلات) | تقييماتي | قوائمي المخصّصة.
   - `CustomListEditorScreen` (إنشاء/تحرير: اسم/وصف/غلاف من لقطة أو صورة ImgBB اختيارياً).
   - إعادة ترتيب بالسحب (`Modifier.draggable` + إدراج مكاني) على `custom_list_items.position`.
   - تصدير قائمة كمشاركة JSON/نص عبر ShareSheet + معاينة.
   - حذف/إعادة تسمية/نسخ قائمة.
2. تفاعلات «أضف إلى قائمة» من بطاقات التصفّح/التفاصيل (BottomSheet اختيار قائمة + إنشاء سريع).
3. سجل الحلقات المشاهدة (`episodes`) بتواريخ، وشاشة مراجعة التقييمات مع الفلترة (نوع/تاريخ/نجمة).
4. إحصاءات فورية (عدد المُقيَّم/المُشاهد/المواسم المكتملة) تُحدَّث بمراقبة Flow من Room.

**معيار القبول:** كل إجراء في الويب (إضافة/سحب/تصدير) له مكافئ أندرويد؛ سحب العنصر ينجو من تدوير الشاشة (state saved)؛ تصدير قائمة 50 عنصراً يكتمل.
**الاختبارات:** DAO لترتيب القوائم/العناصر، ViewModel لعمليات القائمة، UI test للسحب (compose-ui-test).
**المدة:** 4–6 أيام.

**حالة التنفيذ (المرحلة 4 — مكتملة):**
- ✅ `core:domain`: نماذج المكتبة (`LibraryEntry`, `LibraryItem`, `CustomList`, `WatchedEpisode`, `LibraryStats`, `CustomListExport`) + `LibraryRepository` + مساعد `moved(from, to)` لإعادة الترتيب + `LibraryExportFormatter` (JSON/نص، نقيّ وقابل للاختبار).
- ✅ `core:database` (v4): `user_media.isWatched` + `watchedAt` (علم «تمت مشاهدته» على مستوى العمل، مقابل `watched_<id>`/`watched_tv_<id>` في الويب)، `episodes.seasonTotal` (لحساب المواسم المكتملة)، استعلامات `observeWatchlistAll`/`observeWatched(All)`/عدّادات، و`CustomListSummary` (قائمة + عدد عناصرها باستعلام واحد) + `updatePosition`/`itemsOf`/`updateListFields`/`deleteItem`/`observeListIdsFor`.
- ✅ `core:data`: `LibraryRepositoryImpl` — تدفّقات Room خالصة للقوائم/التقييمات/سجل الحلقات + إحصاءات مركّبة (`combine` لستة عدّادات) + CRUD القوائم (إنشاء/تعديل/حذف/نسخ مع عناصرها) + `reorderList` داخل معاملة + `exportList`.
- ✅ `feature:library` (وحدة جديدة): شاشة `LibraryRoute` بتبويبات **المشاهدة لاحقاً / تمت مشاهدته / تقييماتي / قوائمي**، صف إحصاءات حيّ (تمت مشاهدته/المشاهدة لاحقاً/أعجبني/تقييماتي/حلقات مشهودة/مواسم مكتملة)، مرشّحات وترتيب للتقييمات، `TvLibraryCard` (تقييم المستخدم + شارات الحالة)، مدير القوائم (بطاقات + قائمة خيارات: إعادة تسمية/نسخ/حذف بتأكيد)، `CustomListDetailRoute` بسحب-وإفلات (`ReorderableItemList`)، `ListEditorRoute` (اسم/وصف/رابط غلاف)، `ExportListDialog` (JSON/نص + مشاركة عبر ShareSheet + نسخ)، وورقة `AddToListSheet` (تحديد عضوية + إنشاء قائمة سريع).
- ✅ `core:ui`: `TvMediaPosterCard` يقبل `onLongClick` (فتح ورقة «أضف إلى قائمة» من شبكة التصفّح) + `TvLibraryCard` الجديدة.
- ✅ `feature:details`: زر **شوهد** الجديد (علم على مستوى العمل) + زر **قائمة**؛ أزرار الحالة صارت `FlowRow` (5 أزرار تتكيّف مع العرض)، وتُمرَّر `seasonTotal` عند تعليم حلقة (لإحصاء المواسم المكتملة).
- ✅ `:app`: وجهتا `Library` و`CustomListDetail`/`CustomListEditor` + **شريط تنقّل سفلي** (استكشف/مكتبتي) يظهر في الوجهات الجذرية فقط + ورقة «أضف إلى قائمة» مُضافة على مستوى الرسم البياني (بلا اعتماد بين وحدات المزايا).
- ✅ الاختبارات: 15 لمستودع المكتبة (تدفّقات/CRUD/نسخ/ترتيب/تصدير/إحصاءات)، 14 للمُنسّق وإعادة الترتيب (منها تصدير 50 عنصراً)، 24 لأربعة ViewModels في `feature:library`، وتحديث اختبارات التفاصيل (علم «شوهد» + `seasonTotal`) — **إجمالي المشروع 95 اختباراً، 0 فشل**.
- ⚠️ **تعديل عن الخطة:** (1) أُضيف تبويب رابع «تمت مشاهدته» لأن الويب يملك علماً مستقلاً لكل عمل (`watched_<id>`) وإحصاء «تمت مشاهدته» — كان مفقوداً من نموذج §4. (2) الغلاف يقبل **رابط صورة** فقط (لا رفع ImgBB) لأن الوسيط المُنشَر لا يملك مسار رفع، وقاعدة «بلا مفاتيح داخل التطبيق». (3) اختبار السحب أُنجز كاختبارات وحدة لمنطق الترتيب + تحقّق يدوي على المحاكي (تدوير الشاشة)، لأن `androidTest` معطّل في إعداد المشروع.
- ✅ **التحقق على المحاكي (at35/x86_64):** تم — شريط التنقّل السفلي، صف الإحصاءات الحيّ، التبويبات الأربعة، أزرار التفاصيل الخمسة (شوهد/مشاهدة لاحقاً/إعجاب/مراجعة/قائمة)، إنشاء قائمة من الورقة السفلية، السحب-والإفلات (تغيّر `position` في Room)، **نجاة الترتيب من تدوير الشاشة**، تصدير JSON/نص + مشاركة، نسخ قائمة (مع العناصر)، ومحرّر القائمة. صفر أعطال في logcat.

### المرحلة 5 — الملف الشخصي والشارات

**الهدف:** مكافئ `index.html` + `profile*.js` + `badges.js`.

المهام:
1. `feature/profile`:
   - رأس الحساب: صورة (ImgBB اختيارياً) + اسم + غلاف + إحصاءات `TvStatCard`.
   - تبويبات المستخدم: مُقيَّم / مشاهدة لاحقاً / قوائم مخصّصة (customTabsManager → تبويبات ديناميكية من `custom_lists`) — بـ ScrollableTabRow.
   - شبكات محتوى التبويبات تعيد استخدام `TvPosterCard` مع النجوم.
2. `core/domain`: `BadgesCatalog` (نقل BADGES_CATEGORIES + الطبقات والألوان من `js/badges.js` — نفس الشارات والمعايير) + `BadgesEvaluator` يفحص عند كل كتابة.
3. شاشة الشارات مع المقفل/المفتوح وتواريخ الفتح.
4. **مشاركة الملف الشخصي**: توليد بطاقة صورة (Bitmap من Compose `GraphicsLayer`) + رابط عام (بيانات مشفرة base64 أو سحابية كما الويب عبر `fetchPublicData` ومسار مشاركة — يُقرأ تفصيله في WP-8) عبر ShareSheet. شاشة معاينة عامة `SharedProfileScreen` تقرأ الرابط.

**معيار القبول:** إحصاءات تطابق 100% عمليات المستخدم (مطابقة صيغة حساب الويب موثقة WP-7.1)؛ فتح شارة يُعلن Snackbar + يُخزّن؛ المشاركة تُنتج صورة ورابطاً قابلين للفتح من نسخة الويب.
**الاختبارات:** `BadgesEvaluator` بجدول حالات، ViewModel إحصاءات ببيانات معروفة، UI test لعرض الشارات.
**المدة:** 3–4 أيام.

**حالة التنفيذ (المرحلة 5 — مكتملة):**
- ✅ `core:domain`: `BadgesCatalog` (24 شارة — نفس المعرّفات والفئات والطبقات والنقاط والعتبات ونفس الترتيب الوارد في `js/badges.js`)، `BadgesEvaluator` (تقييم نقيّ = نفس حلقة `checkAndUnlock`)، `BadgeLevels` (منحنى `getLevelInfo` حرفياً)، ونماذج `BadgeStats`/`ProfileStats`/`UserProfile`/`ProfileShare` + `ProfileRepository`.
- ✅ `core:database` (v5): `user_media.releaseDate` (لشارة الكلاسيكيات **بلا شبكة** — الويب يجلب تواريخ الإصدار لكل فيلم)، `badges.tier` نصّية (bronze/silver/gold/platinum)، وعدّادات مُجمَّعة: `observeWatchedMovieCount`/`observeWatchedSeriesCount`/`observePerfectRatedCount`/`observeLowRatingCount`/`observeClassicMovieCount` + `observeListCount`/`observeMaxItemsInList` + `observeCount` لـ(favorite_people/subscriptions/badges) + `BadgeDao.observeIds`.
- ✅ `core:data`: `ProfileRepositoryImpl` — لقطة إحصاءات واحدة مدمجة من Room (تسعة تدفّقات) + `checkBadges()` (تقييم + كتابة + إرجاع الجديد) + `shareLink()`/`decodeShareLink()` + `ProfileStore` (DataStore `profile_prefs`: الاسم/الصورة/الغلاف + `cloud_username` كخطّاف للمرحلة 7) خلف واجهة `ProfileHeaderStore` القابلة للاختبار.
- ✅ `feature:profile` (وحدة جديدة): `ProfileRoute` (رأس: غلاف + صورة رمزية + الاسم + المستوى/النقاط + عدّاد الشارات، صف إحصاءات حيّ بـ7 بطاقات، `ScrollableTabRow` بالتبويبات الثابتة الثلاثة **+ تبويب لكل قائمة مخصّصة** كما الويب، مرشّحات ترتيب، شبكات تعيد استخدام `TvLibraryCard`)، `BadgesRoute` (بطل بالنقاط + حلقة تقدّم المستوى + المحقّق/الكل، تبويبات الفئات الست، شبكة مقفل/مفتوح **بتاريخ الفتح**)، `ProfileEditDialog`، `ShareProfileDialog` + `ShareProfileCard` + `ShareImageWriter` (PNG عبر GraphicsLayer → FileProvider → ShareSheet)، و`SharedProfileRoute` لقراءة الرابط.
- ✅ `core:ui`: `TvStatCard` (نُقلت من `LibraryContent` لتُشارَك مع المكتبة) + `TvBadgeCard` + خرائط `BadgeIcon→Material` وألوان الطبقات (نفس قيم `TIER_COLORS`).
- ✅ `:app`: تبويب ثالث **حسابي** في شريط التنقّل، وجهات `Badges`/`SharedProfile`، `FileProvider` (`${applicationId}.fileprovider`) + `file_paths.xml`، رابط `tvt://profile?data=…`، و`BadgeWatcherViewModel` يفحص الشارات عند كل تغيير في Room ويعلن الجديد عبر **Snackbar** على مستوى التطبيق.
- ✅ الاختبارات: 24 لكتالوج/مُقيّم/مستويات الشارات، 20 لمستودع البروفايل ومرمّز الرابط، 22 لأربعة ViewModels — **إجمالي المشروع 153 اختباراً، 0 فشل**.
- ⚠️ **تعديل عن الخطة:** (1) **الرابط المشارك محلي بالكامل** (`tvt://profile?data=<base64url>` من JSON مضغوط) بدل رابط السحابة `?cloudProfile=&token=` — لأن الرابط المتوافق مع الويب يتحقّق عبر تيليغرام ولا يوجد إلا في المرحلة 7؛ نقطة الدخول نفسها ستنتقل إليه هناك. (2) الصورة الرمزية/الغلاف **برابط صورة** (لا رفع ImgBB) لنفس سبب المرحلة 4. (3) `old_school` تُحسب محلياً من `releaseDate` بدل فحص شبكي لكل فيلم مشاهد.
- ✅ **التحقق على المحاكي (at35/x86_64):** تم — تبويب «حسابي»، الرأس (الاسم + المستوى/النقاط + العدّاد)، الإحصاءات الحيّة، التبويبات الثلاثة + ترتيب، شبكة التقييمات بشارات الحالة، **إعلان فتح الشارات عبر Snackbar** مع تخزينها في Room (4 شارات: bronze/silver بتواريخها)، شاشة الشارات (النقاط/حلقة المستوى/الفئات/المقفل-المفتوح)، حوار المشاركة وتوليد البطاقة (PNG 714×579 → مُنتقي المشاركة)، **فتح `tvt://profile?data=…`** وعرض الملف المشترك، ومحرّر الملف (حفظ الاسم في DataStore). صفر أعطال في logcat.

### المرحلة 6 — الإشعارات

**الهدف:** مكافئ `notifications.js` + `notifications.html` كإشعارات نظام أندرويد.

المهام:
1. `core/notifications`:
   - `NotificationChannels`: «حلقات ومواسم» / «توصيات» / «رائج» (+ قناة صامتة اختيارية للتوصيات).
   - `NotificationsChecker` — نقل منطق الأنواع الثمانية: `new_season`, `new_episodes`, `season_complete`, `countdown`, `favorite_people` (أعمال الأشخاص المفضلين), `trending` (SA: discover ب`watch_region=SA`), `recommendation`, «اكتشاف اليوم» — كلها تقرأ Room (اشتراكات/مفضلات/تقييمات) + TMDB عبر الوسيط، وتكتب إلى `notification_history`.
   - `NotificationsWorker` (PeriodicWorkRequest: افتراضي 6 ساعات، قابل للضبط 1–24؛ قيود: بطارية غير منخفضة + شبكة أي).
   - صلاحية `POST_NOTIFICATIONS` (33+) بطلب سياقي من شاشة الإشعارات + احترام الرفض.
   - إلغاء تكرار كما الويب (`hasRecentNotificationForMedia` بمدد تبريد لكل نوع).
2. `feature/notifications`: سجل (قائمة بثلاث قنوات بصرياً), قراءة/حذف, اشتراك/إلغاء من التفاصيل, زر «فحص الآن» (تشغيل Worker فوري + مؤشر تقدم), إعدادات الأنواع مرتبطة بـ DataStore.
3. النقر على إشعار → Deep link للعمل/الشخص المعني (Navigation3 deep links) وفتح مركز الإشعارات عموماً.
4. الحصانة من Doze: توثيق سلوك WorkManager للمستخدم في شاشة الإشعارات (بلا طلبات استثناء بطارية مزعجة).

**معيار القبول:** إشعار حالة صحيح لكل نوع (سيناريوهات اختبار مصطنعة ببيانات ثابتة)؛ لا إشعار مكرر خلال فترة التبريد؛ تعطيل نوع من الإعدادات يوقفه فعلياً.
**الاختبارات:** منطق الفحص كله فحص وحدة نقي (زمن وهمي عبر `kotlinx-datetime`/اختبار الساعة)، WorkManager عبر `WorkManagerTestInitHelper`، UI test للسجل والاشتراك.
**المدة:** 4–5 أيام.

**حالة التنفيذ (المرحلة 6 — مكتملة):**
- ✅ `core:domain`: نماذج `NotificationType` (الأنواع التسعة + `UNKNOWN` للحصانة عند الاستعادة) / `NotificationChannel` / `NotificationPriority` / `AppNotification` / `NotificationCandidate` / `NotificationSettings` / `NotificationSubscription` / `ShowSnapshot`…، و`NotificationRules` (منحنى التبريد `[1,6,12,24,48,72]`، صيغة «المتبقي» العربية، عتبة `isComplete`، `statusMap`، نوافذ التبريد 72س/7أيام، نافذة أعمال الشخص `-30..90`، حد 100 عمل/شخص، سقف 2 تنبيه سلبي/يوم، عتبة رواج 10) + `AirTimeFormatter` (تثبيت التاريخ المجرّد على 20:00 محلياً كما الويب + لاحقة `\nالموعد: …`) + قوالب النصوص العربية بنفس **مفاتيح إلغاء التكرار** في الويب.
- ✅ **فصل نقي/غير نقي:** كل قرار في `NotificationRules` دوال خالصة تأخذ الزمن والمنطقة والمصادر كوسائط وتُرجع `SubscriptionOutcome` — أي أن المنطق كله مُختبَر بساعة ثابتة وبلا شبكة (كما طلبت الخطة حرفياً)، والتنفيذ في `NotificationEngine` يوفّر البيانات ويكتب النتائج فقط.
- ✅ `core:database` (v6): `notification_history.dedupKey` (فهرس **فريد** — إلغاء التكرار مفروض بقاعدة البيانات بدل `history.some(...)`)، `posterPath`، `priority`، `subscriptions` بحقول الويب (`lastKnownSeason`/`lastKnownEpisode` كرمز/`lastAnnouncedSeason`/مفتاحا النوع)، `favorite_people.lastCheckedWorkIds`، وجدول `notification_state` لدفاتر الفحص.
- ✅ `core:data`: `NotificationSettingsStore` (DataStore `notification_settings`، خارج الحمولة) + `NotificationRepositoryImpl` (بوابة الفاصل الزمني + `checkNow(force)`) + `NotificationEngine` (ستّ فحوص: اشتراكات/أعمال المفضلين/رائج SA/توصيات/اكتشاف اليوم/مشاهدة سلبية) + `TimeModule` (ساعة قابلة للتثبيت في الاختبارات).
- ✅ `core:notifications` (وحدة جديدة): `NotificationChannels` (ثلاث قنوات: حلقات ومواسم / توصيات / **رائج صامتة** `IMPORTANCE_LOW`)، `NotificationPoster` (نقر → `tvt://details?…&notif_id=` + صمت للأولوية المنخفضة)، `NotificationsWorker` (`@HiltWorker`)، و`NotificationSchedule` + تنفيذه بـWorkManager (دوري 1–24س بقيود شبكة+بطارية، و«فحص الآن» **مُعجَّل** بقيود الشبكة وحدها).
- ✅ `feature:notifications` (وحدة جديدة): سجل بثلاث قنوات بصرياً (شرائح تصفية بعدّاد غير المقروء لكل قناة)، قراءة/حذف/تعليم الكل/مسح بتأكيد، بطاقة إعدادات (مفتاح رئيسي + 9 مفاتيح أنواع + منزلق الفترة 1–24 + **ملاحظة Doze** بلغة واضحة)، وزر «فحص الآن» بمؤشّر تقدّم + Snackbar بالنتيجة.
- ✅ `:app`: تبويب رابع **الإشعارات** بشارة غير المقروء، `WorkManagerConfiguration` بـ`HiltWorkerFactory` (مع إزالة مُهيّئ androidx.startup)، إنشاء القنوات عند الإقلاع، ومتابعة الإعدادات (تفعيل ⇒ جدولة بالفترة، تعطيل ⇒ إلغاء) في `Application`، ومعالجة `notif_id` عند النقر.
- ✅ `feature:details`: زرّ **تنبيهات** سادس بحالة الاشتراك (اشتراك/إلغاء) يمرّر عدد المواسم — والاشتراك يبدأ **غير مُهيّأ** فيسجّل خط أساس صامت في أول فحص بدل إعلان حلقة عُرضت سابقاً.
- ✅ الاختبارات: 35 لمنطق الشارات/النصوص/تنسيق الوقت، 14 لمحرّك الفحص (تهيئة/إلغاء تكرار/تبريد/سقوف/مفاتيح الأنواع)، 12 لـViewModel — **إجمالي المشروع 216 اختباراً، 0 فشل**.
- ⚠️ **تعديلات عن الويب:** (1) **لا TVMaze** (كما المرحلة 3) — الاشتراكات تُفحص من TMDB `tv/{id}` وحدها. (2) **الاشتراك يبدأ غير مُهيّأ** بدل بذرة `S1E1` في الويب (التي تُعلن آخر حلقة عند أول فحص). (3) اختيار القالب حتمي بمفتاح الحدث بدل العشوائي (نفس التنوّع، قابل للاختبار). (4) «الرائج» و«اكتشاف اليوم» بمفتاح يوم `yyyy-MM-dd` بدل `Date.toDateString()`. (5) لا `BroadcastChannel`/قفل تبويبات (عملية واحدة + عمل فريد في WorkManager).
- ⚠️ **عطل حقيقي اكتُشف على المحاكي وأُصلح:** طلب «فحص الآن» المُعجَّل كان يحمل قيد «البطارية غير منخفضة»، و`WorkRequest.Builder.build()` يرفض ذلك (`Expedited jobs only support network and storage constraints`) فيُسقط التطبيق — فُصلت القيود (دوريّة: شبكة+بطارية، مُعجَّلة: شبكة فقط). لولا التحقق على الجهاز لما ظهر (اختبارات الوحدة لا تلمس عقد WorkManager هذا).
- ✅ **التحقق على المحاكي (at35/x86_64):** تم — شريط بأربعة تبويبات وشارة غير المقروء؛ الدورة الأولى للعمل الدوري أنتجت 3 إشعارات حقيقية على القناتين `tvt_trending`/`tvt_recommendations`؛ السجل والشرائح والعدّادات؛ النقر على إشعار ⇒ فتح التفاصيل + تعليمه مقروءاً (3←2)؛ «فحص الآن» بعد الإصلاح؛ تعطيل «الرائج» أوقفه فعلاً (4 صفوف قبل وبعد)؛ اشتراك من زر التفاصيل ⇒ صف Room غير مُهيّأ + **فتح شارة «دائماً على اطلاع»**؛ تعليم الكل كمقروء؛ مسح السجل بتأكيد ⇒ الحالة الفارغة؛ `WM-WorkerWrapper: Worker result SUCCESS`. صفر أعطال.

### المرحلة 7 — المزامنة السحابية عبر تيليغرام (الحرجة)

**الهدف:** تسجيل/دخول/نسخ/استعادة **متوافقة ثنائياً** مع نسخة الويب، بحفظ تلقائي.

المهام:
1. **WP-7.1 توثيق الصيغ (قبل أي كود):**
   - من كود الويب: `js/database.js` (hashPassword/updateIndex/register/login/restore), `js/list-core.js`, `js/profile-tabs.js`, `js/notifications.js`, `js/omdb.client.js` — استخراج **صيغ القيم** لكل مفتاح في ملحق أ + صيغة رسالة الفهرس + صيغة salt/hash.
   - إنشاء Golden fixtures في `core/testing/fixtures/web_backup_*.json` (مستندات منسّقة كأنتجها الويب).
2. `core/sync`:
   - `WebKeyCodec`: Room ⇄ خريطة مفاتيح الويب (كتابة/قراءة) بملحق أ مرجعاً.
   - `TelegramBackupImpl`: `register`, `login`, `logout`, `backupNow`, `restore`, فهرسة (updateIndex), تنزيل `telegram-file/`, رفع ImgBB (multipart), **PBKDF2 مطابق (150k + ملح الويب نفسه)**.
   - `BackupWorker` (Expedited OneTime) بـ debouncing: أي كتابة على جداول المستخدم تُجدول حفظاً بعد 10 ثوانٍ من الهدوء (تعادل الويب) مع coalescing؛ زر «حفظ الآن».
   - قفل ما بعد الاستعادة + منع التحميل الفارغ (تعادل فحوصات الويب: `isBackupInProgress`, تحقق الحجم الأدنى 50 حرفاً, `dataKeys.length == 0`).
   - استعادة: تحليل → إدخال Room upsert (دمج: الأحدث `updatedAt` يفوز) → تحديث جلسة DataStore → قفل الحفظ مؤقتاً → Snackbar نجاح/فشل.
3. `feature/auth`: شاشات تسجيل/دخول (اسم مستخدم/كلمة مرور/رمز مزامنة اختياري) + استعادة عند أول تشغيل بمسار «لدي نسخة على الويب».
4. `feature/settings`: قسم النسخ الاحتياطي (حالة الجلسة، آخر نسخة، حجمها، حفظ/استعادة/خروج، صورة الحساب).

**معيار القبول (بوابة الاستمرارية):**
- حمولة أنتجها التطبيق **تُستعاد في نسخة الويب** بنجاح (اختبار يدوي موثق).
- نسخة ويب حقيقية تُستعاد في التطبيق: كل التقييمات/القوائم/الحلقات/الاشتراكات/الشارات ظاهرة ومطابقة.
- جولتان ذهاباً وإياباً متتاليتان بلا فقد (idempotent).
**الاختبارات:** `WebKeyCodec` round-trip على كل fixtures (خريطة كاملة)؛ `TelegramBackupImpl` بـ FakeTelegramApi؛ اختبار تكامل واحد ضد الوسيط المنشور ببيانات اختبارية (يُتخطى في CI للبيئة).
**المدة:** 5–7 أيام (WP-7.1 وحدها 1–2 يوم).

### المرحلة 8 — الإعدادات والتلميحات النهائية

**الهدف:** `settings.html` كاملة + تلميح أول تشغيل + مشاركة التفاصيل.

المهام:
1. `feature/settings` أقسام:
   - **المظهر:** وضع الثيم (SYSTEM/LIGHT/DARK)، Dynamic Color on/off، مقياس التقييم الشخصي، تقليل الحركات (on/off فوق احترام النظام).
   - **اللغة:** لغة الواجهة (ar/en عبر per-app locales) + لغة البوستر + لغة العنوان.
   - **الإشعارات:** تفعيل عام + أنواع + فترة الفحص + زر فحص الآن + فتح إعدادات النظام للإشعارات.
   - **النسخ الاحتياطي:** (المرحلة 7).
   - **البيانات:** تصدير محلي JSON (نفس صيغة الحمولة كملف)، مسح الكاش المؤقت فقط، مسح كل البيانات (تأكيد AlertDialog).
   - **حول:** الإصدار، المصادر، شكر TMDB/OMDb/Trakt/TVmaze/Watchmode.
2. مشاركة بطاقة عمل من التفاصيل (Bitmap) عبر ShareSheet (بدل html2canvas) — زر مشاركة في شاشة التفاصيل.
3. Onboarding خفيف عند أول تشغيل: لغة → ثيم → (اختياري) تسجيل دخول/استعادة → إشعار صلاحية.
4. مراجعة `docs/ARCHITECTURE.md` النهائية + تحديث هذا المستند بحالة «مكتمل» لكل مرحلة.

**معيار القبول:** تغيير كل إعداد ينعكس فورياً بلا إعادة تشغيل (اللغة تسمح بإعادة إنشاء النشاط الواحدة المطلوبة)؛ مسح الكاش لا يمس بيانات المستخدم؛ تصدير JSON يُستورد في الويب يدوياً.
**الاختبارات:** ViewModel إعدادات (DataStore读写)، UI test لقسم المظهر واللغة، اختبار مسح البيانات لا يمس الجداول الخطأ.
**المدة:** 2–3 أيام.

### المرحلة 9 — تحصين الجودة والأداء

**الهدف:** بوابة إصدار خضراء شاملة.

المهام:
1. تغطية اختبارات إلى الأهداف: `core:sync ≥ 85%`, `core:data ≥ 80%`, `core:notifications ≥ 80%`, ViewModels ≥ 70% (JaCoCo بالقالب + عتبات).
2. Compose UI tests للرحلات: استكشف→تفاصيل→قيّم→مكتبتي→استعادة.
3. Screenshot tests للشاشات الرئيسية بثيمين × لغتين (Roborazzi أو Compose Preview Screenshot Testing).
4. فحوص وصولية: Espresso a11y + تدقيق TalkBack يدوي على الشاشات العشر.
5. أداء: Baseline Profile (N5) + قياس إقلاع بMacrobenchmark، معالجة أي قائمة بطيئة، فحص Recomposition (compiler metrics).
6. StrictMode/LeakCanary نظيفة في debug مطوّلة (القالب يفعّلها).
7. Detekt بلا انتهاكات (مع Compose rules) وتحديث `baseline.xml` فقط للمبررات الموثقة.
8. صلابة أوفلاين: طيران الشبكة كاملة + لقطات سلوك (خطأ → إعادة محاولة → كاش).

**معيار القبول:** CI الأخضر كلياً (بناء/اختبارات/detekt/jacoco) + اختبار يدوي 30 دقيقة بلا انهيار/تسريب.
**المدة:** 3 أيام + جهد مستمر خلال كل المراحل.

### المرحلة 10 — الإطلاق (Release)

**الهدف:** AAB موقّع على Play بمسار تدريجي.

المهام:
1. توقيع: keystore منفصل محفوظ بأمان (GitHub Secrets/environments — **لا يودع في المستودع أبداً**)؛ `signingConfig` release عبر متغيرات بيئة.
2. R8/ProGuard: تدقيق قواعد keep لـ kotlinx-serialization/Retrofit/Room/Hilt (قالب `proguard-rules.pro` من دليل المهارة) + فحص seeds ومقارنة سلوك debug/release على الرحلات الرئيسية.
3. `versionCode = 1` / `versionName = 1.0.0` (مخطط: semver + bump آلي في CI).
4. Play Console (خطوات بشرية خارج المستودع وفق سياسة المهارة): 
   - نموذج Data safety صادق: بيانات حساب (اسم مستخدم/كلمة مرور مجزأة) تُخزّن في بوت تيليغرام الخاص بالمستخدم + ImgBB لصورة اختيارية؛ لا بيع بيانات؛ حذف محلي فوري.
   - قوائم المتجر بالعربية والإنجليزية + لقطات هاتف/7"/تابلت + Adaptive Icon.
   - مسار: Internal (اختبار فريق) → Closed (مجتمع صغير) → **Staged rollout 10% → 50% → 100%** مع مراقبة Vitals (تعطل/ANR تحت أهداف Vitals).
5. تحديث `README.md` النهائي + `docs/` كاملة (معمارياً + دليل مساهمة + لقطات).
6. بعد الاستقرار: افتتاح v1.1 backlog (Widget Glance، أيقونات ديناميكية للثيم، جدولة مشاهدة...).

**معيار القبول:** إصدار 100% على الإنتاج مع Halted-rollout plan جاهز (تراجع الإصدار + hotfix) وVitals خضراء أسبوعاً.
**المدة:** 2 أيام + نافذة rollout أسبوعان.

---

## 8) الاختبار وجودة الكود

- **فلسفة:** Fakes over Mocks (نهج القالب) — كل اعتماد قابل للاستبدال بـ fake في `core/testing`.
- **مكدس:** JUnit + Truth + Turbine + coroutines-test (`TestDispatcherRule` من القالب) + room3-testing + WorkManager test + Compose ui-test + (اختياري Roborazzi).
- **عقد حرجة تُختبر دوماً:** `BackupCodec` (الذهنية الأعلى)، فهرس تيليغرام، صيغ مفاتيح الويب، إلغاء تكرار الإشعارات، ترقيم RemoteMediator، أزرار الحالة.
- **جودة:** Detekt + Compose rules (بالقالب) ببوابة CI؛ JaCoCo بالعتبات §المرحلة 9؛ ESLint-equivalent غير مطلوب (Kotlin).
- **تغطية RTL:** كل الاختبارات البصرية تعمل بالعربية افتراضياً وعينة منها بالإنجليزية.
- **التزامات (commits):** conventional commits + مراجعة عبر فروع قصيرة؛ كل فرع يمر بـ `pre-merge` (detekt→test→assemble) كما في القالب.

## 9) CI/CD والنشر

| المسار | الغرض |
|---|---|
| `.github/workflows/pre-merge.yml` (بالقالب، يُحدَّث) | detekt → testDebugUnitTest → assembleDebug + JaCoCo report artifact |
| `.github/workflows/android.yml` (بالقالب) | assembleDebug على مصفوفة API |
| `.github/workflows/gradlew-validation.yml` + `dependabot.yml` (بالقالب) | كما هي |
| **جديد:** `release.yml` | عند tag `v*`: bundleRelease + توقيع + رفع Artifact + (يدوي) Play Internal عبر fastlane/Gradle Play Publisher — رفع Play النهائي خطوة بشرية موثقة |
| مستودع tvt-web | **لا يتغير إطلاقاً** — الوسيط المنشور هو العقد؛ يظل gitleaks يحميه |

**عقد الوسيط (يُثبَّت باختبار دخاني):** اختبار `contract/` يدوي/أسبوعي يضرب `tmdb`, `imdb-rating`, `watchmode`, `telegram` (ببيانات اختبار) للتأكد من عدم انجراف المنبع.

## 10) سجل المخاطر

| # | الخطر | الأثر | الاحتمال | التخفيف |
|---|---|---|---|---|
| R1 | صيغ قيم مفاتيح الويب غير موثقة بالكامل | كسر الاستعادة | متوسط | WP-7.1 fixtures قبل الكود + جولات اختبار متبادلة حقيقية (بوابة الاستمرارية) |
| R2 | انجراف الوسيط upstream (tvt-web يتغير) | انهيار الشبكة | منخفض | عقد ثابت + اختبار دخاني أسبوعي + الويب مستقر منذ آخر التزام |
| R3 | حدود معدل تيليغرام مع الحفظ التلقائي | رسائل مرفوضة | متوسط | debounce 10s + قفل عملية واحدة + تراجع أُسّي |
| R4 | Doze يؤخر فحص الإشعارات | إشعارات متأخرة | متوسط | WorkManager constraints + زر «فحص الآن» + توثيق توقعات للمستخدم |
| R5 | قرار androidx.room3 مقابل room 2.8 | تأخير المرحلة 1 | منخفض | فحص قابلية الحل أول يوم من المرحلة 1؛ خطة الاحتياط جاهزة (بلا تغيير بالمخطط) |
| R6 | تعقيد صيغة فهرس تيليغرام (رسالة الويب) | فشل الدخول/الاستعادة | متوسط | استخراجها حرفياً في WP-7.1 + اختبار مقابل فهرس حقيقي من بيئة الويب |
| R7 | تغيرات TMDB (watch providers/search) | أزرار تتعطل | منخفض | عزل الاستدعاءات في مستودع واحد + اختبارات عقد أسبوعية |
| R8 | تباين Dynamic Color فوق البوسترات | نص غير مقروء | منخفض | أقنعة تدرج فوق الصور + فحص تباين في المرحلة 9 |
| R9 | حجم خط Cairo المضغوط | حزمة أكبر ~1.5MB | منخفض | مقبول مقابل اعتماد CDN (خط أحمر أوفلاين) |
| R10 | فقدان كلمة مرور المستخدم | استعادة مستحيلة | منخفض | نفس آلية الويب (hash فقط في الفهرس) + رسالة تحذير واضحة + رمز مزامنة احتياطي |
| R11 | تنظيف R8 يكسر kotlinx-serialization | انهيار release فقط | متوسط | قواعد keep مدققة + اختبار release إلزامي قبل الرفع |
| R12 | Play Data safety غير دقيقة | رفض مراجعة | متوسط | نموذج صادق (تيليغرام/ImgBB/TMDB) + مراجعة يدوية موثقة قبل الإرسال |

## 11) الجدول الزمني والتسليمات

| المرحلة | المدة التقديرية | التسليم القابل للإظهار |
|---|---|---|
| 0 تنظيف القالب | 1–2 يوم | هيكل نظيف يُبنى |
| 1 الأساس | 3–5 أيام | شبكة رائجة أوفلاين |
| 2 الاستكشاف | 3–5 أيام | تصفّح كامل بفلاتر وبحث |
| 3 التفاصيل | 5–7 أيام | تفاصيل كاملة بحلقات ومنصات |
| 4 المكتبة | 4–6 أيام | قوائم + تتبّع + سحب |
| 5 الملف والشارات | 3–4 أيام | ملف شخصي + مشاركة |
| 6 الإشعارات | 4–5 أيام | إشعار نظام حقيقي بكل نوع |
| 7 المزامنة (الحرجة) | 5–7 أيام | **بوابة الاستمرارية:** ويب ⇄ أندرويد |
| 8 الإعدادات | 2–3 أيام | شاشة إعدادات كاملة |
| 9 التحصين | 3 أيام (+مستمر) | CI خضراء بعتبات تغطية |
| 10 الإطلاق | 2 يوم + أسبوعان rollout | **v1.0.0 على Play 100%** |

**الإجمالي التقديري:** ~35–45 يوم عمل فعلي (~7–9 أسابيع بواقعية). **نقطة ألفا داخلية** بعد المرحلة 7 (الحلقة الكاملة + الاستمرارية). **نقطة بيتا مغلقة** بعد المرحلة 9.

---

## الملحق أ) خريطة مفاتيح localStorage → جداول Room

| مفتاح الويب (بادئة) | الجدول/الحقل في Android | صيغة القيمة |
|---|---|---|
| `mlate` / `tvlate` | `user_media.watchlist=true` | مصفوفة معرفات — تُوثق في WP-7.1 |
| `rating_<id>` / `rating_tv_<id>` | `user_media.userRating` | رقم نصي — موثقة (نجوم 1–10) |
| `review_<id>` / `review_tv_<id>` | `user_media.review` | نص |
| `like_<id>` / `like_tv_<id>` | `user_media.isLiked` | علامة — WP-7.1 |
| `watched_<id>` / `watched_tv_<id>` | `user_media.isWatched` | **علم على مستوى العمل** (زر «شوهد» في التفاصيل) — أُضيف في المرحلة 4 |
| `watch_date_<id>` / `watched_date_tv_<id>` | `user_media.watchedAt` | تاريخ — أُضيف في المرحلة 4 |
| حلقات السلسلة (موسم/حلقة) | `episodes` | أزواج موسم/حلقة + `seasonTotal` (المرحلة 4) — WP-7.1 |
| `watched_date_tv_<showId>` | `episodes.watchedAt` | تاريخ — WP-7.1 |
| `rating_tv_<showId>_<s>_<e>` | `episodes.userRating` | رقم نصي |
| قوائم `customTabsManager` | `custom_lists` + `custom_list_items` | **WP-7.1 (الصيغة الأهم غير المستخرجة بعد)** |
| `favorite_people` | `favorite_people` | WP-7.1 |
| `notification_subscriptions` | `subscriptions` | WP-7.1 |
| `notification_history` | `notification_history` | WP-7.1 |
| `notification_settings` | DataStore (خارج الحمولة) | — |
| شارات (`badges_*`) | `badges` | WP-7.1 |
| `telegram_sync_code` | DataStore (`cloudSyncCode`) | message_id — **يدخل الحمولة كما هو** |
| `cloud_username` / `cloud_password_hash` / `cloud_profile_image` | DataStore + حمولة `_profile` | نصوص |
| `theme`, `animationsEnabled`, `personalRatingScale`, `posterLanguage`, `titleLanguage` | DataStore — تُرفع كما الويب (مفاتيح غير مستبعدة) | نصوص |
| المسبوقات المستبعدة (`*_details_`, `trakt_`, `omdb_*`, `cached_`, …) | لا شيء (كاش فقط) | — |

> قاعدة `BackupCodec`: كل مفتاح غير مستبعد يجب أن يظهر في الحمولة بنفس اسمه وقيمته بصيغة الويب — بما فيها مفاتيح الإعدادات الشخصية.

## الملحق ب) خريطة صفحات الويب → شاشات Android

| صفحة الويب | الشاشة/الوجهة |
|---|---|
| `index.html` (الملف) | `feature/profile` — تبويب «حسابي» |
| `browse.html` | `feature/browse` — تبويب «استكشف» |
| `details.html` | `feature/details` — شاشة دفعية (Shared Element) |
| `list.html` + `create.html` | `feature/library` — تبويب «مكتبتي» + محرر القائمة |
| `notifications.html` | `feature/notifications` — تبويب «الإشعارات» |
| `settings.html` | `feature/settings` — دخول من «حسابي» (أعلى) |
| `offline.html` | لا مقابل — حالات فارغة/خطأ داخل كل شاشة |
| نافذة الدخول (`openLoginModal`) | `feature/auth` |
| الملف المشترك (رابط عام) | `SharedProfileScreen` (deep link) |

## الملحق ج) خريطة مسارات الوسيط → خدمات Retrofit

| مسار الوسيط (تحت `/api`) | الخدمة/النقطة | الاستخدام |
|---|---|---|
| `tmdb/discover/movie|tv` | `TmdbApi.discover()` | تصفّح + إشعارات الرائج SA |
| `tmdb/trending/…`, `tmdb/search/multi` | `TmdbApi.trending()/searchMulti()` | شرائح الرائج والبحث |
| `tmdb/{movie|tv}/{id}` (+`/credits`, `/recommendations`, `/similar`, `/external_ids`, `/season/{n}`, `/images`, `/videos`) | `TmdbApi.details()/…` | تفاصيل كاملة |
| `tmdb/genre/…`, `tmdb/discover/…/watch/providers` | `TmdbApi.genres()/watchProviders()` | فلاتر |
| `trakt/movies|shows/trending` | `TraktApi.trending()` | تبويب رائج |
| `watchmode/…` | `WatchmodeApi.sources()` | منصات المشاهدة |
| `tvmaze/…` | `TvmazeApi` | صور عالية الدقة |
| `omdb` | `OmdbApi.rating()/seasonRatings()/episodeRatings()` | تقييمات بديلة/تفصيلية |
| `imdb-rating` | `ImdbApi.rating()` | تقييم IMDb (JSON-LD ثم Regex ثم OMDb ثم MDBList بالوسيط) |
| `imdb-media/…` | `ImdbApi.media()` | صور المعرض |
| `mdblist` | `MdblistApi` | احتياطي تقييمات |
| `imgbb` | `ImgbbApi.upload()` | صورة الحساب/الغلاف |
| `telegram/sendMessage|sendDocument|editMessageText|…` | `TelegramApi` | الفهرس + النسخ الاحتياطي |
| `telegram-file/…` | `TelegramFileApi.download()` | الاستعادة (يدعم Range) |
| `gotiny` / `shorten` | **غير مستخدمة** (D4) | — |

---

**نهاية الخطة** — كل تغيير معماري لاحق يُعكس في هذا المستند أولاً (قاعدة «التوثيق قبل الالتزام» كما في نسخة الويب).
