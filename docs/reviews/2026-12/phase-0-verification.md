# Phase 0 Verification — Suspected Items (read-only)

Scope: code inspection only (no Gradle, no fixes, no device run) on branch
`chore/review-phase-0-1`. Verdicts: **CONFIRMED** = the defect path is present in
code by construction; **NEEDS DEVICE** = code shows no guard, but actual
on-device/server behaviour decides impact; **NOT REPRODUCED** = code path absent.

| # | Item | Verdict | Evidence (file:line) | Fix direction (one line) |
|---|------|---------|----------------------|--------------------------|
| 1 | Orphan `custom_list_items` rows pollute the smart-list catalog | **CONFIRMED** (code) | `SmartListQuery.kt:63` selects `FROM custom_list_items` with no `EXISTS`/`JOIN` guard on `custom_lists`; `CustomListEntity.kt:98-106` declares no `foreignKeys` (the four Smart tables use CASCADE, this one does not); the only protection is manual ordering in `LibraryRepositoryImpl.kt:511-516` (`deleteItemsOfList` before `deleteList` inside one transaction). Any path that bypasses that ordering (direct DAO delete, corrupt/restored DB) leaves orphans that `sources()` then treats as legitimate works. Normal UI delete is safe. | Phase 2: add FK CASCADE via a rebuild migration (database change — out of Phase 1 limits), or filter orphans with an `EXISTS` guard in `sources()`. |
| 2 | Shared HTTP cache may persist Telegram backup documents on disk | **CONFIRMED** (no client-side guard) / **NEEDS DEVICE** (actual persistence) | One `OkHttpClient` for everything carries `.cache(Cache(cacheDir/http_cache, 25MB))` at `BaseHttpClient.kt:46`, wired into Retrofit at `BaseRetrofit.kt:13,20`; the document download is a plain `@Streaming GET` at `TelegramFileApi.kt:16-18` consumed at `TelegramGateway.kt:124-125` through that same client. No `no-store`/`Cache-Control` interceptor exists anywhere in `core:network`/`core:sync` (grep: only a comment in `DbModels.kt:43`), and logout-side cache eviction does not exist (only the session preferences are removed). Whether a given response is actually stored depends on the proxy's `Cache-Control`/validator headers, which are outside this repo. | Phase 2: dedicated no-cache client (or `no-store` interceptor) for Telegram paths, and evict `http_cache` on logout/account switch; confirm against proxy headers on a device. |
| 3 | `SearchViewModel` DataStore IO failures crash the screen | **CONFIRMED** (code path) | `SearchViewModel.kt:75` `viewModelScope.launch { mutableHistory.value = preferences.searchHistory.first() }` and `:115` `viewModelScope.launch { mutableHistory.value = preferences.addSearchTerm(term) }` are bare launches with no `try`/`runCatchingCancellable`, in the same file that guards the sibling collector at `:60-71` and uses `runCatchingCancellable` at `:143`. A DataStore `IOException`/corruption from `first()`/`edit{}` escapes as an uncaught exception in `viewModelScope`. Triggering requires a corrupt/full DataStore file, hence device confirmation for frequency, not for the missing guard. | Wrap both launches in `runCatchingCancellable`, updating history only on success — same pattern already used at `:143` and in `BrowseViewModel`. |
| 4 | MediaViewer adjacent page autoplays a hidden video | **CONFIRMED** (code) / **NEEDS DEVICE** (audible autoplay) | `MediaViewer.kt:266` `HorizontalPager` is created with no `beyondViewportPageCount`, so the default (±1 page) is composed off-screen; every `MediaEntry.Video` page runs `VideoPlayer`, whose `AndroidView` factory (`:407-441`) sets `mediaPlaybackRequiresUserGesture=false` (`:416`) and immediately `loadDataWithBaseURL(...)` (`:435`) an embed built with `autoplay=1` (`:574`, `allow="autoplay…"` at `:464`). Opening an image adjacent to a video therefore loads (and likely starts) the hidden player's WebView. Whether the embed produces audible playback while off-screen is platform/YouTube-policy dependent. Secondary: `DisposableEffect(Unit)` at `:396` is not keyed to `item.key`. | Gate the WebView load on `pagerState.currentPage == page` (and/or pass `beyondViewportPageCount = 0` for video pages); key disposal by video identity. |
| 5 | Notification to a user-blocked channel is marked `POSTED` and lost forever | **CONFIRMED** (code) | `NotificationPoster.kt:104` treats `runCatching { manager.notify(...) }.isSuccess` as delivery success and returns the channel; `NotificationManager.notify` is void and returns normally even when the channel importance is `IMPORTANCE_NONE`. There is no channel-importance check anywhere (grep: `importance`/`getNotificationChannel` appear only at channel creation, `NotificationChannels.kt:33`; the app-level `areNotificationsEnabled()` at `NotificationPermissions.kt:32` does not cover per-channel blocking). `DeliveryWorker.kt:44-46` then calls `markDelivered`, writing `DeliveryStatus.POSTED` (`NotificationStore.kt:101-104`), and POSTED events are excluded from re-selection (`NotificationPreferences.kt:27`). | Before posting, check `getNotificationChannel(id).importance != IMPORTANCE_NONE` (treat blocked as not-delivered/failed so it can surface in UI), and/or expose channel-blocked state instead of silently consuming the event. |
| 6 | "Check now" runs (network scan + event insertion) with the master switch OFF | **CONFIRMED** (code) | The button is enabled whenever not busy, regardless of `state.enabled`: `NotificationsRoute.kt:256` (`enabled = !busy`), in contrast to the delivery-time rows gated at `:201`. `NotificationsViewModel.kt:122-127` `checkNow()` has no `enabled` guard and calls `schedule.runCheckNow()`; `WorkManagerNotificationSchedule.kt:58-68` enqueues `DiscoveryWorker` unconditionally; `DiscoveryWorker.kt:27` runs `repository.scan(...)` **before** re-reading preferences at `:35`, so the network scan and event insertion happen while disabled — only arming of delivery is gated (`:35-44`, and `sync()` cancelling work at `WorkManagerNotificationSchedule.kt:32-35`). Net effect: events accumulate silently while OFF and can arrive as a stale batch once the user re-enables. | Gate at the earliest layer: disable/hide "Check now" while `!enabled`, and early-return in `runCheckNow`/`DiscoveryWorker` when disabled (defense in depth). |

