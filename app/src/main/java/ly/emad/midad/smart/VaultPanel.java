package ly.emad.midad.smart;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** Passwords panel: unlock, then tap an item to type it straight into the field (never through the clipboard). */
public class VaultPanel extends FrameLayout implements TypeSink.Target {
    final Host h;
    final KTheme t;
    final Context c;
    int filter = -1; // -1 all, 0 accounts, 1 payment, 2 my info, 3 notes
    String expanded;
    final StringBuilder query = new StringBuilder();
    TextView searchBox;
    LinearLayout list;

    public VaultPanel(Host h) {
        super(h.ctx());
        this.h = h;
        this.c = h.ctx();
        this.t = h.theme();
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        render();
    }

    String pkg() { EditorInfo e = h.editor(); return e == null ? null : e.packageName; }

    void render() {
        removeAllViews();
        TypeSink.clear(this);
        if (!Vault.deviceSecure(c)) {
            addView(PanelUi.message(c, t, "كلمات المرور", "فعّل قفل الشاشة (رمز أو نمط أو بصمة) في جوالك لتستخدم كلمات المرور.", null, null), new LayoutParams(-1, -1));
            return;
        }
        if (!Vault.unlocked()) {
            addView(PanelUi.message(c, t, "كلمات المرور مقفلة", "افتحها بالبصمة أو رمز الجوال لتكتب حساباتك وبطاقاتك في الحقل مباشرة.", "افتح", v -> open()), new LayoutParams(-1, -1));
            return;
        }
        TypeSink.set(this);
        LinearLayout col = PanelUi.col(c);
        col.setPadding(PanelUi.dp(c, 8), PanelUi.dp(c, 6), PanelUi.dp(c, 8), PanelUi.dp(c, 4));
        LinearLayout chips = PanelUi.row(c);
        String[] names = {"الكل", "الحسابات", "الدفع", "معلوماتي", "ملاحظات"};
        for (int i = 0; i < names.length; i++) {
            final int f = i - 1;
            chips.addView(PanelUi.chip(c, t, names[i], filter == f, v -> { filter = f; render(); }), PanelUi.margins(PanelUi.lp(-2, -2), c, 3, 0, 3, 0));
        }
        LinearLayout top = PanelUi.row(c);
        top.addView(PanelUi.hscroll(c, chips), PanelUi.lpw(1));
        top.addView(PanelUi.iconButton(c, t, "plus", false, v -> h.startActivity(new Intent(c, VaultActivity.class), true)), PanelUi.lp(PanelUi.dp(c, 36), PanelUi.dp(c, 36)));
        col.addView(top);
        searchBox = PanelUi.text(c, t, "", 14, t.text, false);
        searchBox.setHint("ابحث…");
        searchBox.setHintTextColor(t.hint);
        searchBox.setSingleLine(true);
        searchBox.setPadding(PanelUi.dp(c, 14), PanelUi.dp(c, 6), PanelUi.dp(c, 14), PanelUi.dp(c, 6));
        searchBox.setBackground(PanelUi.round(c, PanelUi.a(t.key, 0.7f), 99));
        col.addView(searchBox, PanelUi.margins(PanelUi.lp(-1, -2), c, 0, 6, 0, 2));
        list = PanelUi.col(c);
        col.addView(PanelUi.vscroll(c, list), PanelUi.margins(new LinearLayout.LayoutParams(-1, 0, 1), c, 0, 4, 0, 0));
        addView(col, new LayoutParams(-1, -1));
        fill();
    }

    void open() {
        Vault.unlock(c, i -> h.startActivity(i, false), () -> Net.ui(this::render));
    }

    int[] kinds() {
        switch (filter) {
            case 0: return new int[]{Vault.ACCOUNT};
            case 1: return new int[]{Vault.CARD, Vault.IBAN};
            case 2: return new int[]{Vault.ID, Vault.ADDRESS};
            case 3: return new int[]{Vault.TEXT};
            default: return new int[]{Vault.ACCOUNT, Vault.CARD, Vault.IBAN, Vault.ID, Vault.ADDRESS, Vault.TEXT};
        }
    }

