# فتح روابط مشاركة الملف الشخصي في تطبيق Trakt — تحقيق REA

> الحالة: تحقيق منتهٍ بالأدلة، **لا تغيير سلوك**. الغرض: تثبيت دوال Trakt التي تفتح روابط
> مشاركة الملف الشخصي وتنشئها وتستهلكها (بناء الرابط، تمريره للمنتقي، فتحه خارجيًا بتبويب
> مخصص، واستهلاك الروابط الواردة) ثم مقارنتها بنظيراتها في هذا المشروع
> (`AppLinks` + `DeepLinks` + `ShareProfileDialog`/`ProfileShareCodec` + `openUrl`).

## 1) الهدف المرصود

| البند | القيمة |
|---|---|
| الحزمة | `tv.trakt.trakt` (trakt. TV Shows & Movies) |
| الإصدار | 3.31.0 (456) — نفسه إصدار تحقيق `TRAKT_NOTIFICATIONS.md` |
| الملف | XAPK من APKPure بحجم 40,408,903 بايت (SHA-256 `9748151f…a0a6`)؛ `base.apk` المستخرج 23,727,312 بايت (SHA-256 `63114b9b…9272`)، `classes.dex` + `classes2.dex`، بلا React Native ولا Flutter |
| SDK | من REA: `minSdk 32`، `targetSdk 37` |
| البنية | Kotlin/Compose أصلي؛ أصناف الميزات مشوّشة (`defpackage.*` أسماء قصيرة)، ولا ينجو بالاسم إلا 254 صنفًا من `tv.trakt.trakt.*` (أغلبها DTO نماذج `common.model.*`) |

## 2) ما شُغّل

REA 7.1.0 عبر CLI (`npx -y rea-agents@latest`)، بأسلوب التحقيقين السابقين: محرّك
`jadx-headless-mcp 0.8.0` في `/tmp/rea-tools/` (SHA-256 مطابق لمتطلب `doctor`:
`4b9a01c2…a2372`)، و`apktool 2.11.1` في `/tmp/rea-tools/apktool`، بمتغيرات بيئة لكل نداء
(`REA_JADX_MCP_JAR`، `REA_APKTOOL_COMMAND`، `JAVA_HOME=$HOME/.local/share/jdk/current`).
دالة الغلاف `rea` في `~/.bashrc.d/rea.sh` ما تزال تشير إلى `~/tools/` الغائب، فلم تُستعمل.

| الأمر | الدليل |
|---|---|
| `inspect-artifact` | 4691 إدخال ZIP، `ev_7b4a6a6b…` |
| `inspect-android-package` | 20,200 صنفًا، 1617 موردًا، 56 مكوّنًا، `ev_b3983a45…` (الأصل `ev_668cd0b0…`) |
| `decode-android-resources` | 1471 سلسلة، `ev_f00fff91…` |
| `search-android-classes` (`Share`/`Profile`/`User`/`users`/`androidx.browser`/`CustomTab`) | انظر §3.1؛ `Share` ← `ev_edcbdd96…`، `Profile` ← `ev_9ba1fb02…`، `User` ← `ev_52abb7d2…`، `androidx.browser` ← `ev_d9506080…` |
| `inspect-android-class` (`MainActivity`، `ma9`) | `ev_4b9b23d6…`، `ev_a7591ce5…` |
| `inspect-android-method` | `MainActivity.x/onCreate/onNewIntent`، `ma9.n`، `dc9.e` (سقط إلى smali)، والدوال الثماني في §4 (`cwd.a` ← `ev_e68f6efb…`، `ptj.c` ← `ev_9c37b9d4…`، `lq7.a` ← `ev_c7517049…`، `si0.a` ← `ev_cf8a537e…`، `w90.a` ← `ev_425f0585…`، `uci.b` ← `ev_fb57dc74…`، `mq7.a` ← `ev_67b55701…`، `nak.d` ← `ev_7cd07a2d…`، `tq8.v` ← `ev_13d7de8e…`) |
| `trace-android-references` | `cwd.a`: ثلاثة مستدعين حصرًا (`e9.c`، `t5.b`، `x35.b`)، `ev_d5472d44…`؛ و`CustomTabsIntent.launchUrl` رُفض: «No APK definition or direct DEX invoke references» (انظر §4.3) |
| `search` (سلاسل ثنائية) | فشل موثّق: `capability_unavailable` — محلّل أصلي ولا يدعم هدف APK |

