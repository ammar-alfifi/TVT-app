# تقرير التحقق النهائي — تكامل خط التقييمات (الخادم ⟷ التطبيق)

> التاريخ: 2026-10-15 · النطاق: `tvt-web` (Cloudflare Pages) ⟷ `TVT_App` (Android/Kotlin)
> الحالة: **مُتحقَّق منه حياً (live)** — 252 اختباراً وحدة ناجحاً، `:app:assembleDebug` ناجح،
> detekt نظيف في `core/data` و`core/network`.

## 1. الملخص التنفيذي

النظامان يتكاملان بشكل صحيح. التقييمات الجماعية (shards) **مطابقة 100%** للمصدر الرسمي
`datasets.imdbws.com/title.ratings.tsv.gz`. اكتُشف **خلل عقد واحد** في مسار الوسيط الحي
(`votes: 0` تعني "غير معروف" لكن التطبيق كان يخزّنها صفراً حقيقياً) وأُصلح، مع اختبارات تثبيت.
ثلاث نقاط عقد أخرى (حقول `version.json` الجديدة، ترقيم الأجزاء، حقل `source`) تحقّقت سليمة
دون تعديل. تبقى مخاطر تشغيلية موثّقة (أهمها تباعد Cinemeta عن البيانات الرسمية للعنواين الحديثة).

## 2. حالة الطرفين

### الخادم — `https://shownow.pages.dev` (لا يحتاج إعادة نشر)
- `/ratings/{00..99}.json` → `200 application/json`، صيغة `{"tt…":[rating, votes]}`.
- `/ratings/version.json` → `{"updated":1792080202190,"shardCount":100,"titles":1721046}`.
  عدد `titles` = 1,721,046 **مطابق تماماً** لعدد صفوف `title.ratings.tsv.gz`.
- ترويسة الأجزاء: `cache-control: public, max-age=3600, stale-while-revalidate=86400`.
- `/api/imdb-rating?id=tt…` → `{"rating","votes","source"}` + `x-rating-cache: HIT|MISS`،
  كاش حافة 6 ساعات (`max-age=21600, s-maxage=21600`). السلسلة:
  JSON-LD ← Regex ← Cinemeta ← OMDb ← MDBList (MDBList معطّل لغياب المفتاح).

### التطبيق — `TVT_App`
- `core/network`: `CinemetaApi`, `CinemetaModels` (بلا حقل `rating` في `VideoDto` عمداً)،
  `ImdbRatingApi`, `ImdbShardApi`, `OmdbApi.title()`, كاش OkHttp 25MB، `ignoreUnknownKeys = true`.
- `core/data`: `RatingsRepositoryImpl` بمسارين (جماعي: أجزاء ← Cinemeta ← حي ← OMDb /
  فردي: Cinemeta ← أجزاء للأصوات ← حي ← OMDb)، TMDB ملاذ أخير (`rating = null`)،
  كاش سلبي 24 ساعة للمعرّف، `version` كل 6 ساعات، الحلقات من الأجزاء/OMDb فقط.

## 3. جدول التحقق الحي (من منظور التطبيق)

تسلسل المستودع: `version.json` ← جزء ← `/api/imdb-rating` ← Cinemeta، ومقارنة كل قيمة بالمصدر الرسمي.

| tconst | shard | داخل الجزء | الجزء `[r,v]` | الرسمي `[r,v]` | مطابق؟ | `/api/imdb-rating` | Cinemeta |
|--------|-------|-----------|--------------|----------------|--------|--------------------|----------|
| tt1058323 | 23 | نعم | `[9.1, 51]` | `9.1, 51` | ✅ | `9.1, votes:0, source:cinemeta` | 9.1 |
| tt0903747 | 47 | نعم | `[9.5, 2691090]` | `9.5, 2691090` | ✅ | `9.5, votes:0, source:cinemeta` | 9.5 |
| tt0111161 | 61 | نعم | `[9.3, 3252447]` | `9.3, 3252447` | ✅ | `9.3, votes:0, source:cinemeta` | 9.3 |
| tt0000001 | 01 | نعم | `[5.7, 2234]` | `5.7, 2234` | ✅ | `5.9, votes:0, source:cinemeta` | 5.9 ⚠️ |
| tt0000100 | 00 | نعم | `[4.7, 81]` | `4.7, 81` | ✅ | `4.6, votes:0, source:cinemeta` | 4.6 ⚠️ |
| tt13611778 (جديد) | 78 | لا | — | غير مُقيَّم | — | `404 {"error":"Rating not found"}` | — |

