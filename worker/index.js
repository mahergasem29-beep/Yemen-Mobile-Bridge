const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, GET, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization",
  "Content-Type": "application/json; charset=utf-8"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: cors });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    if (request.method === "GET" && url.pathname === "/health") return json({ status: "ok", service: "Yemen Mobile Bridge AI" });
    if (request.method !== "POST" || url.pathname !== "/analyze") return json({ error: "Not found" }, 404);

    if (!env.OPENAI_API_KEY || !env.APP_ACCESS_TOKEN) return json({ error: "Server secrets are not configured." }, 503);
    const auth = request.headers.get("Authorization") || "";
    if (auth !== "Bearer " + env.APP_ACCESS_TOKEN) return json({ error: "Unauthorized" }, 401);

    const raw = await request.text();
    if (raw.length > 16000) return json({ error: "Report too large." }, 413);
    let body;
    try { body = JSON.parse(raw); } catch { return json({ error: "Invalid JSON." }, 400); }
    if (typeof body.report !== "string" || !body.report.trim()) return json({ error: "Missing report." }, 400);

    const instructions = [
      "أنت مساعد تقني لتشخيص اتصالات Android وLTE وIMS/VoLTE.",
      "حلل تقرير الجهاز المرسل فقط، وافصل بين الحقائق والاستنتاجات.",
      "لا تدّع أن LTE يعني نجاح تسجيل IMS/VoLTE.",
      "لا تقترح أكواد سرية أو أوامر مخفية أو تجاوز حماية النظام أو تعديل المودم.",
      "قدّم خطوات آمنة من إعدادات الهاتف الرسمية، واذكر متى يجب التواصل مع المشغّل.",
      "إذا كانت البيانات غير كافية، وضّح ما ينقص بدقة. أجب بالعربية وباختصار منظم."
    ].join("\n");

    const upstream = await fetch("https://api.openai.com/v1/responses", {
      method: "POST",
      headers: {
        "Authorization": "Bearer " + env.OPENAI_API_KEY,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        model: env.OPENAI_MODEL || "gpt-6.3-astra",
        instructions,
        input: "حلل تقرير الشبكة التالي وقدّم التشخيص والخطوات الآمنة:\n\n" + body.report,
        max_output_tokens: 900,
        store: false
      })
    });
    const data = await upstream.json();
    if (!upstream.ok) return json({ error: data.error?.message || "AI provider error." }, upstream.status);
    const analysis = (data.output || [])
      .filter(item => item.type === "message")
      .flatMap(item => item.content || [])
      .filter(part => part.type === "output_text")
      .map(part => part.text)
      .join("\n");
    return json({ analysis: analysis || "لم يصل نص تحليل من مزود الذكاء الاصطناعي." });
  }
};
