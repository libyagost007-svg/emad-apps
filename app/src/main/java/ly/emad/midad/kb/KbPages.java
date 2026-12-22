package ly.emad.midad.kb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ly.emad.midad.app.Page;
import ly.emad.midad.app.Pages;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;
import ly.emad.midad.tools.Tools;

/** Keyboard-owned settings pages. Owner: kb. */
public final class KbPages {
    private KbPages() { }

    /** Registers pages: key_order (ترتيب الأزرار — key designs editor), toolbar (أزرار شريط الأدوات). */
    public static void registerPages() {
        Pages.register("key_order", "ترتيب الأزرار", KbPages::keyOrder);
        Pages.register("toolbar", "أزرار شريط الأدوات", KbPages::toolbar);
    }

    // ================================================================== style helpers (app look)
    static final class Look {
        final boolean dark;
        final int text, muted, accent, chip, line;
        final float d;
        Look(Context c) {
            int look = Prefs.i(c, "app_look", 0);
            boolean night = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            dark = look == 0 || (look == 2 && night);
            text = dark ? 0xFFF3F0EA : 0xFF14172B;
            muted = dark ? 0xFFA5AAC4 : 0xFF5F6580;
            accent = dark ? 0xFFA0ADE6 : 0xFF0E2EA5;
            chip = dark ? 0x1FFFFFFF : 0x14000000;
            line = dark ? 0x12FFFFFF : 0x12000000;
            d = c.getResources().getDisplayMetrics().density;
        }
        TextView label(Context c, String s, float sp, int color, boolean bold) {
            TextView t = new TextView(c);
            t.setText(s);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
            t.setTextColor(color);
            if (bold) t.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
            return t;
        }
        TextView pill(Context c, String s, boolean on, View.OnClickListener l) {
            TextView t = label(c, s, 13, on ? 0xFFFFFFFF : text, on);
            t.setGravity(Gravity.CENTER);
            t.setPadding((int) (12 * d), (int) (7 * d), (int) (12 * d), (int) (7 * d));
            GradientDrawable g = new GradientDrawable();
            if (on) { g.setColors(new int[]{0xFF0E2EA5, 0xFF020217}); g.setOrientation(GradientDrawable.Orientation.TL_BR); }
            else g.setColor(chip);
            g.setCornerRadius(18 * d);
            t.setBackground(g);
            t.setOnClickListener(l);
            return t;
        }
        LinearLayout row(Context c) {
            LinearLayout r = new LinearLayout(c);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            return r;
        }
        LinearLayout.LayoutParams wrap(float marginDp) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins((int) (marginDp * d), (int) (marginDp * d), (int) (marginDp * d), (int) (marginDp * d));
            return lp;
        }
    }

    // ================================================================== key_order
    static void keyOrder(Page p) {
        Activity a = p.act;
        p.section("التصميم");
        p.choice("key_design_preset", "ترتيب الحروف العربية", "التصميم الأساسي الذي تُبنى عليه تعديلاتك", Designs.PRESETS, Designs.PRESET_NAMES, "original");
        p.section("ترتيب الحروف لكل لغة");
        p.view(langLayouts(a));
        p.note("مثلاً الفرنسية بترتيب QWERTY مثل الإنجليزية، وللعربية ترتيب الآيفون أو الكمبيوتر وغيرهما، فوق تصميمك هنا.");
        p.section("تعديل الأزرار");
        DesignEditor ed = new DesignEditor(a);
        p.view(ed);
        p.note("اضغط زراً في المعاينة ثم غيّر عرضه أو لونه. يُحفظ التعديل فوراً على الكيبورد، واحفظه باسم لترجع له لاحقاً.");
        p.section("تصميماتي");
        p.view(ed.savedList);
        p.onChange(ed::reload);
        p.owns("key_design_preset", "key_design", "key_designs", "lang_layouts");
    }

    static View langLayouts(Activity a) {
        Look lk = new Look(a);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding((int) (18 * lk.d), (int) (8 * lk.d), (int) (18 * lk.d), (int) (8 * lk.d));
        List<String> langs = Langs.enabled(a);
        boolean any = false;
        for (String code : langs) {
            String[][] opts = Langs.layouts(code);
            if (opts == null) continue;
            any = true;
            LinearLayout r = lk.row(a);
            TextView name = lk.label(a, Langs.name(code), 15, lk.text, false);
            r.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            String cur = Langs.layoutFor(a, code);
            int idx = 0;
            for (int i = 0; i < opts[0].length; i++) if (opts[0][i].equals(cur)) idx = i;
            TextView val = lk.label(a, opts[1][idx], 14, lk.accent, true);
            val.setPadding((int) (8 * lk.d), (int) (12 * lk.d), 0, (int) (12 * lk.d));
            val.setOnClickListener(v -> {
                int sel = 0;
                String now = Langs.layoutFor(a, code);
                for (int i = 0; i < opts[0].length; i++) if (opts[0][i].equals(now)) sel = i;
                new AlertDialog.Builder(a).setTitle(Langs.name(code)).setSingleChoiceItems(opts[1], sel, (dlg, which) -> {
                    Langs.setLayout(a, code, opts[0][which]);
                    val.setText(opts[1][which]);
                    dlg.dismiss();
                }).show();
            });
            r.addView(val);
            col.addView(r);
        }
        if (!any) col.addView(lk.label(a, "لا توجد ترتيبات بديلة للغاتك الحالية.", 13, lk.muted, false));
        return col;
    }

    /** Preview of the letters page; tap a key to change its width or colour. */
    static final class DesignEditor extends LinearLayout {
        final Activity act;
        final Look lk;
        final KeyView kv;
        final TextView info;
        final LinearLayout savedList;
        final LinearLayout langRow;
        Designs.Design design;
        Key selected;
        String lang;

        static final int[] COLORS = {0, 0xFF007AFF, 0xFF34C759, 0xFFFF9500, 0xFFFF3B30, 0xFFAF52DE, 0xFFFF2D55, 0xFF5AC8FA, 0xFF8E8E93, 0xFF1C1C1E, 0xFFFFFFFF};

        DesignEditor(Activity a) {
            super(a);
            act = a;
            lk = new Look(a);
            setOrientation(VERTICAL);
            float d = lk.d;
            setPadding((int) (12 * d), (int) (8 * d), (int) (12 * d), (int) (12 * d));
            List<String> langs = Langs.enabled(a);
            lang = langs.contains(Prefs.s(a, "cur_lang", "ar")) ? Prefs.s(a, "cur_lang", "ar") : langs.get(0);
            langRow = lk.row(a);
            HorizontalScrollView hs = new HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(langRow);
            addView(hs);
            FrameLayout frame = new FrameLayout(a) {
                @Override public boolean onInterceptTouchEvent(MotionEvent e) { return true; }
                @Override public boolean onTouchEvent(MotionEvent e) {
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        Key k = kv.keyAt(e.getX() - kv.getLeft(), e.getY() - kv.getTop() - kv.yOffset());
                        if (k != null) select(k);
                    }
                    return true;
                }
            };
            kv = new KeyView(a);
            kv.previewMode = true;
            kv.gesture = false;
            kv.keyPopup = false;
            kv.deleteSwipe = false;
            GradientDrawable bgd = new GradientDrawable();
            bgd.setCornerRadius(16 * d);
            frame.setBackground(bgd);
            frame.setClipToOutline(true);
            frame.addView(kv, new FrameLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
            fl.topMargin = (int) (8 * d);
            addView(frame, fl);
            info = lk.label(a, "اضغط زراً لتعديله", 13, lk.muted, false);
            info.setPadding(0, (int) (10 * d), 0, (int) (6 * d));
            addView(info);
            // width controls
            LinearLayout w = lk.row(a);
            w.addView(lk.label(a, "العرض", 14, lk.text, false), new LinearLayout.LayoutParams(0, -2, 1f));
            w.addView(lk.pill(a, "−", false, v -> width(-0.1f)), lk.wrap(3));
            w.addView(lk.pill(a, "+", false, v -> width(0.1f)), lk.wrap(3));
            w.addView(lk.pill(a, "الافتراضي", false, v -> resetKey()), lk.wrap(3));
            addView(w);
            // colours
            LinearLayout cr = lk.row(a);
            for (int c : COLORS) {
                View sw = new View(a);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(c == 0 ? 0x00000000 : c);
                g.setStroke((int) (1.5f * d), c == 0 ? lk.muted : 0x33000000);
                sw.setBackground(g);
                sw.setContentDescription(c == 0 ? "بدون لون" : "لون");
                sw.setOnClickListener(v -> color(c));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (28 * d), (int) (28 * d));
                lp.setMargins((int) (4 * d), (int) (8 * d), (int) (4 * d), (int) (4 * d));
                cr.addView(sw, lp);
            }
            HorizontalScrollView chs = new HorizontalScrollView(a);
            chs.setHorizontalScrollBarEnabled(false);
            chs.addView(cr);
            addView(chs);
            // save
            LinearLayout sv = lk.row(a);
            EditText name = new EditText(a);
            name.setHint("اسم التصميم");
            name.setSingleLine(true);
            name.setInputType(InputType.TYPE_CLASS_TEXT);
            name.setTextColor(lk.text);
            name.setHintTextColor(lk.muted);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            sv.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            sv.addView(lk.pill(a, "حفظ التصميم", true, v -> save(name.getText().toString().trim(), name)), lk.wrap(4));
            addView(sv);
            LinearLayout rr = lk.row(a);
            rr.addView(lk.pill(a, "رجوع للترتيب الأصلي", false, v -> Pages.confirm(a, "رجوع للترتيب الأصلي؟",
                    "تُمسح تعديلات العرض والألوان من التصميم الحالي.", "رجوع", this::resetAll)), lk.wrap(4));
            addView(rr);
            savedList = new LinearLayout(a);
            savedList.setOrientation(VERTICAL);
            savedList.setPadding((int) (18 * d), (int) (6 * d), (int) (18 * d), (int) (6 * d));
            reload();
        }

        void reload() {
            design = Designs.current(act);
            KTheme t = KTheme.current(act);
            View fr = (View) kv.getParent();
            if (fr != null && fr.getBackground() instanceof GradientDrawable) ((GradientDrawable) fr.getBackground()).setColor(t.bg);
            kv.setTheme(t);
            Layouts.Cfg c = new Layouts.Cfg();
            c.lang = lang;
            c.layoutId = Langs.layoutFor(act, lang);
            c.preset = Prefs.s(act, "key_design_preset", "original");
            c.numberRow = Prefs.b(act, "number_row", true);
            c.letterDigits = Prefs.b(act, "letter_digits", true);
            c.emojiKey = Prefs.b(act, "emoji_key", true);
            c.tashkeelKey = Prefs.b(act, "tashkeel_key", false);
            c.iosLayout = Prefs.b(act, "ios_layout", false);
            c.arDigits = Prefs.b(act, "ar_digits", false);
            KLayout l = Layouts.build(c);
            Designs.apply(l, design);
            kv.spaceLabel = Langs.name(lang);
            kv.setLayout(l, null, 0);
            String selId = selected != null ? selected.id : null;
            selected = null;
            if (selId != null) for (KLayout.Row r : l.rows) for (Key k : r.keys) if (selId.equals(k.id)) { selected = k; k.press = 1f; }
            updateInfo();
            // language chips
            langRow.removeAllViews();
            for (String code : Langs.enabled(act)) {
                langRow.addView(lk.pill(act, Langs.name(code), code.equals(lang), v -> { lang = code; selected = null; reload(); }), lk.wrap(3));
            }
            // saved designs
            savedList.removeAllViews();
            List<Designs.Design> saved = Designs.saved(act);
            if (saved.isEmpty()) savedList.addView(lk.label(act, "لا توجد تصميمات محفوظة بعد.", 13, lk.muted, false));
            for (int i = 0; i < saved.size(); i++) {
                final int idx = i;
                Designs.Design sd = saved.get(i);
                LinearLayout r = lk.row(act);
                r.setPadding(0, (int) (6 * lk.d), 0, (int) (6 * lk.d));
                r.addView(lk.label(act, sd.name.isEmpty() ? "تصميم " + (i + 1) : sd.name, 15, lk.text, false), new LinearLayout.LayoutParams(0, -2, 1f));
                r.addView(lk.pill(act, "تطبيق", false, v -> { Designs.save(act, sd); toast("طُبّق «" + sd.name + "»"); reload(); }), lk.wrap(3));
                r.addView(lk.pill(act, "حذف", false, v -> Pages.confirm(act, "حذف «" + sd.name + "»؟", "لا يمكن التراجع.", "حذف", () -> {
                    List<Designs.Design> l2 = Designs.saved(act);
                    if (idx < l2.size()) l2.remove(idx);
                    Designs.storeSaved(act, l2);
                    reload();
                })), lk.wrap(3));
                savedList.addView(r);
            }
        }

        void select(Key k) {
            if (k.type == Key.SPACER) return;
            if (selected != null) { selected.press = 0; }
            selected = k;
            k.press = 1f;
            kv.invalidate();
            updateInfo();
        }

        void updateInfo() {
            if (selected == null) { info.setText("اضغط زراً لتعديله"); return; }
            String n = selected.type == Key.CHAR ? "«" + selected.label + "»" : selected.testName();
            Float f = design.width.get(selected.id);
            info.setText("الزر " + n + " — العرض " + Math.round((f == null ? 1f : f) * 100) + "%");
        }

        void width(float delta) {
            if (selected == null) { toast("اضغط زراً أولاً"); return; }
            Float f = design.width.get(selected.id);
            float v = (f == null ? 1f : f) + delta;
            v = Math.round(Math.max(0.5f, Math.min(2.5f, v)) * 10f) / 10f;
            if (Math.abs(v - 1f) < 0.01f) design.width.remove(selected.id); else design.width.put(selected.id, v);
            Designs.save(act, design);
            reload();
        }

        void color(int c) {
            if (selected == null) { toast("اضغط زراً أولاً"); return; }
            if (c == 0) design.color.remove(selected.id); else design.color.put(selected.id, c);
            Designs.save(act, design);
            reload();
        }

        void resetKey() {
            if (selected == null) return;
            design.width.remove(selected.id);
            design.color.remove(selected.id);
            Designs.save(act, design);
            reload();
        }

        void resetAll() {
            design.width.clear();
            design.color.clear();
            Designs.save(act, design);
            selected = null;
            reload();
        }

        void save(String name, EditText field) {
            if (name.isEmpty()) { toast("اكتب اسماً للتصميم"); return; }
            List<Designs.Design> l = Designs.saved(act);
            Designs.Design copy = Designs.Design.fromJsonPublic(design.toJson());
            copy.name = name;
            copy.preset = Prefs.s(act, "key_design_preset", "original");
            boolean replaced = false;
            for (int i = 0; i < l.size(); i++) if (l.get(i).name.equals(name)) { l.set(i, copy); replaced = true; }
            if (!replaced) l.add(copy);
            Designs.storeSaved(act, l);
            design.name = name;
            Designs.save(act, design);
            field.setText("");
            toast("حُفظ التصميم «" + name + "»");
            reload();
        }

        void toast(String s) { Toast.makeText(act, s, Toast.LENGTH_SHORT).show(); }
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
        final Look lk;

        ToolPlacement(Activity a) {
            super(a);
            act = a;
            lk = new Look(a);
            setOrientation(VERTICAL);
            setPadding((int) (14 * lk.d), (int) (6 * lk.d), (int) (14 * lk.d), (int) (6 * lk.d));
            reload();
        }

        List<String> bar() { return Keyboard.split(Prefs.s(act, "toolbar_tools", Keyboard.DEFAULT_TOOLS)); }
        Set<String> hidden() { return new HashSet<>(Keyboard.split(Prefs.s(act, "hidden_tools", ""))); }

        void reload() {
            removeAllViews();
            List<String> bar = bar();
            Set<String> hidden = hidden();
            bar.removeAll(hidden);
            List<String> all = new ArrayList<>(bar);
            for (String id : Tools.IDS) if (!all.contains(id)) all.add(id);
            int onBar = bar.size(), off = 0;
            for (String id : all) if (hidden.contains(id)) off++;
            int inGrid = all.size() - onBar - off;
            addView(lk.label(act, onBar + " على الشريط، و" + inGrid + " داخل زر ⋯، و" + off + " مخفية.", 12, lk.muted, false));
            for (String id : all) {
                LinearLayout r = lk.row(act);
                r.setPadding(0, (int) (6 * lk.d), 0, (int) (6 * lk.d));
                View icon = new View(act) {
                    @Override protected void onDraw(Canvas c) { Tools.drawIcon(c, id, getWidth() / 2f, getHeight() / 2f, 20 * lk.d, lk.text); }
                };
                icon.setWillNotDraw(false);
                r.addView(icon, new LinearLayout.LayoutParams((int) (28 * lk.d), (int) (28 * lk.d)));
                TextView name = lk.label(act, Tools.label(id), 14, lk.text, false);
                name.setPadding((int) (8 * lk.d), 0, (int) (4 * lk.d), 0);
                name.setSingleLine(true);
                r.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
                int state = bar.contains(id) ? 0 : hidden.contains(id) ? 2 : 1;
                if (state == 0) {
                    r.addView(lk.pill(act, "↑", false, v -> move(id, -1)), lk.wrap(1));
                    r.addView(lk.pill(act, "↓", false, v -> move(id, 1)), lk.wrap(1));
                }
                String[] labels = {"الشريط", "داخل ⋯", "إخفاء"};
                for (int s = 0; s < 3; s++) {
                    final int target = s;
                    r.addView(lk.pill(act, labels[s], s == state, v -> place(id, target)), lk.wrap(1));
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