- **ترقيم الأجزاء**: `shardName()` = آخر رقمین من المعرّف الرقمي، مطابق للأسماء الفعلية على الـ CDN
  (`tt1058323→"23"`, `tt0903747→"47"`, `tt0111161→"61"`, `tt0000001→"01"`, `tt0000100→"00"`).
- **عنوان جديد غير موجود في الأجزاء**: `tt13611778` (فيلم 2026-10-30) غير موجود في الجزء 78 ولا في
  مجموعة البيانات؛ الوسيط يعيد 404 → التطبيق يسقُط إلى badge TMDB المميَّز (`rating = null`). ✅ سلوك صحيح.
- **عيّنة موسّعة (14 عنواناً قادماً 2026)**: 6 غير مُقيَّمة بعد → 404، و8 مُقيَّمة → مصدر `cinemeta`.
  جميع قيم الأجزاء للعناوين المُقيَّمة مطابقة للرسمي، بينما قيم Cinemeta تباعدت في عدة حالات
  (مثال أبرز: `tt35511966` رسمي `8.1` مقابل Cinemeta `7.0` — فرق 1.1).

### السلوك الطرفي المتحقَّق
- طلب جزء غير موجود (`/ratings/notashard.json`) → `200 text/html` (SPA fallback) بدل 404.
  التطبيق يلتقط فشل فك الترميز داخل `runCatching` → `null`؛ **لا انهيار** (مخاطفة موثّقة أدناه).

## 4. خلل العقد المُكتشف والمُصلَح

### 🐞 `votes: 0` تعني "غير معروف" — كانت تُخزَّن كعدد أصوات حقيقي
**الاكتشاف (حي):** الوسيط يعيد `{"rating":…,"votes":0,"source":"cinemeta"}` عند سقوطه إلى Cinemeta
(والتي لا تحمل أصواتاً أصلاً). في الكود، `fetchLiveRating` كان يخزّن `votes = 0` مباشرةً، ما يعني:
1. عرض "0 صوت" بدل إخفاء عدد غير معروف.
2. **الأسوأ:** شرط الاختصار في `resolveOne` (`cached.votes != null`) يصبح `true`، فيتوقف المسار
   الفردي عن محاولة إلحاق الأصوات الحقيقية من الأجزاء **نهائياً** لذلك العنصر.

**الإصلاح (`core/data/.../RatingsRepositoryImpl.kt`):**
- دالّة مساعدة `Int?.knownVotes(): Int?` تُرجع `null` لأي قيمة `<= 0`.
- طُبّقت على مسارات `fetchLiveRating` و`fetchOmdbRating` و`fetchShardRatings` (اتساق كامل).
- شرط الاختصار في `resolveOne` صار `cached.votes.knownVotes() != null`، فأي صف قديم مخزَّن بـ `0`
  يُعاد حلّه ويُشفى تلقائياً من الأجزاء.
- وُثِّق حقل `source` في `fetchLiveRating`: كل مصادر الوسيط بيانات IMDb، ووسم مجهول لا يكسر الـ badge.

**الاختبارات المضافة:**
| الاختبار | الملف |
|----------|-------|
| `a zero vote count from the live proxy is stored as unknown, not zero` | `RatingsRepositoryImplTest` |
| `a zero vote count from OMDb is stored as unknown, not zero` | `RatingsRepositoryImplTest` |
| `a cached zero-vote proxy rating does not block the folder from attaching the real count` | `RatingsRepositoryImplTest` |
| `a legacy cached zero-vote snapshot is re-resolved and healed from the folder` | `RatingsRepositoryImplTest` |
| `an unrecognised proxy source label is still treated as imdb` | `RatingsRepositoryImplTest` |
| `shard name is the last two digits of the numeric imdb id` | `RatingsRepositoryImplTest` |

### ✅ نقاط عقد تحقّقت سليمة (بلا تعديل)
1. **`version.json` الجديد** (`shardCount`/`titles`): Retrofit يبني المُحوِّل بـ
   `Json { ignoreUnknownKeys = true }` (في `AppModule`)، فالحقول الجديدة تُتجاهَل و`updated` يُقرأ.
   أُضيف اختبار صغير يثبت قراءة `{"updated":…,"shardCount":100,"titles":…}`.
