# تحليل شامل لملف النسخة الاحتياطية `web_backup.json` وتأثيره في مشروع TVTracker

يمثل ملف [web_backup.json](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/web_backup.json) تمثيلاً كاملاً لبيانات الذاكرة المحلية (`localStorage`) للمستخدم. يتم استخدام هذه البيانات لتخزين حالة المشاهدة، والتقييمات، وقوائم التشغيل المخصصة، وإعدادات الإشعارات والتفضيلات الشخصية.

فيما يلي تحليل تفصيلي مصنّف لجميع أنماط المفاتيح الواردة في الملف وكيفية التعامل معها (التعويض عنها) داخل ملفات المشروع البرمجية.

---

## 1. بيانات التفاعل مع الأفلام والمسلسلات (التقييمات، المراجعات، المشاهدة، الإعجاب)

هذه المفاتيح تُحدد تفاعل المستخدم الأساسي مع الأعمال الفنية (سواء كانت أفلاماً أو مسلسلات تلفزيونية)، وتعتمد ديناميكياً على معرف العمل من موقع TMDB.

### أ. حالة المشاهدة (`watched_`)
* **نمط المفتاح في الملف:**
  * للأفلام: `watched_<movie_id>` (مثال: `"watched_853": "false"`)
  * للمسلسلات: `watched_tv_<series_id>` (مثال: `"watched_tv_63351": "false"`)
* **القيمة:** `"true"` أو `"false"` (كنص).
* **مكان التعويض في الكود:** 
  * يتم قراءته في [profile.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/profile.js) ضمن دالة `fetchWatchedData()` لاسترجاع قائمة الأعمال المشاهدة وعرضها.
  * يتم تحديثه في [details.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/details.js) عند قيام المستخدم بالنقر على زر "تمت المشاهدة".

### ب. حالة الإعجاب (`like_`)
* **نمط المفتاح في الملف:**
  * للأفلام: `like_<movie_id>` (مثال: `"like_615457": "true"`)
  * للمسلسلات: `like_tv_<series_id>` (مثال: `"like_tv_67178": "true"`)
* **القيمة:** `"true"` أو `"false"`.
* **مكان التعويض في الكود:**
  * يُسخدم لحساب إجمالي الإعجابات وعرض الإحصائيات في البروفايل عبر دالة `updateStats()` في [profile.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/profile.js).

### ج. التقييم العام للأعمال (`rating_`)
* **نمط المفتاح في الملف:**
  * للأفلام: `rating_<movie_id>` (مثال: `"rating_242": "0"`)
  * للمسلسلات: `rating_tv_<series_id>` (مثال: `"rating_tv_124364": "0"`)
* **القيمة:** نص يمثل الرقم التقييمي (من 0 إلى 5 أو 10 حسب المقياس المختار).
* **مكان التعويض في الكود:**
  * يُستخدم في [browse.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/browse.js) و [details.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/details.js) لإظهار النجوم أو الدرجة التقييمية للمستخدم على واجهة العمل المختار.

### د. المراجعات العامة للاعمال (`review_`)
* **نمط المفتاح في الملف:**
  * للأفلام: `review_<movie_id>` (مثال: `"review_111": ""`)
  * للمسلسلات: `review_tv_<series_id>` (مثال: `"review_tv_60059": "اعظم مشتق"`)
* **القيمة:** نص المراجعة أو تعليق المستخدم.
* **مكان التعويض في الكود:**
  * يتم تعبئته وعرضه في حقل تعليقات المستخدم في صفحة تفاصيل العمل [details.html](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/details.html) ويتم التحكم به عبر [details.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/details.js).

### هـ. تاريخ المشاهدة (`watched_date_` / `watch_date_`)
* **نمط المفتاح في الملف:**
  * للأفلام: `watch_date_<movie_id>` (مثال: `"watch_date_447332": "2025-08-15"`)
  * للمسلسلات: `watched_date_tv_<series_id>` (مثال: `"watched_date_tv_94997": "2026-03-04"`)
