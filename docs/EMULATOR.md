# المحاكي — دليل التشغيل والتحقق

> `AGENTS.md` يفرض تجربة أي تغيير يمسّ الواجهة/الإيماءات/RTL/الإشعارات على المحاكي قبل إعلان البطاقة منتهية،
> لأن اختبارات الوحدة فوّتت هنا عيوب Compose حقيقية (حلقة السحب للقراءة، وزر التراجع الميت).
> هذا الملف يشرح الأداة التي تجعل ذلك ممكنًا في أمر واحد: `scripts/emu.sh`.

المحاكي: `tvt35` (Android 15/API 35، 1080×2400، 420dpi)، الحزمة: `com.alfifi.tvtracker.debug`.
التشغيل بلا نافذة (headless)؛ كل الأدلة تُحفظ في `build/emu/` (مستبعدة من git).

## التحقق السريع

```bash
scripts/emu.sh doctor            # SDK، AVD، KVM، الأدوات (مرة واحدة)
scripts/emu.sh smoke             # تشغيل + تثبيت + إقلاع + تجاوز الجولة + إثبات تبويب «استكشف»
```

`smoke` يطبع تبويب البداية ومسار لقطة الشاشة. إذا فشل، يبقى `build/emu/smoke-fail.png` والسبب في سطر الخطأ.
الزمن المعتاد: نحو 40–60 ثانية لإقلاع بارد + تثبيت؛ الإقلاع من snapshot أسرع.

## أوامر الأداة

| الأمر | الوظيفة |
|---|---|
| `boot [--cold\|--wipe] [--restart]` | تشغيل `tvt35` بلا نافذة والانتظار حتى الجهاز جاهز: `gpu host`، 4 أنوية، 4096MB، على قسم بيانات دائم. `--cold`: إقلاع بلا snapshot (تبقى البيانات). `--wipe`: مسح البيانات. `EMU_SNAPSHOT=<الاسم>`: إقلاع سريع من snapshot بلا حفظ. يمكن تجاوز GPU عبر `EMU_GPU=swiftshader_indirect` |
| `stop` | إيقاف المحاكي |
| `status` | التسلسل، حالة الإقلاع، الشاشة، النافذة المركّزة، pid التطبيق |
| `install [APK] [--grant]` | تثبيت APK التصحيح (افتراضيًا `app/build/outputs/apk/debug/app-debug.apk`) |
| `launch [URI]` | فتح التطبيق، أو رابط عميق (`tvt://settings`، `https://shownow.pages.dev/notifications`…) |
| `restart [URI]` | إيقاف قسري ثم فتح |
| `reset-app` | `pm clear`: بيانات فارغة وجولة الترحيب من جديد |
| `grant [PERMISSION]` | منح صلاحية وقت التشغيل (افتراضيًا `POST_NOTIFICATIONS`) |
| `locale <ar\|en>` | لغة التطبيق ثم إعادة تشغيله |
| `ime <install\|enable\|disable\|status>` | لوحة مفاتيح ADBKeyboard (تُثبَّت تلقائيًا عند أول كتابة عربية) |
| `shot [NAME]` | لقطة → `build/emu/NAME.png` ويطبع المسار |
| `dump` | شجرة uiautomator مقروءة: النصوص/الوصف/الحدود/مراكز اللمس |
| `texts` | نصوص الشاشة فقط، سطر لكل وسم |
| `sides [LABEL=L\|R]…` | أي جهة من مركز الشاشة لكل وسم؛ كل تأكيد يفشل بصوت عالٍ (دليل RTL رقمي) |
| `wait <نص\|id:…> [ثوانٍ]` | انتظار ظهور وسم (افتراضي 20ث) |
| `wait-gone <نص\|id:…> [ثوانٍ]` | انتظار اختفاء وسم (مثل إغلاق حوار/ورقة) |
| `evidence [NAME]` | لقطة + XML + النافذة المركّزة + الوسوم في أمر واحد |
| `focus` | النافذة المركّزة وحالة لوحة المفاتيح |
| `log [LINES]` | logcat الأخير لعملية التطبيق |
| `crash` | مخزن الانهيارات + آخر `exit-info` |
| `check <وسم>… [--timeout ث] [--clear-crash]` | `exit 0` فقط إذا ظهرت كل الوسوم، والعملية حيّة، ومخزن الانهيارات نظيف |
| `tap <نص\|id:SUFFIX\|@X,Y> [--index N] [--exact]` | لمس وسم؛ يفضّل الحاوية القابلة للمس |
| `longtap …` | ضغط مطوّل (800ms) |
| `swipe <up\|down\|left\|right> [نسبة]` | سحب من منتصف الشاشة |
| `swipe --raw X1 Y1 X2 Y2 [MS]` | سحب بإحداثيات صريحة |
| `key KEYCODE` | مفتاح، مثل `KEYCODE_BACK` |
| `type [--clear] [--enter] <نص>` | كتابة نص في الحقل المركّز (و`--clear` يفرغه أولًا) |
| `paste <نص>` | نفس مسار IME (الاسم باقٍ للتوافق؛ صورة API 35 هذه بلا `cmd clipboard`) |
| `record start [NAME]` / `record stop` | تسجيل شاشة mp4 في `build/emu/` |
| `frames <mp4> [عدد] [--motion]` | إطارات PNG؛ `--motion` يحتفظ فقط بما تغيّر فعلًا |
| `notify [--timeout ث]` | يرسل إشعار التطبيق التجريبي عبر مستقبل التصحيح (لا زر واجهة) ويقرأ `NotificationRecord` من `dumpsys` كدليل |
| `androidtest [وحدة…]` | `connectedDebugAndroidTest` على المحاكي (افتراضيًا: كل وحدة فيها `androidTest`) |

