# مشاركة صورة العمل في تطبيق Series Graph — تحقيق REA

> الحالة: تحقيق منتهٍ بالأدلة؛ **نُفّذت** فروقه الثلاثة الأولى في هذا المشروع لاحقًا
> (منح صريح لكل مستقبِل + انتظار عودة منتقي النظام + حذف المؤقت بعد الإغلاق)،
> مع نقطة تراجع محلية: فرع `backup/pre-share-seriesgraph` عند `e64286d1`
> (قبل تغيير المشاركة؛ التراجع = استعادة الملفات منه، انظر قسم 5). الغرض الأصلي:
> تثبيت منطق «المشاركة بصورة العمل» (التقاط بطاقة/مخطط العمل صورةً ثم إرسالها)
> في تطبيق Series Graph، ومقارنته بمنطق هذا المشروع
> (`core/ui/.../share/ShareImageWriter.kt` + `MediaShareDialog`/`MediaShareChart`).

## 1) الهدف المرصود

| البند | القيمة |
|---|---|
| الحزمة | `com.henri.seriesgraph` (Series Graph: TV Show Tracker) |
| الإصدار | 3.0.3 (versionCode 72) |
| الحجم | 73,465,907 بايت، SHA-256 `6096a05f0714244133349fd1125d6080d0824401fa03649a0a15c6caaa575a7b` |
| المصدر | APKPure (universal APK)، محفوظ في `/tmp/competitors/com.henri.seriesgraph/base.apk` |
| SDK | minSdk 32، targetSdk 36 |
| البنية | تطبيق Expo / React Native: `assets/app.config` فيه `"slug":"series-graph-app"` و`scheme":"seriesgraph"`، وحزمة JS واحدة `assets/index.android.bundle` (9,597,332 بايت، Hermes bytecode v99) |

## 2) ما شُغّل

REA 7.0.0 (`rea-agents` عبر npx) على الـAPK نفسه، بلا تنفيذ له:

| الأمر | الدليل |
|---|---|
| `inspect-artifact` | `ev_69d4064e…` (inventory كامل: 4337 إدخال ZIP) |
| `inspect-android-package` | `ev_de1511e3…` (JADX: 46,553 صنفًا، 155 مكوّن manifest) |
| `decode-android-resources` | `ev_16e7ba5f…` (apktool 2.11.1، manifest + 402 سلسلة) |
| `search-android-classes` (`Sharing`/`Share`/`ViewShot`/`com.henri.seriesgraph`) | أصناف الطرفين الأصليين أدناه |
| `inspect-android-class` / `inspect-android-method` | نصوص Java/Smali المفككة بأسماء REA evidence_ids في `/tmp/seriesgraph-rea/*.json` |
| `trace-android-references` على `SharePayload`/`ResolvedSharePayload`/`SharingOptions` | كشف الأصناف المشوّشة `oq9`/`mq9`/`nq9` المنفّذة فعليًا |
| `analyze-javascript-application` على الحزمة المستخرجة | فشل موثّق: `unsupported_target` — «no JavaScript, HTML, package.json, source map, or nested ASAR inputs»؛ محلّل REA للـJS لا يقرأ Hermes bytecode |

البيئة: `REA_APKTOOL_COMMAND=/tmp/rea-tools/apktool` (apktool 2.11.1)،
`REA_JADX_MCP_JAR=/tmp/rea-tools/jadx-headless-mcp-0.8.0-all.jar`
(SHA-256 مطابق لما يطلبه REA في `doctor`: `4b9a01c2…372`). حزم الأدلة في `/tmp/seriesgraph-rea/`
(ملفات `package.json`/`resources.json`/`class-*.json`/`method-*.json`/`refs-*.json`).

> **تنبيه تشغيلي:** دالة الغلاف `rea` في `~/.bashrc.d/rea.sh` تشير إلى
> `~/tools/ghidra_12.1.4_PUBLIC` و`command rea`، وكلاهما غير موجود حاليًا على الجهاز
> (`~/tools` و`/tmp/rea-tools` القديمة ممسوحتان)؛ أعيد تثبيت apktool/JADX في `/tmp/rea-tools`
> لهذا التحقيق. Ghidra غير لازم لهذا الهدف (لا كود أصلي native في مسار المشاركة).

