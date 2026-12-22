package ly.emad.midad.tools;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Secret message: lock the field text with a password, or open a copied secret message. */
final class SecretPanel {
    private SecretPanel() { }

    static void open(Host h, String toUnlock) {
        Context c = h.ctx();
        String msg = toUnlock;
        if (msg == null) {
            String clip = Edit.clipText(c);
            String field = Edit.all(h);
            if (Secret.isSecret(field)) msg = field;
            else if (field.trim().isEmpty() && Secret.isSecret(clip)) msg = clip;
        }
        if (msg != null) { unlock(h, msg); return; }
        String text = Edit.all(h);
        if (text.trim().isEmpty()) { h.toast("اكتب رسالتك أولاً، ثم اضغط «رسالة سرية» لتقفلها بكلمة سر"); return; }
        lock(h, text);
    }

    private static Ui.PanelRoot form(Host h, String title, String hint, String action, Field[] out, Runnable onGo) {
        Context c = h.ctx(); KTheme t = h.theme();
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 10), Ui.px(c, 4), Ui.px(c, 8), 0);
        top.addView(new Ui.IconView(c, "lock", t.accent, 18), Ui.lp(Ui.px(c, 24), Ui.px(c, 24)));
        TextView tt = Ui.text(c, t, title, 14, t.text, true);
        tt.setPadding(Ui.px(c, 6), 0, 0, 0);
        top.addView(tt, Ui.lp(0, Ui.WC, 1));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 34)));
        LinearLayout fr = Ui.row(c);
        fr.setPadding(Ui.px(c, 8), 0, Ui.px(c, 8), Ui.px(c, 4));
        Field f = new Field(h, hint, false);
        f.setMasked(true);
        out[0] = f;
        fr.addView(f, Ui.lp(0, Ui.px(c, 38), 1));
        Ui.IconView eye = new Ui.IconView(c, "eye", t.toolbarIcon, 20);
        eye.setBackground(Ui.press(0, Ui.alpha(t.text, 0.12f), Ui.dp(c, 18)));
        eye.setOnClickListener(v -> { Ui.tap(v); f.setMasked(!f.masked()); eye.set(f.masked() ? "eye" : "eye_off", t.toolbarIcon); });
        fr.addView(eye, Ui.lp(Ui.px(c, 38), Ui.px(c, 38)));
        TextView go = Ui.button(h, action, true, v -> onGo.run());
        LinearLayout.LayoutParams gp = Ui.lp(Ui.WC, Ui.px(c, 38)); gp.setMarginStart(Ui.px(c, 4));
        fr.addView(go, gp);
        col.addView(fr, Ui.lp(Ui.MP, Ui.px(c, 44)));
        MiniKeys keys = new MiniKeys(h);
        keys.setTarget(f);
        keys.setListener(action, onGo::run);
        col.addView(keys, Ui.lp(Ui.MP, 0, 1));
        root.setContent(col);
        return root;
    }

    private static void lock(Host h, String text) {
        Field[] f = new Field[1];
        boolean[] busy = {false};
        Ui.PanelRoot[] root = new Ui.PanelRoot[1];
        root[0] = form(h, "كلمة سر تقفل بها رسالتك", "كلمة يعرفها من ترسل له فقط", "قفل", f, () -> {
            String pw = f[0].value();
            if (pw.length() < 3) { h.toast("كلمة السر 3 أحرف على الأقل"); return; }
            if (busy[0]) return;
            busy[0] = true;
            h.toast("جارٍ القفل…");
            Handler main = new Handler(Looper.getMainLooper());
            new Thread(() -> {
                String out;
                try { out = Secret.lock(text, pw); } catch (Exception e) { out = null; }
                String res = out;
                main.post(() -> {
                    busy[0] = false;
                    if (res == null) { h.toast("تعذّر قفل الرسالة"); return; }
                    if (!Edit.all(h).equals(text)) { h.toast("تغيّر النص في الحقل، أعد المحاولة"); return; }
                    Edit.replaceAll(h, res);
                    h.closePanel();
                    h.toast("قُفلت الرسالة. أرسلها، ومن يعرف كلمة السر يفتحها");
                });
            }).start();
        });
        h.showPanel(root[0], "رسالة سرية");
    }

    private static void unlock(Host h, String msg) {
        Field[] f = new Field[1];
        Ui.PanelRoot[] root = new Ui.PanelRoot[1];
        boolean[] busy = {false};
        root[0] = form(h, "كلمة السر لفتح الرسالة", "الكلمة التي اتفقتما عليها", "فتح", f, () -> {
            String pw = f[0].value();
            if (pw.isEmpty() || busy[0]) return;
            busy[0] = true;
            Handler main = new Handler(Looper.getMainLooper());
            new Thread(() -> {
                String out; boolean bad = false;
                try { out = Secret.unlock(msg, pw); } catch (Exception e) { out = null; bad = true; }
                String res = out; boolean broken = bad;
                main.post(() -> {
                    busy[0] = false;
                    if (broken) { h.toast("الرسالة غير مكتملة أو تالفة"); return; }
                    if (res == null) { h.toast("كلمة السر غير صحيحة"); return; }
                    showResult(h, root[0], res);
                });
            }).start();
        });
        h.showPanel(root[0], "الرسالة السرية");
    }

    private static void showResult(Host h, Ui.PanelRoot root, String text) {
        Context c = h.ctx(); KTheme t = h.theme();
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 10), Ui.px(c, 4), Ui.px(c, 8), 0);
        top.addView(new Ui.IconView(c, "unlock", t.accent, 18), Ui.lp(Ui.px(c, 24), Ui.px(c, 24)));
        TextView tt = Ui.text(c, t, "الرسالة السرية", 14, t.text, true);
        tt.setPadding(Ui.px(c, 6), 0, 0, 0);
        top.addView(tt, Ui.lp(0, Ui.WC, 1));
        top.addView(Ui.button(h, "نسخ", false, v -> { Edit.setClip(c, text, true); h.toast("نُسخت الرسالة"); }), Ui.lpm(Ui.WC, Ui.px(c, 30), 0, 0, Ui.px(c, 6), 0));
        top.addView(Ui.button(h, "إدراج", true, v -> { h.commit(text); h.closePanel(); }), Ui.lp(Ui.WC, Ui.px(c, 30)));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 42)));
        ScrollView sv = new ScrollView(c);
        TextView tv = Ui.text(c, t, text, 16, t.text, false);
        tv.setLineSpacing(Ui.dp(c, 5), 1f);
        tv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        tv.setBackground(Ui.round(Ui.card(t), Ui.dp(c, 12)));
        tv.setPadding(Ui.px(c, 14), Ui.px(c, 10), Ui.px(c, 14), Ui.px(c, 10));
        sv.addView(tv);
        sv.setPadding(Ui.px(c, 8), Ui.px(c, 4), Ui.px(c, 8), Ui.px(c, 8));
        col.addView(sv, Ui.lp(Ui.MP, 0, 1));
        root.showSheet(col);
    }
}