كل أمر يتصل بالجهاز يتحقق منه أولًا ويطبع سببًا واحدًا واضحًا عند الفشل (لا «success» كاذب).
الأداة تتعامل مع المحاكي فقط (`emulator-*`)؛ أي جهاز حقيقي متصل يُتجاهل بحسب سياسة `AGENTS.md`.

## وصفات عمل

### 1) التحقق من تغيير واجهة

```bash
# بعد بوابة البناء: ./gradlew :app:assembleDebug (وفق AGENTS.md، مرة واحدة في النهاية)
scripts/emu.sh smoke                  # إقلاع + تثبيت + إعادة تشغيل + تجاوز الجولة + إثبات الرئيسية
scripts/emu.sh tap "مكتبتي"
scripts/emu.sh shot library
scripts/emu.sh dump | grep "قائمة الانتظار"      # دليل نصي يمكن اقتباسه
```

إن أردت التحكم يدويًا بدل `smoke`: `boot` ثم `install` ثم `launch` ثم `tap "تخطّي"` (أو `"Skip"`)
ثم `wait "استكشف"`. الإقلاع الافتراضي يحافظ على قسم بيانات الجهاز، فجولة الترحيب تظهر فقط بعد
`reset-app` أو `boot --wipe`.

- `tap` يطابق النص أو `content-desc` بعد تجريد التشكيل والتطويل وطي (أ/إ/آ→ا، ى→ي، ة→ه)،
  لذا `tap "تخطي"` يعمل مع «تخطّي».
- عند تكرار الوسم (عنوان الشاشة + تبويب) يطبع المرشحين مرقّمين ويختار القابل للمس.
  للانتقاء اليدوي: `tap "استكشف" --index 1`.
- عناصر Compose غالبًا بلا `resource-id`؛ استخدم النص/الوصف. حوارات النظام لها معرّفات
  مثل `id:permission_allow_button`.
- `install` يطبع إصدار الحزمة، ويحذّر إن كان APK أقدم من أي ملف Kotlin؛ لا تتجاهل التحذير.
- للبحث باللاتينية: `tap "بحث"` ثم `tap "ابحث عن فيلم أو مسلسل أو شخص"` ثم `type --enter "dune"`.

### 2) العربية والإنجليزية

```bash
scripts/emu.sh locale ar
scripts/emu.sh texts | head            # مسلسلات / أفلام / استكشف…
scripts/emu.sh locale en
```

`reset-app` قد يمسح تجاوز اللغة الخاص بالتطبيق؛ أعد `locale ar` بعده إن احتجت العربية.
الجهاز نفسه بالإنجليزية، لذلك تظهر أسماء الأقسام بالإنجليزية قبل ضبط اللغة.

### 2ب) الكتابة العربية الحقيقية (IME)

