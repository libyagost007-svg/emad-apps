package ly.emad.midad.smart;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** AI Keyboard panel: grid of actions → result with Insert / Retry / Copy; "اكتب لي" request box. */
public class AiPanel extends FrameLayout implements TypeSink.Target {
    final Host h;
    final KTheme t;
    final Context c;
    AiActions.Action current;
    String source = "", result = "";
    final StringBuilder request = new StringBuilder();
    TextView requestBox;
    int seq;
    boolean requestFromField;

    public AiPanel(Host h, boolean write) {
        super(h.ctx());
        this.h = h;
        this.c = h.ctx();
        this.t = h.theme();
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        if (h.incognito()) show(PanelUi.message(c, t, "المساعد متوقف في وضع التخفي", "أوقف وضع التخفي لاستخدام المساعد.", null, null));
        else if (SmartBus.isPassword(h.editor())) show(PanelUi.message(c, t, "لا يعمل المساعد هنا", "لا يُستخدم المساعد في حقول كلمات المرور.", null, null));
        else if (!Ai.hasKey(c)) show(PanelUi.message(c, t, "AI Keyboard",
                "أضف مفتاحك المجاني من Google Gemini أو غيره مرة واحدة، ثم صحّح وأعد الصياغة وترجم بضغطة.", "إعداد المساعد", v -> h.openApp("ai")));
        else if (write) showWrite();
        else showGrid();
    }

