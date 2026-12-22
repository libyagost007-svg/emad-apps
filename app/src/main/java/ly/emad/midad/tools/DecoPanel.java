package ly.emad.midad.tools;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Zakhrafa panel: live decoration switch, Arabic and Latin style pickers, decorate the field text now. */
final class DecoPanel {
    private DecoPanel() { }

    static void open(Host h) {
        Context c = h.ctx();
        KTheme t = h.theme();
        if (!Prefs.b(c, "deco_enabled", false)) Prefs.put(c, "deco_enabled", true);
        LinearLayout col = Ui.col(c);
        // top row: live switch + decorate field
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 8), Ui.px(c, 4), Ui.px(c, 8), Ui.px(c, 2));
        TextView live = Ui.chip(h, "", false, null);
        Runnable paintLive = () -> {
            boolean on = Prefs.b(c, "deco_active", false);
            live.setText(on ? "✦ الزخرفة أثناء الكتابة: تعمل" : "✦ الزخرفة أثناء الكتابة: متوقفة");
            live.setTextColor(on ? t.accentText : t.text);
            live.setBackground(Ui.press(on ? t.accent : Ui.card(t), on ? Ui.mix(t.accent, 0xFF000000, 0.15f) : Ui.cardPressed(t), Ui.dp(c, 16)));
        };
        live.setOnClickListener(v -> { Ui.tap(v); Prefs.put(c, "deco_active", !Prefs.b(c, "deco_active", false)); paintLive.run(); h.refresh(); });
        paintLive.run();
        top.addView(live, Ui.lp(0, Ui.px(c, 32), 1));
        TextView now = Ui.chip(h, "زخرفة نص الحقل", false, v -> decorateField(h));
        LinearLayout.LayoutParams np = Ui.lp(Ui.WC, Ui.px(c, 32)); np.setMarginStart(Ui.px(c, 6));
        top.addView(now, np);
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 40)));

        LinearLayout body = Ui.col(c);
        body.setPadding(Ui.px(c, 8), 0, Ui.px(c, 8), Ui.px(c, 8));
        List<TextView> arChips = new ArrayList<>(), laChips = new ArrayList<>();
        group(h, body, "عربي", Deco.AR_IDS, "deco_ar", Deco.DEF_AR, true, arChips);
        group(h, body, "English", Deco.LA_IDS, "deco_la", Deco.DEF_LA, false, laChips);
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(body);
        col.addView(sv, Ui.lp(Ui.MP, 0, 1));
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        root.setContent(col);
        h.showPanel(root, "الزخرفة");
    }

    private static void group(Host h, LinearLayout body, String title, String[] ids, String key, String def, boolean ar, List<TextView> chips) {
        Context c = h.ctx(); KTheme t = h.theme();
        TextView tt = Ui.text(c, t, title, 12.5f, Ui.sub(t), true);
        tt.setPadding(Ui.px(c, 6), Ui.px(c, 8), Ui.px(c, 6), Ui.px(c, 6));
        body.addView(tt);
        Flow f = new Flow(c, Ui.px(c, 6));
        String cur = Prefs.s(c, key, def);
        for (String id : ids) {
            String label = ar ? Deco.sampleAr(id) : Deco.sampleLa(id);
            TextView ch = Ui.chip(h, label, id.equals(cur), null);
            ch.setTextSize(16);
            ch.setOnClickListener(v -> {
                Ui.tap(v);
                Prefs.put(c, key, id);
                if (!id.endsWith("_none")) Prefs.put(c, "deco_active", true);
                for (int i = 0; i < chips.size(); i++) {
                    boolean on = ids[i].equals(id);
                    TextView x = chips.get(i);
                    x.setTextColor(on ? t.accentText : t.text);
                    x.setBackground(Ui.press(on ? t.accent : Ui.card(t), on ? Ui.mix(t.accent, 0xFF000000, 0.15f) : Ui.cardPressed(t), Ui.dp(c, 16)));
                }
                h.refresh();
            });
            ch.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.px(c, 36)));
            chips.add(ch);
            f.addView(ch);
        }
        body.addView(f);
    }

    private static void decorateField(Host h) {
        Context c = h.ctx();
        int type = h.editor() == null ? 0 : h.editor().inputType;
        int var = type & android.text.InputType.TYPE_MASK_VARIATION;
        if (var == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD || var == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                || var == android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || var == android.text.InputType.TYPE_TEXT_VARIATION_URI) {
            h.toast("لا تُزخرف حقول كلمات المرور والبريد والروابط");
            return;
        }
        String sel = h.selected();
        if (sel != null && !sel.isEmpty()) { h.ic().commitText(Tools.decorate(c, sel), 1); return; }
        String all = Edit.all(h);
        if (all.isEmpty()) { h.toast("اكتب نصاً أولاً"); return; }
        Edit.replaceAll(h, Tools.decorate(c, all));
    }
}
