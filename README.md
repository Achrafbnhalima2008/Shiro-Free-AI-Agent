# وكيل الذكاء الاصطناعي المجاني لأندرويد (Free AI Agent Android)

تطبيق أندرويد حديث مبني بـ **Kotlin + Jetpack Compose + Material 3** يعمل كـ **وكيل ذكاء اصطناعي (AI Agent)** متكامل مع دعم الواجهة العربية (RTL)، وأدوات مدمجة تعمل على الجهاز، وتبديل تلقائي (Auto-Fallback) بين 5 مزودين مجانيين متوافقين مع OpenAI API، وجاهز تماماً للتجميع عبر **GitHub Actions**.

## المزودون المجانيون المدمجون

| المزود | طريقة الوصول | الحصة المجانية | عنوان Base URL |
|---|---|---|---|
| **AI Horde** | بدون مفتاح (المفتاح المجهول `0000000000`) | مجاني بالكامل، مع أولوية في الطابور | `https://oai.aihorde.net/v1` |
| **APIsFreeLLM** | بدون مفتاح (مع محدد معدل 1 طلب/ثانية مدمج) | 1 طلب/ثانية لكل IP | `https://api.apillmfree.com/v1` |
| **Inferway** | حساب مجاني (أدخل مفتاح API من تبويب المزودون) | 2 مليون token/يوم | `https://api.inferway.ai/v1` |
| **Kitani** | حساب مجاني (أدخل مفتاح API من تبويب المزودون) | 200 طلب/يوم | `https://api.kitani.ai/v1` |
| **uncensored-llm.sbs** | بدون مفتاح | يدّعي المجانية بالكامل | `https://uncensored-llm.sbs/v1` |

## ميزات وكيل الذكاء الاصطناعي (AI Agent)

- **محرك وكيل هجين (Hybrid ReAct + Tool Calling):** يدعم استدعاء الأدوات عبر جميع المزودين المجانيين حتى النماذج التي لا تدعم Function Calling الأصلي من OpenAI، مع عرض خطوات التفكير وتنفيذ الأدوات بشكل قابل للطي داخل المحادثة.
- **أدوات مدمجة تعمل مباشرة على الهاتف:**
  - `calculator`: آلة حاسبة علمية دقيقة (`+ - * / ^ % sqrt sin cos tan ln log pi e`).
  - `device_datetime`: التاريخ والوقت والمنطقة الزمنية بدقة.
  - `web_fetch`: قراءة محتوى الروابط العامة وصفحات الويب وتلخيصها.
  - `save_note` / `list_notes` / `search_notes` / `delete_note`: ذاكرة دائمة وملاحظات محفوظة محلياً للوكيل.
  - `device_info`: معلومات الجهاز ونسبة البطارية.
- **جلب النماذج تلقائياً (`GET /models`) واختبار الاتصال:** لكل مزود مع إمكانية تعديل الـ Base URL أو إدخال أي Model ID يدوياً.
- **التحويل التلقائي (Auto-Fallback):** عند انشغال مزود أو تجاوز الحصة، يتحول تلقائياً للمزود المجاني الجاهز التالي.

## طريقة التجميع عبر أدوات GitHub (GitHub Actions)

المشروع يحتوي مسبقاً على ملف التجميع التلقائي `.github/workflows/android-build.yml` وملفات Gradle Wrapper (`gradlew`).

1. أنشئ مستودعاً جديداً على GitHub وارفع محتويات هذا المشروع إليه:
   ```bash
   git add .
   git commit -m "Initial commit: Free AI Agent Android"
   git branch -M main
   git remote add origin https://github.com/<USERNAME>/<REPO>.git
   git push -u origin main
   ```
2. انتقل إلى تبويب **Actions** في مستودعك على GitHub.
3. سيبدأ سير العمل **Build Android APK** تلقائياً (أو يمكنك تشغيله يدوياً عبر زر **Run workflow**).
4. بعد انتهاء التجميع (حوالي 2–3 دقائق)، ستجد ملفات APK جاهزة للتحميل في قسم **Artifacts**:
   - `FreeAIAgent-debug-apk` (جاهز للتثبيت المباشر على هاتفك أندرويد)
   - `FreeAIAgent-release-apk`

### توقيع نسخة Release اختيارياً عبر GitHub Secrets

إذا أردت توقيع `Release APK` تلقائياً، أضف الأسرار التالية في `Settings -> Secrets and variables -> Actions`:
- `KEYSTORE_BASE64`: محتوى ملف `.jks` مشفّر بـ Base64
- `KEYSTORE_PASSWORD`: كلمة مرور الـ Keystore
- `KEY_ALIAS`: الاسم المستعار للمفتاح
- `KEY_PASSWORD`: كلمة مرور المفتاح

## التجميع محلياً

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```
