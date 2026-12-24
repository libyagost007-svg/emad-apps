package ly.emad.midad.kb;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The bar's ⋯ (3.1.1): the tools that have no place in the bar — settings, key editing, the text menu, languages, numbers,
 *  symbols — and «أبج» back to the letters. */
final class MoreMenu implements Panel {
    interface Runner { void run(String cmd); }

    static final String EDIT_KEYS = "k:edit_keys";
    static final String[][] ITEMS = {
            {Cmd.SETTINGS, "الإعدادات"}, {EDIT_KEYS, "تعديل الأزرار"}, {Cmd.TEXT_MENU, "التحديد والنسخ"},
            {Cmd.LANG, "تبديل اللغة"}, {Cmd.NUMPAD, "لوحة الأرقام"}, {Cmd.SYMBOLS, "الرموز"}};

    private final LinearLayout root;
    private final List<TextView> buttons = new ArrayList<>();
    private final List<String> names = new ArrayList<>();

    MoreMenu(PanelHost host, Runner run) {
        Context c = host.ctx();
        int[] col = host.colors();
        float d = c.getResources().getDisplayMetrics().density;
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(col[0]);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Math.round(6 * d);
        root.setPadding(p, p, p, p);
        LinearLayout row = null;
        for (int i = 0; i < ITEMS.length; i++) {
            if (i % 3 == 0) { row = new LinearLayout(c); row.setOrientation(LinearLayout.HORIZONTAL); root.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f)); }
            final String cmd = ITEMS[i][0];
            TextView b = button(c, ITEMS[i][1], col, false, d);
            b.setOnClickListener(v -> run.run(cmd));
            row.addView(b, cell(d));
        }
        LinearLayout last = new LinearLayout(c);
        last.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(last, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView back = button(c, "أبج", col, true, d);
        back.setContentDescription("العودة إلى الحروف");
        back.setOnClickListener(v -> host.close());
        last.addView(back, cell(d));
    }

    private static LinearLayout.LayoutParams cell(float d) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        int m = Math.round(4 * d);
        lp.setMargins(m, m, m, m);
        return lp;
    }

    private TextView button(Context c, String label, int[] col, boolean accent, float d) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(15.5f);
        t.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false));
        t.setTextColor(accent ? 0xFFFFFFFF : col[2]);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(12 * d);
        g.setColor(accent ? col[3] : col[1]);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null));
        t.setClickable(true);
        t.setSoundEffectsEnabled(false);
        buttons.add(t);
        names.add(label);
        return t;
    }

    @Override public View view() { return root; }

    @Override public String id() { return "more"; }

    /** state.tsv: «more <label> <cx> <cy>» per button (screen pixels). */
    public void stateLines(StringBuilder sb) {
        int[] loc = new int[2];
        for (int i = 0; i < buttons.size(); i++) {
            TextView b = buttons.get(i);
            if (b.getWidth() <= 0) continue;
            b.getLocationOnScreen(loc);
            sb.append("more ").append(names.get(i).replace(' ', '_')).append(' ')
                    .append(loc[0] + b.getWidth() / 2).append(' ').append(loc[1] + b.getHeight() / 2).append('\n');
        }
    }
}
