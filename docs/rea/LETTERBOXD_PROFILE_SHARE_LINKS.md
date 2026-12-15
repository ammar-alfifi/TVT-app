# فتح روابط مشاركة الملف الشخصي في تطبيق Letterboxd — تحقيق REA

> الحالة: تحقيق منتهٍ بالأدلة، **لا تغيير سلوك**. مكمّل لـ`TRAKT_PROFILE_SHARE_LINKS.md`
> (وسلسلة المنافسين)، والتركيز هنا على **شاشة المستلم** بعد فتح الرابط وعلى
> آلية حلّ الرابط الوارد التي تسبقها.

## 1) الهدف المرصود

| البند | القيمة |
|---|---|
| الحزمة | `com.letterboxd.letterboxd` |
| الإصدار | 3.6.13 (versionCode 526) |
| الملف | XAPK من APKPure ‏177,293,282 بايت (SHA-256 `d0d9e13d…ef`)؛ `base.apk` ‏155,437,034 بايت (SHA-256 `5d37cd50…07`)، 17 ملف dex |
| SDK | من REA: `minSdk 32`، `targetSdk 36` |
| البنية | Android أصلي (Kotlin + Fragments/Views، بلا Flutter — `flutter_detected: false` ‏`ev_7062a0b6…`، وبلا حزمة RN)؛ الأسماء غير مشوّشة دلاليًا |

## 2) ما شُغّل

REA 7.1.0 (`npx rea-agents@latest`) بنفس بيئة التحقيقات السابقة (JADX
`0.8.0` بSHA-256 المتحقق منه، apktool ‏2.11.1):

| الأمر | الدليل |
|---|---|
| `inspect-artifact` | ‏8188 إدخال ZIP |
| `inspect-android-package` | ‏55,032 صنفًا، 2789 موردًا، 176 مكوّنًا، الأصل `ev_1237e53f…` |
| `decode-android-resources` | ‏`ev_76d50459…` |
| `search-android-classes` (`Profile`/`Member`/`Share`/`DeepLink`/`fragments.member`) | ‏`ev_3b040a39…` / `ev_cc0824ec…` / `ev_25bfe0fa…` / `ev_9e1886f6…` / `ev_5aaab49a…` |
| `inspect-android-class` | `MainActivity` ‏`ev_5900a80f…`، `MemberProfileFragment` ‏`ev_3fce60c4…`، `MemberProfileViewModel` ‏`ev_79cca9a3…`، نموذج `Member` ‏`ev_8a9ab515…`، `XLetterboxdType` ‏`ev_8e504527…` |
| `inspect-android-method` | `handleDeeplink` ‏`ev_e5bca652…` (smali)، `processDeepLink` ‏`ev_2acd72cf…` (smali)، `fetchLetterboxdType` ‏`ev_96568009…`، جسم الجلب `invokeSuspend` ‏`ev_59dc8a9c…`، `navigateToDestinationOf` ‏`ev_73f580df…`، `updateData` ‏`ev_d3a2b9e5…`، `showMemberActionSheet` ‏`ev_afb93356…` |
| فكّ apktool ‏2.11.1 (`--no-src`) | عدسة تخطيطات: `fragment_member_profile.xml` وملحقاته (§4) |

## 3) استهلاك الرابط الوارد: حلٌّ خادمي برأسَي HTTP ثم توجيه

### 3.1 المانيفست

`MainActivity` (‏`singleTask`) بفلتر `autoVerify=true` واحد: `https` على
`letterboxd.com` و`st.letterboxd.com` و`boxd.it` — **المجال كله بلا أي قيد مسار**،
ومكرّر على كل أسماء أيقونات التطبيق البديلة (~35 alias). أي رابط ويب على هذه
النطاقات (بما فيه ملفات المستخدمين) يصل التطبيق.

### 3.2 خطوات الحلّ (`MainActivity.handleDeeplink` ← `processDeepLink`)

1. `handleDeeplink` (‏`ev_e5bca652…`): إضافات `notification.type` ← `Route` عبر
   `NotificationsHelper` أولًا؛ وإلا `intent.data` ← `processDeepLink`.
2. `processDeepLink` (‏`ev_2acd72cf…`): المضيف خارج القائمة الثلاثية ←
   `Log.w("MainActivity", "Unknown host: …")` وإعادة `false`. المضيف معروف ←
   `fetchLetterboxdType(url)` على `Dispatchers.IO`.
