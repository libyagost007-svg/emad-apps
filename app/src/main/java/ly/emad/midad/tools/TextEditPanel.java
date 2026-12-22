package ly.emad.midad.tools;

import android.view.KeyEvent;
import android.view.View;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Text editing pad: 4 rows (start/up/end/copy · ◀/select/▶/cut · select all/down/delete/paste · undo/select word/copy word/cut word/redo). */
final class TextEditPanel {
    private TextEditPanel() { }

    static void open(Host h) {
        KTheme t = h.theme();
        KeyPad pad = new KeyPad(h.ctx(), t);
        pad.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int L = KTheme.ROLE_LETTER, F = KTheme.ROLE_FN;
        pad.addRow(new KeyPad.Cell("to_start", "البداية", "to_start~", F, 1), new KeyPad.Cell("up", "", "up", L, 1).repeat(),
                new KeyPad.Cell("to_end", "النهاية", "to_start", F, 1), new KeyPad.Cell("copy", "نسخ", "copy", F, 1));
        pad.addRow(new KeyPad.Cell("right", "", "right", L, 1).repeat(), new KeyPad.Cell("select", "تحديد", "select", F, 1),
                new KeyPad.Cell("left", "", "left", L, 1).repeat(), new KeyPad.Cell("cut", "قص", "cut", F, 1));
        pad.addRow(new KeyPad.Cell("select_all", "تحديد الكل", "select_all", F, 1), new KeyPad.Cell("down", "", "down", L, 1).repeat(),
                new KeyPad.Cell("del", "", "backspace", F, 1).repeat(), new KeyPad.Cell("paste", "لصق", "paste", F, 1));
        pad.addRow(new KeyPad.Cell("undo", "تراجع", "undo", F, 1), new KeyPad.Cell("select_word", "تحديد الكلمة", "select_word", F, 1),
                new KeyPad.Cell("copy_word", "نسخ الكلمة", "copy_word", F, 1), new KeyPad.Cell("cut_word", "قص الكلمة", "cut_word", F, 1),
                new KeyPad.Cell("redo", "إعادة", "redo", F, 1));
        int p = Ui.px(h.ctx(), 4);
        pad.setPadding(p, p, p, p);
        pad.setListener(k -> {
            KeyPad.Cell sel = pad.find("select");
            boolean selecting = sel != null && sel.on;
            switch (k.id) {
                case "select": k.on = !k.on; pad.invalidate(); return;
                case "up": Edit.arrow(h, KeyEvent.KEYCODE_DPAD_UP, selecting); return;
                case "down": Edit.arrow(h, KeyEvent.KEYCODE_DPAD_DOWN, selecting); return;
                case "left": Edit.arrow(h, KeyEvent.KEYCODE_DPAD_LEFT, selecting); return;
                case "right": Edit.arrow(h, KeyEvent.KEYCODE_DPAD_RIGHT, selecting); return;
                case "to_start": Edit.toEdge(h, true, selecting); return;
                case "to_end": Edit.toEdge(h, false, selecting); return;
                case "del": {
                    String s = h.selected();
                    if (s != null && !s.isEmpty()) h.ic().commitText("", 1); else h.sendKey(KeyEvent.KEYCODE_DEL);
                    return;
                }
                case "copy": case "cut":
                    Edit.copy(h, k.id.equals("cut"));
                    if (sel != null && sel.on) { sel.on = false; pad.invalidate(); }
                    return;
                default: Edit.run(k.id, h);
            }
        });
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        root.setContent(pad);
        h.showPanel(root, "تحرير النص");
    }
}
