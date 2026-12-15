# فتح روابط مشاركة الملف الشخصي في تطبيق Series Graph — تحقيق REA

> الحالة: تحقيق منتهٍ بالأدلة، **لا تغيير سلوك**. مكمّل لـ`SERIESGRAPH_SHARE_IMAGE.md`
> (الذي وثّق مشاركة **صورة العمل** native خطوة خطوة) ولتحقيق Trakt المماثل.
> هنا التركيز ضيّق: رابط/صورة **الملف الشخصي** صادرًا وواردًا.

## 1) الهدف المرصود

| البند | القيمة |
|---|---|
| الحزمة | `com.henri.seriesgraph` (Series Graph: TV Show Tracker) |
| الإصدار | 3.0.3 (versionCode 72) |
| الملف | XAPK من APKPure ‏94,018,107 بايت (SHA-256 `35112519…b9`)؛ `base.apk` ‏73,682,995 بايت (SHA-256 `27218626…42`). حزمة JS: `assets/index.android.bundle` بحجم 9,597,332 بايت — **مطابق الحجم** لتحقيق صورة العمل السابق |
| البنية | Expo / React Native؛ خمسة أصناف أصلية للتطبيق فقط، وباقي المنطق في حزمة Hermes ‏v99 |

## 2) ما شُغّل

REA 7.1.0 (`npx rea-agents@latest`) بنفس بيئة التحقيقات السابقة:

| الأمر | الدليل |
|---|---|
| `inspect-android-package` | ‏46,553 صنفًا، 1502 مورد، 155 مكوّنًا، `ev_6f87537b…`؛ `minSdk 29`، `targetSdk 36` (نُسخة قاعدة XAPK؛ التحقيق السابق على universal ذكر `minSdk 32` — اختلاف نُسخة مصدر لا إصدار) |
| `search-android-classes` (`expo.modules.sharing`) | ‏7 أصناف: `SharePayload` و`ResolvedSharePayload` و`SharingOptions` و`SharingPackage` و`SharingFileProvider`… (`ev_06564367…`) |
| `analyze-javascript-application` | فشل موثّق مجدّدًا: `unsupported_target` — «accepts only a directory or an .asar file»؛ محلّل REA لا يقرأ Hermes bytecode |
| تفكيك native السابق | جسم `shareAsync` الكامل موثّق في `SERIESGRAPH_SHARE_IMAGE.md` §4.3 (`ev_47445353…`): نية `ACTION_SEND` + `EXTRA_STREAM` فقط (لا `EXTRA_TEXT`)، منح صريح لكل مستقبِل، انتظار عودة المنتقي، حذف المؤقت بعد الإغلاق |

**طريقة JS دليلها:** سلاسل حزمة Hermes بلا فواصل (مخزّنة متجاورة)، فكل إزاحة بايت
أدناه موضع نص حرفي في `index.android.bundle` — نفس منهج §4.1 في تحقيق صورة العمل.

## 3) بنية التوجيه والملف الشخصي

فلاتر `MainActivity` (من ممانيفست REA):

1. مخططات `seriesgraph` و`exp+series-graph-app` (تطوير Expo).
2. **App Links موثّقة** (`autoVerify=true`, ‏`data-generated="true"` من expo-linking):
   ‏`https://seriesgraph.com` مع `pathPrefix` عديدة منها **`/u/` و`/user/`**
   (إلى جانب `/show/`، `/chart/`، `/lists/`، `/stats/`، `/settings/`…). أي رابط
   ملف شخصي ويب على النطاق مضمّن في منظومة الروابط المولّدة.

مسارات Expo Router في الحزمة تكشف شاشتين للملف:

| المسار | الإزاحة | الدلالة |
|---|---|---|
| `/(tabs)/(home,browse,watchlist,notifications)/u/[username].tsx` | ~1977621 | ملف عام باسم المستخدم `/u/<username>` |
| `/(tabs)/…/user/[userId]/advanced-stats.tsx` | ~1977621 (نفس الجوار) | إحصاءات متقدمة بمعرّف مستخدم `/user/<userId>/…` |

## 4) مشاركة الملف الشخصي صادرًا

### 4.1 رموز ونصوص المشاركة في الحزمة

| النص | الإزاحة | الدلالة |
|---|---|---|
| `anon_0_shareProfile` | 1969198 | دالة مشاركة ملف في طبقة JS، مجاورة حرفيًا لـ`anon_0_shareEpisode` و`anon_0_shareAsync` — أي مشاركة الملف من عائلة مشاركة «الأصول» نفسها |
| `anon_2_captureShareImage` | 1971530 | التقاط صورة المشاركة (واجهة `react-native-view-shot`) |
| `Share profile` (إلى جانب `Share image`/`Share result`/`Share stats`/`Share tier list`) | 2155139 | تسميات أسطح مشاركة فعلية في الواجهة المترجمة |
| `Your profile lives at seriesgraph.com/u/` | 1373064 | قالب نصي حرفي: عنوانك العام على الويب — يُستكمل باسم المستخدم في الكود |
| `https://seriesgraph.com/u/community-ratings` | 1370926 | ثابت مسار مجتمع التقييمات تحت نفس البادئة |
| `anon_0_copyLink` | 1954661 | وظيفة نسخ رابط عامة في طبقة المشاركة |
| `dialogTitle` | 2051464 | خيار `expo-sharing` (`SharingOptions`) يصل فعليًا في الحزمة |