`adb shell input text` يُسقط كل ما فوق U+007F، لذا العربية تحتاج لوحة مفاتيح تقبل البثّ:
`type` يثبّت `ADBKeyboard` ويختاره من نفسه عند أول نص غير لاتيني (تنزيل مرة واحدة،
يُخزَّن في `build/emu/tools/`).

```bash
scripts/emu.sh tap "بحث"
scripts/emu.sh tap "ابحث عن فيلم أو مسلسل أو شخص"
scripts/emu.sh type --clear --enter "الفيل الأزرق"
scripts/emu.sh texts | head -6        # يجب أن تظهر نتائج عربية من TMDB
```

استخدم `--clear` في كل تشغيل بعد الأول: الحقل يُلحق الجديد بالقديم فتصبح العبارة
«كازابلانكاالفيل الأزرق» ولا نتائج — ويُقرأ ذلك خطأً كعيب في التطبيق.

- البثّ يُرسَل بـBase64 (`ADB_INPUT_B64`)، فلا تُشوّهه علامات التنصيص ولا التشكيل ولا الأرقام العربية.
- `ime status` يقول: مثبّتة؟ مفعّلة؟ مختارة؟ أين الـAPK؛ و`ime disable` يعيد لوحة النظام (`ime reset`).
- الكتابة تذهب إلى **الحقل المركّز**: المس حقل البحث أولًا، وإلا يذهب النص إلى العدم بصمت —
  لذلك `type` يفحص الشجرة أولًا ويفشل بسطر صريح عند غياب التركيز:
  `emu: error: no focused text field; tap it first`.
- اللوحة مخفية مع ADBKeyboard، فلا تزيح تخطيط اللقطات.
- أول استخدام يحتاج شبكة (تنزيل الـAPK من GitHub)؛ بعده يعمل بلا إنترنت.

### 3) خريطة الشاشات (تسميات ثابتة للمس)

| الشاشة | الوصول |
|---|---|
| استكشف (البداية) | تبويب «استكشف»؛ البحث عبر وسم «بحث» ثم حقل «ابحث عن فيلم أو مسلسل أو شخص» |
| التفاصيل | المس ملصق عمل في «استكشف» (وصفه = اسم العمل)، أو `details?id=…` |
| المكتبة | تبويب «مكتبتي»: «قائمة الانتظار»، «تمت المشاهدة»، «تقييماتي»، «قوائمي» |
| الإشعارات | ملحق «الإشعارات» من «الإعدادات»، أو رابط `tvt://notifications` (شاشة مكدّسة، ليست تبويبًا) |
| الملف الشخصي | تبويب «الملف الشخصي»: «الإعدادات»، «مشاركة الملف الشخصي»، «النسخة الاحتياطية»، «عرض الكل» |
| الإعدادات | «الإعدادات» من الملف الشخصي أو `tvt://settings` |
| الجولة التعريفية | أول تشغيل، أو «عرض الجولة التعريفية» في الإعدادات، أو `reset-app` |

اعتبر التسميات أعلاه نقاط ربط؛ للتحقق استخدم `texts`/`dump` دائمًا، فعناوين الأقسام تتغيّر مع البيانات.
الشاشات المفتوحة من رابط عميق تُدفع **فوق** تبويب البداية (بلا شريط سفلي، و«رجوع» للخلف)،
بينما التبويبات جذور لها شريط سفلي. في RTL ينعكس ترتيب التبويبات؛ المس بالاسم لا بالإحداثيات.
`KEYCODE_BACK` من تبويب جذر يخرج من التطبيق (سلوك Android)؛ للعودة استخدم `launch` أو المس التبويب.

### 4) الروابط العميقة (تتجاوز التنقل وتختصر الطريق)

```bash
scripts/emu.sh launch "tvt://settings"
scripts/emu.sh launch "tvt://notifications"
scripts/emu.sh launch "tvt://details?type=tv&id=1399"
scripts/emu.sh launch "tvt://person?id=287"
scripts/emu.sh launch "https://shownow.pages.dev/browse.html?type=movie"   # شبكة الأفلام
```

(`browse` متاح عبر رابط الويب فقط، لا عبر `tvt://`.)

بعد كل فتح تحقق بـ`texts`/`dump` قبل الاعتماد على الحالة.

### 5) حوار الأذونات وأول تشغيل

