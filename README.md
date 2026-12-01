# TVTracker 🎬

تطبيق Android أصلي (Kotlin + Jetpack Compose + Material 3) لتتبّع الأفلام والمسلسلات وتقييمها،
عربي RTL أولاً، أوفلاين أولاً — نسخة أصلية من [tvt-web](https://github.com/ammar-alfifi/tvt-web).

**الحالة:** الشاشات الأساسية منفَّذة (استكشاف · تفاصيل · مكتبة وقوائم · ملف شخصي وشارات · إشعارات).
المتبقي حتى v1.0 المنشورة: ربط الحساب بمستودع تيليغرام · الإعدادات · الجاهزية للنشر — في
[`docs/PLAN.md`](docs/PLAN.md).

---

## البنية

```
app/                 ← MainActivity + Navigation 3 + DI + Deep links
core/
  common/            ← Result، DataStore، امتدادات
  domain/            ← نماذج المجال + واجهات المستودعات
  network/           ← Retrofit/OkHttp — الوسيط https://shownow.pages.dev/api
  database/          ← Room (kيانات + DAOs + ترحيل)
  data/              ← تنفيذ المستودعات + WebImport + الإثراء + الم碼َرات
  ui/                ← نظام التصميم M3 (TvTrackerTheme) + المكوّنات المشتركة
  testing/           ← القواعد والـfixtures المشتركة
feature/
  browse/            ← استكشف
  details/           ← التفاصيل
  library/           ← مكتبتي: متابعة المشاهدة + القوائم المثبّتة (المشاهدة/تمت المشاهدة/التقييمات) والقوائم المخصّصة
  notifications/     ← الإشعارات
  profile/           ← حسابي والشارات
  explore/           ← شاشة الاستكشاف (Monitored)
```

## أوامر

```bash
./gradlew help                # فحص الإعداد
./gradlew :app:assembleDebug  # بناء
./gradlew detekt              # فحص الجودة
./gradlew testDebugUnitTest   # اختبارات الوحدة

scripts/emu.sh smoke          # تشغيل التطبيق والتحقق منه على محاكي tvt35 (docs/EMULATOR.md)
scripts/emu.sh notify         # إثبات وصول إشعار حقيقي (سطر NotificationRecord من dumpsys)
scripts/emu.sh androidtest    # اختبارات الأجهزة (androidTest) على المحاكي
```

> Requires JDK 17+ (`org.gradle.java.home` في `local.properties`) · Android SDK (`sdk.dir`).

### بناء الإصدار الموقّع

التوقيع لا يعيش في المستودع. أنشئ `keystore.properties` في الجذر (مستبعد من git):

```properties
storeFile=/absolute/path/to/release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

أو استخدم متغيرات `TVT_KEYSTORE` · `TVT_KEYSTORE_PASSWORD` · `TVT_KEY_ALIAS` · `TVT_KEY_PASSWORD`
في CI. غيابها يُفشل `bundleRelease` صريحًا بدل إنتاج حزمة غير موقّعة.

```bash
./gradlew :app:bundleRelease   # app/build/outputs/bundle/release/app-release.aab
```

`versionCode` يُشتق من `versionName` بقاعدة `MAJOR*10000 + MINOR*100 + PATCH`، و`mapping.txt`
يُنشر مع كل إصدار من `app/build/outputs/mapping/release/`. نصوص المتجر وبيانات السلامة
في `docs/play/`.

---

## سياسة التوثيق

**لا وثيقة في هذا المستودع تصف ما نُفِّذ.** ما نُفِّذ = الكود + تاريخ Git.

| الملف | ما فيه |
|---|---|
| [`docs/PLAN.md`](docs/PLAN.md) | **وثيقة الطريق** — الطريق إلى v1.0، عقد المزامنة، القرارات المعلّقة |
| [`docs/DESIGN_SYSTEM.md`](docs/DESIGN_SYSTEM.md) | قواعد الشكل الملزمة: التوكنات، الأدوار الدلالية، الحالات، RTL |
| [`docs/TERMS.md`](docs/TERMS.md) | قاموس المصطلحات الملزم لكل نص يراه المستخدم |
| `docs/screenshots/` | دليل بصري للتحقق |

**قاعدة الإغلاق:** عند اكتمال بند، يُحذف من `docs/PLAN.md` في نفس الجلسة.
لا تُنشأ وثيقة تصف ماضٍ — Git يحفظه.

---

## License

MIT — carried over from MVVMTemplate.