2. **ترقيم الأجزاء**: مطابق (مُتحقَّق حياً + اختبار `shardName`).
3. **حقل `source`**: يُعامَل دائماً كـ `RatingSource.IMDB` (badge لا يتأثر بأي وسم مجهول).

## 5. الاختبارات النهائية

```
./gradlew testDebugUnitTest :app:assembleDebug :core:data:detekt :core:network:detekt
BUILD SUCCESSFUL

suites=33  tests=252  failures=0  errors=0  skipped=0   (كان 244، +8 جديدة)
  core/data: 79   core/domain: 77   feature/library: 27   feature/profile: 22
  feature/details: 17   feature/notifications: 16   feature/browse: 6   app: 6   core/network: 2

detekt: core/data = 0 نتائج، core/network = 0 نتائج   (الملاحظات السابقة في وحدات أخرى لم تُمَس)
APK: app/build/outputs/apk/debug/app-debug.apk (40.3 MB)
```

## 6. المخاطر والتوصيات المتبقية

| # | الخطر | الأثر | التوصية |
|---|-------|-------|---------|
| 1 | **تباعد Cinemeta عن الرسمي** للعناوين الحديثة (فرق يصل 1.1، ولا أصوات) | مسار **التفاصيل** قد يعرض رقماً مختلفاً عن الجزء/الرسمي | في `resolveOne`، إن وُجد المعرّف في الجزء (المصدر الموثوق، يحمل القيمة **والأصوات** بطلب واحد) فأعطِ الجزء الأولوية للقيمة، وCinemeta فقط عند غياب الجزء. لم أغيّر الأولوية لأن التصميم "Cinemeta أولاً" موثّق ومتحقَّق منه — قرار منتج. |
| 2 | `MDBLIST_API_KEY` غير مضبوط | آخر مرحلة في سلسلة الوسيط معطّلة | ضبط المفتاح عبر `wrangler secret` عند توفره (تحسين تغطية فقط). |
| 3 | نشر يدوي خارج الـ workflow | احتمال انزلاق الأجزاء/`_headers` | الالتزام بالنشر عبر workflow فقط؛ `ratings/` متجاهَل في git لمنع الرفع اليدوي. |
| 4 | SPA fallback يعيد `200 text/html` بدل 404 لملف جزء غير موجود | يُخفي خطأ تسمية الجزء (في الظلام) | إرجاع 404 حقيقي عبر `_routes.json`/function لمسارات `/ratings/*` غير الموجودة. غير حاجز حالياً لأن العميل يلتقط الخطأ. |
| 5 | الأجزاء الأكبر (~526KB لبعضها) والمتوسط ~205KB | نقل بيانات/ذاكرة | مقبول: كاش HTTP (25MB + `max-age=3600`) + LRU ثلاثة أجزاء في الذاكرة. |
| 6 | `votes: 0` قد تصدر أيضاً من مسارات JSON-LD/OMDb في الوسيط عند فشل التحليل (`|| 0`) | كانت ستُخزَّن كصفر | مُعالج مركزياً في العميل عبر `knownVotes()` لكل المصادر. |

## 7. الملفات المتأثرة بهذا التحقق

- `core/data/src/main/kotlin/com/alfifi/tvtracker/core/data/repository/RatingsRepositoryImpl.kt`
- `core/data/src/test/kotlin/com/alfifi/tvtracker/core/data/repository/RatingsRepositoryImplTest.kt`
- `core/network/build.gradle.kts` (إضافة `testImplementation(project(":core:testing"))`)
- `core/network/src/test/kotlin/com/alfifi/tvtracker/core/network/model/RatingsVersionResponseTest.kt` (جديد)

> لم يُنشر أي تعديل على `tvt-web`؛ الخادم مكتمل ولا يحتاج تغييراً.

## 8. إغلاق المخاطر المتبقية (تنفيذ مباشر — 2026-10-15)

