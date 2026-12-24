package ly.emad.midad.app;

import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.Cmd;
import ly.emad.midad.kb.Defaults;
import ly.emad.midad.kb.Design;
import ly.emad.midad.kb.KeyDef;
import ly.emad.midad.kb.Keyboard;

/** «الترتيب وتعديل الأزرار» — his words: «تعديل الأزرار نتحكم ف نقل حرف من مكان لمكان في اي صف / وتحكم ف حجم زر نضيف صفوف /
 *  نتحكم بالحروف المنبثقة ولو في اكثر من حرف نتحكم في ترتيبهم وازالة واضافة / زر خاص بتشكيل الحروف نفس ايفون / تحكم ف كل حجم زر
 *  تعريض … نصعر نكبر ونلون / اضافة خصتيص نسخ الكل ونسخ ولصق وقص وتحكم ف اضافتهم او ازلتهم / وتخصيص حرف يأدي مهم نسخ لصق قص تحديد
 *  كل / بمجرد ضغط مطول يظهر خيار تحديد كل تحديد كلمات» and «تخصيص زر تضغط تظهر لوحة أرقام بتصميم حاسبة 4 ف 3 وزر يتخصص يظهر رموز».
 *  Key height is not edited (his call decision: the default height). Every change goes into the draft's {@code design} at once
 *  (the dock shows it); nothing is saved until «حفظ». Writes editor.tsv / editor_state.tsv for the tests. */
final class KeyEditor extends Page implements EditorCanvas.Listener {
    /** ~20 premium swatches (key colour and text colour). */
    static final int[] PALETTE = {
            0xFFD4AF37, 0xFFF2D684, 0xFFB8892B, 0xFF0B1226, 0xFF1A2647, 0xFF2C4A8A, 0xFF3E7BFA, 0xFF00897B,
            0xFF1F7A5C, 0xFF4CC38A, 0xFFB3261E, 0xFFE86A6F, 0xFFD81B60, 0xFFF57C00, 0xFF6B4FBB, 0xFFB39DDB,
            0xFFFFFFFF, 0xFFE4E7EB, 0xFF9AA0A6, 0xFF3A3C41, 0xFF000000};

    private Design work;
    /** «تراجع»: every change of the order or of a key, up to 30 steps back (his words: «زر تراجع ف ترتيب حروف وتخصيصها»). */
    private EditOps.History history;
    private String page = "ar";
    private String sel;
    private ScrollView sv;
    private EditorCanvas canvas;
    private LinearLayout panel;
    private TextView warnView, selTitle, longCmdBtn;
    private final List<TextView> pageChips = new ArrayList<>();
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable out = this::writeOut;
    private boolean alive = true;

    KeyEditor(MainActivity a) { super(a); }

    @Override String id() { return "editor"; }

    @Override String title() { return "الترتيب وتعديل الأزرار"; }

    @Override View build() {
        work = Keyboard.design(d);
        history = new EditOps.History(work.toJson().toString());
        LinearLayout col = column();

        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = Ui.hbox(c);
        chips.setPadding(Ui.dp(c, 14), Ui.dp(c, 6), Ui.dp(c, 14), Ui.dp(c, 6));
        pageChips.clear();
        for (int i = 0; i < Design.PAGES.length; i++) {
            final String p = Design.PAGES[i];
            TextView chip = Ui.chip(c, Design.PAGE_NAMES[i], p.equals(page), v -> setPage(p));
            chip.setContentDescription("صفحة " + Design.PAGE_NAMES[i]);
            LinearLayout.LayoutParams cl = Ui.lp(Ui.WRAP, Ui.WRAP);
            if (i > 0) cl.setMarginStart(Ui.dp(c, 8));
            chips.addView(chip, cl);
            pageChips.add(chip);
        }
        hs.addView(chips);
        // 3.1.3 (his pick, the first direction, «كمّل عليه»): the page chips on top, the big keyboard anchored at the bottom
        // from the start, and between them a fixed area for the hint and the key's card, so nothing moves when a card opens
        LinearLayout pageBox = Ui.vbox(c);
        pageBox.addView(hs, Ui.lp(Ui.MATCH, Ui.WRAP));

        col.addView(noteBox("اضغط على زر لتظهر بطاقته فوق لوحة المفاتيح. اسحبه (أو اضغط عليه قليلًا ثم اسحب) إلى أي مكان في أي صف، "
                + "أو إلى الأسفل على «+ صف جديد» لإنشاء صف جديد. «جرّب الكتابة» بالأسفل يفتح لوحة التجربة لتكتب بتعديلاتك."));

        warnView = Ui.text(c, "", 13, 600, Ui.WARN);
        col.addView(warnView, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 18, 6, 18, 0));

