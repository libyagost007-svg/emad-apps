package ly.emad.midad.tools;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Typing languages: add or remove a language with one tap (pref langs, comma list, default "ar,en"). */
final class LangPanel {
    private LangPanel() { }

    static final String[] CODES = {"ar", "en", "fr", "de", "tr", "es", "pt", "it", "ro", "sv", "hr", "id", "ms", "kmr", "ckb", "fa", "ur", "bn", "ru", "my"};
    static final String[] NAMES = {"العربية", "English", "Français", "Deutsch", "Türkçe", "Español", "Português", "Italiano", "Română", "Svenska",
            "Hrvatski", "Bahasa Indonesia", "Bahasa Melayu", "Kurdî (Kurmancî)", "کوردی (سۆرانی)", "فارسی", "اردو", "বাংলা", "Русский", "မြန်မာ"};

    static String name(String code) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return NAMES[i];
        return code;
    }

    static List<String> enabled(Context c) {
        String s = Prefs.s(c, "langs", "ar,en");
        List<String> l = new ArrayList<>();
        for (String x : (s == null || s.isEmpty() ? "ar,en" : s).split(",")) if (!x.trim().isEmpty()) l.add(x.trim());
        return l;
    }

    static void open(Host h) {
        Context c = h.ctx(); KTheme t = h.theme();
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        LinearLayout col = Ui.col(c);
        col.setPadding(Ui.px(c, 8), Ui.px(c, 4), Ui.px(c, 8), Ui.px(c, 8));
        TextView note = Ui.text(c, t, "اضغط على لغة لإضافتها إلى الكيبورد أو إزالتها. اسحب على زر المسافة للتبديل بينها.", 12, Ui.sub(t), false);
        note.setPadding(Ui.px(c, 4), 0, Ui.px(c, 4), Ui.px(c, 6));
        col.addView(note);
        List<LinearLayout> rows = new ArrayList<>();
        Runnable[] paint = new Runnable[1];
        for (int i = 0; i < CODES.length; i++) {
            final String code = CODES[i];
            LinearLayout r = Ui.row(c);
            r.setPadding(Ui.px(c, 14), 0, Ui.px(c, 10), 0);
            r.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 12)));
            TextView n = Ui.text(c, t, NAMES[i], 15, t.text, false);
            r.addView(n, Ui.lp(0, Ui.WC, 1));
            Ui.IconView chk = new Ui.IconView(c, "check", t.accent, 20);
            chk.setTag("chk");
            r.addView(chk, Ui.lp(Ui.px(c, 28), Ui.px(c, 28)));
            r.setOnClickListener(v -> {
                Ui.tap(v);
                List<String> en = enabled(c);
                if (en.contains(code)) {
                    if (en.size() == 1) { h.toast("يجب أن تبقى لغة واحدة على الأقل"); return; }
                    en.remove(code);
                } else en.add(code);
                Prefs.put(c, "langs", String.join(",", en));
                paint[0].run();
                h.refresh();
            });
            r.setTag(code);
            rows.add(r);
            col.addView(r, Ui.lpm(Ui.MP, Ui.px(c, 44), 0, 0, 0, Ui.px(c, 5)));
        }
        paint[0] = () -> {
            List<String> en = enabled(c);
            for (LinearLayout r : rows) r.findViewWithTag("chk").setVisibility(en.contains((String) r.getTag()) ? android.view.View.VISIBLE : android.view.View.INVISIBLE);
        };
        paint[0].run();
        TextView more = Ui.chip(h, "إعدادات اللغات والتخطيط", false, v -> h.openApp("languages"));
        more.setGravity(Gravity.CENTER);
        col.addView(more, Ui.lpm(Ui.WC, Ui.px(c, 32), 0, Ui.px(c, 4), 0, 0));
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        root.setContent(sv);
        h.showPanel(root, "لغات الكتابة");
        if (Arrays.asList(CODES).isEmpty()) h.toast("");
    }
}
