package com.maher.yemenmobilebridge;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.View;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_PHONE = 71;
    private TextView report, aiResult;
    private EditText endpointInput, tokenInput;
    private String lastReport = "";
    private SharedPreferences prefs;
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("bridge_settings", MODE_PRIVATE);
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
        if (secret) e.setInputType(129); else e.setInputType( UriInputType());
        return e;
    }
    private int UriInputType() { return UriInputTypeCompat(); }
    private int UriInputTypeCompat() { return android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI; }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 28, 24, 20); root.setBackgroundColor(Color.rgb(8,19,31));
        TextView title = text("جسر الشبكات", 28, Color.WHITE); title.setTypeface(null, Typeface.BOLD); root.addView(title);
        root.addView(text("تشخيص محلي + تحليل ذكي اختياري", 14, Color.rgb(150,175,195)));
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        report = text("جارٍ تجهيز تقرير الشبكة…", 15, Color.rgb(220,235,245));
        LinearLayout card = new LinearLayout(this); card.setPadding(18,14,18,14);
        card.setOrientation(LinearLayout.VERTICAL); card.setBackgroundColor(Color.rgb(17,35,51)); card.addView(report);
        content.addView(card);
        content.addView(button("إعادة فحص الشبكة", this::refreshReport));
        content.addView(text("ربط التحليل الذكي (اختياري)", 19, Color.WHITE));
        endpointInput = edit("رابط خادم التحليل /analyze", prefs.getString("endpoint", ""), false);
        tokenInput = edit("رمز الوصول الذي أعددته للخادم", prefs.getString("token", ""), true);
        content.addView(endpointInput); content.addView(tokenInput);
        content.addView(button("حفظ إعدادات الربط", this::saveConnection));
        content.addView(button("اختبار اتصال الخادم", this::testConnection));
        content.addView(button("إرسال التقرير للتحليل الذكي", this::analyzeReport));
        aiResult = text("نتيجة التحليل ستظهر هنا. لا يرسل التطبيق شيئاً دون ضغطك على زر التحليل.", 15, Color.rgb(130,220,190));
        content.addView(aiResult);
        content.addView(button("فتح إعدادات نقاط الوصول APN", () -> openSettings("android.settings.APN_SETTINGS")));
        content.addView(button("فتح إعدادات شبكة الهاتف", () -> openSettings("android.settings.NETWORK_OPERATOR_SETTINGS")));
        content.addView(button("مشاركة تقرير التشخيص", this::shareReport));
        scroll.addView(content); root.addView(scroll, new LinearLayout.LayoutParams(-1,0,1)); setContentView(root);
    }
    private void saveConnection() {
        prefs.edit().putString("endpoint", endpointInput.getText().toString().trim())
            .putString("token", tokenInput.getText().toString().trim()).apply();
        aiResult.setText("تم حفظ إعدادات الربط على هذا الهاتف.");
    }
    private void testConnection() {
        saveConnection();
        String endpoint = prefs.getString("endpoint", "");
        if (!endpoint.startsWith("https://") || !endpoint.endsWith("/analyze")) {
            aiResult.setText("أدخل رابطاً صحيحاً ينتهي بـ /analyze أولاً.");
            return;
        }
        String healthUrl = endpoint.substring(0, endpoint.length() - "/analyze".length()) + "/health";
        aiResult.setText("جارٍ اختبار اتصال الخادم…");
        networkExecutor.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection)new URL(healthUrl).openConnection();
                c.setRequestMethod("GET");
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                int status = c.getResponseCode();
                InputStream stream = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
                StringBuilder response = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line; while ((line = br.readLine()) != null) response.append(line);
                }
                JSONObject json = new JSONObject(response.toString());
                String message = status == 200 && "ok".equals(json.optString("status"))
                    ? "اتصال الخادم ناجح. أصبح الخادم متاحاً؛ جرّب إرسال التقرير بعد حفظ رمز الوصول."
                    : "الخادم ردّ برمز " + status + ": " + response;
                final String shown = message;
                runOnUiThread(() -> aiResult.setText(shown));
            } catch (Exception ex) {
                runOnUiThread(() -> aiResult.setText("تعذر الوصول إلى الخادم: " + ex.getMessage()));
            } finally { if (c != null) c.disconnect(); }
        });
    }

    private void analyzeReport() {
        saveConnection();
        final String endpoint = prefs.getString("endpoint", "");
        final String token = prefs.getString("token", "");
        if (endpoint.isEmpty() || token.isEmpty()) {
            aiResult.setText("أدخل رابط خادم التحليل ورمز الوصول أولاً. راجع مجلد worker في المستودع لإعداد الخادم بأمان.");
            return;
        }
        if (!endpoint.startsWith("https://") || !endpoint.endsWith("/analyze")) {
            aiResult.setText("يجب أن يبدأ الرابط بـ https:// وينتهي بـ /analyze.");
            return;
        }
        aiResult.setText("جارٍ إرسال التقرير…");
        final String payload = lastReport;
        networkExecutor.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection)new URL(endpoint).openConnection();
                c.setRequestMethod("POST"); c.setConnectTimeout(15000); c.setReadTimeout(45000);
                c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setRequestProperty("Authorization", "Bearer " + token);
                JSONObject body = new JSONObject(); body.put("report", payload);
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = c.getOutputStream()) { os.write(bytes); }
                int status = c.getResponseCode();
                InputStream stream = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
                StringBuilder response = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line; while ((line = br.readLine()) != null) response.append(line);
                }
                JSONObject json = new JSONObject(response.toString());
                String result = json.optString("analysis", "لم يرجع الخادم نص التحليل.");
                if (status < 200 || status >= 300) result = "خطأ الخادم (" + status + "): " + result;
                final String shown = result;
                runOnUiThread(() -> aiResult.setText(shown));
            } catch (Exception ex) {
                runOnUiThread(() -> aiResult.setText("تعذر الاتصال بالخادم: " + ex.getMessage()));
            } finally { if (c != null) c.disconnect(); }
        });
    }
    private void openSettings(String action) {
        try { startActivity(new Intent(action)); }
        catch (Exception e) { startActivity(new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS)); }
    }
    private String networkType(int type) {
        switch(type) {
            case TelephonyManager.NETWORK_TYPE_LTE: return "LTE / 4G";
            case TelephonyManager.NETWORK_TYPE_NR: return "5G NR";
            case TelephonyManager.NETWORK_TYPE_HSPA: case TelephonyManager.NETWORK_TYPE_HSPAP: return "HSPA";
            case TelephonyManager.NETWORK_TYPE_UMTS: return "3G UMTS";
            case TelephonyManager.NETWORK_TYPE_EDGE: return "EDGE";
            case TelephonyManager.NETWORK_TYPE_GPRS: return "GPRS";
            default: return "غير محدد (" + type + ")";
        }
    }
    private void refreshReport() {
        StringBuilder s = new StringBuilder();
        s.append("تقرير تشخيص محلي\n\n");
        s.append("الشركة المصنّعة: ").append(android.os.Build.MANUFACTURER).append("\n");
        s.append("طراز الجهاز: ").append(android.os.Build.MODEL).append("\n");
        s.append("Android: ").append(android.os.Build.VERSION.RELEASE).append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n\n");
        ConnectivityManager cm = (ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        Network n = cm.getActiveNetwork(); NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
        boolean internet = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        s.append("اتصال بيانات نشط: ").append(internet ? "نعم" : "لا / غير متاح").append("\n");
        if (caps != null) {
            s.append("نوع النقل: ");
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) s.append("خلوي");
            else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) s.append("Wi-Fi");
            else s.append("آخر");
            s.append("\n");
        }
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            TelephonyManager tm = (TelephonyManager)getSystemService(TELEPHONY_SERVICE);
            s.append("مشغّل SIM: ").append(safe(tm.getNetworkOperatorName())).append("\n");
            s.append("رمز الشبكة: ").append(safe(tm.getNetworkOperator())).append("\n");
            s.append("نوع شبكة البيانات: ").append(networkType(tm.getDataNetworkType())).append("\n");
            s.append("حالة خدمة الصوت: ").append(tm.getVoiceNetworkType() == TelephonyManager.NETWORK_TYPE_LTE ? "LTE (لا يؤكد تسجيل IMS/VoLTE)" : networkType(tm.getVoiceNetworkType())).append("\n");
        } else s.append("معلومات الشريحة: تحتاج إذن قراءة حالة الهاتف\n");
        s.append("\nملاحظة: التطبيق لا يغير إعدادات المودم أو APN تلقائياً. تقرير الشبكة قد يتضمن اسم المشغّل ونوع الاتصال؛ راجعه قبل إرساله.\n");
        lastReport = s.toString(); report.setText(lastReport);
    }
    private String safe(String x) { return (x == null || x.isEmpty()) ? "غير متاح" : x; }
    private void shareReport() {
        Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, "تقرير جسر الشبكات"); i.putExtra(Intent.EXTRA_TEXT, lastReport);
        startActivity(Intent.createChooser(i, "إرسال تقرير التشخيص"));
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results); refreshReport();
    }
    @Override protected void onDestroy() { super.onDestroy(); networkExecutor.shutdown(); }
}
