package ly.emad.midad.kb;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import ly.emad.midad.app.Page;
import ly.emad.midad.app.Pages;
import ly.emad.midad.app.Sheets;
import ly.emad.midad.app.Ui;
import ly.emad.midad.app.Widgets;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.Designs.Added;
import ly.emad.midad.kb.Designs.Design;
import ly.emad.midad.kb.Designs.KeyMod;
import ly.emad.midad.theme.KTheme;
import ly.emad.midad.tools.Tools;

/** Keyboard-owned settings pages: key_order («ترتيب الأزرار»: ready layouts, my designs, keyboard maker, new design), the design
 *  editor (key_design_edit), the keyboard maker (keyboard_maker) and toolbar («أزرار شريط الأدوات»). Owner: kb. */
public final class KbPages {
    private KbPages() { }

    public static void registerPages() {
        Pages.register("key_order", "ترتيب الأزرار", KbPages::keyOrder);
        Pages.register("key_design_edit", "تصميم جديد", KbPages::designEdit);
        Pages.register("keyboard_maker", "صانع الكيبورد", KbPages::maker);
        Pages.register("toolbar", "أزرار شريط الأدوات", KbPages::toolbar);
    }

    /** Design being edited by key_design_edit / keyboard_maker (a copy), the id it came from ("" = new). */
    static Design editing;
    static String editingId = "";
    static boolean editingLandscape;

    static final String INTRO = "غيّر أماكن الحروف والأرقام والرموز وأزرار الشريط، وخصّص ما يظهر بالضغط المطوّل على الحروف والرموز، وعرض الأزرار، "
            + "وأخفِ حرفاً أو أضف زراً جديداً. احفظ كل ذلك كتصميم تختاره متى شئت، ويمكنك دائماً العودة للترتيب الافتراضي.";
    static final String[] PRESET_TITLES = {"مِداد (الافتراضي)", "كيبورد برو", "آيفون", "مايكروسوفت (SwiftKey)", "الكمبيوتر", "العربية 2 (PC)"};
    static final String[] PRESET_SUBS = {"صف أرقام، ض ص ق ف… وث آخر الصف الثالث (ء ؤ ى بالضغط المطوّل)، وتحت: ?123 والتشكيل و- والمسافة ونقطة و؟ والإدخال",
            "ترتيب الكيبورد الأصلي",
            "حروف الآيفون: ة في الصف الثاني وط في الثالث، مع صفه السفلي وشريط الكرة والمايك",
            "حروف مايكروسوفت: د آخر الصف الأول، ذ آخر الثاني، وط آخر الثالث",
            "حروف كيبورد الكمبيوتر: د آخر الصف الأول، ئ ولا في الثالث، وذ قبل 1 مثل ويندوز. وبالضغط المطوّل ما يكتبه Shift في الكمبيوتر (الحركات، أ، لأ…)",
            "مثل «العربية 2» في سامسونج و«العربية - PC» في الآيفون: ث آخر الصف الثالث، وء ؤ ى بالضغط المطوّل على ا و ي"};

    // ================================================================== small UI helpers (app look)
    static int dp(Context c, float v) { return Ui.dp(c, v); }

