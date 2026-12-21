# اختبار افتتاحية Wasteland Lewdness 0.78.0 على هاتف أندرويد

هذا اختبار للغلاف والموسيقى **الأصليين**، وليس إعلانًا عن اكتمال اللعبة. لا تحتاج إلى ADB عند تنفيذ الخطوات يدويًا.

## التجهيز

1. نزّل [ملف بناء APK التجريبي](https://github.com/djassemb00/LORD-OF-MYSTERY-/actions/runs/50842735530/artifacts/17456712097) من GitHub، وفك ملف ZIP وثبّت APK على هاتف الاختبار.
2. على الكمبيوتر، صدّر القصة من ملف HTML الأصلي:

   ```sh
   mkdir -p wasteland-android/local-story
   python3 wasteland-android/export_story.py 'google_drive/Wasteland Lewdness.html' wasteland-android/local-story/story.json
   ```

3. جهّز الوسائط الأصلية في مجلد جديد:

   ```sh
   python3 wasteland-android/prepare_assets.py \
     --archive google_drive/events.zip --audio google_drive/ghost_town.mp3 \
     wasteland-android/local-story/phone/Assets
   ```

4. انسخ `story.json` ومجلد `Assets` إلى `Download/WastelandOriginal` في الذاكرة الداخلية للهاتف. تأكد من وجود `Assets/img/events/cover.png` و`Assets/audio/ghost_town.mp3`؛ اختر المجلد `Assets` نفسه في التطبيق، لا مجلد `img`.

## الاختبار

1. فعّل وضع الطيران وتأكد من إيقاف Wi‑Fi وبيانات الهاتف. افتح التطبيق واختر **Import story pack (preview)**، ثم اختر `story.json` من الذاكرة الداخلية، لا من تطبيق سحابي.
2. اضغط **Select Assets folder** (أو **Change Assets folder**) واختر `Download/WastelandOriginal/Assets`، ثم وافق على منح التطبيق صلاحية القراءة. تحقق بصريًا من ظهور الغلاف الأصلي.
3. اضغط **Enable story audio**. تحقق من ظهور `Playing audio: ghost_town` ومن سماع الموسيقى فعليًا بعد ضبط مستوى صوت الوسائط. اضغط **Mute story audio** وتأكد من توقفها.
4. اختر رابط بدء المغامرة. تحقق من ظهور إنشاء الشخصية ومن أن زيادة `Dexterity` مرة تغيّر القيمة من 5 إلى 6 وتترك 4 نقاط.

سجّل طراز الهاتف وإصدار أندرويد، ونتيجة كل خطوة، وأي رسالة خطأ حرفيًا. نجاح اختبار المحاكي بوسائط تجريبية لا يغني عن هذه الخطوات. لا ترفع ملفات اللعبة الأصلية أو الحزمة المصدّرة إلى GitHub.