* **القيمة:** تاريخ بصيغة `YYYY-MM-DD`.
* **مكان التعويض في الكود:**
  * يُعرض في صفحة تفاصيل العمل للإشارة إلى تواريخ المشاهدة وتحديث الإحصائيات الزمنية.

---

## 2. تقييمات ومراجعات الحلقات والمواسم المخصصة (`personalRating_`)

يتيح التطبيق تقييم المواسم أو الحلقات الفردية بشكل مستقل وحفظ تفاصيل دقيقة عنها.

* **نمط المفتاح في الملف:**
  * لتقييم حلقة: `personalRating_tv:<series_id>:s<season_number>:e<episode_number>` (مثال: `"personalRating_tv:224372:s1:e3"`)
  * لتقييم موسم: `personalRating_tv:<series_id>:s<season_number>` (مثال: `"personalRating_tv:40008:s2"`)
  * لتقييم حلقة داخل قائمة مخصصة معينة: `personalRating_<list_uuid>_tv:<series_id>:s<season_number>:e<episode_number>` (مثال: `"personalRating_868e3863-4e1c-447c-9b39-dedbb7b46197_tv:220102:s1:e5"`)
* **القيمة:** كائن JSON مرمز كنص يحتوي على تفاصيل التقييم:
  ```json
  {"rating": 9, "reviewed": false, "liked": true, "review": "نص المراجعة هنا...", "watchedDate": null}
  ```
* **مكان التعويض في الكود:**
  * يتم تحليل هذا الكائن البرمجي واستخدامه لعرض التقييم الخاص بكل حلقة أو موسم في [details.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/details.js) و [list.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/list.js).

---

## 3. التبويبات والقوائم المخصصة وعناصرها (`customTabs` & `customTabItems_`)

يتم حفظ هيكلية المجلدات والقوائم المخصصة التي ينشئها المستخدم لتصنيف محتواه.

### أ. هيكل القوائم والمجلدات (`customTabs`)
* **نمط المفتاح في الملف:** `customTabs`
* **القيمة:** مصفوفة JSON تحتوي على القوائم والمجلدات المخصصة ومعرفاتها الفريدة (UUID)، مثال:
  ```json
  [{"viewType":"cards","contentType":"episodes","tabName":"أفضل الحلقات","details":{...},"id":"7f993dc8-2310-42a8-9b65-b8870b414e49","type":"list","parentId":null}, ...]
  ```
* **مكان التعويض في الكود:**
  * يُدار بالكامل بواسطة كائن `customTabsManager` في [profile.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/profile.js) لعرض تبويبات التصفح وقوائم المستخدم.

### ب. عناصر القائمة المخصصة (`customTabItems_`)
* **نمط المفتاح في الملف:** `customTabItems_<list_uuid>`
* **القيمة:** مصفوفة من المعرفات النصية للأعمال المضافة للقائمة (غير موجودة مباشرة بالملف المرفق ولكن الكود يستدعيها ديناميكياً باستخدام الـ `id` لكل قائمة).
* **مكان التعويض في الكود:**
  * يتم استدعاؤه في [list.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/list.js) لعرض المحتوى التفصيلي للقائمة التي يفتحها المستخدم.

---

## 4. البوسترات وصور الغلاف المخصصة (`seriesPoster_` / `customSecondaryPoster_` / `listPoster_`)

يتيح النظام للمستخدم رفع روابط صور مخصصة (بوسترات) بديلة للبوسترات الرسمية المسترجعة من TMDB.

### أ. بوستر المسلسل المخصص (`seriesPoster_`)
* **نمط المفتاح في الملف:** 
  * للمسلسل ككل: `seriesPoster_<id>` (مثال: `"seriesPoster_67178": "https://..."`)
  * للموسم: `seriesPoster_<id>_s<season>` (مثال: `"seriesPoster_40008_s2": "https://..."`)
  * للحلقة: `seriesPoster_<id>_s<season>_e<episode>` (مثال: `"seriesPoster_40008_s2_e13": "https://..."`)
