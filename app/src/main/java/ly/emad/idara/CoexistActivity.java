package ly.emad.idara;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.roam.Ui;

/**
 * «مين يخدم»: أول فتحة (لو فيه تطبيق قديم مثبّت)، وتنفتح بعدها من «الأزرار».
 * لكل جزء تختار: إدارة يخدمه، القديم يخدمه، ولا الاثنين. البيانات فوق، و«كمّل» تحت عند الإبهام.
 */
public class CoexistActivity extends Activity {
    private LinearLayout col;

    private int dp(float v) { return Ui.dpi(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(Ui.BG);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(30), dp(18), dp(18));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        build();
    }

    @Override protected void onResume() { super.onResume(); build(); }

    private void build() {
        col.removeAllViews();
        boolean first = !Coexist.asked(this);
        col.addView(Ui.text(this, first ? "مرحبًا بك في إدارة" : "من يعمل", 27, Ui.bold, Ui.GOLD1));
        TextView sub = Ui.text(this, "حارس التجوال وسُبات ومنظف الأسماء في تطبيق واحد", 13, Ui.med, Ui.MUTED);
        col.addView(sub, lp(6));

        LinearLayout info = card();
        info.addView(Ui.text(this, Coexist.anyOld(this) ? "وُجدت في هاتفك النسخ المنفصلة" : "لا توجد نسخ قديمة مثبّتة", 14, Ui.bold, Ui.TEXT));
        TextView it = Ui.text(this, "تبقى كما هي وتصلها تحديثاتها. أنت تختار من يعمل في كل جزء، حتى لا يعمل اثنان معًا فتُستهلك البطارية مرتين. لا تستطيع إدارة إيقاف خدمة تطبيق آخر: تفتح لك صفحته وأنت توقفها.", 12, Ui.reg, Ui.MUTED);
        info.addView(it, lp(6));
        col.addView(info, lp(14));

        part(Coexist.LINES, "الخطوط والرصيد والمراقبة", Coexist.OLD_ROAM, "حارس التجوال");
        part(Coexist.FREEZE, "تنويم التطبيقات والبطارية", Coexist.OLD_SUBAT, "سُبات");
        part(Coexist.NAMES, "ترتيب الأسماء", Coexist.OLD_NAMES, "منظف الأسماء");

        View sp = new View(this);
        col.addView(sp, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView note = Ui.text(this, "«كلاهما» يعني خدمتَي وصول وإشعارين ومراقبة مرتين.", 12.5f, Ui.med, Ui.GOLD1);
        note.setPadding(dp(14), dp(12), dp(14), dp(12));
        note.setBackground(Ui.round(this, 0x1FC79A3E, 0x73C79A3E, 1, 16));
        col.addView(note, lp(8));

        TextView go = Ui.text(this, "متابعة", 16, Ui.bold, Ui.INK);
        go.setGravity(Gravity.CENTER);
        go.setPadding(0, dp(16), 0, dp(16));
        go.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD3, 18, GradientDrawable.Orientation.TL_BR));
        go.setContentDescription("coexist_done");
        go.setOnClickListener(v -> { Ui.buzz(this, true); Coexist.finishInto(this); });
        col.addView(go, lp(10));
        TextView hint = Ui.text(this, "يمكنك التغيير في أي وقت من «الأزرار ← من يعمل»", 11.5f, Ui.reg, Ui.MUTED);
        hint.setGravity(Gravity.CENTER);
        col.addView(hint, lp(8));
    }

    private void part(String key, String title, String pkg, String oldName) {
        LinearLayout c = card();
        c.addView(Ui.text(this, title, 14, Ui.bold, Ui.GOLD1));
        boolean inst = Coexist.installed(this, pkg);
        String s;
        if (!inst) s = oldName + " القديم غير مثبّت · يعمل عبر إدارة";
        else if (Coexist.NAMES.equals(key)) s = oldName + " مثبّت · لا يعمل في الخلفية، لا يوجد تعارض";
        else s = oldName + " مثبّت · " + (Coexist.serviceOn(this, pkg) ? "إمكانية الوصول فيه مفعّلة" : "إمكانية الوصول فيه متوقفة");
        c.addView(Ui.text(this, s, 11, Ui.reg, Ui.MUTED), lp(4));
        if (inst) c.addView(seg(key), lp(10));
        col.addView(c, lp(10));
    }

    private View seg(String key) {
        LinearLayout s = new LinearLayout(this);
        s.setOrientation(LinearLayout.HORIZONTAL);
        s.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        s.setPadding(dp(3), dp(3), dp(3), dp(3));
        s.setBackground(Ui.round(this, 0xFF0B111D, Ui.LINE, 1, 14));
        int cur = Coexist.who(this, key);
        int[] order = {Coexist.IDARA, Coexist.OLD, Coexist.BOTH};
        for (int w : order) {
            boolean on = w == cur;
            TextView t = Ui.text(this, Coexist.label(w), 13, on ? Ui.bold : Ui.med, on ? Ui.INK : Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(9), 0, dp(9));
            if (on) t.setBackground(Ui.grad(this, Ui.GOLD1, Ui.GOLD3, 11, GradientDrawable.Orientation.TL_BR));
            t.setContentDescription(key + "_" + w);
            t.setOnClickListener(v -> { Ui.buzz(this, false); Coexist.setWho(this, key, w); build(); });
            s.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return s;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(Ui.round(this, 0xFF121A2A, 0x66C79A3E, 1, 20));
        return c;
    }

    private LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        return p;
    }

    @Override public void onBackPressed() { Coexist.setAsked(this); super.onBackPressed(); }
}
