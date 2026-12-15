# فتح روابط مشاركة الملف الشخصي في تطبيق TV Time — تحقيق REA

> الحالة: تحقيق منتهٍ بالأدلة المتاحة ساكنًا، **لا تغيير سلوك**. مكمّل لـ
> `TRAKT_PROFILE_SHARE_LINKS.md`. الغرض: تثبيت كيف ينشئ TV Time رابط مشاركة الملف
> الشخصي ويفتحه ويستهلكه، ثم مقارنته بنا. منطق الواجهة في Dart (Flutter AOT)، فالدليل
> هنا أرقّ من Trakt الأصلي وأكثره على مستوى السلاسل والرموز والمانيفست، لا تفكيك دوال.

## 1) الهدف المرصود

| البند | القيمة |
|---|---|
| الحزمة | `com.tozelabs.tvshowtime` (TV Time) |
| الإصدار | `10.11.0+2026052201` (versionCode 2026052201) |
| الملف | XAPK من APKPure ‏73,341,880 بايت (SHA-256 `f643f4c8…a2`)؛ `base.apk` ‏25,983,483 بايت (SHA-256 `de846546…1f` — مطابق لأثر REA سابق في ذاكرة الجهاز لهذا الإصدار نفسه) + تقسيم `config.arm64_v8a.apk` فيه مكتبتا Flutter |
| SDK | من REA: `minSdk 24`، `targetSdk 35` |

## 2) ما شُغّل

REA 7.1.0 (`npx rea-agents@latest`) بنفس بيئة تحقيق Trakt (`jadx-headless-mcp 0.8.0`
بـSHA-256 المتحقق منه، `apktool 2.11.1`، متغيرات بيئة لكل نداء):

| الأمر | الدليل |
|---|---|
| `inspect-artifact` | ‏7091 إدخال ZIP |
| `inspect-android-package` | ‏11,476 صنفًا، 2539 موردًا، 72 مكوّنًا، `ev_2a64695d…` |
| `identify-flutter-build` (على `config.arm64_v8a.apk`) | `flutter_detected: true`، Dart ‏`3.9.2`، لقطة `97ff04a7…`، ‏`ev_ea6e233a…` |
| `inspect-dart-aot` | بنية اللقطة موثّقة (`ev_00921447…`)، لكن تجميعات السلاسل أعادت **صفرًا** لمرشحي `tvtime.com` و`https://` (‏`ev_00921447…`، `ev_1d8a900c…`) رغم 53,190 مسارًا مطبوعًا — حدّ في استخراج تجميعات هذه البنية تحديدًا |
| `decode-android-resources` | ‏`ev_90be1e41…`؛ سلاسل الموارد العامة فقط (`action_share`، `fallback_menu_item_share_link`) |
| `search-android-classes` (`social_share`/`SocialShare`/`app_links`/`url_launcher`) | كلها فارغة: حزم إضافات Flutter مشوّشة (`g0.g` ونحوه) |
| `inspect-android-class` (`MainActivity`) | ‏`ev_9ec062b4…` — قشرة `FlutterActivity` |

**طريقة العثور على سلاسل Dart:** مسح مسارات مطبوعة داخل `libapp.so` المستخرج من
تقسيم arm64 (‏18,416,560 بايت) — نفس أسلوب إزاحات Hermes في تحقيق Series Graph.
الإزاحات أدناه موضع بايتي في الملف نفسه؛ هي أدلة وجود سلاسل ورموز، لا تفكيك لمنطقها.

## 3) بنية التطبيق: Flutter كامل

`MainActivity` قشرة Flutter (`io.flutter.embedding.engine.a` في توقيعه)، ومنطق الواجهة
والمشاركة والتنقّل كله Dart مجمّع AOT في `lib/arm64-v8a/libapp.so` داخل تقسيم
`config.arm64_v8a`. لا كود مشاركة Java/Kotlin يمكن تفكيكه بأدوات REA الأندرويدية؛
والإضافات الأصلية (مشاركة، روابط، متصفح داخلي) مشوّشة الأسماء أيضًا.

## 4) مسار مشاركة الملف الشخصي

