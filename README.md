# TVTracker 🎬

[[BUILD_PLAN.md]] — خطة البناء المعتمدة لهذا المستودع.

تطبيق Android أصلي (Kotlin + Jetpack Compose + Material 3) لتتبّع وتقييم الأفلام والمسلسلات، عربي RTL أولاً، مع نسخ احتياطي سحابي عبر بوت تيليغرام — نسخة أصلية من [tvt-web](https://github.com/ammar-alfifi/tvt-web).

**حالة التنفيذ:** المرحلة 0 (إعادة التسمية وتنظيف القالب) — جارية.

## البنية

```
app/                 ← com.alfifi.tvtracker — MainActivity + Navigation 3 + DI
core/
  common/            ← Result، DataStore، امتدادات
  domain/            ← نماذج المجال + واجهات المستودعات (استُبدلت تدريجياً في المرحلة 1)
  network/           ← Retrofit/OkHttp — الأساس للوسيط https://shownow.pages.dev/api
  data/              ← repositories (يُبنى في المرحلة 1)
  ui/                ← ثيم M3 مشترك + حالات الشاشة
  testing/           ← قواعد الاختبار المشتركة
features/
  products/          ← عينة القالب (تُستبدل بميزة التصفح في المرحلة 2)
```

## أوامر

```bash
./gradlew help          # فحص الإعداد
./gradlew :app:assembleDebug
./gradlew detekt
./gradlew testDebugUnitTest
```

> Requires JDK 17+ (configured via `org.gradle.java.home` in `local.properties`, not committed).
> Requires Android SDK at `sdk.dir` (via `local.properties`).

## License

MIT — carried over from MVVMTemplate.
