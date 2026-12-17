# TVTracker / مُتتبِّع المشاهدة

تطبيق Android أصلي (Kotlin + Jetpack Compose + Material 3) لتتبّع الأفلام والمسلسلات وتقييمها:
مكتبة وقوائم ذكية، متابعة حلقات، تقييمات، إشعارات إصدارات، ونسخ احتياطي محلي/سحابي اختياري.
عربي RTL أولًا وأوفلاين أولًا؛ نسخة الويب القديمة **ليست جزءًا من المشروع** ولا تُشترط توافقيتها.

## التشغيل

المتطلبات: JDK 21 (`JAVA_HOME=$HOME/.local/share/jdk/current`) وAndroid SDK (`ANDROID_HOME` أو
`sdk.dir` في `local.properties`). متغيرات البيئة إلزامية في **كل** أمر Gradle (بدون `LC_ALL`
يفشل KSP في `TvDatabase_Impl`):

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

## الإصدار

التوقيع خارج المستودع عبر `keystore.properties` المستبعد أو متغيرات
`TVT_KEYSTORE`/`TVT_KEYSTORE_PASSWORD`/`TVT_KEY_ALIAS`/`TVT_KEY_PASSWORD`.
`versionName`/`versionCode` المصدر الوحيد لهما `app/build.gradle.kts` (يُرفع `versionCode` يدويًا
بشكل رتيب مع كل إصدار). `bundleRelease` يفشل صريحًا إن غاب التوقيع.

```bash
./gradlew :app:bundleRelease
# outputs/bundle/release/app-release.aab + outputs/mapping/release/mapping.txt
```

أصول المتجر ومسودات سياسة الخصوصية في `docs/play/` (تُحدَّث قبل أي نشر).

## التوثيق الملزم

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

**سياسة الوثائق:** ما نُفِّذ = الكود + `git log`. لا تُضاف وثيقة تصف الماضي، والوثائق التاريخية
المحذوفة محفوظة في Git. البند المنغلق يُحذف من `docs/PLAN.md` في جلسته. أسماء مثل `MODIFICATIONS` /
`ANIME_SUPPORT` / `LISTS_REFERENCE_PROJECTS` في تعليقات الكود القديمة أسماء تاريخية لا ملفات حالية.

## البنية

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

## License

MIT — انظر `LICENSE`. خط IBM Plex Sans Arabic تحت `LICENSE-IBM-Plex-Sans-Arabic.txt`.