3. `fetchLetterboxdType` (‏`ev_96568009…` ← جسمه `ev_59dc8a9c…`): **طلب HEAD
   للرابط نفسه** (Ktor/OkHttp) وقراءة ترويسة `x-letterboxd-type` و
   `x-letterboxd-identifier` من رد الخادم:
   - `Member` + مقطع مسار واحد (`/<username>`) ← `ContentTypes.Member(id)` —
     **الجذر فقط**؛ أي مسار أعمق (مقطعان فأكثر، بما فيه `/qr`) ← `Unknown`.
   - `List` (بشرط ≤ 3 مقاطع وإلا `Unknown`)، `Film`، `LogEntry`، `Contributor`،
     `Story`، `Article`، `VideoStoreHome/Collection/Product` ← أنواع محتوى أصلية.
   - `AddLogEntry`/`AddList` ← أنواع تفاعل (`InteractionTypes`).
   - أي قيمة أخرى أو غياب الترويسة ← `Unknown(عنوان الرد بعد التوجيه)`.
4. فشل الطلب كليًا (`null`) ← تسجيل صريح: «…since it was a known host, let's open
   it in a web view as a redemption» ثم `Unknown(url)`.
5. `navigateToDestinationOf` (‏`ev_73f580df…`): المحتوى ← `navigateWith` على
   `NavController`؛ التفاعل ← `open(activity, type)`؛ و`Unknown` ←
   **`Route.Web(url)` — شاشة WebView داخل التطبيق** بالرابط الأصلي.

أي أن Letterboxd لا يحلّل المسارات محليًا كـTrakt، بل **يستعلم الخادم بطلب HEAD**
ليعرف نوع الرابط، وكل ما لا يطابق فرعًا أصليًا معروفًا يسقط على WebView داخلي
بوصفه «استردادًا» (redemption) للتجربة.

وجهات الملف الشخصي في مخطط التنقّل (`Route`): `Member` (الرئيسية) و`MemberActivity`
و`MemberDiary` و`MemberLikes` و`MemberLists` و`MemberLogEntries` و`MemberNetwork`
(متابَعون/متابِعون) و`MemberReviews` و`MemberStats` و`MemberStatsSummaries`
و`MemberStories` و`MemberTag(s)` — من أسماء الصنفات الفرعية في بحث `ui.navigation`.

### 3.3 المشاركة الصادرة

من ورقة إجراءات الملف (`fragment_member_actions.xml`): أزرار `Follow` و`Block` و
`Close Friends` و`Report` و`Change Backdrop` (للذات) و**`Share`** و**`View QR
Code`** — أي مشاركة الملف تتم من ورقة إجراءات الشاشة نفسها، وQR الملف صفحته
`/<username>/qr` (التي يحوّلها محلّل الوارد أعلاه إلى WebView). لم يُفكّك جسم
نية المشاركة نفسه في هذا التحقيق (زرّ في التخطيط و`showMemberActionSheet`
يُصدر حدث `ShowActionSheet(summary, relationship, isSelf)` — ‏`ev_afb93356…`).

## 4) شاشة المستلم: `MemberProfileFragment`

التخطيط `fragment_member_profile.xml` (مفكوك apktool) بترتيب العرض نفسه، داخل
`BoundedScrollView` وبدفء مؤشر تحميل (`activityIndicator`) حتى تصل البيانات:

| # | المقطع (Fragment مضمّن) | المحتوى من نموذج `Member` (`ev_8a9ab515…`) |
|---|---|---|
| 1 | `MemberHeaderFragment` | خلفية (`backdrop`+نقطة تركيز)، صورة، شارة (`badge`)، مؤشر «FOLLOWING»، زر متابعة، موقع/موقع ويب، وصف روابط اجتماعية (Twitter/Instagram/Threads/Bluesky/Facebook/TikTok/YouTube/IMDb) |
| 2 | `MemberDescriptionFragment` | النص التعريفي `bio`/`bioLbml` |
| 3 | حاوية تذكارية (مخفية افتراضيًا) | تظهر فقط عند `accountStatus == Memorialized` بنص «Letterboxd remembers %1$s and preserves %2$s account for all to enjoy. Replies are disabled.» (`member_profile_memoriam_description`؛ و‏`updateData` ‏`ev_d3a2b9e5…` يبدّلها) |
| 4 | `MemberFavoritesFragment` | الأفلام الأربعة المفضلة (+ مسلسلات مفضلة في النموذج) |
| 5 | `MemberFeaturedListFragment` | القائمة المميزة |
| 6 | `MemberStoriesFragment` | قصص حديثة (`canPublishStories`) |
| 7 | `MemberRecentActivityFragment` | أحدث نشاطات السجل (LogEntries) |
| 8 | `MemberRatingsHistogramFragment` | مدراج التقييمات |
| 9 | حاوية إعلانات (مخفية بشروط) | بانر 250dp + زر `Remove Ads` — تبديلها `updateAdVisibility(member)` بحقول `hideAds/hideAdsInContent` |
| 10 | `PinnedReviewsFragment` | المراجعات المثبّتة |
| 11 | `PinnedListsFragment` | القوائم المثبّتة (`pinnedFilmLists`) |
| 12 | `MemberTeamMembersFragment` | أعضاء الفريق لحسابات المنظمات (`orgType`/`teamMembers`) |
| 13 | `MemberStatisticsFragment` | إحصاءات (تتبّع + متابَعون/متابِعون بالعدّات) |

