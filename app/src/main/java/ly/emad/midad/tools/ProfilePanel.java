package ly.emad.midad.tools;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Keyboard per app: typing language, number row and toolbar preset for the app being typed in. */
final class ProfilePanel {
    private ProfilePanel() { }

    static void open(Host h) {
        Context c = h.ctx(); KTheme t = h.theme();
        String pkg = h.editor() == null ? null : h.editor().packageName;
        if (pkg == null || pkg.equals(c.getPackageName())) { h.toast("افتح الكيبورد داخل التطبيق الذي تريد تخصيصه"); return; }
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        LinearLayout col = Ui.col(c);
        col.setPadding(Ui.px(c, 10), Ui.px(c, 6), Ui.px(c, 10), Ui.px(c, 8));
        TextView head = Ui.text(c, t, "إعدادات الكيبورد في " + Profiles.appName(c, pkg), 14.5f, t.text, true);
        col.addView(head);
        List<String> langs = LangPanel.enabled(c);
        List<String> langVals = new ArrayList<>(); List<String> langNames = new ArrayList<>();
        langVals.add(""); langNames.add("تلقائي");
        for (String l : langs) { langVals.add(l); langNames.add(LangPanel.name(l)); }
        org.json.JSONObject p = Profiles.get(c, pkg);
        String curLang = p == null ? "" : p.optString("lang", "");
        row(h, col, "لغة الكتابة", langNames.toArray(new String[0]), Math.max(0, langVals.indexOf(curLang)), k -> Profiles.put(c, pkg, "lang", langVals.get(k).isEmpty() ? null : langVals.get(k)));
        int d = p == null ? -1 : p.optInt("digits", -1);
        row(h, col, "صف الأرقام", Profiles.DIGIT_NAMES, d + 1, k -> Profiles.put(c, pkg, "digits", k == 0 ? null : (Object) (k - 1)));
        String bar = p == null ? "" : p.optString("bar", "");
        int bi = 0; for (int i = 0; i < Profiles.BAR_IDS.length; i++) if (Profiles.BAR_IDS[i].equals(bar)) bi = i;
        row(h, col, "أزرار الشريط", Profiles.BAR_NAMES, bi, k -> {
            Profiles.put(c, pkg, "bar", k == 0 ? null : Profiles.BAR_IDS[k]);
            if (k > 0) h.toast("هذا الشريط يتبع ملف التطبيق");
        });
        TextView reset = Ui.chip(h, "استعادة الافتراضي", false, v -> { Profiles.remove(c, pkg); h.refresh(); h.closePanel(); h.toast("رجع الكيبورد للإعدادات العامة في هذا التطبيق"); });
        col.addView(reset, Ui.lpm(Ui.WC, Ui.px(c, 32), 0, Ui.px(c, 10), 0, 0));
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        root.setContent(sv);
        h.showPanel(root, "كيبورد لكل تطبيق");
    }

    private static void row(Host h, LinearLayout col, String title, String[] names, int sel, java.util.function.IntConsumer onPick) {
        Context c = h.ctx(); KTheme t = h.theme();
        TextView tt = Ui.text(c, t, title, 12.5f, Ui.sub(t), true);
        tt.setPadding(Ui.px(c, 2), Ui.px(c, 10), Ui.px(c, 2), Ui.px(c, 6));
        col.addView(tt);
        Flow f = new Flow(c, Ui.px(c, 6));
        List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView ch = Ui.chip(h, names[i], i == sel, null);
            ch.setOnClickListener(v -> {
                Ui.tap(v);
                onPick.accept(k);
                for (int j = 0; j < chips.size(); j++) {
                    boolean on = j == k;
                    chips.get(j).setTextColor(on ? t.accentText : t.text);
                    chips.get(j).setBackground(Ui.press(on ? t.accent : Ui.card(t), on ? Ui.mix(t.accent, 0xFF000000, 0.15f) : Ui.cardPressed(t), Ui.dp(c, 16)));
                }
                h.refresh();
            });
            ch.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.px(c, 32)));
            chips.add(ch);
            f.addView(ch);
        }
        col.addView(f);
    }
}
