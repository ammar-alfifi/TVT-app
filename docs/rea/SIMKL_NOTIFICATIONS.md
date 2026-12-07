# قسم الإشعارات في تطبيق Simkl — تحقيق REA

> الحالة: تحقيق منتهٍ بالأدلة، **لا تغيير سلوك**. الغرض: تثبيت ما يفعله «قسم الإشعارات» في تطبيق Simkl
> بالضبط قبل استبدال قسم الإشعارات في هذا المشروع به.

## 1) الهدف المرصود

| البند | القيمة |
|---|---|
| الحزمة | `com.simkl.lists` (Simkl Lists: TV, Anime, Movies) |
| الإصدار | 1.6.1 (`versionCode 106001`)، 6,679,620 بايت |
| SHA-256 | `2e34d928a8c207c87839905b1d267d6ecf08f55417448b1efd51d723952d089b` |
| «الجديد في هذا الإصدار» | **New notifications system** |
| المصدر | APKMirror (universal APK)، محفوظ في `/tmp/simkl/simkl-1.6.1.apk` |

## 2) ما شُغّل

- REA 7.0.0 عبر CLI (`npx -y rea-agents@latest`)، ولا MCP مسجل في إعداد pi.
- محرّك Android: `jadx-headless-mcp 0.8.0` في `/tmp/rea-tools/jadx-mcp.jar`
  (SHA-256 مطابق للمعلن `4b9a01c2…a2372`)، و`apktool 2.11.1` في `/tmp/rea-tools/`.
  لم يُعدَّ أي إعداد نظام؛ كل ذلك متغيرات بيئة لكل نداء (`REA_JADX_MCP_JAR`, `REA_APKTOOL_COMMAND`).
- أوامر REA المستخدمة: `decode-android-resources`, `inspect-android-class`, `inspect-android-method`,
  `search-android-classes`.

## 3) بنية تطبيق Simkl: غلاف Cordova لا تطبيق Compose

`res/xml/config.xml`:

```xml
<content src="https://simkl.com/app/mobile/lite/" />
```

و`MainActivity.onCreate` ينتهي بـ:

```java
loadUrl(this.launchUrl);
```

و`assets/www/` لا يحوي أي `index.html` ولا شاشات: فقط `cordova.js` و`plugins/` (firebasex, inappbrowser,
onesignal, nativestorage, dialogs, apprate, browsertab, appavailability, intent) و`img/` و`sound/request.wav`.

**النتيجة:** كل واجهة تطبيق Simkl — بما فيها أي «قسم إشعارات» — هي صفحة ويب يخدمها الخادم
`simkl.com/app/mobile/lite/`، ولا يوجد كود واجهة داخل APK يمكن نسخه.

## 4) ما هو قسم الإشعارات في التطبيق فعلًا

مسح كامل لمصدر صفحة التطبيق بعد الدخول (2289 سطرًا) لا يعطي أي شاشة أو مسار «إشعارات»: لا قائمة، ولا صندوق وارد،
ولا فلاتر، ولا حالة مقروء. كل ما يتعلق بالإشعارات هو أربعة أشياء:

1. **مفتاح تشغيل/إيقاف** داخل لوحة الإعدادات (اسم العنصر `mselectitem hideNotify`، نصه
   `Disable notifications` / `Enable notifications`)، ويُخفى كليًا ما لم يكن للجهاز `signalId` (رمز FCM):

```js
function _toggleNotifications(set) {
    var $not = $('.hideNotify');
    if (app.signalId === null) {$not.hide();return;} else $not.show();
    …
    window.FirebasexMessaging.grantPermission(function(granted){ … });
}
```

2. **تسجيل الجهاز والقوائم لدى الخادم** — `POST /ajax/full/settings.php`:

```js
// notif_lists  …
data: {'action':'notif_lists','id':app.signalId,'disable':settings.disabledNotify,'device':…}
// notif_device …
var d = {'action':'notif_device','token':app.signalId,'type':3,'disable':settings.disabledNotify};
```

   ويرد الخادم بـ`off`/`empty`، و`empty` يعني «أعد تسجيل القوائم».

3. **دفع FCM** يُنشئه الخادم ويُعرض بواسطة `cordova-plugin-firebasex` (كود المخزن، غير مخصص):

