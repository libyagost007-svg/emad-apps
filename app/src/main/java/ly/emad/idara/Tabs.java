package ly.emad.idara;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.roam.Ui;

/**
 * شريط التبويبات الست في «إدارة»، نفس الشكل في كل الشاشات:
 * الخطوط · الشبكة · المراقبة · التطبيقات (سُبات) · الأسماء (منظف الأسماء) · الأزرار.
 * الخطوط والشبكة والمراقبة والأزرار داخل شاشة حارس، والتطبيقات والأسماء شاشتين بروحهم بنفس الشريط تحت.
 */
public final class Tabs {
    public static final String[] NAMES = {"الخطوط", "الشبكة", "المراقبة", "التطبيقات", "الأسماء", "الأزرار"};
    public static final int LINES = 0, NET = 1, MON = 2, APPS = 3, CONTACTS = 4, BUTTONS = 5;
    public static final String EXTRA = "idaraTab";

    public interface Inner { boolean handle(int idx); }

    private Tabs() { }

    /** الشريط. inner: الشاشة تتصرف في تبويباتها هي (ترجع true)، وغير هك ننتقلوا للشاشة الصحيحة. */
    public static LinearLayout bar(Activity a, int active, Inner inner) {
        Ui.init(a);
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dpi(a, 4);
        bar.setPadding(p, Ui.dpi(a, 8), p, Ui.dpi(a, 12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF20D1018);
        bar.setBackground(bg);
        for (int i = 0; i < NAMES.length; i++) {
            final int idx = i;
            LinearLayout t = new LinearLayout(a);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dpi(a, 2), Ui.dpi(a, 6), Ui.dpi(a, 2), Ui.dpi(a, 6));
            TextView lbl = Ui.text(a, NAMES[i], 11.5f, i == active ? Ui.bold : Ui.med, i == active ? Ui.GOLD1 : Ui.MUTED);
            lbl.setGravity(Gravity.CENTER);
            lbl.setSingleLine(true);
            t.addView(lbl);
            View u = new View(a);
            GradientDrawable ug = new GradientDrawable();
            ug.setColor(i == active ? Ui.GOLD2 : 0x00000000);
            ug.setCornerRadius(Ui.dp(a, 2));
            u.setBackground(ug);
            LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(Ui.dpi(a, 20), Ui.dpi(a, 3));
            ul.topMargin = Ui.dpi(a, 5);
            ul.gravity = Gravity.CENTER;
            t.addView(u, ul);
            t.setTag(new View[]{lbl, u});
            t.setContentDescription("tab_" + i);
            t.setOnClickListener(v -> {
                if (inner != null && inner.handle(idx)) return;
                go(a, idx, active);
            });
            bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return bar;
    }

    /** يلوّن التبويب المختار (للشاشة اللي تتبدل تبويباتها في مكانها). */
    public static void mark(LinearLayout bar, int active) {
        for (int i = 0; i < bar.getChildCount(); i++) {
            View[] parts = (View[]) bar.getChildAt(i).getTag();
            ((TextView) parts[0]).setTextColor(i == active ? Ui.GOLD1 : Ui.MUTED);
            ((TextView) parts[0]).setTypeface(i == active ? Ui.bold : Ui.med);
            ((GradientDrawable) parts[1].getBackground()).setColor(i == active ? Ui.GOLD2 : 0x00000000);
        }
    }

    /** ينقل للتبويب: شاشة حارس للخطوط والشبكة والمراقبة والأزرار، وشاشة سُبات للتطبيقات، والمنظف للأسماء. */
    public static void go(Activity a, int idx, int from) {
        if (idx == from) return;
        Ui.buzz(a, false);
        Intent i;
        if (idx == APPS) i = new Intent(a, ly.emad.subat.MainActivity.class);
        else if (idx == CONTACTS) i = new Intent(a, ly.emad.munazzif.MainActivity.class);
        else i = new Intent(a, ly.emad.roam.MainActivity.class).putExtra(EXTRA, idx);
        a.startActivity(i);
        a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        // شاشة سُبات والمنظف ما يتكدسوش: اللي يطلع منهم يتسكر (شاشة حارس هي الأساس)
        if (from == APPS || from == CONTACTS) a.finish();
    }
}
