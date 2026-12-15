# فتح روابط مشاركة الملف الشخصي في تطبيق Simkl — تحقيق REA

> الحالة: تحقيق منتهٍ بالأدلة، **لا تغيير سلوك**. مكمّل لـ`SIMKL_NOTIFICATIONS.md`
> و`TRAKT_PROFILE_SHARE_LINKS.md`. الخلاصة الحاسمة سلفًا: **لا توجد في APK أي دالة
> مشاركة ملف شخصي أصلية** — التطبيق غلاف Cordova يعرض واجهة ويب من خادم Simkl،
> وأي مشاركة ملف تتم (إن تمّت) في ذلك الـJS الخادمي عبر إضافتي نية/متصفح عامتين.

## 1) الهدف المرصود

| البند | القيمة |
|---|---|
| الحزمة | `com.simkl.lists` (Simkl Lists: TV, Anime, Movies) |
| الإصدار | 1.6.1 (`versionCode 106001`) — القطعة نفسها حرفيًا في تحقيق الإشعارات السابق |
| الحجم | 6,679,620 بايت، SHA-256 `2e34d928…089b` (مطابق للموثق سابقًا)، من APKPure هذه المرة |

## 2) ما شُغّل

REA 7.1.0 (`npx rea-agents@latest`) بنفس بيئة التحقيقات السابقة:

| الأمر | الدليل |
|---|---|
| `inspect-android-package` | ‏4679 صنفًا، 617 موردًا، `ev_2823d5bd…`؛ `minSdk 26`، `targetSdk 37` |
| `decode-android-resources` | ‏`ev_6e358158…`؛ 69 سلسلة موارد، كل ما يمس المشاركة عام (`abc_shareactionprovider_share_with`…) |
| `inspect-android-class` | `MainActivity` ‏`ev_ad17f034…`، `IntentPlugin` ‏`ev_44c94bc7…`، `BrowserTab` ‏`ev_ec793bdc…` |
| `inspect-android-method` | `IntentPlugin.execute` ‏`ev_a41374ea…`، `BrowserTab.openUrl` ‏`ev_931cd7c9…` |
| فكّ apktool ‏2.11.1 (أداة REA نفسها) | `res/xml/config.xml` وقائمة إضافات Cordova (§3) |

## 3) بنية التطبيق ذات الصلة

`res/xml/config.xml`:

```xml
<content src="https://simkl.com/app/mobile/lite/" />
```

و`MainActivity.onCreate` ينتهي بـ`loadUrl(this.launchUrl)` (موثّق في تحقيق
الإشعارات §3). `assets/www/` فيه `cordova.js` والإضافات والصور والصوت فقط — لا
أي شاشة ملف أو مشاركة.

إضافات Cordova المسجّلة (من `cordova_plugins.js`): ‏`cordova-plugin-intent`
(`com.napolitano.cordova.plugin.intent`)، ‏`cordova-plugin-browsertab`،
`cordova-plugin-inappbrowser`، ‏`cordova-plugin-firebasex-core/messaging`،
`cordova-plugin-dialogs`، ‏`cordova-plugin-nativestorage`،
`cordova-plugin-appavailability`، ‏`cordova-plugin-apprate`،
`cordova-plugin-statusbar`، ‏`onesignal-cordova-plugin`. **لا إضافة مشاركة
اجتماعية** (لا `socialsharing` ولا `share` متخصص) في الحزمة.

فلاتر `MainActivity` في المانيفست ثلاثة فقط:

1. `MAIN`/`LAUNCHER`.
2. `VIEW` + `BROWSABLE` بمخطط `simkllists` وحده (بلا مضيف/مسار) — مخطط التطبيق نفسه.
3. **`SEND` بنوع `text/plain`** — استقبال مشاركات واردة (نص يُلصق/يُشارك إلى التطبيق).

لا App Links على `simkl.com` إطلاقًا: روابط الويب على نطاق Simkl لا تفتح التطبيق
من المانيفست، بل تبقى في المتصفح ما لم يعالجها JS صفحة الويب نفسها.

## 4) مسار مشاركة/فتح الملف الشخصي — ما هو موجود وما هو غائب

### 4.1 الغائب: أي دالة مشاركة ملف أصلية