نموذج الشاشة (`MemberProfileViewModel`، `ev_79cca9a3…`) يجلب أربع دفعات متوازية
عند `loadContent`: العضو، وعلاقته بك (`MemberRelationship`)، وإحصاءاته
(`MemberStatistics`)، وسجلاته (نشاط/مثبّتة) — و`setFollowingState` يحدّث حالة
المتابعة. المستلم متفاعل بالكامل لا قارئ فقط: يتابع/يُتابَع، يحجب، يضيف صديقًا
مقرّبًا، يُبلّغ (`ReportUGCViewModel` في `MainActivity`)، ويفتح أي فيلم/قائمة/
مراجعة من الشاشة إلى صفحتها. حسابات المنظمات والمتوفّين لهمتا معالجتان خاصّتان
ظاهرتان في النموذج والتخطيط.

## 5) أين يقف هذا المشروع الآن

| وجه المقارنة | Letterboxd | هذا المشروع |
|---|---|---|
| حلّ الرابط الوارد | طلب HEAD خادمي (`x-letterboxd-type`)؛ فشل/جهل ← WebView داخلي | تحليل محلي خالص (`DeepLinks`) بلا أي طلب شبكي؛ المجهول ← رفض معلَّن |
| ملف فرعي (`/user/films/`…) | WebView (لا شاشة أصلية إلا الجذر) | كل رابط مشترك يفتح شاشة قراءة أصلية واحدة بلا WebView إطلاقًا |
| شاشة المستلم | شبكة اجتماعية تفاعلية كاملة: متابعة/حجب/قريبون/إبلاغ/إعلانات/تذكار | سطح قراءة فقط: هوية + عدّادات + رفوف (مختارات/معجب/مقيّم/قائمة مشاهدة/شارات/قوائم) بلا أي إجراء اجتماعي |
| بيانات الشاشة | تُجلب حيّة بعلاقة وإحصاءات من API عند الفتح | لقطة مدمجة في الرابط أو وثيقة سحابية حيّة للقراءة، بلا علاقة متابَعة أصلًا |
| المشاركة من الورقة | زر Share + View QR داخل ورقة إجراءات الملف، وصفحة QR ويب | 4 مخارج بصورة البطاقة والرابط والنسخ وQR مولّد محليًا |

## 6) حدود التحقيق

- دالّتا التوجيه المعلّقتان (`handleDeeplink`/`processDeepLink`) عادتا بتمثيل smali
  من REA (آلة حالة coroutine)؛ الاقتباسات الحرفية والتفرّعات موثّقة من نصهما،
  ومسار `Member` ذو المقطعين أظهر فرعين `Unknown` متطابقين في التفكيك فجُزم بناءً
  عليهما مع بقاء احتمال انهيار تفكيكي.
- لم يُفكّك جسم نية زر `Share` في ورقة الإجراءات، ولا محتوى شاشة `Route.Web`
  (WebView لصفحة الويب — تُعرض كما يقدّمها الخادم).
- لم يُشغَّل التطبيق؛ ترتيب المقاطع من التخطيط، ودلالات الحقول من أسماء نموذج
  `Member` العامة، وبعض المقاطع (إحصاءات/مدراج) لم تُفكّك واجهاتها الداخلية.
- الأدلة الخام في `/tmp/comp-profile-rea/letterboxd/` وقد تُفقد بمسح `/tmp`؛ الـXAPK
  قابل لإعادة التوليد من APKPure للإصدار نفسه (526).