    static LinearLayout box(Context c, int padH, int padV) {
        LinearLayout l = Ui.vbox(c);
        l.setPaddingRelative(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
        return l;
    }

    /** Small tinted button with text (like the original's icon+text chips). */
    static TextView chip(Context c, String s, int color, Runnable r) {
        TextView t = Ui.text(c, s, 13, 600, color);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(dp(c, 12), dp(c, 9), dp(c, 12), dp(c, 9));
        t.setBackground(Ui.round(Ui.alpha(color, 0.12f), dp(c, 14)));
        t.setContentDescription(s);
        if (r != null) t.setOnClickListener(v -> r.run());
        Ui.pressScale(t, 0.96f);
        return t;
    }

    static LinearLayout.LayoutParams weight1(Context c) {
        LinearLayout.LayoutParams l = Ui.lp(0, Ui.WRAP, 1);
        l.setMarginStart(dp(c, 4));
        l.setMarginEnd(dp(c, 4));
        return l;
    }

    static LinearLayout.LayoutParams wrapM(Context c, int m) {
        LinearLayout.LayoutParams l = Ui.lp(Ui.WRAP, Ui.WRAP);
        l.setMargins(dp(c, m), dp(c, m), dp(c, m), dp(c, m));
        return l;
    }

    /** A titled card group: header + rounded card (returns the card body). */
    static LinearLayout card(Context c, LinearLayout parent, String header) {
        if (header != null) parent.addView(Ui.sectionHeader(c, header));
        LinearLayout card = Ui.vbox(c);
        Ui.card(card, null);
        LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
        l.setMargins(dp(c, 16), dp(c, 6), dp(c, 16), dp(c, 6));
        parent.addView(card, l);
        return card;
    }

    static TextView note(Context c, String s) { return Ui.note(c, s); }

    /** Switch row: title, subtitle, switch. */
    static View switchRow(Context c, String title, String sub, boolean on, Widgets.OnBool cb) {
        LinearLayout r = Ui.hbox(c);
        r.setPaddingRelative(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
        r.setMinimumHeight(dp(c, 58));
        LinearLayout t = Ui.vbox(c);
        t.addView(Ui.text(c, title, 15, 500, Ui.TEXT));
        if (sub != null && !sub.isEmpty()) {
            TextView st = Ui.text(c, sub, 12, 400, Ui.MUTED);
            st.setPadding(0, dp(c, 2), 0, 0);
            t.addView(st);
        }
        r.addView(t, Ui.lp(0, Ui.WRAP, 1));
        Widgets.MSwitch sw = new Widgets.MSwitch(c, on);
        sw.setContentDescription(title);
        sw.setListener(cb);
        LinearLayout.LayoutParams sl = Ui.lp(Ui.WRAP, Ui.WRAP);
        sl.setMarginStart(dp(c, 12));
        r.addView(sw, sl);
        r.setOnClickListener(v -> sw.toggle());
        return r;
    }

    /** Radio row: circle, title + subtitle, optional trailing views. */
    static LinearLayout radioRow(Context c, String title, String sub, boolean on, Runnable onClick, View... trailing) {
        LinearLayout r = Ui.hbox(c);
        r.setPaddingRelative(dp(c, 18), dp(c, 12), dp(c, 10), dp(c, 12));
        r.setMinimumHeight(dp(c, 58));
        View mark = on ? new Ui.Bubble(c, "check").iconSize(14) : new View(c);
        if (!on) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setStroke(dp(c, 2), Ui.ink(0.25f));
            mark.setBackground(g);
        }
        LinearLayout.LayoutParams ml = Ui.lp(dp(c, 22), dp(c, 22));
        ml.setMarginEnd(dp(c, 14));
        r.addView(mark, ml);
        LinearLayout t = Ui.vbox(c);
        t.addView(Ui.text(c, title, 15, on ? 600 : 500, on ? Ui.ACCENT : Ui.TEXT));
        if (sub != null && !sub.isEmpty()) {
            TextView st = Ui.text(c, sub, 12, 400, Ui.MUTED);
            st.setPadding(0, dp(c, 2), 0, 0);
            t.addView(st);
        }
        r.addView(t, Ui.lp(0, Ui.WRAP, 1));
        for (View v : trailing) r.addView(v, wrapM(c, 2));
        r.setContentDescription(title);
        Ui.pressable(r, 0.99f);
        r.setOnClickListener(v -> { if (onClick != null) onClick.run(); });
        return r;
    }

    /** Our slider row: title, value pill, a simple track (min..max), onDone when released. */
    static View sliderRow(Context c, String title, int min, int max, int value, String unit, Widgets.OnInt onDone) {
        LinearLayout b = box(c, 18, 10);
        LinearLayout top = Ui.hbox(c);
        top.addView(Ui.text(c, title, 15, 500, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
        TextView pill = Ui.pill(c, value + unit);
        top.addView(pill);
        b.addView(top);
        Track t = new Track(c, min, max, value);
        t.setContentDescription(title);
        t.onChange = v -> pill.setText(v + unit);
        t.onDone = onDone;
        LinearLayout.LayoutParams tl = Ui.lp(Ui.MATCH, dp(c, 36));
        tl.topMargin = dp(c, 4);
        b.addView(t, tl);
        return b;
    }

    /** Minimal slider (our own drawing). */
    static final class Track extends View {
        final int min, max;
        int value;
        Widgets.OnInt onChange, onDone;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Track(Context c, int min, int max, int value) {
            super(c);
            this.min = min; this.max = Math.max(min + 1, max); this.value = Math.max(min, Math.min(max, value));
        }

        boolean rtl() { return getLayoutDirection() == LAYOUT_DIRECTION_RTL; }

        float x(int v) {
            float pad = dp(getContext(), 12), f = (v - min) / (float) (max - min);
            return rtl() ? getWidth() - pad - (getWidth() - 2 * pad) * f : pad + (getWidth() - 2 * pad) * f;
        }

        @Override protected void onDraw(Canvas c) {
            float cy = getHeight() / 2f, pad = dp(getContext(), 12);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(dp(getContext(), 4));
            p.setColor(Ui.ink(0.12f));
            c.drawLine(pad, cy, getWidth() - pad, cy, p);
            float tx = x(value);
            p.setColor(Ui.ACCENT);
            c.drawLine(rtl() ? getWidth() - pad : pad, cy, tx, cy, p);
            p.setColor(0xFFFFFFFF);
            p.setShadowLayer(dp(getContext(), 2), 0, dp(getContext(), 1), 0x40000000);
            c.drawCircle(tx, cy, dp(getContext(), 11), p);
            p.clearShadowLayer();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float pad = dp(getContext(), 12);
            float f = Math.max(0f, Math.min(1f, (e.getX() - pad) / (getWidth() - 2 * pad)));
            if (rtl()) f = 1f - f;
            int v = Math.round(min + (max - min) * f);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: getParent().requestDisallowInterceptTouchEvent(true);
                case MotionEvent.ACTION_MOVE:
                    if (v != value) { value = v; invalidate(); if (onChange != null) onChange.on(v); }
                    return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    if (onDone != null) onDone.on(value);
                    return true;
                default: return true;
            }
        }
    }

    static EditText field(Context c, String hint, String value, boolean multi, Consumer<String> onText) {
        EditText e = Sheets.field(c, hint, value, multi);
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable s) { if (onText != null) onText.accept(s.toString()); }
        });
        return e;
    }

    static LinearLayout.LayoutParams fieldLp(Context c) {
        LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
        l.setMargins(dp(c, 16), dp(c, 6), dp(c, 16), dp(c, 6));
        return l;
    }

    static void toast(Context c, String s) { Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_SHORT).show(); }

    static boolean landscapeOwn(Context c) { return !"same".equals(Prefs.s(c, "key_design_landscape", "same")); }

    static boolean editLand(Context c) { return landscapeOwn(c) && Prefs.b(c, "layout_edit_landscape", false); }

    /** Id in use for the orientation being chosen. */
    static String usedId(Context c) { return editLand(c) ? Prefs.s(c, "key_design_landscape", Designs.DEFAULT_ID) : Designs.usedId(c); }

    // ================================================================== key_order
    static void keyOrder(Page p) {
        Activity a = p.act;
        Designs.saved(a); // migrate round-1 prefs
        KeyOrderView v = new KeyOrderView(a);
        p.fullView(v);
        p.onChange(v::render);
        p.owns("key_design", "key_design_landscape", "key_designs", "pc_dhal_letters", "popup_hint", "ios_layout");
        // search entries for the items drawn by our own views (a hidden group: only the settings search reads it)
        p.section("");
        p.when(() -> false);
        String[][] idx = {
                {"تخطيطات جاهزة", "تخطيط ايفون آيفون افتراضي جاهز iphone ios preset layout default"},
                {"مِداد (الافتراضي)", "مداد الترتيب الافتراضي جوجل صورتي صف ارقام تشكيل علامة استفهام gboard default layout"},
                {"كيبورد برو", "الترتيب الاصلي كيبورد برو original keyboard pro"},
                {"لوحة الأرقام", "لوحة ارقام حاسبة 123 numpad number pad calculator"},
                {"الرموز", "صفحات الرموز التالي رجوع symbols pages"},
                {"الطول", "طول الزر ارتفاع زر key height"},
                {"حجم الحرف", "حجم الخط حجم الحرف text size font size key"},
                {"الحروف المنبثقة", "منبثق منبثقة ضغط مطول ترتيب popup characters reorder"},
                {"إضافة صف", "صف جديد اضافة صف حذف صف add row remove row"},
                {"العربية 2 (PC)", "العربيه 2 سامسونج ايفون بي سي تخطيط حروف arabic 2 pc samsung ios layout"},
                {"الكمبيوتر", "كمبيوتر كومبيوتر حاسوب لابتوب ويندوز تخطيط حروف لا ئ pc computer windows desktop layout"},
                {"مايكروسوفت (SwiftKey)", "مايكروسوفت سويفت كي microsoft swiftkey layout"},
                {"ذ مع الحروف", "ذال صف الارقام كمبيوتر pc dhal"},
                {"تصاميمي", "تصميم تصاميم محفوظة my designs"},
                {"صانع الكيبورد", "صانع الكيبورد سحب ايموجي امر keys cafe maker drag"},
                {"تصميم جديد", "ترتيب نقل حرف رمز اخفاء حذف زر اضافة ضغط مطول تصميم move hide key long press symbols layout"},
                {"ارتفاع الصفوف", "ارتفاع طول الصف صفوف اطول اقصر الصف السفلي صف الارقام row height taller shorter bottom row"},
                {"عرض المسافة", "مسافة سبيس عرض الصف السفلي حذف تحريك زر space bar width bottom row move delete"},
                {"دمج حرف معه", "دمج حرفين زر واحد و ؤ merge letters one key"},
                {"أزرار أضفتها", "اضافة زر جديد add key"},
                {"حجم موحّد للحروف", "حجم موحد الازرار uniform key size"},
                {"نفس التخطيط للعمودي والأفقي", "افقي عمودي landscape portrait"}};
        for (String[] r : idx) p.info(r[0], r[1]);
    }

    /** The whole key_order page (re-drawn when it comes back into view, e.g. after saving a design). */
    static final class KeyOrderView extends LinearLayout {
        final Activity act;

        KeyOrderView(Activity a) {
            super(a);
            act = a;
            setOrientation(VERTICAL);
            render();
        }

        @Override protected void onWindowVisibilityChanged(int v) {
            super.onWindowVisibilityChanged(v);
            if (v == VISIBLE) render();
        }

        void render() {
            removeAllViews();
            Context c = act;
            // intro
            LinearLayout intro = card(c, this, null);
            TextView it = note(c, INTRO);
            it.setPaddingRelative(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
            intro.addView(it);
            // portrait / landscape
            LinearLayout pl = card(c, this, null);
            boolean own = landscapeOwn(c);
            pl.addView(switchRow(c, "نفس التخطيط للعمودي والأفقي", "أطفئه لتختار للوضع الأفقي ترتيباً غير ترتيب الوضع العمودي", !own, v -> {
                if (v) Prefs.put(c, "key_design_landscape", "same");
                else Prefs.put(c, "key_design_landscape", Designs.usedId(c));
                Prefs.put(c, "layout_edit_landscape", false);
                render();
            }));
            if (own) {
                pl.addView(Ui.divider(c));
                LinearLayout b = box(c, 18, 12);
                b.addView(Ui.text(c, "التخطيط الذي تختاره الآن", 15, 500, Ui.TEXT));
                Widgets.Segmented seg = new Widgets.Segmented(c, new String[]{"العمودي", "الأفقي"}, editLand(c) ? 1 : 0);
                seg.setContentDescription("التخطيط الذي تختاره الآن");
                seg.setListener(i -> { Prefs.put(c, "layout_edit_landscape", i == 1); render(); });
                LinearLayout.LayoutParams sl = Ui.lp(Ui.MATCH, Ui.WRAP);
                sl.topMargin = dp(c, 10);
                b.addView(seg, sl);
                TextView s = Ui.text(c, editLand(c) ? "ما تختاره هنا يُستخدم والهاتف أفقي" : "ما تختاره هنا يُستخدم والهاتف عمودي", 12, 400, Ui.MUTED);
                s.setPadding(0, dp(c, 8), 0, 0);
                b.addView(s);
                pl.addView(b);
            }
            // the theme's own order
            Design td = Designs.themeDesign(c);
            if (td != null) {
                LinearLayout tc = card(c, this, null);
                String name;
                try { name = KTheme.current(c).name; } catch (Throwable e) { name = ""; }
                TextView tn = note(c, "الثيم «" + (name == null ? "" : name) + "» له ترتيبه الخاص، فالكيبورد يستخدمه بدل هذه التصاميم ما دام مختاراً. تعدّله من تخصيص الثيم ← الترتيب.");
                tn.setPaddingRelative(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
                tc.addView(tn);
            }
            String used = usedId(c);
            // ready layouts
            LinearLayout pc = card(c, this, "تخطيطات جاهزة");
            for (int i = 0; i < Designs.PRESETS.size(); i++) {
                Design d = Designs.PRESETS.get(i);
                if (i > 0) pc.addView(Ui.divider(c));
                final int idx = i;
                pc.addView(radioRow(c, PRESET_TITLES[i], PRESET_SUBS[i], d.id.equals(used), () -> {
                    Designs.use(c, Designs.PRESETS.get(idx).copy(), editLand(c));
                    if (!editLand(c)) Prefs.put(c, "ios_layout", Designs.P_IPHONE.equals(Designs.PRESETS.get(idx).id));
                    render();
                }));
                if (Designs.P_PC.equals(d.id) && Designs.P_PC.equals(used)) {
                    pc.addView(switchRow(c, "ذ مع الحروف", "تبقى ذ آخر الصف الثالث بجانب الحروف، بدل أن تكون قبل 1 في صف الأرقام",
                            Prefs.b(c, "pc_dhal_letters", false), v -> Prefs.put(c, "pc_dhal_letters", v)));
                }
            }
            // my designs
            List<Design> mine = Designs.saved(c);
            LinearLayout mc = card(c, this, "تصاميمي");
            if (mine.isEmpty()) {
                TextView e = note(c, "صمّم ترتيبك أنت من «تصميم جديد»: يبدأ من التخطيط المستخدم الآن.");
                e.setPaddingRelative(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
                mc.addView(e);
            }
            for (int i = 0; i < mine.size(); i++) {
                Design d = mine.get(i);
                if (i > 0) mc.addView(Ui.divider(c));
                TextView edit = chip(c, "تعديل", Ui.ACCENT, () -> openEditor(c, d, false));
                TextView del = chip(c, "حذف", Ui.DANGER, () -> confirmDelete(d));
                mc.addView(radioRow(c, d.name, null, d.id.equals(used), () -> {
                    Designs.use(c, d, editLand(c));
                    if (!editLand(c)) Prefs.put(c, "ios_layout", false);
                    render();
                }, edit, del));
            }
            // maker + new design
            LinearLayout btns = Ui.hbox(c);
            btns.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 4));
            TextView maker = Ui.textButton(c, "صانع الكيبورد", Ui.ACCENT, v -> openEditor(c, null, true));
            maker.setBackground(Ui.round(Ui.alpha(Ui.ACCENT, 0.12f), dp(c, 22)));
            btns.addView(maker, weight1(c));
            btns.addView(Ui.primary(c, "تصميم جديد", v -> openEditor(c, null, false)), weight1(c));
            addView(btns);
            addView(note(c, "صانع الكيبورد: اسحب أي رمز أو حرف بأي لغة أو إيموجي أو أمر (لصق، أسهم المؤشر، أدوات الشريط…) إلى أي زر، واضغط الزر لترى كل خصائصه. «تصميم جديد» لترتيب الأزرار ونقلها."));
        }

        void confirmDelete(Design d) {
            Context c = act;
            boolean inUse = d.id.equals(Designs.usedId(c)) || d.id.equals(Prefs.s(c, "key_design_landscape", "same"));
            Pages.confirmDanger(c, "حذف التصميم «" + d.name + "»؟", inUse ? "الكيبورد يستخدمه الآن، وسيعود إلى الترتيب الافتراضي." : "لا يمكن التراجع عن الحذف.",
                    "حذف", () -> { Designs.delete(c, d.id); render(); });
        }
    }

    /** Opens the design editor (or the keyboard maker) on d, or on a copy of the design in use (new design). */
    static void openEditor(Context c, Design d, boolean maker) {
        editingLandscape = editLand(c);
        if (d == null) {
            Design cur = Designs.byId(c, usedId(c));
            editing = cur.copy();
            editing.id = "";
            editing.name = "";
            editing.parts.clear();
            editingId = "";
        } else {
            editing = d.copy();
            editingId = d.id;
        }
        Pages.open(c, maker ? "keyboard_maker" : "key_design_edit");
    }

    /** Saves the edited design: as new (used at once) or over the one it came from. Returns false when the name is empty. */
    static boolean saveEditing(Context c, Design d, String name, boolean asNew) {
        if (name == null || name.trim().isEmpty()) return false;
        d.name = name.trim();
        if (asNew || editingId.isEmpty()) {
            Design n = Designs.add(c, d);
            Designs.use(c, n, editingLandscape);
            if (!editingLandscape) Prefs.put(c, "ios_layout", false);
            editingId = n.id;
            toast(c, "حُفظ التصميم «" + n.name + "» وصار مستخدماً");
        } else {
            d.id = editingId;
            Designs.update(c, d);
            if (d.id.equals(Designs.usedId(c))) Designs.orderToolbar(c, d);
            Prefs.put(c, "key_design_edited", System.currentTimeMillis());
            toast(c, "حُفظت التعديلات");
        }
        return true;
    }

    // ================================================================== design editor («تصميم جديد» / «تعديل التصميم»)
    static final String[] TABS = {"العربية", "English", "الأرقام", "السفلي", "الشريط", "الرموز"};
    static final String[] TAB_PART = {"ar", "en", "digits", "bottom", "tools", "sym"};
    static final String[] ROW_NAMES = {"الصف الأول", "الصف الثاني", "الصف الثالث"};

    static void designEdit(Page p) {
        if (editing == null) { editing = Designs.byId(p.act, usedId(p.act)).copy(); editing.id = ""; editing.name = ""; editingId = ""; }
        p.fullView(new DesignEditor(p.act));
    }

    static String bottomLabel(String slot) {
        switch (slot) {
            case "mode": return "?123";
            case "comma": return "،";
            case "third": return "🌐";
            case "space": return "مسافة";
            case "period": return ".";
            case "tashkeel": return "ـَ";
            case "enter": return "↵";
            default: return slot;
        }
    }

    static final class DesignEditor extends LinearLayout {
        final Activity act;
        final Design d;
        final Design start;
        int tab;
        String sel, merging;
        boolean advanced;
        String name;
        final KeyGrid grid;
        final LinearLayout dyn;

        DesignEditor(Activity a) {
            super(a);
            act = a;
            d = editing;
            start = d.copy();
            name = d.name;
            setOrientation(VERTICAL);
            Context c = a;
            Widgets.Segmented seg = new Widgets.Segmented(c, TABS, 0);
            seg.setContentDescription("أقسام التصميم");
            seg.setListener(i -> { tab = i; sel = null; merging = null; render(); });
            LinearLayout.LayoutParams sl = Ui.lp(Ui.MATCH, Ui.WRAP);
            sl.setMargins(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
            addView(seg, sl);
            grid = new KeyGrid(c);
            grid.onTap = this::tapKey;
            grid.onX = label -> { if (hideable(label)) { d.toggleHidden(part(), label); render(); } };
            grid.onMove = rows -> { setRows(rows); render(); };
            dyn = Ui.vbox(c);
            addView(dyn, Ui.lp(Ui.MATCH, Ui.WRAP));
            render();
        }

        String part() {
            if (tab == 3) return "bottom";
            return TAB_PART[tab];
        }

        /** Rows of the current tab. */
        List<List<String>> rows() {
            switch (tab) {
                case 0: return d.ar;
                case 1: return d.en;
                case 2: { List<String> l = new ArrayList<>(); for (char ch : d.digits.toCharArray()) l.add(String.valueOf(ch)); return single(l); }
                case 3: return single(d.bottom);
                case 4: return single(d.tools);
                default: return d.sym;
            }
        }

        List<List<String>> single(List<String> l) { List<List<String>> r = new ArrayList<>(); r.add(new ArrayList<>(l)); return r; }

        void setRows(List<List<String>> rows) {
            switch (tab) {
                case 0: d.ar = rows; break;
                case 1: d.en = rows; break;
                case 2: { StringBuilder b = new StringBuilder(); for (String s : rows.get(0)) b.append(s); if (Designs.validDigits(b.toString())) d.digits = b.toString(); break; }
                case 3: d.bottom = new ArrayList<>(rows.get(0)); break;
                case 4: d.tools = new ArrayList<>(rows.get(0)); break;
                default: d.sym = rows;
            }
        }

        boolean hideable(String label) {
            if (tab == 2 || tab == 4) return false;
            return tab != 3 || !Designs.BOTTOM_FIXED.contains(label);
        }

        void tapKey(String label) {
            if (merging != null) {
                if (!label.equals(merging)) d.merge(part(), merging, label);
                merging = null;
                sel = label.equals(sel) ? sel : sel;
                render();
                return;
            }
            sel = label.equals(sel) ? null : label;
            render();
        }

        String display(String label) {
            if (tab == 3) return bottomLabel(label);
            if (tab == 4) return Tools.label(label);
            return label;
        }

        void render() {
            Context c = act;
            dyn.removeAllViews();
            // hint
            String hint;
            if (merging != null) hint = "اضغط على الحرف الذي تريد دمجه مع «" + merging + "»، أو عليه نفسه للإلغاء.";
            else if (tab == 2 || tab == 4) hint = "اضغط مطوّلاً على زر واسحبه لتغيير مكانه.";
            else hint = "اضغط على زر لتعديله أو حذفه (×)، أو اضغط عليه مطوّلاً واسحبه لأي مكان في أي صف (المكان الذي سيقع فيه يتلوّن).";
            LinearLayout hc = card(c, dyn, null);
            TextView ht = note(c, hint);
            ht.setPaddingRelative(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
            hc.addView(ht);
            // grid
            LinearLayout gc = card(c, dyn, null);
            Set<String> hidden = new HashSet<>();
            List<List<String>> rows = rows();
            String pp = part();
            for (List<String> r : rows) for (String s : r) if (d.mod(pp, s).hidden) hidden.add(s);
            grid.set(rows, hidden, sel, tab == 4 ? Tools::label : this::display, tab != 2 && tab != 4, tab == 4, merging != null);
            if (grid.getParent() != null) ((ViewGroup) grid.getParent()).removeView(grid);
            gc.addView(grid, Ui.lp(Ui.MATCH, Ui.WRAP));
            if (tab == 0 && d.ar.size() < Designs.AR_ROWS_MAX) {
                TextView addRow = Ui.text(c, "+ إضافة صف", 13, 600, Ui.ACCENT);
                addRow.setGravity(Gravity.CENTER);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(c, 10));
                g.setStroke(dp(c, 1.5f), Ui.alpha(Ui.ACCENT, 0.6f), dp(c, 5), dp(c, 4));
                addRow.setBackground(g);
                addRow.setContentDescription("إضافة صف");
                addRow.setOnClickListener(v -> { List<List<String>> r = Designs.rowsCopy(d.ar); r.add(new ArrayList<>()); d.ar = r; render(); });
                LinearLayout.LayoutParams al = Ui.lp(Ui.MATCH, dp(c, 36));
                al.setMargins(dp(c, 12), 0, dp(c, 12), dp(c, 12));
                gc.addView(addRow, al);
            }
            // the selected key
            if (sel != null && tab != 2 && tab != 4 && contains(rows, sel)) keyEditor();
            if (tab <= 1) {
                addedKeys();
                advanced();
                rowHeights();
            }
            // reset this part / follow (theme parts)
            LinearLayout rb = Ui.hbox(c);
            rb.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 4));
            TextView reset = Ui.textButton(c, "إرجاع «" + TABS[tab] + "» كما كان", Ui.ACCENT, v -> { resetPart(); render(); });
            reset.setBackground(Ui.round(Ui.alpha(Ui.ACCENT, 0.12f), dp(c, 22)));
            rb.addView(reset, Ui.lp(Ui.MATCH, Ui.WRAP));
            dyn.addView(rb);
            // name + save
            dyn.addView(Ui.sectionHeader(c, "اسم التصميم"));
            EditText nf = field(c, "مثلاً: ترتيبي", name, false, s -> name = s);
            dyn.addView(nf, fieldLp(c));
            TextView err = Ui.text(c, "", 13, 500, Ui.DANGER);
            err.setPaddingRelative(dp(c, 20), dp(c, 2), dp(c, 20), dp(c, 2));
            err.setVisibility(GONE);
            dyn.addView(err);
            LinearLayout sb = Ui.vbox(c);
            sb.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 16));
            TextView asNew = Ui.textButton(c, "حفظ كتصميم جديد", Ui.ACCENT, v -> save(true, err));
            asNew.setBackground(Ui.round(Ui.alpha(Ui.ACCENT, 0.12f), dp(c, 22)));
            sb.addView(asNew, Ui.lp(Ui.MATCH, Ui.WRAP));
            if (!editingId.isEmpty()) {
                LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
                l.topMargin = dp(c, 8);
                sb.addView(Ui.primary(c, "حفظ التعديلات على «" + start.name + "»", v -> save(false, err)), l);
            }
            dyn.addView(sb);
        }

        boolean contains(List<List<String>> rows, String s) { for (List<String> r : rows) if (r.contains(s)) return true; return false; }

        void save(boolean asNew, TextView err) {
            if (!saveEditing(act, d, name, asNew)) {
                err.setText("اكتب اسماً للتصميم.");
                err.setVisibility(VISIBLE);
                return;
            }
            act.onBackPressed();
        }

        /** «إرجاع «x» كما كان»: this part as in the default order («مِداد»). */
        void resetPart() {
            Design o = Designs.MIDAD;
            String p = part();
            switch (tab) {
                case 0: d.ar = Designs.rowsCopy(o.ar); break;
                case 1: d.en = Designs.rowsCopy(o.en); break;
                case 2: d.digits = o.digits; break;
                case 3: d.bottom = new ArrayList<>(o.bottom); d.bottoms.clear(); d.bottoms.putAll(o.copy().bottoms); d.tashkeel = o.tashkeel; break;
                case 4: d.tools = new ArrayList<>(o.tools); break;
                default: d.sym = Designs.rowsCopy(o.sym);
            }
            d.keys.keySet().removeIf(k -> Designs.partOf(k).equals(p));
            d.added.removeIf(a -> Designs.basePart(a.part).equals(p));
            for (java.util.Map.Entry<String, KeyMod> e : o.keys.entrySet()) if (Designs.partOf(e.getKey()).equals(p)) d.keys.put(e.getKey(), e.getValue().copy());
            for (Added a : o.added) if (Designs.basePart(a.part).equals(p)) d.added.add(a.copy());
            if (tab <= 1) { d.uniform = false; d.keyScale = 100; }
            sel = null;
            merging = null;
        }

        /** «الزر «X»»: show/hide, as it was, merge, long-press list, end letter, width. */
        void keyEditor() {
            Context c = act;
            String p = part();
            String label = sel;
            KeyMod m = d.mod(p, label);
            boolean letters = tab <= 1;
            boolean bottom = tab == 3;
            LinearLayout kc = card(c, dyn, "الزر «" + display(label) + "»");
            LinearLayout r1 = Ui.hbox(c);
            r1.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
            if (hideable(label)) r1.addView(chip(c, m.hidden ? "إظهار" : "حذف", m.hidden ? Ui.ACCENT : Ui.DANGER, () -> { d.toggleHidden(p, label); render(); }), weight1(c));
            TextView asWas = chip(c, "كما كان", Ui.MUTED, () -> {
                d.unmerge(p, label);
                d.setMod(p, label, null);
                render();
            });
            asWas.setEnabled(!m.isEmpty());
            asWas.setAlpha(m.isEmpty() ? 0.4f : 1f);
            r1.addView(asWas, weight1(c));
            kc.addView(r1);
            if (letters && !m.hidden) {
                kc.addView(Ui.divider(c));
                LinearLayout mb = box(c, 14, 10);
                if (m.merged == null) {
                    mb.addView(chip(c, merging != null ? "اختر الحرف من الأزرار…" : "دمج حرف معه", Ui.ACCENT, () -> {
                        merging = merging == null ? label : null;
                        render();
                    }), Ui.lp(Ui.MATCH, Ui.WRAP));
                } else {
                    mb.addView(chip(c, "فك الدمج «" + m.merged + "»", Ui.DANGER, () -> { d.unmerge(p, label); render(); }), Ui.lp(Ui.MATCH, Ui.WRAP));
                }
                kc.addView(mb);
                kc.addView(note(c, "حرفان في زر واحد، مثل و و ؤ: الحرف المدموج يظهر صغيراً على الزر ويُكتب بالضغط المطوّل، ويختفي زره."));
            }
            String[] popTarget = letters || tab == 5 ? new String[]{p, label}
                    : bottom && "comma".equals(label) ? new String[]{"sym", "comma"} : bottom && "period".equals(label) ? new String[]{"sym", "period"} : null;
            if (popTarget != null) {
                kc.addView(Ui.divider(c));
                popupEditor(kc, "الحروف المنبثقة", d.mod(popTarget[0], popTarget[1]).popup, usualList(popTarget[0], popTarget[1]), "حرف أو رمز أو كلمة", list -> {
                    KeyMod pm = d.mod(popTarget[0], popTarget[1]).copy();
                    pm.popup = list;
                    d.setMod(popTarget[0], popTarget[1], pm);
                });
                kc.addView(note(c, "تضيف أكثر من واحد مرة واحدة بفصلها بمسافة، مثل: ى ئ."));
            }
            if (letters && !m.hidden) {
                kc.addView(Ui.divider(c));
                endLetter(kc, m.end, s -> { KeyMod em = d.mod(p, label).copy(); em.end = s; d.setMod(p, label, em); });
            }
            if ((letters || bottom) && !m.hidden) {
                kc.addView(Ui.divider(c));
                boolean space = bottom && "space".equals(label);
                kc.addView(sliderRow(c, space ? "عرض المسافة" : "عرض الزر", 50, 200, Math.round(m.w * 100), "%", v -> {
                    KeyMod wm = d.mod(p, label).copy();
                    wm.w = v / 100f;
                    d.setMod(p, label, wm);
                }));
                if (bottom) kc.addView(note(c, "الصف يبقى بعرضه: المسافة تأخذ الفرق، وإذا غيّرت عرضها تتقاسم باقي الأزرار ما يبقى."));
            }
            if ((letters || bottom || tab == 5) && !m.hidden) {
                kc.addView(Ui.divider(c));
                looks(kc, p, label);
                kc.addView(Ui.divider(c));
                kc.addView(longPressRow(c, d.mod(p, label).lng, v -> { KeyMod lm = d.mod(p, label).copy(); lm.lng = v; d.setMod(p, label, lm); render(); }));
            }
        }

        /** «الطول» and «حجم الحرف» of a key, and its colours. */
        void looks(LinearLayout kc, String p, String label) {
            Context c = act;
            KeyMod m = d.mod(p, label);
            kc.addView(sliderRow(c, "الطول", Designs.KEYH_MIN, Designs.KEYH_MAX, m.hgt, "%", v -> {
                KeyMod hm = d.mod(p, label).copy(); hm.hgt = v; d.setMod(p, label, hm);
            }));
            kc.addView(sliderRow(c, "حجم الحرف", Designs.TEXT_MIN, Designs.TEXT_MAX, m.ts, "%", v -> {
                KeyMod tm = d.mod(p, label).copy(); tm.ts = v; d.setMod(p, label, tm);
            }));
            kc.addView(note(c, "زر أطول من صفه يطوّل الصف كله، وزر أقصر يظهر أقصر في مكانه."));
            kc.addView(Maker.colorRow(c, "لون الزر", m.bg, col -> { KeyMod cm = d.mod(p, label).copy(); cm.bg = col; d.setMod(p, label, cm); render(); }));
            kc.addView(Maker.colorRow(c, "لون الحرف", m.fg, col -> { KeyMod cm = d.mod(p, label).copy(); cm.fg = col; d.setMod(p, label, cm); render(); }));
        }

        /** Long-press list editor: the list as keys (× removes, long-press and drag reorders), a field to add, date / time,
         *  «كما كان», and «أول ما في الضغط المطوّل يظهر على الزر». list null = the usual list (shown, usual = usualList). */
        void popupEditor(LinearLayout parent, String title, List<String> list, String hint, Consumer<List<String>> onSet) {
            popupEditor(parent, title, list, null, hint, onSet);
        }

        void popupEditor(LinearLayout parent, String title, List<String> list, List<String> usual, String hint, Consumer<List<String>> onSet) {
            Context c = act;
            LinearLayout head = Ui.hbox(c);
            head.setPaddingRelative(dp(c, 18), dp(c, 12), dp(c, 12), dp(c, 2));
            head.addView(Ui.text(c, title, 14, 600, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
            if (list != null && !list.isEmpty()) head.addView(chip(c, "كما كان", Ui.MUTED, () -> { onSet.accept(null); render(); }), wrapM(c, 2));
            parent.addView(head);
            final List<String> cur = new ArrayList<>(list != null ? list : usual != null ? usual : new ArrayList<>());
            if (!cur.isEmpty()) {
                KeyGrid pg = new KeyGrid(c);
                List<List<String>> one = new ArrayList<>();
                one.add(cur);
                pg.set(one, new HashSet<>(), null, KbPages::stampName, true, false, false);
                pg.setContentDescription(title);
                pg.onX = item -> { List<String> n = new ArrayList<>(cur); n.remove(item); onSet.accept(n.isEmpty() ? null : n); render(); };
                pg.onMove = rows -> { onSet.accept(new ArrayList<>(rows.get(0))); render(); };
                parent.addView(pg, Ui.lp(Ui.MATCH, Ui.WRAP));
                parent.addView(note(c, list == null ? "هذه الأحرف المعتادة. احذف (×) أو اضغط مطوّلاً واسحب لترتيبها، وأي تغيير يصير قائمتك."
                        : "اضغط مطوّلاً على حرف واسحبه لترتيبها، و× يحذفه. الأول يظهر أولاً."));
            }
            final String[] typed = {""};
            LinearLayout addRow = Ui.hbox(c);
            addRow.setPadding(dp(c, 12), dp(c, 4), dp(c, 12), dp(c, 4));
            EditText e = field(c, hint, "", false, s2 -> typed[0] = s2);
            addRow.addView(e, Ui.lp(0, Ui.WRAP, 1));
            addRow.addView(chip(c, "+ إضافة", Ui.ACCENT, () -> {
                List<String> add = parsePopup(typed[0]);
                if (add == null) return;
                List<String> n = new ArrayList<>(cur);
                for (String x : add) if (!n.contains(x)) n.add(x);
                onSet.accept(n);
                render();
            }), wrapM(c, 4));
            parent.addView(addRow);
            LinearLayout stamps = Ui.hbox(c);
            stamps.setPadding(dp(c, 14), dp(c, 4), dp(c, 14), dp(c, 6));
            String[][] st = {{Key.STAMP_TIME, "الوقت"}, {Key.STAMP_DATE, "التاريخ"}, {Key.STAMP_HIJRI, "الهجري"}};
            for (String[] sp : st) stamps.addView(chip(c, sp[1], Ui.ACCENT, () -> {
                List<String> n = new ArrayList<>(cur);
                if (!n.contains(sp[0])) n.add(sp[0]);
                onSet.accept(n);
                render();
            }), weight1(c));
            parent.addView(stamps);
            parent.addView(switchRow(c, "أول ما في الضغط المطوّل يظهر على الزر",
                    "لكل زر له ضغط مطوّل خاص: أول حرف أو رمز كتبته فيه يصير التلميح الصغير عليه (غير التاريخ والوقت). رتّبها بالترتيب الذي تريده",
                    Prefs.b(c, "popup_hint", false), v -> Prefs.put(c, "popup_hint", v)));
        }

        /** The usual long-press list of a key (shown before the user changes it). */
        List<String> usualList(String part, String label) {
            String p = null;
            if ("ar".equals(part)) p = Layouts.AR_POP.get(label);
            else if ("en".equals(part)) p = Layouts.EN_POP.get(label);
            else if ("sym".equals(part)) p = Layouts.SYM_POP.get(label);
            if (p == null) return null;
            return new ArrayList<>(Arrays.asList(Layouts.sp(p)));
        }

        void endLetter(LinearLayout parent, String value, Consumer<String> onSet) {
            Context c = act;
            TextView t = Ui.text(c, "حرفه في آخر الكلمة", 14, 600, Ui.TEXT);
            t.setPaddingRelative(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 2));
            parent.addView(t);
            parent.addView(field(c, "مثلاً: ك", value, false, s -> onSet.accept(s.trim().isEmpty() ? null : s.trim())), fieldLp(c));
            parent.addView(note(c, "اختياري. إذا انتهت الكلمة بهذا الزر يتبدّل حرفه بما تكتبه هنا عند المسافة أو علامة الترقيم أو Enter أو اختيار الكلمة من الاقتراحات، مثل ڪ في أول الكلمة ووسطها وك في آخرها. اتركه فارغاً ليبقى الحرف كما هو."));
        }

        /** «أزرار أضفتها»: the keys added to this language, and a field to add one after the selected key. */
        void addedKeys() {
            Context c = act;
            String p = part();
            LinearLayout ac = card(c, dyn, "أزرار أضفتها");
            List<Added> mine = d.addedIn(p);
            for (int i = 0; i < mine.size(); i++) {
                Added a = mine.get(i);
                if (i > 0) ac.addView(Ui.divider(c));
                LinearLayout row = Ui.hbox(c);
                row.setPaddingRelative(dp(c, 18), dp(c, 8), dp(c, 10), dp(c, 2));
                TextView n = Ui.text(c, a.action != null ? Commands.name(a.action) : a.out, 16, 700, Ui.TEXT);
                n.setSingleLine(true);
                row.addView(n, Ui.lp(0, Ui.WRAP, 1));
                row.addView(chip(c, "حذف", Ui.DANGER, () -> { d.added.remove(find(a.id)); render(); }), wrapM(c, 2));
                ac.addView(row);
                popupEditor(ac, "الضغط المطوّل (اختياري)", a.popup, "الضغط المطوّل (اختياري)", list -> { Added x = find(a.id); if (x != null) x.popup = list == null ? new ArrayList<>() : list; });
                if (a.action == null) endLetter(ac, a.end, s -> { Added x = find(a.id); if (x != null) x.end = s; });
            }
            if (!mine.isEmpty()) ac.addView(Ui.divider(c));
            final String[] text = {""};
            EditText f = field(c, "مثلاً: ﷺ أو .com أو إن شاء الله", "", false, s -> text[0] = s);
            LinearLayout.LayoutParams fl = fieldLp(c);
            fl.topMargin = dp(c, 12);
            ac.addView(f, fl);
            String after = sel != null && contains(rows(), sel) ? sel : null;
            LinearLayout bb = box(c, 16, 8);
            TextView add = Ui.textButton(c, after != null ? "إضافة بعد «" + after + "»" : "إضافة زر", Ui.ACCENT, v -> {
                String s = text[0].trim();
                if (s.isEmpty()) return;
                List<List<String>> rows = rows();
                Added a = new Added();
                a.id = "k" + Long.toString(System.currentTimeMillis(), 36);
                a.part = p;
                a.out = s;
                a.row = 0;
                if (after != null) { for (int r = 0; r < rows.size(); r++) if (rows.get(r).contains(after)) a.row = r; a.after = after; }
                else { List<String> r0 = rows.get(0); a.after = r0.isEmpty() ? null : r0.get(r0.size() - 1); }
                d.added.add(a);
                render();
            });
            add.setBackground(Ui.round(Ui.alpha(Ui.ACCENT, 0.12f), dp(c, 22)));
            bb.addView(add, Ui.lp(Ui.MATCH, Ui.WRAP));
            ac.addView(bb);
            ac.addView(note(c, "زر جديد يكتب حرفاً أو رمزاً أو كلمة. اختر زراً من الكيبورد فوق ليُضاف بعده، وإلا يُضاف آخر الصف الأول."));
        }

        Added find(String id) { for (Added a : d.added) if (a.id.equals(id)) return a; return null; }

        /** «خيارات متقدمة»: letters per row, uniform size, key size. */
        void advanced() {
            Context c = act;
            LinearLayout ac = card(c, dyn, null);
            LinearLayout head = Ui.hbox(c);
            head.setPaddingRelative(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
            head.addView(Ui.text(c, "خيارات متقدمة", 15, 500, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
            head.addView(Ui.text(c, advanced ? "˄" : "˅", 18, 600, Ui.MUTED));
            head.setContentDescription("خيارات متقدمة");
            Ui.pressable(head, 0.99f);
            head.setOnClickListener(v -> { advanced = !advanced; render(); });
            ac.addView(head);
            if (!advanced) return;
            ac.addView(Ui.divider(c));
            List<List<String>> rows = rows();
            for (int i = 0; i < rows.size(); i++) {
                final int r = i;
                LinearLayout row = Ui.hbox(c);
                row.setPaddingRelative(dp(c, 18), dp(c, 6), dp(c, 12), dp(c, 6));
                String rn = i < ROW_NAMES.length ? ROW_NAMES[i] : "الصف " + (i + 1);
                row.addView(Ui.text(c, rn + " (" + rows.get(i).size() + ")", 15, 500, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
                List<List<String>> minus = r < rows.size() - 1 ? moveBetween(r, r + 1, rows) : null;
                List<List<String>> plus = r < rows.size() - 1 ? moveBetween(r + 1, r, rows) : null;
                TextView mb = chip(c, "−", Ui.ACCENT, minus == null ? null : () -> { setRows(minus); render(); });
                mb.setAlpha(minus == null ? 0.35f : 1f);
                TextView pb = chip(c, "+", Ui.ACCENT, plus == null ? null : () -> { setRows(plus); render(); });
                pb.setAlpha(plus == null ? 0.35f : 1f);
                row.addView(mb, wrapM(c, 3));
                row.addView(pb, wrapM(c, 3));
                if (tab == 0 && rows.size() > Designs.AR_ROWS_MIN) row.addView(chip(c, "حذف الصف", Ui.DANGER, () -> { removeRow(r); render(); }), wrapM(c, 3));
                ac.addView(row);
            }
            ac.addView(note(c, "− ينقل آخر حرف في الصف إلى الصف الذي يليه، و+ يرجعه. بعدها اسحب الحرف للمكان الذي تريده."
                    + (tab == 0 ? " «حذف الصف» ينقل حروفه إلى الصف الذي قبله، و«+ إضافة صف» تحت الأزرار يضيف صفاً فارغاً تسحب إليه الحروف." : "")));
            ac.addView(Ui.divider(c));
            ac.addView(switchRow(c, "حجم موحّد للحروف", "كل الأزرار بنفس الحجم مهما اختلف عدد الحروف في الصف، والصفوف الأقصر في المنتصف", d.uniform, v -> { d.uniform = v; render(); }));
            if (d.uniform) ac.addView(sliderRow(c, "حجم الأزرار", 70, 100, Math.min(100, d.keyScale), "%", v -> d.keyScale = v));
        }

        /** Removes Arabic row r: its letters (and added keys) go to the row before it (or the next one for the first row). */
        void removeRow(int r) {
            List<List<String>> rows = Designs.rowsCopy(d.ar);
            if (rows.size() <= Designs.AR_ROWS_MIN || r < 0 || r >= rows.size()) return;
            List<String> gone = rows.remove(r);
            int into = r > 0 ? r - 1 : 0;
            if (r > 0) rows.get(into).addAll(gone); else rows.get(into).addAll(0, gone);
            for (Added a : d.added) if ("ar".equals(a.part)) { if (a.row == r) a.row = into; else if (a.row > r) a.row--; }
            d.ar = rows;
        }

        /** Moves the last letter of row from to the start of the next row, or the first letter back (null when not possible). */
        List<List<String>> moveBetween(int from, int to, List<List<String>> rows) {
            if (rows.get(from).size() <= (tab == 0 ? 0 : 3) || rows.get(to).size() >= 14) return null;
            List<List<String>> l = Designs.rowsCopy(rows);
            if (to > from) l.get(to).add(0, l.get(from).remove(l.get(from).size() - 1));
            else l.get(to).add(l.get(from).remove(0));
            return l;
        }

        /** «ارتفاع الصفوف»: 5 sliders (60–160 %), «كل الصفوف كالعادة». */
        void rowHeights() {
            Context c = act;
            LinearLayout rc = card(c, dyn, "ارتفاع الصفوف");
            String[] names = {"صف الأرقام", "الصف الأول", "الصف الثاني", "الصف الثالث", "الصف السفلي"};
            for (int i = 0; i < 5; i++) {
                final int idx = i;
                if (i > 0) rc.addView(Ui.divider(c));
                rc.addView(sliderRow(c, names[i], Designs.ROWH_MIN, Designs.ROWH_MAX, d.rowH.get(i), "%", v -> { d.rowH.set(idx, v); render(); }));
            }
            boolean same = true;
            for (int v : d.rowH) if (v != 100) same = false;
            if (!same) {
                rc.addView(Ui.divider(c));
                LinearLayout b = box(c, 14, 10);
                b.addView(chip(c, "كل الصفوف كالعادة", Ui.ACCENT, () -> { for (int i = 0; i < 5; i++) d.rowH.set(i, 100); render(); }), Ui.lp(Ui.MATCH, Ui.WRAP));
                rc.addView(b);
            }
            dyn.addView(note(c, "صف الأحرف أو الرموز أطول أو أقصر وحده، والكيبورد يطول أو يقصر معه. يُحفظ مع التصميم."));
        }
    }

    /** «الضغط المطوّل»: the long-press list, or a command (copy, paste, cut, select all, select word, number pad, symbols, others). */
    static View longPressRow(Context c, String lng, Consumer<String> onSet) {
        return Maker.navRow(c, "الضغط المطوّل", lng == null ? "الحروف المنبثقة" : Commands.name(lng), () -> {
            List<String> labels = new ArrayList<>();
            List<String> values = new ArrayList<>();
            labels.add("الحروف المنبثقة"); values.add(null);
            for (String id : Commands.LONG_PRESS) { labels.add(Commands.name(id)); values.add(id); }
            labels.add("أوامر أخرى…"); values.add("\u0003more");
            Sheets.pick(c, "الضغط المطوّل", labels.toArray(new String[0]), Math.max(0, values.indexOf(lng)), i -> {
                String v = values.get(i);
                if (!"\u0003more".equals(v)) { onSet.accept(v); return; }
                List<String> ids = Commands.ids();
                String[] names = new String[ids.size()];
                for (int k = 0; k < ids.size(); k++) names[k] = Commands.name(ids.get(k));
                Sheets.pick(c, "أوامر أخرى", names, ids.indexOf(lng), j -> onSet.accept(ids.get(j)));
            });
        });
    }

    static String stampName(String s) {
        if (Key.STAMP_TIME.equals(s)) return "[الوقت]";
        if (Key.STAMP_DATE.equals(s)) return "[التاريخ]";
        if (Key.STAMP_HIJRI.equals(s)) return "[الهجري]";
        return s;
    }

    static List<String> showStamps(List<String> l) {
        List<String> o = new ArrayList<>();
        for (String s : l) o.add(stampName(s));
        return o;
    }

    /** Text of the long-press field → list (space separated, or one per line when there are new lines); empty → null (usual list). */
    static List<String> parsePopup(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        String[] parts = s.contains("\n") ? s.split("\n") : s.trim().split("\\s+");
        List<String> l = new ArrayList<>();
        for (String p : parts) {
            p = p.trim();
            if (p.isEmpty()) continue;
            if ("[الوقت]".equals(p)) p = Key.STAMP_TIME;
            else if ("[التاريخ]".equals(p)) p = Key.STAMP_DATE;
            else if ("[الهجري]".equals(p)) p = Key.STAMP_HIJRI;
            if (!l.contains(p)) l.add(p);
        }
        return l.isEmpty() ? null : l;
    }

    // ================================================================== key grid (tap, ×, long-press drag)
    interface Labeler { String label(String s); }

    static final class KeyGrid extends View {
        List<List<String>> rows = new ArrayList<>();
        Set<String> hidden = new HashSet<>();
        String selected;
        Labeler labeler = s -> s;
        boolean xBadges, rtl, merging;
        Consumer<String> onTap, onX;
        Consumer<List<List<String>>> onMove;
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** Laid-out chips: row, index, rect. */
        final List<Object[]> cells = new ArrayList<>();
        final float d;
        float chipW, chipH, gap;
        int dragRow = -1, dragIdx = -1;
        float dragX, dragY, downX, downY;
        boolean dragging;
        /** Where the dragged key would land: the nearest cell and which side of it. */
        Object[] dropCell;
        boolean dropAfter;
        /** Text of the place shown for an empty row. */
        String emptyText = "اسحب حرفاً إلى هنا";
        final Handler h = new Handler(Looper.getMainLooper());
        Runnable lp;

        KeyGrid(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            text.setTextAlign(Paint.Align.CENTER);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(1.5f * d);
            setContentDescription("أزرار التصميم");
        }

        void set(List<List<String>> rows, Set<String> hidden, String selected, Labeler lab, boolean x, boolean rtl, boolean merging) {
            this.rows = Designs.rowsCopy(rows);
            this.hidden = hidden;
            this.selected = selected;
            this.labeler = lab;
            this.xBadges = x;
            this.rtl = rtl;
            this.merging = merging;
            requestLayout();
            invalidate();
        }

        int perLine(int w) {
            int max = 0;
            for (List<String> r : rows) max = Math.max(max, r.size());
            float minW = (rtl ? 72 : 20) * d;
            return Math.max(1, Math.min(max, (int) ((w - 16 * d) / (minW + (rtl ? 6 : 4) * d))));
        }

        void layoutCells(int w) {
            cells.clear();
            gap = (rtl ? 6 : 4) * d;
            chipH = 44 * d;
            int per = perLine(w);
            chipW = Math.min(rtl ? 120 * d : 56 * d, (w - 16 * d - gap * (per - 1)) / per);
            float y = 10 * d;
            for (int r = 0; r < rows.size(); r++) {
                List<String> row = rows.get(r);
                if (row.isEmpty()) {
                    // an empty row: one wide place to drop letters into
                    cells.add(new Object[]{r, -1, new RectF(8 * d, y, w - 8 * d, y + chipH)});
                    y += chipH + gap + 4 * d;
                    continue;
                }
                for (int start = 0; start < Math.max(1, row.size()); start += per) {
                    int n = Math.min(per, row.size() - start);
                    float total = n * chipW + Math.max(0, n - 1) * gap;
                    float x0 = (w - total) / 2f;
                    for (int i = 0; i < n; i++) {
                        int pos = rtl ? n - 1 - i : i;
                        float x = x0 + pos * (chipW + gap);
                        cells.add(new Object[]{r, start + i, new RectF(x, y, x + chipW, y + chipH)});
                    }
                    y += chipH + gap;
                }
                y += 4 * d;
            }
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            if (w <= 0) w = getResources().getDisplayMetrics().widthPixels - (int) (32 * d);
            layoutCells(w);
            float bottom = 10 * d;
            for (Object[] c : cells) bottom = Math.max(bottom, ((RectF) c[2]).bottom);
            setMeasuredDimension(w, (int) (bottom + 12 * d));
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { layoutCells(w); }

        @Override protected void onDraw(Canvas c) {
            for (Object[] cell : cells) {
                int r = (int) cell[0], i = (int) cell[1];
                if (i < 0) { drawEmpty(c, (RectF) cell[2], dragging && cell == dropCell); continue; }
                if (r == dragRow && i == dragIdx && dragging) continue;
                drawChip(c, rows.get(r).get(i), (RectF) cell[2], 1f);
            }
            if (dragging && dropCell != null && (int) dropCell[1] >= 0) {
                // the drop target: outlined, with a bar on the side where the key goes
                RectF t = (RectF) dropCell[2];
                float rad = 12 * d;
                fill.setColor(Ui.alpha(Ui.ACCENT, 0.16f));
                c.drawRoundRect(t, rad, rad, fill);
                line.setColor(Ui.ACCENT);
                line.setStrokeWidth(2 * d);
                line.setPathEffect(new DashPathEffect(new float[]{5 * d, 3 * d}, 0));
                c.drawRoundRect(t, rad, rad, line);
                line.setPathEffect(null);
                line.setStrokeWidth(1.5f * d);
                boolean right = rtl != dropAfter;
                float bx = right ? t.right + gap / 2f : t.left - gap / 2f;
                fill.setColor(Ui.ACCENT);
                c.drawRoundRect(new RectF(bx - 1.5f * d, t.top + 4 * d, bx + 1.5f * d, t.bottom - 4 * d), 2 * d, 2 * d, fill);
            }
            if (dragging && dragRow >= 0) {
                RectF rr = new RectF(dragX - chipW / 2, dragY - chipH / 2, dragX + chipW / 2, dragY + chipH / 2);
                drawChip(c, rows.get(dragRow).get(dragIdx), rr, 1.08f);
            }
        }

        void drawChip(Canvas c, String s, RectF r, float scale) {
            boolean hid = hidden.contains(s);
            boolean sel = s.equals(selected);
            int save = c.save();
            c.scale(scale, scale, r.centerX(), r.centerY());
            float rad = 12 * d;
            fill.setColor(sel ? Ui.ACCENT : Ui.ink(hid ? 0.03f : 0.08f));
            c.drawRoundRect(r, rad, rad, fill);
            if (hid) {
                line.setColor(Ui.ink(0.25f));
                line.setPathEffect(new DashPathEffect(new float[]{5 * d, 4 * d}, 0));
                c.drawRoundRect(r, rad, rad, line);
                line.setPathEffect(null);
            }
            String lab = labeler.label(s);
            float ts = (lab.length() <= 2 ? 19 : lab.length() <= 4 ? 14 : 12) * d;
            text.setTextSize(ts);
            while (text.measureText(lab) > r.width() - 8 * d && ts > 8 * d) { ts *= 0.9f; text.setTextSize(ts); }
            text.setColor(sel ? 0xFFFFFFFF : hid ? Ui.ink(0.35f) : Ui.TEXT);
            c.drawText(lab, r.centerX(), r.centerY() - (text.ascent() + text.descent()) / 2f, text);
            if (xBadges && !hid) {
                float bx = r.left + 7 * d, by = r.top + 7 * d;
                fill.setColor(sel ? 0x55FFFFFF : Ui.ink(0.18f));
                c.drawCircle(bx, by, 6.5f * d, fill);
                line.setColor(sel ? 0xFFFFFFFF : Ui.TEXT);
                float k = 2.6f * d;
                c.drawLine(bx - k, by - k, bx + k, by + k, line);
                c.drawLine(bx - k, by + k, bx + k, by - k, line);
            }
            c.restoreToCount(save);
        }

        void drawEmpty(Canvas c, RectF r, boolean target) {
            float rad = 10 * d;
            fill.setColor(target ? Ui.alpha(Ui.ACCENT, 0.16f) : Ui.ink(0.03f));
            c.drawRoundRect(r, rad, rad, fill);
            line.setColor(target ? Ui.ACCENT : Ui.ink(0.3f));
            line.setPathEffect(new DashPathEffect(new float[]{5 * d, 4 * d}, 0));
            c.drawRoundRect(r, rad, rad, line);
            line.setPathEffect(null);
            text.setTextSize(12 * d);
            text.setColor(target ? Ui.ACCENT : Ui.MUTED);
            c.drawText(emptyText, r.centerX(), r.centerY() - (text.ascent() + text.descent()) / 2f, text);
        }

        /** Nearest cell to (x, y) and whether the key goes after it. */
        Object[] nearest(float x, float y) {
            Object[] best = null;
            double bd = Double.MAX_VALUE;
            for (Object[] cell : cells) {
                RectF r = (RectF) cell[2];
                if ((int) cell[1] < 0 && r.contains(x, y)) return cell;
                if ((int) cell[0] == dragRow && (int) cell[1] == dragIdx) continue;
                double dd = Math.hypot(r.centerX() - x, (r.centerY() - y) * 1.6);
                if (dd < bd) { bd = dd; best = cell; }
            }
            if (best != null && (int) best[1] >= 0) {
                RectF br = (RectF) best[2];
                dropAfter = rtl ? x < br.centerX() : x > br.centerX();
            }
            return best;
        }

        Object[] hit(float x, float y) {
            for (Object[] cell : cells) if (((RectF) cell[2]).contains(x, y)) return cell;
            return null;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    downX = e.getX(); downY = e.getY();
                    Object[] cell = hit(downX, downY);
                    if (cell != null && (int) cell[1] < 0) cell = null;
                    dragRow = cell == null ? -1 : (int) cell[0];
                    dragIdx = cell == null ? -1 : (int) cell[1];
                    dropCell = null;
                    dragging = false;
                    if (cell != null && onMove != null && !merging) {
                        lp = () -> {
                            dragging = true;
                            dragX = downX; dragY = downY;
                            dropCell = nearest(dragX, dragY);
                            getParent().requestDisallowInterceptTouchEvent(true);
                            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            invalidate();
                        };
                        h.postDelayed(lp, ViewConfiguration.getLongPressTimeout());
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE:
                    if (dragging) { dragX = e.getX(); dragY = e.getY(); dropCell = nearest(dragX, dragY); invalidate(); }
                    else if (Math.hypot(e.getX() - downX, e.getY() - downY) > 10 * d && lp != null) { h.removeCallbacks(lp); lp = null; }
                    return true;
                case MotionEvent.ACTION_UP: {
                    if (lp != null) h.removeCallbacks(lp);
                    lp = null;
                    if (dragging) { drop(e.getX(), e.getY()); dragging = false; invalidate(); return true; }
                    Object[] cell = hit(e.getX(), e.getY());
                    if (cell != null && (int) cell[1] < 0) cell = null;
                    if (cell != null && Math.hypot(e.getX() - downX, e.getY() - downY) < 12 * d) {
                        String s = rows.get((int) cell[0]).get((int) cell[1]);
                        RectF r = (RectF) cell[2];
                        if (xBadges && !hidden.contains(s) && e.getX() < r.left + 18 * d && e.getY() < r.top + 18 * d && onX != null) onX.accept(s);
                        else if (onTap != null) onTap.accept(s);
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    if (lp != null) h.removeCallbacks(lp);
                    lp = null;
                    dragging = false;
                    dropCell = null;
                    invalidate();
                    return true;
                default: return true;
            }
        }

        /** Drops the dragged key before / after the nearest key (or into an empty row). */
        void drop(float x, float y) {
            if (dragRow < 0) return;
            Object[] best = nearest(x, y);
            dropCell = null;
            if (best == null) return;
            int tr = (int) best[0], ti = (int) best[1];
            boolean afterIt = dropAfter;
            List<List<String>> l = Designs.rowsCopy(rows);
            String s = l.get(dragRow).remove(dragIdx);
            int at;
            if (ti < 0) at = 0;
            else {
                if (tr == dragRow && ti > dragIdx) ti--;
                at = Math.max(0, Math.min(l.get(tr).size(), ti + (afterIt ? 1 : 0)));
            }
            l.get(tr).add(at, s);
            if (onMove != null) onMove.accept(l);
        }
    }

    // ================================================================== keyboard maker («صانع الكيبورد»)
    static void maker(Page p) {
        if (editing == null) { editing = Designs.byId(p.act, usedId(p.act)).copy(); editing.id = ""; editing.name = ""; editingId = ""; }
        p.fullView(new Maker(p.act));
    }

    /** Palette groups: title, items (text items are written by the key; «cmd:» items are commands). */
    static String[][] palette() {
        List<String> cmds = new ArrayList<>();
        for (String id : Commands.ids()) if (!id.startsWith("t:")) cmds.add("cmd:" + id);
        List<String> tools = new ArrayList<>();
        for (String t : Tools.IDS) tools.add("cmd:t:" + t);
        return new String[][]{
                {"الأدوات", String.join("\u0002", tools)},
                {"الرموز", "@ # $ _ & - + ( ) / * \" ' : ; ! ? ~ ` | • √ π ÷ × § ∆ £ € ¥ ¢ ^ ° = { } \\ % © ® ™ ✓ [ ] < > « » ، ؛ ؟ … ٪ ﷺ".replace(' ', '\u0002')},
                {"الأرقام", "1 2 3 4 5 6 7 8 9 0 ١ ٢ ٣ ٤ ٥ ٦ ٧ ٨ ٩ ٠ ½ ¼ ¾ ² ³".replace(' ', '\u0002')},
                {"العربية", "ض ص ث ق ف غ ع ه خ ح ج ش س ي ب ل ا ت ن م ك ط ذ ء ؤ ر ى ة و ز ظ د ئ لا أ إ آ ٱ گ ک پ چ ڤ ژ ڨ ڠ ی ێ ە ھ ۆ ڵ ڕ ڪ َ ُ ِ ْ ّ ً ٌ ٍ ـ".replace(' ', '\u0002')},
                {"اللغات", "a b c d e f g h i j k l m n o p q r s t u v w x y z é è ê ç à ñ ü ö ä ß ğ ş ı ø å й ц у к е н г ш щ з".replace(' ', '\u0002')},
                {"إيموجي", "😂 ❤️ 👍 😍 🙏 😭 🔥 😊 🌹 🤣 ✨ 💯 🎉 👏 🤲 😘 🥰 😅 🤔 😎".replace(' ', '\u0002')},
                {"وجوه", "😀 😃 😄 😁 😆 🙂 😉 😇 🥲 😋 😜 🤪 😏 😒 🙄 😔 😢 😡 🤯 😴".replace(' ', '\u0002')},
                {"قلوب ونجوم", "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 💖 💕 ⭐ 🌟 ✨ 💫 ☀️ 🌙".replace(' ', '\u0002')},
                {"ويب", ".com .net .org .sa .io www. https:// @gmail.com @hotmail.com".replace(' ', '\u0002')},
                {"عبارات", "إن شاء الله\u0002الحمد لله\u0002ما شاء الله\u0002السلام عليكم\u0002جزاك الله خير\u0002صلى الله عليه وسلم\u0002بسم الله"},
                {"الأوامر", String.join("\u0002", cmds)}};
    }

    static String itemLabel(String item) { return item.startsWith("cmd:") ? Commands.label(item.substring(4)) : item; }

    static final class Maker extends LinearLayout {
        final Activity act;
        Design d;
        final Design start;
        final List<String> undo = new ArrayList<>(), redo = new ArrayList<>();
        final KeyView kv;
        final LinearLayout panel;
        int tab, group;
        Key selKey;
        String selId, lang;
        String name;

        Maker(Activity a) {
            super(a);
            act = a;
            d = editing;
            start = d.copy();
            name = d.name;
            setOrientation(VERTICAL);
            Context c = a;
            List<String> langs = Langs.enabled(a);
            lang = langs.contains("ar") ? "ar" : langs.get(0);
            // top actions
            LinearLayout top = Ui.hbox(c);
            top.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
            top.addView(chip(c, "تراجع", Ui.ACCENT, this::doUndo), weight1(c));
            top.addView(chip(c, "إعادة", Ui.ACCENT, this::doRedo), weight1(c));
            top.addView(chip(c, "حفظ", Ui.SUCCESS, this::saveDialog), weight1(c));
            top.addView(chip(c, "رجوع", Ui.MUTED, this::exit), weight1(c));
            addView(top);
            // live keyboard
            FrameLayout frame = new FrameLayout(c) {
                @Override public boolean onInterceptTouchEvent(MotionEvent e) { return true; }
                @Override public boolean onTouchEvent(MotionEvent e) { return touch(this, e); }
                @Override protected void dispatchDraw(Canvas cv) { super.dispatchDraw(cv); drawDrag(cv); }
            };
            kv = new KeyView(c);
            kv.previewMode = true;
            kv.gesture = false;
            kv.keyPopup = false;
            kv.deleteSwipe = false;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(16 * getResources().getDisplayMetrics().density);
            frame.setBackground(bg);
            frame.setClipToOutline(true);
            frame.addView(kv, new FrameLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams fl = Ui.lp(Ui.MATCH, Ui.WRAP);
            fl.setMargins(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
            addView(frame, fl);
            // language chips
            if (langs.size() > 1) {
                LinearLayout lr = Ui.hbox(c);
                lr.setPadding(dp(c, 12), 0, dp(c, 12), 0);
                for (String code : langs) if ("ar".equals(code) || "en".equals(code))
                    lr.addView(chip(c, Langs.name(code), Ui.ACCENT, () -> { lang = code; selKey = null; selId = null; refresh(); }), wrapM(c, 3));
                addView(lr);
            }
            panel = Ui.vbox(c);
            addView(panel, Ui.lp(Ui.MATCH, Ui.WRAP));
            refresh();
        }

        // ---- drag a letter on the live keyboard (long press, then drag; the key it lands on is outlined)
        final Handler dh = new Handler(Looper.getMainLooper());
        Runnable dragStart;
        Key dragKey, dropKey;
        boolean dragging, dropAfter;
        float fx, fy, sx, sy;
        final Paint dragPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Key keyAt(View frame, float x, float y) { return kv.keyAt(x - kv.getLeft(), y - kv.getTop() - kv.yOffset()); }

        /** Letters (ar / en rows) and added keys of those rows can be dragged. */
        boolean draggable(Key k) {
            if (k == null || k.id == null) return false;
            if (k.added) { Added a = added(k.id); return a != null && ("ar".equals(a.part) || "en".equals(a.part)); }
            String[] r = ref(k.id);
            if (r == null || !("ar".equals(r[0]) || "en".equals(r[0]))) return false;
            List<List<String>> rows = "en".equals(r[0]) ? d.en : d.ar;
            for (List<String> row : rows) if (row.contains(r[1])) return true;
            return false;
        }

        boolean touch(View frame, MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    sx = x; sy = y; fx = x; fy = y;
                    dragging = false;
                    dropKey = null;
                    dragKey = keyAt(frame, x, y);
                    if (draggable(dragKey)) {
                        dragStart = () -> {
                            dragging = true;
                            frame.getParent().requestDisallowInterceptTouchEvent(true);
                            frame.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            frame.invalidate();
                        };
                        dh.postDelayed(dragStart, ViewConfiguration.getLongPressTimeout());
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE:
                    fx = x; fy = y;
                    if (dragging) {
                        Key t = keyAt(frame, x, y);
                        dropKey = t != null && t != dragKey && t.type != Key.SPACER ? t : null;
                        if (dropKey != null) dropAfter = x - kv.getLeft() > dropKey.slot.centerX();
                        frame.invalidate();
                    } else if (Math.hypot(x - sx, y - sy) > 12 * getResources().getDisplayMetrics().density && dragStart != null) {
                        dh.removeCallbacks(dragStart);
                        dragStart = null;
                    }
                    return true;
                case MotionEvent.ACTION_UP: {
                    if (dragStart != null) dh.removeCallbacks(dragStart);
                    dragStart = null;
                    if (dragging) {
                        dragging = false;
                        if (dropKey != null) moveKey(dragKey, dropKey, dropAfter);
                        dropKey = null;
                        frame.invalidate();
                        return true;
                    }
                    Key k = keyAt(frame, x, y);
                    if (k != null && k.type != Key.SPACER) select(k);
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    if (dragStart != null) dh.removeCallbacks(dragStart);
                    dragStart = null;
                    dragging = false;
                    dropKey = null;
                    frame.invalidate();
                    return true;
                default: return true;
            }
        }

        void drawDrag(Canvas cv) {
            if (!dragging || dragKey == null) return;
            float dd = getResources().getDisplayMetrics().density;
            float ox = kv.getLeft(), oy = kv.getTop() + kv.yOffset();
            if (dropKey != null) {
                RectF t = new RectF(dropKey.vis);
                t.offset(ox, oy);
                dragPaint.setStyle(Paint.Style.FILL);
                dragPaint.setColor(Ui.alpha(Ui.ACCENT, 0.22f));
                cv.drawRoundRect(t, 8 * dd, 8 * dd, dragPaint);
                dragPaint.setStyle(Paint.Style.STROKE);
                dragPaint.setStrokeWidth(2.5f * dd);
                dragPaint.setColor(Ui.ACCENT);
                cv.drawRoundRect(t, 8 * dd, 8 * dd, dragPaint);
                float bx = dropAfter ? t.right + 1.5f * dd : t.left - 1.5f * dd;
                dragPaint.setStyle(Paint.Style.FILL);
                cv.drawRect(bx - 1.5f * dd, t.top, bx + 1.5f * dd, t.bottom, dragPaint);
            }
            float w = Math.max(44 * dd, dragKey.vis.width() * 1.15f), h = Math.max(48 * dd, dragKey.vis.height() * 1.15f);
            RectF f = new RectF(fx - w / 2, fy - h - 12 * dd, fx + w / 2, fy - 12 * dd);
            dragPaint.setStyle(Paint.Style.FILL);
            dragPaint.setColor(Ui.ACCENT);
            cv.drawRoundRect(f, 10 * dd, 10 * dd, dragPaint);
            dragPaint.setColor(0xFFFFFFFF);
            dragPaint.setTextAlign(Paint.Align.CENTER);
            dragPaint.setTextSize(22 * dd);
            String lab = dragKey.label == null ? "" : dragKey.label;
            cv.drawText(lab, f.centerX(), f.centerY() - (dragPaint.ascent() + dragPaint.descent()) / 2f, dragPaint);
        }

        /** Moves a dragged letter (or added key) before / after the key it was dropped on, in any letter row of the same language;
         *  dropped on ⌫ it goes to the end of the last row. */
        void moveKey(Key from, Key to, boolean after) {
            String[] fr = from.added ? null : ref(from.id);
            Added fa = from.added ? added(from.id) : null;
            String part = fa != null ? fa.part : fr[0];
            List<List<String>> rows = Designs.rowsCopy("en".equals(part) ? d.en : d.ar);
            // where it lands: row index + the label it goes after (null = row start)
            int row = -1;
            String afterLabel = null;
            boolean toDelete = to.type == Key.DEL;
            String[] tr = to.added ? null : ref(to.id);
            Added ta = to.added ? added(to.id) : null;
            String toLabel = null;
            if (toDelete) row = rows.size() - 1;
            else if (ta != null && part.equals(ta.part)) { row = ta.row; toLabel = null; afterLabel = ta.after; }
            else if (tr != null && part.equals(tr[0])) {
                for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(tr[1])) row = i;
                toLabel = tr[1];
            }
            if (row < 0) { toast(act, "اسحب الحرف إلى صفوف حروف نفس اللغة"); return; }
            push();
            if (fa != null) {
                Added a = added(from.id);
                a.row = row;
                if (toDelete) { List<String> last = rows.get(row); a.after = last.isEmpty() ? null : last.get(last.size() - 1); }
                else if (toLabel != null) {
                    int i = rows.get(row).indexOf(toLabel);
                    a.after = after ? toLabel : i > 0 ? rows.get(row).get(i - 1) : null;
                } else a.after = afterLabel;
            } else {
                String s = fr[1];
                for (List<String> r : rows) r.remove(s);
                List<String> target = rows.get(row);
                int at;
                if (toDelete) at = target.size();
                else if (toLabel != null) at = Math.max(0, target.indexOf(toLabel)) + (after ? 1 : 0);
                else at = afterLabel == null ? 0 : target.indexOf(afterLabel) + 1;
                target.add(Math.max(0, Math.min(target.size(), at)), s);
                if ("en".equals(part)) d.en = rows; else d.ar = rows;
            }
            refresh();
        }

        void push() { undo.add(d.toJson().toString()); if (undo.size() > 60) undo.remove(0); redo.clear(); }

        void doUndo() {
            if (undo.isEmpty()) return;
            redo.add(d.toJson().toString());
            d = Design.fromJson(json(undo.remove(undo.size() - 1)));
            editing = d;
            refresh();
        }

        void doRedo() {
            if (redo.isEmpty()) return;
            undo.add(d.toJson().toString());
            d = Design.fromJson(json(redo.remove(redo.size() - 1)));
            editing = d;
            refresh();
        }

        static org.json.JSONObject json(String s) { try { return new org.json.JSONObject(s); } catch (Exception e) { return new org.json.JSONObject(); } }

        boolean dirty() { return !d.toJson().toString().equals(start.toJson().toString()); }

        void exit() {
            if (!dirty()) { act.onBackPressed(); return; }
            Pages.confirmDanger(act, "الخروج بدون حفظ؟", "ستضيع التغييرات التي لم تحفظها.", "خروج", act::onBackPressed);
        }

        void saveDialog() {
            Sheets.input(act, "حفظ", "اسم التصميم", name, "حفظ", s -> {
                if (s == null || s.trim().isEmpty()) { toast(act, "اكتب اسماً للتصميم."); return; }
                name = s.trim();
                saveEditing(act, d, name, editingId.isEmpty());
                start.keys.clear();
                act.onBackPressed();
            });
        }

        KLayout layout() {
            Layouts.Cfg cfg = new Layouts.Cfg();
            cfg.lang = lang;
            cfg.design = d;
            cfg.numberRow = Prefs.b(act, "number_row", true);
            cfg.letterDigits = Prefs.b(act, "letter_digits", true);
            cfg.emojiKey = Prefs.b(act, "emoji_key", true);
            cfg.tashkeelKey = Prefs.b(act, "tashkeel_key", false);
            cfg.iosLayout = Prefs.b(act, "ios_layout", false);
            cfg.arDigits = Prefs.b(act, "ar_digits", false);
            cfg.smallDelete = Prefs.b(act, "small_delete", false);
            cfg.deleteGap = Prefs.i(act, "delete_gap", 15) / 100f;
            cfg.pcDhalLetters = Prefs.b(act, "pc_dhal_letters", false);
            cfg.popupHint = Prefs.b(act, "popup_hint", false);
            cfg.symbolHints = Prefs.b(act, "symbol_hints", true);
            cfg.rowDigitsSwitch = Prefs.b(act, "row_digits_switch", false);
            return Layouts.build(cfg);
        }

        void refresh() {
            KTheme t = KTheme.current(act);
            View fr = (View) kv.getParent();
            if (fr != null && fr.getBackground() instanceof GradientDrawable) ((GradientDrawable) fr.getBackground()).setColor(t.bg);
            kv.setTheme(t);
            KLayout l = layout();
            kv.spaceLabel = Langs.name(lang);
            kv.setLayout(l, null, 0);
            selKey = null;
            if (selId != null) for (KLayout.Row r : l.rows) for (Key k : r.keys) if (selId.equals(k.id)) { selKey = k; k.press = 1f; }
            kv.invalidate();
            renderPanel();
        }

        void select(Key k) {
            selId = k.id;
            refresh();
        }

        /** Design part + label of a key id ("ar:ض", "bottom:space", "+:k1"). */
        String[] ref(String id) {
            if (id == null) return null;
            int i = id.indexOf(':');
            if (i <= 0) return null;
            return new String[]{id.substring(0, i), id.substring(i + 1)};
        }

        Added added(String id) { for (Added a : d.added) if (("+:" + a.id).equals(id)) return a; return null; }

        void renderPanel() {
            Context c = act;
            panel.removeAllViews();
            Widgets.Segmented seg = new Widgets.Segmented(c, new String[]{"اللوحة", "الصفوف", "المحذوفة (" + hiddenCount() + ")"}, tab);
            seg.setListener(i -> { tab = i; renderPanel(); });
            LinearLayout.LayoutParams sl = Ui.lp(Ui.MATCH, Ui.WRAP);
            sl.setMargins(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 6));
            panel.addView(seg, sl);
            if (tab == 0) {
                if (selKey != null) properties();
                paletteCard();
                panel.addView(note(c, "اضغط على زر في الكيبورد لتعدّله، ثم اختر عنصراً من اللوحة ليوضع على الزر، أو اضغطه مطوّلاً ليصير زراً جديداً بجانبه. "
                        + "لنقل حرف: اضغطه مطوّلاً في الكيبورد واسحبه فوق الزر الذي تريده في أي صف."));
                longPressFile();
            } else if (tab == 1) rowsCard();
            else deletedCard();
        }

        int hiddenCount() {
            int n = 0;
            for (java.util.Map.Entry<String, KeyMod> e : d.keys.entrySet()) if (e.getValue().hidden) n++;
            return n;
        }

        /** «خصائص الزر «X»». */
        void properties() {
            Context c = act;
            String[] r = ref(selId);
            Key k = selKey;
            String title = k.type == Key.CHAR ? k.label : k.testName();
            LinearLayout pc = card(c, panel, "خصائص الزر «" + title + "»");
            Added ad = added(selId);
            if (r == null) return;
            String part = r[0], label = r[1];
            boolean bottom = part.startsWith("bottom");
            boolean special = k.type == Key.DEL || k.type == Key.SPACE || k.type == Key.ENTER || k.type == Key.MODE || (bottom && Designs.BOTTOM_FIXED.contains(label));
            if (k.type == Key.DEL) pc.addView(note(c, "زر الحذف يبقى بعمله، تقدر تغيّر عرضه ولونه"));
            else if (special) pc.addView(note(c, "هذا الزر يبقى بعمله؛ تقدر تغيّر مكانه وعرضه وما يفعله الضغط المطوّل عليه."));
            // what the key does
            if (!special) {
                String cur = ad != null ? (ad.action != null ? Commands.name(ad.action) : ad.out) : d.mod(part, label).action != null ? Commands.name(d.mod(part, label).action)
                        : d.mod(part, label).text != null ? d.mod(part, label).text : label;
                pc.addView(navRow(c, "ما يفعله الزر", cur, () -> pickCommand("ما يفعله الزر", true, cmd -> {
                    push();
                    if (ad != null) { Added x = added(selId); if (cmd.startsWith("cmd:")) { x.action = cmd.substring(4); } else { x.action = null; x.out = cmd; } }
                    else {
                        KeyMod m = d.mod(part, label).copy();
                        if (cmd.startsWith("cmd:")) { m.action = cmd.substring(4); m.text = null; }
                        else { m.action = null; m.text = cmd.equals(label) ? null : cmd; }
                        d.setMod(part, label, m);
                    }
                    refresh();
                })));
                pc.addView(Ui.divider(c));
            }
            if (k.type == Key.SPACE) {
                KeyMod sm = d.mod(part, "space");
                pc.addView(Ui.text(c, "نص على المسافة", 14, 600, Ui.TEXT));
                pc.addView(field(c, "اسم اللغة", sm.text, false, s -> {
                    KeyMod m = d.mod(part, "space").copy();
                    m.text = s.trim().isEmpty() ? null : s;
                    d.setMod(part, "space", m);
                }), fieldLp(c));
                pc.addView(note(c, "يظهر على زر المسافة بدل اسم اللغة، والزر يبقى يكتب مسافة."));
                pc.addView(Ui.divider(c));
            }
            // long press
            String lng = ad != null ? ad.lng : d.mod(part, label).lng;
            pc.addView(longPressRow(c, lng, v -> {
                push();
                if (ad != null) added(selId).lng = v;
                else { KeyMod m = d.mod(part, label).copy(); m.lng = v; d.setMod(part, label, m); }
                refresh();
            }));
            pc.addView(Ui.divider(c));
            // width
            float w = ad != null ? ad.w : d.mod(part, label).w;
            pc.addView(sliderRow(c, bottom && "space".equals(label) ? "عرض المسافة" : "عرض الزر", 50, 200, Math.round(w * 100), "%", v -> {
                push();
                if (ad != null) added(selId).w = v / 100f;
                else { KeyMod m = d.mod(part, label).copy(); m.w = v / 100f; d.setMod(part, label, m); }
                refresh();
            }));
            pc.addView(Ui.divider(c));
            // height and text size
            int hg = ad != null ? ad.hgt : d.mod(part, label).hgt, tsz = ad != null ? ad.ts : d.mod(part, label).ts;
            pc.addView(sliderRow(c, "الطول", Designs.KEYH_MIN, Designs.KEYH_MAX, hg, "%", v -> {
                push();
                if (ad != null) added(selId).hgt = v;
                else { KeyMod m = d.mod(part, label).copy(); m.hgt = v; d.setMod(part, label, m); }
                refresh();
            }));
            pc.addView(sliderRow(c, "حجم الحرف", Designs.TEXT_MIN, Designs.TEXT_MAX, tsz, "%", v -> {
                push();
                if (ad != null) added(selId).ts = v;
                else { KeyMod m = d.mod(part, label).copy(); m.ts = v; d.setMod(part, label, m); }
                refresh();
            }));
            pc.addView(Ui.divider(c));
            // colours
            pc.addView(Ui.text(c, "الألوان", 14, 600, Ui.TEXT));
            Integer bgc = ad != null ? ad.bg : d.mod(part, label).bg, fgc = ad != null ? ad.fg : d.mod(part, label).fg;
            pc.addView(colorRow(c, "لون الزر", bgc, col -> {
                push();
                if (ad != null) added(selId).bg = col; else { KeyMod m = d.mod(part, label).copy(); m.bg = col; d.setMod(part, label, m); }
                refresh();
            }));
            pc.addView(colorRow(c, "لون المحتوى", fgc, col -> {
                push();
                if (ad != null) added(selId).fg = col; else { KeyMod m = d.mod(part, label).copy(); m.fg = col; d.setMod(part, label, m); }
                refresh();
            }));
            pc.addView(note(c, "لون الزر ولون ما عليه (الحرف أو الرمز أو الأيقونة)، كل واحد لحاله. «مثل الثيم» يرجعه للون الثيم."));
            // per-language bottom row
            if (bottom && !"ar".equals(lang)) {
                pc.addView(Ui.divider(c));
                boolean own = d.bottoms.containsKey(lang);
                pc.addView(switchRow(c, "صف سفلي خاص بلغة " + Langs.name(lang),
                        own ? "ترتيب هذا الصف وأزراره لهذه اللغة وحدها. عند إيقافه ترجع للصف المشترك وتضيع تغييراته"
                                : "الصف السفلي مشترك بين كل اللغات. شغّله لترتّب صفاً خاصاً بهذه اللغة، يبدأ مثل الصف المشترك", own, v -> {
                            push();
                            if (v) {
                                String from = d.bottomPart(lang);
                                d.bottoms.put(lang, new ArrayList<>(d.bottomOrder(from)));
                                for (java.util.Map.Entry<String, KeyMod> e : new ArrayList<>(d.keys.entrySet()))
                                    if (e.getKey().startsWith(from + ":")) d.keys.put("bottom@" + lang + e.getKey().substring(from.length()), e.getValue().copy());
                            } else {
                                d.bottoms.remove(lang);
                                d.keys.keySet().removeIf(x -> x.startsWith("bottom@" + lang + ":"));
                                d.added.removeIf(x -> ("bottom@" + lang).equals(x.part));
                            }
                            selId = null;
                            refresh();
                        }));
            }
            // place / remove
            pc.addView(Ui.divider(c));
            LinearLayout act2 = Ui.hbox(c);
            act2.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 12));
            if (bottom && !special) {
                act2.addView(chip(c, "مكان الزر", Ui.ACCENT, () -> moveBottom(part, label)), weight1(c));
            }
            if (ad != null) act2.addView(chip(c, "حذف", Ui.DANGER, () -> { push(); d.added.remove(added(selId)); selId = null; refresh(); }), weight1(c));
            else if (!special && k.type != Key.ACTION || (!special && d.mod(part, label).action != null)) {
                act2.addView(chip(c, "حذف", Ui.DANGER, () -> { push(); d.toggleHidden(part, label); selId = null; refresh(); }), weight1(c));
            }
            act2.addView(chip(c, "كما كان", Ui.MUTED, () -> { push(); if (ad == null) { d.unmerge(part, label); d.setMod(part, label, null); } refresh(); }), weight1(c));
            pc.addView(act2);
        }

        /** Moves a bottom key one place (asks: earlier / later). */
        void moveBottom(String part, String label) {
            List<String> order = new ArrayList<>(d.bottomOrder(part));
            int i = order.indexOf(label);
            Sheets.pick(act, "مكان الزر", new String[]{"قبل الزر الذي قبله", "بعد الزر الذي بعده"}, -1, w -> {
                int j = w == 0 ? i - 1 : i + 1;
                if (i < 0 || j < 0 || j >= order.size()) return;
                push();
                order.remove(i);
                order.add(j, label);
                if (part.startsWith("bottom@")) d.bottoms.put(part.substring(7), order); else d.bottom = order;
                refresh();
            });
        }

        static View navRow(Context c, String title, String value, Runnable r) {
            LinearLayout row = Ui.hbox(c);
            row.setPaddingRelative(dp(c, 18), dp(c, 12), dp(c, 18), dp(c, 12));
            row.setMinimumHeight(dp(c, 54));
            row.addView(Ui.text(c, title, 15, 500, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
            TextView v = Ui.text(c, value == null ? "" : value, 13, 600, Ui.ACCENT);
            v.setSingleLine(true);
            v.setMaxWidth(dp(c, 160));
            row.addView(v);
            row.setContentDescription(title);
            Ui.pressable(row, 0.99f);
            row.setOnClickListener(x -> r.run());
            return row;
        }

        static final int[] COLORS = {0xFF007AFF, 0xFF34C759, 0xFFFF9500, 0xFFFF3B30, 0xFFAF52DE, 0xFFFF2D55, 0xFF5AC8FA, 0xFF8E8E93, 0xFF1C1C1E, 0xFFFFFFFF, 0xFFFFD60A, 0xFF0E2EA5};

        static View colorRow(Context c, String title, Integer cur, Consumer<Integer> cb) {
            LinearLayout b = box(c, 18, 6);
            b.addView(Ui.text(c, title, 13, 500, Ui.MUTED));
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout r = Ui.hbox(c);
            TextView none = chip(c, "مثل الثيم", cur == null ? Ui.ACCENT : Ui.MUTED, () -> cb.accept(null));
            r.addView(none, wrapM(c, 3));
            for (int col : COLORS) {
                View sw = new View(c);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(col);
                g.setStroke(dp(c, cur != null && cur == col ? 3 : 1), cur != null && cur == col ? Ui.ACCENT : 0x33000000);
                sw.setBackground(g);
                sw.setContentDescription(title);
                sw.setOnClickListener(v -> cb.accept(col));
                LinearLayout.LayoutParams lp = Ui.lp(dp(c, 30), dp(c, 30));
                lp.setMargins(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4));
                r.addView(sw, lp);
            }
            hs.addView(r);
            b.addView(hs);
            return b;
        }

        /** Picks a command (or, for «ما يفعله الزر», any text / item). cmd null = none. */
        void pickCommand(String title, boolean allowText, Consumer<String> cb) {
            List<String> ids = Commands.ids();
            List<String> labels = new ArrayList<>();
            List<String> values = new ArrayList<>();
            if (allowText) { labels.add("حرف أو نص…"); values.add("\u0003text"); }
            else { labels.add("بدون اختصار"); values.add(""); }
            for (String id : ids) { labels.add(Commands.name(id)); values.add("cmd:" + id); }
            Sheets.pick(act, title, labels.toArray(new String[0]), -1, i -> {
                String v = values.get(i);
                if ("\u0003text".equals(v)) Sheets.input(act, title, "مثلاً: ﷺ أو .com أو إن شاء الله", "", "تم", s -> { if (!s.trim().isEmpty()) cb.accept(s.trim()); });
                else cb.accept(v);
            });
        }

        /** «اللوحة»: groups of symbols, letters of every language, emoji, phrases and commands. */
        void paletteCard() {
            Context c = act;
            String[][] pal = palette();
            LinearLayout pc = card(c, panel, null);
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout gr = Ui.hbox(c);
            gr.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 4));
            for (int i = 0; i < pal.length; i++) {
                final int idx = i;
                gr.addView(chip(c, pal[i][0], i == group ? Ui.ACCENT : Ui.MUTED, () -> { group = idx; renderPanel(); }), wrapM(c, 2));
            }
            hs.addView(gr);
            pc.addView(hs);
            FlowBox fb = new FlowBox(c);
            fb.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 10));
            for (String item : pal[group][1].split("\u0002")) {
                if (item.isEmpty()) continue;
                TextView t = Ui.text(c, itemLabel(item), item.startsWith("cmd:") ? 12 : 17, 500, Ui.TEXT);
                t.setGravity(Gravity.CENTER);
                t.setSingleLine(true);
                t.setMinWidth(dp(c, 40));
                t.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
                t.setBackground(Ui.round(Ui.ink(0.07f), dp(c, 10)));
                t.setContentDescription(itemLabel(item));
                t.setOnClickListener(v -> placeOn(item));
                t.setOnLongClickListener(v -> { addAfter(item); return true; });
                fb.addView(t);
            }
            pc.addView(fb);
        }

        /** Puts the palette item on the selected key («يوضع على الزر «X»»). */
        void placeOn(String item) {
            if (selKey == null || selId == null) { toast(act, "اضغط زراً في الكيبورد أولاً"); return; }
            String[] r = ref(selId);
            if (r == null) return;
            Added ad = added(selId);
            boolean special = selKey.type == Key.DEL || selKey.type == Key.SPACE || selKey.type == Key.ENTER || selKey.type == Key.MODE;
            if (special) { addAfter(item); return; }
            push();
            if (ad != null) {
                if (item.startsWith("cmd:")) ad.action = item.substring(4); else { ad.action = null; ad.out = item; }
            } else {
                KeyMod m = d.mod(r[0], r[1]).copy();
                if (item.startsWith("cmd:")) { m.action = item.substring(4); m.text = null; }
                else { m.action = null; m.text = item.equals(r[1]) ? null : item; m.hidden = false; }
                d.setMod(r[0], r[1], m);
            }
            toast(act, "يوضع على الزر «" + (selKey.type == Key.CHAR ? selKey.label : selKey.testName()) + "»");
            refresh();
        }

        /** Adds the palette item as a new key after the selected key (or at the end of the first row). */
        void addAfter(String item) {
            push();
            Added a = new Added();
            a.id = "k" + Long.toString(System.currentTimeMillis(), 36);
            if (item.startsWith("cmd:")) a.action = item.substring(4); else a.out = item;
            String[] r = selId == null ? null : ref(selId);
            String part = "ar".equals(lang) ? "ar" : "en".equals(lang) ? "en" : lang;
            if (r != null && !"+".equals(r[0])) {
                part = r[0];
                if ("digits".equals(part) || part.startsWith("bottom") || "sym".equals(part)) { a.row = 0; a.after = r[1]; }
                else {
                    List<List<String>> rows = "en".equals(part) ? d.en : d.ar;
                    for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(r[1])) a.row = i;
                    a.after = "delete".equals(r[1]) ? null : r[1];
                    if ("delete".equals(r[1])) { a.row = rows.size() - 1; List<String> r3 = rows.get(a.row); a.after = r3.isEmpty() ? null : r3.get(r3.size() - 1); }
                }
            } else {
                List<List<String>> rows = "en".equals(part) ? d.en : d.ar;
                a.row = 0;
                a.after = rows.get(0).isEmpty() ? null : rows.get(0).get(rows.get(0).size() - 1);
            }
            a.part = part;
            d.added.add(a);
            selId = "+:" + a.id;
            refresh();
        }

        /** «الصفوف»: extra rows and row heights. */
        void rowsCard() {
            Context c = act;
            LinearLayout xc = card(c, panel, "صفوف إضافية");
            String[][] xs = {{"top", "صف فوق الحروف"}, {"under", "صف تحت الحروف"}};
            for (String[] x : xs) {
                boolean on = d.xrows.containsKey(x[0]);
                xc.addView(switchRow(c, x[1], null, on, v -> {
                    push();
                    if (v) d.xrows.put(x[0], 100); else { d.xrows.remove(x[0]); d.added.removeIf(a -> x[0].equals(a.part)); }
                    refresh();
                }));
                if (on) {
                    xc.addView(sliderRow(c, "ارتفاع " + x[1], Designs.ROWH_MIN, Designs.ROWH_MAX, d.xrows.get(x[0]), "%", v -> { push(); d.xrows.put(x[0], v); refresh(); }));
                    LinearLayout b = box(c, 14, 6);
                    b.addView(chip(c, "اسحب إلى هنا حرفاً أو رمزاً أو أداة", Ui.ACCENT, () -> pickCommand(x[1], true, item -> {
                        push();
                        Added a = new Added();
                        a.id = "k" + Long.toString(System.currentTimeMillis(), 36);
                        a.part = x[0];
                        if (item.startsWith("cmd:")) a.action = item.substring(4); else a.out = item;
                        d.added.add(a);
                        refresh();
                    })), Ui.lp(Ui.MATCH, Ui.WRAP));
                    xc.addView(b);
                }
                xc.addView(Ui.divider(c));
            }
            LinearLayout rc = card(c, panel, "ارتفاع الصفوف");
            String[] names = {"صف الأرقام", "الصف الأول", "الصف الثاني", "الصف الثالث", "الصف السفلي"};
            for (int i = 0; i < 5; i++) {
                final int idx = i;
                rc.addView(sliderRow(c, names[i], Designs.ROWH_MIN, Designs.ROWH_MAX, d.rowH.get(i), "%", v -> { push(); d.rowH.set(idx, v); refresh(); }));
            }
            panel.addView(note(c, "صف الأحرف أو الرموز أطول أو أقصر وحده، والكيبورد يطول أو يقصر معه. يُحفظ مع التصميم."));
        }

        /** «المحذوفة (n)»: hidden keys, each with «إظهار». */
        void deletedCard() {
            Context c = act;
            LinearLayout dc = card(c, panel, null);
            boolean any = false;
            for (java.util.Map.Entry<String, KeyMod> e : new ArrayList<>(d.keys.entrySet())) {
                if (!e.getValue().hidden) continue;
                any = true;
                String key = e.getKey();
                int i = key.indexOf(':');
                String part = key.substring(0, i), label = key.substring(i + 1);
                LinearLayout row = Ui.hbox(c);
                row.setPaddingRelative(dp(c, 18), dp(c, 8), dp(c, 10), dp(c, 8));
                row.addView(Ui.text(c, part.startsWith("bottom") ? bottomLabel(label) : label, 18, 600, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
                row.addView(chip(c, "إظهار", Ui.ACCENT, () -> { push(); d.toggleHidden(part, label); refresh(); }), wrapM(c, 2));
                dc.addView(row);
            }
            if (!any) {
                TextView t = note(c, "لا شيء في هذا القسم بعد.");
                t.setPaddingRelative(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
                dc.addView(t);
            }
        }

        /** «ملف الضغط المطوّل»: fill every key's long press from text (one line per key «ح = 😍 | ✨حب✨»), or share the current one. */
        void longPressFile() {
            Context c = act;
            LinearLayout fc = card(c, panel, "ملف الضغط المطوّل");
            fc.addView(note(c, "املأ الضغط المطوّل لكل الأزرار من ملف واحد: إيموجي وزخارف وكلام مزخرف تحت كل حرف. في الملف سطر لكل زر، مثل: ح = 😍 | ✨حب✨ | حياتي كلها. صدّر ملفك لتعرف شكله أو لتشاركه."));
            LinearLayout r = Ui.hbox(c);
            r.setPadding(dp(c, 14), dp(c, 6), dp(c, 14), dp(c, 12));
            r.addView(chip(c, "استيراد", Ui.ACCENT, () -> {
                Sheets.Sheet s = new Sheets.Sheet(c, "استيراد");
                EditText e = Sheets.field(c, "ح = 😍 | ✨حب✨", "", true);
                e.setMinLines(5);
                s.body.addView(e, fieldLp(c));
                s.primaryButton("استيراد", v -> { s.dismiss(); importLongPress(e.getText().toString()); });
                s.show();
            }), weight1(c));
            r.addView(chip(c, "تصدير", Ui.ACCENT, this::exportLongPress), weight1(c));
            fc.addView(r);
        }

        void importLongPress(String text) {
            if (text == null) return;
            push();
            int n = 0;
            for (String line : text.split("\n")) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String key = line.substring(0, eq).trim();
                String[] items = line.substring(eq + 1).split("\\|");
                List<String> l = new ArrayList<>();
                for (String it : items) if (!it.trim().isEmpty()) l.add(it.trim());
                if (key.isEmpty() || l.isEmpty()) continue;
                String part = key.matches("[A-Za-z]") ? "en" : key.matches("[0-9]") ? "digits" : "ar";
                KeyMod m = d.mod(part, part.equals("en") ? key.toLowerCase(java.util.Locale.ROOT) : key).copy();
                m.popup = l;
                d.setMod(part, part.equals("en") ? key.toLowerCase(java.util.Locale.ROOT) : key, m);
                n++;
            }
            toast(act, n + " ✓");
            refresh();
        }

        void exportLongPress() {
            StringBuilder b = new StringBuilder();
            for (java.util.Map.Entry<String, KeyMod> e : d.keys.entrySet()) {
                if (e.getValue().popup == null) continue;
                String k = e.getKey();
                b.append(k.substring(k.indexOf(':') + 1)).append(" = ").append(String.join(" | ", e.getValue().popup)).append('\n');
            }
            if (b.length() == 0) for (List<String> row : d.ar) for (String s : row) {
                String p = Layouts.AR_POP.get(s);
                if (p != null) b.append(s).append(" = ").append(String.join(" | ", showStamps(Arrays.asList(p.split(" "))))).append('\n');
            }
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, b.toString());
            try { act.startActivity(android.content.Intent.createChooser(i, "ملف الضغط المطوّل")); } catch (Throwable ignored) { }
        }
    }

    /** Simple wrapping row of views (RTL aware). */
    static final class FlowBox extends ViewGroup {
        FlowBox(Context c) { super(c); }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            int gap = dp(getContext(), 6);
            int x = getPaddingLeft(), y = getPaddingTop(), lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
                if (x + v.getMeasuredWidth() > w - getPaddingRight() && x > getPaddingLeft()) { x = getPaddingLeft(); y += lineH + gap; lineH = 0; }
                x += v.getMeasuredWidth() + gap;
                lineH = Math.max(lineH, v.getMeasuredHeight());
            }
            setMeasuredDimension(w, y + lineH + getPaddingBottom());
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            int gap = dp(getContext(), 6);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int x = getPaddingLeft(), y = getPaddingTop(), lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int vw = v.getMeasuredWidth(), vh = v.getMeasuredHeight();
                if (x + vw > w - getPaddingRight() && x > getPaddingLeft()) { x = getPaddingLeft(); y += lineH + gap; lineH = 0; }
                int left = rtl ? w - x - vw : x;
                v.layout(left, y, left + vw, y + vh);
                x += vw + gap;
                lineH = Math.max(lineH, vh);
            }
        }
    }

    // ================================================================== toolbar
    static void toolbar(Page p) {
        Activity a = p.act;
        p.note("اختر مكان كل أداة: على الشريط، أو داخل زر ⋯، أو مخفية فلا تظهر على الكيبورد.");
        p.section("الأدوات");
        ToolPlacement tp = new ToolPlacement(a);
        p.view(tp);
        p.section("شكل الشريط");
        p.slider("toolbar_size", "حجم الشريط", null, 70, 120, 100, "%");
        p.toggle("toolbar_borders", "إطار حول أزرار الشريط", "جسم خلف كل أداة في الثيمات غير الآيفون", true);
        p.choiceInt("toolbar_shape", "شكل أزرار الشريط", null, new int[]{0, 1, 2}, new String[]{"مثل الأزرار", "دائرية", "مربعة"}, 0);
        p.toggle("toolbar_mirror", "عكس اتجاه شريط الأدوات", "تبدأ الأدوات من الجهة الأخرى", false);
        p.toggle("bar_emoji_button", "زر الإيموجي مع الاقتراحات", null, true);
        p.section("إخفاء");
        p.toggle("toolbar_hidden", "إخفاء الشريط", "يبقى مقبض صغير فوق الأزرار، اضغطه أو اسحبه للأسفل لإظهاره", false);
        p.toggle("bar_keep_suggestions", "إبقاء الاقتراحات والشريط مخفي", null, false);
        p.toggle("hide_delete_undo", "إخفاء زر استعادة المحذوف", null, false);
        p.onChange(tp::reload);
        p.owns("toolbar_tools", "hidden_tools", "toolbar_size", "toolbar_borders", "toolbar_shape", "toolbar_mirror", "bar_emoji_button",
                "toolbar_hidden", "bar_keep_suggestions", "hide_delete_undo");
    }

    /** One row per tool: bar / ⋯ / hidden, plus ↑ ↓ for tools on the bar. */
    static final class ToolPlacement extends LinearLayout {
        final Activity act;

        ToolPlacement(Activity a) {
            super(a);
            act = a;
            setOrientation(VERTICAL);
            setPadding(dp(a, 14), dp(a, 6), dp(a, 14), dp(a, 6));
            reload();
        }

        List<String> bar() { return Keyboard.split(Prefs.s(act, "toolbar_tools", Keyboard.DEFAULT_TOOLS)); }
        Set<String> hidden() { return new HashSet<>(Keyboard.split(Prefs.s(act, "hidden_tools", ""))); }

        void reload() {
            removeAllViews();
            Context c = act;
            List<String> bar = bar();
            Set<String> hidden = hidden();
            bar.removeAll(hidden);
            List<String> all = new ArrayList<>(bar);
            for (String id : Tools.IDS) if (!all.contains(id)) all.add(id);
            int onBar = bar.size(), off = 0;
            for (String id : all) if (hidden.contains(id)) off++;
            int inGrid = all.size() - onBar - off;
            addView(Ui.text(c, onBar + " على الشريط، و" + inGrid + " داخل زر ⋯، و" + off + " مخفية.", 12, 400, Ui.MUTED));
            for (String id : all) {
                LinearLayout r = Ui.hbox(c);
                r.setPadding(0, dp(c, 6), 0, dp(c, 6));
                View icon = new View(c) {
                    @Override protected void onDraw(Canvas cv) { Tools.drawIcon(cv, id, getWidth() / 2f, getHeight() / 2f, dp(getContext(), 20), Ui.TEXT); }
                };
                icon.setWillNotDraw(false);
                r.addView(icon, Ui.lp(dp(c, 28), dp(c, 28)));
                TextView name = Ui.text(c, Tools.label(id), 14, 400, Ui.TEXT);
                name.setPadding(dp(c, 8), 0, dp(c, 4), 0);
                name.setSingleLine(true);
                r.addView(name, Ui.lp(0, Ui.WRAP, 1));
                int state = bar.contains(id) ? 0 : hidden.contains(id) ? 2 : 1;
                if (state == 0) {
                    r.addView(chip(c, "↑", Ui.ACCENT, () -> move(id, -1)), wrapM(c, 1));
                    r.addView(chip(c, "↓", Ui.ACCENT, () -> move(id, 1)), wrapM(c, 1));
                }
                String[] labels = {"الشريط", "داخل ⋯", "إخفاء"};
                for (int s = 0; s < 3; s++) {
                    final int target = s;
                    r.addView(chip(c, labels[s], s == state ? Ui.ACCENT : Ui.MUTED, () -> place(id, target)), wrapM(c, 1));
                }
                addView(r);
            }
        }

        void place(String id, int target) {
            List<String> bar = bar();
            Set<String> hidden = hidden();
            bar.remove(id);
            hidden.remove(id);
            if (target == 0) bar.add(id);
            if (target == 2) hidden.add(id);
            if (target == 2 && "settings".equals(id))
                Toast.makeText(act, "زر الإعدادات مخفي: افتح الإعدادات من أيقونة مِداد في الهاتف.", Toast.LENGTH_LONG).show();
            Prefs.put(act, "toolbar_tools", Langs.join(bar));
            Prefs.put(act, "hidden_tools", Langs.join(new ArrayList<>(hidden)));
            reload();
        }

        void move(String id, int dir) {
            List<String> bar = bar();
            int i = bar.indexOf(id), j = i + dir;
            if (i < 0 || j < 0 || j >= bar.size()) return;
            bar.remove(i);
            bar.add(j, id);
            Prefs.put(act, "toolbar_tools", Langs.join(bar));
            reload();
        }
    }
}
