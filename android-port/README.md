# تحويل لعبة Godot إلى نسخة أندرويد (APK)

عُدّة تحوّل لعبة Godot **مكتبية جاهزة** (Windows/Linux/macOS) إلى APK يعمل على الأندرويد،
**بدون** أن تملك الشيفرة المصدرية للعبة. كُتبت هنا لأن الطلب كان تحويل لعبة
[*The Succubus Summoned Me To Run Her Brothel*](https://thecatthatatethefish.itch.io/the-succubus-summoned-me-to-run-her-brothel)
(مبنية بـ Godot) إلى أندرويد.

---

## 1. لماذا لا يُنفَّذ التحويل داخل مساحة العمل هذه؟

بصراحة، لأن البيئة هنا لا تستطيع ذلك، وليس لأن العملية مستحيلة:

| العائق | التفصيل |
|---|---|
| الشبكة | المسموح فقط `github.com` / `api.github.com` / `npm` / `PyPI`. `itch.io` و `dl.google.com` (Android SDK) و `objects.githubusercontent.com` (ملفات إصدارات GitHub) **كلها محجوبة**. |
| الملف | اللعبة 707MB (win) ولن تُحمَّل من itch.io أصلًا. |
| الأدوات | لا يوجد `java` ولا Android SDK ولا Godot في هذه البيئة. |
| الحفظ | حد لقطة العمل ~128MB، فالـ 700MB لا تُحفظ حتى لو نُزّلت. |

لذلك: **العُدّة تعمل على جهازك بأمر واحد**، وكل ما يمكن اختباره بدون جهازك اختُبر فعليًا هنا
(انظر [الاختبارات](#7-ما-اختُبر-فعليًا)).

---

## 2. المكوّنات

| الملف | الوظيفة |
|---|---|
| `tools/itch_download.py` | تنزيل نسخة اللعبة الرسمية من itch.io على جهازك (يتجاوز بوابة 18+ بـ `--cookie`). |
| `tools/godot_pck.py` | قراءة/فحص/استخراج حزم Godot `.pck`، ونحت الحزمة من ملف تنفيذي مدمج. |
| `tools/test_godot_pck.py` | اختبارات وحدة للصيغة (Godot 4، Godot 3، المدمجة في exe، path traversal). |
| `android-port/port_to_android.py` | يولّد مشروع الحاضن + `export_presets.cfg` ويستدعي Godot لتصدير APK. |
| `android-port/loader/zz_boot.gd` | سكربت الإقلاع: يحمّل `game.pck` ويعيد تسجيل autoloads و input map. |

---

## 3. كيف يعمل التحويل (ولماذا بهذه الطريقة)

الطريقة الشائعة — استخراج الـ pck ثم فتحه في المحرّر وإعادة التصدير — **تفشل غالبًا**،
لأن الحزمة المصدَّرة تحتوي موارد *محوّلة* (`.ctex`، `.scn`، سكربتات بايت-كود، وملفات
`.remap`) وليست الصور الأصلية، فلا يستطيع المحرّر إعادة استيرادها.

لذلك تعتمد العُدّة على مبدأ مختلف: **الـ pck يعمل كما هو على أي منصّة بنفس نسخة المحرّك.**
فنبني مشروعًا صغيرًا ("حاضن") للأندرويد يضع الحزمة الأصلية داخل الـ APK، ثم عند الإقلاع:

1. `ProjectSettings.load_resource_pack("res://game.pck", true)`
2. قراءة `project.godot` **من داخل الحزمة** بـ `ConfigFile`
3. إعادة تسجيل `[input]` في `InputMap` و `[autoload]` كعُقد في `/root`
4. `change_scene_to_file()` على `application/run/main_scene`

بذلك تبقى كل الموارد والتحويلات كما صدّرها المطوّر، ونضيف فقط طبقة إقلاع للأندرويد.

---

## 4. المتطلبات على جهازك

1. **Godot بنفس نسخة اللعبة.** العُدّة تطبع النسخة من الحزمة، مثلًا `4.3.2` ⇒ نزّل Godot
   **4.3.x** (أو أي 4.x أحدث، لكن 4.3 هو الأضمن). من `godotengine.org/download` — النسخة
   العادية (GDScript) وليست `.NET`، إلا إن كانت اللعبة مبنية بـ C#.
2. **Export Templates** لنفس نسخة المحرّك: داخل Godot → `Editor ▸ Manage Export Templates ▸ Download and Install`.
   (الحاضن يستخدم قوالب `android_debug.apk` / `android_release.apk` الجاهزة، أي **بدون Gradle**.)
3. **JDK 17** (Temurin مثلًا). Godot يحتاجه لـ `keytool` (مفتاح التوقيع) و `apksigner` يعمل عليه.
4. **Android SDK**: `cmdline-tools` + `platform-tools` + `build-tools`
   (لـ Godot 4.3: `build-tools;34.0.0`، ولـ 4.4: `35.0.0`).
   ```bash
   sdkmanager "platform-tools" "build-tools;34.0.0"
   ```
5. داخل Godot: `Editor ▸ Editor Settings ▸ Export ▸ Android` ⇒ اضبط:
   - **Android SDK Path** = مسار `~/Android/Sdk`
   - **Java SDK Path** = مسار JDK 17 (المجلد الذي يحتوي `bin/java`)

   (هاتان القيمتان تُلزِم Godot؛ لا يكفي `ANDROID_HOME` في الصدفة.)

---

## 5. الخطوات

### أ) نزّل اللعبة على جهازك

```bash
python3 tools/itch_download.py                 # يسرد الملفات المتاحة
python3 tools/itch_download.py --only win -o ~/Downloads
```

أو نزّلها من المتصفح. إن ظهرت بوابة 18+ ولم يعمل السكربت، تجاوزها في المتصفح وانسخ
ترويسة `Cookie` من أدوات المطوّر ومرّرها بـ `--cookie "..."`.

### ب) افحص الحزمة (اختياري لكن مفيد)

```bash
python3 tools/godot_pck.py info  ~/Downloads/win_0.5.zip   # لا، هذا zip — فكّه أولًا
unzip ~/Downloads/win_0.5.zip -d ~/Downloads/succubus
python3 tools/godot_pck.py info  ~/Downloads/succubus/*.pck
python3 tools/godot_pck.py meta  ~/Downloads/succubus/*.pck
```

`info` يقول لك: نسخة المحرّك المطلوبة، هل الحزمة مشفّرة، هل المشروع .NET، وهل `project.godot` موجود.
`meta` يقول لك: اسم اللعبة، المشهد الرئيسي، الدقة، عدد الـ autoloads وإجراءات الإدخال.

### ج) ابنِ الـ APK

```bash
python3 android-port/port_to_android.py ~/Downloads/win_0.5.zip \
    --godot ~/Godot/Godot_v4.3-stable_linux.x86_64 \
    --package com.yourname.succubus \
    --name "Succubus Brothel"
```

- `--dry-run` يبني مشروع الحاضن فقط دون تصدير (للمعاينة).
- `--renderer gl_compatibility` هو الافتراضي (أوسع توافق على الأجهزة)؛ جرّب `mobile` أو
  `forward_plus` لو اللعبة كانت تستخدمهما.
- `--export release` يحتاج مفتاح توقيع إصدار (أضفه في إعدادات Godot أو استخدم `debug`).
- الناتج: `build/android/dist/<اسم اللعبة>.apk`.

### د) ثبّت وشغّل

```bash
adb install -r build/android/dist/*.apk
adb logcat -s godot:V porter:V      # لمتابعة الأخطاء
```

---

## 6. مشاكل متوقعة وحلولها

| العَرَض | السبب/الحل |
|---|---|
| `تعارض نسخ` | المحرّك ليس من نفس سلسلة نسخة اللعبة. نزّل النسخة المطابقة. |
| `اللعبة مبنية بـ Godot 3.x` | الأداة تقرأ حزم Godot 3 (والاختبارات تغطّي ذلك)، لكن مشروع الحاضن وسكربت الإقلاع مكتوبان لواجهات Godot 4، فتتوقف الأداة برسالة صريحة بدل إنتاج APK لا يقلع. |
| `دليل الحزمة مشفّر` | اللعبة تستخدم تشفير موارد (`PACK_DIR_ENCRYPTED`)؛ التحويل مستحيل بدون مفتاح المطوّر. |
| `اللعبة مبنية بـ C#/.NET` | تحتاج نسخة Godot .NET + إعادة بناء التجميعات؛ الأداة تتوقف بوضوح بدل أن تنتج APK لا يعمل. |
| شاشة سوداء | جرّب `--renderer mobile` ثم `--renderer forward_plus`؛ أو الجهاز لا يدعم Vulkan (استخدم `gl_compatibility`). |
| أزرار لوحة المفاتيح لا تعمل | لعبة مصمّمة للفأرة/اللوحة. اللمس يُحوَّل تلقائيًا إلى فأرة في Godot، لكن اختصارات لوحة المفاتيح تحتاج لوحة على الشاشة أو تعديل الواجهة (خارج نطاق الأتمتة). |
| نص صغير | `--dry-run` ثم عدّل `window/size/viewport_width/height` في `build/android/project/project.godot` وأعد التصدير. |
| `Unable to find 'apksigner'` | `build-tools` غير مثبتة أو نسختها لا تطابق target SDK (34 لـ 4.3). |
| `Release keystore not configured` | استخدم البناء `debug`، أو أنشئ مفتاحًا: `keytool -genkeypair -v -keystore release.keystore -alias game -keyalg RSA -keysize 2048 -validity 10000` ثم أدخله في إعدادات التصدير. |
| أيقونة خاطئة/افتراضية | استبدل `build/android/project/icon.png` بأيقونة 512×512 (المفضّل) وأعد التصدير. |

### ملاحظات قانونية ومحتوى
- اللعبة مجانية لكنها **محمية بحقوق مؤلفها**، وتصنيفها **18+**. التحويل هنا **لاستخدامك الشخصي**؛
  لا تنشر الـ APK أو أصول اللعبة، ولا ترفعه إلى متاجر أو مواقع، واحترم رخصة المطوّر.
- الأفضل أيضًا مراسلة المطوّر وطلب نسخة أندرويد رسمية — صفحة اللعبة مليئة بطلبات APK،
  وقد يوفّرها بنفسه بشكل أفضل من أي تحويل آلي.

---

## 7. ما اختُبر فعليًا

```bash
python3 tools/test_godot_pck.py
```

النتيجة هنا:

```
✔ Godot 4 (pck مستقل): 4 ملفًا، محرّك 4.3.2
✔ Godot 3 (pck مستقل): 4 ملفًا، محرّك 3.5.3
✔ Godot 4 (مدمجة في exe): 4 ملفًا، محرّك 4.3.2
✔ رُفض مسار الخروج من المجلد (path traversal)
✔ رُفض ملف ليس حزمة Godot
✔ meta: المشهد الرئيسي والإعدادات والـ autoload والإدخال
✔ carve: استُخرجت الحزمة من exe وبقيت صالحة
```

وتم تشغيل خط توليد المشروع كاملًا على حزمة اصطناعية:

```bash
python3 android-port/port_to_android.py fake_win.zip --dry-run --out /tmp/build
```

وأنتج `project.godot` + `zz_boot.tscn` + `game.pck` + `icon.png` + `export_presets.cfg`
بنسخة محرّك ومشهد رئيسي مقروءين من الحزمة نفسها.

**ما لم يُختبر هنا:** خطوة التصدير النهائية (`--export-debug`) لأنها تتطلب Godot + Android SDK
وهما غير متاحين في هذه البيئة. صيغة `export_presets.cfg` مكتوبة اعتمادًا على شيفرة Godot 4.3
(`editor/export/editor_export.cpp` — المفاتيح الغائبة ترجع للقيم الافتراضية للمنصّة).

---

## 8. مراجع تقنية استُند إليها

- `core/io/file_access_pack.cpp` / `.h` (Godot 4.3 و 3.5) — صيغة الـ pck، `PACK_FORMAT_VERSION = 2`، `PACK_DIR_ENCRYPTED`، `PACK_REL_FILEBASE`.
- `platform/android/export/export_plugin.cpp` — خيارات التصدير، `use_gradle_build` افتراضيًا `false`، استخدام `android_debug.apk` / `android_release.apk`، التحقق من SDK/JDK/`apksigner`، `target_sdk = 34`.
- `editor/export/editor_export.cpp` — كيف تُقرأ `export_presets.cfg` (المفاتيح الغائبة = قيم افتراضية).

---

## 9. ضبط دقيق قبل التصدير

`--dry-run` يولّد مشروعًا كاملًا قابلًا للفتح في محرّر Godot:

```bash
python3 android-port/port_to_android.py ~/Downloads/win_0.5.zip --dry-run
# ثم: افتح build/android/project في محرّر Godot
```

من داخل المحرّر يمكنك: تغيير الدقة وموضع الشاشة، تعديل `zz_boot.gd`، إضافة لوحة أزرار
على الشاشة (لمحاكاة اختصارات اللوحة)، ثم `Project ▸ Export ▸ Android ▸ Export Project`
— نفس ما يفعله السكربت بالأمر، لكن بعينك على النتيجة.
