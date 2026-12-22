package ly.emad.midad.theme;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import ly.emad.midad.core.Prefs;

/** The Home tab: theme gallery (spec themes §2). */
final class Gallery extends FrameLayout {
    private final Activity a;
    private final Ui ui;
    private final ScrollView scroll;
    private final LinearLayout content, body;
    private final FrameLayout searchBox;
    private final EditText search;
    private final View clearBtn;
    private final FrameLayout tabsHolder;
    private final HorizontalScrollView chipsRow, pinnedChips;
    private final FrameLayout pinned;
    private final Frost frost;
    private int tab, statusInset;
    private String chip = "الكل", query = "";
    private boolean searching, pinnedShown;
    private List<KTheme> builtins;
    static View header;
    /** Optional: told the scroll position (the app's floating bottom bar collapses on scroll). */
    static java.util.function.IntConsumer scrollListener;

    Gallery(Activity a) {
        super(a);
        this.a = a;
        this.ui = new Ui(a);
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        setBackgroundColor(ui.bg);
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        addView(scroll, new LayoutParams(-1, -1));

        if (header != null) {
            if (header.getParent() instanceof ViewGroup) ((ViewGroup) header.getParent()).removeView(header);
            content.addView(header, new LinearLayout.LayoutParams(-1, -2));
        }
        // search field (46 dp pill)
        searchBox = new FrameLayout(a);
        searchBox.setBackground(ui.roundStroke(Col.alpha(ui.ink, 0.08f), 100, Col.alpha(ui.ink, 0.10f), 1));
        search = new EditText(a);
        search.setHint("ابحث عن ثيم بالاسم أو اللون…");
        search.setHintTextColor(ui.muted);
        search.setTextColor(ui.text);
        search.setTextSize(15);
        search.setSingleLine();
        search.setBackground(null);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setPadding(ui.dp(44), 0, ui.dp(44), 0);
        search.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        searchBox.addView(search, new LayoutParams(-1, -1));
        View sicon = ui.icon("search", 20, ui.muted);
        LayoutParams sip = new LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER_VERTICAL | Gravity.START);
        sip.setMarginStart(ui.dp(14));
        searchBox.addView(sicon, sip);
        clearBtn = new View(a) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2;
                p.setColor(Col.alpha(ui.ink, 0.1f));
                c.drawCircle(w / 2, h / 2, r * 0.8f, p);
                p.setColor(ui.text);
                p.setStrokeWidth(ui.dp(1.8f));
                p.setStrokeCap(Paint.Cap.ROUND);
                float k = r * 0.3f;
                c.drawLine(w / 2 - k, h / 2 - k, w / 2 + k, h / 2 + k, p);
                c.drawLine(w / 2 - k, h / 2 + k, w / 2 + k, h / 2 - k, p);
            }
        };
        clearBtn.setContentDescription("مسح");
        clearBtn.setAlpha(0f);
        clearBtn.setScaleX(0.6f);
        clearBtn.setScaleY(0.6f);
        LayoutParams cp = new LayoutParams(ui.dp(34), ui.dp(34), Gravity.CENTER_VERTICAL | Gravity.END);
        cp.setMarginEnd(ui.dp(6));
        searchBox.addView(clearBtn, cp);
        clearBtn.setOnClickListener(v -> exitSearch());
        search.setOnFocusChangeListener((v, f) -> { if (f) enterSearch(); });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { query = e.toString(); rebuild(); }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, ui.dp(46));
        slp.setMargins(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(6));
        content.addView(searchBox, slp);

        tabsHolder = new FrameLayout(a);
        tabsHolder.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(4));
        content.addView(tabsHolder, new LinearLayout.LayoutParams(-1, -2));

        chipsRow = ui.hscroll(new LinearLayout(a));
        content.addView(chipsRow, new LinearLayout.LayoutParams(-1, -2));
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        content.addView(body, new LinearLayout.LayoutParams(-1, -2));
        View spacer = new View(a);
        content.addView(spacer, new LinearLayout.LayoutParams(-1, ui.dp(190)));

        // pinned chips bar with frosted background
        frost = new Frost(a);
        addView(frost, new LayoutParams(-1, 0, Gravity.TOP));
        pinned = new FrameLayout(a);
        pinnedChips = ui.hscroll(new LinearLayout(a));
        pinned.addView(pinnedChips, new LayoutParams(-1, -2));
        pinned.setVisibility(INVISIBLE);
        addView(pinned, new LayoutParams(-1, -2, Gravity.TOP));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> onScrolled());
        chipsRow.setOnScrollChangeListener((v, x, y, ox, oy) -> { if (!pinnedShown) pinnedChips.scrollTo(x, 0); });
        pinnedChips.setOnScrollChangeListener((v, x, y, ox, oy) -> { if (pinnedShown) chipsRow.scrollTo(x, 0); });

        setOnApplyWindowInsetsListener((v, in) -> {
            statusInset = in.getSystemWindowInsetTop();
            content.setPadding(0, statusInset + ui.dp(8), 0, 0);
            ((LayoutParams) pinned.getLayoutParams()).topMargin = statusInset;
            pinned.requestLayout();
            onScrolled();
            return in;
        });
        History.watch(a);
        rebuild();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestApplyInsets();
        refreshIfChanged();
    }

    private String stamp;

    /** Rebuilds when the theme, the custom themes or the look history changed while another screen was shown. */
    private void refreshIfChanged() {
        String s = Prefs.s(a, "theme", "ios") + "|" + Themes.customs(a).size() + "|" + Prefs.get(a).getLong("theme_edited", 0) + "|"
                + History.canUndo(a) + History.canRedo(a) + "|" + History.snapshot(a).toString().hashCode();
        if (stamp != null && !stamp.equals(s)) { builtins = null; rebuild(); }
        stamp = s;
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) refreshIfChanged();
    }

    @Override public void onVisibilityAggregated(boolean v) {
        super.onVisibilityAggregated(v);
        if (v && stamp != null) refreshIfChanged();
    }

    private void enterSearch() {
        if (searching) return;
        searching = true;
        tabsHolder.setVisibility(GONE);
        clearBtn.animate().alpha(1).scaleX(1).scaleY(1).setDuration(400).start();
        searchBox.setBackground(ui.roundStroke(Col.alpha(ui.ink, 0.12f), 100, Col.alpha(ui.accent, 0.7f), 1));
        rebuild();
    }

    private void exitSearch() {
        searching = false;
        query = "";
        search.setText("");
        search.clearFocus();
        InputMethodManager im = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        tabsHolder.setVisibility(VISIBLE);
        clearBtn.animate().alpha(0).scaleX(0.6f).scaleY(0.6f).setDuration(400).start();
        searchBox.setBackground(ui.roundStroke(Col.alpha(ui.ink, 0.08f), 100, Col.alpha(ui.ink, 0.10f), 1));
        rebuild();
    }

    /** Scrolls the gallery back to the top (tab re-selected). */
    void scrollTop() { scroll.smoothScrollTo(0, 0); }

    private void onScrolled() {
        boolean chipsVisible = chipsRow.getVisibility() == VISIBLE;
        int y = scroll.getScrollY();
        if (scrollListener != null) try { scrollListener.accept(y); } catch (Throwable ignored) { }
        boolean pin = chipsVisible && y > chipsRow.getTop() - statusInset;
        if (pin != pinnedShown) {
            pinnedShown = pin;
            pinned.setVisibility(pin ? VISIBLE : INVISIBLE);
            if (pin) pinnedChips.scrollTo(chipsRow.getScrollX(), 0);
        }
        int h = statusInset + (pin ? pinned.getHeight() : 0);
        ViewGroup.LayoutParams lp = frost.getLayoutParams();
        if (lp.height != h) { lp.height = h; frost.setLayoutParams(lp); }
        frost.invalidate();
    }

    // ------------------------------------------------------------------ data
    private List<KTheme> builtins() {
        if (builtins == null) builtins = Themes.builtins(a);
        return builtins;
    }

    private List<KTheme> all() {
        List<KTheme> l = new ArrayList<>(Themes.customs(a));
        l.addAll(builtins());
        return l;
    }

    void rebuild() {
        Themes.customs(a);
        stamp = null;
        // tabs
        tabsHolder.removeAllViews();
        tabsHolder.addView(ui.segmented(new String[]{"الثيمات", "برو", "ثيماتي", "المستخدمين"}, tab, k -> { tab = k; chip = "الكل"; rebuild(); }));
        boolean showChips = searching || tab == 0 || tab == 1;
        chipsRow.setVisibility(showChips ? VISIBLE : GONE);
        if (showChips) { fillChips((LinearLayout) chipsRow.getChildAt(0)); fillChips((LinearLayout) pinnedChips.getChildAt(0)); }
        body.removeAllViews();
        if (searching) {
            List<KTheme> res = filter(all());
            String q = Themes.norm(query).trim();
            if (!q.isEmpty()) {
                List<KTheme> first = new ArrayList<>(), rest = new ArrayList<>();
                for (KTheme t : res) (Themes.norm(t.name).startsWith(q) ? first : rest).add(t);
                first.addAll(rest);
                res = first;
            }
            countHeader(res.size());
            grid(res, 0);
        } else if (tab == 0) {
            if ("الكل".equals(chip)) {
                List<KTheme> nw = new ArrayList<>(), basic = new ArrayList<>();
                for (KTheme t : builtins()) ("new".equals(t.section) ? nw : basic).add(t);
                sectionHeader("جديدة");
                int rows = grid(nw, 0);
                sectionHeader("الأساسية");
                grid(basic, rows);
            } else {
                List<KTheme> res = filter(all());
                countHeader(res.size());
                grid(res, 0);
            }
        } else if (tab == 1) {
            List<KTheme> pro = new ArrayList<>();
            for (KTheme t : builtins()) if ("new".equals(t.section) && t.isPro()) pro.add(t);
            pro = filter(pro);
            if (pro.isEmpty()) emptyState("لا توجد ثيمات برو في هذا التصنيف.", null);
            else grid(pro, 0);
        } else if (tab == 2) {
            mine();
        } else {
            emptyState("لا توجد ثيمات من المستخدمين بعد. كن أول من ينشر ثيمه!", "انشر ثيمك من «ثيماتي» ← اختره ← نشر. يظهر هنا بعد موافقة الإدارة.");
        }
        post(this::onScrolled);
    }

    private List<KTheme> filter(List<KTheme> src) {
        List<KTheme> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (KTheme t : src) {
            if (!seen.add(t.id)) continue;
            if (!"الكل".equals(chip) && !Themes.chips(t).contains(chip)) continue;
            if (searching && !Themes.matches(t, query)) continue;
            out.add(t);
        }
        return out;
    }

    private void fillChips(LinearLayout row) {
        row.removeAllViews();
        row.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(6));
        Set<String> present = new LinkedHashSet<>();
        for (KTheme t : all()) present.addAll(Themes.chips(t));
        for (int i = 0; i < Themes.CHIPS.length; i++) {
            String name = Themes.CHIPS[i];
            boolean sel = name.equals(chip);
            if (!sel && !present.contains(name)) continue;
            TextView c = ui.chip(name, Themes.CHIP_DOTS[i], sel);
            c.setOnClickListener(v -> { chip = name; rebuild(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(ui.dp(8));
            row.addView(c, lp);
        }
    }

    private void sectionHeader(String s) {
        TextView t = ui.tv(s, 15, ui.text, 700);
        t.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(2));
        body.addView(t);
    }

    private void countHeader(int n) {
        TextView t = ui.tv(n == 1 ? "ثيم واحد" : n + " ثيم", 13, ui.muted, 600);
        t.setPadding(ui.dp(22), ui.dp(4), ui.dp(22), ui.dp(4));
        body.addView(t);
    }

    private void emptyState(String msg, String help) {
        LinearLayout box = ui.col(24);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        View ic = ui.icon("user", 40, ui.muted);
        box.addView(ic, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        TextView m = ui.tv(msg, 15, ui.text2, 600);
        m.setGravity(Gravity.CENTER);
        m.setPadding(0, ui.dp(12), 0, ui.dp(6));
        box.addView(m);
        if (help != null) {
            TextView h = ui.tv(help, 12.5f, ui.muted, 400);
            h.setGravity(Gravity.CENTER);
            box.addView(h);
        }
        body.addView(box, ui.margins(-1, -2, 0, 30, 0, 0));
    }

    /** Rows of 3 cards; returns the number of rows added. Rows 0–8 (counting from startRow) fade in 50 ms apart. */
    private int grid(List<KTheme> list, int startRow) {
        String cur = Prefs.s(a, "theme", "ios");
        int rows = 0;
        for (int i = 0; i < list.size(); i += 3) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(ui.dp(12), rows == 0 ? ui.dp(12) : 0, ui.dp(12), ui.dp(12));
            for (int k = 0; k < 3; k++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                if (k > 0) lp.setMarginStart(ui.dp(10));
                if (i + k < list.size()) row.addView(cell(list.get(i + k), cur), lp);
                else row.addView(new View(a), lp);
            }
            int idx = startRow + rows;
            if (idx < 9) {
                row.setAlpha(0f);
                row.animate().alpha(1f).setStartDelay(50L * idx).setDuration(220).start();
            }
            body.addView(row);
            rows++;
        }
        return rows;
    }

    private View cell(KTheme t, String cur) {
        LinearLayout cell = new LinearLayout(a);
        cell.setOrientation(LinearLayout.VERTICAL);
        Previews.Card card = new Previews.Card(a, ui);
        KTheme day, night = null;
        if (Themes.isAutoId(a, t.id)) {
            day = Themes.resolve(a, t.id, Themes.DAY);
            night = Themes.resolve(a, t.id, Themes.NIGHT);
            decoratePreview(day);
            decoratePreview(night);
        } else { day = t.copy(); decoratePreview(day); }
        boolean sel = t.id.equals(cur);
        card.set(day, night, sel);
        card.proBadge = t.isPro();
        card.options = t.custom;
        if (t.custom) card.onOptions = () -> customMenu(card, t);
        cell.addView(card, new LinearLayout.LayoutParams(-1, -2));
        TextView name = ui.tv(t.name, 12, sel ? ui.text : ui.text2, sel ? 700 : 500);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, ui.dp(6), 0, 0);
        name.setSingleLine();
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        cell.addView(name);
        cell.setOnClickListener(v -> Detail.show(a, ui, t, this::rebuild));
        card.setOnClickListener(v -> Detail.show(a, ui, t, this::rebuild));
        Ui.press(card, 0.95f);
        return cell;
    }

    /** Previews use the user's key shape settings but not their own picture or the see-through mode. */
    void decoratePreview(KTheme t) {
        Themes.decorate(a, t, false);
        t.seeThrough = false;
        t.pressLight = 0; t.pressShapes = 0; t.keyAura = false;
    }

    // ------------------------------------------------------------------ «ثيماتي»
    private void mine() {
        // «ثيمتي» history card
        LinearLayout card = ui.card();
        card.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(14));
        LinearLayout head = ui.row();
        head.addView(ui.icon("theme", 22, ui.accent));
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(ui.dp(10), 0, 0, 0);
        texts.addView(ui.tv("ثيمتي", 16, ui.text, 700));
        boolean mine = History.hasMine(a);
        texts.addView(ui.tv(mine ? "شكل كيبوردك قبل آخر ثيم طبّقته من «المستخدمين»"
                : "يُحفظ هنا شكل كيبوردك تلقائياً قبل أن تطبّق ثيماً من «المستخدمين»", 12, ui.muted, 400));
        head.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(head);
        LinearLayout btns = ui.row();
        btns.setPadding(0, ui.dp(12), 0, ui.dp(6));
        TextView undo = ui.secondary("تراجع", () -> { History.undo(a); refreshKeyboard(); rebuild(); });
        TextView redo = ui.secondary("إعادة", () -> { History.redo(a); refreshKeyboard(); rebuild(); });
        TextView back = ui.primary("رجوع لثيمتي", () -> { History.restoreMine(a); refreshKeyboard(); rebuild(); });
        undo.setEnabled(History.canUndo(a)); undo.setAlpha(undo.isEnabled() ? 1 : 0.4f);
        redo.setEnabled(History.canRedo(a)); redo.setAlpha(redo.isEnabled() ? 1 : 0.4f);
        back.setEnabled(mine); back.setAlpha(mine ? 1 : 0.4f);
        btns.addView(undo, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -2, 1);
        rp.setMarginStart(ui.dp(8));
        btns.addView(redo, rp);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1.6f);
        bp.setMarginStart(ui.dp(8));
        btns.addView(back, bp);
        card.addView(btns);
        card.addView(ui.tv("تراجع وإعادة لأي تغيير في الثيم أو ترتيب الأزرار أو التخصيص.", 11.5f, ui.muted, 400));
        body.addView(card);
        View gap = new View(a);
        body.addView(gap, new LinearLayout.LayoutParams(-1, ui.dp(12)));

        body.addView(ui.header("ثيماتي"));
        TextView help = ui.note("صمّم ثيماً بألوانك أنت، أو استورد ثيماً شاركه أحد معك، أو طبّق ثيماً من «المستخدمين».");
        body.addView(help);
        LinearLayout r1 = ui.row();
        r1.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        r1.addView(ui.primary("ثيم جديد بألوانك", () -> Editor.open(a, null)), new LinearLayout.LayoutParams(0, -2, 1.4f));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, -2, 1);
        ip.setMarginStart(ui.dp(8));
        r1.addView(ui.secondary("استيراد", this::importFile), ip);
        body.addView(r1);
        LinearLayout r2 = ui.row();
        r2.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        r2.addView(ui.secondary("ثيم من صورة", () -> fromImage(a, false)), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(0, -2, 1);
        sp2.setMarginStart(ui.dp(8));
        r2.addView(ui.secondary("من لقطة كيبورد", () -> fromImage(a, true)), sp2);
        body.addView(r2);
        if (Prefs.b(a, "theme_links", true)) {
            LinearLayout r3 = ui.row();
            r3.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(8));
            r3.addView(ui.textBtn("فتح رابط ثيم", this::openLinkDialog), new LinearLayout.LayoutParams(-1, -2));
            body.addView(r3);
        }
        String cur = Prefs.s(a, "theme", "ios");
        for (KTheme t : Themes.customs(a)) body.addView(customCard(t, cur));
    }

    private View customCard(KTheme t0, String cur) {
        KTheme t = Themes.custom(a, t0.id);
        if (t == null) t = t0;
        final KTheme th = t;
        LinearLayout card = ui.card();
        card.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(12));
        Previews.Card pv = new Previews.Card(a, ui);
        pv.radiusDp = 18;
        KTheme day = th.copy();
        decoratePreview(day);
        KTheme night = null;
        if (th.nightColors != null) { night = Themes.resolve(a, th.id, Themes.NIGHT); decoratePreview(night); }
        pv.set(day, night, th.id.equals(cur));
        card.addView(pv, new LinearLayout.LayoutParams(-1, -2));
        TextView name = ui.tv(th.name, 18, ui.text, 700);
        name.setPadding(ui.dp(2), ui.dp(10), ui.dp(2), ui.dp(6));
        card.addView(name);
        android.widget.GridLayout acts = new android.widget.GridLayout(a);
        acts.setColumnCount(3);
        List<String> labels = new ArrayList<>();
        List<Runnable> runs = new ArrayList<>();
        labels.add("تطبيق"); runs.add(() -> { Themes.apply(a, th, Prefs.i(a, "apply_parts", 7) | 1); refreshKeyboard(); rebuild(); ui.toast("طُبّق «" + th.name + "»"); });
        labels.add("تعديل"); runs.add(() -> Editor.open(a, th));
        labels.add("نشر"); runs.add(() -> publish(th));
        if (Prefs.b(a, "theme_links", true)) { labels.add("مشاركة الثيم كرابط"); runs.add(() -> shareLink(th)); }
        labels.add("مشاركة كملف"); runs.add(() -> shareFile(th));
        labels.add("حفظ كملف"); runs.add(() -> saveFile(th));
        labels.add("حذف"); runs.add(() -> confirmDelete(th));
        for (int i = 0; i < labels.size(); i++) {
            TextView b = ui.tv(labels.get(i), 13, i == labels.size() - 1 ? ui.danger : ui.accent, 600);
            b.setGravity(Gravity.CENTER);
            b.setPadding(ui.dp(6), ui.dp(9), ui.dp(6), ui.dp(9));
            b.setBackground(ui.roundStroke(0, 100, Col.alpha(ui.ink, 0.1f), 1));
            Runnable r = runs.get(i);
            b.setOnClickListener(v -> r.run());
            android.widget.GridLayout.LayoutParams gp = new android.widget.GridLayout.LayoutParams(
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED), android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f));
            gp.width = 0;
            gp.setMargins(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
            acts.addView(b, gp);
        }
        card.addView(acts, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    private void customMenu(View anchor, KTheme t) {
        PopupMenu m = new PopupMenu(a, anchor);
        m.getMenu().add(0, 1, 0, "تعديل");
        m.getMenu().add(0, 2, 1, "مشاركة كملف");
        if (Prefs.b(a, "theme_links", true)) m.getMenu().add(0, 3, 2, "مشاركة الثيم كرابط");
        m.getMenu().add(0, 4, 3, "حذف");
        m.setOnMenuItemClickListener(it -> {
            switch (it.getItemId()) {
                case 1: Editor.open(a, Themes.custom(a, t.id)); break;
                case 2: shareFile(t); break;
                case 3: shareLink(t); break;
                case 4: confirmDelete(t); break;
            }
            return true;
        });
        m.show();
    }

    private void refreshKeyboard() { Themes.invalidate(); builtins = null; }

    private void confirmDelete(KTheme t) {
        new AlertDialog.Builder(a).setTitle("حذف «" + t.name + "»؟").setMessage("يُحذف الثيم من «ثيماتي». لا يمكن التراجع عن الحذف.")
                .setPositiveButton("حذف", (d, w) -> { Themes.deleteCustom(a, t.id); rebuild(); }).setNegativeButton("إلغاء", null).show();
    }

    private void publish(KTheme t) {
        new AlertDialog.Builder(a).setTitle("نشر «" + t.name + "»")
                .setMessage("النشر في «المستخدمين» يحتاج خادماً للمراجعة، وهو غير متوفر في هذه النسخة. شارك ثيمك كملف أو كرابط بدلاً من ذلك.")
                .setPositiveButton("مشاركة كملف", (d, w) -> shareFile(t)).setNegativeButton("إلغاء", null).show();
    }

    // ------------------------------------------------------------------ import / export
    private void importFile() {
        PickActivity.open(a, new String[]{"*/*"}, uri -> {
            try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                String json = new String(Themes.readAll(in), StandardCharsets.UTF_8);
                KTheme t = Themes.fromFileJson(a, json);
                if (t == null) ui.toast("هذا ليس ملف ثيم");
                else { ui.toast("أُضيف «" + t.name + "» إلى ثيماتي"); tab = 2; rebuild(); }
            } catch (Exception e) { ui.toast("تعذّرت قراءة الملف"); }
        });
    }

    static void fromImage(Activity a, boolean screenshot) {
        PickActivity.open(a, new String[]{"image/*"}, uri -> {
            KTheme t = screenshot ? ThemeMaker.fromScreenshot(a, uri) : ThemeMaker.fromImage(a, uri);
            if (t == null) { new Ui(a).toast("تعذّرت قراءة الصورة"); return; }
            Editor.open(a, t);
        });
    }

    private File writeShareFile(KTheme t) {
        try {
            String safe = t.name.replaceAll("[\\\\/:*?\"<>|]", "_");
            File f = new File(ShareProvider.dir(a), safe + ".kbtheme");
            try (OutputStream out = new FileOutputStream(f)) { out.write(Themes.toFileJson(a, Themes.custom(a, t.id) != null ? Themes.custom(a, t.id) : t).getBytes(StandardCharsets.UTF_8)); }
            return f;
        } catch (Exception e) { return null; }
    }

    private void shareFile(KTheme t) {
        File f = writeShareFile(t);
        if (f == null) { ui.toast("تعذّر تجهيز الملف"); return; }
        ShareProvider.share(a, f, "application/octet-stream", "ثيم «" + t.name + "» لكيبورد مِداد — افتحه من التطبيق: الثيمات ← ثيماتي ← استيراد");
    }

    private void saveFile(KTheme t) {
        String safe = t.name.replaceAll("[\\\\/:*?\"<>|]", "_") + ".kbtheme";
        PickActivity.create(a, safe, "application/octet-stream", uri -> {
            try (OutputStream out = a.getContentResolver().openOutputStream(uri)) {
                out.write(Themes.toFileJson(a, t).getBytes(StandardCharsets.UTF_8));
                ui.toast("حُفظ الملف");
            } catch (Exception e) { ui.toast("تعذّر حفظ الملف"); }
        });
    }

    private void shareLink(KTheme t) {
        String text = "ثيم «" + t.name + "» لكيبورد مِداد — افتحه من التطبيق: الثيمات ← ثيماتي ← فتح رابط ثيم\n" + Themes.toLink(t);
        if (Prefs.b(a, "theme_link_card", true)) {
            File img = themeCard(t);
            if (img != null) { ShareProvider.share(a, img, "image/png", text); return; }
        }
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(android.content.Intent.EXTRA_TEXT, text);
        a.startActivity(android.content.Intent.createChooser(i, null));
    }

    /** Card image: keyboard preview + theme name (our own layout). */
    private File themeCard(KTheme t) {
        try {
            int W = 1080, H = 900;
            Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            KTheme k = t.copy();
            decoratePreview(k);
            c.drawColor(Col.over(k.bg, 0xFF000000));
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Col.contrastText(k.bg));
            p.setTextSize(64);
            p.setTypeface(Ui.w(700));
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(t.name, W / 2f, 120, p);
            k.scale = 980f / (390 * a.getResources().getDisplayMetrics().density);
            Mini.draw(a, c, new RectF(50, 180, 1030, 180 + 980 / 1.35f), k, 2600, 40, null, -1);
            p.setTextSize(34);
            p.setTypeface(Ui.w(500));
            p.setColor(Col.alpha(Col.contrastText(k.bg), 0.7f));
            c.drawText("كيبورد مِداد", W / 2f, H - 40, p);
            File f = new File(ShareProvider.dir(a), "theme_card.png");
            try (OutputStream out = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
            return f;
        } catch (Exception e) { return null; }
    }

    private void openLinkDialog() {
        LinearLayout box = ui.col(18);
        box.addView(ui.tv("فتح رابط ثيم", 18, ui.text, 600));
        EditText in = new EditText(a);
        in.setHint("الصق الرابط هنا");
        in.setHintTextColor(ui.muted);
        in.setTextColor(ui.text);
        in.setBackground(ui.roundStroke(Col.alpha(ui.ink, 0.06f), 14, Col.alpha(ui.ink, 0.12f), 1));
        in.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        box.addView(in, ui.margins(-1, -2, 0, 12, 0, 4));
        TextView err = ui.tv("هذا ليس رابط ثيم", 12, ui.danger, 500);
        err.setVisibility(GONE);
        box.addView(err);
        LinearLayout btns = ui.row();
        btns.setPadding(0, ui.dp(12), 0, 0);
        android.app.Dialog[] dl = new android.app.Dialog[1];
        btns.addView(ui.primary("فتح", () -> {
            KTheme t = Themes.fromLink(a, in.getText().toString());
            if (t == null) { err.setVisibility(VISIBLE); return; }
            dl[0].dismiss();
            ui.toast("أُضيف «" + t.name + "» إلى ثيماتي");
            rebuild();
        }), new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(ui.textBtn("إلغاء", () -> dl[0].dismiss()));
        box.addView(btns);
        dl[0] = ui.sheet(box);
        dl[0].show();
    }

    // ------------------------------------------------------------------ frosted bar
    /** Blurred copy of what scrolls under the status bar and the pinned chips (13 % tint). */
    private final class Frost extends View {
        private Bitmap small, blurred;
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG), line = new Paint();
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private int lastY = Integer.MIN_VALUE, lastH = -1;
        Frost(Context c) {
            super(c);
            getViewTreeObserver().addOnPreDrawListener(() -> { capture(); return true; });
        }

        /** Renders what is under the bar into a small bitmap and blurs it (outside the draw pass). */
        private void capture() {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            int y = scroll.getScrollY();
            if (y == lastY && h == lastH && blurred != null) return;
            lastY = y; lastH = h;
            int sw = Math.max(1, w / 8), sh = Math.max(1, h / 8);
            if (small == null || small.getWidth() != sw || small.getHeight() != sh) small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            small.eraseColor(ui.bg);
            Canvas c = new Canvas(small);
            c.scale(sw / (float) w, sh / (float) h);
            c.translate(0, -y);
            try { content.draw(c); } catch (Throwable ignored) { }
            blurred = Img.blur(small, sw, 2);
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (blurred != null) {
                src.set(0, 0, blurred.getWidth(), blurred.getHeight());
                dst.set(0, 0, w, h);
                cv.drawBitmap(blurred, src, dst, p);
            } else cv.drawColor(ui.bg);
            cv.drawColor(Col.alpha(ui.bg, 0.55f));
            cv.drawColor(Col.alpha(ui.accent, 0.13f * 0.5f));
            if (pinnedShown) {
                line.setColor(Col.alpha(ui.ink, 0.06f));
                cv.drawRect(0, h - Math.max(1, ui.dp(0.7f)), w, h, line);
            }
        }
    }
}
