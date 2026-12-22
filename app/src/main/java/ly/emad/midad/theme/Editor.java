package ly.emad.midad.theme;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;

import ly.emad.midad.app.Pages;
import ly.emad.midad.core.Prefs;

/** Theme editor «تخصيص الثيم» (spec themes §3.2): live preview, tabs المفاتيح · الترتيب · الأبعاد · الخط · الخلفية · صور الأزرار · الشريط. */
final class Editor {
    private static KTheme pending, live0;
    private static boolean pendingNew;

    /** Opens the editor on t (a copy is edited); null = new theme starting from the current theme's colours. */
    static void open(Activity a, KTheme t) {
        pending = t == null ? null : t.copy();
        pendingNew = t == null;
        live0 = null;
        Pages.open(a, "theme_editor");
    }

    private final Activity a;
    private final Ui ui;
    private final KTheme draft;
    private final boolean isNew;
    private final Previews.Live live;
    private final LinearLayout tabsRow, body;
    private int tab, group, sub, sel = -1;
    private boolean editNight;
    private Mini.Slot picSlot;

    private static final String[] TABS = {"المفاتيح", "الترتيب", "الأبعاد", "الخط", "الخلفية", "صور الأزرار", "الشريط"};
    private static final String[] GROUPS = {"زر عادي", "زر وظيفي", "زر الإدخال", "زر الحذف", "زر Shift", "زر ?123", "صف الأرقام"};
    private static final String[] SUBS = {"لون المفتاح", "لون الحرف", "الإطار", "الظل", "النقر والتحديد"};

    static View build(Activity a) {
        KTheme t = pending;
        // the page may be rebuilt while open: keep editing the same draft
        if (t == null && !pendingNew && live0 != null) return new Editor(a, live0, !live0.custom || Themes.custom(a, live0.id) == null).root;
        pending = null;
        pendingNew = false;
        boolean nw = false;
        if (t == null) {
            t = Themes.resolve(a, Prefs.s(a, "theme", "ios"), Themes.AUTO).copy();
            if (!t.custom) {
                t.id = "custom_" + System.currentTimeMillis();
                t.name = "ثيمي";
                t.autoDay = null; t.autoNight = null;
                t.section = "basic"; t.isNew = false;
                nw = true;
            }
        } else nw = !t.custom || Themes.custom(a, t.id) == null;
        t.custom = true;
        live0 = t;
        return new Editor(a, t, nw).root;
    }

    private final View root;