        panel = Ui.vbox(c);
        col.addView(panel, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 14, 8, 14, 8));

        Ui.Flow actions = new Ui.Flow(c, Ui.dp(c, 8));
        actions.addView(Ui.secondary(c, "إضافة زر", v -> addKeySheet()));
        actions.addView(Ui.secondary(c, "إضافة صف", v -> addRow()));
        actions.addView(Ui.danger(c, "الرجوع للافتراضي", v -> a.confirm("هل تريد إعادة ترتيب لوحة المفاتيح وأزرارها كما كانت أول مرة؟",
                "استعد الافتراضي", this::resetAll)));
        col.addView(actions, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 14, 8, 14, 4));

        sv = scroll(col);
        sv.setOnScrollChangeListener((v, x, y, ox, oy) -> scheduleOut());
        pageBox.addView(sv, Ui.lp(Ui.MATCH, 0, 1));

        canvas = new EditorCanvas(c, this);
        android.view.ViewTreeObserver.OnGlobalFocusChangeListener fl = (old, now) -> onFocus(now);
        pageBox.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { v.getViewTreeObserver().addOnGlobalFocusChangeListener(fl); }
            @Override public void onViewDetachedFromWindow(View v) { v.getViewTreeObserver().removeOnGlobalFocusChangeListener(fl); }
        });
        // keys stay clear of the screen edges: a drag that starts at the edge would be taken by the phone's «back» gesture
        pageBox.addView(canvas, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 12, 4, 12, 8));
        listen(this::scheduleOut);
        canvas.show(work, page, sel, d);
        refreshWarn();
        refreshPanel();
        return pageBox;
    }

    /** «جرّب الكتابة» opened the test keyboard: it takes the big keyboard's place (one keyboard on screen); the card stays. */
    @Override void dockFolded(boolean folded) {
        dockFolded = folded;
        showCanvas();
    }

    /** The phone keyboard up for a field of the card («حرف جديد للقائمة»…): the big keyboard steps aside while it is up, the
     *  same way the test keyboard does. Kept on screen, it leaves the card no height, and Android takes the focus off the
     *  field he just tapped (his typing would go nowhere). */
    @Override void imeUp(boolean up) {
        if (imeUp == up) return;
        if (imeUp && !up) editFocused = false;   // the phone keyboard went down: the big keyboard comes back
        imeUp = up;
        showCanvas();
    }

    /** A field of the card got the focus: the big keyboard steps aside right then, before the phone keyboard asks for its
     *  room (it waited for the window insets in round 3 of the tests, and the first tap lost the focus). */
    private void onFocus(View now) {
        boolean f = now instanceof android.widget.EditText && sv != null && inside(now, sv);
        if (f == editFocused) return;
        editFocused = f;
        showCanvas();
    }

    private static boolean inside(View v, View parent) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == parent) return true;
        return false;
    }

    private boolean dockFolded = true, imeUp, editFocused;

    private void showCanvas() {
        if (canvas == null) return;
        int vis = dockFolded && !imeUp && !editFocused ? View.VISIBLE : View.GONE;
        if (canvas.getVisibility() != vis) canvas.setVisibility(vis);
        scheduleOut();
    }

    // ================================================================== changes
    /** The design changed: into the draft (the dock reloads), the canvas draws it again. */
    private void commit() {
        String j = work.toJson().toString();
        history.changed(j);
        d.put(Prefs.DESIGN, j);
        a.refreshBar();
        canvas.show(work, page, sel, d);
        refreshWarn();
        scheduleOut();
    }

    private void setPage(String p) {
        page = p;
        for (int i = 0; i < pageChips.size(); i++) Ui.setChip(pageChips.get(i), Design.PAGES[i].equals(p));
        if (sel != null && !p.equals(EditOps.pageOf(work, sel))) sel = null;
        canvas.show(work, page, sel, d);
        refreshPanel();
        scheduleOut();
    }

    @Override public void onSelect(String id) {
        if (id == null || !id.equals(sel)) longView = null;
        sel = id;
        canvas.select(id);
        refreshPanel();
        scheduleOut();
    }

    @Override public void onDrop(String id, int row, int index) {
        if (!EditOps.moveKey(work, id, page, row, index)) { onSelect(id); return; }
        sel = id;
        commit();
        refreshPanel();
    }

    @Override public void onDropNewRow(String id) {
        if (!EditOps.moveToNewRow(work, id, page)) { onSelect(id); return; }
        sel = id;
        commit();
        refreshPanel();
        a.toast("أُنشئ صف جديد");
    }

    @Override public void onGeometry() { scheduleOut(); }

    private void addRow() {
        Object[] at = sel == null ? null : work.locate(sel);
        int r = at != null && page.equals(at[0]) ? (Integer) at[1] : work.rows(page).size() - 1;
        EditOps.addRowBelow(work, page, r);
        commit();
        a.toast("صف جديد فارغ: اسحب إليه أي زر");
    }

    private void resetAll() {
        work = Defaults.design();
        sel = null;
        history.changed(work.toJson().toString());
        d.put(Prefs.DESIGN, "");
        canvas.show(work, page, null, d);
        refreshWarn();
        refreshPanel();
        scheduleOut();
        a.toast("عاد الترتيب الافتراضي (لا يُحفظ إلا بـ«حفظ»)");
    }

    private void addKeySheet() {
        LinearLayout body = Ui.vbox(c);
        body.addView(Ui.note(c, sel != null ? "يُضاف بعد الزر المختار." : "يُضاف في آخر صف من هذه الصفحة."));
        LinearLayout r = Ui.hbox(c);
        EditText f = Ui.field(c, "حرف أو نص", "نص الزر الجديد");
        f.setSingleLine(true);
        r.addView(f, Ui.lp(0, Ui.WRAP, 1));
        LinearLayout.LayoutParams bl = Ui.lp(Ui.WRAP, Ui.WRAP);
        bl.setMarginStart(Ui.dp(c, 8));
        r.addView(Ui.primary(c, "أضف الحرف", v -> {
            String t = f.getText().toString();
            if (t.trim().isEmpty()) { a.toast("اكتب الحرف أو النص"); return; }
            a.hideKeyboard();
            a.closeSheet();
            addKey(EditOps.textKey(t.trim()));
        }), bl);
        body.addView(r, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 8, 0, 8));
        body.addView(Ui.text(c, "أو زر ينفّذ أمر:", 14, 600, Ui.TEXT2));
        Ui.Flow flow = new Ui.Flow(c, Ui.dp(c, 8));
        for (String[] e : Cmd.EDITABLE) {
            TextView ch = Ui.chip(c, e[1], false, v -> { a.closeSheet(); addKey(EditOps.cmdKey(e[0])); });
            ch.setContentDescription("أضف " + e[1]);
            flow.addView(ch);
        }
        body.addView(flow, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 8, 0, 0));
        a.custom("إضافة زر", null, body);
    }

    private void addKey(KeyDef k) {
        String after = sel != null && page.equals(EditOps.pageOf(work, sel)) ? sel : null;
        KeyDef n = EditOps.addKeyAfter(work, after, page, k);
        sel = n.id;
        commit();
        refreshPanel();
        a.toast("أُضيف الزر «" + EditorCanvas.name(n) + "»");
    }

    // ================================================================== panel
    private void refreshWarn() {
        List<String> w = EditOps.warnings(work);
        String s = w.isEmpty() ? "" : "تنبيه: " + String.join("، ", w) + ".";
        warnView.setText(s);
        warnView.setContentDescription(s);
        warnView.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private String pendingPop = "", pendingFor;

    private void refreshPanel() {
        if (sel == null || !sel.equals(pendingFor)) { pendingPop = ""; pendingFor = sel; }
        if (panel == null) return;
        panel.removeAllViews();
        selTitle = longCmdBtn = null;
        KeyDef k = sel == null ? null : work.find(sel);
        if (k == null) {
            sel = null;
            TextView n = Ui.note(c, "لا يوجد زر مختار. اضغط على أي زر بالأعلى لتظهر بطاقته: الضغطة العادية والضغطة المطوّلة والشكل.");
            n.setPadding(Ui.dp(c, 6), Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 4));
            panel.addView(n);
            return;
        }
        // «بطاقة الزر» (his pick, Dec 23): what the key does on top, its three slots under it, the actions low
        LinearLayout card = Ui.cardBox(c);
        selTitle = Ui.text(c, "", 17, 700, Ui.GOLD2);
        card.addView(selTitle);
        updateTitle(k);
        TextView sum = Ui.text(c, EditOps.summary(k), 13.5f, 600, Ui.TEXT2);
        sum.setContentDescription("ملخص الزر " + EditOps.summary(k));
        sum.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 4));
        card.addView(sum);

        // 3.1.3 (his pick «كمّل عليه», the first direction): the card has three tabs, الحرف / المطوّل / الشكل
        final int i0 = card.getChildCount();
        // 1) the normal press: locked on the letter
        card.addView(label("الضغطة العادية"));
        if (!k.isCmd()) {
            card.addView(Ui.note(c, "يكتب «" + k.out + "». الحرف مقفل هنا، ولا يتغير إلا بـ«بدّل الحرف»."));
            TextView swap = Ui.secondary(c, "بدّل الحرف", v -> swapLetter(k));
            swap.setContentDescription("بدّل الحرف");
            card.addView(swap, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 6, 0, 2));
        } else {
            card.addView(Ui.note(c, "الزر ينفّذ «" + Cmd.name(k.cmd) + "» عند الضغط عليه."));
            TextView tap = Ui.secondary(c, "أمر الضغط: " + Cmd.name(k.cmd), v -> chooseTap(k));
            tap.setContentDescription("أمر الضغط");
            card.addView(tap, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 6, 0, 2));
            card.addView(label("اسم الزر (الذي يظهر عليه)"));
            EditText text = Ui.field(c, "فارغ = " + EditorCanvas.name(withoutLabel(k)), "نص الزر");
            text.setSingleLine(true);
            text.setText(k.label == null ? "" : k.label);
            text.addTextChangedListener(watcher(st -> {
                EditOps.setText(k, st);
                updateTitle(k);
                commit();
            }));
            card.addView(text, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 4, 0, 4));
        }

        // 2) the long press: nothing / a list of symbols / a command
        final int i1 = card.getChildCount();
        card.addView(label("الضغطة المطوّلة"));
        // what the long press shows, in full and in order (his words: «لما نختار زر نبيه يظهرلي شن حروف اللي فيه لما نضغط مطوّل»)
        String shows = EditOps.longShows(k);
        TextView sh = Ui.text(c, shows, 18, 700, Ui.TEXT);
        sh.setContentDescription("بالضغط المطوّل " + shows.replace("  ", " "));
        sh.setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8));
        sh.setBackground(Ui.round(Ui.ga(0x14), Ui.dp(c, 12)));
        card.addView(sh, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 2, 0, 6));
        String extra = longNote(k);
        if (extra != null) card.addView(Ui.text(c, extra, 12.5f, 600, Ui.WARN));
        String mode = longMode(k);
        Ui.Flow seg = new Ui.Flow(c, Ui.dp(c, 8));
        String[][] modes = {{"none", "بدون"}, {"list", "قائمة رموز"}, {"cmd", "أمر"}};
        for (String[] m : modes) {
            TextView ch = Ui.chip(c, m[1], m[0].equals(mode), v -> setLongMode(k, m[0]));
            ch.setContentDescription("مطوّل " + m[1]);
            seg.addView(ch);
        }
        card.addView(seg, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 6, 0, 4));
        if ("cmd".equals(mode) || "cmd".equals(longView)) {
            longCmdBtn = Ui.secondary(c, "", v -> chooseLong(k));
            longCmdBtn.setContentDescription("أمر الضغط المطوّل");
            updateLongBtn(k);
            card.addView(longCmdBtn, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 6, 0, 4));
            Ui.Flow cmds = new Ui.Flow(c, Ui.dp(c, 8));
            for (String[] e : Cmd.EDITABLE) {
                if (!quickLong(e[0])) continue;
                TextView ch = Ui.chip(c, e[1], e[0].equals(k.longCmd), v -> askLong(k, e[0]));
                ch.setContentDescription("أمر مطوّل " + e[1]);
                cmds.addView(ch);
            }
            card.addView(cmds, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 4, 0, 4));
        }
        if ("list".equals(mode) || "list".equals(longView)) addListEditor(card, k);

        // 3) the look
        final int i2 = card.getChildCount();
        card.addView(label("الشكل"));
        card.addView(stepper("العرض", EditOps.fmt(k.w) + " وحدة", "العرض أصغر", "العرض أكبر", dir -> {
            float n = EditOps.widthStep(k.w, dir);
            if (n == k.w) { a.toast(dir > 0 ? "الحد الأقصى " + EditOps.fmt(EditOps.W_MAX) + " وحدات" : "الحد الأدنى " + EditOps.fmt(EditOps.W_MIN)); return; }
            k.w = n;
            commit();
            refreshPanel();
        }));
        card.addView(stepper("حجم الخط", Math.round(k.ts * 100) + "%", "الخط أصغر", "الخط أكبر", dir -> {
            float n = EditOps.textStep(k.ts, dir);
            if (n == k.ts) { a.toast(dir > 0 ? "أكبر خط 200%" : "أصغر خط 60%"); return; }
            k.ts = n;
            commit();
            refreshPanel();
        }));
        card.addView(label("لون الزر"));
        card.addView(palette(k.bg, "لون الزر", "اللون الافتراضي للزر", col -> { k.bg = col; commit(); refreshPanel(); }));
        card.addView(label("لون الحرف"));
        card.addView(palette(k.fg, "لون الحرف", "اللون الافتراضي للحرف", col -> { k.fg = col; commit(); refreshPanel(); }));
        card.addView(label("انقل إلى صفحة"));
        Ui.Flow pages = new Ui.Flow(c, Ui.dp(c, 8));
        for (int i = 0; i < Design.PAGES.length; i++) {
            final String p = Design.PAGES[i];
            if (p.equals(page)) continue;
            TextView ch = Ui.chip(c, Design.PAGE_NAMES[i], false, v -> moveToPage(k, p));
            ch.setContentDescription("انقل إلى صفحة " + Design.PAGE_NAMES[i]);
            pages.addView(ch);
        }
        card.addView(pages, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 6, 0, 4));

        final int i3 = card.getChildCount();
        cardTabs(card, i0, i1, i2, i3);
        // actions, low (one-handed): this key back to its original, delete (undo is in the top bar, his words «زر التراجع نبيه فوق»)
        Ui.Flow act = new Ui.Flow(c, Ui.dp(c, 8));
        TextView rk = Ui.secondary(c, "أعد الزر إلى أصله", v -> resetKey(k));
        rk.setContentDescription("أعد الزر إلى أصله");
        act.addView(rk);
        act.addView(Ui.danger(c, "حذف الزر", v -> {
            String msg = EditOps.delete(work, k.id);
            if (msg != null) { a.toast(msg); return; }
            sel = null;
            commit();
            refreshPanel();
            a.toast("حُذف الزر («تراجع» يعيده)");
        }));
        card.addView(act, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 14, 0, 2));

        panel.addView(card);
    }

    /** The card's tab: 0 الحرف, 1 المطوّل, 2 الشكل; -1 all three (the test run's «الكل» chip, so its checks reach every
     *  control). Kept while he moves from key to key. */
    private static int cardTab = Integer.MIN_VALUE;

    private void cardTabs(LinearLayout card, int i0, int i1, int i2, int i3) {
        boolean test = ly.emad.midad.core.TestMode.on(c);
        if (cardTab == Integer.MIN_VALUE) cardTab = test ? -1 : 0;
        String[] names = test ? new String[]{"الحرف", "المطوّل", "الشكل", "الكل"} : new String[]{"الحرف", "المطوّل", "الشكل"};
        LinearLayout seg = Ui.hbox(c);
        seg.setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dp(c, 12));
        g.setColor(0x33000000);
        seg.setBackground(g);
        for (int t = 0; t < names.length; t++) {
            final int id = t == 3 ? -1 : t;
            boolean on = cardTab == id;
            TextView tv = Ui.text(c, names[t], 14, 700, on ? 0xFFFFFFFF : Ui.TEXT2);
            tv.setGravity(android.view.Gravity.CENTER);
            tv.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
            if (on) {
                android.graphics.drawable.GradientDrawable b = new android.graphics.drawable.GradientDrawable();
                b.setCornerRadius(Ui.dp(c, 9));
                b.setColor(Ui.GOLD);
                tv.setBackground(b);
            }
            tv.setContentDescription("تبويب " + names[t] + (on ? "، مختار" : ""));
            tv.setOnClickListener(v -> { if (cardTab != id) { cardTab = id; refreshPanel(); scheduleOut(); } });
            seg.addView(tv, Ui.lp(0, Ui.WRAP, 1));
        }
        int[][] ranges = {{i0, i1}, {i1, i2}, {i2, i3}};
        for (int t = 0; t < 3; t++)
            for (int i = ranges[t][0]; i < ranges[t][1]; i++)
                card.getChildAt(i).setVisibility(cardTab == -1 || cardTab == t ? View.VISIBLE : View.GONE);
        card.addView(seg, i0, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 4, 0, 8));
    }

    /** What the long-press slot shows open: the list or the command picker (null = what the key has). */
    private String longView;

    private static String longMode(KeyDef k) {
        if (k.longCmd != null && !k.longCmd.isEmpty()) return "cmd";
        if ((k.hint != null && !k.hint.isEmpty()) || !k.pops.isEmpty()) return "list";
        return "none";
    }

    /** Commands offered as one-tap chips on the long press (the rest are in «أمر الضغط المطوّل»). */
    private static boolean quickLong(String cmd) {
        return Cmd.SELECT_ALL.equals(cmd) || Cmd.COPY.equals(cmd) || Cmd.PASTE.equals(cmd) || Cmd.CUT.equals(cmd)
                || Cmd.SELECT_WORD.equals(cmd) || Cmd.TEXT_MENU.equals(cmd);
    }

    private void setLongMode(KeyDef k, String m) {
        String now = longMode(k);
        if (m.equals(now) && m.equals(longView == null ? now : longView)) return;
        switch (m) {
            case "none":
                if ("none".equals(now)) { longView = null; refreshPanel(); return; }
                k.longCmd = null; k.pops.clear(); k.hint = null;
                longView = null;
                commit();
                refreshPanel();
                a.toast("لا شيء في الضغطة المطوّلة («تراجع» يعيدها)");
                return;
            case "list":
                if ("cmd".equals(now)) { k.longCmd = null; commit(); a.toast("حُذف أمر الضغط المطوّل («تراجع» يعيده)"); }
                longView = "list";
                refreshPanel();
                return;
            default:
                longView = "cmd";
                refreshPanel();
        }
    }

    /** A command on the long press: where there are symbols, it asks first (they go; undo brings them back). */
    private void askLong(KeyDef k, String cmd) {
        if (cmd.equals(k.longCmd)) return;
        boolean hadList = !k.pops.isEmpty() || k.hint != null;
        if (hadList) {
            a.confirm("الأمر «" + Cmd.name(cmd) + "» يحذف رموز الضغط المطوّل التي على الزر. هل تريد المتابعة؟ («تراجع» يعيدها)",
                    "متابعة", () -> setLong(k, cmd));
            return;
        }
        setLong(k, cmd);
    }

    /** «بدّل الحرف»: the only way the letter of a key changes; it says what will change before it does. */
    private void swapLetter(KeyDef k) {
        LinearLayout body = Ui.vbox(c);
        body.addView(Ui.note(c, "«" + k.out + "» يُستبدل بالحرف الذي تكتبه هنا، وتبقى الضغطة المطوّلة كما هي."));
        EditText f = Ui.field(c, "الحرف الجديد", "نص الزر");
        f.setSingleLine(true);
        body.addView(f, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 8, 0, 8));
        body.addView(Ui.primary(c, "بدّل", v -> {
            String t = f.getText().toString().trim();
            if (t.isEmpty()) { a.toast("اكتب الحرف"); return; }
            a.hideKeyboard();
            a.closeSheet();
            EditOps.setText(k, t);
            commit();
            refreshPanel();
            a.toast("«" + t + "» على الزر («تراجع» يعيد ما قبله)");
        }));
        a.custom("بدّل الحرف", null, body);
    }

    private void resetKey(KeyDef k) {
        if (!EditOps.hasOriginal(k.id)) { a.toast("هذا الزر أضفته أنت، وليس له أصل يعود إليه"); return; }
        EditOps.resetKey(k);
        longView = null;
        commit();
        refreshPanel();
        a.toast("عاد الزر كما كان أول مرة (هذا الزر فقط)");
    }

    @Override boolean hasUndo() { return true; }
    @Override boolean canUndo() { return history != null && history.canUndo(); }
    @Override boolean canRedo() { return history != null && history.canRedo(); }
    @Override void undoStep() { undo(); }
    @Override void redoStep() {
        String j = history == null ? null : history.redo();
        if (j == null) { a.toast("لا يوجد ما تعيده"); return; }
        show(j);
        a.toast("أُعيدت الخطوة");
    }

    private void show(String j) {
        work = Design.load(j);
        if (sel != null && work.find(sel) == null) sel = null;
        if (sel != null && !page.equals(EditOps.pageOf(work, sel))) sel = null;
        longView = null;
        d.put(Prefs.DESIGN, j);
        canvas.show(work, page, sel, d);
        refreshWarn();
        refreshPanel();
        scheduleOut();
        a.refreshBar();
    }

    private void undo() {
        String j = history.undo();
        if (j == null) { a.toast("لا يوجد ما تتراجع إليه"); return; }
        work = Design.load(j);
        if (sel != null && work.find(sel) == null) sel = null;
        if (sel != null && !page.equals(EditOps.pageOf(work, sel))) sel = null;
        longView = null;
        d.put(Prefs.DESIGN, j);
        canvas.show(work, page, sel, d);
        refreshWarn();
        refreshPanel();
        scheduleOut();
        a.refreshBar();
        a.toast("تم التراجع خطوة");
    }

    private LongRow longRow;
    private List<String> longItems;
    private int longSel = -1;
    private String longFor;

    private void addListEditor(LinearLayout card, KeyDef k) {
        if (!String.valueOf(k.id).equals(longFor)) { longSel = -1; longFor = String.valueOf(k.id); }
        card.addView(label("الرمز الذي فوق الحرف"));
        EditText hint = Ui.field(c, "مثلًا ! أو @ (فارغ = بدون)", "الرمز في الزاوية");
        hint.setSingleLine(true);
        hint.setText(k.hint == null ? "" : k.hint);
        hint.addTextChangedListener(watcher(st -> {
            boolean hadCmd = k.longCmd != null;
            EditOps.setHint(k, st);
            if (hadCmd && k.longCmd == null) a.toast("حُذف أمر الضغط المطوّل (الرمز جزء من القائمة)");
            commit();
        }));
        card.addView(hint, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 4, 0, 4));
        // his words: «او تخصيص ظهورها بالحرف»
        Ui.Flow show = new Ui.Flow(c, Ui.dp(c, 8));
        String[][] hs = {{"0", "مثل الإعدادات"}, {"1", "يظهر دائمًا"}, {"2", "مخفي"}};
        for (String[] h2 : hs) {
            int v = Integer.parseInt(h2[0]);
            TextView ch = Ui.chip(c, h2[1], k.hintShow == v, x -> { k.hintShow = v; commit(); refreshPanel(); });
            ch.setContentDescription("الرمز " + h2[1]);
            show.addView(ch);
        }
        card.addView(show, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 4, 0, 4));
        card.addView(Ui.note(c, "يبقى المخفي أول خيار في قائمة الضغط المطوّل."));

        List<String> items = EditOps.longList(k);
        card.addView(label("القائمة بالضغط المطوّل" + (items.isEmpty() ? " (فارغة)" : "")));
        if (!items.isEmpty()) {
            // like the popup itself: left to right, the first in blue; hold a letter and slide it to move it
            if (longSel >= items.size()) longSel = -1;
            boolean hiddenFirst = k.hint != null && !k.hint.isEmpty() && (k.hintShow == KeyDef.HINT_NEVER
                    || (k.hintShow != KeyDef.HINT_ALWAYS && !d.b(Prefs.SYMBOL_HINTS, true)));
            longRow = new LongRow(c);
            longItems = items;
            longRow.set(items, hiddenFirst, longSel, new LongRow.Listener() {
                @Override public void picked(int i) { longSel = longSel == i ? -1 : i; refreshPanel(); }
                @Override public void moved(int from, int to) {
                    if (EditOps.moveLong(k, from, to)) { longSel = to; commit(); refreshPanel(); }
                }
            });
            card.addView(longRow, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 4, 0, 2));
            card.addView(Ui.note(c, "الأول من اليسار هو الذي يكون تحت إصبعك. اضغط مطوّلًا على حرف واسحبه يمينًا أو يسارًا."));
            if (longSel >= 0) {
                final int i = longSel;
                String p = items.get(i);
                LinearLayout acts = Ui.hbox(c);
                TextView fw = Ui.secondary(c, "← للأمام", v -> { if (EditOps.moveLong(k, i, i - 1)) { longSel = i - 1; commit(); refreshPanel(); } });
                fw.setContentDescription("قدّم " + p);
                fw.setEnabled(i > 0);
                fw.setAlpha(i > 0 ? 1f : 0.4f);
                TextView bk = Ui.secondary(c, "للخلف →", v -> { if (EditOps.moveLong(k, i, i + 1)) { longSel = i + 1; commit(); refreshPanel(); } });
                bk.setContentDescription("أخّر " + p);
                bk.setEnabled(i < items.size() - 1);
                bk.setAlpha(i < items.size() - 1 ? 1f : 0.4f);
                TextView del = Ui.danger(c, "احذف «" + p + "»", v -> { if (EditOps.removeLong(k, i)) { longSel = -1; commit(); refreshPanel(); } });
                del.setContentDescription("احذف " + p);
                acts.addView(fw, Ui.lp(0, Ui.WRAP, 1));
                acts.addView(bk, Ui.lpm(0, Ui.WRAP, c, 6, 0, 6, 0));
                ((LinearLayout.LayoutParams) bk.getLayoutParams()).weight = 1;
                acts.addView(del, Ui.lp(0, Ui.WRAP, 1));
                card.addView(acts, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 6, 0, 0));
            }
        } else { longRow = null; longItems = null; }
        LinearLayout add = Ui.hbox(c);
        EditText nf = Ui.field(c, "حرف جديد", "حرف جديد للقائمة");
        nf.setSingleLine(true);
        // the panel is rebuilt when the layout moves (the phone keyboard opening/closing hides or shows the dock):
        // keep what he typed so «أضف للقائمة» still sees it
        if (!pendingPop.isEmpty()) { nf.setText(pendingPop); nf.setSelection(pendingPop.length()); }
        nf.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a1, int b1, int c1) { }
            @Override public void onTextChanged(CharSequence t, int a1, int b1, int c1) { }
            @Override public void afterTextChanged(android.text.Editable e) { pendingPop = e.toString(); }
        });
        add.addView(nf, Ui.lp(0, Ui.WRAP, 1));
        LinearLayout.LayoutParams al = Ui.lp(Ui.WRAP, Ui.WRAP);
        al.setMarginStart(Ui.dp(c, 8));
        add.addView(Ui.secondary(c, "أضف إلى القائمة", v -> {
            String st = nf.getText().toString().trim();
            if (st.isEmpty()) { a.toast("اكتب الحرف"); return; }
            boolean hadCmd = k.longCmd != null;
            if (!EditOps.addPop(k, st)) { a.toast("«" + st + "» موجود في القائمة"); return; }
            pendingPop = "";
            longSel = EditOps.longList(k).size() - 1;
            if (hadCmd) a.toast("حُذف أمر الضغط المطوّل");
            a.hideKeyboard();
            commit();
            refreshPanel();
        }), al);
        card.addView(add, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 8, 0, 4));
    }

    private LinearLayout.LayoutParams gapStart() {
        LinearLayout.LayoutParams l = Ui.lp(Ui.WRAP, Ui.WRAP);
        l.setMarginStart(Ui.dp(c, 6));
        return l;
    }

    private static KeyDef withoutLabel(KeyDef k) {
        KeyDef x = k.copy();
        x.label = null;
        return x;
    }

    /** Built-in long presses a list or a command replaces (said, not blocked). */
    private static String longNote(KeyDef k) {
        if (Cmd.SPACE.equals(k.cmd)) return "تنبيه: الضغط المطوّل على المسافة يفتح العدسة، وإذا وضعت قائمة أو أمرًا لا تعمل العدسة.";
        if (Cmd.DELETE.equals(k.cmd)) return "تنبيه: الضغط المطوّل على الحذف يحذف باستمرار، وإذا وضعت قائمة أو أمرًا يتوقف ذلك.";
        if (Cmd.TASHKEEL.equals(k.cmd)) return "تظهر الحركات كلها (ّ َ ُ ِ ْ ً ٌ ٍ) تلقائيًا بالضغط المطوّل، وما تضيفه يأتي بعدها.";
        if (Cmd.TATWEEL.equals(k.cmd)) return "زر المد يمدّ ما دمت ضاغطًا عليه، وإذا وضعت قائمة أو أمرًا يتوقف المد.";
        return null;
    }

    private void updateTitle(KeyDef k) {
        if (selTitle == null) return;
        String n = EditorCanvas.name(k);
        selTitle.setText("زر «" + n + "»");
        selTitle.setContentDescription("الزر المختار " + n);
    }

    private void updateLongBtn(KeyDef k) {
        if (longCmdBtn == null) return;
        longCmdBtn.setText("أمر الضغط المطوّل: " + (k.longCmd == null ? "بدون (القائمة)" : Cmd.name(k.longCmd)));
    }

    private TextView label(String s) {
        TextView t = Ui.text(c, s, 13.5f, 700, Ui.TEXT2);
        t.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 2));
        return t;
    }

    interface Dir { void on(int dir); }

    private View stepper(String title, String value, String lessDesc, String moreDesc, Dir on) {
        LinearLayout r = Ui.hbox(c);
        r.setPadding(0, Ui.dp(c, 10), 0, 0);
        r.addView(Ui.text(c, title, 14.5f, 600, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
        r.addView(Ui.small(c, "−", lessDesc, v -> on.on(-1)));
        TextView val = Ui.text(c, value, 14, 700, Ui.GOLD2);
        val.setGravity(Gravity.CENTER);
        val.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        val.setMinWidth(Ui.dp(c, 76));
        val.setContentDescription(title + " " + value);
        r.addView(val);
        r.addView(Ui.small(c, "+", moreDesc, v -> on.on(1)));
        return r;
    }

    private View palette(int current, String what, String defDesc, Ui.OnInt pick) {
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = Ui.hbox(c);
        row.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 4));
        TextView def = Ui.chip(c, "الافتراضي", current == 0, v -> pick.on(0));
        def.setContentDescription(defDesc);
        row.addView(def);
        for (int col : PALETTE) {
            View sw = new View(c);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(col);
            boolean on = (current | 0xFF000000) == col && current != 0;
            g.setStroke(on ? Ui.dp(c, 3) : Math.max(1, Ui.dp(c, 1)), on ? Ui.GOLD2 : 0x55FFFFFF);
            sw.setBackground(g);
            sw.setSelected(on);
            sw.setContentDescription(what + " " + hex(col));
            sw.setOnClickListener(v -> pick.on(col));
            LinearLayout.LayoutParams l = Ui.lp(Ui.dp(c, 34), Ui.dp(c, 34));
            l.setMarginStart(Ui.dp(c, 8));
            row.addView(sw, l);
        }
        hs.addView(row);
        return hs;
    }

    static String hex(int col) { return String.format(Locale.ROOT, "#%06X", col & 0xFFFFFF); }

    /** A command key's tap: another command, or «بدون» = back to the letter it had. A letter key's tap is locked on its letter
     *  (his pick «بطاقة الزر»); a whole command key comes from «إضافة زر». */
    private void chooseTap(KeyDef k) {
        List<String> vals = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        vals.add(null);
        labels.add("بدون (يكتب نصه)");
        for (String[] e : Cmd.EDITABLE) { vals.add(e[0]); labels.add(e[1]); }
        vals.add(Cmd.NEXT);
        labels.add("التالي (صفحة الرموز التالية)");
        vals.add(Cmd.PREV);
        labels.add("السابق (صفحة الرموز السابقة)");
        a.choose("أمر الضغط", "عند الضغط على الزر ينفّذ هذا الأمر، و«بدون» يعيده لكتابة حرفه.", labels.toArray(new String[0]),
                i -> applyTap(k, vals.get(i)));
    }

    private void applyTap(KeyDef k, String v) {
        String msg = EditOps.setTapCmd(work, k, v);
        if (msg != null) { a.toast(msg); return; }
        commit();
        refreshPanel();
    }

    private void setLong(KeyDef k, String v) {
        boolean hadList = !k.pops.isEmpty() || k.hint != null;
        EditOps.setLongCmd(k, v);
        if (v != null && hadList) a.toast("حُذفت قائمة الضغط المطوّل");
        commit();
        refreshPanel();
    }

    private void chooseLong(KeyDef k) {
        List<String> vals = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        vals.add(null);
        labels.add("بدون (القائمة)");
        for (String[] e : Cmd.EDITABLE) { vals.add(e[0]); labels.add(e[1]); }
        a.choose("أمر الضغط المطوّل", "يبقى الحرف على الزر ويُكتب بالضغط العادي. اختيار أمر يحذف القائمة والرمز الذي في الزاوية.",
                labels.toArray(new String[0]), i -> { String v = vals.get(i); if (v == null) setLong(k, null); else askLong(k, v); });
    }

    private void moveToPage(KeyDef k, String p) {
        String b = EditOps.blockLeave(work, k.id);
        if (b != null) { a.toast(b); return; }
        if (!EditOps.moveToPage(work, k.id, p)) return;
        d.put(Prefs.DESIGN, work.toJson().toString());
        a.toast("انتقل إلى «" + EditOps.pageName(p) + "»");
        setPage(p);
        sel = k.id;
        canvas.select(sel);
        refreshWarn();
        refreshPanel();
    }

    private interface OnText { void on(String s); }

    private TextWatcher watcher(OnText on) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int co, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int be, int co) { }
            @Override public void afterTextChanged(Editable s) { if (alive) on.on(s.toString()); }
        };
    }

    // ================================================================== test files
    private void scheduleOut() {
        if (!ly.emad.midad.core.TestMode.on(a)) return;
        h.removeCallbacks(out);
        h.postDelayed(out, 80);
    }

    private void writeOut() {
        if (!alive || canvas == null || !canvas.isAttachedToWindow()) return;
        StringBuilder e = new StringBuilder();
        canvas.testLines(e);
        StringBuilder s = new StringBuilder();
        s.append("page ").append(page).append('\n');
        s.append("selected ").append(sel == null ? "-" : sel).append('\n');
        s.append("dirty ").append(d.dirty() ? 1 : 0).append('\n');
        s.append("keys ").append(EditOps.keyCount(work, page)).append('\n');
        s.append("rows ").append(work.rows(page).size()).append('\n');
        s.append("drag ").append(canvas.dragging() ? 1 : 0).append('\n');
        for (String w : EditOps.warnings(work)) s.append("warn ").append(w).append('\n');
        if (longRow != null && longRow.isAttachedToWindow() && longItems != null) longRow.testLines(s, longItems);
        s.append("long_sel ").append(longSel).append('\n');
        // canvas: the big keyboard is the one on this page (the test keyboard folded); it steps aside while the phone
        // keyboard is up (canvas_shown 0 then)
        s.append("canvas ").append(dockFolded ? 1 : 0).append('\n');
        s.append("scroll_y ").append(sv == null ? 0 : sv.getScrollY()).append('\n');
        s.append("canvas_shown ").append(canvas != null && canvas.getVisibility() == View.VISIBLE ? 1 : 0).append('\n');
        EditorOut.write(c, e.toString(), s.toString());
    }

    @Override void destroy() {
        alive = false;
        h.removeCallbacksAndMessages(null);
        super.destroy();
    }
}
