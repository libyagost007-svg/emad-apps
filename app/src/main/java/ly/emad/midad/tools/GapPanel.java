package ly.emad.midad.tools;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Quick adjust of the bottom gap (space between the keys and the screen bottom; negative allowed). */
final class GapPanel {
    private GapPanel() { }
    static final int MIN = -16, MAX = 64;

    static void open(Host h) {
        Context c = h.ctx(); KTheme t = h.theme();
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        LinearLayout col = Ui.col(c);
        col.setGravity(Gravity.CENTER);
        col.setPadding(Ui.px(c, 18), Ui.px(c, 8), Ui.px(c, 18), Ui.px(c, 8));
        TextView title = Ui.text(c, t, "المسافة من الأسفل", 15, t.text, true);
        title.setGravity(Gravity.CENTER);
        col.addView(title);
        TextView val = Ui.text(c, t, "", 13, Ui.sub(t), false);
        val.setGravity(Gravity.CENTER);
        val.setPadding(0, Ui.px(c, 4), 0, Ui.px(c, 8));
        col.addView(val);
        SeekBar sb = new SeekBar(c);
        sb.setMax(MAX - MIN);
        int cur = h.mode("bottom_gap");
        if (cur == 0) cur = Prefs.i(c, "bottom_gap", 0);
        sb.setProgress(cur - MIN);
        sb.setProgressTintList(ColorStateList.valueOf(t.accent));
        sb.setThumbTintList(ColorStateList.valueOf(t.accent));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.alpha(t.text, 0.25f)));
        Runnable show = () -> val.setText((sb.getProgress() + MIN) + " dp");
        show.run();
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { show.run(); if (user) h.setMode("bottom_gap", p + MIN); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        col.addView(sb, Ui.lp(Ui.MP, Ui.px(c, 40)));
        LinearLayout btns = Ui.row(c);
        btns.setPadding(0, Ui.px(c, 12), 0, 0);
        btns.addView(Ui.button(h, "إعادة الضبط", false, v -> { sb.setProgress(-MIN); h.setMode("bottom_gap", 0); }), Ui.lpm(0, Ui.px(c, 38), 0, 0, Ui.px(c, 6), 0));
        ((LinearLayout.LayoutParams) btns.getChildAt(0).getLayoutParams()).weight = 1;
        TextView done = Ui.button(h, "تم", true, v -> h.closePanel());
        LinearLayout.LayoutParams dp = Ui.lpm(0, Ui.px(c, 38), Ui.px(c, 6), 0, 0, 0); dp.weight = 1;
        btns.addView(done, dp);
        col.addView(btns, Ui.lp(Ui.MP, Ui.WC));
        root.setContent(col);
        h.showPanel(root, "المسافة السفلية");
    }
}
