package ly.emad.midad.tools;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Reply templates: pick a template, fill its variables, preview, insert. */
final class TemplatesPanel {
    private TemplatesPanel() { }

    static void open(Host h) {
        Context c = h.ctx(); KTheme t = h.theme();
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        LinearLayout list = Ui.col(c);
        list.setPadding(Ui.px(c, 8), Ui.px(c, 4), Ui.px(c, 8), Ui.px(c, 8));
        for (Templates.Tpl tp : Templates.all(c)) {
            LinearLayout card = Ui.col(c);
            card.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 12)));
            card.setPadding(Ui.px(c, 14), Ui.px(c, 9), Ui.px(c, 14), Ui.px(c, 9));
            card.addView(Ui.text(c, t, tp.name, 14.5f, t.text, true));
            TextView b = Ui.text(c, t, tp.body, 12.5f, Ui.sub(t), false);
            b.setMaxLines(2); b.setEllipsize(TextUtils.TruncateAt.END);
            b.setPadding(0, Ui.px(c, 3), 0, 0);
            card.addView(b);
            card.setOnClickListener(v -> { Ui.tap(v); form(h, root, tp); });
            list.addView(card, Ui.lpm(Ui.MP, Ui.WC, 0, 0, 0, Ui.px(c, 6)));
        }
        TextView manage = Ui.chip(h, "＋ أضف قالباً من الإعدادات", false, v -> h.openApp("reply_templates"));
        list.addView(manage, Ui.lpm(Ui.WC, Ui.px(c, 32), 0, Ui.px(c, 2), 0, 0));
        TextView note = Ui.text(c, t, "القالب اختصار عبارته فيها متغيّرات بين قوسين مزدوجين مثل {{الاسم}}.", 12, Ui.sub(t), false);
        note.setPadding(Ui.px(c, 4), Ui.px(c, 8), Ui.px(c, 4), 0);
        list.addView(note);
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(list);
        root.setContent(sv);
        h.showPanel(root, "قوالب الرد");
    }

    private static void form(Host h, Ui.PanelRoot root, Templates.Tpl tp) {
        Context c = h.ctx(); KTheme t = h.theme();
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 4), Ui.px(c, 2), Ui.px(c, 8), 0);
        top.addView(Ui.iconBtn(h, "back~", 34, 20, "رجوع", v -> root.closeOverlay()));
        top.addView(Ui.text(c, t, tp.name, 14.5f, t.text, true), Ui.lp(0, Ui.WC, 1));
        Map<String, String> values = new HashMap<>();
        List<Field> fields = new ArrayList<>();
        TextView preview = Ui.text(c, t, tp.body, 13.5f, t.text, false);
        Runnable insert = () -> {
            for (int i = 0; i < fields.size(); i++) values.put(tp.vars.get(i), fields.get(i).value().trim());
            h.commit(Templates.fill(tp.body, values, false));
            h.closePanel();
        };
        top.addView(Ui.button(h, "إدراج الرد", true, v -> insert.run()), Ui.lp(Ui.WC, Ui.px(c, 30)));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 38)));
        LinearLayout inner = Ui.col(c);
        inner.setPadding(Ui.px(c, 8), 0, Ui.px(c, 8), Ui.px(c, 4));
        MiniKeys keys = new MiniKeys(h);
        for (int i = 0; i < tp.vars.size(); i++) {
            LinearLayout r = Ui.row(c);
            TextView l = Ui.text(c, t, tp.labels.get(i), 12.5f, Ui.sub(t), false);
            r.addView(l, Ui.lp(Ui.px(c, 86), Ui.WC));
            Field f = new Field(h, tp.labels.get(i), false);
            f.onChange = () -> {
                for (int k = 0; k < fields.size(); k++) values.put(tp.vars.get(k), fields.get(k).value().trim());
                preview.setText(Templates.fill(tp.body, values));
            };
            f.setOnClickListener(v -> keys.setTarget(f));
            fields.add(f);
            r.addView(f, Ui.lp(0, Ui.px(c, 34), 1));
            inner.addView(r, Ui.lpm(Ui.MP, Ui.WC, 0, Ui.px(c, 3), 0, Ui.px(c, 3)));
        }
        preview.setBackground(Ui.round(Ui.alpha(t.accent, 0.10f), Ui.dp(c, 10)));
        preview.setPadding(Ui.px(c, 12), Ui.px(c, 8), Ui.px(c, 12), Ui.px(c, 8));
        preview.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        inner.addView(preview, Ui.lpm(Ui.MP, Ui.WC, 0, Ui.px(c, 4), 0, 0));
        ScrollView sv = new ScrollView(c);
        sv.addView(inner);
        col.addView(sv, Ui.lp(Ui.MP, 0, 1));
        keys.setListener("التالي", () -> {
            int i = fields.indexOf(keys.target());
            if (i >= 0 && i + 1 < fields.size()) keys.setTarget(fields.get(i + 1)); else insert.run();
        });
        if (!fields.isEmpty()) keys.setTarget(fields.get(0));
        col.addView(keys, Ui.lp(Ui.MP, Ui.px(c, 150)));
        root.showSheet(col);
    }
}