## 3) بنية التطبيق: قشرة أصلية رقيقة فوق JS

أصناف التطبيق نفسه في الحزمة خمسة فقط (نتيجة `search-android-classes "com.henri.seriesgraph"`، coverage complete):

`MainActivity`، `MainApplication`، `R`، `widget.NowWatching`، `widget.Stats`.

كل منطق الواجهة والمشاركة في حزمة Hermes. لذلك ينقسم مسار «مشاركة صورة العمل» إلى طبقتين:

1. **JS (واجهة التطبيق):** تلتقط مكوّنًا مرئيًا (بطاقة عمل/مخطط) صورةً عبر `react-native-view-shot`،
   ثم ترسل الملف عبر `expo-sharing`.
2. **أصلي (native):** مكوّنان مكتبيان فقط يؤديان العمل فعليًا، وكلاهما مفتوح المصدر أصلًا:
   `fr.greweb.reactnativeviewshot.RNViewShotModule` (الالتقاط) و`expo.modules.sharing.*` (الإرسال).

## 4) مسار المشاركة بصورة العمل — الخطوة خطوة

### 4.1 جانب JS (من تخزين سلاسل الحزمة المشحونة)

أسماء الدوال ونصوص الواجهة موجودة حرفيًا في حزمة Hermes (إزاحات بايت في `index.android.bundle`):

| النص | الإزاحة | ماذا يعني |
|---|---|---|
| `anon_2_captureShareImage` | 1971523 | دالة التطبيق لالتقاط صورة المشاركة |
| `anon_0_shareAsync` | 1969075 | غلاف `expo-sharing.shareAsync` |
| `anon_0_shareEpisode` | 1969146 | مشاركة حلقة |
| `anon_0_shareProfile` | 1969191 | مشاركة ملف شخصي |
| `act-native-view-shot: RNViewShot is undefined…` | 1961425 | رسالة خطأ مكتبة الالتقاط |
| `Share image` (2155115) / `Share profile` (2155139) / `Share result` (2155170) / `Share stats` (2155213) / `Share tier list` (2155250) | كما في الأقواس | تسميات أسطح مشاركة فعلية في الواجهة |
| `fileName` / `snapshotContentContainer` / `handleGLSurfaceViewOnAndroid` / `dialogTitle` | 2145030 / 1393841 / 1953333 / 2051464 | مفاتيح خيارات المكتابتين تصل فعليًا في الحزمة |

(إزاحة كل نص هي موضع بايتي في الملف؛ السلاسل مخزّنة متجاورة بلا فواصل، لذا تُقرأ كنصوص
متصلة — المطابقة حرفية رغم ذلك.)

### 4.2 الالتقاط الأصلي: `RNViewShotModule.captureRef` (`ev_745cfa15…`)

توقيعها من REA: `captureRef(java.lang.Double, ReadableMap, Promise)`. خيارات `ReadableMap` المقروءة:

| المفتاح | الاستخدام |
|---|---|
| `format` | `jpg`→0، `webp`/`webm`→2، `raw`→-1، وغير ذلك (و`png`)→1؛ مصفوفة الضغط `uub.a = [JPEG, PNG, WEBP]` (`ev_8d993b2c…`) |
| `quality` | `double` تُضرب في 100 عند `Bitmap.compress` |
| `width` / `height` | اختياريان؛ التصغير يحدث فقط إن وُجدا معًا واختلفا عن حجم الـBitmap |
| `result` | `"tmpfile"` ينشئ ملفًا؛ `"base64"`/`"zip-base64"`→`wub.a`؛ `"data-uri"`→`wub.b`؛ `tmpfile`+`raw`→`wub.c` (`n6.b`، `ev_2a1ffbfc…`) |
| `snapshotContentContainer` | `boolean` |
| `handleGLSurfaceViewOnAndroid` | `boolean`؛ يفعّل مسار `SurfaceView` خاصًا في الرسم |
| (ثابت مشوّش `V5.c.b`) | بادئة اسم الملف المؤقت البديلة — يقابل `fileName` في مصدر المكتبة؛ ثابت مشوّش بالاسم لكن موضعه في الكود المفكك مؤكد |

الملف المؤقت (`createTempFile`، `ev_bbde6c92…`):

