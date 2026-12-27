package ly.emad.testbank;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * صفحة دخول مصرف مخترع. mode:
 * std (خانات بتلميح) · label (الاسم في نص فوقها، بلا تلميح) · hints (autofillHints) · nine (خانة 9 أرقام) · digits (كلمة مرور أرقام) ·
 * user (اسم مستخدم) · full (رقم مكتوب من قبل) · secure (لقطة الشاشة ممنوعة) · no (التطبيق يقول: لا تملأ خاناتي) · noall (لا تملأ الصفحة كلها) ·
 * otp (رمز تحقق) · card (رقم بطاقة) · mail (بريد) · search (بحث) · blank (خانتان بلا أي كلام) · web (صفحة ويب) · canvas (خانة مرسومة).
 */
public class Login extends Activity {
    private LinearLayout col;
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String m = getIntent().getStringExtra("mode");
        if (m == null) m = "std";
        if (m.equals("secure")) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(0xFF0E5A4F);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(0xFFF3F5F4);
        TextView t = new TextView(this);
        t.setText("مصرف المثال");
        t.setTextColor(Color.WHITE);
        t.setTextSize(26);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(70), 0, dp(40));
        t.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0E5A4F, 0xFF08362F}));
        root.addView(t, new LinearLayout.LayoutParams(-1, -2));
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(24), dp(20), dp(24), 0);
        root.addView(col, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);
        // لا خانة مضغوطة عند الفتح (مثل تطبيقات Flutter): القائمة تظهر من ضغطتك أنت
        root.setFocusableInTouchMode(true);
        if (!m.equals("focused")) root.requestFocus();
        if (m.equals("web")) {
            WebView w = new WebView(this);
            col.setPadding(0, 0, 0, 0);
            col.addView(w, new LinearLayout.LayoutParams(-1, -1));
            w.loadDataWithBaseURL("https://login.bank.example/", "<html dir=rtl><meta name=viewport content='width=device-width'><body style='font-size:18px;padding:20px'>"
                    + "<label for=p>رقم الهاتف</label><br><input id=p name=phone type=tel style='width:90%;font-size:20px;padding:10px'><br><br>"
                    + "<label for=s>كلمة المرور</label><br><input id=s name=password type=password style='width:90%;font-size:20px;padding:10px'><br></body></html>", "text/html", "utf-8", null);
            return;
        }
        if (m.equals("canvas")) { col.addView(new Painted(this), new LinearLayout.LayoutParams(-1, dp(56))); button(); return; }
        int phone = InputType.TYPE_CLASS_PHONE, pass = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        EditText a, c = null;
        switch (m) {
            case "label": say(R.string.phone); a = field("a1", "", InputType.TYPE_CLASS_NUMBER); say(R.string.password); c = field("a2", "", InputType.TYPE_CLASS_TEXT); break;
            case "hints": a = field("a1", "", InputType.TYPE_CLASS_TEXT); a.setAutofillHints(View.AUTOFILL_HINT_PHONE); c = field("a2", "", pass); c.setAutofillHints(View.AUTOFILL_HINT_PASSWORD); break;
            case "nine": a = field("phone", "رقم الهاتف", phone); a.setFilters(new InputFilter[]{new InputFilter.LengthFilter(9)}); c = field("password", "كلمة المرور", pass); break;
            case "digits": a = field("phone", "رقم الهاتف", phone); c = field("password", "الرقم السري", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD); break;
            case "user": a = field("username", "اسم المستخدم", InputType.TYPE_CLASS_TEXT); c = field("password", "كلمة المرور", pass); break;
            case "otp": a = field("otp", "رمز التحقق", InputType.TYPE_CLASS_NUMBER); break;
            case "card": a = field("card_number", "رقم البطاقة", InputType.TYPE_CLASS_NUMBER); break;
            case "mail": a = field("email", "البريد الإلكتروني", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS); break;
            case "search": a = field("q", "ابحث", InputType.TYPE_CLASS_TEXT); break;
            case "blank": a = field("", "", InputType.TYPE_CLASS_TEXT); c = field("", "", InputType.TYPE_CLASS_TEXT); break;
            default: a = field("phone", "رقم الهاتف", phone); c = field("password", "كلمة المرور", pass);
        }
        if (m.equals("full")) a.setText("0990000009");
        if (m.equals("no")) { a.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO); c.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO); }
        if (m.equals("noall")) root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        a.setContentDescription(null);
        first = a; second = c;
        button();
    }

    static EditText first, second;
    static int pressed;

    private void say(int s) { TextView t = new TextView(this); t.setText(s); t.setTextSize(15); t.setTextColor(0xFF33423F); col.addView(t); }

    private EditText field(String id, String hint, int type) {
        EditText e = new EditText(this);
        int r = id.isEmpty() ? 0 : getResources().getIdentifier(id, "id", getPackageName());
        e.setId(r != 0 ? r : View.generateViewId());
        if (!hint.isEmpty()) e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setTextColor(0xFF10201D);
        e.setTextSize(18);
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        e.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        e.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable g = new GradientDrawable(); g.setColor(Color.WHITE); g.setCornerRadius(dp(12)); g.setStroke(dp(1), 0xFF9DB3AE);
        e.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(58));
        lp.bottomMargin = dp(16);
        col.addView(e, lp);
        // للاختبار فقط: ما وصل إلى الخانة (قيم مخترعة)
        final int n = ++count;
        e.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) { Log.i("TestBank", "field" + n + "=" + s); }
        });
        return e;
    }
    private int count;

    private void button() {
        TextView t = new TextView(this);
        t.setText("تسجيل الدخول");
        t.setTextColor(Color.WHITE);
        t.setTextSize(18);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(15), 0, dp(15));
        GradientDrawable g = new GradientDrawable(); g.setColor(0xFF0E5A4F); g.setCornerRadius(dp(14));
        t.setBackground(g);
        t.setOnClickListener(v -> { Log.i("TestBank", "pressed"); startActivity(new Intent(this, Home.class)); finish(); });
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }

    /** خانة يرسمها التطبيق بنفسه بلا أن يعرّف أندرويد عليها. */
    static final class Painted extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Painted(Context c) { super(c); setFocusableInTouchMode(true); }
        @Override protected void onDraw(Canvas c) {
            p.setColor(Color.WHITE); c.drawRoundRect(0, 0, getWidth(), getHeight(), 24, 24, p);
            p.setColor(0xFF7A8C88); p.setTextSize(getHeight() * 0.3f); p.setTextAlign(Paint.Align.RIGHT);
            c.drawText("رقم الهاتف", getWidth() - 40, getHeight() * 0.6f, p);
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e) { requestFocus(); return true; }
    }
}
