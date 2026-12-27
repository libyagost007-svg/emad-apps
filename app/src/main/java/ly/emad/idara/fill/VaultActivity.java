package ly.emad.idara.fill;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.autofill.AutofillManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import ly.emad.roam.R;
import ly.emad.roam.Txt;
import ly.emad.roam.Ui;

/** «المحفوظات»: الأرقام وكلمات المرور التي تظهر تحت خانات التطبيقات. الحالة فوق، القائمة في الوسط، الأزرار تحت. */
public class VaultActivity extends Activity {
    private LinearLayout col;
    private boolean secrets;
    private Dialog open;
    private CancellationSignal prompt;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        ly.emad.roam.BuildInfo.read(this);
        Look.guard(getWindow());
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);
        col = Look.col(this);
        col.setPadding(dp(18), dp(22), dp(18), dp(20));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        secrets = b != null && b.getBoolean("secrets");
    }

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); o.putBoolean("secrets", secrets); }
    @Override protected void onResume() { super.onResume(); build(); }
    /** نخرج من الشاشة: كلمة المرور الظاهرة تُخفى. */
    @Override protected void onStop() { close(); super.onStop(); }
    @Override protected void onDestroy() { if (prompt != null) prompt.cancel(); super.onDestroy(); }

    private int dp(float v) { return Look.dp(this, v); }
    private void close() { Dialog d = open; open = null; if (d != null) d.dismiss(); }
    private void show(Dialog d) { close(); open = d; d.show(); }

    static boolean on(Activity a) {
        AutofillManager m = a.getSystemService(AutofillManager.class);
        return m != null && m.hasEnabledAutofillServices();
    }

    private void build() {
        Vault v = Vault.get(this);
        col.removeAllViews();
        LinearLayout top = Look.line(this);
        top.addView(Ui.text(this, "المحفوظات", 27, Ui.bold, Ui.GOLD1), new LinearLayout.LayoutParams(0, -2, 1));
        TextView back = Ui.text(this, "رجوع", 14, Ui.bold, Ui.GOLD1);
        back.setPadding(dp(14), dp(9), dp(14), dp(9));
        back.setBackground(Ui.round(this, 0xFF141D2F, 0x66C79A3E, 1, 14));
        back.setOnClickListener(x -> finish());
        top.addView(back);
        col.addView(top);
        col.addView(Ui.text(this, "أرقام هاتفك وكلمات مرورك، مشفّرة في هذا الهاتف فقط", 13, Ui.med, Ui.MUTED), Look.lp(this, 4));
        boolean on = on(this);
        col.addView(status(v, on), Look.lp(this, 14));

        boolean dead = v.dead();
        if (dead) { v.dropDead(); show(Look.message(this, GateActivity.DEAD_TITLE, GateActivity.DEAD_TEXT, "حسنًا", null)); }

        LinearLayout list = Look.col(this);
        list.setPadding(0, dp(4), 0, dp(4));
        if (!secrets) for (Vault.Phone p : v.ordered()) list.addView(phoneRow(p), Look.lp(this, 8));
        else for (Vault.Secret s : v.secrets) list.addView(secretRow(v, s), Look.lp(this, 8));
        if (list.getChildCount() == 0) {
            TextView e = Ui.text(this, secrets ? "لا توجد كلمات مرور بعد. أضف واحدة واختر تطبيقها، فيظهر اسمها تحت خانة كلمة المرور في ذلك التطبيق وحده."
                    : "لا توجد أرقام بعد. أضف رقمك مرة واحدة، ويظهر تحت خانة رقم الهاتف في أي تطبيق.", 14, Ui.reg, Ui.MUTED);
            e.setPadding(dp(16), dp(16), dp(16), dp(16));
            e.setBackground(Ui.round(this, 0x0AFFFFFF, 0x14FFFFFF, 1, 18));
            list.addView(e, Look.lp(this, 8));
        }
        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(list);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1);
        sl.topMargin = dp(8);
        col.addView(sc, sl);

        col.addView(segment(v), Look.lp(this, 10));
        View add = v.broken ? Look.dark(this, "البدء من جديد", Ui.RED1, x -> startOver(v))
                : on ? Look.gold(this, addText(), x -> add()) : Look.dark(this, addText(), Ui.GOLD1, x -> add());
        add.setContentDescription("fill_add");
        col.addView(add, Look.lp(this, 10));
        if (!on && !v.broken) {
            View go = Look.gold(this, "تفعيل التعبئة في الحقول", x -> enable());
            go.setContentDescription("fill_enable");
            col.addView(go, Look.lp(this, 10));
        }
    }

    private String addText() { return secrets ? "إضافة كلمة مرور" : "إضافة رقم هاتف"; }

    private View status(Vault v, boolean on) {
        LinearLayout c = Look.card(this);
        LinearLayout l = Look.line(this);
        View dot = new View(this);
        dot.setBackground(Ui.round(this, v.broken ? Ui.RED1 : on ? Ui.GREEN : Ui.OFF, 0, 0, 6));
        l.addView(dot, new LinearLayout.LayoutParams(dp(11), dp(11)));
        TextView t = Ui.text(this, v.broken ? "تعذّر فتح ملف المحفوظات" : on ? "التعبئة في الحقول مفعّلة" : "التعبئة في الحقول متوقفة", 16, Ui.bold, Ui.TEXT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMarginStart(dp(10));
        l.addView(t, lp);
        c.addView(l);
        c.addView(Ui.text(this, v.broken ? "الملف تالف أو أن الهاتف لم يعطِ مفتاحه. أعد فتح إدارة، فإن تكرر فابدأ من جديد."
                : on ? "اضغط خانة رقم الهاتف أو كلمة المرور في أي تطبيق، وتظهر محفوظاتك تحتها. وإن كان فيها رقم قديم فامسحه أولًا."
                : "فعّلها مرة واحدة واختر «إدارة». تحل محل Samsung Pass أو Google في تعبئة الحقول، ويمكنك الرجوع إليهما من الصفحة نفسها.", 13, Ui.reg, Ui.MUTED), Look.lp(this, 6));
        return c;
    }

    private View segment(Vault v) {
        LinearLayout s = Look.line(this);
        s.setPadding(dp(3), dp(3), dp(3), dp(3));
        s.setBackground(Ui.round(this, 0xFF0B111D, Ui.LINE, 1, 16));
        for (int i = 0; i < 2; i++) {
            boolean me = i == 1;
            boolean sel = me == secrets;
            TextView t = Ui.text(this, me ? "كلمات المرور  " + v.secrets.size() : "أرقام الهاتف  " + v.phones.size(), 14, sel ? Ui.bold : Ui.med, sel ? Ui.GOLD1 : Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(11), 0, dp(11));
            if (sel) t.setBackground(Ui.round(this, 0x33C79A3E, 0x99C79A3E, 1, 13));
            t.setContentDescription(me ? "seg_secrets" : "seg_phones");
            t.setOnClickListener(x -> { Ui.buzz(this, false); secrets = me; build(); });
            s.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return s;
    }

    private void add() { startActivity(new Intent(this, EditActivity.class).putExtra("type", secrets ? "secret" : "phone")); }

    private void enable() {
        try { startActivityForResult(new Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:" + getPackageName())), 7); }
        catch (RuntimeException e) { byHand(); }
    }

    /** رجعت من صفحة الهاتف: نقول لك لو لم يحفظ الهاتف اختيارك (اشتكى منها أصحاب هواتف سامسونج مع تطبيقات أخرى). */
    @Override protected void onActivityResult(int q, int r, Intent d) {
        if (q == 7) col.postDelayed(() -> { if (!isFinishing()) { build(); if (r == RESULT_OK && !on(this)) byHand(); } }, 500);
    }

    private void byHand() {
        show(Look.message(this, "فعّلها من إعدادات الهاتف", "الإعدادات ← الأمان والخصوصية ← إعدادات أمان أخرى ← كلمات المرور ومفاتيح المرور والملء التلقائي. اضغط الترس بجانب الخدمة المفضلة واختر «إدارة». وإن كانت مختارة ولا تظهر القائمة، فاختر خدمة أخرى ثم ارجع إلى «إدارة».", "فتح الإعدادات",
                () -> { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (RuntimeException ignored) { } }));
    }

    private void startOver(Vault v) {
        show(Look.message(this, "تُحذف كل المحفوظات", "لا يمكن فتح الملف الحالي. البدء من جديد يحذفه نهائيًا.", "حذف والبدء من جديد", () -> { v.startOver(); build(); }));
    }

    // ===== الصفوف =====
    private View row(int icon, String title, String sub, String badge, View.OnClickListener go) {
        LinearLayout r = Look.line(this);
        r.setPadding(dp(14), dp(12), dp(14), dp(12));
        r.setBackground(Ui.round(this, 0xFF121A2A, 0x40C79A3E, 1, 18));
        r.addView(Look.icon(this, icon, 40));
        LinearLayout c = Look.col(this);
        TextView t = Txt.name(Ui.text(this, title, 17, Ui.bold, Ui.TEXT));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(t);
        c.addView(Ui.text(this, sub, 12, Ui.reg, Ui.MUTED), Look.lp(this, 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMarginStart(dp(12));
        r.addView(c, lp);
        if (badge != null) {
            TextView b = Ui.text(this, badge, 12, Ui.bold, Ui.INK);
            b.setPadding(dp(10), dp(5), dp(10), dp(5));
            b.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD2, 10, android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT));
            r.addView(b);
        }
        r.setOnClickListener(v -> { Ui.buzz(this, false); go.onClick(v); });
        return r;
    }

    private View phoneRow(Vault.Phone p) {
        return row(R.drawable.fill_phone, "\u2066" + p.number + "\u2069", p.name.isEmpty() ? "رقم محفوظ" : p.name, p.fixed ? "ثابت" : null, x -> phoneSheet(p));
    }

    private View secretRow(Vault v, Vault.Secret s) {
        String sub;
        if (s.box.isEmpty()) sub = "أُلغي مفتاحها مع قفل الشاشة. اضغط لتكتبها من جديد";
        else if (s.links.isEmpty()) sub = "••••••••  ·  غير مربوطة بتطبيق";
        else {
            StringBuilder b = new StringBuilder("••••••••  ·  ");
            for (int i = 0; i < s.links.size() && i < 2; i++) b.append(i > 0 ? "، " : "").append(name(s.links.get(i)));
            if (s.links.size() > 2) b.append(" و").append(s.links.size() - 2).append(" غيرها");
            sub = b.toString();
        }
        return row(R.drawable.fill_lock, s.name.isEmpty() ? "كلمة مرور" : s.name, sub, null, x -> { if (s.box.isEmpty()) edit(s.id, "secret"); else secretSheet(v, s); });
    }

    private static String name(Vault.Link k) { return k.domain.isEmpty() ? k.app : k.domain; }
    private void edit(String id, String type) { close(); startActivity(new Intent(this, EditActivity.class).putExtra("type", type).putExtra("edit", id)); }

    private LinearLayout.LayoutParams half(boolean second) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
        if (second) l.setMarginStart(dp(10));
        return l;
    }

    private void phoneSheet(Vault.Phone p) {
        Vault v = Vault.get(this);
        LinearLayout b = Look.col(this);
        TextView n = Ui.text(this, "\u2066" + p.number + "\u2069", 24, Ui.bold, Ui.GOLD1);
        n.setGravity(Gravity.CENTER);
        b.addView(n);
        TextView s = Ui.text(this, p.name.isEmpty() ? "رقم محفوظ" : p.name, 13, Ui.med, Ui.MUTED);
        s.setGravity(Gravity.CENTER);
        b.addView(s, Look.lp(this, 4));
        LinearLayout a = Look.line(this);
        a.addView(Look.dark(this, p.fixed ? "إلغاء التثبيت" : "تثبيت في الأول", Ui.GOLD1, x -> { v.fix(p, !p.fixed); close(); build(); }), half(false));
        a.addView(Look.dark(this, "نسخ الرقم", Ui.GOLD1, x -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("رقم", p.number));
            Toast.makeText(this, "نُسخ الرقم", Toast.LENGTH_SHORT).show();
            close();
        }), half(true));
        b.addView(a, Look.lp(this, 18));
        a = Look.line(this);
        a.addView(Look.dark(this, "تعديل", Ui.GOLD1, x -> edit(p.id, "phone")), half(false));
        a.addView(Look.dark(this, "حذف", Ui.RED1, x -> show(Look.message(this, "حذف الرقم؟", "لن يظهر \u2066" + p.number + "\u2069 في خانات الهاتف بعد الآن.", "حذف",
                () -> { v.phones.remove(p); v.save(); build(); }))), half(true));
        b.addView(a, Look.lp(this, 10));
        show(Look.sheet(this, b));
    }

    private void secretSheet(Vault v, Vault.Secret s) {
        LinearLayout b = Look.col(this);
        TextView n = Ui.text(this, s.name.isEmpty() ? "كلمة مرور" : s.name, 21, Ui.bold, Ui.GOLD1);
        n.setGravity(Gravity.CENTER);
        b.addView(n);
        LinearLayout apps = Look.card(this);
        apps.addView(Look.label(this, "تظهر في هذه التطبيقات فقط"));
        if (s.links.isEmpty()) apps.addView(Ui.text(this, "لا يوجد. افتح التطبيق واضغط خانة كلمة المرور ثم «اختر كلمة مرور»، أو اختره من «تعديل».", 13, Ui.reg, Ui.TEXT), Look.lp(this, 6));
        for (Vault.Link k : s.links) {
            boolean same = Vault.signedBy(this, k.pkg, k.cert), seen = FillService.Seen.ever(this, k.pkg);
            apps.addView(Txt.name(Ui.text(this, name(k), 15, Ui.bold, Ui.TEXT)), Look.lp(this, 8));
            boolean there = Vault.cert(this, k.pkg) != null;
            apps.addView(Ui.text(this, !there ? "غير مثبّت الآن" : !same ? "توقيعه تغيّر، فلن تُعرض فيه" : seen ? "يقبل التعبئة"
                    : "لم يطلب التعبئة بعد. إن ضغطت الخانة فيه ولم تظهر القائمة، فاضغطها مطوّلًا ثم «ملء تلقائي». وإن لم يظهر الخيار فالتطبيق يمنعها.", 12, Ui.reg, same || !there ? Ui.MUTED : Ui.RED1), Look.lp(this, 2));
        }
        b.addView(apps, Look.lp(this, 14));
        b.addView(Look.gold(this, "إظهار كلمة المرور", x -> { close(); reveal(s); }), Look.lp(this, 16));
        LinearLayout a = Look.line(this);
        a.addView(Look.dark(this, "تعديل", Ui.GOLD1, x -> edit(s.id, "secret")), half(false));
        a.addView(Look.dark(this, "حذف", Ui.RED1, x -> show(Look.message(this, "حذف كلمة المرور؟", "تُحذف «" + s.name + "» من هذا الهاتف نهائيًا. لا تتغير كلمة المرور في التطبيق نفسه.", "حذف",
                () -> { v.secrets.remove(s); v.save(); build(); }))), half(true));
        b.addView(a, Look.lp(this, 10));
        show(Look.sheet(this, b));
    }

    private void reveal(Vault.Secret s) {
        prompt = Unlock.ask(this, s, "لإظهارها على الشاشة", value -> {
            LinearLayout b = Look.col(this);
            b.addView(Ui.text(this, s.name, 14, Ui.med, Ui.MUTED));
            TextView t = Ui.text(this, "\u2066" + value + "\u2069", 26, Ui.bold, Ui.GOLD1);
            t.setTypeface(android.graphics.Typeface.MONOSPACE);
            t.setGravity(Gravity.CENTER);
            t.setTextIsSelectable(false);
            t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            t.setContentDescription("secret_value");
            t.setPadding(dp(8), dp(18), dp(8), dp(18));
            t.setBackground(Ui.round(this, 0xFF0B111D, 0x66C79A3E, 1, 16));
            b.addView(t, Look.lp(this, 10));
            b.addView(Ui.text(this, "تختفي بعد 20 ثانية. لا ننسخها حتى لا تبقى في حافظة لوحة المفاتيح.", 12, Ui.reg, Ui.MUTED), Look.lp(this, 8));
            Dialog d = Look.sheet(this, b);
            b.addView(Look.gold(this, "إخفاء", x -> close()), Look.lp(this, 16));
            show(d);
            t.postDelayed(() -> { if (open == d) close(); }, 20000);
        }, why -> { if (why.equals(Unlock.DEAD)) build(); });
    }
}