- المجلد: `externalCacheDir` إن توفرت فيه مساحة **أكبر** من `cacheDir`، وإلا `cacheDir`؛
  وإن غابا معًا يُرجع `null`.
- الاسم: `File.createTempFile(بادئة, "."+format, dir)` والبادئة الافتراضية
  `TEMP_FILE_PREFIX = "ReactNative-snapshot-image"` (قيمة ثابت DEX مؤكدة من REA).

الرسم نفسه (`wub.g`، `ev_a2130766…` + `wub.i`، `ev_e7f855a1…` + `n6.run` case 25، `ev_948a81e7…`):

- يُحلّ الـView برقم `reactTag` (و`-1` يعني نافذة النشاط — وهو مسار `captureScreen` كله:
  `captureScreen(map,promise) = captureRef(-1, map, promise)`، `ev_ecbe7f29…`).
- يُرسم الـView على `Canvas` بـ`Paint` (anti-alias + filterBitmap + dither)،
  مع معالجة خاصة لـ`TextureView` (نسخ `getBitmap` عند الرؤية فقط) و`SurfaceView`
  (عند تفعيل `handleGLSurfaceViewOnAndroid`).
- تصغير اختياري `Bitmap.createScaledBitmap(...)`.
- ضغط: `bitmap.compress(uub.a[format], quality*100, out)`، و`raw` (-1) ينسخ البكسلات خامًا
  (`copyPixelsToBuffer`) بدل الضغط.
- الناتج لـ`tmpfile`: `FileOutputStream` على الملف المؤقت ثم
  `promise.resolve(Uri.fromFile(file).toString())` — أي `file://…` يذهب إلى JS.
- فشل: `promise.reject("E_UNABLE_TO_SNAPSHOT", "Failed to snapshot view tag …")` وحذف الملف المؤقت.

التنظيف (`releaseCapture`، `ev_ca1c93fc…`): يحذف الملف **فقط** إن كان أبوه
`getExternalCacheDir()` أو `getCacheDir()` بالضبط — لا يحذف أي مسار آخر أبدًا.

### 4.3 الإرسال الأصلي: `expo-sharing` (`ExpoSharing`) — `oq9`/`mq9`

`SharingPackage.f` (`ev_630cbc8f…`) يسجّل مستمع دورة حياة فقط (`qq9`، معالج **وارد**)،
أما المنفّذ الصادر فهو `oq9` (الاسم المشوّش لوحدة `ExpoSharing`؛ عُثر عليه بـ
`trace-android-references` على `SharePayload`: `ev_8c5bb078…`). تعريف الوحدة (`oq9.a`، `ev_6d432b4d…`):

- `AsyncFunction shareAsync(String,String→SharingOptions)` — `SharingOptions{mimeType, dialogTitle, UTI}`
- `SyncFunction getSharedPayloads`، `AsyncFunction getResolvedSharedPayloadsAsync`، `clearSharedPayloads`
  (هذه الثلاثة لمعالجة المشاركات **الواردة**، خارج نطاق هذا التحقيق)

جسم `shareAsync` (`mq9.invoke` الحالة 0، `ev_47445353…`):

1. `oq9.d(url)` (`ev_3daede86…`) يفرض: المخطط `file` حصرًا
   («Only local file URLs are supported…»)، ومسار غير فارغ، وقراءة مسموحة
   (`FilePermissionService`).
2. الـURI العام: `FileProvider.getUriForFile(ctx, packageName + ".SharingFileProvider", file)`
   (الصنف `expo.modules.sharing.SharingFileProvider` نفسه فارغ إلا المنشئ — المرجع بالسلسلة).
3. نوع MIME بالتسلسل: `options.mimeType` ← `URLConnection.guessContentTypeFromName(fileName)` ← `"*/*"`.
4. النية: `ACTION_SEND` + `EXTRA_STREAM=uri` + `setTypeAndNormalize(mime)` + `addFlags(1)`
   (`FLAG_GRANT_READ_URI_PERMISSION`). **لا يوجد `EXTRA_TEXT`** في مسار الصورة.
5. `Intent.createChooser(intent, dialogTitle)` (العنوان من الخيارات، اختياري).
6. **منح صريح لكل مستقبِل**: `queryIntentActivities(chooser, 65536)` ثم
   `grantUriPermission(pkg, uri, 1)` لكل نشاط محلول — فوق علم النية نفسه.