| # | الخطر | الحالة | ما نُفِّذ |
|---|-------|--------|-----------|
| 1 | تباعد Cinemeta عن الرسمي | ✅ مغلق | في `resolveOne`: الأجزاء وCinemeta يُطلبان **بالتوازي**، و**قيمة الجزء تفوز** (مصدر رسمي مطابق 100% ويحمل الأصوات) — بلا طلب إضافي. |
| 2 | `MDBLIST_API_KEY` غير مضبوط | ✅ مغلق | ضُبط سرّاً على مشروع Pages (production)، وأُزيل المفتاح المضمّن من `functions/api/[[path]].js`. |
| 3 | نشر يدوي بحزمة ناقصة | ✅ مغلق | `build.js` **ينظّف `dist`** قبل البناء (لا ملفات عائدة من نشر سابق)، سكربت `npm run deploy` (بناء + التحقق الصارم + نشر)، وحراسة ساعية `verify_ratings.yml` تتجاوز كاش الحافة وتفشل إن نقص أي جزء. |
| 4 | SPA fallback يعيد `200 text/html` | ✅ مغلق | `functions/ratings/[[path]].js`: أي مسار `/ratings/*` غير موجود يعيد **`404 application/json` + `cache-control: no-store`**، والأجزاء الحقيقية تُمرَّر مع ترويسات كاشها. |
| 5 | حجم الأجزاء (~205–526KB) | ✅ مقبول | كاش HTTP 25MB + LRU ثلاثة + `max-age=3600`. |
| 6 | `votes: 0` تُخزَّن كصفر | ✅ مغلق | `knownVotes()` مركزياً لكل المصادر. |
| + | نشر `package.json` للعموم | ✅ مغلق | استُثني من `build.js`. |
| + | `.gitignore` كان يستبعد `functions/ratings/` | ✅ مغلق | صار `/ratings/` للجذر فقط فأُتتبِّع الحاجز. |

**تحقق حي بعد النشر** (نشر Cloudflare `e73c73c5`، التزامات GitHub `e387e19`):

| الفحص | النتيجة |
|-------|---------|
| 100 جزء + `version.json` | `200 application/json` (101/101) |
| `/ratings/<مفقود>` | `404 application/json` + `cache-control: no-store` |
| `/api/imdb-rating?id=tt0111161` | `{"rating":9.3,…}` (Cinemeta) |
| `/api/mdblist` | يعمل الآن عبر السر (كان معطّلاً) |
| صفحات الموقع `/`, `/browse`, `/details`, `/list` | 200 |

**درس تشغيلي مهم:** كاش حافة Cloudflare **لا يعتبر سلسلة الاستعلام مفتاحاً** للأصول الثابتة، فمدخل قديم لمسار مفقود (`/ratings/zz.json` = HTML) بقي ساعة كاملة رغم `?cb=`. الطريقة الوحيدة للتجاوز: ترويسات `Cache-Control: no-cache` من العميل (وهو ما تفعله الحراسة الساعية).

**توصية أخيرة:** مفتاح MDBList القديم ما زال في تاريخ git العام — يُستحسن **تدويره** من حساب MDBList.

## 9. تدوير مفتاح MDBList وتحديث CI (2026-10-16)

- **تدوير المفتاح:** دُوِّر مفتاح MDBList وضُبط سرّاً على مشروع Pages (production) عبر `wrangler pages secret put`. المفتاح القديم أُزيل من الكود سابقاً، لكنه يبقى في تاريخ git ولذا التدوير ضروري.
- **تحقق:** `/api/mdblist?i=tt0111161` يعمل بالمفتاح الجديد، ولا يوجد أي تسريب (`apikey` غير موجود في أي استجابة).
- **تحديث CI:** `daily_update.yml` صار على `actions/checkout@v7` و`actions/setup-node@v7` مع **Node 22** (بدل v4/Node 20) — يستبق ترحيل `ubuntu-latest` إلى Ubuntu 26 في 19 أكتوبر 2026.
- **بوابة نشر حيّة جديدة:** خطوة «Verify live deployment» تتحقق بعد كل نشر من: وجود `updated` في `version.json`، و`200` للجزء 00، و**`404` لمسار مفقود** (أي أن حاجز `/ratings/*` لم يُسقطه النشر).
- **تشغيل تحقّقي:** `workflow_dispatch` (run `38861427480`) → **12/12 خطوة ناجحة**، ونُشرت بيانات اليوم: `titles = 1,721,477` (بزيادة 431 عنواناً عن أمس).
- **ملاحظة على المجدول:** GitHub يؤخّر مهمة `0 2 * * *` فعلياً إلى ~06:53–08:52 UTC (أرصدة العدّاد الحرّة)، فأقصى تقادم للبيانات ≈ 7 ساعات. سلوك منصّة لا خلل — والحراسة الساعية تكشف أي نشر معطوب خلال ساعة.


