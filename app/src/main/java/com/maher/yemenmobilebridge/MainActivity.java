package com.maher.yemenmobilebridge;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.Color;
import android.graphics.Typeface;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_PHONE = 71;
    private static final long POLL_MS = 12000;
    private TextView report, aiResult, deviceLabel;
    private EditText endpointInput, tokenInput;
    private String lastReport = "";
    private SharedPreferences prefs;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean active = false;
    private boolean commandDialogOpen = false;
    private final Runnable pollLoop = new Runnable() {
        @Override public void run() {
            if (!active) return;
            pollCommand();
            handler.postDelayed(this, POLL_MS);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("bridge_settings", MODE_PRIVATE);
        String id = prefs.getString("device_id", "");
        if (id.isEmpty()) {
            id = UUID.randomUUID().toString().replace("-", "");
            prefs.edit().putString("device_id", id).apply();
        }
        buildUi();
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, REQ_PHONE);
        } else refreshReport();
    }

    private TextView text(String value, int size, int color) {
        TextView v = new TextView(this); v.setText(value); v.setTextSize(size); v.setTextColor(color);
        v.setGravity(Gravity.RIGHT); v.setPadding(0, 10, 0, 10);
        v.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL)); return v;
    }
    private Button button(String label, Runnable action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setOnClickListener(v -> action.run()); return b;
    }
    private EditText edit(String hint, String value, boolean secret) {
        EditText e = new EditText(this); e.setSingleLine(true); e.setText(value); e.setHint(hint);
        e.setTextColor(Color.WHITE); e.setHintTextColor(Color.GRAY); e.setGravity(Gravity.RIGHT);
        e.setInputType(secret ? 129 : android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        return e;
    }
    private void buildUi() {
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 28, 24, 20); root.setBackgroundColor(Color.rgb(8,19,31));
        TextView title = text("جسر الشبكات", 28, Color.WHITE); title.setTypeface(null, Typeface.BOLD); root.addView(title);
        root.addView(text("تشخيص محلي • قناة أوامر آمنة • تحليل ذكي اختياري", 14, Color.rgb(150,175,195)));
        deviceLabel = text("معرّف الجهاز: " + prefs.getString("device_id",""), 11, Color.rgb(120,190,220));
        root.addView(deviceLabel);
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        report = text("جارٍ تجهيز تقرير الشبكة…", 15, Color.rgb(220,235,245));
        LinearLayout card = new LinearLayout(this); card.setPadding(18,14,18,14);
        card.setOrientation(LinearLayout.VERTICAL); card.setBackgroundColor(Color.rgb(17,35,51)); card.addView(report);
        content.addView(card);
        content.addView(button("إعادة فحص الشبكة", this::refreshReport));
        content.addView(text("ربط القناة الآمنة", 19, Color.WHITE));
        endpointInput = edit("رابط الخادم الأساسي https://…workers.dev", prefs.getString("endpoint", ""), false);
        tokenInput = edit("رمز الوصول الذي أعددته للخادم", prefs.getString("token", ""), true);
        content.addView(endpointInput); content.addView(tokenInput);
        content.addView(button("حفظ إعدادات الربط", this::saveConnection));
        content.addView(button("اختبار الاتصال وتسجيل الجهاز", this::registerDevice));
        content.addView(button("إرسال التقرير للمساعد", this::analyzeReport));
        aiResult = text("القناة تستقبل الأوامر أثناء بقاء التطبيق مفتوحاً. كل إجراء يحتاج موافقتك على الهاتف.", 15, Color.rgb(130,220,190));
        content.addView(aiResult);
        content.addView(button("فتح إعدادات نقاط الوصول APN", () -> openSettings("android.settings.APN_SETTINGS")));
        content.addView(button("فتح إعدادات شبكة الهاتف", () -> openSettings("android.settings.NETWORK_OPERATOR_SETTINGS")));
        content.addView(button("مشاركة تقرير التشخيص", this::shareReport));
        content.addView(text("الخصوصية: لا ينفذ التطبيق أوامر نظام عامة. الأوامر البعيدة محددة مسبقاً وتظهر لك للموافقة قبل التنفيذ.", 12, Color.rgb(150,175,195)));
        scroll.addView(content); root.addView(scroll, new LinearLayout.LayoutParams(-1,0,1)); setContentView(root);
    }
    private String baseUrl() { return prefs.getString("endpoint", "").replaceAll("/+$", ""); }
    private String token() { return prefs.getString("token", ""); }
    private String deviceId() { return prefs.getString("device_id", ""); }
    private void saveConnection() {
        prefs.edit().putString("endpoint", endpointInput.getText().toString().trim().replaceAll("/+$", ""))
            .putString("token", tokenInput.getText().toString().trim()).apply();
        aiResult.setText("تم حفظ إعدادات الربط على الهاتف.");
    }
    private boolean connectionReady() {
        return baseUrl().startsWith("https://") && !token().isEmpty();
    }
    private HttpURLConnection open(String path, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection)new URL(baseUrl()+path).openConnection();
        c.setRequestMethod(method); c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestProperty("Authorization","Bearer "+token());
        c.setRequestProperty("Content-Type","application/json; charset=utf-8");
        return c;
    }
    private JSONObject requestJson(String path, String method, JSONObject body) throws Exception {
        HttpURLConnection c = null;
        try {
            c = open(path,method);
            if (body != null) {
                c.setDoOutput(true);
                try (OutputStream os=c.getOutputStream()) { os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int status=c.getResponseCode();
            InputStream stream=status>=200 && status<300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder out=new StringBuilder();
            try (BufferedReader br=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))) {
                String line; while((line=br.readLine())!=null) out.append(line);
            }
            JSONObject result=new JSONObject(out.toString());
            if(status<200 || status>=300) throw new Exception("HTTP "+status+": "+result.optString("error",""));
            return result;
        } finally { if(c!=null)c.disconnect(); }
    }
    private void registerDevice() {
        saveConnection();
        if(!connectionReady()) { aiResult.setText("أدخل رابط الخادم الأساسي ورمز الوصول أولاً."); return; }
        aiResult.setText("جارٍ تسجيل هذا الهاتف…");
        io.execute(() -> {
            try {
                JSONObject body=new JSONObject(); body.put("device_id",deviceId()); body.put("label",android.os.Build.MODEL);
                requestJson("/device/register","POST",body);
                runOnUiThread(() -> aiResult.setText("تم ربط الهاتف بالخادم. اترك التطبيق مفتوحاً لاستقبال الأوامر."));
            } catch(Exception e) { runOnUiThread(() -> aiResult.setText("فشل الربط: "+e.getMessage())); }
        });
    }
    private void analyzeReport() {
        saveConnection();
        if(!connectionReady()) { aiResult.setText("أدخل رابط الخادم ورمز الوصول أولاً."); return; }
        aiResult.setText("جارٍ إرسال التقرير…");
        final String payload=lastReport;
        io.execute(() -> {
            try {
                JSONObject body=new JSONObject(); body.put("device_id",deviceId()); body.put("report",payload);
                JSONObject response=requestJson("/device/report","POST",body);
                String result=response.optBoolean("ok") ? "تم تسليم التقرير إلى القناة الآمنة. يستطيع المساعد قراءته وتحليله من جهة المحادثة." : "لم يؤكد الخادم حفظ التقرير.";
                runOnUiThread(() -> aiResult.setText(result));
            } catch(Exception e) { runOnUiThread(() -> aiResult.setText("تعذر التحليل: "+e.getMessage())); }
        });
    }
    private void pollCommand() {
        if(!connectionReady() || commandDialogOpen) return;
        io.execute(() -> {
            try {
                JSONObject response=requestJson("/device/poll?device_id="+deviceId(),"GET",null);
                JSONObject command=response.optJSONObject("command");
                if(command!=null) runOnUiThread(() -> confirmCommand(command));
            } catch(Exception ignored) { }
        });
    }
    private void confirmCommand(JSONObject command) {
        if(isFinishing() || commandDialogOpen) return;
        commandDialogOpen=true;
        String id=command.optString("id");
        String action=command.optString("action");
        String label=commandLabel(action);
        new AlertDialog.Builder(this).setTitle("طلب إجراء من المساعد")
            .setMessage("وصل طلب: "+label+"\nهل توافق على تنفيذه الآن؟")
            .setPositiveButton("موافقة وتنفيذ",(d,w)->executeCommand(id,action))
            .setNegativeButton("رفض",(d,w)->sendCommandResult(id,"rejected","رفض المستخدم"))
            .setOnCancelListener(d->{commandDialogOpen=false; sendCommandResult(id,"cancelled","أُغلق الطلب");})
            .show();
    }
    private String commandLabel(String action) {
        switch(action) {
            case "OPEN_APN_SETTINGS": return "فتح إعدادات نقاط الوصول APN";
            case "OPEN_NETWORK_SETTINGS": return "فتح إعدادات شبكة الهاتف";
            case "OPEN_WIRELESS_SETTINGS": return "فتح إعدادات الاتصالات";
            case "REFRESH_DIAGNOSTICS": return "تحديث تقرير تشخيص الشبكة";
            default: return "إجراء غير معروف";
        }
    }
    private void executeCommand(String id,String action) {
        commandDialogOpen=false;
        String result="تم تنفيذ الإجراء.";
        try {
            switch(action) {
                case "OPEN_APN_SETTINGS": openSettings("android.settings.APN_SETTINGS"); break;
                case "OPEN_NETWORK_SETTINGS": openSettings("android.settings.NETWORK_OPERATOR_SETTINGS"); break;
                case "OPEN_WIRELESS_SETTINGS": openSettings("android.settings.WIRELESS_SETTINGS"); break;
                case "REFRESH_DIAGNOSTICS": refreshReport(); result="تم تحديث تقرير التشخيص المحلي."; break;
                default: result="رفض التنفيذ: إجراء غير مسموح.";
            }
        } catch(Exception e) { result="تعذر فتح الإعداد: "+e.getMessage(); }
        sendCommandResult(id,"executed",result);
    }
    private void sendCommandResult(String id,String status,String message) {
        commandDialogOpen=false;
        io.execute(() -> {
            try {
                JSONObject body=new JSONObject(); body.put("id",id); body.put("device_id",deviceId());
                JSONObject result=new JSONObject(); result.put("status",status); result.put("message",message);
                body.put("result",result); requestJson("/device/result","POST",body);
            } catch(Exception ignored) { }
        });
    }
    private void openSettings(String action) {
        try { startActivity(new Intent(action)); }
        catch(Exception e) { startActivity(new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS)); }
    }
    private String networkType(int type) {
        switch(type) {
            case TelephonyManager.NETWORK_TYPE_LTE: return "LTE / 4G";
            case TelephonyManager.NETWORK_TYPE_NR: return "5G NR";
            case TelephonyManager.NETWORK_TYPE_HSPA: case TelephonyManager.NETWORK_TYPE_HSPAP: return "HSPA";
            case TelephonyManager.NETWORK_TYPE_UMTS: return "3G UMTS";
            case TelephonyManager.NETWORK_TYPE_EDGE: return "EDGE";
            case TelephonyManager.NETWORK_TYPE_GPRS: return "GPRS";
            default: return "غير محدد ("+type+")";
        }
    }
    private void refreshReport() {
        StringBuilder s=new StringBuilder();
        s.append("تقرير تشخيص محلي\n\n");
        s.append("الشركة المصنّعة: ").append(android.os.Build.MANUFACTURER).append("\n");
        s.append("طراز الجهاز: ").append(android.os.Build.MODEL).append("\n");
        s.append("Android: ").append(android.os.Build.VERSION.RELEASE).append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n\n");
        ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        Network n=cm.getActiveNetwork(); NetworkCapabilities caps=n==null?null:cm.getNetworkCapabilities(n);
        boolean internet=caps!=null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        s.append("اتصال بيانات نشط: ").append(internet?"نعم":"لا / غير متاح").append("\n");
        if(caps!=null) {
            s.append("نوع النقل: ");
            if(caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) s.append("خلوي");
            else if(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) s.append("Wi-Fi");
            else s.append("آخر");
            s.append("\n");
        }
        if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED) {
            TelephonyManager tm=(TelephonyManager)getSystemService(TELEPHONY_SERVICE);
            s.append("مشغّل SIM: ").append(safe(tm.getNetworkOperatorName())).append("\n");
            s.append("رمز الشبكة: ").append(safe(tm.getNetworkOperator())).append("\n");
            s.append("نوع شبكة البيانات: ").append(networkType(tm.getDataNetworkType())).append("\n");
            s.append("حالة شبكة الصوت: ").append(tm.getVoiceNetworkType()==TelephonyManager.NETWORK_TYPE_LTE?"LTE (لا يؤكد تسجيل IMS/VoLTE)":networkType(tm.getVoiceNetworkType())).append("\n");
        } else s.append("معلومات الشريحة: تحتاج إذن قراءة حالة الهاتف\n");
        s.append("\nملاحظة: Android لا يتيح للتطبيق العادي تغيير إعدادات المودم أو IMS المحمية. راجع التقرير قبل مشاركته.\n");
        lastReport=s.toString();
        if(report!=null) report.setText(lastReport);
    }
    private String safe(String x) { return x==null || x.isEmpty()?"غير متاح":x; }
    private void shareReport() {
        Intent i=new Intent(Intent.ACTION_SEND); i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT,"تقرير جسر الشبكات"); i.putExtra(Intent.EXTRA_TEXT,lastReport);
        startActivity(Intent.createChooser(i,"إرسال تقرير التشخيص"));
    }
    @Override protected void onResume() { super.onResume(); active=true; handler.removeCallbacks(pollLoop); handler.post(pollLoop); }
    @Override protected void onPause() { active=false; handler.removeCallbacks(pollLoop); super.onPause(); }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(requestCode,permissions,results); refreshReport();
    }
    @Override protected void onDestroy() { handler.removeCallbacksAndMessages(null); io.shutdown(); super.onDestroy(); }
}