### 4.2 المسار الأصلي المؤكد (من تحقيق صورة العمل)

حين يُشارك ‏`captureShareImage` لقطةَ مكوّن الملف/الإحصاءات، تنفّذ الطبقة الأصلية
`expo-sharing.shareAsync` ما وثّقه التحقيق السابق سطرًا سطرًا: تحقق `file://`،
‏`FileProvider` بسلطة `<package>.SharingFileProvider`، نوع MIME من الخيارات ثم
`guessContentTypeFromName`، نية `ACTION_SEND` بـ`EXTRA_STREAM` فقط (**لا
`EXTRA_TEXT` إطلاقًا في مسار الصورة**)، منتقي بـ`dialogTitle`، منح قراءة صريح
لكل نشاط محلول فوق علم النية، `startActivityForResult(8524)` ثم حذف الملف المؤقت
بـ`releaseCapture` المشروط بمجلد الكاش.

**الاستنتاج المضبوط ضمن حدود الدليل:** مشاركة الملف الشخصي في Series Graph تعمل
بآليتين متوازيتين بلا بروتوكول رابط موحّد: (1) **صورة** للملف/الإحصاءات عبر
`captureShareImage` + `shareAsync` (مؤكدة البنية native، ومجاورة الرموز ترجّح
استعمالها في `shareProfile`)؛ (2) **نص رابط** `seriesgraph.com/u/<username>`
(قالب «Your profile lives at…») يُنسخ/يُشارك نصيًا — قالب النص ثابت، لكن أيّ
زرّين تحديدًا (نسخ/منتقي) يربطان به غير مثبت من سلاسل مجرّدة عن سياق تنفيذها.
ما هو **غير موجود**: ذيل إسناد/رمز على الرابط، ولا مشاركة نص+صورة معًا في نية
واحدة (مسار الصورة بلا `EXTRA_TEXT` صراحة).

### 4.3 واردًا

رابط `seriesgraph.com/u/<username>` أو `/user/<id>/…` موثّق في فلتر App Links
المولّد؛ يفتح `MainActivity` (‏`singleTask`) ثم expo-linking يوجّه إلى مسار
Expo Router المقابل (`u/[username]`) داخل الحزمة. أي أن الملف الشخصي الوارد
**يُفتح داخل التطبيق** كشاشة أصلية، بخلاف Trakt الذي لا يملك وجهة ملف واردة
أصلًا، وبخلاف Simkl الذي لا يوثّق نطاقه أصلًا.

## 5) أين يقف هذا المشروع الآن

| وجه المقارنة | Series Graph | هذا المشروع |
|---|---|---|
| رابط الملف الوارد | `seriesgraph.com/u/<username>` يفتح التطبيق (App Links مولّدة) إلى شاشة JS أصلية | روابطنا تفتح شاشات أصلية أيضًا (لقطة أو سحابة حيّة للقراءة) |
| مشاركة الملف | صورة ملتقطة من الشاشة (ViewShot) + منتقي بلا نص مرافق؛ ونص رابط `/u/` بقالب ثابت | بطاقة Compose مرسومة بحجم التصدير بصورة + نص الرابط معًا في نية واحدة، وQR ونسخ أيضًا |
| عنوان الرابط | `/u/<username>` قصير وقابل للقراءة | سحابة: `/?cloudProfile=<name>&token=<uuid>`؛ لقطة: `/profile?data=<base64>` طويل |
| رمز/إسناد | لا رمز على الرابط ولا ذيل | رابط السحابة يحمل رمز وصول قابلًا للإبطال/التدوير |
| التنظيف والمنح | حذف المؤقت بعد عودة المنتقي + منح صريح لكل مستقبِل (منفّذ عندنا أصلًا بفضل تحقيق مشابه) | نفس البنود مطبّقة في `ShareImageWriter` منذ تحقيق صورة العمل السابق |

## 6) حدود التحقيق

- JS لم يُفكّك: Hermes v99، و`analyze-javascript-application` ردّ `unsupported_target`
  مجدّدًا في REA 7.1.0 (ملف مفرد لا يقبله؛ يحصر القبول بمجلد أو `.asar`). قيم خيارات
  `captureShareImage` الفعلية في مسار الملف (صيغة/جودة/أبعاد) غير مسترجعة.
- ربط `shareProfile` بمسار الصورة تحديدًا استنتاج من تجاور الرموز وتسميات الواجهة،
  لا من استدعاء مفكّك؛ ووظيفة قالب «Your profile lives at…» (نص نسخ؟ مشاركة؟ إعدادات؟)
  غير مثبتة السياق.
- نُسختا مصدر مختلفتان لنفس الإصدار: قاعدة XAPK هذه (`minSdk 29`) مقابل universal
  التحقيق السابق (`minSdk 32`)؛ حزمة JS مطابقة الحجم ومرجّح أنها مطابقة المحتوى.
- الأدلة الخام في `/tmp/comp-profile-rea/seriesgraph/` وقد تُفقد بمسح `/tmp`؛
  والتحقيق الأصلي لمشاركة الصورة محفوظ في `SERIESGRAPH_SHARE_IMAGE.md`.