### 4.1 فلاتر المانيفست على `MainActivity`

1. **App Links موثّقة بلا قيود مسار**: ‏`https://tvtime.onelink.me` (نطاق OneLink)،
   و`http`+`https` على `tvtime.com` و`*.tvtime.com` — **المجال كله** بلا `pathPrefix`.
2. مخطط مخصص `tvst://` بأي مضيف (`host="*"`).
3. ‏`flutter_deeplinking_enabled=false` — التعامل مع الروابط ليس تلقائيًا من محرّك
   Flutter بل من إضافات/كود Dart نفسه.
4. مزوّد ملفات بسلطة مزدوجة تشمل `….com.shekarmudaliyar.social_share` — إضافة
   المشاركة الاجتماعية (ملفات) مسجّلة في المانيفست.

### 4.2 البنية الداخلية للمشاركة (من رموز Dart وملفات الحزمة)

ملفات الحزمة `package:tvtime_flutter/…` تكشف نظام مشاركة موحّدًا لا زرًّا منعزلًا:

| الملف/الرمز | ما يدل عليه |
|---|---|
| `services/share_service.dart`، `repositories/share_repository.dart`، `components/sharing/share_cubit.dart`، `components/sharing/app_share.dart`، `helpers/share_helper.dart` | طبقة مشاركة مركزية (Cubit + Repository + Service) لكل أنواع الأصول |
| `models/share_asset_model.dart`، رمزا `share_url`/`shareUrl` و`short_url` | نموذج «أصل قابل للمشاركة» يحمل رابطًا كاملًا ورابطًا مختصرًا |
| `_getShareRoute@2166394779`، `_fetchShortUrl@2166394779`، `fetchShortUrl`، `_toShareAssetWithShortUrls@2166394779` | بناء مسار الأصل ثم **جلب رابط مختصر** له عبر الخادم |
| `_handleShortLink@2100416219`، `_idForShortLink@2100416219`، `isShortLink` | استهلاك وارد للروابط المختصرة وفكّ معرّفها |
| `SharePlus` | منفذ المشاركة النصية/المنظومة عبر إضافة `share_plus` |
| `sections/user/…` (‏`user_profile_cubit.dart`، `profile_header_section.dart`، `private_profile.dart`…) و`sections/main/profile/profile_page.dart` | شاشات مستخدمين آخرين وملفي الخاص؛ ومسار داخلي `/profile/:id` في رموز التوجيه |

### 4.3 نقاط النهاية والروابط الثابتة في اللقطة

| السلسلة | الإزاحة | الدلالة |
|---|---|---|
| `https://sharing.tvtime.com/v1/sharing` | 627239 | خدمة المشاركة (إنشاء روابط/أصول مشاركة) |
| `https://www.tvtime.com/r/` و`https://www.tvtime.com/r/create` و`/r/` | 1459091 / 1488882 / 1595972 | بادئة الروابط المختصرة المُنشأة (خدمة اختصار على نطاق الموقع) |
| `https://app.tvtime.com` | 638288 | قاعدة روابط عميقة بديلة |
| `/users/` | 1563929 | مقطع مسار مستخدمين — مرشح بناء رابط الملف الخارجي (قطعة بناء، لا رابط كامل مثبت) |
| `tvtime.onelink.me`، `package:appsflyer_sdk/src/udl/deeplink.dart` | 1107857 | روابط OneLink عبر AppsFlyer (UDL) للروابط المؤجلة/المُسنَدة |
| `package:app_links/…`، `_handleDeepLink@818169768`، `_PathDeepLink@818169768` | — | استقبال الروابط الواردة في Dart وتوجيهها بالمسار |
| `referredBy` | 1523131 | حقل إحالة في نموذج مستخدم/دعوة (إسناد دعوات) |

### 4.4 الاستنتاج المحدود (معلَّم كاستنتاج لا كتفكيك)

