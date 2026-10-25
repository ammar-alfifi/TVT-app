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
  library/           ← مكتبتي: watchlist/watched/ratings + القوائم المخصّصة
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
```

> Requires JDK 17+ (`org.gradle.java.home` في `local.properties`) · Android SDK (`sdk.dir`).

---

## سياسة التوثيق

**لا وثيقة في هذا المستودع تصف ما نُفِّذ.** ما نُفِّذ = الكود + تاريخ Git.

| الملف | ما فيه |
|---|---|
| [`docs/PLAN.md`](docs/PLAN.md) | **الوثيقة الوحيدة** — الطريق إلى v1.0، عقد المزامنة، القرارات المعلّقة |
| `docs/screenshots/` | دليل بصري للتحقق |

**قاعدة الإغلاق:** عند اكتمال بند، يُحذف من `docs/PLAN.md` في نفس الجلسة.
لا تُنشأ وثيقة تصف ماضٍ — Git يحفظه.

---

## License

MIT — carried over from MVVMTemplate.
