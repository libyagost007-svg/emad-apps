package ly.emad.midad.kb;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** «قائمة التحديد والنسخ»: تحديد الكل، تحديد كلمة، نسخ، قص، لصق, plus «أبج» back to the letters.
 *  Selecting keeps the menu open (so he can copy or cut next); copy, cut and paste go back to the letters. */
final class TextMenu implements Panel {
    interface Runner { void run(String cmd); }

    static final String[][] ITEMS = {
            {Cmd.SELECT_ALL, "تحديد الكل"}, {Cmd.SELECT_WORD, "تحديد كلمة"},
            {Cmd.COPY, "نسخ"}, {Cmd.CUT, "قص"}, {Cmd.PASTE, "لصق"},
            {Cmd.COPY_WORD, "نسخ الكلمة"}, {Cmd.CUT_WORD, "قص الكلمة"},
            {Cmd.WORD_START, "أول الكلمة"}, {Cmd.WORD_MID, "وسط الكلمة"}, {Cmd.WORD_END, "آخر الكلمة"}};
    /** Rows of ITEMS: selection, the clipboard, the word, the cursor in the word (3.1.6). */
    static final int[] ROW_OF = {0, 0, 1, 1, 1, 2, 2, 3, 3, 3};

    private final PanelHost host;
    private final LinearLayout root;
    private final List<TextView> buttons = new ArrayList<>();
    private final List<String> names = new ArrayList<>();

    TextMenu(PanelHost host, Runner run) {
        this.host = host;
        Context c = host.ctx();
        int[] col = host.colors();
        float d = c.getResources().getDisplayMetrics().density;
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(col[0]);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Math.round(6 * d);
        root.setPadding(p, p, p, p);
        LinearLayout[] rows = new LinearLayout[5];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = row(c);
            root.addView(rows[i], new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        LinearLayout r3 = rows[4];
        for (int i = 0; i < ITEMS.length; i++) {
            final String cmd = ITEMS[i][0];
            TextView b = button(c, ITEMS[i][1], col, false, d);
            b.setOnClickListener(v -> {
                run.run(cmd);
                // selecting and moving the cursor keep the menu open (copy or cut can follow); the rest go back to the letters
                if (Cmd.SELECT_ALL.equals(cmd) || Cmd.SELECT_WORD.equals(cmd) || Cmd.WORD_START.equals(cmd)
                        || Cmd.WORD_MID.equals(cmd) || Cmd.WORD_END.equals(cmd)) host.changed();
                else host.close();
            });
            rows[ROW_OF[i]].addView(b, cell(d));
        }
        TextView back = button(c, "أبج", col, true, d);
        back.setContentDescription("العودة إلى الحروف");
        back.setOnClickListener(v -> host.close());
        r3.addView(back, cell(d));
    }

    private static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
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
        t.setTypeface(Typeface.DEFAULT_BOLD);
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

    @Override public String id() { return "text_menu"; }

    /** state.tsv: «menu <label> <cx> <cy>» per button (screen pixels). */
    public void stateLines(StringBuilder sb) {
        int[] loc = new int[2];
        for (int i = 0; i < buttons.size(); i++) {
            TextView b = buttons.get(i);
            if (b.getWidth() <= 0) continue;
            b.getLocationOnScreen(loc);
            sb.append("menu ").append(names.get(i).replace(' ', '_')).append(' ')
                    .append(loc[0] + b.getWidth() / 2).append(' ').append(loc[1] + b.getHeight() / 2).append('\n');
        }
    }
}
