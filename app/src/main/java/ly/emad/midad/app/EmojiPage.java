package ly.emad.midad.app;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.emoji.EmojiFonts;

/** «الإيموجي»: the emoji style (iPhone/WhatsApp can't legally ship, so: system, Noto, Twemoji, OpenMoji, Fluent, Blob). Each row
 *  shows a live sample in that style; picking one that isn't on the phone downloads it with progress, then selects it. */
final class EmojiPage extends Page {
    static final String SAMPLE = "😀 😂 😍 👍 🎉 ❤️ 🔥 🇱🇾";

    private final Map<String, TextView> marks = new HashMap<>();
    private final Map<String, TextView> samples = new HashMap<>();
    private final Map<String, TextView> states = new HashMap<>();
    private final Map<String, ProgressBar> bars = new HashMap<>();
    private boolean alive = true;

    EmojiPage(MainActivity a) { super(a); }

    @Override String id() { return "emoji"; }

    @Override String title() { return "الرموز التعبيرية"; }

    @Override View build() {
        LinearLayout col = column();
        col.addView(Ui.section(c, "شكل الرموز التعبيرية"));
        col.addView(noteBox("يُمنع قانونيًا وضع رموز الآيفون وواتساب التعبيرية في تطبيق آخر، وهذه أقرب الأشكال المسموحة."));
        View[] rows = new View[EmojiFonts.STYLES.length];
        for (int i = 0; i < rows.length; i++) rows[i] = row(EmojiFonts.STYLES[i]);
        col.addView(group(rows));
        refresh();
        return scroll(col);
    }

    private View row(String style) {
        LinearLayout row = Ui.vbox(c);
        row.setPadding(Ui.dp(c, 18), Ui.dp(c, 12), Ui.dp(c, 18), Ui.dp(c, 12));
        LinearLayout head = Ui.hbox(c);
        TextView mark = Ui.text(c, "○", 18, 700, Ui.GOLD);
        head.addView(mark, Ui.lp(Ui.WRAP, Ui.WRAP));
        TextView name = Ui.text(c, "system".equals(style) ? "رموز الهاتف التعبيرية" : EmojiFonts.name(style), 15, 600, Ui.TEXT);
        LinearLayout.LayoutParams nl = Ui.lp(0, Ui.WRAP, 1);
        nl.setMarginStart(Ui.dp(c, 10));
        head.addView(name, nl);
        TextView st = Ui.text(c, "", 12, 600, Ui.MUTED);
        head.addView(st);
        row.addView(head);
        TextView sample = Ui.text(c, SAMPLE, 22, 400, Ui.TEXT);
        sample.setPadding(0, Ui.dp(c, 6), 0, 0);
        row.addView(sample);
        String lic = "system".equals(style) ? "" : EmojiFonts.license(style);
        if (!lic.isEmpty()) {
            TextView l = Ui.note(c, "الرخصة: " + lic);
            row.addView(l);
        }
        ProgressBar bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(ColorStateList.valueOf(Ui.GOLD));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        bar.setVisibility(View.GONE);
        bar.setContentDescription("تنزيل " + EmojiFonts.name(style));
        row.addView(bar, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 6, 0, 0));
        row.setBackground(Ui.ripple(null, Ui.round(0xFFFFFFFF, Ui.dp(c, 16))));
        row.setContentDescription("رموز تعبيرية " + ("system".equals(style) ? "الهاتف" : EmojiFonts.name(style)));
        row.setOnClickListener(v -> pick(style));
        marks.put(style, mark);
        samples.put(style, sample);
        states.put(style, st);
        bars.put(style, bar);
        return row;
    }

    private void refresh() {
        String cur = d.s(Prefs.EMOJI_STYLE, "system");
        for (String s : EmojiFonts.STYLES) {
            TextView m = marks.get(s);
            boolean on = s.equals(cur);
            m.setText(on ? "●" : "○");
            m.setSelected(on);
            Typeface tf = EmojiFonts.typeface(c, s);
            samples.get(s).setTypeface(tf);
            TextView st = states.get(s);
            ProgressBar bar = bars.get(s);
            if ("system".equals(s)) st.setText(on ? "المختار" : "");
            else if (!EmojiFonts.supported(s)) st.setText("يتطلب أندرويد أحدث");
            else if (EmojiFonts.downloading(s)) {
                int p = EmojiFonts.percent(s);
                st.setText(p >= 0 ? "يُنزَّل " + p + "%" : "جارٍ التنزيل…");
                bar.setVisibility(View.VISIBLE);
                bar.setIndeterminate(p < 0);
                if (p >= 0) bar.setProgress(p);
                continue;
            } else if (EmojiFonts.downloaded(c, s)) st.setText(on ? "المختار" : "موجود");
            else st.setText("يُنزَّل أول مرة (" + EmojiFonts.sizeMb(s) + " ميغابايت)");
            bar.setVisibility(View.GONE);
        }
    }

    private void pick(String style) {
        if (!"system".equals(style) && !EmojiFonts.supported(style)) {
            a.toast("هذا الشكل يتطلب أندرويد 13 أو أحدث");
            return;
        }
        if (EmojiFonts.downloaded(c, style)) {
            d.put(Prefs.EMOJI_STYLE, style);
            refresh();
            return;
        }
        a.toast("يُنزَّل " + EmojiFonts.name(style) + "…");
        EmojiFonts.download(c, style, (pc, done, e) -> {
            if (!alive) return;
            if (!done) { refresh(); return; }
            if (e != null) {
                a.toast("لم يُنزَّل: " + e);
            } else {
                d.put(Prefs.EMOJI_STYLE, style);
                a.toast("تم: " + EmojiFonts.name(style));
            }
            refresh();
        });
        refresh();
    }

    @Override void destroy() {
        alive = false;
        super.destroy();
    }
}