**تنبيه تشغيلي:** أصناف الميزات مشوّشة بلا أسماء دلالية، فاستُعمل فكّ apktool 2.11.1 نفسه
(نفس الأداة التي يغلّفها REA في `decode-android-resources`) عدسةَ تحديد مواضعَ لسلاسل ثابتة
مثل `https://app.trakt.tv/users/`، ثم فُكّكت كل دالة موضعية بأمر REA نفسه أعلاه — أي مطابقة
موضعية بـsmali وتأكيد دلالي بـREA. ورد في REA 7.1.0 خلل ترقيم: `--offset` في
`search-android-classes` أعاد الصفحة صفر دائمًا (ينمو `--limit` بدل التقدم).

## 3) بنية Trakt ذات الصلة

### 3.1 لا أصناف مشاركة بالاسم — البحث الدلالي لا يصل

`search-android-classes` للمصطلحات الدلالية يعطي: `Share` ← صنف مكتبة واحد
(`NativeSharedCounter`)، `Profile` ← نماذج فقط، `androidx.browser` و`CustomTab` ←
**فارغ تمامًا**، ولا حزمة `.profile.` لميزة الملف الشخصي. مسارات المشاركة مختبئة في
أصناف مشوّشة تُعرف بأدوارها عبر مراجع وسلاسل ثابتة.

### 3.2 فلاتر الديب لينك في `MainActivity` (من مmanifest مفكك REA)

1. `trakt://auth` — مصادقة OAuth فقط.
2. **App Links موثّقة** (`autoVerify=true`): `https://app.trakt.tv` مع
   `pathPrefix` ‏`/shows/` و`/movies/` و`/people/` و`/comments/`، إضافة مجموعتي
   `<uri-relative-filter-group allow="true">`: ‏`queryPrefix="share="` و
   `queryAdvancedPattern="(.*&)?comment_id=[0-9]+(&.*)?"`، ومجموعة رفض
   `allow="false"` بنمط `.+`. **لا `/users/`** في هذا الفلتر.
3. فلتر ثانٍ موثّق: `https://app.trakt.tv/callback/app/trakt` (إعادة OAuth).
4. فلتر غير موثّق: روابط IMDb (`imdb.com`/`www`/`m`) بأنماط `/title/tt.*` و`/name/nm.*`.

### 3.3 مدخل النية

`MainActivity` أصنافه خمسة دوال؛ دالتها `x(Uri): boolean` (`ev_c51aa424…`) خاصة بإعادة
توجيه OAuth حصرًا: تقبل `trakt://auth` أو `https://app.trakt.tv/callback/app/trakt`،
تستخرج `code`، وتستهلك النية (`setData(null)`) ثم تطلقها. غير ذلك: `onNewIntent`
تخزّن النية في تدفق الحالة `l0`، و`onCreate` يمرّرها مع `getIntent()` إلى جذر Compose
(`ma9.n` ←‏ `ev_9b1e0b34…` ←‏ `dc9.e(…, Intent, l0, …)` ←‏ `ev_e7129872…` سقط إلى smali)؛
ومعالج النية المركّب هو `tq8.v` (§4.4).

## 4) دوال فتح/إنشاء/استهلاك روابط الملف الشخصي — خطوة خطوة

### 4.1 إنشاء رابط المشاركة: `cwd.a(User, listSlug, Context)`

الدالة الوحيدة المخصّصة لبناء رابط «ملفات/قوائم المستخدم» وإرساله (`ev_e68f6efb…`):

1. `user == null` ← خروج صامت (تسجيل `qrd.m()` بلا معطيات، لا استثناء).
2. الرابط: `"https://app.trakt.tv/users/" + user.ids.slug + "/lists/" + listSlug`
   (الحقل `Ids.b` — سلسلة تُلحق خامًا، بلا ترميز ولا تحقق).
