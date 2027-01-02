package ly.emad.codebank;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** صفحة دفع لمصرف مخترع، خاناتها لا تقول عن نفسها شيئًا سوى أنها أرقام. mode:
 *  one (خانة واحدة خلف ستة مربعات) · six (ست خانات) · self (ترسل وحدها عند الرقم السادس) · close (تُغلق لوحة المفاتيح عند السادس وفيها زر) ·
 *  amount (مبلغ ثم رمز، بالشكل نفسه) · phone (رقم هاتف بالشكل نفسه) · sms (رمز رسالة بالشكل نفسه) · said (تقول إنها لرمز تحقق) · wrong (ترفض الرمز وتمسح المربعات) ·
 *  login (دخول: رقم وكلمة مرور). */
public class Pay extends Activity {
    private LinearLayout col;
    private String m;
    private final Handler h = new Handler(Looper.getMainLooper());
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        m = getIntent().getStringExtra("mode");
        if (m == null) m = "one";
        getWindow().setStatusBarColor(0xFF0E5A4F);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(0xFF7E8886);
        root.setFocusableInTouchMode(true);
        TextView t = say("مصرف التجربة", 24, Color.WHITE, 700);
        t.setPadding(0, dp(54), 0, dp(20));
        t.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0E5A4F, 0xFF08362F}));
        root.addView(t, new LinearLayout.LayoutParams(-1, -2));
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(20), dp(24), dp(20));
        GradientDrawable g = new GradientDrawable(); g.setColor(Color.WHITE); g.setCornerRadius(dp(26));
        col.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(22), dp(10), dp(22), 0);
        root.addView(col, lp);
        setContentView(root);
        switch (m) {
            case "amount": case "phone":
                col.addView(say(m.equals("phone") ? "إلى أي رقم؟" : "كم تريد أن تدفع؟", 18, 0xFF10201D, 700));
                EditText a = plain(1);
                col.addView(a, box());
                col.addView(button("متابعة", () -> { Log.i("TestBank", "next"); code("one"); }), box());
                break;
            case "login":
                EditText p = plain(1), w = plain(2);
                p.setHint("رقم الهاتف"); p.setInputType(InputType.TYPE_CLASS_PHONE);
                w.setHint("كلمة المرور"); w.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                col.addView(p, box()); col.addView(w, box());
                break;
            default: code(m);
        }
    }

    private LinearLayout.LayoutParams box() { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, dp(54)); l.topMargin = dp(14); return l; }

    private TextView say(String s, float sp, int c, int weight) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(c); t.setGravity(Gravity.CENTER);
        t.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, weight, false));
        return t;
    }

    private TextView button(String s, Runnable r) {
        TextView t = say(s, 18, Color.WHITE, 700);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF14806F, 0xFF0B4138}); g.setCornerRadius(dp(15));
        t.setBackground(g);
        t.setOnClickListener(v -> r.run());
        return t;
    }

    /** خانة أرقام بلا تلميح ولا اسم: ما تراه لوحة المفاتيح هو «أرقام» فقط. */
    private EditText plain(int n) {
        EditText e = new EditText(this);
        e.setId(View.generateViewId());
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setTextSize(20); e.setTextColor(0xFF10201D); e.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable(); g.setColor(0xFFF3F5F4); g.setCornerRadius(dp(12)); g.setStroke(dp(1), 0xFFC6D3D0);
        e.setBackground(g);
        log(e, n);
        return e;
    }

    private void log(EditText e, int n) {
        e.addTextChangedListener(new After(() -> Log.i("TestBank", "field" + n + "=" + e.getText())));
    }

    private EditText hidden;
    private Six six;
    private EditText[] boxes;
    private TextView say;

    private void code(String kind) {
        col.removeAllViews();
        say = say(m.equals("sms") ? "أدخل الرمز الذي وصلك" : "أدخل رمز العمليات", 21, 0xFF0E5A4F, 800);
        col.addView(say, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = say("الرمز من 6 أرقام للمتابعة", 14, 0xFF6C7A77, 400);
        sub.setPadding(0, dp(6), 0, dp(4));
        col.addView(sub);
        if (kind.equals("six")) {
            LinearLayout row = new LinearLayout(this);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            boxes = new EditText[6];
            for (int i = 0; i < 6; i++) {
                EditText e = plain(i + 1);
                e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1)});
                e.setImeOptions(EditorInfo.IME_ACTION_NEXT);
                final int k = i;
                e.addTextChangedListener(new After(() -> { if (boxes[k].length() == 1 && k < 5) boxes[k + 1].requestFocus(); all(); }));
                boxes[i] = e;
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(58), 1);
                l.setMargins(dp(4), 0, dp(4), 0);
                row.addView(e, l);
            }
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2); l.topMargin = dp(12);
            col.addView(row, l);
            focus(boxes[0]);
        } else {
            FrameLayout f = new FrameLayout(this);
            six = new Six(this);
            f.addView(six, new FrameLayout.LayoutParams(-1, -1));
            hidden = plain(9);
            if (m.equals("said")) hidden.setHint("رمز التحقق");
            hidden.setBackground(null); hidden.setTextColor(0); hidden.setHintTextColor(0); hidden.setCursorVisible(false);
            hidden.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
            hidden.addTextChangedListener(new After(() -> { six.n = hidden.getText().toString(); six.invalidate(); all(); }));
            f.addView(hidden, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, dp(58)); l.topMargin = dp(12);
            col.addView(f, l);
            focus(hidden);
        }
        if (!m.equals("self")) col.addView(button("تأكيد", this::confirm), box());
        TextView no = say("إلغاء", 16, 0xFF6C7A77, 500);
        no.setOnClickListener(v -> finish());
        col.addView(no, box());
    }

    private String typed() {
        if (boxes == null) return hidden.getText().toString();
        StringBuilder b = new StringBuilder();
        for (EditText e : boxes) if (e != null) b.append(e.getText());
        return b.toString();
    }

    private void all() {
        String s = typed();
        Log.i("TestBank", "code=" + s);
        if (s.length() < 6) return;
        if (m.equals("self")) { Log.i("TestBank", "sent by the page"); hide(); h.postDelayed(() -> { col.removeAllViews(); col.addView(say("تم الدفع", 22, 0xFF0E5A4F, 800)); }, 200); }
        if (m.equals("close")) hide();
    }

    private void confirm() {
        Log.i("TestBank", "pressed");
        if (m.equals("wrong")) { say.setText("الرمز غير صحيح"); if (hidden != null) hidden.setText(""); return; }
        hide();
        col.removeAllViews();
        col.addView(say("تم الدفع", 22, 0xFF0E5A4F, 800));
    }

    private void hide() {
        View f = getCurrentFocus();
        if (f != null) { getSystemService(InputMethodManager.class).hideSoftInputFromWindow(f.getWindowToken(), 0); f.clearFocus(); }
    }

    private void focus(View v) {
        h.postDelayed(() -> {
            if (!hasWindowFocus()) { focus(v); return; }
            v.requestFocus();
            getSystemService(InputMethodManager.class).showSoftInput(v, 0);
        }, 400);
    }

    private static final class After implements TextWatcher {
        final Runnable r; After(Runnable r) { this.r = r; }
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void afterTextChanged(Editable e) { r.run(); }
    }

    static final class Six extends View {
        String n = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Six(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density, g = 8 * d, w = (getWidth() - 5 * g) / 6;
            for (int i = 0; i < 6; i++) {
                float l = i * (w + g);
                p.setStyle(Paint.Style.FILL); p.setColor(0xFFF3F5F4); c.drawRoundRect(l, 0, l + w, getHeight(), 12 * d, 12 * d, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(d); p.setColor(i == n.length() ? 0xFF14806F : 0xFFC6D3D0); c.drawRoundRect(l + 1, 1, l + w - 1, getHeight() - 1, 12 * d, 12 * d, p);
                p.setStyle(Paint.Style.FILL); p.setColor(0xFF10201D);
                if (i < n.length()) c.drawCircle(l + w / 2, getHeight() / 2f, 6 * d, p);
                else if (i == n.length()) c.drawRect(l + w / 2 - d, getHeight() * .32f, l + w / 2 + d, getHeight() * .68f, p);
            }
        }
    }
}
