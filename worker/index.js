const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization",
  "Content-Type": "application/json; charset=utf-8"
};
const json = (data, status = 200) => new Response(JSON.stringify(data), {status, headers:cors});
const now = () => new Date().toISOString();
function authorized(request, env) {
  const token = env.APP_ACCESS_TOKEN;
  return !!token && request.headers.get("Authorization") === "Bearer " + token;
}
function validId(value) { return typeof value === "string" && /^[A-Za-z0-9_-]{8,80}$/.test(value); }

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, {headers:cors});
    if (request.method === "GET" && url.pathname === "/health") {
      return json({status:"ok", service:"Yemen Mobile Bridge", version:"0.2.0"});
    }
    if (!authorized(request, env)) return json({error:"Unauthorized"}, 401);
    if (!env.DB) return json({error:"D1 binding is not configured"}, 503);

    if (request.method === "POST" && url.pathname === "/device/register") {
      const body = await request.json().catch(()=>null);
      if (!body || !validId(body.device_id)) return json({error:"Invalid device_id"},400);
      await env.DB.prepare("INSERT INTO devices(device_id,label,last_seen) VALUES(?,?,?) ON CONFLICT(device_id) DO UPDATE SET label=excluded.label,last_seen=excluded.last_seen")
        .bind(body.device_id, String(body.label || "Android").slice(0,80), now()).run();
      return json({ok:true, device_id:body.device_id});
    }

    if (request.method === "POST" && url.pathname === "/device/report") {
      const body = await request.json().catch(()=>null);
      if (!body || !validId(body.device_id) || typeof body.report !== "string" || body.report.length > 16000)
        return json({error:"Invalid report"},400);
      await env.DB.prepare("INSERT INTO devices(device_id,label,last_seen,last_report) VALUES(?,?,?,?) ON CONFLICT(device_id) DO UPDATE SET last_seen=excluded.last_seen,last_report=excluded.last_report")
        .bind(body.device_id,"Android",now(),body.report).run();
      return json({ok:true});
    }

    if (request.method === "GET" && url.pathname === "/device/poll") {
      const deviceId = url.searchParams.get("device_id");
      if (!validId(deviceId)) return json({error:"Invalid device_id"},400);
      await env.DB.prepare("INSERT INTO devices(device_id,label,last_seen) VALUES(?,?,?) ON CONFLICT(device_id) DO UPDATE SET last_seen=excluded.last_seen")
        .bind(deviceId,"Android",now()).run();
      const row = await env.DB.prepare("SELECT id,action,params FROM commands WHERE device_id=? AND status='pending' ORDER BY created_at LIMIT 1")
        .bind(deviceId).first();
      if (!row) return json({command:null});
      const claim = await env.DB.prepare("UPDATE commands SET status='claimed',claimed_at=? WHERE id=? AND status='pending'")
        .bind(now(),row.id).run();
      if (!claim.meta?.changes) return json({command:null});
      return json({command:{id:row.id,action:row.action,params:JSON.parse(row.params || "{}")}});
    }

    if (request.method === "POST" && url.pathname === "/device/result") {
      const body = await request.json().catch(()=>null);
      if (!body || !validId(body.id) || !validId(body.device_id)) return json({error:"Invalid result"},400);
      const result = JSON.stringify(body.result ?? {}).slice(0,6000);
      const update = await env.DB.prepare("UPDATE commands SET status='completed',completed_at=?,result=? WHERE id=? AND device_id=? AND status='claimed'")
        .bind(now(),result,body.id,body.device_id).run();
      return json({ok:(update.meta?.changes || 0) > 0});
    }

    if (request.method === "POST" && url.pathname === "/admin/commands") {
      const body = await request.json().catch(()=>null);
      const allowed = ["OPEN_APN_SETTINGS","OPEN_NETWORK_SETTINGS","OPEN_WIRELESS_SETTINGS","REFRESH_DIAGNOSTICS"];
      if (!body || !validId(body.device_id) || !allowed.includes(body.action)) return json({error:"Unsupported command"},400);
      const id = crypto.randomUUID();
      const params = JSON.stringify(body.params || {});
      await env.DB.prepare("INSERT INTO commands(id,device_id,action,params,status,created_at) VALUES(?,?,?,?,?,?)")
        .bind(id,body.device_id,body.action,params,"pending",now()).run();
      return json({ok:true,id,action:body.action});
    }

    if (request.method === "POST" && url.pathname === "/analyze") {
      if (!env.OPENAI_API_KEY) return json({error:"AI provider key is not configured"},503);
      const body = await request.json().catch(()=>null);
      if (!body || typeof body.report !== "string" || !body.report.trim() || body.report.length > 16000)
        return json({error:"Invalid report"},400);
      const upstream = await fetch("https://api.openai.com/v1/responses", {
        method:"POST",
        headers:{"Authorization":"Bearer "+env.OPENAI_API_KEY,"Content-Type":"application/json"},
        body:JSON.stringify({
          model:env.OPENAI_MODEL || "gpt-4.1-mini",
          instructions:"أنت مساعد تقني لتشخيص Android وLTE وIMS/VoLTE. افصل الحقائق عن الاستنتاجات. لا تعتبر LTE دليلاً على تسجيل IMS. لا تقترح أكواد سرية أو تجاوز حماية النظام أو تعديل المودم. أعط خطوات آمنة ضمن إعدادات Android الرسمية، بالعربية.",
          input:"حلل تقرير الشبكة التالي:\n\n"+body.report,
          max_output_tokens:900,
          store:false
        })
      });
      const data = await upstream.json();
      if (!upstream.ok) return json({error:data.error?.message || "AI provider error"},upstream.status);
      const analysis = (data.output || []).filter(x=>x.type==="message").flatMap(x=>x.content||[])
        .filter(x=>x.type==="output_text").map(x=>x.text).join("\n");
      return json({analysis:analysis || "لم يصل نص تحليل."});
    }
    return json({error:"Not found"},404);
  }
};