    private Editor(Activity a, KTheme t, boolean isNew) {
        this.a = a;
        this.ui = new Ui(a);
        this.draft = t;
        this.isNew = isNew;
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        live = new Previews.Live(a, ui);
        live.aspect = 1.45f;
        live.radiusDp = 20;
        live.onSlot = s -> {
            group = Mini.group(s.role);
            picSlot = s;
            if (tab == 0 || tab == 5) render();
            refresh();
        };
        LinearLayout.LayoutParams lp = ui.margins(-1, -2, 16, 6, 16, 6);
        col.addView(live, lp);
        LinearLayout saveRow = ui.row();
        saveRow.setPadding(ui.dp(16), ui.dp(2), ui.dp(16), ui.dp(6));
        TextView title = ui.tv(isNew ? "تخصيص الثيم" : "تعديل «" + t.name + "»", 15, ui.text2, 600);
        saveRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        saveRow.addView(ui.primary("✓ حفظ", this::save));
        col.addView(saveRow);
        tabsRow = new LinearLayout(a);
        tabsRow.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(4));
        col.addView(ui.hscroll(tabsRow));
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, ui.dp(120));
        sv.addView(body);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout fr = new FrameLayout(a);
        fr.setBackgroundColor(ui.bg);
        fr.addView(col, new FrameLayout.LayoutParams(-1, -1));
        root = fr;
        refresh();
        render();
    }

    private KTheme target() { return editNight && draft.nightColors != null ? draft.nightColors : draft; }

    private void refresh() {
        KTheme t = draft.copy();
        if (editNight && draft.nightColors != null) t.apply(draft.nightColors.colorsJson());
        Themes.decorate(a, t, false);
        if (draft.radiusPct >= 0) t.roundCustom = false;
        t.seeThrough = false;
        live.selectedGroup = tab == 0 ? group : -1;
        live.setTheme(t);
    }

    private void changed() { refresh(); render(); }

    // ------------------------------------------------------------------ rendering of the tab content
    private void render() {
        tabsRow.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            TextView c = ui.chip(TABS[i], 0, i == tab);
            c.setOnClickListener(v -> { tab = k; refresh(); render(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMarginEnd(ui.dp(8));
            tabsRow.addView(c, p);
        }
        body.removeAllViews();
        switch (tab) {
            case 0: keysTab(); break;
            case 1: orderTab(); break;
            case 2: sizeTab(); break;
            case 3: fontTab(); break;
            case 4: bgTab(); break;
            case 5: picsTab(); break;
            default: barTab();
        }
    }

    private LinearLayout chipsRow(String[] labels, int selIdx, java.util.function.IntConsumer on) {
        LinearLayout r = new LinearLayout(a);
        r.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(4));
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView c = ui.chip(labels[i], 0, i == selIdx);
            c.setOnClickListener(v -> on.accept(k));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMarginEnd(ui.dp(8));
            r.addView(c, p);
        }
        return r;
    }

    private View colorRow(String title, int color, java.util.function.IntConsumer set) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(10));
        row.addView(ui.tv(title, 15, ui.text, 500), new LinearLayout.LayoutParams(0, -2, 1));
        ColorPicker.Swatch s = new ColorPicker.Swatch(a, ui, color);
        row.addView(s, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
        row.setOnClickListener(v -> ColorPicker.show(a, ui, title, color, c -> { set.accept(c); changed(); }));
        return row;
    }

    private void keysTab() {
        body.addView(ui.note("اضغط زراً في المعاينة لاختياره، أو اختر من هنا:"));
        body.addView(ui.hscroll(chipsRow(GROUPS, group, k -> { group = k; refresh(); render(); })));
        body.addView(ui.hscroll(chipsRow(SUBS, sub, k -> { sub = k; render(); })));
        KTheme t = target();
        LinearLayout card = ui.card();
        switch (sub) {
            case 0: {
                card.addView(colorRow("لون أساسي", keyColor(t, false), c -> setKeyColor(t, false, c)));
                if (group <= 2) {
                    boolean grad = keyColor(t, true) != keyColor(t, false);
                    card.addView(ui.divider());
                    card.addView(ui.switchRow("لون تدرّج", "لون ثانٍ يتدرّج إليه الزر", grad, on -> {
                        setKeyColor(t, true, on ? Col.darken(keyColor(t, false), 0.18f) : keyColor(t, false));
                        if (on && draft.gradientDir < 0) draft.gradientDir = 0;
                        changed();
                    }));
                    if (grad) {
                        card.addView(colorRow("لون التدرّج", keyColor(t, true), c -> setKeyColor(t, true, c)));
                        card.addView(ui.hscroll(chipsRow(new String[]{"↓", "→", "↘", "↗"}, Math.max(0, draft.gradientDir), k -> { draft.gradientDir = k; changed(); })));
                    }
                }
                break;
            }
            case 1:
                card.addView(colorRow(group == 0 ? "لون الحرف" : group == 3 ? "رمز الحذف" : group == 4 ? "رمز Shift" : group == 5 ? "نص ?123" : group == 6 ? "أرقام الصف" : "لون الرمز",
                        textColor(t), c -> setTextColor(t, c)));
                if (group == 0) { card.addView(ui.divider()); card.addView(colorRow("التلميحات", t.hint, c -> t.hint = c)); }
                break;
            case 2: {
                boolean on = draft.outlineColor != 0;
                card.addView(ui.switchRow("لون الإطار", null, on, v -> { draft.outlineColor = v ? Col.alpha(t.text, 0.5f) : 0; changed(); }));
                if (on) {
                    card.addView(colorRow("لون الإطار", draft.outlineColor, c -> draft.outlineColor = c));
                    card.addView(ui.slider("سماكة الإطار", 5, 40, Math.round(draft.outlineDp * 10), "", v -> { draft.outlineDp = v / 10f; refresh(); }));
                    card.addView(ui.switchRow("التدرّج المنعكس", "يتدرّج إطار الزر بعكس تدرّج سطحه.", draft.reflectedGradient, v -> { draft.reflectedGradient = v; changed(); }));
                }
                card.addView(ui.divider());
                card.addView(colorRow("حواف زجاجية", draft.glassEdge, c -> draft.glassEdge = c));
                card.addView(colorRow("لمعان زجاجي", draft.glassSheen, c -> draft.glassSheen = c));
                body.addView(card);
                body.addView(ui.note("حافة مضيئة من زاوية اليسار فوق وزاوية اليمين تحت تنحف حتى تختفي، ولمعة متدرجة تمر من منتصف الزر. الشفافية في اللون تتحكم بقوتها."));
                card = null;
                break;
            }
            case 3: {
                boolean on = draft.softShadow != 0;
                card.addView(ui.switchRow("لون الظل", null, on, v -> { draft.softShadow = v ? 0x59000000 : 0; changed(); }));
                if (on) card.addView(colorRow("لون الظل", draft.softShadow, c -> draft.softShadow = c));
                body.addView(card);
                body.addView(ui.note("ظل ناعم تحت كل زر. لا يظهر والأزرار شفافة (فوق صورة أو مع الخلفية الشفافة)."));
                card = null;
                break;
            }
            default:
                card.addView(colorRow("الزر عند الضغط", t.keyPressed, c -> t.keyPressed = c));
                card.addView(colorRow("فقاعة الحرف", t.preview, c -> { t.preview = c; t.previewBottom = c; }));
                card.addView(colorRow("نص الفقاعة", t.previewText, c -> t.previewText = c));
                card.addView(colorRow("التحديد", t.selected, c -> t.selected = c));
        }
        if (card != null) body.addView(card);
        shapeChooser();
    }

    private int keyColor(KTheme t, boolean bottom) {
        switch (group) {
            case 0: return bottom ? t.keyBottom : t.key;
            case 1: return bottom ? t.keyFnBottom : t.keyFn;
            case 2: return bottom ? t.accentDeep : t.accentStart;
            case 3: return t.deleteKey != 0 ? t.deleteKey : t.keyFn;
            case 4: return t.shiftKey != 0 ? t.shiftKey : t.keyFn;
            case 5: return t.modeKey != 0 ? t.modeKey : t.keyFn;
            default: return t.digitKey != 0 ? t.digitKey : t.key;
        }
    }

    private void setKeyColor(KTheme t, boolean bottom, int c) {
        switch (group) {
            case 0: if (bottom) t.keyBottom = c; else { boolean same = t.keyBottom == t.key; t.key = c; if (same) t.keyBottom = c; } break;
            case 1: if (bottom) t.keyFnBottom = c; else { boolean same = t.keyFnBottom == t.keyFn; t.keyFn = c; if (same) t.keyFnBottom = c; } break;
            case 2: if (bottom) t.accentDeep = c; else { boolean same = t.accentDeep == t.accentStart; t.accent = c; t.accentStart = c; if (same) t.accentDeep = c; } break;
            case 3: t.deleteKey = c; break;
            case 4: t.shiftKey = c; break;
            case 5: t.modeKey = c; break;
            default: t.digitKey = c;
        }
    }

    private int textColor(KTheme t) {
        switch (group) {
            case 0: return t.text;
            case 1: return t.textFn;
            case 2: return t.accentText;
            case 3: return t.deleteText != 0 ? t.deleteText : t.textFn;
            case 4: return t.shiftText != 0 ? t.shiftText : t.textFn;
            case 5: return t.modeText != 0 ? t.modeText : t.textFn;
            default: return t.digitText != 0 ? t.digitText : t.text;
        }
    }

    private void setTextColor(KTheme t, int c) {
        switch (group) {
            case 0: t.text = c; break;
            case 1: t.textFn = c; break;
            case 2: t.accentText = c; break;
            case 3: t.deleteText = c; break;
            case 4: t.shiftText = c; break;
            case 5: t.modeText = c; break;
            default: t.digitText = c;
        }
    }

    private void shapeChooser() {
        body.addView(ui.header("شكل الأزرار"));
        String[] labels = new String[3 + Shapes.IDS.length - 1];
        labels[0] = "عادي"; labels[1] = "قلم رصاص"; labels[2] = "إكسبريسف";
        for (int i = 1; i < Shapes.IDS.length; i++) labels[2 + i] = Shapes.NAMES[i];
        int cur = draft.sketch ? 1 : draft.expressive ? 2 : 0;
        for (int i = 1; i < Shapes.IDS.length; i++) if (Shapes.IDS[i].equals(draft.contour)) cur = 2 + i;
        GridLayout g = new GridLayout(a);
        g.setColumnCount(3);
        g.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView c = ui.chip(labels[i], 0, i == cur);
            c.setOnClickListener(v -> {
                draft.sketch = k == 1;
                draft.expressive = k == 2;
                draft.contour = k >= 3 ? Shapes.IDS[k - 2] : "ROUNDED";
                changed();
            });
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            gp.width = 0;
            gp.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            g.addView(c, gp);
        }
        body.addView(g);
        String expl;
        if (draft.sketch) expl = "أزرار كأنها مرسومة باليد بألوانك. يرسم القلم بلون الحرف، وإذا فعّلت لون الإطار رسم به. ولنسخة الورق الجاهزة اختر «قلم رصاص على ورق» من الخلفية ← ابدأ من ثيم.";
        else if (draft.expressive) expl = "بأسلوب Material 3 Expressive: لكل نوع من الأزرار شكل، ويتغيّر شكل الزر وأنت تضغطه ثم يرتدّ بنعومة. لألوان خلفية هاتفك اختر «ماتيريال إكسبريسف» من الخلفية ← ابدأ من ثيم.";
        else if (!"ROUNDED".equals(draft.contour)) expl = "شكل «" + Shapes.name(draft.contour) + "» لكل الأزرار. بعض الأشكال تتبدّل بين زر وآخر لتتداخل، وزر المسافة والإدخال يبقيان بسيطين.";
        else expl = "أزرار مستديرة الزوايا بانحناء الثيم أو انحنائك.";
        body.addView(ui.note(expl));
    }

    private void orderTab() {
        LinearLayout card = ui.card();
        card.addView(ui.valueRow("ترتيب الأزرار", "ترتيب الحروف والأزرار الخاصة يُعدّل من صفحة «ترتيب الأزرار»", null, () -> Pages.open(a, "key_order")));
        body.addView(card);
        body.addView(ui.note("الثيم يحفظ ألوانه وشكله؛ وترتيب الأزرار يبقى كما تختاره في الكيبورد."));
    }

    private void sizeTab() {
        LinearLayout card = ui.card();
        card.addView(ui.switchRow("انحناء مخصص للأزرار", "يستخدم انحناء الثيم الذي بدأت منه", draft.radiusPct >= 0, on -> { draft.radiusPct = on ? 24 : -1; changed(); }));
        if (draft.radiusPct >= 0) card.addView(ui.slider("درجة الانحناء", 0, 50, draft.radiusPct, "%", v -> { draft.radiusPct = v; refresh(); }));
        card.addView(ui.divider());
        card.addView(ui.slider("ارتفاع الأزرار (ثلاثي الأبعاد)", 0, 8, Math.round(draft.keyDepthDp), " dp", v -> { draft.keyDepthDp = v; refresh(); }));
        card.addView(ui.divider());
        card.addView(ui.switchRow("حروف RGB متحركة", "ألوان قوس قزح تمشي على الحروف والأيقونات مثل إضاءة كيبوردات الألعاب. لون الحرف الذي اخترته يُستبدل بها", draft.rgb > 0, on -> { draft.rgb = on ? 4 : 0; changed(); }));
        if (draft.rgb > 0) card.addView(ui.slider("سرعة الألوان", 1, 10, draft.rgb, "", v -> { draft.rgb = v; refresh(); }));
        body.addView(card);
        body.addView(ui.note("حجم الكيبورد نفسه وحجم الحروف من الإعدادات ← المظهر."));
    }

    private void fontTab() {
        String[] ids = {null, "app", "ayman", "system"};
        String[] labels = {"(الافتراضي)", "خط الكيبورد", "خط إيفون", "خط النظام"};
        LinearLayout card = ui.card();
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            boolean on = id == null ? draft.font == null : id.equals(draft.font);
            LinearLayout r = ui.valueRow(labels[i], i == 0 ? "خط الحروف من إعدادات «الخطوط»" : null, on ? "✓" : "", () -> { draft.font = id; changed(); });
            if (i > 0) card.addView(ui.divider());
            card.addView(r);
        }
        body.addView(card);
    }

    private void bgTab() {
        KTheme t = target();
        LinearLayout card = ui.card();
        card.addView(colorRow("لون الخلفية", t.bg, c -> t.bg = c));
        boolean glowOn = t.glow != 0;
        card.addView(ui.switchRow("توهّج", "توهّج ملوّن خلف الأزرار", glowOn, on -> { t.glow = on ? Col.alpha(t.accent, 0.25f) : 0; changed(); }));
        if (glowOn) card.addView(colorRow("لون التوهّج", t.glow, c -> t.glow = c));
        body.addView(card);

        body.addView(ui.header("صورة الخلفية"));
        LinearLayout img = ui.card();
        boolean has = draft.bgImage != null;
        LinearLayout btns = ui.row();
        btns.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(6));
        btns.addView(ui.primary(has ? "تغيير الصورة" : "اختيار صورة", this::pickBg), new LinearLayout.LayoutParams(0, -2, 1));
        if (has) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMarginStart(ui.dp(8));
            btns.addView(ui.secondary("إزالة", () -> { draft.bgImage = null; changed(); }), p);
        }
        img.addView(btns);
        img.addView(ui.note("تُحفظ مع الثيم، وتُرسل معه عند المشاركة أو الحفظ كملف."));
        img.addView(ui.note("حتى 2 ميغابايت، ونصغّر الصور الكبيرة تلقائياً"));
        if (has) {
            img.addView(ui.valueRow("ألوان من الصورة", "يلوّن الأزرار والخلفية بألوان الصورة، فاتحاً أو غامقاً حسبها. لا تخرج الصورة من جوالك، والتراجع يعيد ألوانك.", null, this::coloursFromImage));
            img.addView(ui.slider("تعتيم الصورة", 0, 80, draft.bgDim, "%", v -> { draft.bgDim = v; refresh(); }));
            img.addView(ui.slider("تمويه الصورة", 0, 25, draft.bgBlur, "", v -> { draft.bgBlur = v; refresh(); }));
        }
        body.addView(img);
        body.addView(ui.note("الأزرار تصير شبه شفافة فوق الصورة لتظهر من خلفها."));

        body.addView(ui.header("النهار والليل"));
        LinearLayout dn = ui.card();
        boolean two = draft.nightColors != null;
        dn.addView(ui.switchRow("ألوان للنهار وألوان لليل", two ? "يتبدّل الثيم وحده مع الوضع الليلي في الهاتف" : "مطفأ: نفس الألوان في الوضعين", two, on -> {
            if (on) { draft.nightColors = new KTheme(); draft.nightColors.apply(draft.toJson()); draft.nightColors.nightColors = null; }
            else { draft.nightColors = null; editNight = false; }
            changed();
        }));
        if (two) {
            dn.addView(ui.tv("   تعدّل الآن ألوان:", 13, ui.muted, 500));
            LinearLayout seg = ui.segmented(new String[]{"النهار", "الليل"}, editNight ? 1 : 0, k -> { editNight = k == 1; changed(); });
            LinearLayout.LayoutParams p = ui.margins(-1, -2, 16, 6, 16, 12);
            dn.addView(seg, p);
        }
        body.addView(dn);
    }

    private void pickBg() {
        PickActivity.open(a, new String[]{"image/*"}, uri -> {
            File f = Img.importImage(a, uri, new File(a.getFilesDir(), "theme/bg/" + draft.id + "_" + System.currentTimeMillis() + ".jpg"));
            if (f == null) { ui.toast("تعذّرت قراءة الصورة"); return; }
            draft.bgImage = "file:" + f.getPath();
            draft.bgScene = 0;
            changed();
        });
    }

    private void coloursFromImage() {
        if (draft.bgImage == null) return;
        Bitmap b = draft.bgImage.startsWith("gen:") ? Scenes.gen(draft.bgImage) : Img.load(draft.bgImage.substring(5), 640);
        if (b == null) return;
        new AlertDialog.Builder(a).setTitle("ألوان من الصورة").setItems(new String[]{"فاتح", "داكن"}, (d, w) -> {
            ThemeMaker.recolour(target(), b, w == 1);
            changed();
        }).show();
    }

    private void picsTab() {
        body.addView(ui.note("اضغط زراً لتضع عليه صورة. تبقى الصورة في مكان الزر نفسه بكل اللغات، والمسافة والإدخال وغيرها بنوعها."));
        String slot = slotName(picSlot);
        TextView which = ui.tv(slot == null ? "لم تختر زراً بعد" : "الزر المختار: " + (picSlot.label == null || picSlot.label.isEmpty() ? slot : picSlot.label), 14, ui.text2, 600);
        which.setPadding(ui.dp(18), ui.dp(4), ui.dp(18), ui.dp(8));
        body.addView(which);
        if (slot == null) return;
        body.addView(ui.note("اختر صورة للزر المحدد من جهازك أو من الرسومات الجاهزة."));
        GridLayout g = new GridLayout(a);
        g.setColumnCount(5);
        g.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        for (int i = 0; i < Art.IDS.length; i++) {
            final String id = "art:" + Art.IDS[i];
            View v = new View(a) {
                @Override protected void onDraw(android.graphics.Canvas c) {
                    android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    p.setColor(0xFF2A2A2E);
                    c.drawRoundRect(0, 0, getWidth(), getHeight(), ui.dp(12), ui.dp(12), p);
                    float in = getWidth() * 0.18f;
                    Art.sticker(c, id, new android.graphics.RectF(in, in, getWidth() - in, getHeight() - in), 0xE6FFFFFF);
                }
            };
            v.setContentDescription(Art.NAMES[i]);
            v.setOnClickListener(x -> { draft.keyPics.put(slot, id); changed(); });
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            gp.width = 0;
            gp.height = ui.dp(58);
            gp.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            g.addView(v, gp);
        }
        body.addView(g);
        LinearLayout r = ui.row();
        r.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(4));
        r.addView(ui.secondary("من الجهاز", () -> PickActivity.open(a, new String[]{"image/*"}, uri -> {
            File f = Img.importImage(a, uri, new File(a.getFilesDir(), "theme/pics/" + draft.id + "_" + slot + "_" + System.currentTimeMillis() + ".jpg"));
            if (f != null) { draft.keyPics.put(slot, "file:" + f.getPath()); changed(); }
        })), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.setMarginStart(ui.dp(8));
        r.addView(ui.secondary("بدون زخرفة", () -> { draft.keyPics.remove(slot); changed(); }), p);
        body.addView(r);
    }

    private static String slotName(Mini.Slot s) {
        if (s == null) return null;
        switch (s.role) {
            case KTheme.ROLE_SHIFT: return "shift";
            case KTheme.ROLE_DELETE: return "delete";
            case KTheme.ROLE_MODE: return "symbols";
            case KTheme.ROLE_EMOJI: return "emoji";
            case KTheme.ROLE_LANG: return "lang";
            case KTheme.ROLE_SPACE: return "space";
            case KTheme.ROLE_ACCENT: return "enter";
            default: return "r" + s.row + "c" + s.col;
        }
    }

    private void barTab() {
        KTheme t = target();
        LinearLayout card = ui.card();
        card.addView(colorRow("لون الأيقونات", t.toolbarIcon, c -> t.toolbarIcon = c));
        card.addView(ui.divider());
        card.addView(colorRow("خلفية الأزرار", t.toolbarKey != 0 ? t.toolbarKey : t.keyFn, c -> t.toolbarKey = c));
        body.addView(card);
    }

    // ------------------------------------------------------------------ save
    private void save() {
        LinearLayout box = ui.col(18);
        box.addView(ui.tv("اسم الثيم", 18, ui.text, 600));
        box.addView(ui.note("يُحفظ ضمن «ثيماتي»، ثم تختار تطبيقه الآن أو لاحقاً. ومن هناك تشاركه أو تحفظه كملف."));
        EditText in = new EditText(a);
        in.setText(draft.name);
        in.setSelectAllOnFocus(true);
        in.setTextColor(ui.text);
        in.setBackground(ui.roundStroke(Col.alpha(ui.ink, 0.06f), 14, Col.alpha(ui.ink, 0.12f), 1));
        in.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        box.addView(in, ui.margins(-1, -2, 0, 6, 0, 6));
        LinearLayout btns = ui.row();
        btns.setPadding(0, ui.dp(10), 0, 0);
        Dialog[] dl = new Dialog[1];
        btns.addView(ui.primary("حفظ", () -> {
            String n = in.getText().toString().trim();
            draft.name = n.isEmpty() ? "ثيمي" : n;
            Themes.saveCustom(a, draft);
            live0 = null;
            dl[0].dismiss();
            new AlertDialog.Builder(a).setTitle("حُفظ «" + draft.name + "»").setMessage("تطبّقه الآن على الكيبورد؟")
                    .setPositiveButton("تطبيق الآن", (d, w) -> { Themes.apply(a, Themes.custom(a, draft.id), 1); a.onBackPressed(); })
                    .setNegativeButton("لاحقاً", (d, w) -> a.onBackPressed()).show();
        }), new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(ui.textBtn("إلغاء", () -> dl[0].dismiss()));
        box.addView(btns);
        dl[0] = ui.sheet(box);
        dl[0].show();
    }

}
