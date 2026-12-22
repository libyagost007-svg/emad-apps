package ly.emad.midad.tools;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** The "⋯" all-tools grid: tiles with icon above label; toggles are highlighted when on. */
final class ToolsGrid {
    private ToolsGrid() { }

    static View make(Host h, List<String> ids, Consumer<String> onLongPress) {
        Context c = h.ctx(); KTheme t = h.theme();
        int screenW = c.getResources().getDisplayMetrics().widthPixels;
        int cols = Math.max(4, screenW / Ui.px(c, 76));
        LinearLayout col = Ui.col(c);
        col.setPadding(Ui.px(c, 8), Ui.px(c, 6), Ui.px(c, 8), Ui.px(c, 8));
        LinearLayout row = null;
        for (int i = 0; i < ids.size(); i++) {
            if (i % cols == 0) { row = Ui.row(c); row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); col.addView(row, Ui.lp(Ui.MP, Ui.WC)); }
            String id = ids.get(i);
            boolean on = Tools.isOn(id, h);
            LinearLayout tile = Ui.col(c);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(0, Ui.px(c, 8), 0, Ui.px(c, 6));
            tile.setBackground(Ui.press(0, Ui.alpha(t.text, 0.10f), Ui.dp(c, 12)));
            Ui.IconView iv = new Ui.IconView(c, id, on ? t.accentText : t.toolbarIcon, 22);
            if (on) iv.setBackground(Ui.round(t.selected, Ui.dp(c, 20)));
            tile.addView(iv, Ui.lp(Ui.px(c, 40), Ui.px(c, 40)));
            TextView l = Ui.text(c, t, Tools.label(id), 11, t.text, false);
            l.setGravity(Gravity.CENTER); l.setMaxLines(2); l.setEllipsize(TextUtils.TruncateAt.END);
            l.setPadding(Ui.px(c, 2), Ui.px(c, 4), Ui.px(c, 2), 0);
            tile.addView(l, Ui.lp(Ui.MP, Ui.WC));
            tile.setOnClickListener(v -> { Ui.tap(v); Tools.open(id, h); });
            if (onLongPress != null) tile.setOnLongClickListener(v -> { Ui.tap(v); onLongPress.accept(id); return true; });
            row.addView(tile, Ui.lp(0, Ui.WC, 1));
        }
        if (row != null) while (row.getChildCount() < cols) row.addView(new View(c), Ui.lp(0, 1, 1));
        if (ids.isEmpty()) col.addView(Sheets.empty(h, "كل الأدوات في الشريط", "اضغط مطولاً على أداة في الشريط لتحريكها أو إزالتها."));
        else {
            TextView hint = Ui.text(c, t, "اضغط مطولاً على أداة لإضافتها إلى الشريط.", 12, Ui.sub(t), false);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(0, Ui.px(c, 8), 0, 0);
            col.addView(hint, Ui.lp(Ui.MP, Ui.WC));
        }
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        return sv;
    }
}