3. تمريره في `uci.b(url, user.settings?.e)` لإلحاق رمز المشاركة (§4.2).
4. نية `ACTION_SEND` بنوع `text/plain` و`EXTRA_TEXT` = الرابط النهائي، وعنوان منتقي
   من `user.b()`، ثم `createChooser` و`startActivity` **بلا try/catch**.

مستدعوها الثلاثة حصرًا (‏`trace-android-references` ‏`ev_d5472d44…`): `t5.b` و`x35.b` يمرّران
slug قائمة (`CustomList.ids.b`)، و`e9.c` يمرّر `""` فينتج رابط
`…/users/<slug>/lists/` (أقرب ما عند Trakt إلى «مشاركة الملف الشخصي»). شقيق عام
بالنمط نفسه: `zc4.g(Show, Episode, shareId, Context)` لبناء روابط الحلقات.

### 4.2 رمز المشاركة الملحق بكل رابط: `uci.b(url, token)`

‏(`ev_fb57dc74…`) — إذا كان الرابط فارغًا أُعيد كما هو؛ الرمز `null`/فارغ ← النص
الحرفي `"true"`؛ وإلا يُرمَّز بـ`URLEncoder.encode` ثم يُلحق `share=<رمز>` بفاصل
`?` أو `&` حسب وجود `؟` أصلًا في الرابط. مستدعوها سبعة مواضع لبناة روابط على
`app.trakt.tv` — أي أن **كل رابط خارجي من Trakt يحمل `?share=`** (معرّف مشاركة
المستخدم `User$Settings.e` أو `true` افتراضيًا). وهذا ما تفسّره مجموعة
`queryPrefix="share="` في المانيفست (§3.2): Trakt يعترف بروابطه المشارَكة داخل
التطبيق أيًا كان مسارها.

### 4.3 فتح الروابط خارجيًا: سلسلة `s3g` وواجهة المزخرفات

واجهة فتح موحّدة `s3g.a(String url)` بثلاثة تنفيذات — مزخرفان وقاعدة:

| الحلقة | الدور |
|---|---|
| `si0` (‏`ev_cf8a537e…`) | أولًا: `ptj.c(uri)` (§4.4)؛ الوجهات `Show`/`Movie`/`Person` تُستهلك داخليًا ببثّ `SlugId` على تدفقات تنقّل (`r55`)، وباقي الوجهات (`Comment`/`Imdb`/`User`/`UserList`/لا شيء) يُفوَّض للسلسلة التالية |
| `lq7` (‏`ev_cf8a537e…` لا — `ev_c7517049…`) | اعتراض روابط `users/{year,yir,mir}` فقط ← تبويب مخصص يدوي (§4.3.1)؛ غيرها يُفوَّض |
| `w90` (‏`ev_425f0585…`) | القاعدة: `ACTION_VIEW` + `Uri.parse`، وعند `ActivityNotFoundException` يرمي `IllegalArgumentException("Can't open <url>.")` — بلا أي تحقق من المخطط أو المضيف |

والتوصيل يتم عبر `CompositionLocal` من موضعين (`dc9` يبني `lq7`، و`stj` يبني `si0`، وكلٌّ
يغلّف السابق)؛ لم يُتتبَّع ترتيب التعشيش الدقيق طبقةً طبقة (انظر §6).

#### 4.3.1 اعتراض صفحات الملف الشخصي الوبائية: `lq7.a` + `mq7.a` + `nak.d`

صفحات «العام» (`/users/<slug>/year/<y>`) و«الشهر» (`/mir/<y>/<m>`) و`yir` لا تُفتح
داخل Trakt أبدًا؛ بناتها (`p3c`/`ma1`/`e8c`/`tq8`) تبني
`https://app.trakt.tv/users/<slug>/mir/<y>/<m>?native_app_mode=true` (و`/year/<y>` بنفس
اللاحقة) وتسلّمها إلى `s3g.a`. عندها:

1. بوابة `lq7.a` (‏`ev_c7517049…`): المخطط `https` والمضيف `app.trakt.tv` بالمساواة
   الحرفية، وعدد المقاطع ≥ 3، والمقطع الأول `users`، والثالث ∈ مجموعة ثابتة
   `{"year", "yir", "mir"}` (من `mq7` الساكن).