## Notes

- Items 1–6 are all code-confirmed as missing guards; none is rated on
  speculative server behaviour except #2, whose persistence additionally
  depends on proxy response headers outside this repo (hence the device note).
- No code was changed in Phase 0. Items whose fixes touch forbidden paths
  (database FK/migrations for #1; Telegram download path for #2) are deferred
  to Phase 2 recommendations in the final report, per the hard limits.

---

## إغلاق المرحلة 1 (Phase 1 closing — appended, report not rewritten)

### Full gate — documented green run

Owner clarification received: the "run once" rule governs *discovery*, not *closure*; a documented
green run after fixing own failures is required for delivery. The canonical gate was therefore
re-run once after the two Detekt fixes (narrowing the helper into its own file; wrapping test
arguments), with no scope expansion:

```
LC_ALL=C.UTF-8 JAVA_HOME=$HOME/.local/share/jdk/current ANDROID_HOME=$HOME/Android/Sdk \
  ./gradlew detekt testDebugUnitTest :app:assembleDebug
...
BUILD SUCCESSFUL in 2m 24s
563 actionable tasks: 287 executed, 33 from cache, 243 up-to-date
```

For the record: the first gate run of Phase 1 failed only on those two Detekt findings in files
this phase touched (`:app:detekt` TooManyFunctions after adding the navigation wrapper;
`:core:data:detekt` ArgumentListWrapping in the new ratings test). Both fixes were verified
locally (`:app:detekt :core:data:detekt` + affected tests, BUILD SUCCESSFUL) before this run.
No failure in untouched code appeared in either run.

Recorded decisions attached to this closing:

- **1.5 (CI JDK/locale):** aligning CI to JDK 21 + `LC_ALL=C.UTF-8` is a *deliberate concession*
  to the AGENTS KSP trap (without the locale, KSP emits Arabic-Indic digits and `TvDatabase_Impl`
  fails to compile) — not a courtesy to CI. `AGENTS.md` remains the legal reference; CI changed,
  the docs did not. (The original `chore(build)` commit message states the alignment; this entry
  and the closing commit record the reason explicitly, as requested.)
- **1.6 (coverage thresholds):** thresholds were **not** lowered or changed — `:core:data` stays
  `0.90` (webimport scope) and `:core:sync` stays `0.80`. The wiring `check -> verifyCoverage`
  already existed (verified by `--dry-run` task graph); the defect was that CI never ran `check`,
  so CI now runs `verifyCoverage` for both modules.
- **1.7 (dependency-analysis debt, declared now):** removal of the four `apply false` plugins was
  accepted with a time-box. **Debt declared in this document from 2026-12-14:** activate
  `dependency-analysis` in report-only (non-blocking) mode within at most two cycles, or the debt
  remains openly declared here until it is activated. No activation in this closing run.
- **1.10 (versionCode history):** verified already documented — `app/build.gradle.kts` carries the
  full drift history comment (10019 shipped as 1.0.7 through 10055 as 1.0.43, current 10056), so
  no edit was needed; README now states the manual monotonic policy instead of the false formula.
- **1.12 (architectural debt, declared):** screenshot/recording blocking lives on the navigation
  wrapper `SecureAuthEntry` (app navigation), not on the auth screen itself. Any future entry path
  to the cloud account destination that bypasses this wrapper silently loses the protection.
  Registered in the wrapper's KDoc and here so it cannot be forgotten when a second path is added.

### Emulator evidence (AVD tvt35, via `scripts/emu.sh`, debug APK from the gate build)

Artifacts committed under `docs/reviews/2026-12/evidence/`.

**1.12 — FLAG_SECURE on the auth screen: device-confirmed.**
Flow: `launch tvt://settings` → swipe → `tap "Open account"` → `texts` shows the auth screen
(`"Password"`, `"Show password"`, `"Create account"`), i.e. the screen composed normally.
Its screenshot (`evidence/phase1-auth-secure.png`) is nevertheless blank: sampled at reduced
resolution, **6468/6480 pixels (99.8%) are near-black**, versus **0/6480** for the settings-step
control screenshot (`evidence/phase1-settings-control.png`, 137KB, same session). That is the
platform enforcing `FLAG_SECURE` on screenshots/recording, lifted for the rest of the app.

**1.2 — Wide/substitute poster tiers render TMDB art: device-confirmed for the tiers,
unit-confirmed for the failed-custom branch (declared deviation).**
`evidence/phase1-wide-home.png` (home after `restart`; `texts`: `Trending this week`, `For you`,
`Trending now`) and `evidence/phase1-wide-details.png` (deep link `tvt://details?type=tv&id=1399`)
show TMDB poster/backdrop art rendering in the wide surfaces with no placeholder regression.
Deviation, stated plainly: the *failed-custom-image* branch itself was not triggered on device,
because no UI path manufactures a broken custom image — the change-poster sheet offers valid
remote choices, and the device picker copies a working file into app storage. Triggering it would
require corrupting app-private storage outside `emu.sh`. That branch is covered by
`WideArtLayerTest` together with the separate failure flags in code; the device evidence proves
the surrounding tiers still render.

Harness deviations during verification (both recovered, neither an app defect): the first
`launch` without a URI kept the details back-stack, producing a duplicate screenshot (re-done via
`restart`); one `check "Explore"` failed for the same nav-state reason before that. Emulator was
stopped after evidence capture (`emu.sh stop`).

### Deviations summary

- Gate re-run after own fixes, per owner clarification above (first run: Detekt-only failures in
  touched files; this run: green, quoted above).
- 1.2 device evidence is tier-level, not failed-custom-triggered (declared above).
- Nothing outside the Phase 1 list was fixed; forbidden paths remained untouched
  (`git diff main..HEAD` checked against every forbidden pattern — clean).

### مؤجل بتحقق جهاز — فرع الصورة المخصصة الفاشلة (Item 1.2, deferred device verification)

- **الحالة:** مؤجل بتحقق جهاز، وليس مغلقًا على الجهاز. إغلاق المرحلة 1 قبل هذا البند مشروط
  بتسجيله هنا حتى لا يتحول التأجيل إلى نسيان.
- **السبب التقني:** لا توجد أي واجهة في التطبيق تُصنّع رابط صورة مخصصة مكسورًا — ورقة
  «Change image» تعرض اختيارات بعيدة صالحة، والاختيار من الجهاز ينسخ ملفًا عاملًا إلى تخزين
  التطبيق الخاص (فلا ينكسر بحذف الأصل)، ومسح الصورة المخصصة يعيد الأصلي صراحة. إطلاق فرع
  الفشل على الجهاز يتطلب إفساد النسخة الخاصة بالتطبيق أو حقن Override مكسور في DataStore،
  وكلاهما خارج أدوات `scripts/emu.sh` المتاحة وأقرب إلى زرع بيانات اختبار من ممارسة مستخدم.
- **التغطية الحالية بالاختبارات (المسار الكامل للسقوط، لا منطق العلامات فقط):**
  - `WideArtLayerTest` — ‏`a failed custom poster does not hide the TMDB poster` (استبعاد المخصصة
    بعد فشلها يُبقي طبقة البوستر بـTMDB) و`when both posters failed nothing is left but the placeholder`.
  - `CustomPosterResolutionTest` — ‏`when the custom override is ignored the TMDB poster is what gets loaded`
    (أُضيف عند هذا الإغلاق بعد مراجعة أظهرت أن التغطية قبلها غير مباشرة: يثبت أن URL العرض
    الفعلي الذي يمرره `CoilAsyncPoster` إلى `TvRemoteImage` عبر `posterDisplayUrl` يصبح رابط
    TMDB عند تجاوز المخصصة، ولا يعيد محاولة الرابط المكسور).
  - على الجهاز أُثبت فقط أن طبقات العرض العريضة ترسم فن TMDB (`evidence/phase1-wide-home.png`،
    ‏`evidence/phase1-wide-details.png`) — انظر قسم الإغلاق أعلاه.
- **بند المرحلة 2 الصريح:** إغلاق هذا الفرع على المحاكي في بطاقة المرحلة 2 — بالطريقة الآمنة
  التي يختارها منفّذ تلك البطاقة (مثلًا زرع Override مخصص مكسور في بيانات اختبار معزولة،
  أو علم Debug مؤقت لا يُشحن في Release)، مع دليل `dump`/لقطة يُرفق في `docs/reviews/2026-12/`.
  القرار في الكيفية للمنفّذ؛ الالتزام بالإغلاق مسجل هنا ولا يُنسى. لا يُنفَّذ في الدورة الحالية.
- **أُغلق في المرحلة 2 — المجموعة F (2026-12-14):** نُفّذ الإغلاق على المحاكي بآلية زرع
  بيانات على المحاكي فقط دون أي كود يُشحن: دُفعت صورة مميزة (أرجوانية مؤطرة بالأصفر) إلى
  `/sdcard/Pictures`، وعُيّنت صورة مخصصة لعنوان `tv/1399` عبر الواجهة نفسها (More actions ←
  Change image ← Choose an image from device) فظهرت في الترويسة (`evidence/phase2-custom-set.png`)،
  ثم — مع إيقاف التطبيق — حُذف ملفها المنسوخ من `files/custom-posters/` ومُسح كاش Coil وأُصفر
  `backdropPath` للعنوان في `user_media`/`browse_items` (حتى تُجبر طبقة البوستر، وهي الطبقة
  التي أُصلحت في 1.2). عند إعادة فتح تبويب البروفايل ظهرت بطاقة «My library» العريضة بملصق
  TMDB لعنوان صراع العروش (يُرى بوضوح) لا بالصورة المخصصة المحذوفة ولا بالبديل النصي:
  `evidence/phase2-wide-fallback.png`. بهذا أُغلق فرع «الصورة المخصصة الفاشلة» على الجهاز،
  ولم يبقَ أي بند مؤجل بالتحقق من المرحلة 1.

## دين المرحلة 2 (Phase 2 debts & decisions — registered at Phase 2 closure, 2026-12-14)

- **B — سباق إطفاء أثناء طلب «فحص الآن» (دين):** إن أطفأ المستخدم الرئيسي أثناء عمل فحص
  يدوي جارٍ، يُبلغ العامل عن نجاح صفري («فحص ناجح، 0 مكتشف») بدل فشل. لا يُعالَج الآن:
  لا يُرى عبر الواجهة والـViewModel المبوّبَين أصلًا، واحتمال السباق ضئيل، ويُعاد إليه فقط
  إن ظهرت شكوى. مقبول كدين معلن.
- **B — زر الاختبار المتجاوز للمفتاح الرئيسي (قرار مقبول، لا دين):** بقي كما هو بعقد
  `NotificationTester` الصريح كطلب لحظي مقصود؛ المسار المبوّب يمنع الوصول العشوائي. لا تغيير.
- **C — الفيديو يستمر بعد مغادرة صفحته (مرشح مرحلة 3 أو 4):** البوابة الحالية تمنع بدء
  تشغيل الصفحة المجاورة قبل الوصول إليها، لكن فيديو بدأ وهو الحالي يبقى يعمل عند السحب
  بعيدًا عنه ما دام مركّبًا. سلوك سابق للتغيير؛ إيقافه عند المغادرة قرار منتج مستقل يُبحث
  في المرحلة 3 أو 4.
- **D — ابتلاع فشل `completeIfAllWatched` صامتًا (دين مقبول بسبب):** الفشل لا يظهر للمستخدم
  بأي حدث. مقبول لأن حفظ تأكيد الكتابة الناجحة وقابلية تراجعها أهم من إظهار فشل خطوة
  إكمال تلقائية تالية لها؛ الإكمال اليدوي من الواجهة يبقى متاحًا دائمًا.
- **E — ‏`hasLoadedData` يُحتسب بأي انبعاث (دين مقبول بسبب):** ملف فارغ جديد قد يعرض
  التبويب الافتراضي مع لافتة إعادة بدل الفشل الكامل، لأن الانبعاث الافتراضي الأول يُحتسب
  تحميلًا. مقبول للآن؛ البديل الدقيق أعلام فشل لكل قسم، وهو توسيع نطاق خارج إصلاح
  المرحلة 2 الأدنى.
- **اختبار القناة المحظورة طرفًا-إلى-طرف (مرشح بطاقة مستقلة صغيرة):** إثبات أن `notify()`
  الفعلي ضد قناة `IMPORTANCE_NONE` يُسجَّل `FAILED` يحتاج Robolectric أو اختبار آلة،
  وغير متوفر في بنية اختبارات `core:notifications` الحالية؛ الإثبات الحالي على مستوى قرار
  `isChannelDeliverable` ومسار `DeliveryWorker` القائم. بطاقة مستقلة صغيرة لاحقًا، ليست الآن.
- **آلية F خارج `emu.sh` (ملاحظة أداة + مرشح تحسين):** سكربت `scripts/emu.sh` لا يدعم دفع
  ملفات إلى المحاكي ولا تحرير تخزين التطبيق، فنُفّذت خطوات الزرع (`adb push` وحذف الملف
  المنسوخ عبر `run-as` وتحديث `sqlite3`) يدويًا لمرة واحدة دون أي تعديل على السكربت. مرشح
  لتحسين الأداة في دورة لاحقة (دعم دفع/زرع بيانات اختبار)؛ لا تعديل الآن.
- **`dependency-analysis` (أجل محدث):** تبقّى دورة واحدة قبل انقضاء الأجل المعلن عند إغلاق
  المرحلة 1؛ **الموعد النهائي: نهاية المرحلة 3**، والتأجيل بعدها يرفعه إلى بند حاجب للإصدار.
- **منع الوكلاء الفرعيين من Gradle (ملاحظة عملية، ليست دينًا):** قيد مقبول بنتيجته المعروفة —
  أخطاء Detekt/تجميع تُكشف عند البوابات فقط وتكلّف دورة بوابة إضافية قصيرة. لا تغيير الآن.

يبقى خارج أي عمل دون قرار صريح من المالك: سلسلة السحابة (بانتظار قرار staging)، وقاعدة
البيانات (مجمّدة)، وإنذار الإشعارات الدقيق (مرشح مرحلة 3)، والأداء والوصولية (مرشحا مرحلة 3 أو 4).

## قرار المرحلة 3 — المجموعة G (مسجل قبل تنفيذها)

**القرار: الإنذار الدقيق مبرر لهذا التطبيق، ويُنفَّذ كطبقة إضافية اختيارية فوق WorkManager لا بديلًا عنه.**

- **لماذا مبرر:** وعد المنتج هنا زمني بالدقيقة — المستخدم يختار وقت التسليم المنسوب لموعد الإصدار (عند الإصدار، قبل/بعد بساعات محددة). ‏`WorkManager.setInitialDelay` غير دقيق بالتصميم وقد يؤجل التسليم ساعات تحت Doze/تقييد OEM، فينهار معنى الاختيار. ‏`setExactAndAllowWhileIdle` يستهدف الدقيقة المجدولة فعليًا.
- **الإذن:** ‏`SCHEDULE_EXACT_ALARM` فقط (لا `USE_EXACT_ALARM` المخصص حصريًا لتطبيقات المنبه/التقويم بسياسة Play). على Android 14+ يُمنح هذا الإذن افتراضيًا للمنشآت الجديدة، لذا التدفق: لا يُطلب وقت التشغيل الأول، بل تظهر في شاشة الإشعارات حالة مرئية عند غيابه («التسليم الدقيق غير مفعّل — قد تصل الإشعارات متأخرة») مع زر يفتح إعدادات النظام `ACTION_REQUEST_SCHEDULE_EXACT_ALARM`. قبل Android 12 لا إذن لازم.
- **السقوط المرئي:** عند غياب الإذن أو على جهاز لا يدعمه، يبقى مسار WorkManager الحالي حرفيًا هو المسار الوحيد وتظهر ملاحظة الدقة المنخفضة في الواجهة بدل التدهور الصامت. عند منحه يُسلَّح إنذار دقيق إضافيًا فوق نفس إرسال WorkManager القائم (ازدواج آمن: المطالبة الذرّية في العامل تجعل أي وصول مكرر عديم الأثر)، ولا يتغير أي جدولة خارج طبقة الإنذار.
- **مخاطرة معلنة:** إقرار Play الخاص بضرورة المنبهات الدقيقة قد يلزم عند النشر؛ يُسجل هنا ولا يُحسم الآن.

## تنظيف ما بعد المرحلة 3 (cleanup — Items 1–3)

### dependency-analysis — activated

Currently produces a signal only when invoked manually (./gradlew analyzeDebugDependencies); it is not wired to any CI gate yet.

- **ما فُعّل:** إضافة `com.autonomousapps.dependency-analysis` (1.32.0) إلى الكتالوج وتطبيقها
  على **مشروع الجذر** (الإضافة ترفض التطبيق على المشاريع الفرعية — اكتُشف عند أول محاولة)،
  مع ضبط كل مسائل التحليل (`onUnusedDependencies` و`onUsedTransitiveDependencies`
  و`onIncorrectConfiguration`) على `severity("warn")` عبر كتلة `all`. لا شيء موصول بمهمة
  `check` ولا ببوابة CI، فلا يمكنه حجب أي بناء.
- **الوحدات:** الضبط مطبق على كل المشاريع من الجذر، ومهام التحليل (`analyze*Dependencies` لكل
  متغير) متاحة عند الطلب. نطاق التشغيل الرخيص الموصى به أولًا: ‏`:core:domain` (تُحقّق منه:
  ‏`analyzeDebugDependencies` نجح) و`:core:common` و`:core:network` و`:core:notifications`
  لصغرها. الوحدات الكبيرة (`:core:data` و`:app` والميزات) تُشغَّل عند الحاجة فقط لكلفة تحليلها.
- **الترقية إلى بوابة حاجبة لاحقًا:** (1) تغيير `warn` إلى `fail` للمسائل المطلوبة — كليًا
  عبر `all` أو لكل مشروع عبر `issues { project(":core:domain") { ... } }`؛ (2) توصيل مهمة
  التحليل (أو `buildHealth`) بمهمة `check` في الوحدة المستهدفة فقط؛ (3) معالجة النتائج
  المتوقعة أولًا (استثناءات `exclude` للتبعيات الصحيحة الاستخدام العابرة) حتى لا تتحول
  البوابة إلى ضجيج. شبكة التنزيل تعمل في هذه البيئة (نُزّلت الإضافة فعليًا عند التحقق)،
  ولا حاجة لأي بيانات اعتماد.

### توثيق G الإضافي (دون كود)

- **Android 14+ وافتراضي الرفض:** على Android 14 وما فوق يُرفض `SCHEDULE_EXACT_ALARM`
  افتراضيًا للمنشآت الجديدة المستهدفة لـAPI 33+، فيبقى التسليم الدقيق **اختياريًا (opt-in)**
  لمعظم المستخدمين المعاصرين، ومسار WorkManager الاحتياطي هو العملي الافتراضي عندهم،
  مع بقاء ملاحظة الدقة المنخفضة وزر الإعدادات ظاهرين في الواجهة عند غياب الإذن.
- **سياسة Play:** يلزم عند النشر تقديم إقرار سياسة المنبهات الدقيقة (declare core use-case)؛
  لم يُحسم الآن وهو شرط إصدار موثّق.
- **دين اختبار MIUI/OEM:** دقة التوقيت الفعلية تحت قيود بطارية MIUI ومصنّعي الأجهزة لم
  تُختبر على جهاز في هذه الدورة (التحقق الحالي وحدة وبناء ودمج مانيفست) — دين اختبار جهاز.
- **مستقبِل الإنذار و`REPLACE` بلا حارس جارٍ (دين مقبول):** ‏`DeliveryAlarmReceiver` يستخدم
  `ExistingWorkPolicy.REPLACE` دون فحص عامل جارٍ كما يفعل `scheduleDelivery`؛ إلغاء نادر
  محتمل لتسليم جارٍ منتصف النشر يسترد عبر انتهاء إيجار المطالبة (مجموعة I) دون حلقة. مقبول
  كدين موثّق لا كمفاجأة.

### البند 3 — فحص مصطلحات العربية (موجود أصلًا، لم يُكرر)

اختبار `TerminologyTest` في `:app` موجود قبل هذه البطاقة: يقرأ معجم `docs/TERMS.md` نفسه
(المصدر الوحيد للحقيقة، بلا نسخ) ويمسح سلاسل كل الوحدات بالمصطلحات المحظورة، ويعمل ضمن
`testDebugUnitTest` في البوابة العادية — وهو نفسه من التقط فشل المرحلة 3 على لفظ
«التنبيهات». إضافة اختبار ثانٍ كانت ستكرر الحارس القانوني الواحد، فاكتُفي بالموجود ووثّق
هنا، وقبوله متحقق بتشغيله في بوابة الاكتشاف لهذه الدورة.

## Phase 8a — scope clarification

- My Phase 8a card asked for expiry enforcement at Android fetch/reuse/status time. That was implemented as specified. The web client was not in that card's scope; it accepts any token regardless of expiry (js/database.js:457, :470).
- Item 2 above narrows the exposure window from "until next upload after expiry" but does not eliminate it. Full closure requires a coordinated change in tvt-web.
- This is a scope clarification of the owner's card, not an implementation defect in Phase 8a.

## Audit correction — UNIQUE INDEX creation sites

Refused in Phase 8f after verifying every `CREATE UNIQUE INDEX` site
against the migration code and the exported schemas: no shipped
migration creates a unique index over data that can contain
duplicates. In `11→12` the new `sourceId` columns are seeded `NULL`
for every pre-existing list (SQLite admits multiple NULLs under a
unique index) and `list_folders` is a fresh empty table. In `12→13`
the shipped v12 schema already carried the unique `sourceId` indices
(`12.json`), while the never-released narrower v12 shape documented
in the migration had no `sourceId` column at all, so the rebuild
falls back to `NULL` there too. `16→17` creates `notification_inbox`
empty. `25→26` recreates the `custom_lists.sourceId` unique index
over data copied verbatim from v25, whose schema already enforced
that same uniqueness (`25.json`). `26→27` builds only fresh tables
and copies from `notification_inbox`, whose `eventKey` was already
unique, with delivery keys derived from its primary key. `30→31`
recreates the events unique index over rows whose `eventKey` was
already unique since `26→27`, joined on the deliveries primary key
so no fan-out can duplicate a key. The audit premise — an existing
migration that would fail on duplicate pre-existing rows — does not
hold for any site; no migration code was changed for this item.

## Deferred — custom_list_items FK: refused in Phase 8f, revisit only by owner decision

`custom_list_items` has no foreign key to `custom_lists` while its
smart-list siblings (`smart_list_definitions`, `smart_list_exclusions`,
`smart_list_results`, `smart_list_stats`) all declare `ON DELETE
CASCADE` — verified in the entity (`CustomListEntity.kt`) and in
`35.json`. The fix was refused, not implemented. Rebuilding the table
to add the FK would drop the `smart_list_rev_custom_list_items_*`
triggers that `SmartListDerivedSchema` installs on the table (and
recreates on every open); per the card's rule, an existing trigger
reference blocks the rebuild until the owner explicitly waives it and
the recreation is pinned by test. Orphan items cannot satisfy a new
FK, so the rebuild would also need an owner-approved answer for them
(delete unreachable rows — data loss, never silent — or re-point,
which invents user data). The practical benefit is small today:
`LibraryRepositoryImpl.deleteList` already deletes the items, the
definition and the exclusions explicitly before deleting the list,
so CASCADE would only guard raw-SQL and import-order mistakes, while
the version bump (35→36) forces a migration on every user. Revisit
only if an orphan is ever observed in the wild or the owner decides
the schema invariant is worth the bump.

## Audit correction — web restore overwrote its SHA-256 with Android's PBKDF2 hash (Phase 8e finding)

Found while fetching the web source (8b/8e): web `login()` stores the hash it
derived from the typed password — unsalted SHA-256 (`database.js:570`) — and
then `restore()` copies every document key except `_profile` and
`telegram_sync_code` into `localStorage` (`database.js:787-790`), including
Android's duplicated top-level `cloud_password_hash`. An Android-written
backup therefore overwrote the web session's SHA-256 value with Android's
PBKDF2 string, and the next web `backup()` wrote that PBKDF2 string back into
`_profile.passwordHash` (`database.js:679`) — a pre-existing cross-format
contamination. Removing the duplicate on the Android wire (8e item 1) closes
this side effect; web login itself never needed the duplicate (`:566` reads
`_profile.passwordHash` only).

## Audit correction — missing 10.json/11.json exports: KSP ignored annotationProcessorOptions (Phase 8f)

The v10 and v11 builds passed `room.schemaLocation` through
`annotationProcessorOptions`, which KSP ignores, so no schema JSON was ever
exported for them (commit `06694c22`). Both files were recovered as genuine
Room exports by building the historical v10/v11 commits unmodified with the
schema location supplied by an external init script. This is distinct from
the `LC_ALL` KSP trap recorded in Phase 1 (Arabic-Indic digits in generated
code): that one breaks compilation, this one silently skips schema export.

## Audit correction — no 26.json exists by design: 25 jumped straight to 27 (Phase 8f)

No device ever held a version-26 database: `TvDatabase` jumped 25 to 27 in
the release that introduced both migrations, so no `26.json` was ever
exported (`98bece31`). The migration KDoc states this and a dedicated test
runs `createDatabase(25)` through both migrations validated at 27. Absence
of `26.json` is therefore not export drift and must not be "recovered".
