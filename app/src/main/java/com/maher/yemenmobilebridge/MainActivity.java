package com.maher.yemenmobilebridge;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.Color;
import android.graphics.Typeface;

public class MainActivity extends Activity {
    private static final int REQ_PHONE = 71;
    private TextView report;
    private String lastReport = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, REQ_PHONE);
        } else refreshReport();
    }

    private TextView text(String value, int size, int color) {
        TextView v = new TextView(this); v.setText(value); v.setTextSize(size); v.setTextColor(color);
        v.setGravity(Gravity.RIGHT); v.setPadding(0, 12, 0, 12); v.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        return v;
    }

    private Button button(String label, Runnable action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setOnClickListener(v -> action.run());
        return b;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(28, 36, 28, 24); root.setBackgroundColor(Color.rgb(8,19,31));
        TextView title = text("جسر الشبكات", 28, Color.WHITE); title.setTypeface(null, Typeface.BOLD); root.addView(title);
        root.addView(text("مساعد محلي لفحص اتصال الهاتف وإعدادات المشغّل", 14, Color.rgb(150,175,195)));
        ScrollView scroll = new ScrollView(this); report = text("جارٍ تجهيز تقرير الشبكة…", 16, Color.rgb(220,235,245));
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(20,18,20,18); card.setBackgroundColor(Color.rgb(17,35,51)); card.addView(report); scroll.addView(card);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(button("إعادة فحص الشبكة", this::refreshReport));
        root.addView(button("فتح إعدادات نقاط الوصول APN", () -> openSettings("android.settings.APN_SETTINGS")));
        root.addView(button("فتح إعدادات شبكة الهاتف", () -> openSettings("android.settings.NETWORK_OPERATOR_SETTINGS")));
        root.addView(button("مشاركة تقرير التشخيص", this::shareReport));
        setContentView(root);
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
        s.append("\nملاحظة: Android لا يتيح لهذا التطبيق قراءة كل تفاصيل IMS أو تعديل APN المحمي بصمت. لا يتم تغيير إعدادات الشبكة تلقائياً.\n");
        lastReport = s.toString(); report.setText(lastReport);
    }

    private String safe(String x) { return (x == null || x.isEmpty()) ? "غير متاح" : x; }
    private void shareReport() {
        Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain"); i.putExtra(Intent.EXTRA_SUBJECT, "تقرير جسر الشبكات"); i.putExtra(Intent.EXTRA_TEXT, lastReport);
        startActivity(Intent.createChooser(i, "إرسال تقرير التشخيص"));
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results); refreshReport();
    }
}