* **مكان التعويض في الكود:**
  * تُستدعى بواسطة دالة `getCustomPosterForId` في [profile.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/profile.js) لاستبدال البوستر الافتراضي بصورة مخصصة في كل الواجهات.

### ب. البوستر البديل الثانوي المخصص (`customSecondaryPoster_`)
* **نمط المفتاح في الملف:** `customSecondaryPoster_tv:<id>:s<season>:e<episode>` (مثال: `"customSecondaryPoster_tv:224372:s1:e4"`)
* **مكان التعويض في الكود:**
  * يُستخدم كبديل لصور خلفية الحلقات أو الكروت في شبكة العرض.

### ج. بوستر مخصص لعنصر داخل قائمة محددة (`listPoster_` / `listSecondaryPoster_`)
* **نمط المفتاح في الملف:** `listSecondaryPoster_<list_uuid>_<type>:<id>:s<season>:e<episode>` (مثال: `"listSecondaryPoster_7f993dc8-2310-42a8-9b65-b8870b414e49_tv:60059:s6:e7"`)
* **مكان التعويض في الكود:**
  * يتم استخراجه بواسطة `customTabsManager.getCustomPosterForId` عندما يُطلب البوستر المخصص لقائمة تشغيل معينة.

### د. بوستر الممثل/الشخصية المخصص (`characterPoster_`)
* **نمط المفتاح في الملف:** `characterPoster_character:<actor_id>:<show_id>` (مثال: `"characterPoster_character:7062:1402"`)
* **مكان التعويض في الكود:**
  * يُستخدم لاستبدال صورة الممثل في كروت طاقم العمل بلقطة مخصصة من المسلسل.

### هـ. ذاكرة تخزين صور الممثلين المؤقتة من TVMaze (`tvmaze_person_image_`)
* **نمط المفتاح في الملف:** `tvmaze_person_image_<actor_id>_show_<show_id>` (مثال: `"tvmaze_person_image_17859_show_1380291": "none"`)
* **القيمة:** رابط الصورة أو القيمة `"none"`.
* **مكان التعويض في الكود:**
  * كاش محلي يُخزن فيه الصور البديلة المستخرجة من خوادم TVMaze عند تعذر جلبها من TMDB لضمان عدم تكرار طلبات API. يُنظف تلقائياً عند تغيير الإصدار بالتحقق من مفتاح الحذف المهاجر `"tvmaze_person_image_cleared_v3": "true"`.

---

## 5. محرك الإشعارات وآليات الإغلاق المزدوج وحالة المتابعة

يحتوي ملف النسخ الاحتياطي على مفاتيح هامة للتحكم بآلية وجدولة التنبيهات.

### أ. الاشتراكات النشطة في التنبيهات (`notification_subscriptions`)
* **نمط المفتاح في الملف:** `notification_subscriptions`
* **القيمة:** كائن JSON يحتوي على كافة الاشتراكات النشطة في المسلسلات والأفلام ومعلوماتها وآخر حلقة معروفة:
  ```json
  {"tv_76479": {"id": "76479", "name": "الرفاق", "type": "tv", "poster_path": "/mzKEIivbHlJu2gj8apRdmIUaN43.jpg", "last_known_season": 5, "last_known_episode": "S5E8", "subscribed_at": "2026-04-10T20:12:26.031Z", "notify_new_season": true, "notify_new_episodes": true}, ...}
  ```
* **مكان التعويض في الكود:**
  * يُستخدم في [notifications.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/notifications.js) لمقارنة الحلقات والمواسم المحلية مع بيانات API الجديدة وإرسال إشعارات للمستخدم عند توفر حلقة جديدة.

