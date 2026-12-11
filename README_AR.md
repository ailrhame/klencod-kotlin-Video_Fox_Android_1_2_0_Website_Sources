# Video Fox 1.1.0 — Android + Gateway

تطبيق Android أصلي مبني بـ Kotlin وJetpack Compose، مستند إلى عقد API الموجود في `movie.py`.
لا توجد شاشة إدخال مفتاح داخل التطبيق. مفتاح مزوّد البيانات يبقى في Cloudflare Worker ولا يُضمّن في APK.

## ما أُنجز في هذه النسخة

- واجهة عربية افتراضية مع تبديل فوري إلى الإنجليزية، ودعم RTL/LTR.
- بحث شامل أو حسب النوع (أفلام / مسلسلات) مع ترقيم الصفحات.
- تفاصيل الأعمال، التقييم والتصنيف والوصف والإعلان عند توفرها.
- مواسم وحلقات، وجلب بيانات الحلقة وسيرفراتها.
- مشغل داخلي Media3 مع دعم Progressive وHLS وDASH، وخيار فتح الرابط بمشغل خارجي.
- أيقونة Launcher مخصصة باسم Video Fox، إضافة إلى علامة الثعلب في رأس الواجهة.
- لا توجد خانة API Key أو إعدادات مفتاح في التطبيق.

## 1) نشر بوابة API الآمنة (مطلوب مرة واحدة لمالك التطبيق)

البوابة وسيط صغير يمرر المسارات المحددة فقط إلى مزوّد البيانات، ويضيف المفتاح من Secret محفوظ في Cloudflare. لا تجعل المفتاح في `gradle.properties` أو داخل التطبيق.

المتطلبات: حساب Cloudflare، وNode.js/npm، وWrangler.

من مجلد `worker` نفّذ:

```bash
npm install --global wrangler
wrangler login
wrangler secret put ARABY_KEY
wrangler deploy
```

عند طلب `ARABY_KEY` ألصق مفتاح الخدمة الموجود لديك في بيئة موثوقة. لا تضعه في ملف أو ترسله ضمن المحادثة. بعد النشر سيظهر عنوان شبيه بـ:

`https://video-fox-gateway.<your-account>.workers.dev`

اختبر أن العنوان يعيد JSON لطلب بحث تجريبي، بإضافة `/api/search?q=test&page=1`.

## 2) ربط عنوان البوابة بالتطبيق

في `gradle.properties` أضف السطر التالي مع استبدال النطاق بعنوان Worker الحقيقي:

```properties
VIDEOFOX_API_BASE_URL=https://video-fox-gateway.<your-account>.workers.dev/api
```

أو من GitHub افتح `Settings → Secrets and variables → Actions → New repository secret`، وأنشئ Repository Secret باسم `VIDEOFOX_API_BASE_URL` واجعل قيمته عنوان البوابة مع `/api` في النهاية. الـ Workflow يمرر هذا السر إلى Gradle عند البناء.

يوصى أيضاً بإضافة قاعدة Rate Limiting في Cloudflare على المسار `/api/*` للحد من إساءة استخدام البوابة العامة.

إذا لم يُضبط العنوان، يستطيع التطبيق الفتح طبيعياً، لكن البحث يعرض رسالة بأن بوابة الخدمة غير مهيأة؛ لن يطلب من المستخدم مفتاحاً.

## 3) عقد API المستخدم

المسارات مطابقة لما يستهلكه `movie.py`:

- `GET /api/search?q={query}&type={movie|series}&page={page}`
- `GET /api/movies/{work_id}`
- `GET /api/series/{work_id}`
- `GET /api/episodes/{episode_id}`

الحقول المعتمدة: `id`, `type`, `title`, `year`, `rating.tmdb`, `genres`, `runtime`, `description`, `trailer`, `servers`, `seasons`, `episodes`, `label`, `name`, `quality`, `url`.
لا يفترض المشروع وجود API للصور أو قوائم رائجة لأن `movie.py` لا يثبت ذلك.

## 4) بناء APK

- افتح مجلد `VideoFox` في Android Studio، ثم Sync Gradle وBuild APK.
- أو ارفع محتويات المجلد إلى مستودع GitHub وشغّل `Video Fox Android Build` من Actions.
- الناتج: `app/build/outputs/apk/debug/app-debug.apk`.

## الأمان والقيود

- المفتاح كان نصاً صريحاً في `movie.py` المرفق، لذا اعتبره مكشوفاً ودوّره لدى المزوّد إذا كانت الخدمة تسمح بذلك.
- لا يوجد في هذا المستودع مفتاح صالح مضمّن داخل التطبيق، ولا خادم Cloudflare منشور تلقائياً؛ يلزم نشر Worker مرة واحدة وإضافة عنوانه للبناء.
- لا يستطيع التطبيق ضمان عمل كل سيرفر: قد تتطلب بعض الروابط Headers أو Cookies أو DRM أو صيغة غير مدعومة. تمت إضافة HLS وDASH إلى المشغل، لكن يلزم اختبار الروابط الفعلية.
- روابط HTTPS هي الخيار المدعوم افتراضياً؛ إعداد Android يمنع cleartext HTTP.
- لم يُجرَ اختبار حي على API من بيئة الإنشاء، ولم يُثبت بناء APK بعد في هذه البيئة. يجب اعتبار GitHub Actions نتيجة التحقق النهائية.

## Video Fox 1.2.0 — Website Sources

أضيفت شاشة «مصادر المواقع» لإدارة روابط المواقع وحفظها محلياً، مع فحص الرابط عبر HTTP(S) وقراءة بيانات Schema.org JSON-LD العامة من صفحات HTML. عند العثور على Movie أو TVSeries أو TVEpisode تظهر العناصر التي اكتُشفت داخل بطاقة المصدر.

### حدود الاكتشاف التلقائي

لا يمكن ضمان تحويل أي رابط موقع إلى مكتبة أفلام كاملة بمجرد إدخال الرابط. الإصدار الحالي يتعرف تلقائياً على البيانات المنظمة العامة (Schema.org JSON-LD) فقط. إذا كان الموقع يستخدم HTML مخصصاً أو JavaScript ديناميكياً أو API خاصاً، فسيحتاج إلى Extractor/Adapter مستقل ومراجعته قبل تفعيله. لا يتم تجاوز تسجيل الدخول أو الاشتراكات أو CAPTCHA أو DRM أو أي حماية وصول.

### نموذج محول المصدر

- `SourceEngine`: إدارة الروابط وفحص الصفحات.
- `VideoSource`: تعريف المصدر المحفوظ.
- `SourceInspection`: نتيجة فحص المصدر.
- `SourceMedia`: عنصر فيلم/مسلسل مكتشف وبياناته المنظمة.

الخطوة التالية لتفعيل كتالوج موحد فعلياً هي إضافة محول مخصص لكل موقع معتمد، ثم توحيد عناصره في نموذج كتالوج واحد وربط روابط المشاهدة بالمشغل بعد التحقق من صلاحية استخدامها.

### التحقق

- اختبارات Cloudflare Worker: 4/4 ناجحة.
- لم يُنفذ بناء Android محلياً في بيئة التحرير لعدم توفر Gradle/Android SDK هنا. يجب تشغيل GitHub Actions للتحقق من تجميع Kotlin وCompose قبل اعتبار APK جاهزاً.
