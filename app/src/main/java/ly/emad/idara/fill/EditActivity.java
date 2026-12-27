package ly.emad.idara.fill;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;

import ly.emad.roam.Txt;
import ly.emad.roam.Ui;

/** إضافة رقم أو كلمة مرور أو تعديلهما. ما تكتبه يبقى في هذه الشاشة حتى تضغط «حفظ»، ولا يُحفظ لو خرجت منها. */
public class EditActivity extends Activity {
    private boolean phone;
    private Vault v;
    private Vault.Phone p;
    private Vault.Secret s;
    private EditText name, value;
    private boolean fixed;
    private final List<String[]> apps = new ArrayList<>();       // {الحزمة، الموقع، وثالث لو أضفته الآن}
    private LinearLayout appBox;
    private TextView err, eye, fixBtn;
    private Dialog open;

    private int dp(float x) { return Look.dp(this, x); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        ly.emad.roam.BuildInfo.read(this);
        Look.guard(getWindow());
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        setResult(RESULT_CANCELED);
        v = Vault.get(this);
        Intent i = getIntent();
        phone = "phone".equals(i.getStringExtra("type"));
        String id = i.getStringExtra("edit");
        if (id != null) { if (phone) { for (Vault.Phone x : v.phones) if (x.id.equals(id)) p = x; } else s = v.secret(id); }
        if (id != null && p == null && s == null) { finish(); return; }
        if (!phone) {
            if (s != null) for (Vault.Link k : s.links) apps.add(new String[]{k.pkg, k.domain});
            String pkg = i.getStringExtra("pkg"), dom = i.getStringExtra("domain");
            if (pkg != null) apps.add(new String[]{pkg, dom == null ? "" : dom, "new"});
        }
        fixed = p != null ? p.fixed : v.phones.isEmpty();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);
        LinearLayout col = Look.col(this);
        col.setPadding(dp(18), dp(22), dp(18), dp(16));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        col.addView(Ui.text(this, phone ? (p == null ? "رقم هاتف جديد" : "تعديل الرقم") : s == null ? "كلمة مرور جديدة" : "تعديل كلمة المرور", 25, Ui.bold, Ui.GOLD1));
        LinearLayout f = Look.col(this);
        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(f);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1);
        sl.topMargin = dp(8);
        col.addView(sc, sl);
        if (phone) phoneForm(f); else secretForm(f);
        err = Ui.text(this, "", 13, Ui.med, Ui.RED1);
        err.setVisibility(View.GONE);
        col.addView(err, Look.lp(this, 6));
        LinearLayout a = Look.line(this);
        TextView save = Look.gold(this, "حفظ", x -> save());
        save.setContentDescription("fill_save");
        a.addView(save, new LinearLayout.LayoutParams(0, -2, 2));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1);
        cl.setMarginStart(dp(10));
        a.addView(Look.dark(this, "إلغاء", Ui.GOLD1, x -> finish()), cl);
        col.addView(a, Look.lp(this, 10));
        setContentView(root);
        // تصحّح ما كتبته: تختفي رسالة الخطأ
        value.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence c, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable e) { err.setVisibility(View.GONE); }
        });
        value.requestFocus();
        if (!phone && !Vault.locked(this)) needLock();
    }

    private void phoneForm(LinearLayout f) {
        f.addView(Look.label(this, "الرقم"), Look.lp(this, 6));
        value = Look.input(this, "09XXXXXXXX", InputType.TYPE_CLASS_PHONE);
        value.setContentDescription("fill_value");
        if (p != null) value.setText(p.number);
        f.addView(value, Look.lp(this, 6));
        f.addView(Look.label(this, "الاسم (اختياري)"), Look.lp(this, 14));
        name = Look.input(this, "مثال: رقمي، المتجر", InputType.TYPE_CLASS_TEXT);
        name.setContentDescription("fill_name");
        if (p != null) name.setText(p.name);
        f.addView(name, Look.lp(this, 6));
        fixBtn = Look.dark(this, "", Ui.GOLD1, x -> { fixed = !fixed; paintFix(); });
        fixBtn.setContentDescription("fill_fix");
        paintFix();
        f.addView(fixBtn, Look.lp(this, 16));
    }

    private void paintFix() { fixBtn.setText(fixed ? "✓  ثابت: يظهر أولًا دائمًا" : "تثبيت الرقم ليظهر أولًا دائمًا"); }

    private void secretForm(LinearLayout f) {
        f.addView(Look.label(this, "كلمة المرور"), Look.lp(this, 6));
        int hidden = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        int shown = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        LinearLayout l = Look.line(this);
        value = Look.input(this, s == null || s.box.isEmpty() ? "اكتبها هنا" : "اتركها فارغة لتبقى كما هي", hidden);
        value.setContentDescription("fill_value");
        l.addView(value, new LinearLayout.LayoutParams(0, -2, 1));
        eye = Ui.text(this, "إظهار", 13, Ui.bold, Ui.GOLD1);
        eye.setGravity(Gravity.CENTER);
        eye.setPadding(dp(14), dp(15), dp(14), dp(15));
        eye.setBackground(Ui.round(this, 0xFF141D2F, 0x66C79A3E, 1, 16));
        eye.setOnClickListener(x -> {
            boolean now = value.getInputType() == hidden;
            int at = value.getSelectionEnd();
            value.setInputType(now ? shown : hidden);
            value.setTypeface(Ui.med);
            value.setSelection(Math.max(0, at));
            eye.setText(now ? "إخفاء" : "إظهار");
        });
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-2, -2);
        el.setMarginStart(dp(8));
        l.addView(eye, el);
        f.addView(l, Look.lp(this, 6));
        f.addView(Look.label(this, "الاسم الذي يظهر في القائمة"), Look.lp(this, 14));
        name = Look.input(this, "مثال: حسابي في المصرف", InputType.TYPE_CLASS_TEXT);
        name.setContentDescription("fill_name");
        if (s != null) name.setText(s.name); else if (!apps.isEmpty()) name.setText(appLabel(apps.get(0)));
        f.addView(name, Look.lp(this, 6));
        f.addView(Look.label(this, "التطبيق الذي تظهر فيه"), Look.lp(this, 14));
        appBox = Look.col(this);
        f.addView(appBox, Look.lp(this, 6));
        paintApps();
    }

    private String appLabel(String[] a) { return a[1].isEmpty() ? Vault.appName(this, a[0]) : a[1]; }

    private void paintApps() {
        appBox.removeAllViews();
        for (String[] a : apps) {
            LinearLayout r = Look.line(this);
            r.setPadding(dp(14), dp(10), dp(10), dp(10));
            r.setBackground(Ui.round(this, 0xFF121A2A, 0x40C79A3E, 1, 16));
            r.addView(Txt.name(Ui.text(this, appLabel(a), 15, Ui.bold, Ui.TEXT)), new LinearLayout.LayoutParams(0, -2, 1));
            TextView x = Ui.text(this, "إزالة", 13, Ui.bold, Ui.RED1);
            x.setPadding(dp(12), dp(8), dp(12), dp(8));
            x.setOnClickListener(q -> { apps.remove(a); paintApps(); });
            r.addView(x);
            appBox.addView(r, Look.lp(this, 6));
        }
        TextView add = Look.dark(this, apps.isEmpty() ? "اختيار التطبيق" : "إضافة تطبيق آخر", Ui.GOLD1, x -> choose());
        add.setContentDescription("fill_app");
        appBox.addView(add, Look.lp(this, 8));
    }

    private void needLock() {
        open = Look.message(this, "فعّل قفل الشاشة أولًا", "كلمات المرور تُقفل ببصمتك أو رقم قفل هاتفك. هذا الهاتف بلا قفل، فلا نحفظها فيه مكشوفة. أرقام الهاتف تُحفظ بلا قفل.", "فتح إعدادات القفل",
                () -> { try { startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)); } catch (RuntimeException ignored) { } finish(); });
        open.show();
    }

    private void fail(String t) { err.setText(t); err.setVisibility(View.VISIBLE); Ui.buzz(this, true); }

    private void save() {
        String n = name.getText().toString().trim(), x = value.getText().toString(), id;
        if (v.broken) { fail("تعذّر فتح ملف المحفوظات. ابدأ من جديد من شاشة «المحفوظات»."); return; }
        if (phone) {
            if (!Fields.validPhone(x)) { fail("اكتب رقم هاتف صحيحًا، مثل \u206609XXXXXXXX\u2069."); return; }
            Vault.Phone dup = v.phoneOf(x);
            if (dup != null && dup != p) { fail("هذا الرقم محفوظ من قبل."); return; }
            boolean fresh = p == null;
            if (fresh) { p = new Vault.Phone(); p.id = Vault.newId(); }
            p.name = n;
            p.number = Fields.digits(x);
            if (fresh) v.phones.add(p);
            if (fixed != p.fixed) { if (fixed) for (Vault.Phone q : v.phones) q.fixed = false; p.fixed = fixed; }
            id = p.id;
        } else {
            if (!Vault.locked(this)) { needLock(); return; }
            boolean fresh = s == null;
            Vault.Secret t = fresh ? new Vault.Secret() : s;
            if (x.isEmpty() && t.box.isEmpty()) { fail("اكتب كلمة المرور."); return; }
            if (!x.isEmpty()) try {
                if (v.dead()) v.dropDead();
                v.seal(t, x);
            } catch (GeneralSecurityException | RuntimeException e) { fail("لم يقبل الهاتف حفظها. أعد المحاولة."); return; }
            List<Vault.Link> keep = new ArrayList<>();
            for (String[] a : apps) {
                Vault.Link k = null;
                // تطبيق تغيّر توقيعه وأنت أبقيته في القائمة: يبقى ربطه القديم كما هو. تزيله وتضيفه بنفسك فيُربط بتوقيعه الجديد
                if (a.length == 2) for (Vault.Link q : t.links) if (q.pkg.equals(a[0]) && q.domain.equals(a[1])) k = q;
                keep.add(k);
            }
            t.links.removeIf(q -> !keep.contains(q));
            for (int i = 0; i < apps.size(); i++) if (keep.get(i) == null && v.link(t, apps.get(i)[0], apps.get(i)[1]) == null) { fail("لم نستطع قراءة توقيع «" + appLabel(apps.get(i)) + "»."); return; }
            t.name = n.isEmpty() ? (apps.isEmpty() ? "كلمة مرور" : appLabel(apps.get(0))) : n;
            if (fresh) { t.id = Vault.newId(); v.secrets.add(t); s = t; }
            id = t.id;
        }
        if (!v.save()) { fail("لم تُكتب المحفوظات على الهاتف. تأكد من وجود مساحة فارغة وأعد المحاولة."); return; }
        value.setText("");
        setResult(RESULT_OK, new Intent().putExtra("saved", id));
        finish();
    }

    // ===== اختيار التطبيق =====
    private static final class App { String pkg, name; Drawable icon; }

    private void choose() {
        List<App> all = new ArrayList<>();
        for (ResolveInfo r : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String k = r.activityInfo.packageName;
            boolean dup = FillService.quiet(this, k);
            for (App q : all) if (q.pkg.equals(k)) dup = true;
            if (dup) continue;
            App a = new App();
            a.pkg = k; a.name = Vault.appName(this, k);
            all.add(a);
        }
        all.sort((a, b) -> java.text.Collator.getInstance(new java.util.Locale("ar")).compare(a.name, b.name));
        List<App> shown = new ArrayList<>(all);
        LinearLayout b = Look.col(this);
        b.addView(Ui.text(this, "اختر التطبيق", 19, Ui.bold, Ui.GOLD1));
        ListView lv = new ListView(this);
        lv.setDivider(null);
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup g) {
                App a = shown.get(i);
                LinearLayout r = Look.line(EditActivity.this);
                r.setPadding(dp(6), dp(9), dp(6), dp(9));
                ImageView im = new ImageView(EditActivity.this);
                try { if (a.icon == null) a.icon = getPackageManager().getApplicationIcon(a.pkg); im.setImageDrawable(a.icon); }
                catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException ignored) { }
                r.addView(im, new LinearLayout.LayoutParams(dp(36), dp(36)));
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
                tl.setMarginStart(dp(12));
                r.addView(Txt.name(Ui.text(EditActivity.this, a.name, 16, Ui.med, Ui.TEXT)), tl);
                return r;
            }
        };
        lv.setAdapter(ad);
        b.addView(lv, new LinearLayout.LayoutParams(-1, dp(320)));
        EditText q = Look.input(this, "ابحث باسم التطبيق", InputType.TYPE_CLASS_TEXT);
        q.setContentDescription("fill_find");
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence c, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable e) {
                String t = e.toString().trim().toLowerCase(java.util.Locale.ROOT);
                shown.clear();
                for (App a : all) if (a.name.toLowerCase(java.util.Locale.ROOT).contains(t)) shown.add(a);
                ad.notifyDataSetChanged();
            }
        });
        b.addView(q, Look.lp(this, 10));
        Dialog d = Look.sheet(this, b);
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        lv.setOnItemClickListener((g, r, i, l) -> {
            App a = shown.get(i);
            boolean has = false;
            for (String[] y : apps) if (y[0].equals(a.pkg) && y[1].isEmpty()) has = true;
            if (!has) apps.add(new String[]{a.pkg, "", "new"});
            if (name.getText().length() == 0) name.setText(a.name);
            paintApps();
            d.dismiss();
        });
        open = d;
        d.show();
    }

    /** خرجت من الشاشة: لا نترك كلمة مرور مكتوبة خلفك. */
    @Override protected void onStop() {
        super.onStop();
        if (!phone && value != null && !isChangingConfigurations()) value.setText("");
    }

    @Override protected void onDestroy() { if (open != null) open.dismiss(); super.onDestroy(); }
}