```bash
scripts/emu.sh reset-app
scripts/emu.sh launch
scripts/emu.sh tap id:permission_allow_button
scripts/emu.sh tap "تخطّي"          # أو "Skip"
scripts/emu.sh wait "استكشف"
```

`smoke` يتعامل مع الحوار والجولة تلقائيًا. لاختبار مسار الرفض استخدم
`tap id:permission_deny_button` ثم تحقق من شاشة الإشعارات.

### 5ب) إثبات وصول الإشعار (لا يكفي «زر موجود»)

```bash
scripts/emu.sh notify        # يمنح الصلاحية، يبثّ أمر مستقبل التصحيح، ثم يقرأ dumpsys
```

يطبع سطر `NotificationRecord(...)` الجديد واسم القناة، ويخرج بـ0 فقط إذا ظهر سجل جديد للحزمة.
هذا دليل النظام نفسه (ما يراه المستخدم في الدرج)، لا مجرّد نجاح ضغطة في الواجهة:

```
posted:
  pkg=com.alfifi.tvtracker.debug user=UserHandle{0} id=1 ... channel=tvt_episode_updates_v1
notification OK (1 new record for com.alfifi.tvtracker.debug)
```

يعمل `notify` على نسخ التصحيح فقط عبر مستقبل `DebugNotifyReceiver` (لا وجود لزر تجربة في واجهة الإصدار)،
ويثبت مسار النشر والقناة والصلاحية في ثوانٍ. للحالات التي تفشل، يبقى `build/emu/notify-fail.png`.

### 5ج) اختبارات الأجهزة (androidTest)

`core/database` فيه 34 ملف اختبار هجرة/استعلام (إجمالي 36 ملف androidTest مع `app` و`core:data`) لا تعمل على JVM؛ كانت تُشغَّل يدويًا فقط:

```bash
scripts/emu.sh boot
scripts/emu.sh androidtest                    # كل وحدة فيها androidTest
scripts/emu.sh androidtest core:database      # وحدة واحدة
```

الأمر يضبط `ANDROID_SERIAL` و`LC_ALL=C.UTF-8` و`JAVA_HOME` (كما في بوابة `AGENTS.md`) ويشغّل
`connectedDebugAndroidTest` في المقدّمة. زمن التشغيل المقاس يختلف مع عدد الاختبارات وحالة المحاكي.
عند الفشل تبقى التقارير في `<module>/build/reports/androidTests/`.

**لا تخلطها بالبوابة**: `androidtest` ليست `detekt`/`testDebugUnitTest`، وتُشغَّل عند الحاجة
(تغيير مخطط Room/هجرة/استعلام) لا في كل بطاقة.

### 6) الأدلة الحركية (سحب/تبويب/تراجع)

```bash
scripts/emu.sh record start gesture
scripts/emu.sh swipe left 0.7
scripts/emu.sh record stop
scripts/emu.sh frames build/emu/gesture.mp4 --motion
```

`--motion` يستخرج الإطارات التي تغيّرت صورتها فقط، وهي الدليل على أن السحب حرّك شيئًا فعلًا.
هذه أهم طريقة للإمساك بأعطال «حلقة السحب للقراءة» و«التراجع الميت» التي لا تكشفها اختبارات الوحدة.

### 7) إثبات تغيير بصري دون رؤية الصورة

حين لا يستطيع النموذج عرض الصور، «التغيير» و«الرجوع للحالة السابقة» يُثبتان رقميًا:

```bash
scripts/emu.sh shot before
scripts/emu.sh tap "قائمة الانتظار"        # إضافة/إزالة من القائمة
scripts/emu.sh shot added
xy=$(scripts/emu.sh wait --point "تراجع" 5) # شريط «تراجع» قصير العمر (~4ث)
scripts/emu.sh tap "@$xy"                   # فورًا: لا dump جديد
scripts/emu.sh wait-gone "تراجع" 10
scripts/emu.sh shot after

scripts/emu.sh compare build/emu/before.png build/emu/added.png \
    --ignore-top 128 --ignore-bottom 63     # تغيّر: exit 0 + نسبة + bbox
scripts/emu.sh compare build/emu/before.png build/emu/after.png \
    --ignore-top 128 --ignore-bottom 63     # عاد: IDENTICAL + exit 1
```

