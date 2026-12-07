# قسم الإشعارات — نموذج Trakt (القرار المنفَّذ)

> الحالة: **منفَّذ**. هذا المستند يصف ما يعمل الآن ويلغي خطة `NOTIFICATIONS_REWRITE.md` السابقة
> (مركز وارد بفلاتر وقراءة وغفوة وحد يومي وساعات هدوء).
> الدليل المرصود على تطبيق Trakt نفسه: `docs/rea/TRAKT_NOTIFICATIONS.md`.

## 1) القرار

قسم الإشعارات في هذا التطبيق يطابق قسم الإشعارات في `tv.trakt.trakt` 3.31.0: **مفتاح رئيسي واحد
ووقت إخطار واحد**، وإشعار إصدار واحد لكل حلقة أو فيلم، ولا صندوق وارد داخل التطبيق.
لا صندوق وارد في Trakt (لا حالات قراءة، ولا عدّاد غير مقروء، ولا غفوة، ولا بحث، ولا فلاتر)،
وقد حُذف ما يقابلها هنا لا أُبقي كمسار موازٍ.

## 2) العقد الحالي

| المفهوم | التعريف |
|---|---|
| `NotificationKind` | `EPISODE_RELEASE`, `MOVIE_RELEASE`, و`TEST` للتجربة اليدوية فقط |
| `DeliveryTime` | `ON_RELEASE` (0) / `BEFORE_30` / `BEFORE_60` / `BEFORE_180` دقيقة قبل الإصدار |
| `NotificationPreferences` | `enabled` + `deliveryTime`، محلية للجهاز في DataStore |
| `DeliveryPolicy` | `enabled` و`dueAt(occurredAt) = occurredAt - minutesBefore` و`status != POSTED` |
| `EventKey` | الهوية المانعة للتكرار: `episode_<showId>_SxEy` و`movie_<id>_<releasedAtMillis>` |
| النصوص | صياغة Trakt نفسها: `م%1$d • ح%2$d متاح الآن.`، `م%1$d • ح%2$d-%3$d متاحة الآن.`، `الفيلم متوفر الآن.` — والمصطلح في الواجهة «الإشعارات» لا «الإخطارات» كما في Trakt، التزامًا بـ`docs/TERMS.md` §5 |
| القناة | واحدة: `tvt_episode_updates_v1` (المعرّف مستقر عبر الإصدارات) |
| الجدولة | `DiscoveryWorker` دوري شبكي، و`DeliveryWorker` محلي بلا شبكة عند `dueAt` |

## 3) السلوك المضمون

1. أول فحص ناجح يسجّل خط أساس ولا يعلن ماضيًا؛ ما بعده يعلن كل إصدار مرة واحدة بالمفتاح الدلالي.
2. الحلقة المشاهدة قبل الفحص لا تُعلن، والفيلم في «خطة المشاهدة» يُعلن عند تاريخ إصداره.
3. تغيير `وقت الإخطار` يعيد الجدولة فورًا؛ الحادث المعلّق يُسلَّم على الموعد الجديد لا فورًا.
4. رفض إذن Android لا يعطّل الاختيار ولا الفحص: تظهر دعوة `الحصول على إخطار!` ويبقى المفتاح كما هو.
5. الإشعار التجريبي يمر عبر نفس Renderer والقناة والرابط، ولا يدخل حساب أي إصدار.

## 4) ما حُذف ولماذا

مركز الوارد وكل ما يخدمه: `notification_inbox_state` (مقروء/غفوة/حذف)، `notification_outbox`
(شارات)، البحث `searchText` ولقطة النص القديم، الخفوت اليومي وساعات الهدوء والتذكيرات الخمسة
وأنواع الأشخاص/الشارات/الملخص، وأزرار الإجراء داخل الإشعار (`mark watched`/`snooze`)، وشارة
العدّاد في الشريط السفلي. ترحيل 30 → 31 يهدم الجداول/الأعمدة ويُبقي مفاتيح ما سُلّم فقط، فلا
تصل دفعة تاريخية بعد الترقية.

## 5) البيانات التي بقيت

`notification_follows` (المتابعة) و`notification_cursors` (خط الأساس) و`notification_deliveries`
(سجل التسليم). حقول `notifyEpisodes`/`notifyPremieres`/`notifyUpcoming` باقية على الصف لأنها جزء من
عقد النسخ الاحتياطي للويب (`notification_subscriptions`) ولا تعرضها الواجهة.

## 6) التحقق

- `core:domain`: `NotificationDeliveryPolicyTest` (المواعيد الأربعة، المفتاح المطفأ، الإلغاء، عدم التكرار).
- `core:data`: `ReleaseDetectorTest` (خط الأساس، الإعلان مرة واحدة، المشاهدة، الفيلم، موعد العرض القادم).
- `core:database`: `TraktNotificationMigrationTest` (androidTest، 30 → 31).
- `feature:notifications`: `NotificationsViewModelTest` (المفتاح، وقت الإخطار، التجريبي، الفحص).
- المحاكي: `build/emu/notif-trakt-ar.png` و`scripts/emu.sh notify` ينشر على `tvt_episode_updates_v1`.