بحث REA السابق في هذه القطعة نفسها (`SIMKL_NOTIFICATIONS.md` §2) لم يجد كود واجهة،
وتحقيق الموارد هنا يؤكّد: لا أصناف `*Share*`/`*Profile*` دلالية، ولا سلاسل ملف/
مشاركة في الموارد، ولا بنّاء روابط. صفحة الويب غير المسجّلة الدخول على
`simkl.com/app/mobile/lite/` (سُحبت أثناء هذا التحقيق، 27,639 بايت) هي صفحة
تسجيل دخول بحتة — واجهة الملف الشخصي خلف جلسة، في JS يُخدمه الخادم ولا يوجد في APK.

### 4.2 الموجود: قناتا تنفيذ عامتان بيد JS الخادم

1. **المشاركة الصادرة (قدرة لا استخدام مثبت):** إضافة `IntentPlugin`
   (`ev_44c94bc7…`) موزّع انعكاسي عام: `execute(action, args, ctx)` يستدعي بالانعكاس
   أي دالة باسم يطلبه JS (‏`ev_a41374ea…`) — منها بدء أي نية بوسائط JSON، بما فيها
   `ACTION_SEND` بنص رابط. غير مثبت من APK أن صفحة الملف تستعملها فعلًا؛ الاستعمال
   في JS الخادمي غير المتاح ساكنًا بلا جلسة.
2. **الفتح الخارجي:** إضافة `BrowserTab` —‏ `openUrl` ‏(`ev_931cd7c9…`) يبني
   `CustomTabsIntent.Builder().build()` الحقيقي من مكتبة androidx.browser، يضبط
   حزمة متصفح التبويبات (`findCustomTabBrowser`) وبيانات الرابط ثم `startActivity`.
   ملحوظة سلوكية: عند غياب متصفح تبويبات يُرسل الخطأ للـJS **ويكمل التنفيذ** بعدها
   بـ`setPackage(null)` على الأرجح — سلوك مكتبة لا منطق Simkl.
3. **الوارد:** مخطط `simkllists://` وفلتر `SEND text/plain` يسلّمان النية إلى
   `IntentPlugin` (دوال `getCordovaIntent`/`setNewIntentHandler`/`onNewIntent` في
   جرد الصنف `ev_44c94bc7…`) الذي يعرضها JSON على webview؛ قرار التوجيه (فتح ملف؟
   بحث؟ تجاهل؟) في JS الخادمي حصرًا.

### 4.3 الخلاصة المقارنة

| وجه المقارنة | Simkl | هذا المشروع |
|---|---|---|
| مكان منطق المشاركة | صفحة ويب خادمية (`simkl.com/app/mobile/lite/`)؛ APK غلاف فقط | أصلي بالكامل: حوار مشاركة + ترميز + استهلاك في التطبيق |
| رابط الملف الوارد | لا App Links على نطاقه؛ `simkllists://` بلا قيود يعالجه JS | App Links موثّقة بمسارات (`/profile`، الجذر للسحابة) وحمولات محكومة |
| مشاركة واردة (`SEND`) | نعم — فلتر `text/plain` على النشاط الرئيس | لا فلتر SEND؛ الروابط تأتي بـ`VIEW` حصرًا |
| فتح خارجي | تبويب مخصص عبر إضافة Cordova عند طلب JS | `CustomTabsIntent` مباشرة ببوابة مخططات صارمة |
| مشاركة صورة للملف | لا دليل في APK (لا إضافة مشاركة أصلًا) | بطاقة صورة مولّدة مع أربعة مخارج |

## 5) حدود التحقيق

- واجهة الملف الشخصي في JS يُخدمه الخادم ولم تُسحب (الصفحة العامة تسجيل دخول)؛
  لذا لا يمكن الجزم من الـAPK بصيغة رابط ملف Simkl ولا بوجود زر مشاركة في lite app
  أصلًا — الغائب المؤكد هو أي تنفيذ أصلي، لا الميزة نفسها على الويب.
- جلسة مسجّلة سابقة (تحقيق الإشعارات) صوّرت لوحة إعدادات فقط ولم ترصد أي شاشة
  مشاركة ملف؛ لم تُعاد تلك الجلسة في هذا التحقيق.
- `IntentPlugin.execute` موزّع انعكاسي عام؛ أسماء الدوال التي يطلبها JS غير موجودة
  في الحزمة، فلا ادعاء عن نية محددة يستعملها مسار الملف.
- الأدلة الخام في `/tmp/comp-profile-rea/simkl/` وقد تُفقد بمسح `/tmp`؛ القطعة
  نفسها بلا تغيير عن تحقيق الإشعارات (نفس SHA-256).
