# قسم الإشعارات في تطبيق Trakt — تحقيق REA

> الحالة: تحقيق منتهٍ بالأدلة، **نُفِّذ** في `NOTIFICATIONS_TRAKT.md`. مكمّل لـ`SIMKL_NOTIFICATIONS.md`.

## 1) الهدف المرصود

| البند | القيمة |
|---|---|
| الحزمة | `tv.trakt.trakt` (trakt. TV Shows & Movies) |
| الإصدار | 3.31.0 (456)، حزمة `.apkm` بحجم 41,604,066 بايت، `base.apk` 23.7 MB |
| الاثنان | `classes.dex` + `classes2.dex`، لا React Native ولا Flutter ولا Cordova |
| المصدر | APKMirror، محفوظ في `/tmp/trakt/trakt-3.31.0.apkm` |

**أول فرق جوهري عن Simkl:** Trakt تطبيق Kotlin أصلي. الموارد كاملة (بما فيها العربية `ar-rSA`)، والأسماء
`tv.trakt.trakt.core.notifications.*` غير مشوشة، فيمكن قراءة القسم بدقة، لا استنتاجه من صفحة ويب.

## 2) مكوّنات القسم — أربعة فقط

| البند | الدليل |
|---|---|
| عرض الدفع | `tv.trakt.trakt.core.notifications.push.TraktMessagingService` + `default_notification_icon=@drawable/ic_trakt_icon_notification` + `default_notification_color=@color/notification_accent` |
| جدولة محلية | `core.notifications.data.work.ScheduleNotificationsWorker` و`PostNotificationWorker` (WorkManager — أي أن Trakt نفسه يجدول محليًا) |
| مزامنة رمز الدفع | `push.data.work.SyncPushTokenWorker` / `DeletePushTokenWorker` |
| شاشة إعدادات | `header_settings_notifications` + `text_settings_enable_notifications` + `text_settings_adjust_delivery` |

**لا يوجد صندوق وارد داخل التطبيق:** لا صنف باسم `*Notif*` سوى العمّال الأربعة، ولا `Inbox`، ولا سلاسل
`unread`/`mark all as read`/`clear all`/`snooze`/`mute` (نتيجة `grep -icE` = 1 وهي `mark as watched`). ما يقابل
ذلك اجتماعيًا هو `list_title_activity` («النشاط»)، وليس إشعارات.

## 3) القسم كما يراه المستخدم (نص حرفي إنكليزي/عربي من الموارد)

| المفتاح | English | `ar-rSA` |
|---|---|---|
| `header_settings_notifications` | Notifications | الإخطارات |
| `text_settings_enable_notifications` | Enable Notifications | تمكين الإخطارات |
| `text_settings_adjust_delivery` | Notification Time | وقت الإخطار |
| `text_settings_adjust_delivery_description` | Choose when to be notified. | اختر متى يتم إعلامك. |
| `text_settings_notification_time_now` | On release | عند الإصدار |
| `text_settings_notification_time_30_min` | 30 minutes before | قبل 30 دقيقة |
| `text_settings_notification_time_60_min` | 1 hour before | قبل ساعة واحدة |
| `text_settings_notification_time_180_min` | 3 hours before | قبل 3 ساعات |
| `header_get_notified` | Get Notified! | الحصول على إخطار! |
| `header_notifications_rationale` | Enable notifications to stay on top of your media releases and current watching activity. | قم بتمكين الإشعارات للبقاء على اطلاع بإصدارات الوسائط ونشاط المشاهدة الحالي. |

نصوص الإشعار نفسه (ثلاثة فقط):

| المفتاح | English | `ar-rSA` |
|---|---|---|
| `text_notification_episode_release` | S%1$d • E%2$d is now available. | م%1$d • ح%2$d متاح الآن. |
| `text_notification_episodes_release` | S%1$d • E%2$d-%3$d are now available. | م%1$d • ح%2$d-%3$d متاحة الآن. |
| `text_notification_movie_release` | The movie is now available. | الفيلم متوفر الآن. |

