package ly.emad.midad.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.keys.KeyRules;
import ly.emad.midad.keys.KeyVault;

/** 3.1.18 «المحفوظات», his words «الارقام الهواتف الي نخش بيهم … محددة علي تطبيق انا نحدده وباسورد كذلك» and «مداد فقط»: the page
 *  where he saves numbers and passwords and picks the apps they show in. The page itself opens with the fingerprint or the
 *  phone's lock (otherwise whoever holds the open phone could add an app of his own and read the passwords there); typing them
 *  asks for nothing, as he wants. No screenshot, nothing in the recent apps, and a saved password is never shown again.
 *  With the extra «ask» it is only the fingerprint sheet, for the choice «اطلب البصمة». */
public class KeysActivity extends Activity {
    private static final int HOME = 0, APP = 1, PICK = 2, PHONE = 3, PASS = 4;
    private KeyVault v;
    private boolean open, asking;
    private int screen = HOME;
    private String appPkg;                   // the app whose page is open
    private boolean code;                    // the password page is for a transaction code
    private Object editing;                  // the Phone or Pass being changed, null = a new one
    private FrameLayout root;
    private EditText f1, f2;
    private CancellationSignal cancel;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (Build.VERSION.SDK_INT >= 31) try { w.setHideOverlayWindows(true); } catch (RuntimeException ignored) { }
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.BG);
        Ui.apply(this, Prefs.real(this));
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((x, in) -> {
            android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            x.setPadding(i.left, i.top, i.right, i.bottom);
            return in;
        });
        w.setDecorFitsSystemWindows(false);
        setContentView(root);
    }

    private String askId() { return getIntent().getStringExtra("ask"); }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); }

    @Override protected void onResume() {
        super.onResume();
        if (askId() != null) { root.setBackgroundColor(0); if (!asking) unlock("كلمة المرور", this::granted); return; }
        v = KeyVault.get(this);
        if (open) { show(); return; }
        if (!KeyVault.secure(this)) { open = true; show(); return; }
        locked();
        if (!asking) unlock("المحفوظات", () -> { open = true; show(); });
    }

    @Override protected void onStop() {
        super.onStop();
        open = false;                         // away from the page = locked again
        if (sheet != null) { sheet.dismiss(); sheet = null; }
        if (f2 != null) f2.setText("");
        if (askId() != null && !asking) finish();
    }

    @Override protected void onDestroy() { if (cancel != null) cancel.cancel(); super.onDestroy(); }

    private void granted() {
        KeyVault.grant(askId(), getIntent().getStringExtra("pkg"));
        finish();
    }

    private void unlock(String title, Runnable go) {
        asking = true;
        cancel = new CancellationSignal();
        try {
            new BiometricPrompt.Builder(this).setTitle(title).setSubtitle("ببصمتك أو بقفل هاتفك")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build().authenticate(cancel, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { asking = false; go.run(); }
                        @Override public void onAuthenticationError(int code, CharSequence msg) { asking = false; if (askId() != null) finish(); }
                    });
        } catch (RuntimeException e) { asking = false; if (askId() != null) finish(); }
    }

    @Override public void onBackPressed() {
        if (!open || screen == HOME) { finish(); return; }
        if ((screen == PHONE || screen == PASS) && appPkg != null) go(APP); else { appPkg = null; go(HOME); }
    }

    private void go(int s) { screen = s; hideKeys(); show(); }

    private void hideKeys() {
        View f = getCurrentFocus();
        android.view.inputmethod.InputMethodManager m = getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (f != null && m != null) m.hideSoftInputFromWindow(f.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------ frame: title on top, content, buttons low
    private LinearLayout page(String title, LinearLayout body, View... buttons) {
        root.removeAllViews();
        f1 = f2 = null;
        LinearLayout all = Ui.vbox(this);
        LinearLayout top = Ui.hbox(this);
        top.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 10));
        TextView t = Ui.text(this, title, 23, 800, Ui.TEXT);
        Ui.ellipsize(t, 1);
        top.addView(t, Ui.lp(0, Ui.WRAP, 1));
        top.addView(Ui.secondary(this, "رجوع", x -> onBackPressed()));
        all.addView(top);
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.setVerticalScrollBarEnabled(false);
        body.setPadding(0, 0, 0, Ui.dp(this, 10));
        s.addView(body, new ScrollView.LayoutParams(Ui.MATCH, Ui.WRAP));
        all.addView(s, Ui.lp(Ui.MATCH, 0, 1));
        if (buttons.length > 0) {
            LinearLayout low = Ui.vbox(this);
            low.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 14));
            for (View b : buttons) if (b != null) {
                LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, Ui.WRAP);
                p.topMargin = Ui.dp(this, 8);
                low.addView(b, p);
            }
            all.addView(low);
        }
        root.addView(all, new FrameLayout.LayoutParams(-1, -1));
        Ui.fontTree(all);
        return all;
    }

    private View pair(View a, View b) {
        LinearLayout l = Ui.hbox(this);
        l.addView(a, Ui.lp(0, Ui.WRAP, 1));
        LinearLayout.LayoutParams p = Ui.lp(0, Ui.WRAP, 1);
        p.setMarginStart(Ui.dp(this, 8));
        l.addView(b, p);
        return l;
    }

    private void card(LinearLayout to, View... rows) {
        LinearLayout g = Ui.vbox(this);
        Ui.card(g);
        g.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        for (View r : rows) if (r != null) { if (g.getChildCount() > 0) g.addView(Ui.divider(this)); g.addView(r); }
        if (g.getChildCount() > 0) to.addView(g, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 2, 14, 4));
    }

    private View noteRow(String s, int color) {
        TextView n = Ui.text(this, s, 13.5f, 500, color);
        n.setLineSpacing(Ui.dp(this, 3), 1f);
        n.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));
        return n;
    }

    private void locked() {
        root.removeAllViews();
        LinearLayout l = Ui.vbox(this);
        l.setGravity(Gravity.CENTER);
        l.setPadding(Ui.dp(this, 30), 0, Ui.dp(this, 30), 0);
        TextView t = Ui.text(this, "المحفوظات مقفلة", 21, 700, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        l.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView n = Ui.note(this, "تُفتح ببصمتك أو بقفل هاتفك. أما الكتابة من الشريط فلا تطلب شيئًا.");
        n.setGravity(Gravity.CENTER);
        l.addView(n, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 8, 0, 18));
        l.addView(Ui.primary(this, "افتح", x -> { if (!asking) unlock("المحفوظات", () -> { open = true; show(); }); }), Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.fontTree(l);
        root.addView(l, new FrameLayout.LayoutParams(-1, -1));
    }

    private void show() {
        if (!open) return;
        if (v.broken) { brokenPage(); return; }
        switch (screen) {
            case APP: if (v.app(appPkg) != null) { appPage(); return; } screen = HOME; homePage(); return;
            case PICK: pickPage(); return;
            case PHONE: phonePage(); return;
            case PASS: passPage(); return;
            default: homePage();
        }
    }

    private void brokenPage() {
        LinearLayout b = Ui.vbox(this);
        card(b, noteRow("تعذّر فتح ملف المحفوظات. لن نكتب فوقه قبل أن تختار.", Ui.WARN));
        page("المحفوظات", b, Ui.danger(this, "ابدأ من جديد", x -> confirm("ابدأ من جديد؟", "تُحذف الأرقام وكلمات المرور والتطبيقات المختارة، ولا يمكن استرجاعها.", "احذف وابدأ", () -> { v.startOver(); go(HOME); })),
                Ui.secondary(this, "رجوع لاحقًا", x -> finish()));
    }

    // ------------------------------------------------------------------ the first page
    private void homePage() {
        LinearLayout b = Ui.vbox(this);
        card(b, noteRow("تظهر أرقامك وكلمات مرورك في الشريط فوق الأزرار، في التطبيقات التي تختارها فقط. تضغط عليها فتُكتب في الخانة، ولا يُضغط زر الدخول عنك.", Ui.TEXT2),
                usable() ? null : noteRow("مِداد ليس لوحة المفاتيح الحالية. اختره من الصفحة الرئيسية للتطبيق حتى تظهر محفوظاتك.", Ui.WARN),
                KeyVault.secure(this) ? null : noteRow("هاتفك بلا قفل شاشة، فلا تُحفظ كلمات المرور ولا تظهر حتى تفعّل القفل.", Ui.WARN));
        b.addView(Ui.section(this, "التطبيقات"));
        if (v.apps.isEmpty()) b.addView(gap(Ui.note(this, "لم تختر تطبيقًا بعد.")));
        else {
            List<View> l = new ArrayList<>();
            for (KeyVault.App a : v.apps) l.add(iconRow(icon(a.pkg), a.label, KeyVault.cert(this, a.pkg) == null ? "غير مثبّت الآن"
                    : !KeyVault.signedBy(this, a) ? "توقيعه تغيّر، فلا يظهر فيه شيء" : counts(a), x -> { appPkg = a.pkg; go(APP); }));
            card(b, l.toArray(new View[0]));
        }
        if (!v.phones.isEmpty()) {
            b.addView(Ui.section(this, "أرقام الهاتف"));
            List<View> l = new ArrayList<>();
            for (KeyVault.Phone p : v.phones) l.add(Ui.navRow(this, "\u200E" + p.number, (p.name.isEmpty() ? "رقم محفوظ" : p.name) + (p.fixed ? " · الأول دائمًا" : ""), x -> { editing = p; appPkg = null; go(PHONE); }));
            card(b, l.toArray(new View[0]));
        }
        if (!v.passes.isEmpty()) {
            b.addView(Ui.section(this, "كلمات المرور والرموز"));
            List<View> l = new ArrayList<>();
            for (KeyVault.Pass p : v.passes) l.add(Ui.navRow(this, p.name, p.code ? (p.auto ? "رمز عمليات · يُكتب تلقائيًا" : "رمز عمليات · بلمسة") : "•••••••• · مشفّرة", x -> { editing = p; code = p.code; appPkg = null; go(PASS); }));
            card(b, l.toArray(new View[0]));
            b.addView(Ui.section(this, "الأمان"));
            card(b, Ui.switchRow(this, "اطلب البصمة قبل كلمة المرور", v.ask ? "تُطلب بصمتك قبل كل كتابة، فلا يُكتب رمز تلقائيًا" : "من يمسك هاتفك وهو مفتوح يستطيع كتابتها", v.ask, on -> { v.ask = on; store(); }));
        }
        page("المحفوظات", b, pair(Ui.secondary(this, "إضافة رقم", x -> { editing = null; appPkg = null; go(PHONE); }),
                Ui.secondary(this, "إضافة كلمة مرور", x -> newPass(null, false))), Ui.primary(this, "إضافة تطبيق", x -> go(PICK)));
    }

    private void newPass(String pkg, boolean code) {
        if (!KeyVault.secure(this)) { toast("فعّل قفل الشاشة في هاتفك أولًا"); return; }
        if (pkg != null && KeyVault.browser(this, pkg)) { toast("المتصفح يفتح كل المواقع، فلا تظهر فيه كلمات المرور"); return; }
        editing = null; appPkg = pkg; this.code = code; go(PASS);
    }

    private View gap(View n) { n.setPadding(Ui.dp(this, 24), Ui.dp(this, 2), Ui.dp(this, 24), Ui.dp(this, 6)); return n; }

    private String counts(KeyVault.App a) {
        int p = 0, w = 0, r = 0;
        for (KeyVault.Phone x : v.phones) if (a.ids.contains(x.id)) p++;
        for (KeyVault.Pass x : v.passes) if (a.ids.contains(x.id)) { if (x.code) r++; else w++; }
        if (p + w + r == 0) return "لا يظهر فيه شيء بعد";
        String s = p == 0 ? "" : p == 1 ? "رقم واحد" : p == 2 ? "رقمان" : p + " أرقام", t = w == 0 ? "" : w == 1 ? "كلمة مرور واحدة" : w == 2 ? "كلمتا مرور" : w + " كلمات مرور";
        String o = s + (s.isEmpty() || t.isEmpty() ? "" : " · ") + t;
        return r == 0 ? o : o + (o.isEmpty() ? "" : " · ") + "رمز العمليات";
    }

    private Drawable icon(String pkg) { try { return getPackageManager().getApplicationIcon(pkg); } catch (PackageManager.NameNotFoundException | RuntimeException e) { return null; } }

    private View iconRow(Drawable d, String title, String sub, View.OnClickListener go) {
        LinearLayout r = Ui.navRow(this, title, sub, go);
        ImageView i = new ImageView(this);
        i.setImageDrawable(d);
        LinearLayout.LayoutParams p = Ui.lp(Ui.dp(this, 38), Ui.dp(this, 38));
        p.setMarginEnd(Ui.dp(this, 12));
        r.addView(i, 0, p);
        return r;
    }

    // ------------------------------------------------------------------ one app: what shows in it
    private void appPage() {
        KeyVault.App a = v.app(appPkg);
        LinearLayout b = Ui.vbox(this);
        boolean web = KeyVault.browser(this, a.pkg);
        if (KeyVault.cert(this, a.pkg) != null && !KeyVault.signedBy(this, a))
            card(b, noteRow("توقيع هذا التطبيق ليس توقيع التطبيق الذي اخترته، وقد يكون تطبيقًا يقلّده. لن يظهر فيه شيء. إن كنت واثقًا منه فأزله وأضفه من جديد.", Ui.DANGER));
        b.addView(Ui.section(this, "أرقام الهاتف"));
        List<View> l = new ArrayList<>();
        for (KeyVault.Phone p : v.phones) l.add(Ui.switchRow(this, "\u200E" + p.number, p.name.isEmpty() ? null : p.name, a.ids.contains(p.id), on -> mark(a, p.id, on)));
        if (l.isEmpty()) b.addView(gap(Ui.note(this, "لا يوجد رقم محفوظ. أضف رقمك من الأسفل."))); else card(b, l.toArray(new View[0]));
        b.addView(Ui.section(this, "كلمات المرور"));
        l.clear();
        if (!web) for (KeyVault.Pass p : v.passes) if (!p.code) l.add(Ui.switchRow(this, p.name, null, a.ids.contains(p.id), on -> mark(a, p.id, on)));
        if (web) b.addView(gap(Ui.note(this, "هذا متصفح يفتح كل المواقع، ومنها ما يقلّد غيره، فلا تظهر فيه كلمات المرور.")));
        else if (l.isEmpty()) b.addView(gap(Ui.note(this, "لا توجد كلمة مرور محفوظة. أضفها من الأسفل."))); else card(b, l.toArray(new View[0]));
        if (!web) {
            b.addView(Ui.section(this, "رمز العمليات داخل التطبيق"));
            l.clear();
            for (KeyVault.Pass p : v.passes) if (p.code) {
                boolean on = a.ids.contains(p.id);
                l.add(Ui.switchRow(this, p.name, null, on, x -> { mark(a, p.id, x); show(); }));
                if (on) l.add(Ui.navRow(this, "خانة الرمز", placeLine(a, p), x -> placeSheet(a, p)));
            }
            if (l.isEmpty()) b.addView(gap(Ui.note(this, "الرمز الذي يطلبه التطبيق قبل إتمام العملية. يُكتب في خانته، ويبقى زر التأكيد لك.")));
            else card(b, l.toArray(new View[0]));
        }
        page(a.label, b, web ? null : Ui.secondary(this, "إضافة رمز العمليات", x -> newPass(a.pkg, true)), Ui.danger(this, "إزالة التطبيق", x -> confirm("إزالة «" + a.label + "»؟", "لا يظهر فيه شيء بعد ذلك. الأرقام وكلمات المرور تبقى محفوظة.", "أزله", () -> { v.apps.remove(a); store(); appPkg = null; go(HOME); })),
                pair(Ui.primary(this, "إضافة رقم", x -> { editing = null; go(PHONE); }), Ui.primary(this, "إضافة كلمة مرور", x -> newPass(a.pkg, false))));
    }

    private void mark(KeyVault.App a, String id, boolean on) {
        a.ids.remove(id);
        if (on) a.ids.add(id);
        store();
    }

    // ------------------------------------------------------------------ 3.1.22 where a transaction code goes in an app
    private String placeLine(KeyVault.App a, KeyVault.Pass p) {
        ly.emad.midad.keys.CodeMark m = v.place(a, p.id);
        if (m == null) return "لم تُعرف بعد. اضغط الرمز في خانته مرة واحدة";
        if (m.old) return "كتبت غيره بيدك، فتوقفت الكتابة التلقائية";
        if (!p.auto || v.ask) return "معروفة · بلمسة";
        return m.held() ? "معروفة · بلمسة، اضغط لتعرف السبب" : "معروفة · يُكتب تلقائيًا";
    }

    private void placeSheet(KeyVault.App a, KeyVault.Pass p) {
        ly.emad.midad.keys.CodeMark m = v.place(a, p.id);
        String t;
        boolean canAllow = false;
        if (m == null) t = "افتح صفحة الرمز في «" + a.label + "»، ثم اضغط اسم الرمز في الشريط مرة واحدة. بعدها تُعرف الخانة وتختفي منها أرقام الهاتف.";
        else if (m.old) t = "كتبت بيدك رمزًا غير المحفوظ، وقد يكون رمزك تغيّر. اكتب الرمز الجديد في صفحته، أو اضغط اسمه في الشريط إن كان صحيحًا، فتعود الكتابة التلقائية.";
        else if (v.ask) t = "اخترت أن تُطلب البصمة، فيُكتب الرمز بعد لمستك وبصمتك.";
        else if (!p.auto) t = "الكتابة التلقائية موقوفة في صفحة هذا الرمز، فيُكتب بلمسة.";
        else if (!m.allow && m.self) { t = "أغلقت الصفحة الخانة وحدها بعد آخر رقم، فقد تُتم العملية بلا زر تأكيد. اسمح بالكتابة التلقائية فقط إن كان في الصفحة زر تضغطه أنت."; canAllow = true; }
        else if (!m.allow && m.shared()) { t = "كُتب شيء آخر في خانة تشبه هذه داخل التطبيق، مثل مبلغ أو رقم هاتف، ولا فرق بينهما أمام لوحة المفاتيح. إن سمحت فقد يُكتب الرمز ظاهرًا في تلك الخانة."; canAllow = true; }
        else t = "يُكتب الرمز تلقائيًا عند فتح خانته وهي فارغة، مرة واحدة كل دقيقة على الأكثر. ولا يُضغط زر التأكيد عنك.";
        LinearLayout b = sheetBody("خانة الرمز", t);
        if (canAllow) b.addView(Ui.secondary(this, "اسمح بالكتابة التلقائية", x -> { sheet.dismiss(); m.allow = true; store(); show(); }), Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 16, 0, 0));
        if (m != null) b.addView(Ui.secondary(this, "انسَ هذه الخانة", x -> { sheet.dismiss(); v.forget(a, p.id); store(); show(); }), Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 10, 0, 0));
        b.addView(Ui.primary(this, "حسنًا", x -> sheet.dismiss()), Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 10, 0, 0));
        openSheet(b);
    }

    // ------------------------------------------------------------------ picking an app
    private void pickPage() {
        LinearLayout b = Ui.vbox(this);
        EditText find = field("ابحث عن التطبيق", InputType.TYPE_CLASS_TEXT);
        b.addView(find, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 2, 14, 8));
        LinearLayout list = Ui.vbox(this);
        b.addView(list);
        list.addView(gap(Ui.note(this, "تُقرأ قائمة التطبيقات…")));
        page("اختر التطبيق", b);
        final List<Object[]> found = new ArrayList<>();
        final Runnable fill = () -> {
            String q = find.getText().toString().trim().toLowerCase(Locale.ROOT);
            List<View> l = new ArrayList<>();
            for (Object[] o : found) if (q.isEmpty() || ((String) o[1]).toLowerCase(Locale.ROOT).contains(q))
                l.add(iconRow((Drawable) o[2], (String) o[1], v.app((String) o[0]) != null ? "مختار من قبل" : null, x -> pick((String) o[0], (String) o[1])));
            list.removeAllViews();
            if (l.isEmpty()) list.addView(gap(Ui.note(this, "لا يوجد تطبيق بهذا الاسم."))); else card(list, l.toArray(new View[0]));
            Ui.fontTree(list);
        };
        find.addTextChangedListener(new After(() -> { if (!found.isEmpty()) fill.run(); }));
        new Thread(() -> {
            PackageManager m = getPackageManager();
            List<Object[]> o = new ArrayList<>();
            java.util.HashSet<String> seen = new java.util.HashSet<>();
            for (ResolveInfo r : m.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                String p = r.activityInfo.packageName;
                if (p.equals(getPackageName()) || !seen.add(p)) continue;
                o.add(new Object[]{p, String.valueOf(r.activityInfo.applicationInfo.loadLabel(m)), r.activityInfo.applicationInfo.loadIcon(m)});
            }
            Collator c = Collator.getInstance(new Locale("ar"));
            o.sort((x, y) -> c.compare((String) x[1], (String) y[1]));
            runOnUiThread(() -> { if (screen == PICK && open) { found.addAll(o); fill.run(); } });
        }, "midad-apps").start();
    }

    private void pick(String pkg, String label) {
        if (v.app(pkg) == null) {
            String cert = KeyVault.cert(this, pkg);
            if (cert == null) { toast("تعذّرت قراءة توقيع هذا التطبيق"); return; }
            KeyVault.App a = new KeyVault.App();
            a.pkg = pkg; a.cert = cert; a.label = label;
            for (KeyVault.Phone p : v.phones) a.ids.add(p.id);       // his numbers show there at once; a password only when he says
            v.apps.add(a);
            store();
        }
        appPkg = pkg;
        go(APP);
    }

    // ------------------------------------------------------------------ a number
    private void phonePage() {
        KeyVault.Phone old = editing instanceof KeyVault.Phone ? (KeyVault.Phone) editing : null;
        LinearLayout b = Ui.vbox(this);
        EditText n = field("رقم الهاتف", InputType.TYPE_CLASS_PHONE), name = field("اسم يدل عليه (اختياري)", InputType.TYPE_CLASS_TEXT);
        TextView err = err();
        boolean[] fixed = {old != null ? old.fixed : v.phones.isEmpty()};
        if (old != null) { n.setText(old.number); name.setText(old.name); }
        b.addView(n, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 6, 14, 6));
        b.addView(name, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 6, 14, 6));
        b.addView(err);
        card(b, Ui.switchRow(this, "الأول دائمًا", "يظهر قبل بقية الأرقام", fixed[0], on -> fixed[0] = on));
        n.addTextChangedListener(new After(() -> err.setText("")));
        page(old == null ? "رقم جديد" : "تعديل الرقم", b, old == null ? null : Ui.danger(this, "حذف الرقم", x -> confirm("حذف الرقم؟", "يُحذف من كل التطبيقات.", "احذف", () -> { v.drop(old.id); store(); onBackPressed(); })),
                Ui.primary(this, "حفظ الرقم", x -> {
                    String num = KeyRules.number(n.getText());
                    KeyVault.Phone dup = v.phone(num);
                    if (!KeyRules.validNumber(num)) { err.setText("اكتب رقمًا صحيحًا"); return; }
                    if (dup != null && dup != old) { err.setText("هذا الرقم محفوظ من قبل"); return; }
                    KeyVault.Phone p = old == null ? new KeyVault.Phone() : old;
                    if (old == null) {
                        p.id = KeyVault.newId();
                        v.phones.add(p);
                        for (KeyVault.App a : v.apps) if (appPkg == null || a.pkg.equals(appPkg)) a.ids.add(p.id);
                    }
                    p.number = num; p.name = name.getText().toString().trim();
                    v.fix(p, fixed[0]);
                    if (store()) toast("حُفظ الرقم");
                    onBackPressed();
                }));
        n.requestFocus();
    }

    // ------------------------------------------------------------------ a password
    private void passPage() {
        KeyVault.Pass old = editing instanceof KeyVault.Pass ? (KeyVault.Pass) editing : null;
        if (code) { codePage(old); return; }
        LinearLayout b = Ui.vbox(this);
        EditText name = field("اسم يدل عليها، مثل حسابي", InputType.TYPE_CLASS_TEXT);
        EditText val = field(old == null ? "كلمة المرور" : "كلمة مرور جديدة (اتركها فارغة لتبقى)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextView err = err();
        if (old != null) name.setText(old.name);
        b.addView(name, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 6, 14, 6));
        b.addView(val, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 6, 14, 6));
        b.addView(err);
        card(b, noteRow("يظهر في الشريط الاسم فقط، ولا تظهر كلمة المرور فيه ولا في هذه الصفحة بعد حفظها.", Ui.TEXT2),
                old == null ? null : Ui.navRow(this, "هذه رمز عمليات داخل التطبيق", "لتُكتب في خانة الرمز لا في صفحة الدخول", x -> {
                    if (!v.canBeCode(old)) { err.setText("رمز العمليات أرقام فقط، من 4 إلى 8"); return; }
                    code = true;
                    old.code = true;
                    warnCode(auto -> { old.auto = auto; store(); show(); }, () -> { old.code = false; code = false; });
                }));
        val.addTextChangedListener(new After(() -> err.setText("")));
        name.addTextChangedListener(new After(() -> err.setText("")));
        page(old == null ? "كلمة مرور جديدة" : "تعديل كلمة المرور", b, old == null ? null : Ui.danger(this, "حذف كلمة المرور", x -> confirm("حذف كلمة المرور؟", "تُحذف من كل التطبيقات ولا يمكن استرجاعها.", "احذف", () -> { v.drop(old.id); store(); onBackPressed(); })),
                Ui.primary(this, "حفظ كلمة المرور", x -> {
                    String nm = name.getText().toString().trim(), s = val.getText().toString();
                    if (nm.isEmpty()) { err.setText("اكتب اسمًا يدل عليها"); return; }
                    if (nm.equals(s)) { err.setText("الاسم يظهر في الشريط، فلا تجعله كلمة المرور نفسها"); return; }
                    if (old == null && s.isEmpty()) { err.setText("اكتب كلمة المرور"); return; }
                    if (!v.warned) warn(() -> savePass(old, nm, s)); else savePass(old, nm, s);
                }));
        f2 = val;
        name.requestFocus();
    }

    // ------------------------------------------------------------------ 3.1.22 a transaction code
    private interface OnAuto { void on(boolean auto); }

    private void codePage(KeyVault.Pass old) {
        LinearLayout b = Ui.vbox(this);
        EditText name = field("اسم الرمز", InputType.TYPE_CLASS_TEXT);
        EditText val = field(old == null ? "الرمز، من 4 إلى 8 أرقام" : "رمز جديد (اتركه فارغًا ليبقى)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        val.setTextDirection(View.TEXT_DIRECTION_LTR);
        val.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        TextView err = err();
        name.setText(old != null ? old.name : "رمز العمليات");
        b.addView(val, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 6, 14, 6));
        b.addView(name, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 14, 6, 14, 6));
        b.addView(err);
        boolean[] auto = {old == null || old.auto};
        card(b, old == null ? null : Ui.switchRow(this, "الكتابة التلقائية", "يُكتب عند فتح خانته بلا لمسة", auto[0], on -> auto[0] = on),
                noteRow("هذا الرمز الذي يطلبه التطبيق نفسه قبل إتمام العملية، وليس كلمة مرور الدخول ولا رمزًا يصلك في رسالة. في أول مرة تضغط اسمه في خانته، ثم يُكتب فيها تلقائيًا. ولا يُضغط زر التأكيد عنك أبدًا.", Ui.TEXT2));
        val.addTextChangedListener(new After(() -> err.setText("")));
        page(old == null ? "رمز عمليات جديد" : "تعديل رمز العمليات", b, old == null ? null : Ui.danger(this, "حذف الرمز", x -> confirm("حذف الرمز؟", "يُحذف من كل التطبيقات ولا يمكن استرجاعه.", "احذف", () -> { v.drop(old.id); store(); onBackPressed(); })),
                Ui.primary(this, "حفظ الرمز", x -> {
                    String nm = name.getText().toString().trim(), s = KeyRules.number(val.getText());
                    if (nm.isEmpty()) { err.setText("اكتب اسمًا يدل عليه"); return; }
                    if (nm.equals(s)) { err.setText("الاسم يظهر في الشريط، فلا تجعله الرمز نفسه"); return; }
                    if ((old == null || !s.isEmpty()) && !KeyRules.validCode(s)) { err.setText("الرمز أرقام فقط، من 4 إلى 8"); return; }
                    if (old == null) warnCode(a -> saveCode(null, nm, s, a), null); else saveCode(old, nm, s, auto[0]);
                }));
        f2 = val;
        val.requestFocus();
    }

    private void saveCode(KeyVault.Pass old, String name, String value, boolean auto) {
        KeyVault.Pass p = old == null ? new KeyVault.Pass() : old;
        p.code = true;
        p.auto = auto;
        if (old != null && !value.isEmpty()) v.renewed(old.id);
        savePass(old == null ? null : p, name, value, p);
    }

    /** Said for each new code, before it is kept: what typing it by itself means for whoever holds the open phone. */
    private void warnCode(OnAuto go, Runnable no) {
        hideKeys();
        LinearLayout b = sheetBody("قبل الحفظ", "هذا الرمز يوافق على الدفع. مع الكتابة التلقائية يُكتب في خانته لكل من يمسك هاتفك وهو مفتوح، ولا يبقى أمامه إلا زر التأكيد. وإن كانت في التطبيق خانة مبلغ تشبه خانة الرمز تمامًا، فقد يُكتب فيها مرة ظاهرًا، فامسحه ولن يتكرر. ويمكنك إيقافها في أي وقت من صفحة الرمز.");
        b.addView(Ui.secondary(this, "احفظه واكتبه بلمسة فقط", x -> { sheet.setOnDismissListener(null); sheet.dismiss(); go.on(false); }), Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 16, 0, 0));
        b.addView(Ui.primary(this, "احفظه واكتبه تلقائيًا", x -> { sheet.setOnDismissListener(null); sheet.dismiss(); go.on(true); }), Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 10, 0, 0));
        openSheet(b);
        if (no != null) sheet.setOnDismissListener(d -> no.run());
    }

    private void savePass(KeyVault.Pass old, String name, String value) { savePass(old, name, value, old == null ? new KeyVault.Pass() : old); }

    private void savePass(KeyVault.Pass old, String name, String value, KeyVault.Pass p) {
        try { if (!value.isEmpty()) v.set(p, value); } catch (java.security.GeneralSecurityException | RuntimeException e) { toast("تعذّر التشفير في هذا الهاتف، فلم تُحفظ"); return; }
        p.name = name;
        if (old == null) {
            p.id = KeyVault.newId();
            v.passes.add(p);
            KeyVault.App a = appPkg == null ? null : v.app(appPkg);
            if (a != null) a.ids.add(p.id);
        }
        if (f2 != null) f2.setText("");
        if (store()) toast(old == null && appPkg == null ? "حُفظ. اختر من صفحة التطبيق أين يظهر" : p.code ? "حُفظ الرمز" : "حُفظت كلمة المرور");
        onBackPressed();
    }

    /** Said once, before the first password is saved: what no fingerprint means. */
    private void warn(Runnable go) {
        hideKeys();
        LinearLayout b = sheetBody("قبل الحفظ", "الكتابة من الشريط لا تطلب بصمة، فمن يمسك هاتفك وهو مفتوح يستطيع الدخول إلى حسابك. يمكنك أن تطلب البصمة الآن أو لاحقًا من هذه الصفحة.");
        b.addView(Ui.secondary(this, "احفظ واطلب البصمة", x -> { sheet.dismiss(); v.warned = true; v.ask = true; go.run(); }), Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 16, 0, 0));
        b.addView(Ui.primary(this, "احفظ بلا بصمة", x -> { sheet.dismiss(); v.warned = true; go.run(); }), Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 10, 0, 0));
        openSheet(b);
    }

    // ------------------------------------------------------------------ small parts
    private Dialog sheet;

    private LinearLayout sheetBody(String title, String text) {
        LinearLayout b = Ui.vbox(this);
        b.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        b.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 22));
        float r = Ui.dp(this, 26);
        GradientDrawable g = Ui.round(Ui.CARD, 0);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        b.setBackground(g);
        b.addView(Ui.text(this, title, 19, 700, Ui.TEXT));
        TextView n = Ui.text(this, text, 14.5f, 400, Ui.TEXT2);
        n.setLineSpacing(Ui.dp(this, 4), 1f);
        b.addView(n, Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 8, 0, 0));
        return b;
    }

    private void openSheet(LinearLayout b) {
        sheet = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        Ui.fontTree(b);
        sheet.setContentView(b);
        Window w = sheet.getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(-1, -2);
        w.setDimAmount(0.6f);
        sheet.show();
    }

    private void confirm(String title, String text, String yes, Runnable go) {
        LinearLayout b = sheetBody(title, text);
        b.addView(pair(Ui.secondary(this, "إلغاء", x -> sheet.dismiss()), Ui.danger(this, yes, x -> { sheet.dismiss(); go.run(); })), Ui.lpm(Ui.MATCH, Ui.WRAP, this, 0, 18, 0, 0));
        openSheet(b);
    }

    private EditText field(String hint, int type) {
        EditText e = Ui.field(this, hint, hint);
        e.setSingleLine(true);                 // before the type: after it, it would show a password's letters
        e.setInputType(type);
        e.setTypeface(Ui.font(500));
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_DONE);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setSaveEnabled(false);
        if (type == InputType.TYPE_CLASS_PHONE) { e.setTextDirection(View.TEXT_DIRECTION_LTR); e.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY); e.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL); }
        return e;
    }

    private TextView err() {
        TextView t = Ui.text(this, "", 13.5f, 600, Ui.DANGER);
        t.setPadding(Ui.dp(this, 24), 0, Ui.dp(this, 24), Ui.dp(this, 4));
        return t;
    }

    private boolean store() {
        boolean ok = v.save();
        if (!ok) toast("تعذّر الحفظ في الهاتف");
        return ok;
    }

    private boolean usable() {
        String id = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return id != null && id.startsWith(getPackageName() + "/");
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private static final class After implements TextWatcher {
        private final Runnable r;
        After(Runnable r) { this.r = r; }
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void afterTextChanged(Editable e) { r.run(); }
    }
}