    void show(View v) {
        removeAllViews();
        addView(v, new LayoutParams(-1, -1));
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); TypeSink.clear(this); }

    void showGrid() {
        TypeSink.clear(this);
        LinearLayout col = PanelUi.col(c);
        col.setPadding(PanelUi.dp(c, 8), PanelUi.dp(c, 6), PanelUi.dp(c, 8), PanelUi.dp(c, 6));
        String field = SmartBus.selectionOrField(h);
        TextView src = PanelUi.text(c, t, field.trim().isEmpty() ? "اكتب نصاً في الحقل أو حدّده، أو انسخ رسالة للرد عليها" : "النص: " + oneLine(field), 12.5f, t.hint, false);
        src.setSingleLine(true);
        src.setEllipsize(TextUtils.TruncateAt.END);
        src.setPadding(PanelUi.dp(c, 6), 0, PanelUi.dp(c, 6), PanelUi.dp(c, 4));
        col.addView(src);
        GridLayout g = new GridLayout(c);
        g.setColumnCount(4);
        List<AiActions.Action> acts = AiActions.visible(c);
        int gap = PanelUi.dp(c, 3);
        for (AiActions.Action a : acts) {
            View tile = PanelUi.tile(c, t, a.icon, a.label, v -> start(a));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.setMargins(gap, gap, gap, gap);
            g.addView(tile, lp);
        }
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        lp.width = 0;
        lp.setMargins(gap, gap, gap, gap);
        g.addView(PanelUi.tile(c, t, "settings", "إعداد المساعد", v -> h.openApp("ai")), lp);
        col.addView(PanelUi.vscroll(c, g), new LinearLayout.LayoutParams(-1, 0, 1));
        show(col);
    }

    static String oneLine(String s) {
        String o = s.replace('\n', ' ').trim();
        return o.length() > 80 ? o.substring(0, 80) + "…" : o;
    }

    void start(AiActions.Action a) {
        current = a;
        if (a.src == AiActions.REQUEST) { showWrite(); return; }
        if (a.src == AiActions.CLIP) {
            source = SmartBus.clip(c);
            if (source.trim().isEmpty()) {
                if (a.id.equals("reply")) { h.toast("انسخ الرسالة التي تريد الرد عليها أولاً"); return; }
                h.toast("انسخ نصاً أولاً");
                return;
            }
        } else {
            source = SmartBus.selectionOrField(h);
            if (source.trim().isEmpty()) {
                String clip = SmartBus.clip(c);
                if (a.id.equals("translate") && !clip.isEmpty()) source = clip;
                else { h.toast("اكتب نصاً في الحقل أو حدّده، أو انسخ رسالة للرد عليها"); return; }
            }
        }
        run();
    }

    void run() {
        final int my = ++seq;
        LinearLayout box = PanelUi.col(c);
        box.setGravity(Gravity.CENTER);
        box.addView(PanelUi.spinner(c, t), PanelUi.lp(PanelUi.dp(c, 36), PanelUi.dp(c, 36)));
        TextView l = PanelUi.text(c, t, current.src == AiActions.REQUEST ? "جارٍ الكتابة…" : current.label + "…", 14, t.hint, false);
        box.addView(l, PanelUi.margins(PanelUi.lp(-2, -2), c, 0, 10, 0, 0));
        box.addView(PanelUi.chip(c, t, "إلغاء", false, v -> { seq++; showGrid(); }), PanelUi.margins(PanelUi.lp(-2, -2), c, 0, 12, 0, 0));
        show(box);
        final String target = AiActions.translateTarget(c, source);
        final String sys = AiActions.system(c, current, target);
        final String user = source;
        final Context ac = c.getApplicationContext();
        Net.io(() -> {
            try {
                String r = Ai.complete(ac, sys, user);
                Net.ui(() -> { if (my == seq) showResult(r); });
            } catch (Ai.AiError e) {
                Net.ui(() -> { if (my == seq) showError(e.arabic(), e.kind == Ai.E_KEY || e.kind == Ai.E_NOKEY || e.kind == Ai.E_MODEL); });
            }
        });
    }

    void showError(String msg, boolean settings) {
        show(PanelUi.message(c, t, "تعذّر إكمال الطلب", msg, settings ? "إعداد المساعد" : "حاول مجدداً", v -> { if (settings) h.openApp("ai"); else run(); }));
        LinearLayout back = PanelUi.row(c);
        back.setPadding(PanelUi.dp(c, 8), PanelUi.dp(c, 6), PanelUi.dp(c, 8), 0);
        back.addView(PanelUi.iconButton(c, t, "back", false, v -> showGrid()), PanelUi.lp(PanelUi.dp(c, 36), PanelUi.dp(c, 36)));
        addView(back, new LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
    }

    void showResult(String r) {
        result = r;
        LinearLayout col = PanelUi.col(c);
        col.setPadding(PanelUi.dp(c, 10), PanelUi.dp(c, 6), PanelUi.dp(c, 10), PanelUi.dp(c, 6));
        LinearLayout head = PanelUi.row(c);
        head.addView(PanelUi.iconButton(c, t, "back", false, v -> showGrid()), PanelUi.lp(PanelUi.dp(c, 36), PanelUi.dp(c, 36)));
        TextView ht = PanelUi.text(c, t, current.label, 15, t.text, true);
        ht.setPadding(PanelUi.dp(c, 10), 0, 0, 0);
        head.addView(ht, PanelUi.lpw(1));
        col.addView(head);
        LinearLayout card = PanelUi.col(c);
        card.setBackground(PanelUi.round(c, t.key, PanelUi.a(t.accent, 0.5f), 14));
        card.setPadding(PanelUi.dp(c, 14), PanelUi.dp(c, 10), PanelUi.dp(c, 14), PanelUi.dp(c, 10));
        TextView tv = PanelUi.text(c, t, r, 15.5f, t.text, false);
        tv.setLineSpacing(0, 1.15f);
        card.addView(tv);
        col.addView(PanelUi.vscroll(c, card), PanelUi.margins(new LinearLayout.LayoutParams(-1, 0, 1), c, 0, 6, 0, 0));
        LinearLayout acts = PanelUi.row(c);
        String ins = current.src == AiActions.FIELD || requestFromField ? "استبدال" : "إدراج";
        acts.addView(PanelUi.button(c, t, ins, true, v -> insert()), PanelUi.lpw(1.5f));
        acts.addView(PanelUi.button(c, t, "إعادة", false, v -> run()), PanelUi.margins(PanelUi.lpw(1), c, 6, 0, 6, 0));
        acts.addView(PanelUi.button(c, t, "نسخ", false, v -> { SmartBus.copy(c, "AI", result, false); h.toast("نُسخ"); }), PanelUi.lpw(1));
        col.addView(acts, PanelUi.margins(PanelUi.lp(-1, -2), c, 0, 8, 0, 0));
        show(col);
    }

    void insert() {
        if (current.src == AiActions.FIELD || requestFromField) SmartBus.replaceSelectionOrField(h, result);
        else if (h.ic() != null) h.ic().commitText(result, 1);
        AiActions.keep(c, current.id, result);
        requestFromField = false;
        h.closePanel();
    }

    // ---------------------------------------------------------------- اكتب لي
    void showWrite() {
        current = AiActions.byId(c, "write");
        LinearLayout col = PanelUi.col(c);
        col.setPadding(PanelUi.dp(c, 10), PanelUi.dp(c, 6), PanelUi.dp(c, 10), PanelUi.dp(c, 6));
        LinearLayout head = PanelUi.row(c);
        head.addView(PanelUi.iconButton(c, t, "close", false, v -> { TypeSink.clear(this); showGrid(); }), PanelUi.lp(PanelUi.dp(c, 36), PanelUi.dp(c, 36)));
        IconView spark = new IconView(c, "sparkle", t.accent, PanelUi.dp(c, 20));
        head.addView(spark, PanelUi.margins(PanelUi.lp(PanelUi.dp(c, 28), PanelUi.dp(c, 28)), c, 8, 0, 4, 0));
        head.addView(PanelUi.text(c, t, "اكتب لي", 15, t.text, true), PanelUi.lpw(1));
        head.addView(PanelUi.iconButton(c, t, "upload", true, v -> send()), PanelUi.lp(PanelUi.dp(c, 40), PanelUi.dp(c, 40)));
        col.addView(head);
        requestBox = PanelUi.text(c, t, "", 15, t.text, false);
        requestBox.setHint("اكتب طلبك… مثلاً: رسالة اعتذار لمديري لأني تأخرت");
        requestBox.setHintTextColor(t.hint);
        requestBox.setGravity(Gravity.TOP | Gravity.START);
        requestBox.setPadding(PanelUi.dp(c, 14), PanelUi.dp(c, 10), PanelUi.dp(c, 14), PanelUi.dp(c, 10));
        requestBox.setBackground(PanelUi.round(c, t.key, PanelUi.a(t.accent, 0.5f), 14));
        col.addView(requestBox, PanelUi.margins(PanelUi.lp(-1, PanelUi.dp(c, 104)), c, 0, 8, 0, 0));
        TextView hint = PanelUi.text(c, t, "أو اكتب طلبك في الحقل ثم اضغط إرسال", 12, t.hint, false);
        hint.setPadding(PanelUi.dp(c, 6), PanelUi.dp(c, 6), PanelUi.dp(c, 6), 0);
        col.addView(hint);
        show(col);
        refreshRequest();
        TypeSink.set(this);
    }

    void refreshRequest() { if (requestBox != null) requestBox.setText(request.length() == 0 ? "" : request + "▏"); }

    void send() {
        String req = request.toString().trim();
        requestFromField = false;
        if (req.isEmpty()) {
            req = SmartBus.selectionOrField(h).trim();
            requestFromField = true;
        }
        if (req.isEmpty()) { h.toast("اكتب طلبك أولاً"); return; }
        TypeSink.clear(this);
        source = req;
        request.setLength(0);
        run();
    }

    @Override public void type(CharSequence s) { request.append(s); refreshRequest(); }
    @Override public void delete() { if (request.length() > 0) { request.deleteCharAt(request.length() - 1); refreshRequest(); } }
    @Override public boolean enter() { request.append('\n'); refreshRequest(); return true; }
}