| البند | القيمة في `AndroidManifest.xml` / `res/values/strings.xml` |
|---|---|
| القناة الافتراضية | `fcm_default_channel` — الاسم `Default` |
| اللون | `@color/accent` = `#ffffffff` |
| الأيقونة الصغيرة | `ic_stat_onesignal_default` من `www/img/ico/24.png` |
| الصوت | `res/raw/aired.wav` (نُسخ من `www/sound/request.wav`)، يمرَّر عبر `notification_android_sound` |
| الإذن | `POST_NOTIFICATIONS`, `com.google.android.c2dm.permission.RECEIVE` |
| مفاتيح الحمولة | `notification_title`, `notification_body`, `notification_android_channel_id`, `notification_android_sound`, `notification_android_icon`, `notification_android_color`, `notification_android_priority`, `notification_android_image`… |

   (`FirebasexMessagingService.onMessageReceived` — مستخرج كاملًا في `/tmp/simkl/onMessageReceived.json`.)

4. **مسح الدرج عند العودة للتطبيق**:

```js
document.addEventListener('resume', function () {
    window.FirebasexMessaging && window.FirebasexMessaging.clearAllNotifications();
}, false);
```

**لقطة اللوحة على جهاز بمقاس 412×915:** `docs/screenshots/simkl/app-settings.png`
(العناصر: Open Mobile Website, Statistics, Hide Poster Images, Hide Anime, Switch to Light Theme, Refresh,
Log Out — و`Disable notifications` غائب لأن `signalId` فارغ في هذه الجلسة، وهو سلوك الكود أعلاه لا عيب لقطة).

## 5) تصنيف الإشعارات: هو في إعدادات الموقع لا في التطبيق

القسم الحقيقي الذي يضبط ما يصل إلى التطبيق هو
`https://simkl.com/settings/notifications/` (لقطة: `docs/screenshots/simkl/notification-settings.png`).
ثلاث قنوات مستقلة لكل نوع: `_1` بريد، `_2` متصفح، `_3` الجوال (التطبيق)، إضافة إلى مفتاح عام `toggleMobile`.

| المعرّف | النوع | التوقيت/الشرط |
|---|---|---|
| `1` | حلقة مسلسل جديدة | بعد ساعة من العرض |
| `17` | حلقة أنمي جديدة | بعد ساعة من العرض |
| `19` | حلقة أنمي بترجمة إنجليزية صدرت | عند الصدور |
| `20` | حلقة أنمي بدبلجة إنجليزية صدرت | عند الصدور |
| `0` | تذكير قبل عرض الحلقة | `0/5/15/30 دقيقة، 1/3/6/9/12 ساعة` |
| `18` | تذكير قبل عرض الأنمي في اليابان | نفس الخيارات |
| `2` | فيلم جديد في «خطة المشاهدة» صدر | عند الصدور |
| `15` | فيلم في «خطة المشاهدة» صدر DVD/رقمي | عند الصدور |
| `13` | أنمي في «خطة المشاهدة/معلّق» صدرت كل حلقاته | عند الاكتمال |
| `14` | أنمي جديد مرتبط بأنمي في قوائمي | عند الإضافة |
| `25` | أول حلقة من جزء تالٍ لأنمي في قوائمي | عند العرض |
| `3` | شخص تابعني | — |
| `4` | من أتابعه أضاف مراجعة | — |
| `5` | من أتابعه أضاف تعليقًا | — |
| `6` | أحد ردّ على تعليقي | — |
| `7` | أحد ردّ على مراجعتي | — |
| `8` | أحد أعجبه تعليقي | — |
| `9` | شروحات Simkl | — |
| `10` | ميزات Simkl الجديدة | — |
| `16` | عروض وتوصيات الخدمات | — |
| `11` | أفلام تستحق المشاهدة | كل جمعة |
| `12` | أفضل المراجعات | كل جمعة |
| `21`–`24` | تحديثات iOS/macOS/tvOS/watchOS | — |

إضافات في الصفحة نفسها: تقويم صباحي (`10` صباحًا افتراضيًا)، تقويم مسائي (`22` افتراضيًا)، دليل أسبوعي
(`lunch` افتراضيًا)، «تعليقات/مراجعات جديدة للأعمال التي قيّمتها» بعتبة تقييم (`8` افتراضيًا)، وإيقاف لكل عمل
على حدة من صفحة العمل («Edit Notifications»)، وصفحة أجهزة (`Devices`).