2. إعادة كتابة الرابط في `mq7.a` (‏`ev_67b55701…`): إلحاق `standalone_mode=true`
   و`slurm=<قيمة من تدفق الإعدادات>` إن وُجدت — ليُعرض ملخّص العام/الشهر في الويب
   بوضع قائم بذاته.
3. التبويب المخصص **بلا مكتبة `androidx.browser` إطلاقًا**: باني داخلي (`bff`)
   يضع إضافات البروتوكول الخام (`androidx.browser.customtabs.extra.COLOR_SCHEME`
   ‏= 1 داكن/2 فاتح من حالة الثيم، وحزمة فيها `TOOLBAR_COLOR` و
   `NAVIGATION_BAR_COLOR` بلون الثيم مع ألفا `FF`)، ويضبط حزمة المتصفح من
   `nak.d` (‏`ev_7cd07a2d…`) — وهو إعادة تنفيذ حرفية لمنطق
   `CustomTabsClient.getPackageName` (يحلّ معالج `VIEW http://` الافتراضي ثم يتحقق من
   خدمة `CustomTabsService` فيه، وعند الغياب يسجّل `Log.w("CustomTabsClient", …)` ويعيد
   `null`)، ثم `startActivity(intent, bundle)` داخل try/catchall: الفشل يُسجَّل
   (`qrd.y`) ويُبثّ الرابط الأصلي على تدفق تنقّل احتياطي (`r55`) بدل المنتقي.
4. وغياب أي مرجع DEX مباشر إلى `androidx.browser.customtabs.CustomTabsIntent`
   (نداء `trace-android-references` المرفوض في §2) يؤكّد: Trakt أزال التبعية وبقي
   على البروتوكول اليدوي.

نصوص الموارد تؤكّد التصميم: `link_text_view_profile` («View profile») لفتح الملف
الوبائي، و`text_settings_open_imdb_links` لتمكين اعتراض روابط IMDb، وثلاثية مشاركة
وسائط بصورة (`button_text_media_share_format_feed/story/open_graph` +
`dialog_prompt_media_share_image_format`) — مشاركة «العمل» بصورة لها مسار مستقل
تمامًا عن مشاركة الملف الشخصي النصية هنا.

### 4.4 استهلاك الرابط الوارد: `ptj.c(Uri): fi0`

محلّل الديب لينك الوحيد (‏`ev_9c37b9d4…`)، ووجهاته أعلام بيانات: `Show(slug, share,
commentId)`، `Movie`، `Person(slug, share)`، `Comment(id, share)`، `Imdb(imdbId)`،
و`User(id)`/`UserList(id)` على أنها أنواع fi0 لا ينتجها هذا المحلّل.

1. **فرع IMDb أولًا**: نمط `mo7` الثابت
   `^https?://(?:www\.|m\.)?imdb\.com/…/(?:title/(tt\d+)|name/(nm\d+))(?:[/?#].*)?$`
   يلتقط `tt…`/`nm…` (المجموعة 1 وإلا 2) ويُرجع `Imdb` بحروف صغيرة.
2. **فرع app.trakt.tv**: يشترط المخطط `https` والمضيف `app.trakt.tv` بالمساواة التامة.
   مقطعا المسار `[0]` و`[1]`؛ ‏`share` من الاستعلام يُغلَّف `qi0(token, uri الكامل)`
   فيحمل الوجهةَ منشأَها (`share` بحقل ثانٍ نص الرابط الأصلي)؛ و`comment_id` ← `TraktId`
   إن صلُح عددًا وإلا `null`. ثم تبديل على المقطع الأول: `shows`/`movies`/`people`/
   `comments` (الأخير يتطلب `[1]` عددًا) — و**`users` غير موجودة: رابط ملف شخصي
   وارد يُرجع `null`**.
3. غير ذلك أو فراغ المقطع الثاني ← `null` صامت.

ومستهلِكها الرئيس `tq8.v` (‏`ev_13d7de8e…`، منطق مكرّر ثلاثي التفرّعات لحالات
coroutine): إن كانت النية `VIEW` ولها `data` و`ptj.c(data) != null` ← `setData(null)`
(استهلاك)؛ وإلا يُنظر في إضافات `type`/`payload` (تُحذف بعد القراءة) وإضافة
`NOTIFICATION_INTENT_EXTRAS` (JSON)؛ وحمولة «ملخّص الشهر» (`r1a`) تحديدًا تُعيد بناء
رابط `/users/<slug>/mir/<y>/<m>?native_app_mode=true` وتسلّمه إلى `s3g.a` (§4.3.1)
مع بثّ `YearMonth` داخليًا. أي أن روابط الملفات الشخصية تدخل Trakt من **دفع
الإشعارات** لا من الديب لينك الوبائي.

