package ly.emad.zil;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;

/** الأذونات، مفتاح الذكاء الاصطناعي، وطول رقم الحساب. */
public class Settings extends Activity {
    /** الحالات التي لا يرسل فيها واتساب إشعارًا، فلا يرى ظِل الرسالة. */
    static final String WHY = "يعرض ظِل ما يصل في إشعارات واتساب، ولا يصل الإشعار في هذه الحالات:\n"
            + "• المحادثة أو الغرفة مكتومة، إلا عند الإشارة إليك. وتُقرأ رسائلها إذا فعّلت «رسائل الغرف المكتومة» أعلاه.\n"
            + "• المحادثة مؤرشفة.\n"
            + "• المحادثة مفتوحة أمامك في واتساب.\n"
            + "• إشعارات واتساب متوقفة في الهاتف.\n"
            + "• الرسالة أقدم من تثبيت ظِل.\n"
            + "ولحفظ الصور والصوتيات، أبقِ التنزيل التلقائي مفعّلًا في واتساب.";

    LinearLayout l;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.statusBars(this);
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout head = Ui.row(this);
        head.setBackgroundColor(Ui.BAR);
        head.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        TextView back = Ui.text(this, "›", 30, Ui.bold, Ui.GOLD);
        back.setGravity(Gravity.CENTER);
        back.setMinWidth(Ui.dp(this, 44)); back.setMinHeight(Ui.dp(this, 44));
        back.setContentDescription("رجوع");
        back.setOnClickListener(v -> finish());
        head.addView(back);
        head.addView(Ui.text(this, "الإعدادات", 20, Ui.bold, Ui.TEXT), Ui.weight());
        root.addView(head);
        ScrollView sc = new ScrollView(this);
        l = Ui.col(this);
        l.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 24));
        sc.addView(l);
        root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        build();
    }

    void build() {
        l.removeAllViews();
        SharedPreferences p = Prefs.of(this);

        section("الأذونات");
        perm("الوصول إلى الإشعارات", "أساس القراءة المخفية: تُقرأ رسائل واتساب من الإشعار دون إبلاغ المرسل.",
                Prefs.listenerOn(this), () -> Prefs.openListener(this));
        perm("الوصول إلى كل الملفات", "تُحفظ نسخة من الصور والصوتيات والمستندات عند تنزيلها، فتبقى حتى لو حُذفت.",
                Saver.allowed(), () -> Prefs.openFiles(this));
        perm("بيانات الاستخدام", "لحساب وقتك اليومي في واتساب.", Usage.allowed(this), () -> Prefs.openUsage(this));
        boolean w = WaWidget.on(this);
        perm("رسائل الغرف المكتومة", "تُقرأ من أداة واتساب داخل ظِل، والغرفة تبقى مكتومة.", w, () -> Prefs.openGroups(this));
        if (w) l.getChildAt(l.getChildCount() - 1).setOnClickListener(v -> Prefs.openGroups(this));
        section("متى لا تظهر الرسالة هنا؟");
        LinearLayout no = card();
        TextView why = Ui.text(this, WHY, 13, Ui.reg, Ui.SOFT);
        why.setLineSpacing(0, 1.35f);
        no.addView(why);
        l.addView(no);

        section("الذكاء الاصطناعي (Gemini)");
        LinearLayout ai = card();
        TextView ex = Ui.text(this, "للنص العربي في الصور، وتحويل الصوتيات إلى نص، والملخصات. احصل على مفتاح مجاني من Google AI Studio "
                + "والصقه هنا. يتطلب اتصالًا بالإنترنت، وقد لا تتوفر الخدمة في بعض البلدان.", 13, Ui.reg, Ui.SOFT);
        ai.addView(ex);
        TextView link = Ui.chip(this, "فتح صفحة المفتاح", 0, Ui.GOLD);
        link.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))); }
            catch (RuntimeException e) { Ui.toast(this, "لا يوجد متصفح"); }
        });
        ai.addView(link, Ui.margins(this, -2, -2, 0, 10, 0, 0));
        EditText key = field(p.getString("geminiKey", ""), "مفتاح Gemini (AIza…)");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        ai.addView(key, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        LinearLayout kr = Ui.row(this);
        TextView save = Ui.button(this, "حفظ المفتاح", Ui.GOLD, Ui.INK, 0);
        TextView test = Ui.button(this, "تجربة", Ui.FIELD, Ui.TEXT, Ui.LINE);
        save.setOnClickListener(v -> {
            p.edit().putString("geminiKey", key.getText().toString().trim()).apply();
            Ui.toast(this, key.getText().length() == 0 ? "مُسح المفتاح" : "حُفظ المفتاح");
        });
        test.setOnClickListener(v -> {
            p.edit().putString("geminiKey", key.getText().toString().trim()).apply();
            test.setEnabled(false);
            test.setText("جارٍ…");
            new Thread(() -> {
                String msg;
                try { Ai.text(this, "رد بكلمة واحدة فقط: تمام"); msg = "المفتاح يعمل"; }
                catch (Ai.AiException e) { msg = e.getMessage(); }
                final String m = msg;
                runOnUiThread(() -> { test.setEnabled(true); test.setText("تجربة"); Ui.toast(this, m); });
            }).start();
        });
        kr.addView(save, Ui.weight());
        View g = new View(this);
        kr.addView(g, Ui.lp(Ui.dp(this, 8), 1));
        kr.addView(test, Ui.weight());
        ai.addView(kr, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        ai.addView(toggle("قراءة العربية في الصور تلقائيًا", "aiAuto", true), Ui.margins(this, -1, -2, 0, 10, 0, 0));
        l.addView(ai);

        section("رقم الحساب");
        LinearLayout acc = card();
        acc.addView(Ui.text(this, "كل رقم ليس هاتفًا وطوله بين الحدّين يُعدّ رقم حساب. ويُتعرَّف على الآيبان (LY…) تلقائيًا.", 13, Ui.reg, Ui.SOFT));
        LinearLayout ar = Ui.row(this);
        EditText min = field(String.valueOf(p.getInt("accMin", 10)), "من");
        EditText max = field(String.valueOf(p.getInt("accMax", 20)), "إلى");
        min.setInputType(InputType.TYPE_CLASS_NUMBER);
        max.setInputType(InputType.TYPE_CLASS_NUMBER);
        ar.addView(Ui.text(this, "من", 14, Ui.med, Ui.MUTED));
        ar.addView(min, Ui.margins(this, Ui.dp(this, 70), -2, 8, 0, 14, 0));
        ar.addView(Ui.text(this, "إلى", 14, Ui.med, Ui.MUTED));
        ar.addView(max, Ui.margins(this, Ui.dp(this, 70), -2, 8, 0, 14, 0));
        TextView sv = Ui.button(this, "حفظ", Ui.GOLD, Ui.INK, 0);
        sv.setOnClickListener(v -> {
            try {
                int a = Integer.parseInt(min.getText().toString().trim()), z = Integer.parseInt(max.getText().toString().trim());
                if (a < 6 || z > 34 || a > z) throw new NumberFormatException();
                p.edit().putInt("accMin", a).putInt("accMax", z).apply();
                Prefs.apply(this);
                Ui.toast(this, "حُفظ: من " + a + " إلى " + z + " خانة");
            } catch (NumberFormatException e) {
                Ui.toast(this, "يجب أن تكون القيمتان بين 6 و34، والأولى أصغر.");
            }
        });
        ar.addView(sv);
        acc.addView(ar, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        l.addView(acc);

        section("حفظ الوسائط");
        LinearLayout md = card();
        md.addView(toggle("حفظ مقاطع الفيديو (حتى 50 م.ب)", "saveVideo", true));
        long bytes = Db.get(this).mediaBytes();
        TextView used = Ui.text(this, "المساحة المستخدمة: " + Main.kb(bytes), 13, Ui.reg, Ui.MUTED);
        used.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        md.addView(used);
        TextView clear = Ui.button(this, "مسح الوسائط المحفوظة الأقدم من 30 يومًا", Ui.FIELD, Ui.RED, Ui.LINE);
        clear.setOnClickListener(v -> {
            int n = 0;
            long cut = System.currentTimeMillis() - 30L * 86_400_000L;
            for (Db.Media m : Db.get(this).media(null, 100000)) {
                if (m.ts < cut) { new File(m.path).delete(); Db.get(this).deleteMedia(m.path); n++; }
            }
            Ui.toast(this, "عدد الملفات الممسوحة: " + n);
            build();
        });
        md.addView(clear, Ui.lp(-1, -2));
        l.addView(md);

        section("استخراج الأرقام من أي تطبيق");
        LinearLayout ex2 = card();
        ex2.addView(Ui.text(this, "حدّد أي نص في أي تطبيق، ثم اختر «استخراج الرقم» من القائمة. أو أضف زر «رقم من الحافظة» "
                + "إلى الإعدادات السريعة (اسحب الشريط إلى الأسفل ← القلم ← اسحب الزر).", 13, Ui.reg, Ui.SOFT));
        l.addView(ex2);

        TextView ver = Ui.text(this, "ظِل " + version() + " · تطوير م. عماد بكار", 12, Ui.reg, Ui.DIM);
        ver.setGravity(Gravity.CENTER);
        ver.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        ver.setPadding(0, Ui.dp(this, 20), 0, 0);
        l.addView(ver, Ui.lp(-1, -2));
    }

    String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return ""; }
    }

    void section(String t) {
        TextView s = Ui.text(this, t, 15, Ui.bold, Ui.GOLD);
        s.setPadding(Ui.dp(this, 4), Ui.dp(this, 20), 0, Ui.dp(this, 8));
        l.addView(s);
    }

    LinearLayout card() {
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        c.setBackground(Ui.round(this, Ui.CARD, Ui.LINE2, 18));
        return c;
    }

    void perm(String title, String desc, boolean on, Runnable open) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        r.setBackground(Ui.round(this, Ui.CARD, on ? Ui.LINE2 : 0xFF8A6A2E, 16));
        LinearLayout t = Ui.col(this);
        t.addView(Ui.text(this, title, 15, Ui.bold, Ui.TEXT));
        TextView d = Ui.text(this, desc, 12, Ui.reg, Ui.MUTED);
        d.setPadding(0, Ui.dp(this, 4), Ui.dp(this, 8), 0);
        t.addView(d);
        r.addView(t, Ui.weight());
        TextView b = on ? Ui.tag(this, "مفعّل", Ui.LINE2, Ui.MINT) : Ui.button(this, "تفعيل", Ui.GOLD, Ui.INK, 0);
        if (!on) b.setOnClickListener(v -> open.run());
        r.addView(b);
        l.addView(r, Ui.margins(this, -1, -2, 0, 0, 0, 8));
    }

    EditText field(String value, String hint) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.DIM);
        e.setTypeface(Ui.med);
        e.setTextSize(15);
        e.setMinHeight(Ui.dp(this, 46));
        e.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        e.setBackground(Ui.round(this, Ui.FIELD, Ui.LINE, 12));
        e.setContentDescription(hint);
        return e;
    }

    View toggle(String label, String pref, boolean def) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(Ui.TEXT);
        s.setTypeface(Ui.med);
        s.setTextSize(14);
        s.setMinHeight(Ui.dp(this, 44));
        s.setChecked(Prefs.of(this).getBoolean(pref, def));
        s.setOnCheckedChangeListener((v, on) -> Prefs.of(this).edit().putBoolean(pref, on).apply());
        return s;
    }
}
