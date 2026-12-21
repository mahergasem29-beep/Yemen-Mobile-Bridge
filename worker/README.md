# Cloudflare Worker

## إعداد
- D1 binding: `DB`، معرف قاعدة البيانات موجود في `wrangler.jsonc`.
- Secret مطلوب: `APP_ACCESS_TOKEN`.
- Secret اختياري: `OPENAI_API_KEY` للتحليل الذكي داخل التطبيق.
- المتغير: `OPENAI_MODEL` (افتراضي gpt-4.1-mini).

## النشر
أضف أسرار Cloudflare المذكورة في README الرئيسي إلى GitHub Actions، ثم شغّل workflow **Deploy AI Relay Worker**. يمكن أيضاً تشغيله تلقائياً عند تحديث ملفات worker.

## الأمان
كل المسارات عدا `GET /health` تتطلب Bearer token. أوامر الهاتف محددة بقائمة سماح، ولا يقبل الخادم أوامر نظام حرة. لا تضع مفاتيح أو رموزاً في ملفات Git.
