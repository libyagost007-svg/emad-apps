package ly.emad.midad;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.List;
import java.util.Map;

/** شاشة «مِداد»: خطوات التفعيل، التجربة، وكل الإعدادات. تصميم فخم: كحلي وذهبي. */
public class SettingsActivity extends Activity {
    static final int BG = 0xFF0B1226, CARD = 0xFF141D3B, GOLD = 0xFFD4AF37, GOLD_SOFT = 0xFFF3DFA2, TEXT = 0xFFEEF0F7, SUB = 0xFF98A0BD, LINE = 0xFF222D52;
    private LinearLayout body;
    private String screen = "main";

    int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        String ask = getIntent().getStringExtra("ask");
        if ("mic".equals(ask)) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        String s = getIntent().getStringExtra("screen");
        if (s != null) screen = s;
    }

    @Override protected void onResume() { super.onResume(); show(); }

    private String setupState = "";

    /** بعد نافذة اختيار الكيبورد: نحدّث الصفحة فقط إذا تغيّرت خطوات التفعيل (حتى لا تُمسح خانة التجربة). */
    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (!f || !"main".equals(screen)) return;
        String st = enabled() + "/" + selected();
        if (!st.equals(setupState)) show();
    }

    private void show() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFitsSystemWindows(true);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(10), dp(16), dp(40));
        sv.addView(body);
        switch (screen) {
            case "shortcuts": shortcuts(); break;
            case "words": words(); break;
            case "clips": clips(); break;
            default: main();
        }
        setContentView(sv);
    }

    private void go(String s) { startActivity(new Intent(this, SettingsActivity.class).putExtra("screen", s)); }

    // ---------------- الرئيسية ----------------
    private boolean enabled() {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        for (InputMethodInfo i : imm.getEnabledInputMethodList()) if (i.getPackageName().equals(getPackageName())) return true;
        return false;
    }

    private boolean selected() {
        String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return cur != null && cur.startsWith(getPackageName());
    }

    private void main() {
        TextView logo = text("مِداد", 40, GOLD, true);
        logo.setGravity(Gravity.CENTER);
        logo.setPadding(0, dp(26), 0, 0);
        body.addView(logo);
        TextView tag = text("كيبورد عربي ذكي — يكتب مثل ما تتكلم", 14, SUB, false);
        tag.setGravity(Gravity.CENTER);
        tag.setPadding(0, 0, 0, dp(22));
        body.addView(tag);

        boolean en = enabled(), sel = selected();
        setupState = en + "/" + sel;
        if (!en || !sel) {
            LinearLayout c = card("لنبدأ — خطوتان فقط");
            c.addView(step(1, "فعّل مِداد", "من قائمة لوحات المفاتيح في الإعدادات", en, v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
            c.addView(step(2, "اختره كلوحة المفاتيح", "من نافذة اختيار لوحة المفاتيح", sel, v -> getSystemService(InputMethodManager.class).showInputMethodPicker()));
            body.addView(c);
        }

        LinearLayout t = card("جرّب الكتابة");
        EditText test = new EditText(this);
        test.setHint("اكتب هنا للتجربة…");
        test.setHintTextColor(SUB);
        test.setTextColor(TEXT);
        test.setContentDescription("خانة التجربة");
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0F1734);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), LINE);
        test.setBackground(g);
        test.setPadding(dp(14), dp(12), dp(14), dp(12));
        test.setMinHeight(dp(52));
        t.addView(test);
        body.addView(t);

        LinearLayout look = card("المظهر");
        int ti = java.util.Arrays.asList(Theme.KEYS).indexOf(P.get(this).getString(P.THEME, "auto"));
        look.addView(item("الثيم", Theme.NAMES[Math.max(0, ti)], v -> choose("الثيم", Theme.NAMES, k -> { P.get(this).edit().putString(P.THEME, Theme.KEYS[k]).apply(); show(); })));
        look.addView(themeSwatches());
        look.addView(slider("ارتفاع المفاتيح", P.HEIGHT, 70, 140, 100, "%"));
        look.addView(toggle("صف أرقام دائم فوق الحروف", null, P.NUM_ROW, false));
        look.addView(toggle("أرقام عربية مشرقية (١٢٣)", null, P.AR_DIGITS, false));
        look.addView(toggle("تخطيط آيفون للعربي", "الدال في الصف الأول", P.IPHONE, false));
        look.addView(toggle("الأرقام على المفاتيح", "تظهر صغيرة وتُكتب بالضغط المطوّل", P.HINTS, true));
        look.addView(toggle("معاينة المفتاح عند الضغط", null, P.POPUP, true));
        body.addView(look);

        LinearLayout smart = card("الكتابة الذكية");
        smart.addView(toggle("إظهار الاقتراحات", "مع توقع الكلمة التالية", P.SUGGEST, true));
        smart.addView(toggle("التصحيح التلقائي (إنجليزي)", "تصحيح الأخطاء الواضحة عند المسافة", P.AUTOCORRECT, true));
        smart.addView(toggle("تعلّم كلماتي", "الكيبورد يتعلم من كتابتك", P.LEARN, true));
        smart.addView(toggle("الحرف الكبير تلقائياً", "في بداية الجمل الإنجليزية", P.AUTOCAP, true));
        smart.addView(toggle("نقطة بمسافتين", "الضغط مرتين على المسافة يضيف نقطة", P.DOUBLE_SPACE, true));
        smart.addView(toggle("وضع التخفي", "لا يتعلم ولا يحفظ الحافظة في أي خانة", P.INCOGNITO, false));
        smart.addView(item("الاختصارات", "عبارات كاملة تكتبها بكلمة قصيرة", v -> go("shortcuts")));
        smart.addView(item("القاموس الشخصي", "الكلمات التي تعلّمها الكيبورد منك", v -> go("words")));
        body.addView(smart);

        LinearLayout ges = card("الإيماءات");
        ges.addView(toggle("السحب على المسافة يحرك المؤشر", null, P.SPACE_CURSOR, true));
        ges.addView(note("سحب زر الحذف لليسار يحذف كلمات كاملة. الضغط المطوّل على 🌐 يفتح الإيموجي."));
        ges.addView(slider("مدة الضغط المطوّل", P.LONGPRESS_MS, 200, 700, 350, " ms"));
        body.addView(ges);

        LinearLayout fb = card("الاهتزاز والصوت");
        fb.addView(toggle("الاهتزاز", null, P.VIBRATE, true));
        fb.addView(slider("مدة الاهتزاز (0 = اهتزاز النظام)", P.VIB_MS, 0, 60, 0, " ms"));
        fb.addView(toggle("صوت عند الضغط", null, P.SOUND, false));
        body.addView(fb);

        LinearLayout cl = card("الحافظة ورموز التحقق");
        cl.addView(toggle("حفظ سجل الحافظة", "حذف تلقائي بعد 3 أيام، والمثبّت يبقى", P.CLIP_HISTORY, true));
        cl.addView(item("سجل الحافظة", null, v -> go("clips")));
        boolean sms = checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED;
        cl.addView(item("رموز التحقق من الرسائل", sms ? "مفعّل: آخر رمز يظهر في الشريط لمدة 10 دقائق" : "اسمح بقراءة الرسائل ليظهر الرمز في الشريط",
                v -> { if (!sms) requestPermissions(new String[]{Manifest.permission.READ_SMS}, 2); }));
        cl.addView(note("حتى بدون الإذن: أي رمز تنسخه (مثلاً من «رسائلي») يظهر في الشريط."));
        body.addView(cl);

        LinearLayout v = card("الكتابة بالصوت");
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        v.addView(item("الميكروفون", mic ? "مسموح — المس 🎤 في شريط الكيبورد" : "اسمح بالميكروفون للكتابة بالصوت",
                x -> { if (!mic) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1); }));
        body.addView(v);

        LinearLayout about = card("حول");
        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        about.addView(note("مِداد " + ver + " — صُمّم لعماد بكار.\nقوائم الكلمات: FrequencyWords (Hermit Dave) من نصوص OpenSubtitles، رخصة MIT / CC BY-SA 4.0، مع كلمات ليبية مضافة."));
        body.addView(about);
    }

    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { super.onRequestPermissionsResult(r, p, g); show(); }

    // ---------------- الاختصارات ----------------
    private void shortcuts() {
        header("الاختصارات");
        LinearLayout c = card(null);
        Map<String, String> m = Store.get(this).shortcuts();
        for (Map.Entry<String, String> e : m.entrySet())
            c.addView(item(e.getKey(), e.getValue(), v -> confirm("حذف الاختصار «" + e.getKey() + "»؟", () -> { Store.get(this).deleteShortcut(e.getKey()); show(); })));
        c.addView(item("+ اختصار جديد", "مثلاً: س1 ← رقم حسابي", v -> {
            LinearLayout f = new LinearLayout(this);
            f.setOrientation(LinearLayout.VERTICAL);
            EditText k = field("الاختصار"), ph = field("العبارة");
            f.addView(k); f.addView(ph);
            dialog("اختصار جديد", f, () -> {
                String ks = k.getText().toString().trim(), ps = ph.getText().toString().trim();
                if (!ks.isEmpty() && !ps.isEmpty() && !ks.contains(" ")) Store.get(this).putShortcut(ks, ps);
                show();
            });
        }));
        body.addView(c);
        body.addView(note("اكتب الاختصار ثم المسافة، فيتحول للعبارة كاملة."));
    }

    // ---------------- القاموس الشخصي ----------------
    private void words() {
        header("القاموس الشخصي");
        LinearLayout c = card(null);
        c.addView(item("+ أضف كلمة", null, v -> {
            EditText e = field("كلمة جديدة…");
            dialog("أضف كلمة", e, () -> { String w = e.getText().toString().trim(); if (!w.isEmpty()) Store.get(this).addWord(this, w); show(); });
        }));
        List<String[]> l = Store.get(this).userWords();
        for (String[] w : l) c.addView(item(w[0], "استُعملت " + w[1] + " مرة", v -> confirm("لن تظهر «" + w[0] + "» في الاقتراحات", () -> { Store.get(this).forget(w[0]); show(); })));
        body.addView(c);
        if (!l.isEmpty()) {
            LinearLayout c2 = card(null);
            c2.addView(item("مسح القاموس الشخصي", null, v -> confirm("مسح القاموس الشخصي؟", () -> { Store.get(this).clearUserWords(); show(); })));
            body.addView(c2);
        }
    }

    // ---------------- الحافظة ----------------
    private void clips() {
        header("سجل الحافظة");
        LinearLayout c = card(null);
        List<Store.Clip> l = Store.get(this).clips();
        if (l.isEmpty()) c.addView(note("الحافظة فارغة"));
        for (Store.Clip x : l)
            c.addView(item((x.pinned ? "📌 " : "") + (x.text.length() > 80 ? x.text.substring(0, 80) + "…" : x.text), null,
                    v -> choose("المقطع", new String[]{x.pinned ? "إلغاء التثبيت" : "تثبيت", "حذف"}, k -> {
                        if (k == 0) Store.get(this).pinClip(x.id, !x.pinned); else Store.get(this).deleteClip(x.id);
                        show();
                    })));
        body.addView(c);
    }

    // ---------------- عناصر التصميم ----------------
    private void header(String t) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("›", 30, GOLD, false);
        back.setPadding(dp(8), 0, dp(14), 0);
        back.setContentDescription("رجوع");
        back.setOnClickListener(v -> finish());
        r.addView(back);
        r.addView(text(t, 24, GOLD_SOFT, true));
        r.setPadding(0, dp(18), 0, dp(14));
        body.addView(r);
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("serif", Typeface.BOLD));
        return t;
    }

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF17214A, CARD});
        g.setCornerRadius(dp(22));
        g.setStroke(dp(1), 0x33D4AF37);
        c.setBackground(g);
        c.setPadding(dp(18), dp(14), dp(18), dp(10));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(14);
        c.setLayoutParams(p);
        if (title != null) {
            TextView t = text(title, 15, GOLD, true);
            t.setPadding(0, 0, 0, dp(6));
            c.addView(t);
        }
        return c;
    }

    private View step(int n, String title, String sub, boolean done, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(10), 0, dp(10));
        TextView num = text(done ? "✓" : String.valueOf(n), 16, done ? BG : GOLD, true);
        num.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        if (done) g.setColor(GOLD); else g.setStroke(dp(1.5f), GOLD);
        num.setBackground(g);
        r.addView(num, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(14), 0, 0, 0);
        tx.addView(text(title, 16.5f, TEXT, false));
        tx.addView(text(sub, 12.5f, SUB, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        if (!done) {
            TextView go = text("افتح", 14, BG, true);
            GradientDrawable gb = new GradientDrawable();
            gb.setColor(GOLD);
            gb.setCornerRadius(dp(16));
            go.setBackground(gb);
            go.setPadding(dp(16), dp(6), dp(16), dp(6));
            go.setOnClickListener(l);
            r.addView(go);
            r.setOnClickListener(l);
        }
        return r;
    }

    private View item(String title, String sub, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, dp(11), 0, dp(11));
        r.setMinimumHeight(dp(50));
        r.addView(text(title, 16, TEXT, false));
        if (sub != null) r.addView(text(sub, 12.5f, SUB, false));
        if (l != null) r.setOnClickListener(l);
        return r;
    }

    private View note(String s) {
        TextView t = text(s, 12.5f, SUB, false);
        t.setPadding(0, dp(6), 0, dp(8));
        t.setLineSpacing(0, 1.2f);
        return t;
    }

    private View toggle(String title, String sub, String key, boolean def) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(9), 0, dp(9));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(title, 16, TEXT, false));
        if (sub != null) tx.addView(text(sub, 12.5f, SUB, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch s = new Switch(this);
        s.setChecked(P.on(this, key, def));
        s.setContentDescription(title);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{GOLD, 0xFF8B93B3}));
        s.setTrackTintList(new ColorStateList(st, new int[]{0x88D4AF37, 0xFF2A355E}));
        s.setOnCheckedChangeListener((b, on) -> P.get(this).edit().putBoolean(key, on).apply());
        r.addView(s);
        r.setOnClickListener(x -> s.toggle());
        return r;
    }

    private View slider(String title, String key, int min, int max, int def, String unit) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(0, dp(8), 0, dp(6));
        TextView t = text(title + ": " + P.i(this, key, def) + unit, 15, TEXT, false);
        c.addView(t);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(P.i(this, key, def) - min);
        sb.setProgressTintList(ColorStateList.valueOf(GOLD));
        sb.setThumbTintList(ColorStateList.valueOf(GOLD));
        sb.setContentDescription(title);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) { t.setText(title + ": " + (p + min) + unit); if (u) P.get(SettingsActivity.this).edit().putInt(key, p + min).apply(); }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        c.addView(sb);
        return c;
    }

    /** معاينة ألوان الثيمات. */
    private View themeSwatches() {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, dp(4), 0, dp(10));
        Theme[] ts = {Theme.LIGHT, Theme.DARK, Theme.NAVY_GOLD, Theme.GLASS, Theme.EMERALD};
        for (int i = 0; i < ts.length; i++) {
            Theme th = ts[i];
            final int k = i + 1;
            View v = new View(this) {
                @Override protected void onDraw(Canvas c) {
                    android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    float w = getWidth(), h = getHeight();
                    p.setColor(th.bg); c.drawRoundRect(0, 0, w, h, dp(10), dp(10), p);
                    p.setColor(th.key);
                    for (int x = 0; x < 3; x++) c.drawRoundRect(dp(5) + x * (w - dp(10)) / 3f + dp(2), h * 0.25f, dp(5) + (x + 1) * (w - dp(10)) / 3f - dp(2), h * 0.75f, dp(3), dp(3), p);
                }
            };
            v.setContentDescription(th.name);
            v.setOnClickListener(x -> { P.get(this).edit().putString(P.THEME, Theme.KEYS[k]).apply(); show(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            lp.setMarginEnd(dp(6));
            r.addView(v, lp);
        }
        return r;
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        return e;
    }

    private void dialog(String title, View content, Runnable ok) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), 0);
        box.addView(content);
        new AlertDialog.Builder(this).setTitle(title).setView(box).setPositiveButton("حفظ", (d, w) -> ok.run()).setNegativeButton("إلغاء", null).show();
    }

    private void confirm(String msg, Runnable ok) {
        new AlertDialog.Builder(this).setMessage(msg).setPositiveButton("نعم", (d, w) -> ok.run()).setNegativeButton("إلغاء", null).show();
    }

    private void choose(String title, String[] items, java.util.function.IntConsumer pick) {
        new AlertDialog.Builder(this).setTitle(title).setItems(items, (d, w) -> pick.accept(w)).show();
    }
}
