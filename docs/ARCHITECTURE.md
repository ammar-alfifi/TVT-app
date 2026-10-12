# TVTracker — Architecture (living doc)

> يُملأ مع كل مرحلة من BUILD_PLAN.md — للميزات والقرارات انظر BUILD_PLAN.md.

## Layers

- `app` — Navigation 3 + Scaffold + DI تجميع
- `core/domain` — نماذج + واجهات مستودعات
- `core/network` — وسيط https://shownow.pages.dev/api (لا مفاتيح داخل التطبيق)
- `core/database` (قادم في المرحلة 1) — Room 3
- `core/data` — مستودعات لتعاملات
- `core/ui` — ثيم M3 + مكونات مشتركة

## Navigation (Nav3)

```kotlin
@Serializable sealed interface TvKey : NavKey
```

## Package

`com.alfifi.tvtracker.*` عبر جميع الوحدات.
