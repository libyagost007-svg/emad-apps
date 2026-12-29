package ly.emad.qabas.other;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.os.Bundle;
import android.util.Log;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;

/** Another app, in its own package and process. Every name and number in it is invented. The same page can be made of the phone's own text pieces, or painted as one picture the way some apps do. */
public class Other extends Activity {
    static final String PARA = "التسليم يوم الأحد بعد الساعة العاشرة صباحًا. للاستفسار اتصل على 0920000456 أو أرسل إلى hello@example.com وسنرد عليك في اليوم نفسه.";
    static final String[][] ITEMS = {{"title", "تحويل الأموال", "18", "w"}, {"head", "المستفيدون المحفوظون", "17", "n"}, {"n1", "متجر الزيتونة", "17", "n"}, {"a1", "099123456780012", "15", "g"}, {"n2", "ورشة الساحل للصيانة", "17", "n"}, {"a2", "088200417735006", "15", "g"}, {"n3", "هاتف الدعم", "17", "n"}, {"p3", "0910000123", "15", "g"}, {"n4", "الآيبان", "17", "n"}, {"i4", "LY38 0210 0100 0000 1234 5678 9", "14", "g"}, {"para", PARA, "15", "n"}};
    static void log(String s) { Log.i("OTHERAPP", s); }
    float d;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); d = getResources().getDisplayMetrics().density; getWindow().setDecorFitsSystemWindows(false); getWindow().setStatusBarColor(0); getWindow().setNavigationBarColor(0); set(getIntent()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); set(i); }
    @Override protected void onPause() { super.onPause(); log("pause"); }
    @Override protected void onResume() { super.onResume(); log("resume"); }
    /** What was copied, as an app he goes back to sees it. */
    @Override public void onWindowFocusChanged(boolean y) { super.onWindowFocusChanged(y); if (y) getWindow().getDecorView().postDelayed(this::clip, 200); }
    private void clip() { try { android.content.ClipData c = getSystemService(android.content.ClipboardManager.class).getPrimaryClip(); String v = c == null ? "" : String.valueOf(c.getItemAt(0).getUri() != null ? c.getItemAt(0).getUri() : c.getItemAt(0).getText()); log("CLIP " + android.util.Base64.encodeToString(v.getBytes("UTF-8"), android.util.Base64.NO_WRAP)); } catch (Exception e) { log("CLIPFAIL " + e); } }
    Typeface face(boolean bold) { return getResources().getFont(bold ? ly.emad.qabas.test.R.font.tajawal_bold : ly.emad.qabas.test.R.font.tajawal_regular); }
    int col(String k) { return k.equals("w") ? -1 : k.equals("g") ? 0xFF6B6F86 : 0xFF1F2A6B; }

    @Override public void onMultiWindowModeChanged(boolean y, android.content.res.Configuration c) { super.onMultiWindowModeChanged(y, c); log("MULTI " + y); }
    void set(Intent i) {
        // opens another app beside this one, the way a side panel set to split the screen does
        String w = i.getStringExtra("beside"); if (w != null) { Intent q = w.contains("/") ? new Intent().setComponent(android.content.ComponentName.unflattenFromString(w)) : new Intent(android.provider.Settings.ACTION_SETTINGS); startActivity(q.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK)); return; }
        page(i); getWindow().getDecorView().getViewTreeObserver().registerFrameCommitCallback(() -> getWindow().getDecorView().post(() -> log("DRAWN"))); getWindow().getDecorView().invalidate();
    }
    void page(Intent i) {
        String k = i.getStringExtra("k"); if (k == null) k = "text";
        if (k.contains("secure")) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setRequestedOrientation(k.contains("land") ? 0 : 1);
        if (k.contains("black")) { View v = new View(this); v.setBackgroundColor(0xFF000000); setContentView(v); return; }
        if (k.contains("empty")) { View v = new View(this); v.setBackgroundColor(0xFFB9D5C4); setContentView(v); return; }
        if (k.contains("web")) { WebView w = new WebView(this); setContentView(w); StringBuilder s = new StringBuilder("<html dir=rtl><meta name=viewport content='width=device-width'><body style='font-size:19px;padding:110px 18px;line-height:1.9'>"); for (String[] t : ITEMS) s.append("<div>").append(t[1]).append("</div>"); w.loadDataWithBaseURL("https://example.com/", s.append("</body></html>").toString(), "text/html", "utf-8", null); return; }
        // lines handed to it by the test, each its own piece, white page or a picture-like dark one
        if (k.contains("note")) { LinearLayout l = new LinearLayout(this); l.setOrientation(1); l.setBackgroundColor(0xFFF3F4F8); l.setPadding(dp(22), dp(180), dp(22), 0); String[] t = new String(android.util.Base64.decode(i.getStringExtra("t"), 0), java.nio.charset.StandardCharsets.UTF_8).split("\n"); for (int n = 0; n < t.length; n++) { TextView v = new TextView(this); v.setText(t[n]); v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 16); v.setTextColor(0xFF1F2A6B); v.setTypeface(face(false)); v.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG); v.setLineSpacing(0, 1.2f); boolean ar = t[n].codePoints().anyMatch(c -> c >= 0x600 && c < 0x700); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.gravity = ar ? Gravity.RIGHT : Gravity.LEFT; p.bottomMargin = dp(20); l.addView(v, p); final String id = "l" + n; v.addOnLayoutChangeListener((q, x1, y1, x2, y2, o1, o2, o3, o4) -> q.post(() -> { int[] m = new int[2]; q.getLocationOnScreen(m); log("POS " + id + " " + m[0] + " " + m[1] + " " + q.getWidth() + " " + q.getHeight()); words((TextView) q, id); })); } setContentView(l); return; }
        if (k.contains("video") || k.contains("chat")) { setContentView(new Feed(this, k)); return; }
        if (k.contains("edit")) { EditText e = new EditText(this); e.setPadding(60, 400, 60, 60); e.addTextChangedListener(new android.text.TextWatcher() { public void beforeTextChanged(CharSequence a, int b, int c, int z) { } public void onTextChanged(CharSequence a, int b, int c, int z) { } public void afterTextChanged(android.text.Editable a) { log("PASTED " + a); } }); setContentView(e); e.requestFocus(); return; }
        boolean old = k.contains("indic"), dots = k.contains("dots");
        FrameLayout f = new FrameLayout(this); f.setBackgroundColor(0xFFF3F4F8); View bar = new View(this); bar.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2F55E0, 0xFF1D2F9E})); f.addView(bar, -1, dp(104));
        int y = 126; for (int n = 0; n < 5; n++) { View c = new View(this); android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setColor(-1); g.setCornerRadius(18 * d); c.setBackground(g); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, dp(n == 4 ? 124 : 74)); p.setMargins(dp(14), dp(166 + 84 * n), dp(14), 0); f.addView(c, p); }
        float[] ys = {58, 128, 178, 206, 262, 290, 346, 374, 430, 458, 512};
        if (k.contains("canvas")) { final String kk = k; f.addView(new View(this) { @Override protected void onDraw(Canvas c) { for (int n = 0; n < ITEMS.length - 1; n++) { String[] t = ITEMS[n]; Paint p = new Paint(1); p.setTextSize(Integer.parseInt(t[2]) * d * (kk.contains("tiny") ? .55f : 1)); p.setColor(col(t[3])); p.setTypeface(face(!t[3].equals("g"))); String s = kk.contains("indic") ? indic(t[1]) : kk.contains("dots") && t[0].equals("p3") ? "." + t[1] : t[1]; p.setTextAlign(Paint.Align.RIGHT); float x = getWidth() - 30 * d, b = ys[n] * d + p.getTextSize(); c.drawText(s, x, b, p); Rect r = new Rect(); p.getTextBounds(s, 0, s.length(), r); log("POS " + t[0] + " " + Math.round(x - p.measureText(s)) + " " + Math.round(b + r.top) + " " + Math.round(p.measureText(s)) + " " + r.height()); } } }, -1, -1); }
        else for (int n = 0; n < ITEMS.length; n++) { String[] t = ITEMS[n]; TextView v = new TextView(this); v.setText(old ? indic(t[1]) : dots && t[0].equals("p3") ? t[1] + "." : t[1]); v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, Integer.parseInt(t[2])); v.setTextColor(col(t[3])); v.setTypeface(face(!t[3].equals("g") && !t[0].equals("para"))); v.setTextDirection(dots ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_ANY_RTL); v.setLineSpacing(0, 1.15f); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT); p.setMargins(dp(30), dp(ys[n]), dp(30), 0); f.addView(v, p); final String id = t[0]; v.addOnLayoutChangeListener((q, a, b, c, e, g, h, j, l) -> { int[] o = new int[2]; q.getLocationOnScreen(o); log("POS " + id + " " + o[0] + " " + o[1] + " " + q.getWidth() + " " + q.getHeight()); words((TextView) q, id); }); }
        // a small message of the phone's own lies over the page
        if (k.contains("toast")) Toast.makeText(this, "تم نسخ الرقم", Toast.LENGTH_LONG).show();
        // a page of the darkest kind that forbids nothing
        if (k.contains("oled")) { f.setBackgroundColor(0xFF000000); for (int n = f.getChildCount() - 1; n >= 0; n--) { View c = f.getChildAt(n); if (c instanceof TextView) ((TextView) c).setTextColor(-1); else f.removeViewAt(n); } }
        // a page that is never the same twice: a video, a counter, a line at the top
        if (k.contains("live")) f.addView(new View(this) { int n; @Override protected void onDraw(Canvas c) { n++; Paint p = new Paint(); for (int a = 0; a < 6; a++) for (int e = 0; e < 5; e++) { p.setColor(0xFF000000 | ((n * 37 + a * 90 + e * 50) & 255) << 16 | ((n * 11 + e * 70) & 255) << 8 | ((n * 53 + a * 40) & 255)); c.drawRect(getWidth() * a / 6f, 650 * d + 20 * d * e, getWidth() * (a + 1) / 6f, 670 * d + 20 * d * e, p); } p.setColor(n % 2 == 0 ? 0xFFE03030 : 0xFF30C060); c.drawRect(0, 4 * d, getWidth() / 3f, 26 * d, p); postInvalidateDelayed(60); } }, -1, -1);
        // an app that keeps its words from other apps, and one with a password on its page
        if (k.contains("sens") && android.os.Build.VERSION.SDK_INT >= 34) f.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES);
        if (k.contains("pass")) { EditText e = new EditText(this); e.setInputType(0x81); e.setText("Zq7secret88"); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, dp(56)); p.setMargins(dp(20), dp(640), dp(20), 0); f.addView(e, p); }
        setContentView(f); if (k.contains("dialog")) { TextView v = new TextView(this); v.setText("نافذة فوق الصفحة، الرمز 773184"); v.setTextSize(18); v.setTypeface(face(true)); v.setPadding(dp(20), dp(26), dp(20), dp(26)); v.setBackgroundColor(-1); v.setTextColor(0xFF1F2A6B); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, dp(110)); p.setMargins(dp(10), dp(162), dp(10), 0); f.addView(v, p); log("POS dialog " + dp(30) + " " + dp(188) + " " + (getResources().getDisplayMetrics().widthPixels - dp(60)) + " " + dp(24)); }
    }
    /** The other kinds of screen he meets: a video that never stands still with white writing over it, and a chat in its light and its dark dress, the hour beside each message. */
    class Feed extends View { final String k; final java.util.Set<String> told = new java.util.HashSet<>(); int n; Feed(android.content.Context c, String k) { super(c); this.k = k; }
        void word(Canvas c, String id, String s, float right, float base, float size, int color, boolean bold, boolean shade) { Paint p = new Paint(1); p.setTextSize(size * d); p.setColor(color); p.setTypeface(face(bold)); p.setTextAlign(Paint.Align.RIGHT); if (shade) p.setShadowLayer(2.4f * d, 0, d, 0xB0000000); c.drawText(s, right, base, p); if (told.add(id)) { Rect r = new Rect(); p.getTextBounds(s, 0, s.length(), r); log("POS " + id + " " + Math.round(right - p.measureText(s)) + " " + Math.round(base + r.top) + " " + Math.round(p.measureText(s)) + " " + r.height()); } }
        @Override protected void onDraw(Canvas c) { float w = getWidth(), h = getHeight(); n++;
            if (k.contains("video")) { Paint p = new Paint(1); p.setShader(new LinearGradient(0, 0, w, h, new int[]{0xFF6E5A48, 0xFF2E5B66, 0xFF8A7B57}, null, Shader.TileMode.CLAMP)); c.drawPaint(p); p.setShader(null); java.util.Random r = new java.util.Random(4); for (int i = 0; i < 60; i++) { float x = (r.nextFloat() * w + n * (3 + i % 7)) % w, y = r.nextFloat() * h, a = (14 + r.nextInt(60)) * d; p.setColor(0x55000000 | r.nextInt(0xFFFFFF)); c.drawOval(x - a, y - a * .6f, x + a, y + a * .6f, p); }
                word(c, "n1", "متجر الزيتونة", w - 18 * d, h * .62f, 17, -1, true, true); word(c, "p3", "للطلب واتساب 0910000123", w - 18 * d, h * .62f + 34 * d, 16, -1, false, true); word(c, "a1", "099123456780012", w - 18 * d, h * .62f + 68 * d, 17, -1, true, true); word(c, "i4", "LY38 0210 0100 0000 1234 5678 9", w - 18 * d, h * .62f + 102 * d, 15, -1, true, true); postInvalidateDelayed(50); return; }
            boolean dark = k.contains("dark"); c.drawColor(dark ? 0xFF0B141A : 0xFFEFE7DE); int ink = dark ? 0xFFE9EDEF : 0xFF111B21, dim = dark ? 0xFF8696A0 : 0xFF667781; Paint p = new Paint(1); String[][] m = {{"n1", "ابعتلي رقم الحساب"}, {"a1", "099123456780012"}, {"i4", "LY38 0210 0100 0000 1234 5678 9"}, {"p3", ".0910000123"}, {"n2", "تمام، وصل"}}; float y = 170 * d;
            for (int i = 0; i < m.length; i++) { boolean mine = i % 2 == 0; Paint q = new Paint(1); q.setTextSize(16 * d); q.setTypeface(face(false)); float t = q.measureText(m[i][1]) + 74 * d, l = mine ? 12 * d : w - 12 * d - t; p.setColor(mine ? dark ? 0xFF005C4B : 0xFFD9FDD3 : dark ? 0xFF202C33 : -1); c.drawRoundRect(l, y, l + t, y + 40 * d, 12 * d, 12 * d, p); word(c, m[i][0], m[i][1], l + t - 12 * d, y + 25 * d, 16, ink, false, false); word(c, "t" + i, "10:4" + i, l + 44 * d, y + 32 * d, 11, dim, false, false); y += 52 * d; } } }
    static String indic(String s) { StringBuilder b = new StringBuilder(); for (char c : s.toCharArray()) b.append(c >= '0' && c <= '9' ? (char) (c - '0' + 0x660) : c); return b.toString(); }
    /** Where every word of a piece stands, as the phone itself lays it out. */
    static void words(TextView v, String id) { android.text.Layout l = v.getLayout(); if (l == null) return; int[] o = new int[2]; v.getLocationOnScreen(o); java.util.regex.Matcher m = java.util.regex.Pattern.compile("[^ ]+").matcher(v.getText()); for (int n = 0; m.find(); n++) { Path p = new Path(); l.getSelectionPath(m.start(), m.end(), p); RectF r = new RectF(); p.computeBounds(r, true); int x = o[0] + v.getTotalPaddingLeft(), y = o[1] + v.getTotalPaddingTop(); log("WORD " + id + " " + n + " " + Math.round(x + r.left) + " " + Math.round(y + r.top) + " " + Math.round(x + r.right) + " " + Math.round(y + r.bottom)); } }
    int dp(float v) { return Math.round(v * d); }
}
