<div align="center">
  <img src="docs/play/icon-512.png" width="110" alt="أيقونة مُتتبِّع المشاهدة">

  # مُتتبِّع المشاهدة

  تطبيق أندرويد شخصي لمتابعة الأفلام والمسلسلات: مكتبتك وقوائمك وتقييماتك وسجل مشاهدتك، مع إشعارات الحلقات الجديدة ونسخة احتياطية اختيارية على تيليغرام. عربي أولًا، يعمل دون اتصال، وبلا إعلانات أو أدوات تتبّع.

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

مُتتبِّع المشاهدة تطبيق أندرويد أصلي (Kotlin + Jetpack Compose + Material 3) يدور حول مكتبتك أنت لا حول الإعلانات. يجمع قوائمك وتقييماتك ومتابعة حلقاتك في مكان واحد، بواجهة عربية RTL أولًا تعمل بلا اتصال. النسخة الويب القديمة ليست جزءًا من المشروع.

## أبرز المزايا

- **مكتبتي:** قوائم مخصّصة بمجلدات وترتيب بالسحب وأوضاع عرض متعددة، وقوائم ذكية تتحدّث تلقائيًا حسب قواعدك.
- **الاستكشاف:** الأفلام والمسلسلات الرائجة والأحدث والأكثر انتظارًا، والبحث والتصفية حسب التصنيفات.
- **التقييمات:** تقييم بالنجوم، أعجبني، مراجعة قصيرة، وحالة مشاهدة لكل عمل.
- **الحلقات:** علّم حلقة أو موسمًا كاملًا كمشاهدة، وسجّل تاريخ المشاهدة.
- **الإشعارات:** اشترك في مسلسل لتصلك إشعارات الحلقات الجديدة، مع ساعات الهدوء والحد اليومي.
- **نسخة احتياطية اختيارية:** اربط الحساب بحساب تيليغرام خاص بك؛ تُحفظ نسختك في قناتك ولا يحتفظ أي وسيط ببياناتك. كلمة المرور لا تُخزَّن أبدًا.
- **بلا اتصال:** مكتبتك وقوائمك وصور الأعمال المحفوظة تُقرأ من الجهاز. الاستكشاف والبحث يحتاجان الاتصال.
- **خصوصية:** لا تحليلات، ولا إعلانات، ولا أدوات تتبّع، ولا صلاحيات لا تحتاجها.

## صور من التطبيق

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/explore/07-merged-feed-4-tabs.png" width="220" alt="شاشة استكشف"><br>استكشف</td>
    <td align="center"><img src="docs/screenshots/explore/13-movies-sections-correct.png" width="220" alt="أقسام الأفلام"><br>الأحدث والأكثر انتظارًا</td>
  </tr>
</table>

## الخصوصية

لا يجمع التطبيق بياناتك ولا يرسلها إلى المطوّر. التفاصيل الكاملة في [سياسة الخصوصية](docs/play/privacy-policy-ar.md).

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

### الإصدار

التوقيع خارج المستودع عبر `keystore.properties` المستبعد أو متغيرات `TVT_KEYSTORE`/`TVT_KEYSTORE_PASSWORD`/`TVT_KEY_ALIAS`/`TVT_KEY_PASSWORD`.
`versionName`/`versionCode` المصدر الوحيد لهما `app/build.gradle.kts` (يُرفع `versionCode` يدويًا بشكل رتيب مع كل إصدار). `bundleRelease` يفشل صريحًا إن غاب التوقيع.

```bash
./gradlew :app:bundleRelease
# outputs/bundle/release/app-release.aab + outputs/mapping/release/mapping.txt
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
  network/           ← Retrofit/OkHttp عبر وسيط shownow.pages.dev/api
  database/          ← Room (كيانات + DAOs + ترحيل + مخططات JSON)
  data/              ← تنفيذ المستودعات + الإثراء + قراءة نسخ قديمة
  ui/                ← نظام التصميم M3 + المكوّنات المشتركة
  notifications/     ← الجدولة والتسليم والعمال
  sync/              ← النسخ السحابي المشفّر على الجهاز (تيليغرام عبر وسيطك) والفهرس والجلسة
  testing/           ← قواعد وfixtures
feature/             ← browse · details · library · explore · notifications · profile · auth · settings
```

### License

MIT — انظر `LICENSE`. خط IBM Plex Sans Arabic تحت `LICENSE-IBM-Plex-Sans-Arabic.txt`.