## 6) أين يقف هذا المشروع الآن

| Simkl | هذا المشروع |
|---|---|
| لا صندوق وارد داخل التطبيق | مركز إشعارات كامل (Paging، فلاتر، مقروء، غفوة، حذف/تراجع، بحث) — 2817 سطرًا في `feature:notifications` |
| التصنيف 26 نوعًا × 3 قنوات، يُضبط على الخادم | 9 أنواع محلية في `core:domain` + سياسة تسليم محلية (`NOTIFICATIONS_TRAKT.md` §2) |
| الحلقة تُعلن «بعد ساعة من العرض» | الحلقة تُعلن عند `<= now` (بلا تأخير ساعة) |
| تذكير قبل العرض: 0/5/15/30د، 1/3/6/9/12س | «حلقة قادمة» عند حدود 24 ساعة و6 ساعات فقط |
| إيقاف لكل عمل، وصفحة أجهزة، وقنوات بريد/متصفح/جوال | مفتاح لكل مسلسل يكتم أنواعه، وغفوة، وهدوء، وحد يومي |
| الدفع من خادم FCM | تسليم محلي (WorkManager → NotificationManager)، بلا خادم |
| مفاتيح `notif_device`/`notif_lists` | عقود ويب مختلفة (`notification_subscriptions`: `tv_<id>`/`movie_<id>`) |

**الخلاصة الحاسمة:** «قسم الإشعارات في تطبيق Simkl» ليس قسمًا داخل التطبيق يمكن محاكاته؛ هو (١) تصنيف ضبط على
الموقع، و(٢) دفع FCM من الخادم، و(٣) مفتاح تشغيل/إيقاف. أي «مطابقة» حرفية تعني **حذف مركز الإشعارات المحلي
بالكامل** واستبداله بمفتاح تشغيل/إيقاف وتسليم يعتمد على خادم لا نملكه — وهو ما يخالف `NOTIFICATIONS_TRAKT.md`
و`docs/PLAN.md` (نظام محلي أولًا، بلا خادم Push).

## 7) البدائل الممكنة للمطابقة

- **(أ) مطابقة التصنيف:** استبدال جدول الأنواع والسياسة في المجال بتصنيف Simkl الأصلي (26 نوعًا مرشّحًا للاختصار
  إلى ما هو قابل للحساب محليًا: 1، 17، 0، 18، 2، 15، 13، 14، 25)، مع تأخير «ساعة بعد العرض» وخيارات التذكير
  التسعة، وشاشة إعدادات على شكل أقسام Simkl مع أعمدة البريد/المتصفح/الجوال. الواجهة تبقى واجهتنا لا HTML.
- **(ب) مطابقة العرض فقط:** الاحتفاظ بالمركز والمحرك، وتغيير النصوص والتصنيف والزمن والأيقونات والقناة/الصوت لتطابق
  Simkl (قناة واحدة `Default`، أيقونة `24.png`، صوت `aired.wav`، مسح الدرج عند العودة).
- **(ج) المطابقة الحرفية:** حذف المركز والمحرك المحلي بالكامل وترك مفتاح تشغيل/إيقاف + استقبال دفع — غير قابل
  للتنفيذ بلا خادم Simkl، ويُلغي وظيفة قائمة تعمل اليوم.

## 8) حدود التحقيق

- لم تُرصد أي دفع FCM حقيقي: حمولة `notification_title`/`notification_body` التي يولّدها خادم Simkl غير معروفة،
  ولا يمكن معرفة صيغة نصها بلا جهاز يستقبل دفعًا فعلًا.
- حساب Simkl المستخدم (9153149) بلا مسلسلات في قائمة المشاهدة، فشاشة `AIRED` داخل التطبيق فارغة ولم تُرصد ممتلئة،
  ولم يُضف أي عمل إلى الحساب.
- لوحة `Disable notifications` مخفية في الجلسة الحالية (`signalId === null`)؛ سلوكها موثق من الكود لا من لقطة.
- ما لا يوجد في APK: كود واجهة الإشعارات (كلها ويب من الخادم)، ولذلك لا يمكن «نسخ قسم» منه.
