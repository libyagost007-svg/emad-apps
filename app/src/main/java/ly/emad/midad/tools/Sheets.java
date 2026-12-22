package ly.emad.midad.tools;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Reusable overlay sheets for panels: confirm dialog and a one-field editor with its own mini keyboard. */
final class Sheets {
    private Sheets() { }

    static void confirm(Host h, Ui.PanelRoot root, String title, String msg, String yes, boolean danger, Runnable onYes) {
        KTheme t = h.theme(); Context c = h.ctx();
        LinearLayout box = Ui.col(c);
        box.setBackground(Ui.round(t.dark ? 0xFF2C2C2E : 0xFFFFFFFF, Ui.dp(c, 16)));
        box.setElevation(Ui.dp(c, 8));
        box.setPadding(Ui.px(c, 18), Ui.px(c, 16), Ui.px(c, 18), Ui.px(c, 12));
        int fg = t.dark ? 0xFFFFFFFF : 0xFF000000;
        TextView tt = Ui.text(c, t, title, 16, fg, true);
        box.addView(tt);
        if (msg != null) {
            TextView m = Ui.text(c, t, msg, 13.5f, t.dark ? 0xFFAEAEB2 : 0xFF6E6E73, false);
            m.setPadding(0, Ui.px(c, 6), 0, 0);
            m.setLineSpacing(0, 1.15f);
            box.addView(m);
        }
        LinearLayout btns = Ui.row(c);
        btns.setPadding(0, Ui.px(c, 14), 0, 0);
        TextView cancel = Ui.text(c, t, "إلغاء", 15, t.accent, false);
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(Ui.press(0, Ui.alpha(fg, 0.08f), Ui.dp(c, 10)));
        cancel.setOnClickListener(v -> { Ui.tap(v); root.closeOverlay(); });
        TextView ok = Ui.text(c, t, yes, 15, danger ? 0xFFFF3B30 : t.accent, true);
        ok.setGravity(Gravity.CENTER);
        ok.setBackground(Ui.press(0, Ui.alpha(fg, 0.08f), Ui.dp(c, 10)));
        ok.setOnClickListener(v -> { Ui.tap(v); root.closeOverlay(); onYes.run(); });
        btns.addView(cancel, Ui.lp(0, Ui.px(c, 40), 1));
        btns.addView(ok, Ui.lp(0, Ui.px(c, 40), 1));
        box.addView(btns);
        box.setClickable(true);
        box.setLayoutParams(new FrameLayout.LayoutParams(Ui.px(c, 290), Ui.WC, Gravity.CENTER));
        root.showOverlay(box, true);
    }

    /** Sheet with a title row (back, title, action) and one Field above a mini keyboard. */
    static Field editor(Host h, Ui.PanelRoot root, String title, String hint, String initial, boolean multi, String action, Consumer<String> onDone) {
        KTheme t = h.theme(); Context c = h.ctx();
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 4), Ui.px(c, 2), Ui.px(c, 8), 0);
        top.addView(Ui.iconBtn(h, "back~", 34, 20, "رجوع", v -> root.closeOverlay()));
        TextView tt = Ui.text(c, t, title, 14.5f, t.text, true);
        top.addView(tt, Ui.lp(0, Ui.WC, 1));
        Field f = new Field(h, hint, multi);
        f.set(initial);
        TextView done = Ui.button(h, action, true, v -> { root.closeOverlay(); onDone.accept(f.value()); });
        top.addView(done, Ui.lp(Ui.WC, Ui.px(c, 30)));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 38)));
        LinearLayout.LayoutParams fp = Ui.lpm(Ui.MP, multi ? Ui.WC : Ui.px(c, 38), Ui.px(c, 8), Ui.px(c, 2), Ui.px(c, 8), Ui.px(c, 4));
        col.addView(f, fp);
        MiniKeys keys = new MiniKeys(h);
        keys.setTarget(f);
        keys.setListener(action, () -> { root.closeOverlay(); onDone.accept(f.value()); });
        col.addView(keys, Ui.lp(Ui.MP, 0, 1));
        root.showSheet(col);
        return f;
    }

    static View empty(Host h, String title, String sub) {
        KTheme t = h.theme(); Context c = h.ctx();
        LinearLayout l = Ui.col(c);
        l.setGravity(Gravity.CENTER);
        l.setPadding(Ui.px(c, 24), Ui.px(c, 16), Ui.px(c, 24), Ui.px(c, 16));
        TextView a = Ui.text(c, t, title, 16, t.text, true);
        a.setGravity(Gravity.CENTER);
        l.addView(a);
        if (sub != null) {
            TextView b = Ui.text(c, t, sub, 13, Ui.sub(t), false);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, Ui.px(c, 6), 0, 0);
            b.setLineSpacing(0, 1.2f);
            l.addView(b);
        }
        return l;
    }
}