7. الإطلاق: `startActivityForResult(chooser, 8524)` مع حفظ الـPromise؛
   وعند عودة النتيجة (أي نتيجة) يُحسم الـPromise بـ`null` ويُمسح
   (`mq9.invoke` الحالة الافتراضية). الخطأ يُغلّف بـ
   `gf5("Failed to share the file: …")`.
8. بعد رجوع الـPromise يستطيع JS استدعاء `releaseCapture(uri)` (القسم 4.2) لحذف المؤقت —
   وهكذا تُغلق الحلقة.

مسارات المزوّد (`res/xml/sharing_provider_paths.xml`، من فك apktool لأداة REA نفسها):

```xml
<paths>
    <external-path name="expo_external_files" path="." />
    <files-path name="expo_files" path="." />
    <cache-path name="cached_expo_files" path="." />
</paths>
```

والمزوّد في المانيفست: `authorities="com.henri.seriesgraph.SharingFileProvider"`،
`exported=false`، `grantUriPermissions=true` (من `ev_de1511e3…`).

## 5) أين يقف هذا المشروع الآن

منطقنا (`core/ui/.../share/ShareImageWriter.kt`، `MediaShareDialog.captureBitmap/shareBitmap`):

- الالتقاط: `GraphicsLayer.toImageBitmap()` لمكوّن Compose مرسوم أصلًا **بحجم التصدير**
  (`requiredSize` عند 360dp وما فوق للمخطط)، بعد انتظار إطارين وبعد نزول البوستر (Coil settled) —
  لا تصغير لاحق ولا رسم Canvas يدوي.
- الترميز: PNG دائمًا، `quality=100`، على `Dispatchers.IO`، في `cacheDir/share/<nanoTime>-<safeName>`،
  ثم `FileProvider.getUriForFile` بسلطة `${applicationId}.fileprovider`.
- المزوّد: `app/src/main/res/xml/file_paths.xml` فيه `<cache-path name="share" path="share/"/>` فقط.
- النية: `ACTION_SEND`، نوع `image/png`، `EXTRA_STREAM`، **`EXTRA_TEXT` اختياريًا** (نص التوصية)،
  `FLAG_GRANT_READ_URI_PERMISSION`، `createChooser(intent, null)` — إطلاق ناري بلا انتظار نتيجة.
- مخارج إضافية لا مقابل لها عند Series Graph: حفظ في المعرض (MediaStore، `IS_PENDING` على API29+)،
  مشاركة نصية صرفة، نسخ للحافظة.
- التنظيف: **لا يوجد** — ملفات `cache/share` تبقى بلا حذف (اسم فريد لكل كتابة).

| وجه المقارنة | Series Graph | هذا المشروع |
|---|---|---|
| مصدر الصورة | رسم View هرمي إلى Bitmap (Canvas) | GraphicsLayer بحجم التصدير |
| الصيغ | jpg/png/webp/raw بخيار `format`+`quality` | PNG ثابت |
| مكان المؤقت | `externalCacheDir` (الأكبر مساحة) ثم `cacheDir` | نُفّذ: الاختيار نفسه (`pickShareDirectory`) تحت `share/` في الكاشين |
| نطاق FileProvider | `external-path .` + `files-path .` + `cache-path .` | `cache-path share/` + `external-cache-path share/` (المجلد الفرعي فقط) |
| نص مرافق | لا (`EXTRA_TEXT` غائب) | نعم، اختياري |
| عنوان المنتقي | `dialogTitle` من الخيارات | نُفّذ: `dialogTitle` مُمرّر من المستدعيين (`details_share_title`/`share_title`) |
| منح القراءة | علم النية **+** `grantUriPermission` صريح لكل محلول | علم النية فقط |
| انتظار عودة المنتقي | `startActivityForResult(8524)` ثم الحسم | لا انتظار |
| حذف المؤقت | `releaseCapture` بعد الإغلاق، مشروط بالأب | لا حذف |

### ما يستحق النظر — نُفّذ البنود 1–3 ثم عنوان المنتقي واختيار مجلد المؤقت وحذف فشل الترميز، وبقي 4 (اتساع المزوّد) كما هو عمدًا