- **صادرًا:** زر مشاركة أصل (ملف/قائمة/حلقة) يجمع `ShareAsset` (مسار `/users/…`
  بحسب القطع الموجودة) عبر `ShareService/ShareRepository`، ثم يجلب رابطًا مختصرًا
  (`www.tvtime.com/r/…` عبر `/r/create` أو خدمة `sharing`)، ويُسلّم النص/الصورة إلى
  منتقي النظام عبر `SharePlus`/إضافة `social_share`. أي رابط مختصر قصير قابل
  للإسناد عبر OneLink (`referredBy`/AppsFlyer) — على نمط ذيل `share=` عند Trakt
  لكن باختصار فعلي.
- **واردًا:** المجال كله موثّق، فأي رابط `tvtime.com/…` (بما فيه ملفات المستخدمين)
  يفتح التطبيق، ثم يقرّر Dart (`app_links` + `_handleDeepLink` + `_handleShortLink`)
  الوجهة؛ والروابط المختصرة `/r/<id>` تُفكّ داخليًا. هذا عكس Trakt تمامًا: الملف
  الشخصي عند TV Time **قابل للفتح داخل التطبيق** برابط ويب عادي.
- **خارجيًا:** فتح الروابط الخارجية يتم بإضافتي `url_launcher`/متصفح داخلي
  (`flutter_inappwebview` في المانيفست) من Dart؛ لا اعتراض خاص بصفحات ملف
  (كاعتراض Trakt لـ`mir/year`) ظهر في السلاسل.

## 5) أين يقف هذا المشروع الآن

| وجه المقارنة | TV Time | هذا المشروع |
|---|---|---|
| رابط الملف الوارد | أي رابط على `tvtime.com`/`*.tvtime.com` يفتح التطبيق (بلا قيود مسار) ثم يوجّهه Dart بالمسار، شاملًا الملفات والروابط المختصرة `/r/` | روابط موثّقة بمسارات محددة (`/profile` و`/` للسحابة…) على مضيفنا، بأحجام محكومة ورفض معلَّن للتالف |
| صيغة المشاركة الصادرة | أصل موحّد + رابط مختصر من خادم (`/r/…`) + إسناد OneLink/`referredBy` | رابط سحابة حيّ أو لقطة `data=` كاملة؛ بلا اختصار خادمي وبلا إسناد |
| منفذ المشاركة | منتقي النظام عبر SharePlus/social_share | منتقي نظام أيضًا (`shareText`/`shareImage`) لكن من حوارنا متعدد المخارج (صورة/نسخ/QR) |
| البنية | Flutter AOT؛ المنطق غير قابل لتفكيك REA الأندرويدي | Kotlin/Compose أصلي قابل للاختبار |
| ملفات خاصة | مكوّن `private_profile` ظاهر في الرموز | الملف المشترك للقراءة فقط بنطاقين اختياريين |

## 6) حدود التحقيق

- لم يُفكّك أي منطق Dart: `inspect-dart-aot` أعاد بنية اللقطة والهاش وإصدار Dart
  (‏3.9.2) لكن تجميعاته أعادت صفرًا لمرشحاتنا في هذه البنية؛ وأدوات REA الأندرويدية
  لا تفكّك Dart AOT، وGhidra غير مثبّت على الجهاز (لا يُثبَّت دون موافقة صريحة).
  سلاسل §4.2–4.3 من مسح مطبوعات `libapp.so` (إزاحات موثّقة)؛ ربطها بمسارات تنفيذ
  محددة استنتاجٌ موضّع لا تفكيك.
- لم يُشغَّل التطبيق ولم تُفتح أي نوافذ؛ موضع ظهور زر «مشاركة الملف» بصريًا غير
  مرصود، ونصوص الواجهة الوطنية (عربية/إنجليزية) غير موجودة في الموارد (‏200 سلسلة
  عامة فقط) لأنها في Dart/أصول Flutter.
- الربط بين قطعة `/users/` وبين رابط ملف كامل غير مثبت حرفيًا (لا سلسلة رابط كاملة
  بـمعرّف في اللقطة)؛ المؤكد هو النقاط أعلاه وبنية ShareAsset والاختصار.
- الأدلة الخام في `/tmp/comp-profile-rea/tvtime/` وقد تُفقد بمسح `/tmp`؛ الـXAPK
  قابل لإعادة التوليد من APKPure للإصدار نفسه.
