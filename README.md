<div align="center">
  <img src="docs/play/icon-512.png" width="110" alt="أيقونة مُتتبِّع المشاهدة">

  # مُتتبِّع المشاهدة

  تطبيق أندرويد شخصي لمتابعة الأفلام والمسلسلات والأنمي: مكتبتك وقوائمك وتقييماتك وسجل مشاهدتك، مع إشعارات إصدارات الحلقات والأفلام ونسخة احتياطية اختيارية مشفّرة على Google Drive. عربي أولًا، يعمل دون اتصال، وبلا إعلانات أو أدوات تتبّع.

  [![تنزيل التطبيق APK](https://img.shields.io/badge/%D8%AA%D9%86%D8%B2%D9%8A%D9%84%20%D8%A7%D9%84%D8%AA%D8%B7%D8%A8%D9%8A%D9%82%20APK-2ea44f?style=for-the-badge&logo=android&logoColor=white)](https://github.com/ammar-alfifi/TVT-app/releases/latest)
  [![كل الإصدارات](https://img.shields.io/badge/%D9%83%D9%84%20%D8%A7%D9%84%D8%A5%D8%B5%D8%AF%D8%A7%D8%B1%D8%A7%D8%AA-1f6feb?style=for-the-badge)](https://github.com/ammar-alfifi/TVT-app/releases)

  يتطلب أندرويد 7.0 (API 24) أو أحدث
</div>

## التنزيل والتثبيت

1. اضغط زر **تنزيل التطبيق APK** أعلاه؛ يفتح أحدث إصدار على GitHub.
2. نزّل الملف المنتهي بـ `.apk` (اسمه بالشكل `TVT-<الإصدار>-<البناء>.apk`).
3. على الجهاز افتح الملف، واسمح بالتثبيت من هذا المصدر إن طُلب منك.
4. إن كان إصدار أقدم مثبّتًا لديك فالتثبيت فوقه مباشر ويحافظ على بياناتك.

ملفات `.aab` مخصصة لمتجر Play ولا تُثبَّت مباشرة. التوزيع الحالي عبر إصدارات GitHub فقط.

## ما هو التطبيق؟

مُتتبِّع المشاهدة تطبيق أندرويد أصلي (Kotlin + Jetpack Compose + Material 3) يدور حول مكتبتك أنت لا حول الإعلانات. يجمع قوائمك وتقييماتك ومتابعة حلقاتك في مكان واحد، بواجهة عربية RTL أولًا تعمل بلا اتصال. نسخة الويب القديمة خارج نطاق هذا المستودع ولا تُطوَّر فيه.

## أبرز المزايا

- **مكتبتي:** قوائم مخصّصة بمجلدات وترتيب بالسحب وأوضاع عرض متعددة، وقوائم ذكية تتحدّث تلقائيًا حسب قواعدك.
- **الاستكشاف:** الأفلام والمسلسلات والأنمي: الرائج، والأكثر انتظارًا، وأشهر الأعمال، والأعلى تقييمًا، مع البحث والتصفية حسب التصنيفات.
- **التقييمات:** تقييم بالنجوم، أعجبني، مراجعة قصيرة، وحالة مشاهدة لكل عمل.
- **الحلقات:** علّم حلقة أو موسمًا كاملًا كمشاهدة، وسجّل تاريخ المشاهدة.
- **الإشعارات:** فعّل الإشعارات لتصلك إشعارات الحلقات الجديدة للمسلسلات التي شاهدت منها حلقات، وإصدارات الأفلام في قائمة الانتظار أو المسجّلة كمشاهدة، واختر وقت الإرسال: عند الإصدار أو قبل 30 أو 60 أو 180 دقيقة.
- **نسخة احتياطية محلية:** صدّر نسخة كاملة إلى ملف على جهازك، أو استورد ملف نسخة (الاستيراد يضيف ما في الملف ولا يحذف الموجود).
- **نسخة احتياطية مشفّرة اختيارية:** اربط حساب Google Drive؛ تُشفَّر نسختك على جهازك بعبارة مرور مستقلة قبل رفعها إلى مجلد خاص في Google Drive، ولا تُرسَل عبارة المرور ولا تُخزَّن، ولا يستطيع المطوّر قراءة محتواها. فقدان عبارة المرور يعني عدم إمكانية فتح النسخة.
- **بلا اتصال:** مكتبتك وقوائمك وصور الأعمال المحفوظة تُقرأ من الجهاز. الاستكشاف والبحث يحتاجان الاتصال.
- **خصوصية:** لا تحليلات، ولا إعلانات، ولا أدوات تتبّع، ولا صلاحيات لا تحتاجها.

## الخصوصية

لا تحليلات ولا إعلانات ولا أدوات تتبّع. تفاصيل ما يُخزَّن على الجهاز وما يُرسَل عند استخدام الحساب الاختياري في [سياسة الخصوصية](docs/play/privacy-policy-ar.md).

## للمطوّرين

هذا القسم لمن يبني التطبيق أو يطوّره. أما المستخدم فيكفيه زر التنزيل أعلاه.

### التشغيل والبناء

المتطلبات: JDK 21 (`JAVA_HOME=$HOME/.local/share/jdk/current`) وAndroid SDK (`ANDROID_HOME` أو `sdk.dir` في `local.properties`). متغيرات البيئة إلزامية في **كل** أمر Gradle (بدون `LC_ALL` يفشل KSP في `TvDatabase_Impl`):

```bash
LC_ALL=C.UTF-8 JAVA_HOME=$HOME/.local/share/jdk/current ANDROID_HOME=$HOME/Android/Sdk \
  ./gradlew :app:assembleDebug

# البوابة الكاملة (مرة واحدة في نهاية البطاقة)
LC_ALL=C.UTF-8 JAVA_HOME=$HOME/.local/share/jdk/current ANDROID_HOME=$HOME/Android/Sdk \
  ./gradlew detekt testDebugUnitTest :app:assembleDebug

# حلقة سريعة لوحدة
LC_ALL=C.UTF-8 JAVA_HOME=$HOME/.local/share/jdk/current ANDROID_HOME=$HOME/Android/Sdk \
  ./gradlew :feature:x:compileDebugKotlin :feature:x:testDebugUnitTest --tests "*SomethingTest*"
```

المحاكي: `scripts/emu.sh smoke|notify|sides|androidtest|...` (الدليل في `docs/EMULATOR.md`).
اختبارات الوحدة والجهاز وdetekt وlint كما في `AGENTS.md`.

**إعداد Google OAuth (خارج Git):** أنشئ ملف `google-oauth.properties` غير متتبَّع في جذر المستودع (أو متغيرات
`TVT_GOOGLE_CLIENT_ID_DEBUG` / `TVT_GOOGLE_CLIENT_ID_RELEASE` / `TVT_GOOGLE_REDIRECT_URI_DEBUG` / `_RELEASE`):

```properties
clientIdDebug=...apps.googleusercontent.com
clientIdRelease=...apps.googleusercontent.com
# إن حُذف السطران التاليان يشتقهما Gradle تلقائيًا بصيغة Google العكسية من Client ID:
redirectUriDebug=com.googleusercontent.apps.<debug-client-id-prefix>:/oauth2redirect
redirectUriRelease=com.googleusercontent.apps.<release-client-id-prefix>:/oauth2redirect
```

في Google Cloud: فعّل Google Drive API، وأنشئ **Android OAuth Client IDs** للحزمتين
`com.alfifi.tvtracker.debug` (بصمة SHA-1 لـdebug) و`com.alfifi.tvtracker` (بصمة SHA-1 للإصدار)، ثم افتح
**Advanced settings** لكل عميل وفعّل **Enable custom URI scheme**؛ لأن Google يعطّل الـcustom scheme
افتراضيًا لعميل Android ويرفض الطلب بـ`invalid_request`. صيغة redirect هي
`com.googleusercontent.apps.<client-id-prefix>:/oauth2redirect` (وليست scheme الحزمة).

لا client secret ولا API key في التطبيق أو المستودع؛ النطاق `drive.file` مع `openid email` فقط. الرفع
والاستعادة والروابط العامة والاختبار على المحاكي تحتاج حساب اختبار حقيقيًا (غير متوفر في المستودع).

### الإصدار

التوقيع خارج المستودع عبر `keystore.properties` المستبعد أو متغيرات `TVT_KEYSTORE`/`TVT_KEYSTORE_PASSWORD`/`TVT_KEY_ALIAS`/`TVT_KEY_PASSWORD`.
`versionName`/`versionCode` المصدر الوحيد لهما `app/build.gradle.kts` (يُرفع `versionCode` يدويًا بشكل رتيب مع كل إصدار). `bundleRelease` يفشل صريحًا إن غاب التوقيع.

```bash
./gradlew :app:bundleRelease
# app/build/outputs/bundle/release/app-release.aab + app/build/outputs/mapping/release/mapping.txt
```

أصول المتجر ومسودات سياسة الخصوصية في `docs/play/` (تُحدَّث قبل أي نشر).

### التوثيق الملزم

| الملف | ما فيه |
|---|---|
| [`AGENTS.md`](AGENTS.md) | قواعد الوكيل والبوابات وحدود التعديل |
| [`docs/PLAN.md`](docs/PLAN.md) | ثوابت، ديون الإطلاق، قرارات معلّقة، مصادر قانونية |
| [`docs/DESIGN_SYSTEM.md`](docs/DESIGN_SYSTEM.md) | التوكنات والتكوين والحالات وRTL |
| [`docs/TERMS.md`](docs/TERMS.md) | قاموس المصطلحات (يحرسه `TerminologyTest`) |
| [`docs/EMULATOR.md`](docs/EMULATOR.md) | تشغيل المحاكي وإثبات الواجهة |
| [`docs/plans/SPOILER_PROTECTION.md`](docs/plans/SPOILER_PROTECTION.md) | عقد حماية الحرق والمتبقي منها |
| [`docs/plans/NOTIFICATIONS.md`](docs/plans/NOTIFICATIONS.md) | عقد الإشعارات الحالي |
| [`docs/RECOMMENDATIONS.md`](docs/RECOMMENDATIONS.md) | عتبات «مختار لك» (يحرسها `RecommendationPolicyTest`) |

**سياسة الوثائق:** ما نُفِّذ = الكود + `git log`. لا تُضاف وثيقة تصف الماضي، والوثائق التاريخية المحذوفة محفوظة في Git. البند المنغلق يُحذف من `docs/PLAN.md` في جلسته. أسماء مثل `MODIFICATIONS` / `ANIME_SUPPORT` / `LISTS_REFERENCE_PROJECTS` في تعليقات الكود القديمة أسماء تاريخية لا ملفات حالية.

### البنية

```
app/                 ← MainActivity + Navigation 3 + DI + Deep links
core/
  common/ domain/    ← النماذج والعقود + DataStore/Result/امتدادات
  network/           ← Retrofit/OkHttp عبر وسيط shownow.pages.dev/api (وCinemeta المباشر بلا مفتاح) وعميل Google OAuth/Drive مباشر بلا كاش أو تسجيل أسرار
  database/          ← Room (كيانات + DAOs + ترحيل + مخططات JSON)
  data/              ← تنفيذ المستودعات + الإثراء + قراءة نسخ قديمة
  ui/                ← نظام التصميم M3 + المكوّنات المشتركة
  notifications/     ← الجدولة والتسليم والعمال
  sync/              ← النسخ المشفّر على Google Drive (OAuth PKCE، v3، ملفات المشاركة، الجلسة المشفّرة)
  testing/           ← قواعد وfixtures
feature/             ← browse · details · library · explore · notifications · profile · auth · settings
```

### License

MIT — انظر `LICENSE`. خط IBM Plex Sans Arabic تحت `LICENSE-IBM-Plex-Sans-Arabic.txt`.
