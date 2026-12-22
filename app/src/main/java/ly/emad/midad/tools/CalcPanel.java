package ly.emad.midad.tools;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Calculator: expression line with live result, 5×4 pad, Insert writes the result into the field. */
final class CalcPanel {
    private CalcPanel() { }

    static void open(Host h) {
        Context c = h.ctx();
        KTheme t = h.theme();
        StringBuilder expr = new StringBuilder();
        LinearLayout col = Ui.col(c);
        LinearLayout disp = Ui.row(c);
        disp.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        disp.setPadding(Ui.px(c, 12), 0, Ui.px(c, 8), 0);
        TextView ex = Ui.text(c, t, "", 20, t.text, false);
        ex.setTypeface(t.enFont);
        ex.setSingleLine(true);
        ex.setEllipsize(android.text.TextUtils.TruncateAt.START);
        ex.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        TextView res = Ui.text(c, t, "", 18, Ui.sub(t), false);
        res.setTypeface(t.enFont);
        res.setSingleLine(true);
        res.setPadding(Ui.px(c, 8), 0, Ui.px(c, 8), 0);
        TextView ins = Ui.button(h, "إدراج", true, v -> insert(h, expr));
        disp.addView(ex, Ui.lp(0, Ui.WC, 1));
        disp.addView(res, Ui.lp(Ui.WC, Ui.WC));
        disp.addView(ins, Ui.lp(Ui.WC, Ui.px(c, 32)));
        col.addView(disp, Ui.lp(Ui.MP, Ui.px(c, 44)));

        KeyPad pad = new KeyPad(c, t);
        pad.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        pad.sizes(14, 22, 20);
        int L = KTheme.ROLE_LETTER, F = KTheme.ROLE_FN, A = KTheme.ROLE_ACCENT;
        pad.addRow(cell("C", F), new KeyPad.Cell("del", "", "backspace", F, 1).repeat(), cell("%", F), cell("÷", F));
        pad.addRow(cell("7", L), cell("8", L), cell("9", L), cell("×", F));
        pad.addRow(cell("4", L), cell("5", L), cell("6", L), cell("−", F));
        pad.addRow(cell("1", L), cell("2", L), cell("3", L), cell("+", F));
        pad.addRow(cell("0", L), cell(".", L), cell("=", A), new KeyPad.Cell("enter", "", "enter", A, 1));
        int p = Ui.px(c, 3);
        pad.setPadding(p, 0, p, p);
        Runnable upd = () -> {
            ex.setText(expr);
            double v = Calc.eval(expr.toString());
            String r = Calc.format(v);
            res.setText(r.isEmpty() || r.equals(expr.toString()) ? "" : "= " + r);
        };
        pad.setListener(k -> {
            switch (k.id) {
                case "C": expr.setLength(0); break;
                case "del": if (expr.length() > 0) expr.setLength(expr.length() - 1); break;
                case "=": {
                    String r = Calc.format(Calc.eval(expr.toString()));
                    if (!r.isEmpty()) { expr.setLength(0); expr.append(r); }
                    break;
                }
                case "enter": insert(h, expr); return;
                default: {
                    String s = k.id;
                    boolean op = "+−×÷%".contains(s);
                    if (op && expr.length() > 0 && "+−×÷".indexOf(expr.charAt(expr.length() - 1)) >= 0 && !s.equals("%")) expr.setLength(expr.length() - 1);
                    if (op && expr.length() == 0 && !s.equals("−")) break;
                    expr.append(s);
                }
            }
            upd.run();
        });
        col.addView(pad, Ui.lp(Ui.MP, 0, 1));
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        root.setContent(col);
        h.showPanel(root, "الحاسبة");
    }

    private static KeyPad.Cell cell(String s, int role) { return new KeyPad.Cell(s, s, null, role, 1); }

    private static void insert(Host h, StringBuilder expr) {
        String r = Calc.format(Calc.eval(expr.toString()));
        if (r.isEmpty()) { if (expr.length() == 0) h.toast("اكتب عملية حسابية أولاً"); else h.toast("العملية غير مكتملة"); return; }
        h.commit(r);
    }
}
