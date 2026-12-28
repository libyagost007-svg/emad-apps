package ly.emad.midad.app;

import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.keys.KeyRules;

/** 3.1.19, his words «حطلي جميع تاثيرات ف اعدادات»: the twelve effects by the numbers he saw on the page. A tap picks one and
 *  plays it at once on the real test keyboard below, with a made-up number; the number and the password in its bar replay it. */
final class FxPage extends Page {
    /** Index + 1 = the effect's number; the second line is what he sees, with its limit where it has one. */
    static final String[][] FX = {
            {"اللمعة", "يلمع الزر وتخرج منه دوائر ضوء، ويمتلئ مع كل رقم."},
            {"الطيران", "يطير كل رقم من الزر إلى الخانة. لا تُخبر بعض التطبيقات بمكان الخانة، فيرتفع الرقم ويذوب قبلها."},
            {"الموجة", "يمر شريط ضوء فوق الأزرار كلها، وهو نفسه لأي رقم."},
            {"خط النور", "يمتد خط مضيء على حافة لوحة المفاتيح العليا مع الكتابة."},
            {"الدفعات", "يُكتب الرقم في ثلاث دفعات، وينبض الزر مع كل دفعة."},
            {"الشرارة", "يُكتب الرقم كله دفعة واحدة، ويتطاير الشرر حول الزر."},
            {"توهّج الحواف", "يدور إطار ملوّن على حواف لوحة المفاتيح حتى يكتمل الرقم."},
            {"قطرة الماء", "تنتشر دوائر من الزر الذي ضغطته فوق الأزرار كلها."},
            {"العدّاد", "تدور الأرقام في الشريط ثم تثبت. وكلمة المرور تظهر نقاطًا."},
            {"الدائرة", "تعتم الأزرار وتمتلئ دائرة بالنسبة، ثم تظهر علامة ✓."},
            {"مطر الأرقام", "تنزل أرقام ثابتة فوق الأزرار، وليست من رقمك."},
            {"الصاروخ", "ينطلق الزر إلى الأعلى بلهب ثم يعود. قد تغطيه نوافذ بعض التطبيقات فوق لوحة المفاتيح."}};

    private final TextView[] cells = new TextView[FX.length];
    private TextView about;
    private LinearLayout still;
    private View again;

    FxPage(MainActivity a) { super(a); }
    @Override String id() { return "fx"; }
    @Override String title() { return "تأثيرات الكتابة"; }

    @Override View build() {
        LinearLayout col = column();
        about = Ui.note(c, "");
        about.setMinLines(2);
        about.setTextColor(Ui.TEXT2);
        about.setPadding(Ui.dp(c, 24), Ui.dp(c, 4), Ui.dp(c, 24), Ui.dp(c, 6));
        col.addView(about);
        // animations taken off on the phone: said first, with the way to have the effect all the same
        still = group(sw(Prefs.KEEP_FX_ALWAYS, false, "إظهار التأثير دائمًا", "الحركة متوقفة في إعدادات هاتفك، فتُكتب القيمة دفعة واحدة دون تأثير"));
        col.addView(still);
        LinearLayout grid = Ui.vbox(c);
        grid.setPadding(Ui.dp(c, 11), 0, Ui.dp(c, 11), 0);
        LinearLayout row = null;
        for (int i = 0; i < FX.length; i++) {
            if (i % 3 == 0) { row = Ui.hbox(c); grid.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP)); }
            final int n = i + 1;
            TextView t = Ui.chip(c, n + ". " + FX[i][0], false, v -> {
                d.put(Prefs.KEEP_FX, String.valueOf(n));
                a.dock.playKeep(false);
            });
            t.setTextSize(13);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(c, 2), 0, Ui.dp(c, 2), 0);
            t.setMaxLines(1);
            t.setContentDescription("تأثير " + n + ": " + FX[i][0]);
            cells[i] = t;
            LinearLayout.LayoutParams lp = Ui.lp(0, Ui.dp(c, 44), 1);
            lp.setMargins(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3));
            row.addView(t, lp);
        }
        col.addView(grid);
        again = noteBox("اضغط الرقم أو كلمة المرور في الشريط بالأسفل لإعادة العرض، ثم «حفظ». الرقم هنا للتجربة فقط.");
        col.addView(again);
        col.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 4));
        listen(this::mark);
        mark();
        a.dock.tryKeep(true);
        return scroll(col);
    }

    private void mark() {
        int on = KeyRules.effect(d.s(Prefs.KEEP_FX, "1"));
        for (int i = 0; i < cells.length; i++) Ui.setChip(cells[i], i == on - 1);
        about.setText(FX[on - 1][0] + ": " + FX[on - 1][1]);
        boolean off = motionOff();
        still.setVisibility(off ? View.VISIBLE : View.GONE);
        again.setVisibility(off ? View.GONE : View.VISIBLE);   // the page stays whole above the keyboard, without scrolling
    }

    private boolean motionOff() {
        try { return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0; } catch (Throwable t) { return false; }
    }

    @Override void onResume() { mark(); }

    @Override void destroy() {
        super.destroy();
        a.dock.tryKeep(false);
    }
}
