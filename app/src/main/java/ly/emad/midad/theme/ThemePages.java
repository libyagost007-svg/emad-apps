package ly.emad.midad.theme;

import android.app.Activity;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.Calendar;
import java.util.List;

import ly.emad.midad.app.Page;
import ly.emad.midad.app.Pages;
import ly.emad.midad.core.Prefs;

/** Settings pages owned by the theme area (spec themes §2.7, §3, §4). */
final class ThemePages {
    private ThemePages() { }

    static void register() {
        Pages.register("appearance", "المظهر", ThemePages::appearance);
        Pages.register("motion", "الحركة", ThemePages::motion);
        Pages.register("motion_transitions", "تأثير تبديل اللغة والأرقام", ThemePages::transitions);
        Pages.register("fonts", "الخطوط", ThemePages::fonts);
        Pages.register("emoji_style", "نمط الإيموجي", ThemePages::emojiStyle);
        Pages.register("theme_editor", "تخصيص الثيم", p -> p.fullView(Editor.build(p.act)));
        Pages.register("suggestion_colors", "ألوان الاقتراحات", ThemePages::suggestionColors);
        Pages.register("theme_schedule", "جدولة الثيم التلقائي", ThemePages::schedule);
    }

    // =====================================================================================================
    // Appearance «المظهر»
    // =====================================================================================================
    static void appearance(Page p) {
        Activity a = p.act;
        History.watch(a);
        Ui ui = new Ui(a);
        p.section("جدولة الثيم");
        p.view(scheduleView(a, ui));

        p.section("ألوانك");
        String cur = Prefs.s(a, "theme", "ios");
        KTheme custom = Themes.custom(a, cur);
        p.nav(custom != null ? "تعديل ألوان «" + custom.name + "»" : "صمّم ثيماً بألوانك",
                "كل لون في الكيبورد: الخلفية، الأزرار، النصوص، زر الإدخال… مع معاينة مباشرة", "palette", () -> Editor.open(a, custom));
        p.nav("ثيم من صورة", "اختر صورة فيأخذ الكيبورد ألوانه منها، وتصير خلفيته", "image", () -> Gallery.fromImage(a, false));
        p.nav("ثيم من لقطة كيبورد", "اختر لقطة شاشة لأي كيبورد فيُصنع ثيم بألوانه: الخلفية والأزرار والحروف وزر الإدخال، ثم عدّله واحفظه", "camera",
                () -> Gallery.fromImage(a, true));

        p.section("الخلفية والزجاج");
        p.view(bgImageRow(a, ui));
        if (Themes.resolve(a, cur, Themes.AUTO).hasOwnBackground())
            p.note("الثيم المختار له خلفيته الخاصة، فبتظهر بدل صورتك طول ما هو مختار.");
        p.slider("bg_dim", "تعتيم الصورة", null, 0, 80, 35, "%");
        p.toggle("bg_contrast", "تباين تلقائي مع الصورة", "على صورة فاتحة تصير الأزرار فاتحة وحروفها غامقة، وعلى صورة داكنة العكس، حتى تبقى الحروف واضحة.", true);
        p.toggle("glass_blur", "أزرار زجاجية مضببة", "تظهر الصورة مضببة خلف كل زر", true);
        p.slider("glass_tint", "بياض الزجاج", null, 0, 50, 14, "%");
        p.toggle("behind_glass", "زجاج سائل", "تموّج وانكسار للصورة عند حواف الأزرار (أندرويد 13 أو أحدث). مع الخلفية الشفافة يظهر لمعان فقط.", false);
        p.toggle("blur_behind", "خلفية شفافة مع بلور", "يظهر التطبيق خلف الكيبورد مضبباً. يتوقف تلقائياً في وضع توفير الطاقة", false);
        if (Build.VERSION.SDK_INT < 31) p.note("الخلفية الشفافة مع البلور تحتاج أندرويد 12 أو أحدث.");
        p.slider("behind_blur", "بلور الخلفية", "عند 0: بدون بلور: زجاج صافي يبان التطبيق من خلاله بوضوح.", 0, 80, 30, "");
        p.slider("bg_opacity", "كثافة لون الخلفية", null, 0, 90, 55, "%");
        p.slider("behind_key_opacity", "وضوح الأزرار", null, 20, 100, 100, "%");
        p.toggle("popup_blur", "معاينة وقوائم مضببة", "المعاينة عند الضغط وخيارات الضغط المطوّل", true);
        p.slider("blur_radius", "قوة التضبيب", null, 2, 30, 13, "");

        p.section("شكل الأزرار");
        p.toggle("key_borders", "خلفية الأزرار", "إظهار جسم خلف كل زر", true);
        p.toggle("key_round_custom", "انحناء مخصص", "بدلاً من انحناء الثيم", true);
        p.slider("key_round", "درجة الانحناء", null, 0, 50, 50, "%");
        p.toggle("key_squircle", "زوايا سكويركل", "انحناء ناعم متصل مثل أيقونات الآيفون", true);
        p.toggle("key_outline", "إطار حول الأزرار", null, false);
        p.slider("key_outline_w", "سماكة الإطار", null, 1, 4, 1, " dp");
        p.toggle("small_delete", "زر حذف بحجم زر عادي", null, false);
        p.slider("key_gap_x", "المسافة بين الأزرار بالعرض", null, 0, 250, 100, "%");
        p.slider("key_transparency", "شفافية الأزرار", null, 0, 90, 0, "%");
        p.toggle("glass_keys", "تأثير زجاجي على الأزرار", "حواف مضيئة ولمعان ناعم على كل زر", false);
        p.view(glassKeyColors(a, ui));
        p.note("الشفافية في اللون تتحكم بقوة الحواف أو اللمعان. الثيمات الزجاجية الجاهزة تبقى بألوانها.");
        p.slider("delete_gap", "مسافة زر الحذف عن الحروف", null, 0, 50, 15, "");
        p.toggle("lang_delete_gap", "مسافة خاصة لكل لغة", null, false);
        if (Prefs.b(a, "lang_delete_gap", false)) {
            p.slider("delete_gap_ar", "مسافة زر الحذف · العربية", null, 0, 50, Prefs.i(a, "delete_gap", 15), "");
            p.slider("delete_gap_en", "مسافة زر الحذف · English", null, 0, 50, Prefs.i(a, "delete_gap", 15), "");
        }
        p.toggle("key_3d", "أزرار ثلاثية الأبعاد (3D)", "الزر يرتفع عن قاعدته وينضغط عند اللمس", false);
        p.slider("key_depth", "عمق الزر", null, 2, 8, 2, " dp");

        p.section("الأحرف على الأزرار");
        p.toggle("big_letters", "أحرف كبيرة", "أحرف أكبر ومسافات أضيق بين الأزرار، مثل كيبورد الآيفون", false);
        p.toggle("show_hints", "الأرقام والرموز على المفاتيح", "تظهر بالضغط المطوّل", true);
        p.toggle("letter_digits", "أرقام على حروف الصف الأول", null, true);
        p.toggle("symbol_hints", "رموز على الحروف", "رمز فوق كل حرف مثل كيبورد سامسونج (! @ # + = …) ويُكتب بالضغط المطوّل", false);
        p.link("حجم الأحرف", "من صفحة الخطوط", "font", "fonts");

        p.section("الكيبورد");
        p.slider("height", "ارتفاع المفاتيح", null, 70, 140, 100, "%");
        p.slider("landscape_height", "ارتفاع المفاتيح في الوضع الأفقي", null, 60, 130, 100, "%");
        p.toggle("landscape_apart", "إعدادات منفصلة للوضع الأفقي", "المسافات والحجم ووضع اليد الواحدة تُحفظ للوضع الأفقي وحده", false);
        p.slider("key_row_gap", "المسافة بين صفوف المفاتيح", null, 0, 160, 100, "%");
        p.slider("key_top_gap", "الفراغ فوق أول صف", null, 0, 150, 50, "%");
        p.slider("key_bottom_gap", "الفراغ تحت آخر صف", null, 0, 150, 50, "%");
        p.slider("bottom_gap", "المسافة من أسفل الشاشة", null, -30, 60, 0, " dp");
        p.slider("side_padding", "المسافة من الجوانب", null, 0, 40, 0, " dp");
        p.choiceInt("hide_key_side", "مكان زر إخفاء الكيبورد", null, new int[]{0, 1, 2}, new String[]{"تلقائي", "يمين", "يسار"}, 0);
        p.slider("kb_corners", "انحناء الزاويتين العلويتين", null, 0, 36, 20, " dp");
        p.toggle("number_row", "صف الأرقام", null, true);
        p.choiceInt("one_handed", "وضع اليد الواحدة", null, new int[]{0, 1, 2}, new String[]{"متوقف", "يمين", "يسار"}, 0);
        p.choiceInt("split_keyboard", "الكيبورد المقسوم", null, new int[]{0, 1, 2}, new String[]{"متوقف", "الشاشات العريضة", "دائماً"}, 0);
        p.toggle("floating_keyboard", "الكيبورد العائم", null, false);

        p.section("شريط الأدوات");
        p.slider("toolbar_size", "حجم الشريط", null, 70, 120, 100, "%");
        p.toggle("new_kb_icons", "الأيقونات الجديدة في الكيبورد", null, false);
        p.toggle("toolbar_hidden", "إخفاء الشريط", null, false);
        p.toggle("bar_keep_suggestions", "إبقاء الاقتراحات والشريط مخفي", null, false);
        p.toggle("hide_delete_undo", "إخفاء زر التراجع عن الحذف", null, false);
        p.toggle("bar_emoji_button", "زر الإيموجي بجانب الاقتراحات", null, true);
        p.toggle("toolbar_mirror", "عكس اتجاه شريط الأدوات", null, false);
        p.toggle("toolbar_borders", "إطار حول أزرار الشريط", null, true);
        p.choiceInt("toolbar_shape", "شكل أزرار الشريط", null, new int[]{0, 1, 2}, new String[]{"مثل الأزرار", "دائرية", "مربعة"}, 0);
        p.link("أزرار الشريط", "مكان كل أداة: الشريط، داخل زر ⋯، أو إخفاء", "layout", "toolbar");
        p.toggle("quick_row", "سطر الإجراءات السريعة", null, false);
        p.link("أزرار السطر السريع", null, "shortcut", "quick_row");

        p.section("روابط الثيمات");
        p.toggle("theme_links", "مشاركة الثيمات كروابط", "عند إيقافها يختفي زر المشاركة ولا تُفتح الثيمات من الروابط", true);
        p.toggle("theme_link_card", "إرفاق صورة الثيم عند المشاركة", "صورة فيها الكيبورد واسم الثيم", true);
        p.toggle("theme_link_qr", "إظهار الباركود في الصورة", "الباركود يفتح الرابط", true);

        p.onChange(Themes::invalidate);
        p.owns("theme_schedule_enabled", "theme_night_start", "theme_night_end", "bg_image", "bg_dim", "bg_contrast", "glass_blur", "glass_tint",
                "behind_glass", "blur_behind", "behind_blur", "bg_opacity", "behind_key_opacity", "popup_blur", "blur_radius", "key_borders",
                "key_round_custom", "key_round", "key_squircle", "key_outline", "key_outline_w", "small_delete", "key_gap_x", "key_transparency",
                "glass_keys", "glass_keys_edge", "glass_keys_sheen", "delete_gap", "lang_delete_gap", "delete_gap_ar", "delete_gap_en", "key_3d", "key_depth",
                "big_letters", "show_hints", "letter_digits", "symbol_hints", "height", "landscape_height", "landscape_apart", "key_row_gap", "key_top_gap",
                "key_bottom_gap", "bottom_gap", "side_padding", "hide_key_side", "kb_corners", "number_row", "one_handed", "split_keyboard",
                "floating_keyboard", "toolbar_size", "new_kb_icons", "toolbar_hidden", "bar_keep_suggestions", "hide_delete_undo", "bar_emoji_button",
                "toolbar_mirror", "toolbar_borders", "toolbar_shape", "quick_row", "theme_links", "theme_link_card", "theme_link_qr");
    }