    void fill() {
        list.removeAllViews();
        searchBox.setText(query.length() == 0 ? "" : query + "▏");
        List<Vault.Item> items = Vault.matching(pkg(), null, kinds());
        String q = query.toString().trim().toLowerCase(java.util.Locale.ROOT);
        int shown = 0;
        for (Vault.Item it : items) {
            if (!q.isEmpty() && !it.title.toLowerCase(java.util.Locale.ROOT).contains(q) && !it.user.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
            list.addView(row(it), PanelUi.margins(PanelUi.lp(-1, -2), c, 0, 3, 0, 3));
            shown++;
        }
        if (shown == 0) {
            TextView e = PanelUi.text(c, t, Vault.items().isEmpty() ? "لا توجد عناصر بعد. اضغط + لإضافة حساباتك وبطاقاتك." : "لا توجد نتائج", 13.5f, t.hint, false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, PanelUi.dp(c, 24), 0, 0);
            list.addView(e, PanelUi.lp(-1, -2));
        }
    }

    View row(Vault.Item it) {
        LinearLayout box = PanelUi.col(c);
        box.setBackground(PanelUi.card(c, t));
        LinearLayout r = PanelUi.row(c);
        r.setPadding(PanelUi.dp(c, 10), PanelUi.dp(c, 8), PanelUi.dp(c, 10), PanelUi.dp(c, 8));
        IconView ic = new IconView(c, Vault.ICONS[it.kind], t.accentText, PanelUi.dp(c, 18));
        ic.setBackground(PanelUi.round(c, t.accent, 99));
        r.addView(ic, PanelUi.lp(PanelUi.dp(c, 34), PanelUi.dp(c, 34)));
        LinearLayout tx = PanelUi.col(c);
        tx.setPadding(PanelUi.dp(c, 10), 0, PanelUi.dp(c, 6), 0);
        TextView title = PanelUi.text(c, t, it.title.isEmpty() ? Vault.KINDS[it.kind] : it.title, 14.5f, t.text, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(title);
        TextView sub = PanelUi.text(c, t, it.subtitle(), 12, t.hint, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(sub);
        r.addView(tx, PanelUi.lpw(1));
        TextView more = PanelUi.text(c, t, it.id.equals(expanded) ? "▴" : "▾", 16, t.hint, false);
        more.setPadding(PanelUi.dp(c, 10), PanelUi.dp(c, 4), PanelUi.dp(c, 6), PanelUi.dp(c, 4));
        more.setOnClickListener(v -> { expanded = it.id.equals(expanded) ? null : it.id; fill(); });
        r.addView(more);
        r.setOnClickListener(v -> type(it, it.kind == Vault.ACCOUNT ? "both" : "secret"));
        box.addView(r);
        if (it.id.equals(expanded)) {
            LinearLayout opts = PanelUi.row(c);
            opts.setPadding(PanelUi.dp(c, 8), 0, PanelUi.dp(c, 8), PanelUi.dp(c, 8));
            switch (it.kind) {
                case Vault.ACCOUNT:
                    opts.addView(opt("الاسم والكلمة", it, "both"));
                    opts.addView(opt("اسم المستخدم", it, "user"));
                    opts.addView(opt("كلمة المرور", it, "secret"));
                    break;
                case Vault.CARD:
                    opts.addView(opt("الرقم", it, "secret"));
                    opts.addView(opt("الانتهاء", it, "expiry"));
                    opts.addView(opt("الاسم", it, "user"));
                    break;
                case Vault.IBAN:
                    opts.addView(opt("الرقم", it, "secret"));
                    if (!it.user.isEmpty()) opts.addView(opt("صاحب الحساب", it, "user"));
                    break;
                case Vault.ID:
                    opts.addView(opt("الرقم", it, "secret"));
                    if (!it.extra.isEmpty()) opts.addView(opt("الانتهاء", it, "expiry"));
                    break;
                default:
                    opts.addView(opt("اكتبه", it, "secret"));
            }
            box.addView(PanelUi.hscroll(c, opts));
        }
        PanelUi.press(r);
        return box;
    }

    View opt(String label, Vault.Item it, String what) {
        TextView v = PanelUi.chip(c, t, label, false, x -> type(it, what));
        v.setBackground(PanelUi.round(c, PanelUi.a(t.accent, 0.16f), 99));
        LinearLayout.LayoutParams lp = PanelUi.margins(PanelUi.lp(-2, -2), c, 3, 0, 3, 0);
        v.setLayoutParams(lp);
        return v;
    }

    void type(Vault.Item it, String what) {
        if (!Vault.unlocked()) { render(); return; }
        InputConnection ic = h.ic();
        if (ic == null) return;
        String pk = pkg();
        switch (what) {
            case "user": ic.commitText(it.user, 1); break;
            case "expiry": ic.commitText(it.extra, 1); break;
            case "both":
                if (it.user.isEmpty()) {
                    ic.commitText(it.secret, 1);
                    h.toast("أضف اسم المستخدم لهذا الحساب في كلمات المرور ليُكتب مع كلمة المرور");
                    break;
                }
                if (SmartBus.isPassword(h.editor())) { ic.commitText(it.secret, 1); break; }
                ic.commitText(it.user, 1);
                ic.performEditorAction(EditorInfo.IME_ACTION_NEXT);
                final String secret = it.secret;
                Net.uiLater(() -> { InputConnection n = h.ic(); if (n != null) n.commitText(secret, 1); }, 350);
                break;
            default:
                ic.commitText(it.kind == Vault.CARD ? it.secret.replaceAll("\\s", "") : it.secret, 1);
        }
        Vault.used(c, it, pk);
        TypeSink.clear(this);
        h.closePanel();
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); TypeSink.clear(this); }

    @Override public void type(CharSequence s) { query.append(s); fill(); }
    @Override public void delete() { if (query.length() > 0) { query.deleteCharAt(query.length() - 1); fill(); } }
    @Override public boolean enter() { return true; }
}