### ب. أقفال الأمان السحابية للتنبيهات لمنع التكرار (`notif_lock_shared_`)
* **نمط المفتاح في الملف:** 
  * `notif_lock_shared_trending_movie_sa_<id>_<date>`
  * `notif_lock_shared_trending_tv_sa_<id>_<date>`
  * `notif_lock_shared_discovery_<date>`
  * `notif_lock_shared_badge_unlock_<badge_name_or_timestamp>`
  * `notif_lock_shared_person_work_<person_id>_<media_id>`
  * `notif_lock_shared_status_change_<show_id>_<status>`
  * `notif_lock_shared_new_episodes_<show_id>_S<season>E<episode>`
  * `notif_lock_shared_countdown_<show_id>_S<season>E<episode>_24h`
  * `notif_lock_shared_streaming_<show_id>_<platform_name>`
  * `notif_lock_shared_smart_recommend_<id1>_<id2>`
* **القيمة:** الطابع الزمني بالملي ثانية (`timestamp`).
* **مكان التعويض في الكود:**
  * تُستخدم في دالة `acquireNotificationLock(id)` في [notifications.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/notifications.js) لحظر التنبيهات المكررة وضمان عدم إرسال إشعارات متعددة لنفس الحدث خلال فترة زمنية قصيرة.

### ج. فحص حالة المسلسلات المشاهدة سلبياً (`passive_last_season_`)
* **نمط المفتاح في الملف:** `passive_last_season_<show_id>` (مثال: `"passive_last_season_87108": "1"`)
* **القيمة:** رقم آخر موسم للمسلسل الذي قام المستخدم بإنهاء مشاهدته سابقاً.
* **مكان التعويض في الكود:**
  * يُستخدم في دالة `checkPassiveWatchedSeries()` في [notifications.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/notifications.js). تهدف هذه الميزة لفحص المسلسلات التي شاهدها المستخدم سابقاً بشكل سلبي (دون تفعيل جرس التنبيه) وإبلاغه إذا صدر لها مواسم جديدة لاحقاً.

---

## 6. إعدادات الحساب الشخصي والأمان والمظهر

تتضمن هذه الإعدادات الحالة الأمنية للحساب السحابي وتخصيص الواجهات.

* **`_profile`:** (مثال: السطور 934-939). يحتوي على اسم المستخدم السحابي (`username`) وهاش كلمة المرور (`passwordHash`) ورابط الصورة الشخصية (`profileImage`). يُقرأ في [database.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/database.js) للتحقق من هوية المستخدم عند تسجيل الدخول أو تحديث حسابه السحابي.
* **`cloud_password_hash`:** تشفير SHA-256 لكلمة مرور السحابة للتحقق المحلي السريع.
* **`profile_cover`:** (مثال: السطر 196). كود لون الخلفية أو رابط الصورة المستخدمة لغلاف الملف الشخصي في [profile.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/profile.js) عبر دالة `applyCover(val)`.
* **`personalRatingScale`:** (مثال: السطر 809). مقياس التقييم المعتمد (5 أو 10 نجوم). يُقرأ في صفحات القوائم والتفاصيل لتكييف واجهة التقييم.
* **`animationsEnabled`:** خيار تفعيل أو إلغاء الحركات والانتقالات الجمالية في الموقع، ويُتحكم به عبر ملف [animations.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/animations.js).
* **`posterLanguage`:** لغة البوسترات والصور الافتراضية المفضلة للمستخدم (العربية `'ar'` أو الإنجليزية `'en'`). تُدار في [config.js](file:///c:/Users/ammar/Documents/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/website/js/config.js).

---

## 7. بيانات قديمة أو خارجية (Legacy / External Data)

* **`gd_token_expiry`:** طابع زمني لانتهاء صلاحية توكن جوجل درايف. وهو مفتاح قديم يعود إلى نظام النسخ الاحتياطي عبر Google Drive السابق قبل الانتقال التام إلى خادم تليجرام السحابي الآمن.
* **`exams_v2_visited`:** تخزين حالة زيارة روابط استبيانات أو اختبارات خارجية. ليس له كود تعويضي نشط حالياً في المشروع.
