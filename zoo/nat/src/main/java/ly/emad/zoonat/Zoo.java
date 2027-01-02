package ly.emad.zoonat;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

/** Invented pages: one field each, as described by the test. */
public class Zoo extends Activity {
    private JSONObject k;
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private String s(String n) { return k.optString(n, ""); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { k = new JSONObject(new String(Base64.decode(getIntent().getStringExtra("k"), Base64.URL_SAFE), "UTF-8")); } catch (Exception e) { k = new JSONObject(); }
        LinearLayout root = col();
        root.setPadding(dp(24), dp(110), dp(24), 0);
        setContentView(root);
        if (!s("z").isEmpty() && android.os.Build.VERSION.SDK_INT >= 34) root.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
        if (s("b").isEmpty()) { page(root); return; }
        root.addView(say(s("b"), 20));
        EditText a = new EditText(this); a.setInputType(InputType.TYPE_CLASS_NUMBER); a.setText("250"); root.addView(a, new LinearLayout.LayoutParams(-1, dp(56)));
        new Handler().postDelayed(() -> {
            Dialog d = new Dialog(this);
            LinearLayout c = col(); c.setPadding(dp(20), dp(20), dp(20), dp(20)); c.setMinimumWidth(dp(330));
            page(c); d.setContentView(c); d.show();
        }, 300);
    }

    private LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); l.setBackgroundColor(Color.WHITE); return l; }
    private TextView say(String t, float sp) { TextView v = new TextView(this); v.setText(t); v.setTextSize(sp); v.setTextColor(0xFF10201D); v.setGravity(Gravity.CENTER); v.setPadding(0, dp(8), 0, dp(8)); return v; }

    private void page(LinearLayout c) {
        if (!s("t").isEmpty()) c.addView(s("d").isEmpty() ? say(s("t"), 22) : new Drawn(this, s("t")), new LinearLayout.LayoutParams(-1, -2));
        if (!s("s").isEmpty()) c.addView(say(s("s"), 14));
        int n = s("q").equals("six") ? 6 : 1;
        LinearLayout row = new LinearLayout(this); row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        EditText first = null;
        for (int i = 0; i < n; i++) {
            EditText e = new EditText(this);
            e.setId(View.generateViewId()); e.setSingleLine(true); e.setGravity(Gravity.CENTER);
            e.setInputType(s("y").equals("decimal") ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL : s("y").equals("phone") ? InputType.TYPE_CLASS_PHONE
                    : s("y").equals("pin") ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD : InputType.TYPE_CLASS_NUMBER);
            e.setImeOptions(EditorInfo.IME_ACTION_DONE);
            if (!s("h").isEmpty()) e.setHint(s("h"));
            if (n == 6) e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1)}); else if (s("q").equals("one")) e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
            row.addView(e, new LinearLayout.LayoutParams(0, dp(56), 1));
            if (first == null) first = e;
        }
        c.addView(row, new LinearLayout.LayoutParams(-1, -2));
        if (!s("u").isEmpty()) c.addView(say(s("u"), 14));
        Button go = new Button(this); go.setText("متابعة"); c.addView(go);
        final EditText f = first;
        new Handler().postDelayed(new Runnable() { public void run() {
            if (!f.hasWindowFocus()) { f.postDelayed(this, 200); return; }
            f.requestFocus(); getSystemService(InputMethodManager.class).showSoftInput(f, 0); } }, 400);
    }

    /** A title painted on the page: its words reach nobody. */
    static final class Drawn extends View {
        private final String t; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Drawn(android.content.Context c, String t) { super(c); this.t = t; p.setTextSize(60); p.setTextAlign(Paint.Align.CENTER); setMinimumHeight(120); }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(View.MeasureSpec.getSize(w), 120); }
        @Override protected void onDraw(Canvas c) { c.drawText(t, getWidth() / 2f, 80, p); }
    }
}
