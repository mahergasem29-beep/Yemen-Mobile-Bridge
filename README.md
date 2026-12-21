# Yemen Mobile Bridge

تطبيق Android عربي لتجميع معلومات الشبكة محلياً، وفتح إعدادات الشبكة/APN الرسمية، ومشاركة تقرير تشخيص. يوجد في `worker/` خادم وسيط اختياري لإرسال التقرير إلى OpenAI Responses API.

## بناء APK
يُبنى التطبيق عبر GitHub Actions باستخدام `.github/workflows/build-apk.yml`. ناتج البناء نسخة Debug للتجربة، وليس إصداراً نهائياً للنشر في Google Play.

## نشر خادم التحليل
أُضيف سير عمل نشر يدوي إلى Cloudflare: `.github/workflows/deploy-worker.yml`. لتفعيله مرة واحدة، أضف الأسرار التالية في GitHub > Settings > Secrets and variables > Actions:
- `CLOUDFLARE_API_TOKEN`: رمز Cloudflare API بصلاحية إدارة Workers Scripts للحساب.
- `CLOUDFLARE_ACCOUNT_ID`: معرّف حساب Cloudflare.
- `OPENAI_API_KEY`: مفتاح OpenAI API (منفصل عن اشتراك ChatGPT وقد تكون له تكلفة مستقلة).
- `APP_ACCESS_TOKEN`: رمز وصول عشوائي طويل تنشئه بنفسك ولا تشاركه في المحادثات.

بعد إضافة الأسرار، شغّل يدوياً سير العمل **Deploy AI Relay Worker** من تبويب Actions. ينشر Worker باسم `yemen-mobile-bridge` ويضبط أسرار التحليل. عنوانه المتوقع: `https://yemen-mobile-bridge.<workers-subdomain>.workers.dev`. اختبر `/health` أولاً، ثم أدخل في التطبيق العنوان مع `/analyze` ورمز `APP_ACCESS_TOKEN` نفسه. لا تضع الأسرار في ملفات المستودع أو داخل APK.

ملاحظة أمنية: رمز التطبيق داخل APK يمكن استخراجه؛ لذلك لا تعتبره سراً دائماً، وفعّل حدود الطلبات (Rate Limiting) ودوّر الرمز إذا تسرب.

## حدود Android وVoLTE
- Android لا يكشف تسجيل IMS/VoLTE بشكل موثوق لكل التطبيقات والأجهزة؛ ظهور LTE لا يثبت نجاح VoLTE.
- التطبيقات العادية لا تستطيع تعديل إعدادات المودم أو إجبار IMS على التسجيل أو الكتابة الصامتة إلى APN محمي.
- التقرير والإعدادات المحلية يعملان دون إنترنت؛ تحليل الذكاء الاصطناعي يحتاج الإنترنت وخادم Worker منشوراً ومفاتيح صالحة.
- التحليل إرشادي، ولا يضمن إصلاح عطل من جهة المشغّل أو توافق البرنامج الثابت.
