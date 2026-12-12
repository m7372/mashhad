# مَشهد — تطبيق أندرويد (غلاف WebView)

تطبيق أندرويد يحزم استوديو «مَشهد» (ملف HTML واحد) داخل WebView أصلي.

## المحتوى
- `assets/index.html` — التطبيق كاملًا (واجهة عربية RTL، محرّر مشاهد، تصدير WebM/SRT/VTT/JSON).
- `src/com/mashhad/studio/MainActivity.java` — WebView، منتقي الملفات، جسر حفظ الملفات في «التنزيلات»، ومحرّك النطق (TextToSpeech) الذي يقرأ الشخصيات ويولّد WAV لكل مشهد.
- `src/com/mashhad/studio/AssetServer.java` — خادم محلي على 127.0.0.1 يقدّم assets بأصل http (حتى يعمل التخزين المحلي بثبات).
- `build.sh` — بناء APK موقّع دون Gradle.

## البناء
```bash
export ANDROID_SDK_ROOT=/path/to/android-sdk   # يحتاج platforms;android-34 و build-tools;34.0.0
export JAVA_HOME=/path/to/jdk-17
./build.sh
```
الناتج: `build/mashhad-studio.apk`.

## التثبيت
فعّل «تثبيت من مصادر غير معروفة» لمتصفح/مدير الملفات ثم افتح الملف.
الحزمة: `com.mashhad.studio` · الإصدار 1.2.0 · أدنى إصدار أندرويد 7.0 (API 24).

## ملاحظات
- مفتاح التوقيع `build/mashhad.jks` تجريبي (كلمة السر: mashhad). أنشئ مفتاحك الخاص قبل النشر.
- تصدير الفيديو WebM (بصوت Opus) يتم داخل WebView عبر MediaRecorder، ويُحفظ عبر الجسر في مجلد «التنزيلات».
- التعليق الصوتي يعمل بمحرّك النطق في الجهاز: يجب تثبيت بيانات صوت عربي من إعدادات أندرويد ← اللغة والإدخال ← تحويل النص إلى كلام.
- تسجيل صوتك من الميكروفون يحتاج إذن RECORD_AUDIO، ويُطلب من المستخدم عند أول تسجيل (WebChromeClient.onPermissionRequest).
- ميزات الاستنساخ والترجمة الحرة تحتاج خدمة خارجية كما هو موضّح داخل التطبيق.
