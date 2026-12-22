package ly.emad.midad.tools;

import android.content.Context;
import android.view.View;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.InputConnection;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Find & replace in the selected text, or the whole field when nothing is selected. */
final class ReplacePanel {
    private ReplacePanel() { }

    private static final class Scope { int start, end; String text; boolean selection; }

    private static Scope scope(Host h, boolean preferSelection) {
        ExtractedText e = Edit.ext(h);
        Scope s = new Scope();
        if (e == null || e.text == null) { s.text = Edit.all(h); s.start = 0; s.end = s.text.length(); return s; }
        String all = e.text.toString();
        int a = Math.min(e.selectionStart, e.selectionEnd), b = Math.max(e.selectionStart, e.selectionEnd);
        if (preferSelection && b > a) { s.selection = true; s.start = e.startOffset + a; s.end = e.startOffset + b; s.text = all.substring(a, b); }
        else { s.start = e.startOffset; s.end = e.startOffset + all.length(); s.text = all; }
        return s;
    }

    static void open(Host h) {
        Context c = h.ctx(); KTheme t = h.theme();
        Scope first = scope(h, true);
        final boolean useSel = first.selection;
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        LinearLayout col = Ui.col(c);
        col.setPadding(0, Ui.px(c, 2), 0, 0);
        Field find = new Field(h, "ابحث عن", false), repl = new Field(h, "استبدل بـ", false);
        TextView info = Ui.text(c, t, "", 12.5f, Ui.sub(t), false);
        info.setSingleLine(true);
        info.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        MiniKeys keys = new MiniKeys(h);
        LinearLayout r1 = Ui.row(c);
        r1.setPadding(Ui.px(c, 8), Ui.px(c, 2), Ui.px(c, 8), Ui.px(c, 2));
        r1.addView(find, Ui.lp(0, Ui.px(c, 34), 1));
        LinearLayout.LayoutParams gap = Ui.lp(0, Ui.px(c, 34), 1); gap.setMarginStart(Ui.px(c, 6));
        r1.addView(repl, gap);
        col.addView(r1, Ui.lp(Ui.MP, Ui.px(c, 40)));
        LinearLayout r2 = Ui.row(c);
        r2.setPadding(Ui.px(c, 10), 0, Ui.px(c, 8), Ui.px(c, 2));
        r2.addView(info, Ui.lp(0, Ui.WC, 1));
        Runnable[] update = new Runnable[1];
        TextView one = Ui.button(h, "استبدال", false, v -> {
            String q = find.value();
            if (q.isEmpty()) return;
            Scope s = scope(h, useSel);
            if (useSel && !s.text.equals(first.text) && !s.selection) { h.toast("تغيّر النص المحدّد"); }
            int idx = s.text.indexOf(q, useSel ? 0 : Math.max(0, cursorIn(h, s)));
            if (idx < 0) idx = s.text.indexOf(q);
            if (idx < 0) { h.toast("لا توجد نتائج"); return; }
            InputConnection ic = h.ic();
            ic.beginBatchEdit();
            ic.finishComposingText();
            ic.setSelection(s.start + idx, s.start + idx + q.length());
            ic.commitText(repl.value(), 1);
            ic.endBatchEdit();
            if (useSel) first.text = first.text.replaceFirst(java.util.regex.Pattern.quote(q), java.util.regex.Matcher.quoteReplacement(repl.value()));
            update[0].run();
        });
        TextView all = Ui.button(h, "استبدال الكل", true, v -> {
            String q = find.value();
            if (q.isEmpty()) return;
            Scope s = useSel ? first : scope(h, false);
            if (useSel) {
                ExtractedText e = Edit.ext(h);
                String now = e != null && e.text != null && s.end - e.startOffset <= e.text.length()
                        ? e.text.toString().substring(Math.max(0, s.start - e.startOffset), s.end - e.startOffset) : null;
                if (now == null || !now.equals(s.text)) { h.toast("تغيّر النص المحدّد"); return; }
            }
            int n = count(s.text, q);
            if (n == 0) { h.toast("لا توجد نتائج"); return; }
            String out = s.text.replace(q, repl.value());
            InputConnection ic = h.ic();
            ic.beginBatchEdit();
            ic.finishComposingText();
            ic.setSelection(s.start, s.end);
            ic.commitText(out, 1);
            ic.endBatchEdit();
            h.toast("تم استبدال " + n);
            if (useSel) { first.text = out; first.end = first.start + out.length(); }
            update[0].run();
        });
        r2.addView(one, Ui.lpm(Ui.WC, Ui.px(c, 30), 0, 0, Ui.px(c, 6), 0));
        r2.addView(all, Ui.lp(Ui.WC, Ui.px(c, 30)));
        col.addView(r2, Ui.lp(Ui.MP, Ui.px(c, 36)));
        update[0] = () -> {
            String q = find.value();
            Scope s = useSel ? first : scope(h, false);
            if (q.isEmpty()) { info.setText(useSel ? "يعمل على النص المحدّد" : "يعمل على كل نص الحقل"); return; }
            int n = count(s.text, q);
            if (n == 0) { info.setText("النتائج: 0"); return; }
            int i = s.text.indexOf(q);
            String before = s.text.substring(Math.max(0, i - 12), i), after = s.text.substring(i + q.length(), Math.min(s.text.length(), i + q.length() + 12));
            String r = repl.value();
            info.setText("النتائج: " + n + "   …" + before + "«" + (r.isEmpty() ? "∅" : r) + "»" + after + "…");
        };
        find.onChange = update[0]; repl.onChange = update[0];
        find.setOnClickListener(v -> keys.setTarget(find));
        repl.setOnClickListener(v -> keys.setTarget(repl));
        keys.setTarget(find);
        keys.setListener("التالي", () -> keys.setTarget(keys.target() == find ? repl : find));
        update[0].run();
        col.addView(keys, Ui.lp(Ui.MP, 0, 1));
        root.setContent(col);
        h.showPanel(root, "بحث واستبدال");
        if (!useSel && first.text.isEmpty()) h.toast("الحقل فارغ");
        info.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
    }

    private static int cursorIn(Host h, Scope s) {
        ExtractedText e = Edit.ext(h);
        if (e == null) return 0;
        return Math.max(0, e.startOffset + e.selectionEnd - s.start);
    }

    static int count(String s, String q) {
        if (q.isEmpty()) return 0;
        int n = 0, i = 0;
        while ((i = s.indexOf(q, i)) >= 0) { n++; i += q.length(); }
        return n;
    }
}