- `compare` يخرج `0` إذا تغيّر شيء، و`1` إذا تطابقت الصور، ويكتب صورة فرق حمراء في `build/emu/`.
- `wait --point` يعيد إحداثيات فور العثور على الوسم؛ استخدم `tap "@x,y"` به مباشرة.
  **لا تدرج `texts` أو `dump` أو `shot` إضافيًا بينهما**: كل `dump` يكلّف 1–2ث والشريط يختفي بعد ~4ث.
- `--ignore-top/--ignore-bottom` ضروريان عمليًا: ساعة شريط الحالة وشرائط النظام تتغيّر دائمًا.
  عند استثنائهما، تراجع صحيح يعطي `IDENTICAL` (تحققنا من ذلك على «كثيب»).
- بقايا صغيرة (0.1–0.5%) طبيعية من تموّج اللمس (ripple) أو صور الشبكة؛ استخدم `--threshold`
  أعلى أو التقط بعد اختفاء الشريط.
- هذا يقيس «حدث تغيير/رجوع»، لا «التغيير الصحيح»؛ أرفق معه سطر `texts`/`dump` المناسب.

### 8) تشخيص فشل

```bash
scripts/emu.sh status
scripts/emu.sh focus
scripts/emu.sh log 300
scripts/emu.sh crash
```

- `log` يُظهر logcat العملية الحالية فقط؛ `crash` يضم مخزن الانهيارات و`exit-info`.
- `check` هو الفحص المجمّع قبل قول «تم»: وسوم موجودة + العملية حيّة + لا FATAL/ANR:

  ```bash
  scripts/emu.sh restart "tvt://settings"
  scripts/emu.sh check "الإعدادات" "المظهر" --clear-crash --timeout 8
  # ok   الإعدادات @ 828,212
  # ok   no fatal exception / ANR in the crash buffer
  # check OK (2 labels, process alive, crash buffer clean)
  ```

  في RTL استخدم `sides` لتأكيد الانعكاس رقميًا بدل التخمين من الصورة:

  ```bash
  scripts/emu.sh sides "الملف الشخصي=L" "استكشف=R"
  # R  x=953   استكشف      ← الشريط السفلي مقلوب كما ينبغي
  # sides OK (2 assertions)
  ```
- إذا فشل `uiautomator dump` فغالبًا الشاشة في حركة أو مقفلة؛ الأداة تعيد المحاولة 3 مرات،
  و`boot` يعطّل الحركات عالميًا على المحاكي.

## 9) التحقق من حساب Google Drive والنسخ والروابط

> يحتاج إعدادًا خارج المستودع: `google-oauth.properties` (Client ID عام لنسختي debug/release) وحساب
> Google اختباري مملوك للمالك. لا تكتب معرّفات/حسابات حقيقية أو رموز OAuth في المستودع أو اللقطات أو
> `build/emu/`. يجب أن يكون العميل من نوع **Android** ومُفعَّلًا فيه **Enable custom URI scheme**،
> ويكون redirect بصيغة `com.googleusercontent.apps.<client-id-prefix>:/oauth2redirect`.

```bash
scripts/emu.sh boot && scripts/emu.sh install
scripts/emu.sh launch "tvt://cloudAccount"
scripts/emu.sh texts                       # شاشة الحساب قبل الاتصال: «الاتصال بحساب Google» + تنبيه التشفير
scripts/emu.sh sides "الحساب=R" "رجوع=R"   # دليل RTL
scripts/emu.sh check "الاتصال بحساب Google" --clear-crash --timeout 8
```

- عند غياب `google-oauth.properties` يظهر خطأ «تعذّر فتح صفحة تسجيل الدخول» (OAUTH_UNAVAILABLE) ولا طلب
  شبكة؛ هذه هي الحالة القابلة للتحقق في بيئة بلا أسرار.
- مع إعداد صحيح: المس «الاتصال بحساب Google» يفتح Custom Tab؛ بعد الموافقة تعود إلى شاشة الحساب، ثم
  أدخل عبارة المرور (6 أحرف + رقم) واسم العرض → «حفظ أول نسخة» → «آخر نسخة» يتحدث. تحقق من الملفات في
  Google Drive: `TVT Backups` خاص، و`TVT Shares` منفصل عند إنشاء رابط.
- فشل عبارة المرور على جهاز آخر: أدخل عبارة خاطئة في «استعادة نسخة موجودة» → «عبارة المرور غير صحيحة»
  دون استبدال بيانات محلية.