    /** «اختيار صورة خلفية» / «تغيير صورة الخلفية» + «إزالة». */
    private static View bgImageRow(Activity a, Ui ui) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            row.removeAllViews();
            boolean has = Prefs.b(a, "bg_image", false) && Themes.userBgFile(a).exists();
            row.addView(ui.primary(has ? "تغيير صورة الخلفية" : "اختيار صورة خلفية", () -> PickActivity.open(a, new String[]{"image/*"}, uri -> {
                File f = Img.importImage(a, uri, Themes.userBgFile(a));
                if (f == null) { ui.toast("تعذّرت قراءة الصورة"); return; }
                Prefs.put(a, "bg_image", true);
                Themes.invalidate();
                build[0].run();
            })), new LinearLayout.LayoutParams(0, -2, 1));
            if (has) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.setMarginStart(ui.dp(8));
                row.addView(ui.secondary("إزالة", () -> {
                    Prefs.put(a, "bg_image", false);
                    Themes.userBgFile(a).delete();
                    Themes.invalidate();
                    build[0].run();
                }), lp);
            }
        };
        build[0].run();
        return row;
    }

    /** Glass keys colours: segmented «تعديل لون»: الحواف / اللمعان + swatch. */
    private static View glassKeyColors(Activity a, Ui ui) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(10));
        int[] which = {0};
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            box.removeAllViews();
            TextView t = ui.tv("تعديل لون", 13, ui.muted, 500);
            box.addView(t);
            LinearLayout r = ui.row();
            r.addView(ui.segmented(new String[]{"الحواف", "اللمعان"}, which[0], k -> { which[0] = k; build[0].run(); }), new LinearLayout.LayoutParams(0, -2, 1));
            String key = which[0] == 0 ? "glass_keys_edge" : "glass_keys_sheen";
            int def = which[0] == 0 ? 0x99FFFFFF : 0x38FFFFFF;
            ColorPicker.Swatch s = new ColorPicker.Swatch(a, ui, Prefs.i(a, key, def));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ui.dp(38), ui.dp(38));
            sp.setMarginStart(ui.dp(10));
            r.addView(s, sp);
            s.setOnClickListener(v -> ColorPicker.show(a, ui, which[0] == 0 ? "لون الحواف" : "لون اللمعان", Prefs.i(a, key, def), c -> {
                Prefs.put(a, key, c);
                Themes.invalidate();
                build[0].run();
            }));
            box.addView(r, ui.margins(-1, -2, 0, 6, 0, 0));
        };
        build[0].run();
        return box;
    }

    // =====================================================================================================
    // Night schedule (§2.7)
    // =====================================================================================================
    static void schedule(Page p) {
        History.watch(p.act);
        Ui ui = new Ui(p.act);
        p.section("جدولة الثيم التلقائي");
        p.view(scheduleView(p.act, ui));
        p.owns("theme_schedule_enabled", "theme_night_start", "theme_night_end");
    }

    static View scheduleView(Activity a, Ui ui) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            box.removeAllViews();
            boolean on = Prefs.b(a, "theme_schedule_enabled", false);
            box.addView(ui.switchRow("جدولة الثيم التلقائي", "تتبدّل ثيمات الكيبورد التلقائية ومظهر التطبيق التلقائي حسب الساعات التي تحددها.", on, v -> {
                Prefs.put(a, "theme_schedule_enabled", v);
                Themes.invalidate();
                build[0].run();
            }));
            if (on) {
                box.addView(ui.divider());
                box.addView(timeRow(a, ui, "بداية الوضع الليلي", "theme_night_start", 1320, build[0]));
                box.addView(ui.divider());
                box.addView(timeRow(a, ui, "نهاية الوضع الليلي", "theme_night_end", 420, build[0]));
            }
        };
        build[0].run();
        return box;
    }

    private static View timeRow(Activity a, Ui ui, String title, String key, int def, Runnable rebuild) {
        int m = Prefs.i(a, key, def);
        if (m < 0 || m >= 1440) m = def;
        final int mm = m;
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, m / 60);
        k.set(Calendar.MINUTE, m % 60);
        String txt = DateFormat.getTimeFormat(a).format(k.getTime());
        return ui.valueRow(title, null, txt, () -> new TimePickerDialog(a, (v, h, mi) -> {
            Prefs.put(a, key, h * 60 + mi);
            Themes.invalidate();
            rebuild.run();
        }, mm / 60, mm % 60, DateFormat.is24HourFormat(a)).show());
    }

    // =====================================================================================================
    // Motion «الحركة» (§4)
    // =====================================================================================================
    static void motion(Page p) {
        Activity a = p.act;
        History.watch(a);
        Ui ui = new Ui(a);
        p.section("معاينة الحروف");
        p.toggle("key_popup", "معاينة المفتاح عند الضغط", null, true);
        p.choiceInt("preview_speed", "سرعة ظهور الحرف", "سرعة ظهور فقاعة الحرف ونافذة الضغط المطوّل واختفائهما", new int[]{0, 1, 2}, new String[]{"فوري", "سريع", "عادي"}, 1);

        p.section("شريط الأدوات");
        p.toggle("toolbar_animation", "حركة شريط الاختصارات", "ظهور الاختصارات والاقتراحات وسطر الإجراءات السريعة بتلاشٍ ناعم", true);
        p.toggle("panel_animation", "حركة لوحات الكيبورد", "الانتقال بين الحروف والرموز وفتح الحافظة والإيموجي", true);
        p.link("تأثير تبديل اللغة والأرقام", Motion.NAMES[Motion.index(Prefs.s(a, "layout_transition", "slide"))], "motion", "motion_transitions");

        p.section("حركة الزر عند الضغط");
        p.view(pressMotionView(a, ui));

        p.section("الإضاءة عند الضغط");
        Previews.Live light = new Previews.Live(a, ui);
        light.aspect = 1.6f;
        light.radiusDp = 18;
        Runnable refreshLight = () -> {
            KTheme t = Themes.resolve(a, Prefs.s(a, "theme", "ios"), Themes.AUTO);
            Themes.decorate(a, t);
            t.seeThrough = false;
            light.setTheme(t);
        };
        refreshLight.run();
        LinearLayout lw = new LinearLayout(a);
        lw.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(4));
        lw.addView(light, new LinearLayout.LayoutParams(-1, -2));
        p.view(lw);
        p.note("اضغط على المعاينة لتجرّب.");
        p.choiceInt("press_light", "الإضاءة", "يضيء الزر ومن حوله عند الضغط. الموجة تنتشر من إصبعك، والانتشار يلوّن الأزرار المجاورة، والماء تموّجات تضيء الأزرار وهي تمرّ عليها",
                new int[]{0, 1, 2, 3, 4}, new String[]{"إيقاف", "توهج", "موجة", "انتشار", "ماء"}, 0);
        p.toggle("key_aura", "توهج دائم", "الأزرار الملوّنة (الإدخال، Shift، الحذف…) تلوّن ما حولها دائماً", false);
        p.toggle("press_all", "تلوين كل الأزرار", "مع الانتشار فقط", false);
        p.slider("press_spread", "مدى الانتشار", null, 1, 4, 2, "");
        p.slider("press_strength", "قوة اللون", null, 20, 100, 70, "%");
        p.toggle("press_rainbow", "ألوان متغيرة", "بدلاً من لون الثيم: لون جديد مع كل ضغطة يتدرج إلى الذي يليه", false);

        p.section("أشكال عند الضغط");
        p.choiceInt("press_shapes", "أشكال تتطاير من الزر", "أشكال صغيرة تخرج من الزر وتتلاشى، بلون الثيم أو بألوان متغيرة",
                new int[]{0, 1, 2, 3, 4, 5}, new String[]{"بدون", "قلوب", "نجوم", "قطط", "لمعات", "منوّعة"}, 0);

        p.section("الإيموجي");
        p.toggle("emoji_wheel", "تأثير الدولاب عند التمرير", "تنحني شبكة الإيموجي عند الأطراف أثناء التمرير مثل الأسطوانة، وتستوي حين تتوقف", true);

        p.section("الإيماءات");
        p.toggle("gesture_trail", "إظهار أثر السحب", null, true);
        p.toggle("cursor_label_fade", "تلاشي الحروف عند تحريك المؤشر", null, true);

        p.section("التطبيق");
        p.toggle("high_refresh", "أعلى معدل تحديث للشاشة", null, false);
        p.toggle("splash_intro", "شاشة البداية", null, true);

        p.onChange(() -> { Themes.invalidate(); refreshLight.run(); });
        p.owns("key_popup", "preview_speed", "toolbar_animation", "panel_animation", "layout_transition", "press_motion", "press_light", "key_aura",
                "press_all", "press_spread", "press_strength", "press_rainbow", "press_shapes", "emoji_wheel", "gesture_trail", "cursor_label_fade",
                "high_refresh", "splash_intro");
    }

    private static View pressMotionView(Activity a, Ui ui) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        Previews.Live demo = new Previews.Live(a, ui);
        demo.aspect = 1.9f;
        demo.radiusDp = 16;
        KTheme t = Themes.resolve(a, Prefs.s(a, "theme", "ios"), Themes.AUTO);
        Themes.decorate(a, t);
        t.seeThrough = false;
        demo.setTheme(t);
        demo.pressMotion = Math.max(0, Prefs.i(a, "press_motion", 0));
        if (demo.pressMotion == 0) demo.pressMotion = -1;
        box.addView(demo, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout chips = new LinearLayout(a);
        chips.setPadding(0, ui.dp(10), 0, 0);
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            chips.removeAllViews();
            int sel = Prefs.i(a, "press_motion", 0);
            for (int i = 0; i < Motion.PRESS_NAMES.length; i++) {
                final int k = i;
                TextView c = ui.chip(Motion.PRESS_NAMES[i], 0, i == sel);
                c.setOnClickListener(v -> {
                    Prefs.put(a, "press_motion", k);
                    demo.pressMotion = k == 0 ? -1 : k;
                    build[0].run();
                    demo.demoTap();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.setMarginEnd(ui.dp(8));
                chips.addView(c, lp);
            }
        };
        build[0].run();
        box.addView(ui.hscroll(chips));
        return box;
    }

    // =====================================================================================================
    // 20 transitions (§4.1)
    // =====================================================================================================
    static void transitions(Page p) {
        Activity a = p.act;
        Ui ui = new Ui(a);
        p.note("عاين 20 تأثيرًا لتبديل اللغة والأرقام، منها 10 مجانية و10 في Pro.");
        TransitionView tv = new TransitionView(a, ui);
        LinearLayout w = new LinearLayout(a);
        w.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(8));
        w.addView(tv, new LinearLayout.LayoutParams(-1, -2));
        p.fullView(w);
        for (int sec = 0; sec < 2; sec++) {
            p.section(sec == 0 ? "مجاناً" : "برو");
            LinearLayout list = new LinearLayout(a);
            list.setOrientation(LinearLayout.VERTICAL);
            p.view(list);
            for (int i = sec * 10; i < sec * 10 + 10; i++) {
                final int k = i;
                LinearLayout row = ui.row();
                row.setPadding(ui.dp(18), ui.dp(13), ui.dp(18), ui.dp(13));
                row.addView(ui.tv(Motion.NAMES[i], 15, ui.text, 500), new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(ui.tv(Motion.MS[i] + " ms", 12, ui.muted, 500));
                TextView check = ui.tv("", 16, ui.accent, 700);
                check.setMinWidth(ui.dp(28));
                check.setGravity(Gravity.END);
                row.addView(check);
                row.setTag(check);
                row.setOnClickListener(v -> {
                    Prefs.put(a, "layout_transition", Motion.IDS[k]);
                    tv.play(Motion.IDS[k]);
                    refreshChecks(a, list.getRootView());
                });
                list.addView(row);
                if (i % 10 != 9) list.addView(ui.divider());
            }
        }
        p.owns("layout_transition");
        tv.post(() -> refreshChecks(a, tv.getRootView()));
    }

    private static void refreshChecks(Activity a, View root) {
        String cur = Prefs.s(a, "layout_transition", "slide");
        walk(root, cur);
    }

    private static void walk(View v, String cur) {
        if (v instanceof LinearLayout && v.getTag() instanceof TextView) {
            LinearLayout r = (LinearLayout) v;
            TextView name = (TextView) r.getChildAt(0);
            ((TextView) v.getTag()).setText(Motion.NAMES[Motion.index(cur)].contentEquals(name.getText()) ? "✓" : "");
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), cur);
        }
    }

    /** Plays a transition between an Arabic and an English mini keyboard, looping. */
    static final class TransitionView extends View {
        private final Ui ui;
        private KTheme theme;
        private String id;
        private long start;
        private int dir = 1;
        private List<Mini.Slot> slots;
        private final RectF box = new RectF();
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);

        TransitionView(Activity a, Ui ui) {
            super(a);
            this.ui = ui;
            theme = Themes.resolve(a, Prefs.s(a, "theme", "ios"), Themes.AUTO);
            Themes.decorate(a, theme);
            theme.seeThrough = false;
            id = Prefs.s(a, "layout_transition", "slide");
            start = SystemClock.uptimeMillis();
        }

        void play(String id) { this.id = id; start = SystemClock.uptimeMillis(); dir = -dir; invalidate(); }

        @Override protected void onMeasure(int ws, int hs) { int w = MeasureSpec.getSize(ws); setMeasuredDimension(w, Math.round(w / 1.6f)); }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            box.set(0, 0, getWidth(), getHeight());
            theme.scale = box.width() / (390 * d);
            if (slots == null) slots = Mini.layout(box, theme, d);
            long now = SystemClock.uptimeMillis();
            int dur = Motion.duration(id);
            long cycle = dur + 900;
            long t = (now - start) % (cycle * 2);
            boolean second = t >= cycle;
            float p = Math.min(1f, (t % cycle) / (float) dur);
            final boolean arFirst = !second;
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(box, 18 * d, 18 * d, android.graphics.Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            theme.drawBackground(getContext(), c, box, 0, now);
            Motion.draw(c, id, p, second ? -dir : dir, box.width(), box.height(),
                    cv -> keys(cv, arFirst), cv -> keys(cv, !arFirst));
            c.restore();
            postInvalidateOnAnimation();
        }

        private static final String EN = "qwertyuasdfghjzxcvbn";
        private void keys(Canvas cv, boolean arabic) {
            int i = 0;
            for (Mini.Slot s : slots) {
                theme.drawKey(getContext(), cv, s.r, s.role, 0, s.row, s.col);
                if (arabic || s.role != KTheme.ROLE_LETTER) Mini.label(getContext(), cv, theme, s);
                else {
                    tp.setTextAlign(Paint.Align.CENTER);
                    tp.setTextSize(s.r.height() * 0.5f);
                    tp.setTypeface(theme.enFont);
                    tp.setColor(theme.labelColor(s.role, s.row, s.col));
                    Paint.FontMetrics fm = tp.getFontMetrics();
                    cv.drawText(String.valueOf(EN.charAt(i % EN.length())), s.r.centerX(), s.r.centerY() - (fm.ascent + fm.descent) / 2, tp);
                }
                if (s.role == KTheme.ROLE_LETTER) i++;
            }
        }
    }

    // =====================================================================================================
    // Fonts «الخطوط» (§3.3)
    // =====================================================================================================
    static void fonts(Page p) {
        Activity a = p.act;
        History.watch(a);
        Ui ui = new Ui(a);
        p.toggle("font_linked", "خط واحد للعربي والإنجليزي", null, true);
        LinearLayout holder = new LinearLayout(a);
        holder.setOrientation(LinearLayout.VERTICAL);
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            holder.removeAllViews();
            boolean linked = Prefs.b(a, "font_linked", true);
            if (linked) fontList(a, ui, holder, "الخط", "أبجد Abc", "font_ar", "system", build[0]);
            else {
                fontList(a, ui, holder, "الخط العربي", "أبجد هوز", "font_ar", "system", build[0]);
                fontList(a, ui, holder, "الخط الإنجليزي", "Abc Def", "font_latin", "app", build[0]);
            }
            holder.addView(ui.header("خطوط مجانية للتحميل"));
            LinearLayout dl = ui.card();
            for (int i = 0; i < Fonts.FREE.length; i++) {
                String[] f = Fonts.FREE[i];
                if (i > 0) dl.addView(ui.divider());
                dl.addView(downloadRow(a, ui, f, build[0]));
            }
            holder.addView(dl);
            holder.addView(ui.note("الخطوط المجانية تُحمّل من مستودع Google Fonts وترخيصها SIL Open Font License 1.1."));
            LinearLayout add = ui.row();
            add.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(4));
            add.addView(ui.secondary("إضافة خط من ملف", () -> PickActivity.open(a, new String[]{"font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"}, uri -> {
                String name = queryName(a, uri);
                if (name == null) name = "font_" + System.currentTimeMillis() + ".ttf";
                String safe = name.replaceAll("[^\\p{L}\\p{N}._ -]", "_");
                File dest = new File(Fonts.dir(a), safe);
                try (java.io.InputStream in = a.getContentResolver().openInputStream(uri); java.io.OutputStream out = new java.io.FileOutputStream(dest)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    android.graphics.Typeface.createFromFile(dest);
                    ui.toast("أُضيف الخط");
                } catch (Throwable e) { dest.delete(); ui.toast("هذا ليس ملف خط"); }
                build[0].run();
            })), new LinearLayout.LayoutParams(-1, -2));
            holder.addView(add);
            holder.addView(ui.note("الخطوط المضافة تُحفظ داخل التطبيق فقط ويمكنك حذفها في أي وقت."));
        };
        build[0].run();
        p.fullView(holder);
        p.section("الحجم");
        p.slider("text_scale", "حجم الأحرف", null, 60, 170, 100, "%");
        p.toggle("lang_text_scale", "حجم خاص لكل لغة", null, false);
        if (Prefs.b(a, "lang_text_scale", false)) {
            p.slider("text_scale_ar", "حجم الأحرف · العربية", null, 60, 170, Prefs.i(a, "text_scale", 100), "%");
            p.slider("text_scale_en", "حجم الأحرف · English", null, 60, 170, Prefs.i(a, "text_scale", 100), "%");
        }
        p.onChange(() -> { Themes.invalidate(); build[0].run(); });
        p.owns("font_linked", "font_ar", "font_latin", "text_scale", "lang_text_scale", "text_scale_ar", "text_scale_en");
    }

    private static String queryName(Activity a, android.net.Uri uri) {
        try (android.database.Cursor c = a.getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return null;
    }

    private static void fontList(Activity a, Ui ui, LinearLayout holder, String title, String sample, String key, String def, Runnable rebuild) {
        holder.addView(ui.header(title));
        LinearLayout card = ui.card();
        java.util.List<String> ids = new java.util.ArrayList<>(java.util.Arrays.asList("app", "ayman", "system"));
        for (String[] f : Fonts.FREE) if (Fonts.available(a, f[0])) ids.add(f[0]);
        File[] files = Fonts.dir(a).listFiles();
        if (files != null) for (File f : files) {
            String n = f.getName();
            boolean free = false;
            for (String[] fr : Fonts.FREE) if ((fr[0].substring(3) + ".ttf").equals(n)) free = true;
            if (!free && !n.endsWith(".part")) ids.add("file:" + n);
        }
        String cur = Prefs.s(a, key, def);
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            if (i > 0) card.addView(ui.divider());
            LinearLayout row = ui.row();
            row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
            LinearLayout texts = new LinearLayout(a);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(ui.tv(Fonts.label(a, id), 15, ui.text, 500));
            TextView s = ui.tv(sample, 20, ui.text2, 400);
            s.setTypeface(Fonts.get(a, id, false));
            texts.addView(s);
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            TextView check = ui.tv(id.equals(cur) ? "✓" : "", 18, ui.accent, 700);
            row.addView(check);
            if (id.startsWith("file:")) {
                TextView del = ui.tv("حذف", 13, ui.danger, 600);
                del.setPadding(ui.dp(12), ui.dp(6), 0, ui.dp(6));
                del.setOnClickListener(v -> {
                    File f = Fonts.fileFor(a, id);
                    if (f != null) f.delete();
                    Fonts.clearCache();
                    if (id.equals(Prefs.s(a, "font_ar", "system"))) Prefs.put(a, "font_ar", "system");
                    if (id.equals(Prefs.s(a, "font_latin", "app"))) Prefs.put(a, "font_latin", "app");
                    Themes.invalidate();
                    rebuild.run();
                });
                row.addView(del);
            }
            row.setOnClickListener(v -> { Prefs.put(a, key, id); Themes.invalidate(); rebuild.run(); });
            card.addView(row);
        }
        holder.addView(card);
    }

    private static View downloadRow(Activity a, Ui ui, String[] f, Runnable rebuild) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(ui.tv(f[1], 15, ui.text, 500));
        texts.addView(ui.tv("SIL Open Font License 1.1", 11.5f, ui.muted, 400));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        boolean have = Fonts.available(a, f[0]);
        TextView b = ui.tv(have ? "حذف" : "تحميل", 13, have ? ui.danger : ui.accent, 600);
        b.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        b.setBackground(ui.roundStroke(0, 100, Col.alpha(ui.ink, 0.12f), 1));
        b.setOnClickListener(v -> {
            if (Fonts.available(a, f[0])) {
                File ff = Fonts.fileFor(a, f[0]);
                if (ff != null) ff.delete();
                Fonts.clearCache();
                Themes.invalidate();
                rebuild.run();
                return;
            }
            b.setEnabled(false);
            Fonts.download(f[2], Fonts.fileFor(a, f[0]), (pc, done, err) -> {
                if (!done) { b.setText(pc >= 0 ? "جارٍ التحميل… " + pc + "٪" : "جارٍ التحميل…"); return; }
                if (err != null) { ui.toast("تعذّر التحميل: " + err); b.setEnabled(true); b.setText("تحميل"); return; }
                new Thread(() -> {
                    try (java.io.InputStream in = new java.net.URL(f[3]).openStream();
                         java.io.OutputStream out = new java.io.FileOutputStream(new File(Fonts.dir(a), f[0].substring(3) + "_OFL.txt"))) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    } catch (Exception ignored) { }
                }).start();
                Fonts.clearCache();
                Themes.invalidate();
                rebuild.run();
            });
        });
        row.addView(b);
        return row;
    }

    // =====================================================================================================
    // Emoji style (§3.4)
    // =====================================================================================================
    static void emojiStyle(Page p) {
        Activity a = p.act;
        Ui ui = new Ui(a);
        LinearLayout holder = new LinearLayout(a);
        holder.setOrientation(LinearLayout.VERTICAL);
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            holder.removeAllViews();
            String cur = Prefs.s(a, "emoji_style", "system");
            holder.addView(emojiCard(a, ui, "system", "إيموجي الهاتف", "شكل الإيموجي الأصلي في هاتفك", null, null, cur, build[0]));
            for (String[] pk : EmojiStyles.PACKS) {
                if (!EmojiStyles.supported(pk)) continue;
                holder.addView(emojiCard(a, ui, pk[0], pk[1], pk[2], pk[3], pk, cur, build[0]));
            }
            holder.addView(ui.header("خطوط إيموجي من ملفاتك"));
            File[] fs = EmojiStyles.dir(a).listFiles();
            if (fs != null) for (File f : fs) if (f.getName().startsWith("user_"))
                holder.addView(emojiCard(a, ui, "file:" + f.getName().substring(5), f.getName().substring(5), "خط إيموجي أضفته من ملفاتك", null, null, cur, build[0]));
            LinearLayout add = ui.row();
            add.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
            add.addView(ui.secondary("إضافة خط إيموجي من ملف", () -> PickActivity.open(a, new String[]{"*/*"}, uri -> {
                String n = queryName(a, uri);
                String id = EmojiStyles.importFile(a, uri, n == null ? "emoji.ttf" : n);
                if (id == null) ui.toast("هذا ليس خط إيموجي يعمل على هذا الهاتف");
                else { Prefs.put(a, "emoji_style", id); EmojiStyles.clear(); }
                build[0].run();
            })), new LinearLayout.LayoutParams(-1, -2));
            holder.addView(add);
            holder.addView(ui.note("خط بصيغة CBDT، أو COLR على أندرويد 13 أو أحدث."));
            holder.addView(ui.note("النمط يغيّر شكل الإيموجي داخل الكيبورد فقط. الإيموجي تُرسل كرموز عادية، فيراها الطرف الآخر بشكل إيموجي هاتفه."));
        };
        build[0].run();
        p.fullView(holder);
        p.owns("emoji_style");
    }

    private static View emojiCard(Activity a, Ui ui, String id, String name, String desc, String licence, String[] pack, String cur, Runnable rebuild) {
        LinearLayout card = ui.card();
        card.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(12));
        boolean have = "system".equals(id) || EmojiStyles.downloaded(a, id);
        android.graphics.Typeface tf = null;
        if (!"system".equals(id) && have) try { tf = android.graphics.Typeface.createFromFile(EmojiStyles.file(a, id)); } catch (Throwable ignored) { }
        final android.graphics.Typeface face = tf;
        View strip = new View(a) {
            final Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onMeasure(int ws, int hs) { int w = MeasureSpec.getSize(ws); setMeasuredDimension(w, w / 3); }
            @Override protected void onDraw(Canvas c) {
                pp.setColor(Col.alpha(ui.ink, 0.05f));
                c.drawRoundRect(0, 0, getWidth(), getHeight(), ui.dp(14), ui.dp(14), pp);
                pp.setTypeface(face);
                pp.setTextSize(getHeight() * 0.36f);
                pp.setTextAlign(Paint.Align.CENTER);
                pp.setColor(0xFF000000);
                String[] e = {"😀", "😍", "🥳", "👍", "❤️", "🔥"};
                for (int i = 0; i < e.length; i++) c.drawText(e[i], getWidth() * (i + 0.5f) / e.length, getHeight() * 0.63f, pp);
            }
        };
        card.addView(strip, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(2), ui.dp(10), ui.dp(2), 0);
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(ui.tv(name, 16, ui.text, 700));
        texts.addView(ui.tv(desc, 12, ui.muted, 400));
        if (licence != null) texts.addView(ui.tv(licence, 11, ui.muted, 400));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.VERTICAL);
        btns.setGravity(Gravity.END);
        if (id.equals(cur)) btns.addView(ui.tv("✓ مختار", 13, ui.accent, 700));
        else if (have) {
            TextView use = ui.tv("استخدام", 13, ui.accent, 600);
            use.setPadding(ui.dp(14), ui.dp(7), ui.dp(14), ui.dp(7));
            use.setBackground(ui.roundStroke(0, 100, Col.alpha(ui.ink, 0.12f), 1));
            use.setOnClickListener(v -> { Prefs.put(a, "emoji_style", id); EmojiStyles.clear(); rebuild.run(); });
            btns.addView(use);
        } else if (pack != null) {
            TextView dl = ui.tv("تحميل (" + pack[4] + " ميغابايت)", 13, ui.accent, 600);
            dl.setPadding(ui.dp(14), ui.dp(7), ui.dp(14), ui.dp(7));
            dl.setBackground(ui.roundStroke(0, 100, Col.alpha(ui.ink, 0.12f), 1));
            dl.setOnClickListener(v -> {
                dl.setEnabled(false);
                EmojiStyles.download(a, pack, (pc, done, err) -> {
                    if (!done) { dl.setText(pc >= 0 ? "جارٍ التحميل… " + pc + "٪" : "جارٍ التحميل…"); return; }
                    if (err != null) { ui.toast("تعذّر التحميل: " + err); dl.setEnabled(true); dl.setText("تحميل (" + pack[4] + " ميغابايت)"); return; }
                    rebuild.run();
                });
            });
            btns.addView(dl);
        }
        if (have && !"system".equals(id)) {
            TextView del = ui.tv("حذف", 12.5f, ui.danger, 600);
            del.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), 0);
            del.setOnClickListener(v -> {
                EmojiStyles.file(a, id).delete();
                if (id.equals(Prefs.s(a, "emoji_style", "system"))) Prefs.put(a, "emoji_style", "system");
                EmojiStyles.clear();
                rebuild.run();
            });
            btns.addView(del);
        }
        row.addView(btns);
        card.addView(row);
        return card;
    }

    // =====================================================================================================
    // Suggestion colours (§3.5)
    // =====================================================================================================
    static void suggestionColors(Page p) {
        Activity a = p.act;
        History.watch(a);
        Ui ui = new Ui(a);
        LinearLayout holder = new LinearLayout(a);
        holder.setOrientation(LinearLayout.VERTICAL);
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            holder.removeAllViews();
            holder.addView(suggestionRow(a, ui, "لون الاقتراحات", "suggestion_color", false, build[0]));
            holder.addView(ui.divider());
            holder.addView(suggestionRow(a, ui, "لون الاقتراحات المميّزة", "suggestion_highlight_color", true, build[0]));
        };
        build[0].run();
        p.view(holder);
        p.slider("suggestion_text_scale", "حجم خط الاقتراحات", null, 75, 150, 100, "%");
        p.toggle("suggestion_contrast", "تباين تلقائي", "يضبط اللون عند الحاجة حتى تبقى الكلمات واضحة على خلفية الكيبورد.", true);
        p.owns("suggestion_color", "suggestion_highlight_color", "suggestion_text_scale", "suggestion_contrast");
    }

    private static View suggestionRow(Activity a, Ui ui, String title, String key, boolean highlight, Runnable rebuild) {
        int v = Prefs.i(a, key, 0);
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(ui.tv(title, 15, ui.text, 500));
        texts.addView(ui.tv(v == 0 ? "لون الثيم" : Col.hex(v), 12, ui.muted, 400));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        KTheme t = KTheme.current(a);
        ColorPicker.Swatch s = new ColorPicker.Swatch(a, ui, v != 0 ? v : (highlight ? t.selected : t.text));
        row.addView(s, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)));
        row.setOnClickListener(x -> suggestionSheet(a, ui, title, key, highlight, rebuild));
        return row;
    }

    private static void suggestionSheet(Activity a, Ui ui, String title, String key, boolean highlight, Runnable rebuild) {
        KTheme t = KTheme.current(a);
        int[] cur = {Prefs.i(a, key, 0)};
        LinearLayout box = ui.col(16);
        box.addView(ui.tv(title, 18, ui.text, 600));
        TextView chip = ui.tv("معاينة الاقتراح", 17, 0, 500);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(10));
        LinearLayout strip = ui.row();
        strip.setGravity(Gravity.CENTER);
        strip.setPadding(0, ui.dp(16), 0, ui.dp(16));
        strip.setBackground(Ui.round(Col.over(t.bg, 0xFF000000), ui.dp(16)));
        strip.addView(chip);
        Runnable paint = () -> {
            int c = cur[0] != 0 ? cur[0] : (highlight ? t.selected : t.text);
            chip.setTextColor(highlight ? Col.contrastText(c) : c);
            chip.setBackground(highlight ? Ui.round(c, ui.dp(100)) : null);
        };
        paint.run();
        box.addView(strip, ui.margins(-1, -2, 0, 12, 0, 12));
        LinearLayout sw = new LinearLayout(a);
        android.widget.GridLayout g = new android.widget.GridLayout(a);
        g.setColumnCount(11);
        for (int s : ColorPicker.SWATCHES) {
            ColorPicker.Swatch v = new ColorPicker.Swatch(a, ui, s);
            v.setOnClickListener(x -> {
                cur[0] = s;
                paint.run();
                chip.setScaleX(1f); chip.setScaleY(1f);
                chip.animate().scaleX(1.18f).scaleY(1.18f).setDuration(140).withEndAction(() -> chip.animate().scaleX(1f).scaleY(1f).setDuration(260)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start()).start();
            });
            android.widget.GridLayout.LayoutParams gp = new android.widget.GridLayout.LayoutParams(android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED),
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f));
            gp.width = 0;
            gp.height = ui.dp(28);
            g.addView(v, gp);
        }
        box.addView(g);
        box.addView(ui.textBtn("ألوان أخرى…", () -> ColorPicker.show(a, ui, title, cur[0] != 0 ? cur[0] : t.text, c -> { cur[0] = c; paint.run(); })));
        LinearLayout btns = ui.row();
        btns.setPadding(0, ui.dp(10), 0, 0);
        Dialog[] dl = new Dialog[1];
        btns.addView(ui.primary("حفظ", () -> { Prefs.put(a, key, cur[0]); dl[0].dismiss(); rebuild.run(); }), new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(ui.textBtn("الافتراضي", () -> { Prefs.put(a, key, 0); dl[0].dismiss(); rebuild.run(); }));
        box.addView(btns);
        box.addView(sw);
        dl[0] = ui.sheet(box);
        dl[0].show();
    }
}