## 5) أين يقف هذا المشروع الآن

| وجه المقارنة | Trakt (‏3.31.0) | هذا المشروع |
|---|---|---|
| صيغة رابط الملف الشخصي المُسلَّم | `https://app.trakt.tv/users/<slug>/lists/<listSlug>?share=<id\|true>` (`cwd.a`+`uci.b`) | سحابي حيّ: `https://shownow.pages.dev/?cloudProfile=<name>&token=<uuid>` (`AppLinks.cloudProfile`)، أو لقطة مؤرّخة: `…/profile?data=<base64>` (`ProfileShareCodec.encode`)؛ الاختيار في `ProfileRepositoryImpl.prepareShare` (سحابة أولًا، لقطة احتياط/ضيوف) |
| فتح رابط وارد لملف شخصي | **لا يُفتح داخل التطبيق**: `/users/` غائب من فلتر App Links ومن محلّل `ptj.c` (إرجاع `null`)؛ الملفات تُفتح من تنقّل داخلي أو من دفع | وجهة أولى: `/profile?data=` ← `PublicProfile` (لقطة)، و`/?cloudProfile=&token=` ← `PublicCloudProfile` (حيّ للقراءة)، عبر `DeepLinks.deepLinkOutcome` + بوابة `MainActivity.DeepLinkRequest` ← `AppNavigation` (استهلاك بعلامة token، والرابط التالف ← تنبيه عربي لا صمت) |
| رابط وسائط/شخص وارد | `shows/movies/people/comments/<slug>` + `?share=` + `?comment_id=` ← وجهات fi0 تحمل المنشأ (`qi0`) | `/details?type=movie\|tv&id=` و`/person?id=` و`/list?data=` بأرقام TMDB؛ حمولة `data` كاملة في الرابط، ونوع مجهول ← `Invalid` لا تخمين |
| رمز المشاركة | معرّف ثابت لكل مستخدم (`Settings.e`) يُلحق بكل رابط صادر، و`"true"` عند غيابه؛ لا تدوير ولا إبطال | الرمز جزء من رابط السحابة نفسه (`token=uuid`) بقابلية تدوير/إبطال ونطاقين (`FULL`/`NO_LISTS`) من حوار المشاركة؛ رابط اللقطة بلا رمز (الحمولة ذاتية الاحتواء ومحدودة الحجم) |
| مشاركة نص الملف/القائمة | `ACTION_SEND text/plain` + `EXTRA_TEXT` + منتقي بعنوان اسم المستخدم، بلا حماية إطلاق، و`user==null` يخرج بصمت | `shareText` (‏`ShareImageWriter.kt:292`) بنفس البنية (عنوان `null`) وبلا try/catch أيضًا؛ لكن الصورة عنده تُنتظر نتيجتها وتُنظَّف (`shareImage`) بينما `cwd.a` ناري الإطلاق لصورةٍ لا وجود لها أصلًا في مسار Trakt النصي |
| مخارج المشاركة الزائدة | رابط نصي فقط لهذا المسار (مشاركة صورة العمل مسار منفصل تمامًا) | أربعة مخارج في `ShareProfileDialog`: صورة بطاقة (شكلان)، رابط، نسخ، QR — مع تعطيل كلها عند إبطال الرمز |
| فتح رابط خارجي | سلسلة مزخرفات `s3g`: اعتراض `{Show,Movie,Person}` داخليًا، واعتراض `users/{year,yir,mir}` لتبويب مخصص **يدوي البروتوكول** مع إعادة كتابة `standalone_mode+slurm`، وقاعدة `ACTION_VIEW` ترمي استثناءً عند الفشل | باب واحد `openUrl` (`AppNavigation.kt:175`): تحقق مخططات صارم `isOpenableExternalUrl` (http/https + مضيف فقط؛ رفض `intent:`/`file:`/`data:`…) ثم `CustomTabsIntent` الحقيقية من المكتبة، فاحتياط `ACTION_VIEW`+`NEW_TASK`، وكل فشل صامت |
| التحقق قبل الفتح | مساواة حرفية للمخطط/المضيف في المحلّل والمُعترِض؛ وslug يُلحق خامًا بلا ترميز؛ والقاعدة بلا تحقق أصلًا | حدّ حجم على الرابط كله قبل أي فك (`SharePayloadLimits.MAX_CHARS`)، واشتراط نصفي رابط السحابة معًا (ناقص ← تنبيه مخصّص)، وفكّ نسبةٍ بتمريرة واحدة، وقيود على الحمولة المفكوكة |
| صفحات الويب الخاصة بالملف | `mir/year/yir` تُفرض خارج التطبيق بتبويب مخصص وذيلَي `native_app_mode=true` + `standalone_mode=true`+`slurm` | لا مقابل: روابط المشاركة عندنا تُفتح في التطبيق أولًا عبر App Links الموثّقة والنسخة الويب احتياطٌ عند غياب التطبيق |