خيار «وقت الإخطار» **عام واحد** لكل الإشعارات: لا مفاتيح لكل نوع، ولا مصفوفة قنوات، ولا غفوة، ولا حد يومي.

> **ملاحظة مصطلح:** Trakt يكتب «الإخطارات» في نصوصه العربية. هذا المشروع يستخدم «الإشعارات»
> (`docs/TERMS.md` §5)، وهو الفرق الوحيد المتعمَّد في النصوص؛ البنية والزمن والسلوك مطابقة.

## 4) هل يمكن مطابقته 100% مجانًا؟

نعم — للقسم داخل التطبيق، وبلا خادم وبلا تكلفة:

| عنصر | مجاني؟ | لماذا |
|---|---|---|
| شاشة الإعدادات (تفعيل + وقت الإخطار بأربع قيم) | ✅ | نصوص وبنية معروفة حرفيًا، والقيم تُحسب محليًا من موعد العرض |
| نصوص الإشعارات الثلاثة | ✅ | منقولة نصًا من الموارد (مع العربية الجاهزة) |
| الجدولة والتسليم المحلي | ✅ | WorkManager + NotificationManager كما يفعل Trakt نفسه (`ScheduleNotificationsWorker`) |
| الأيقونة واللون والقناة | ✅ | بقيمنا نحن؛ نسخ أيقونة Trakt أو اسمه مسألة حقوق لا مسألة مال |
| دفع FCM لحدث اجتماعي (تعليق/إعجاب/متابعة) | ❌ | يحتاج خادم Trakt ورمز جهاز مسجّلًا لديهم؛ ليس جزءًا من قسم الإعدادات، وخارج نطاق «محلي أولًا» |

التكلفة صفر في كل بنود ✅. ولو أردنا بيانات Trakt نفسها لاحقًا، فـ`api.trakt.tv` مجاني للاستخدام غير التجاري؛
ولا نحتاجه: تاريخ العرض من TMDB يكفي لسياسة الإشعارات هذه.

## 5) ماذا يعني الاستبدال عمليًا

المطابقة مع Trakt تعني **تقليص** القسم الحالي لا توسيعه:

- يُحذف: مركز الإشعارات (Paging، فلاتر، مقروء، غفوة، حذف/تراجع، بحث) — لا مقابل له عند Trakt.
- يبقى ويُعاد تشكيله: مفتاح رئيسي + «وقت الإخطار» بأربع قيم + نوعا الحدث (حلقة/فيلم) بنصوص Trakt.
- تُضاف: `ScheduleNotificationsWorker` محليًا (لدينا ما يكافئها فعلًا: `DiscoveryWorker`+`DeliveryWorker`).
- يخرج من النطاق: الحد اليومي، الهدوء، الغفوة، الأنواع التسعة، ويب `notification_subscriptions` — لا مقابل لها
  عند Trakt، وحذفها يعني التخلي عن عقود موثقة في `NOTIFICATIONS_REWRITE.md` §5.2.

## 6) حدود التحقيق

- شاشة الإعدادات نفسها لم تُرصد بصريًا (التطبيق يطلب حساب Trakt لفتح الإعدادات)؛ الدليل من الموارد والمانيفست
  والأصناف، لا لقطة شاشة.
- العمّال مشوّشو الأسماء (`b`, `d`, `e`)؛ لم أفكّك منطق `ScheduleNotificationsWorker` سطرًا بسطر، والاستنتاج
  «جدولة محلية» من نوع الصنف (`CoroutineWorker`/`Worker` في حزمة `data.work`) ومن اسمه ودوره.
- لم ألتقط أي دفع FCM حقيقي من Trakt، ولا أعرف حمولته ولا صيغة العنوان (Title) التي يولّدها خادمهم.
