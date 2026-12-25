package ly.emad.qabas.other;
import android.app.Activity; import android.app.AlertDialog; import android.content.Intent; import android.graphics.*; import android.os.Bundle; import android.util.Log; import android.view.*; import android.webkit.WebView; import android.widget.*;
/** Another app with invented names and numbers. */
public class Other extends Activity {
    static void log(String s) { Log.i("OTHERAPP", s); }
    @Override protected void onCreate(Bundle b) { super.onCreate(b); set(getIntent()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); set(i); }
    @Override protected void onPause() { super.onPause(); log("pause"); } @Override protected void onResume() { super.onResume(); log("resume"); } @Override protected void onStop() { super.onStop(); log("stop"); }
    @Override public void onWindowFocusChanged(boolean f) { log("focus " + f); }
    void set(Intent i) {
        String k = i.getStringExtra("k"); if (k == null) k = "text";
        if (k.contains("secure")) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        String name = "سالم مثال التجريبي", num = "099123456780012", phone = "0910000123";
        if (k.contains("web")) { WebView w = new WebView(this); setContentView(w); w.loadDataWithBaseURL("https://example.com/", "<html dir=rtl><body style='font-size:20px;padding-top:90px'><p>" + name + "</p><p>" + num + "</p><p>اتصل على " + phone + " قبل الساعة 5</p>", "text/html", "utf-8", null); }
        else if (k.contains("canvas")) { setContentView(new View(this) { @Override protected void onDraw(Canvas c) { c.drawColor(0xFFF3F4F6); Paint p = new Paint(1); p.setTextSize(48); p.setTextAlign(Paint.Align.RIGHT); p.setColor(0xFF1B1F5E); c.drawText(name, getWidth() - 80, 600, p); p.setColor(0xFF6A6A6A); c.drawText(num, getWidth() - 80, 680, p); } }); }
        else { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(60, 300, 60, 60); l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); l.setBackgroundColor(0xFFF3F4F6);
            for (String s : new String[]{name, num, "يرجى الاتصال على الرقم " + phone + " أو مراجعة الفرع الرئيسي في أوقات الدوام الرسمي من الأحد إلى الخميس"}) { TextView t = new TextView(this); t.setText(s); t.setTextSize(18); t.setPadding(0, 20, 0, 20); l.addView(t); }
            EditText p = new EditText(this); p.setInputType(0x81); p.setText("secret-word"); l.addView(p); setContentView(l);
            if (k.contains("dialog")) new AlertDialog.Builder(this).setMessage("نافذة فوق الصفحة رقم 7788").show(); }
    }
}