### ملاحظات مقارنة حاسمة

- **اتجاهان متعاكسان عمدًا:** Trakt لا يملك أي وجهة ديب لينك لملف شخصي — رابطه
  الوبائي يُستهلك خارجيًا أو يُسقط — بينما صمّمنا الملف الشخصي المشترك وجهةً أولى
  تُستهلك في التطبيق (لقطة مفكوكة محليًا أو وثيقة سحابية حيّة للقراءة).
- **إسناد مقابل وصول:** `?share=<معرّف ثابت>` عند Trakt آلية إسناد/منشأ تُلصق بكل
  رابط وتنجو عبر المحلّل إلى الوجهة؛ `token=` عندنا آلية **وصول** (قابلة للإبطال
  والتدوير والتحديد بالنطاق) لا إسناد.
- **دفع لا ديب لينك:** مدخل Trakt الوحيد إلى صفحات ملف المستخدم الوبائية
  (`mir/year`) هو حمولات إشعارات تُحوَّل إلى `s3g.a` — بينما مدخلنا رابط مستخدم
  يفتحه المتلقّي فينتقل إلى شاشة قراءة فقط.

## 6) حدود التحقيق

- تحليل ثابت فقط: لم يُشغَّل Trakt، ولم تُتحقق توقيعات APK (قيد REA المعلن في الأدلة)،
  ولم تُرسَل أي نية فعلية؛ سلوك مطابقة المانيفست عند نظام التشغيل موثّق حرفيًا لا مشغّلًا.
- `tq8.v` فُكّك عند نقاط التوزيع العشرية (استهلاك `ptj.c`، إزالة الإضافات، فرع MIR،
  فرع `NOTIFICATION_INTENT_EXTRAS`) لا سطرًا سطرًا في تفرّعاته الثلاثية المكرّرة؛ و
  `dc9.e` سقط في REA إلى تمثيل smali فاكتُفي بتتبّع تمرير النية فيه.
- ترتيب تعشيش مزخرفات `s3g` (`si0`/`lq7`) لوحظ من بنائيهما في `stj`/`dc9`، ولم يُتتبَّع
  أيّهما الأقرب للمستهلِكين في كل شجرة تركيب.
- دلالات الحقول المشوّشة استُنتجت من الاستعمال: `User$Settings.e` = معرّف المشاركة،
  و`l0`/`r55` تدفقات نية/تنقّل، و`user.b()` عنوان منتقي — أسماء الأصناف نفسها مشوّشة.
- المصدر XAPK من APKPure هذه المرة (APKMirror حجبته Cloudflare عن curl)؛ المحتوى مطابق
  لحجم ونفس وبنية تحقيق الإشعارات السابق من APKMirror لهذا الإصدار نفسه.
- الأدلة الخام في `/tmp/trakt-profile-rea/` (ملفات `rea-*.json`/`main-*.json`/`search-*.txt`
  و`apktool-out/`) وقد تُفقد بمسح `/tmp`؛ الـXAPK نفسه قابل لإعادة التوليد من رابط
  APKPure للإصدار 3.31.0.