التنفيذ في `ShareImageWriter.shareImage` (توقيع جديد: `suspend` يعيد `Boolean`،
ويستقبل `WrittenShareImage` الحاملة للملف المؤقت بجانب الـURI)؛ المستدعيان الوحيدان
(`MediaShareDialog`، `ShareProfileDialog`) حُوّلا إليه. التراجع الموثّق:
`git restore --source=backup/pre-share-seriesgraph -- core/ui feature/details feature/profile gradle/libs.versions.toml`
ثم حذف اختبار `ShareTempFileTest` الجديد، أو إلغاء الفرع كله.

تتمة لاحقة (نفس الأسلوب، نقطة تراجع `backup/pre-share-details-seriesgraph` عند `8a635100`):
اختيار مجلد المؤقت بقاعدة `createTempFile` نفسها (externalCache الأكبر مساحة)،
حارس حذف يقبل أيًا من مجلدي الكاش (كـ`releaseCapture`)، حذف الملف الجزئي عند فشل
الترميز/المزوّد، وتمرير `dialogTitle` وعنوان منتقي النظام من المستدعيين، واستعمال
`setTypeAndNormalize("image/png")` في بناء النية.

1. **المنح الصريح لكل مستقبِل** هو الفرق الأقوى عمليًا: Series Graph على targetSdk 36
   ما زال يمنح يدويًا فوق العلم، وهو نمط منتشر مع منتقيات OEM (وMIUI مذكور في قواعد
   المشروع كقيد حقيقي). علم `FLAG_GRANT_READ_URI_PERMISSION` وحده يكفي عادة، لكن المنح
   الصريح يغلق حالات لا يصل فيها العلم إلى الهدف المختار.
2. **حذف المؤقت بعد عودة المنتقي** (`releaseCapture` المشروط بالأب) يقابل غياب أي تنظيف
   عندنا؛ ملفات PNG صغيرة لكنها تتراكم بلا حد في `cacheDir/share`.
3. **انتظار نتيجة المنتقي** (`startActivityForResult`) هو ما يجعل (2) ممكنًا بتوقيت صحيح؛
   عندنا الإطلاق الناري لا يعرف متى انتهت المشاركة.
4. نطاق المزوّد عند Series Graph أوسع بكثير (الجذر كاملًا في ثلاث مناطق) لأنه يشارك ملفات
   من أي مكان بمخطط `file://`؛ عندنا النطاق أضيق وأسلم، ولا حاجة لتوسيعه ما دامت الكتابة
   محصورة في `share/`.

المطابقة «ميزة بميزة» غير مطلوبة هنا: اختلافاتنا (EXTRA_TEXT، الحفظ للمعرض، PNG الثابت،
النطاق الضيق) مقصودة ومختلفة لمنتج مختلف البنية (Compose أصلي لا RN).

## 6) حدود التحقيق

- **JS لم يُفكّك**: حزمة Hermes v99؛ `analyze-javascript-application` ردّ `unsupported_target`
  (انظر القسم 2). قيم الخيارات التي يمررها `captureShareImage` فعليًا (format/quality/width)
  غير مسترجعة؛ المؤكد هو واجهة المكتبتين وسلوكهما الأصلي.
- أسماء الدوال والتسميات في القسم 4.1 من تخزين سلاسل الملف المشحون (مواضع بايت مذكورة)،
  لا من تفكيك دلالي؛ بعضها قد يعود لكود المكتبات المجمّعة لا لنداءات التطبيق نفسه.
- التحليل ثابت فقط: لم يُشغَّل التطبيق، وتوقيعات APK لم تُتحقق (قيد REA المعلن في الأدلة).
- الأصناف المشوّشة (`oq9`/`mq9`/`nq9`/`wub`/`n6`/`v58`) رُبطت بأدوارها عبر مراجع REA
  ونصوص الأساليب المفككة، لا عبر أسماء؛ `v58.l` (محلّل الحمولة الواردة) ذُكر للاكتمال فقط.
- الأدلة خام في `/tmp/seriesgraph-rea/` وقد تُفقد بمسح `/tmp`؛ الـAPK نفسه في
  `/tmp/competitors/com.henri.seriesgraph/base.apk` قابل لإعادة التوليد من نفس أوامر القسم 2.