- إبطال الإذن من إعدادات حساب Google ثم «حفظ الآن» → «انتهت صلاحية الاتصال. أعد الربط...» دون مسح محلي.
- «حذف نسخي من Google Drive» يحذف مجلدات/ملفات التطبيق فقط ويبقي بيانات الجهاز.
- رابط عام: `scripts/emu.sh launch "https://shownow.pages.dev/share?file=<id>&token=<token>"` من
  جهاز/حساب آخر (أو متصفح بلا تسجيل دخول) → يفتح الملف العام؛ بعد الإلغاء/التجديد يعرض «الرابط غير صالح
  أو أُلغي»؛ رابط قديم `?cloudProfile=` يعرض «روابط الحساب القديمة لم تعد تعمل...».
- الترقية: ثبّت نسخة سابقة فيها بيانات محلية ثم ثبّت الجديدة فوقها → البيانات باقية والجلسة القديمة
  مسجّلة خروج؛ لا تُحذف نسخ قديمة من أي تخزين سابق.
- احفظ أدلة `build/emu/` (لقطة + `texts`/`check`/`sides`) ولا تحذفها. إن تعذّر إعداد OAuth حقيقي فوثّق
  ذلك صراحةً: الوحدة والبوابة وكتابة الملفات مغطاة باختبارات وهمية، وإثبات المحاكي يبقى على الحالة غير المرتبطة.

## قيود معروفة (لا تحاول الالتفاف عليها)

- **الكتابة العربية** تعمل الآن عبر IME (انظر «2ب»)، لا عبر `adb input`: لا تعُد إلى `locale en`
  كحلٍّ للكتابة، ولا تخترع «حافظة». `paste` أصبح مرادفًا لمسار IME.
- **المحاكي بلا نافذة**: لا يوجد «مشاهدة»؛ اللقطات في `build/emu/` هي العين. بعض النماذج
  (بما فيها بيئات لا تدعم الصور) تعتمد على `dump`/`texts`؛ اذكر ذلك صراحة بدل ادعاء معاينة.
- **الحركات معطّلة** عبر `settings put global …_animation_scale 0` لتثبيت اللمس والسحب.
  لفحص حركة حقيقية أعد القيم إلى `1` ثم أعد التعطيل بعد الفحص.
- **أدوات اختيارية:** `compare` يحتاج `Pillow` (`python3 -c 'import PIL'`)؛ و`frames` يحتاج ffmpeg حديثاً يدعم `-fps_mode vfr`. في نسخة التصحيح قد يظهر حوار صلاحية الإشعارات من `LeakCanary` أثناء الاستخدام — هذا سلوك أداة التصحيح لا مسار إشعارات التطبيق.
- **الإقلاع الافتراضي لا يمسح بيانات التطبيق:** يبقى قسم البيانات بين الإقلاعات. أعد `install`
  بعد كل بناء، و`smoke` يتولى التثبيت وتجاوز الجولة. استخدم `reset-app` لبداية بيانات تطبيق نظيفة،
  و`boot --wipe` لبداية جهاز بيضاء، و`boot --cold` إن أردت إقلاعًا بلا snapshot.
- المحاكي يبقى حيًا بعد انتهاء أمر الأداة (يفصل نفسه بـ`setsid`)؛ أوقفه بـ`stop` عند الانتهاء.

## العلاقة ببوابات AGENTS.md

- لا تشغّل Gradle في الخلفية، ولا `--offline`، والبوابة الكاملة مرة واحدة في نهاية البطاقة.
- بعد `assembleDebug` ثبّت الناتج الجديد: `scripts/emu.sh install`.
- لا تعلن نجاح تحقق واجهة دون اقتباس سطر من `dump`/`texts` أو مسار لقطة/إطار من `build/emu/`.
- `scripts/emu.sh check …` هو الشكل القابل للتحقق من «لا انهيار ولا نص مفقود»؛ أرفق سطره في التقرير.
- تغيير يمسّ الإشعارات ⇒ `scripts/emu.sh notify` (سطر `NotificationRecord`) قبل قول «تم».
- تغيير يمسّ Room/الهجرات ⇒ `scripts/emu.sh androidtest <الوحدة>` بعد البوابة.
- تغيير يمسّ RTL ⇒ `scripts/emu.sh sides` بتأكيدات صريحة، لا وصف بصري.
