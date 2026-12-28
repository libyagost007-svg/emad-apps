package ly.emad.otphost;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

/** 3.1.20 (his video: the copied number missing from the bar in Google's search field): one field of any kind, opened with the
 *  keyboard up. «type» = the field's inputType, «hint», «web» = a web page's input type instead; «over» = shown over the lock
 *  screen; «copy» = no field at all: copies that text, as another app does while the keyboard is hidden; «btn» = a button that
 *  copies that text while the keyboard shows. */
public class FieldActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().getBooleanExtra("over", false)) setShowWhenLocked(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 120, 40, 40);
        final String copy = getIntent().getStringExtra("copy");
        if (copy != null) {
            getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            android.widget.TextView t = new android.widget.TextView(this);
            t.setContentDescription("copier");
            t.setText("copier");
            col.addView(t);
            setContentView(col);
            t.postDelayed(() -> { put(copy); t.setText("copied"); }, 400);
            return;
        }
        final String btn = getIntent().getStringExtra("btn");
        String web = getIntent().getStringExtra("web");
        if (web != null) {
            android.webkit.WebView w = new android.webkit.WebView(this);
            w.getSettings().setJavaScriptEnabled(true);
            w.setWebViewClient(new android.webkit.WebViewClient() {
                @Override public void onPageFinished(android.webkit.WebView v, String u) {
                    v.postDelayed(() -> {
                        v.requestFocus();
                        long t = android.os.SystemClock.uptimeMillis();
                        float x = v.getWidth() / 3f, y = 44 * getResources().getDisplayMetrics().density;
                        v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
                        v.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_UP, x, y, 0));
                    }, 900);
                }
            });
            w.loadData("<html><body style='margin:24px'><input id=f type='" + web + "' style='width:90%;font-size:28px'></body></html>", "text/html", "utf-8");
            col.addView(w, new LinearLayout.LayoutParams(-1, 500));
            setContentView(col);
            return;
        }
        EditText e = new EditText(this);
        e.setContentDescription("f");
        e.setTextSize(20);
        e.setHint(getIntent().getStringExtra("hint"));
        e.setInputType(getIntent().getIntExtra("type", 1));
        col.addView(e, new LinearLayout.LayoutParams(-1, -2));
        if (btn != null) {
            Button c = new Button(this);
            c.setContentDescription("copy_now");
            c.setText("copy");
            c.setOnClickListener(v -> put(btn));
            col.addView(c);
        }
        setContentView(col);
        e.requestFocus();
    }

    private void put(String t) {
        ClipData d = ClipData.newPlainText("n", t);
        if (getIntent().getBooleanExtra("secret", false)) {   // as a bank app or رسائلي marks a code
            android.os.PersistableBundle b = new android.os.PersistableBundle();
            b.putBoolean("android.content.extra.IS_SENSITIVE", true);
            d.getDescription().setExtras(b);
        }
        getSystemService(ClipboardManager.class).setPrimaryClip(d);
    }
}
