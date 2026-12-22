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
        Pages.register("emoji_style", "الإيموجي", ThemePages::emojiStyle);
        Pages.register("emoji_page_design", "تصميم صفحة الإيموجي", ly.emad.midad.tools.EmojiSettings::designer);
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
        // Top: the automatic schedule card (no section title, as in the original)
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
        java.util.function.BooleanSupplier hasImg = () -> Prefs.b(a, "bg_image", false) && Themes.userBgFile(a).exists();
        p.view(bgImageRow(a, ui, p));
        if (Themes.resolve(a, cur, Themes.AUTO).hasOwnBackground())
            p.note("الثيم المختار له خلفيته الخاصة، فبتظهر بدل صورتك طول ما هو مختار.");
        p.slider("bg_dim", "تعتيم الصورة", null, 0, 80, 35, "%").when(hasImg);
        p.toggle("bg_contrast", "تباين تلقائي مع الصورة", "على صورة فاتحة تصير الأزرار فاتحة وحروفها غامقة، وعلى صورة داكنة العكس، لتُقرأ الحروف دون تعتيم الصورة. يعمل مع صور الثيمات أيضاً", true).when(hasImg);
        p.toggle("glass_blur", "أزرار زجاجية مضببة", "تظهر الصورة مضببة خلف كل زر", true).when(hasImg);
        p.slider("glass_tint", "بياض الزجاج", null, 0, 50, 14, "%").when(() -> hasImg.getAsBoolean() && Prefs.b(a, "glass_blur", true));
        p.toggle("behind_glass", "زجاج سائل", "مع صورة خلفية: تتموّج الصورة عند حواف الكيبورد مثل زجاج اللانشر (أندرويد 13+). مع الخلفية الشفافة: لمعة على سطح الكيبورد فقط، لأن أندرويد لا يسمح بتمويج التطبيق الذي خلفه.", false);
        if (Build.VERSION.SDK_INT >= 31) {
            java.util.function.BooleanSupplier behind = () -> Prefs.b(a, "blur_behind", false);
            p.toggle("blur_behind", "خلفية شفافة مع بلور", "يظهر التطبيق خلف الكيبورد مضبباً. يتوقف تلقائياً في وضع توفير الطاقة", false);
            p.note("البلور متوقف حالياً من الجوال (غالباً وضع توفير الطاقة)، فالخلفية بتظهر بلون كامل. طفّي توفير الطاقة أو خلّي البلور على 0 لزجاج صافي.")
                    .when(() -> behind.getAsBoolean() && Prefs.i(a, "behind_blur", 30) > 0 && !systemBlurOn(a));
            p.slider("behind_blur", "بلور الخلفية", null, 0, 80, 30, "").when(behind);
            p.note("بدون بلور: زجاج صافي يبان التطبيق من خلاله بوضوح.").when(() -> behind.getAsBoolean() && Prefs.i(a, "behind_blur", 30) == 0);
            p.slider("bg_opacity", "كثافة لون الخلفية", null, 0, 90, 55, "%").when(behind);
            p.slider("behind_key_opacity", "وضوح الأزرار", null, 20, 100, 100, "%").when(behind);
        } else {
            p.note("الخلفية الشفافة مع البلور تحتاج أندرويد 12 أو أحدث.");
        }
        p.toggle("popup_blur", "معاينة وقوائم مضببة", "المعاينة عند الضغط وخيارات الضغط المطوّل", true);
        p.slider("blur_radius", "قوة التضبيب", null, 2, 30, 13, "")
                .when(() -> Prefs.b(a, "popup_blur", true) || (hasImg.getAsBoolean() && Prefs.b(a, "glass_blur", true)));

        p.section("شكل الأزرار");
        p.toggle("key_borders", "خلفية الأزرار", "إظهار جسم خلف كل زر", true);
        p.toggle("key_round_custom", "انحناء مخصص", "بدلاً من انحناء الثيم", true);
        p.slider("key_round", "درجة الانحناء", null, 0, 50, 50, "%").when(() -> Prefs.b(a, "key_round_custom", true));
        p.toggle("key_squircle", "زوايا سكويركل", "انحناء ناعم متصل مثل أيقونات الآيفون", true);
        p.toggle("key_outline", "إطار حول الأزرار", null, false);
        p.slider("key_outline_w", "سماكة الإطار", null, 1, 4, 1, " dp").when(() -> Prefs.b(a, "key_outline", false));
        p.toggle("small_delete", "زر حذف بحجم زر عادي", "بدل أن يكون أعرض من الحروف، وتأخذ الحروف المساحة الزائدة", false);
        p.slider("key_gap_x", "المسافة بين الأزرار بالعرض", null, 0, 250, 100, "%");
        p.slider("key_transparency", "شفافية الأزرار", null, 0, 90, 0, "%");
        p.toggle("glass_keys", "تأثير زجاجي على الأزرار", "حافة مضيئة من زاوية اليسار فوق وزاوية اليمين تحت تنحف حتى تختفي، ولمعة متدرجة في منتصف الزر", false);
        p.view(glassKeyColors(a, ui)).when(() -> Prefs.b(a, "glass_keys", false));
        p.note("الشفافية في اللون تتحكم بقوة الحواف أو اللمعان. الثيمات الزجاجية الجاهزة تبقى بألوانها.").when(() -> Prefs.b(a, "glass_keys", false));
        java.util.function.BooleanSupplier langGap = () -> Prefs.b(a, "lang_delete_gap", false);
        p.slider("delete_gap", "مسافة زر الحذف عن الحروف", null, 0, 50, 15, "%").when(() -> !langGap.getAsBoolean());
        for (String lg : ly.emad.midad.kb.Langs.enabled(a)) {
            p.sliderCustom("مسافة زر الحذف · " + ly.emad.midad.kb.Langs.name(lg), null, 0, 50, () -> Themes.deleteGap(a, lg),
                    v -> Themes.putLang(a, "lang_delete_gaps", lg, v), "%").when(langGap);
        }
        p.toggle("lang_delete_gap", "مسافة خاصة لكل لغة", "لكل لغة كتابة مسافة زر الحذف الخاصة بها، مثلاً للعربية فقط. عند إيقافه تعود مسافة واحدة لكل اللغات", false);
        p.toggle("key_3d", "أزرار ثلاثية الأبعاد (3D)", "الزر يرتفع عن قاعدته وينضغط عند اللمس", false);
        p.slider("key_depth", "عمق الزر", null, 2, 8, 2, " dp").when(() -> Prefs.b(a, "key_3d", false));

        p.section("الأحرف على الأزرار");
        textSizeRows(p);
        p.toggle("big_letters", "أحرف كبيرة", "أحرف أكبر ومسافات أضيق بين الأزرار، فتكبر ص ض س ش مع باقي الحروف", false);
        p.toggle("show_hints", "الأرقام والرموز على المفاتيح", "تظهر بالضغط المطوّل", true);
        p.toggle("letter_digits", "أرقام على حروف الصف الأول", "أطفئها لتختفي الأرقام من الحروف ومن الضغط المطوّل عندما يظهر صف الأرقام", true);
        p.toggle("symbol_hints", "رموز على الحروف", "رمز فوق كل حرف مثل كيبورد سامسونج (! @ # + = …)، تكتبه بالضغط المطوّل. مع صف الأرقام يظهر على الصف الأول أيضاً", false);

        p.section("الكيبورد");
        p.slider("height", "ارتفاع المفاتيح", null, 70, 140, 100, "%");
        p.slider("landscape_height", "ارتفاع المفاتيح في الوضع الأفقي", null, 60, 130, 100, "%");
        p.toggle("landscape_apart", "إعدادات منفصلة للوضع الأفقي", "الكيبورد العائم ومكانه وحجمه، ووضع اليد الواحدة، والتقسيم، والمسافات، وحجم الحروف: لكل وضع إعداداته. غيّرها والهاتف بالعرض ولن يتغير الوضع العمودي", false);
        p.slider("key_row_gap", "المسافة بين صفوف المفاتيح", null, 0, 160, 100, "%");
        p.slider("key_top_gap", "الفراغ فوق أول صف", null, 0, 150, 50, "%");
        p.slider("key_bottom_gap", "الفراغ تحت آخر صف", null, 0, 150, 50, "%");
        p.slider("bottom_gap", "المسافة من أسفل الشاشة", null, -30, 60, 0, " dp");
        p.note("ارفعه إذا كان الكيبورد ملتصقاً بأسفل الشاشة، أو اجعله بالسالب لينزل الكيبورد إلى مكان شريط التنقل (حسب الهاتف). تقدر تغيّرها أيضاً من زر «المسافة السفلية» أو «تغيير الحجم» في الشريط.");
        p.slider("side_padding", "المسافة من الجوانب", null, 0, 40, 0, " dp");
        p.note("مسافة فارغة يمين ويسار الأزرار، إذا كانت الأزرار الطرفية قريبة جداً من حافة الشاشة. تقدر تغيّرها أيضاً من «تغيير الحجم» في الشريط.");
        if (Build.VERSION.SDK_INT >= 33)
            p.choiceInt("hide_key_side", "مكان زر إخفاء الكيبورد", "السهم أسفل الكيبورد. «تلقائي» يتبع لغة الهاتف: يمين في العربية، ويسار في الإنجليزية",
                    new int[]{0, 1, 2}, new String[]{"تلقائي", "يمين", "يسار"}, 0);
        p.slider("kb_corners", "انحناء الزاويتين العلويتين", null, 0, 36, 20, " dp");
        p.toggle("number_row", "صف الأرقام", "صف أرقام دائم فوق الأحرف", true);
        p.toggleCustom("وضع اليد الواحدة", "يمكن تبديله أيضاً من شريط الأدوات", () -> Prefs.i(a, "one_handed", 0) != 0, v -> Prefs.put(a, "one_handed", v ? 2 : 0));
        p.choiceInt("split_keyboard", "الكيبورد المقسوم", "نصفان بينهما فراغ، كل نصف تحت إبهام. الشاشات العريضة: الجوال القابل للطي وهو مفتوح، والتابلت، والوضع الأفقي",
                new int[]{0, 1, 2}, new String[]{"متوقف", "الشاشات العريضة", "دائماً"}, 0);
        p.toggle("floating_keyboard", "الكيبورد العائم", "كيبورد أصغر تحرّكه لأي مكان بسحب الشريط فوقه، وتكبّره أو تصغّره بسحب إحدى زاويتيه السفليتين. التطبيق خلفه يبقى بحجمه. يمكن تبديله أيضاً من شريط الأدوات", false);

        p.section("شريط الأدوات");
        p.slider("toolbar_size", "حجم الشريط", null, 70, 120, 100, "%");
        p.toggle("new_kb_icons", "الأيقونات الجديدة في الكيبورد", "أيقونات الشريط والأزرار بنفس شكل أيقونات التطبيق. عند إيقافه تبقى الأيقونات السابقة", false);
        p.toggle("toolbar_hidden", "إخفاء الشريط", null, false).sub(() -> Prefs.b(a, "bar_keep_suggestions", false)
                ? "مساحة أكبر للكتابة: تختفي أزرار الشريط وتبقى الاقتراحات. اضغط المقبض أو اسحبه للأسفل لإظهار الشريط حتى تُغلق الكيبورد، ويرجع مخفياً كل مرة تفتحه"
                : "مساحة أكبر للكتابة، والاقتراحات تختفي معه. يبقى مقبض صغير فوق الأزرار: اضغطه أو اسحبه للأسفل لإظهار الشريط حتى تُغلق الكيبورد، ويرجع مخفياً كل مرة تفتحه");
        p.toggle("bar_keep_suggestions", "إبقاء الاقتراحات والشريط مخفي", "تختفي أزرار الشريط وتبقى الكلمات المقترحة فوق الأزرار، ويظهر المقبض مكانها عندما لا توجد اقتراحات", false);
        p.toggle("hide_delete_undo", "إخفاء زر التراجع عن الحذف", "يخفي زر استرجاع النص المحذوف من شريط الكيبورد", false);
        p.toggle("bar_emoji_button", "زر الإيموجي بجانب الاقتراحات", "يبقى زر صغير في طرف الشريط لتفتح الإيموجي والاقتراحات ظاهرة", true);
        p.toggle("toolbar_mirror", "عكس اتجاه شريط الأدوات", "أزرار الشريط والاقتراحات وكل ما فيه تبدأ من الجهة الأخرى", false);
        p.toggle("toolbar_borders", "إطار حول أزرار الشريط", null, true);
        p.choiceInt("toolbar_shape", "شكل أزرار الشريط", "«مثل الأزرار»: بنفس لون أزرار الكيبورد وشكلها وانحنائها وإطارها والـ 3D. لونها الخاص من محرر الثيم ← خلفية الأزرار",
                new int[]{0, 1, 2}, new String[]{"مثل الأزرار", "دائرية", "مربعة"}, 0).when(() -> Prefs.b(a, "toolbar_borders", true));
        p.link("أزرار الشريط", null, "layout", "toolbar").sub(() -> toolbarSummary(a));
        p.toggle("quick_row", "سطر الإجراءات السريعة", "سطر فوق الشريط فيه نسخ ولصق وتحديد الكل وحذف الكل وتراجع وإعادة، أو أي زر تختاره. يُمرَّر يميناً ويساراً إذا كثرت أزراره", false);
        p.link("أزرار سطر الإجراءات", null, "shortcut", "quick_row").sub(() -> quickRowSummary(a)).when(() -> Prefs.b(a, "quick_row", false));

        p.section("روابط الثيمات");
        p.toggle("theme_links", "مشاركة الثيمات كروابط", "عند إيقافها يختفي زر المشاركة ولا تُفتح الثيمات من الروابط", true);
        p.toggle("theme_link_card", "إرفاق صورة الثيم عند المشاركة", "صورة فيها اسم الكيبورد والثيم تُرسل مع الرابط", true).enabledWhen(() -> Prefs.b(a, "theme_links", true));
        p.toggle("theme_link_qr", "إظهار الباركود في الصورة", "يفتح الرابط عند مسحه بالكاميرا", true)
                .enabledWhen(() -> Prefs.b(a, "theme_links", true) && Prefs.b(a, "theme_link_card", true));

        p.onChange(Themes::invalidate);
        p.owns("theme_schedule_enabled", "theme_night_start", "theme_night_end", "bg_image", "bg_dim", "bg_contrast", "glass_blur", "glass_tint",
                "behind_glass", "blur_behind", "behind_blur", "bg_opacity", "behind_key_opacity", "popup_blur", "blur_radius", "key_borders",
                "key_round_custom", "key_round", "key_squircle", "key_outline", "key_outline_w", "small_delete", "key_gap_x", "key_transparency",
                "glass_keys", "glass_keys_edge", "glass_keys_sheen", "delete_gap", "lang_delete_gap", "lang_delete_gaps", "key_3d", "key_depth",
                "text_scale", "lang_text_scale", "lang_text_scales",
                "big_letters", "show_hints", "letter_digits", "symbol_hints", "height", "landscape_height", "landscape_apart", "key_row_gap", "key_top_gap",
                "key_bottom_gap", "bottom_gap", "side_padding", "hide_key_side", "kb_corners", "number_row", "one_handed", "split_keyboard",
                "floating_keyboard", "toolbar_size", "new_kb_icons", "toolbar_hidden", "bar_keep_suggestions", "hide_delete_undo", "bar_emoji_button",
                "toolbar_mirror", "toolbar_borders", "toolbar_shape", "quick_row", "theme_links", "theme_link_card", "theme_link_qr");
    }

    /** «حجم الأحرف» (or one slider per writing language) + «حجم خاص لكل لغة» — on the appearance and fonts pages. */
    static void textSizeRows(Page p) {
        Activity a = p.act;
        java.util.function.BooleanSupplier per = () -> Prefs.b(a, "lang_text_scale", false);
        p.slider("text_scale", "حجم الأحرف", null, 60, 170, 100, "%").when(() -> !per.getAsBoolean());
        for (String lg : ly.emad.midad.kb.Langs.enabled(a)) {
            p.sliderCustom(ly.emad.midad.kb.Langs.name(lg), null, 60, 170, () -> Themes.textScale(a, lg, Prefs.i(a, "text_scale", 100)),
                    v -> Themes.putLang(a, "lang_text_scales", lg, v), "%").when(per);
        }
        p.toggle("lang_text_scale", "حجم خاص لكل لغة", "لكل لغة كتابة حجم أحرفها. عند إيقافه يعود حجم واحد لكل اللغات", false);
    }

    /** Whether the system currently allows window blur (false in battery saver on many phones). */
    private static boolean systemBlurOn(Activity a) {
        if (Build.VERSION.SDK_INT < 31) return false;
        try {
            android.view.WindowManager wm = a.getSystemService(android.view.WindowManager.class);
            return wm == null || wm.isCrossWindowBlurEnabled();
        } catch (Throwable e) { return true; }
    }

    private static String toolbarSummary(Activity a) {
        java.util.List<String> all = new java.util.ArrayList<>();
        boolean deco = Prefs.b(a, "deco_enabled", false);
        for (String id : ly.emad.midad.tools.Tools.IDS) if (deco || !"decorate".equals(id)) all.add(id);
        java.util.Set<String> hidden = new java.util.HashSet<>();
        for (String x : Prefs.s(a, "hidden_tools", "").split(",")) { x = x.trim(); if (all.contains(x)) hidden.add(x); }
        String barPref = Prefs.s(a, "toolbar_tools", String.join(",", ly.emad.midad.tools.Tools.DEFAULT_BAR));
        java.util.List<String> bar = new java.util.ArrayList<>();
        for (String x : barPref.split(",")) { x = x.trim(); if (x.startsWith("t:")) x = x.substring(2); if (all.contains(x) && !hidden.contains(x) && !bar.contains(x)) bar.add(x); }
        int h = hidden.size();
        if (h == 0) return "يظهر " + bar.size() + " من " + all.size() + " أزرار. الأزرار المخفية تجدها في زر ⋯ بالشريط.";
        return bar.size() + " على الشريط، و" + Math.max(0, all.size() - bar.size() - h) + " داخل زر ⋯، و" + h + " مخفية.";
    }

    private static String quickRowSummary(Activity a) {
        StringBuilder b = new StringBuilder();
        try {
            for (String it : ly.emad.midad.tools.Tools.quickRowItems(a)) {
                if (b.length() > 0) b.append("، ");
                b.append(ly.emad.midad.tools.Tools.quickLabel(it));
            }
        } catch (Throwable ignored) { }
        return b.length() == 0 ? "لا شيء" : b.toString();
    }

    /** «اختيار صورة خلفية» / «تغيير صورة الخلفية» + «إزالة». */
    private static View bgImageRow(Activity a, Ui ui, Page page) {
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
                page.changed();
            })), new LinearLayout.LayoutParams(0, -2, 1));
            if (has) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.setMarginStart(ui.dp(8));
                row.addView(ui.secondary("إزالة", () -> {
                    Prefs.put(a, "bg_image", false);
                    Themes.userBgFile(a).delete();
                    Themes.invalidate();
                    build[0].run();
                    page.changed();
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
        // surface (round 3): preview speed is a slider. Old values 0 / 1 / 2 (instant / fast / normal) read as 400 / 200 / 100 %.
        java.util.function.IntSupplier pvSpeed = () -> {
            int v = Prefs.i(a, "preview_speed", 1);
            return v <= 0 ? 400 : v == 1 ? 200 : v < 10 ? 100 : Math.max(25, Math.min(400, v));
        };
        p.sliderCustom("سرعة ظهور الحرف", null, 25, 400, pvSpeed, v -> Prefs.put(a, "preview_speed", v), "%")
                .sub(() -> { int v = pvSpeed.getAsInt(); return "فقاعة الحرف لما تضغطه: " + (v >= 400 ? "فوري" : v >= 200 ? "سريع" : v >= 100 ? "عادي" : "بطيء"); });

        p.section("الحروف المنبثقة (الضغط المطوّل)");
        p.sliderCustom("بعد كم يظهر", "مدة الضغط المطوّل قبل ما تطلع الحروف المنبثقة", 150, 700,
                () -> Prefs.i(a, "long_press", 300), v -> Prefs.put(a, "long_press", v), " ms");
        p.slider("popup_anim_speed", "سرعة الانبثاق", "100% هي الحركة العادية، أكثر أسرع وأقل أبطأ", 50, 300, 100, "%");
        p.chips("popup_effect", "تأثير الانبثاق", null, new String[]{"slide", "expand", "fade", "bounce"},
                new String[]{"ينزلق", "يتمدد", "يتلاشى", "نطّة خفيفة"}, "expand");

        p.section("شريط الأدوات");
        p.toggle("toolbar_animation", "حركة شريط الاختصارات", "تلاشي الاختصارات والاقتراحات وحركة ظهور سطر الإجراءات السريعة", true);
        p.toggle("panel_animation", "حركة لوحات الكيبورد", "حركة الانتقال بين الحروف والرموز وعند فتح لوحات الحافظة والإيموجي", true);
        p.link("تأثير تبديل اللغة والأرقام", null, "motion", "motion_transitions")
                .sub(() -> Motion.NAMES[Motion.index(Prefs.s(a, "layout_transition", "slide"))]);
        p.slider("layout_transition_speed", "سرعة تأثير تبديل اللغة", "100% هي السرعة العادية، أكثر أسرع وأقل أبطأ", 50, 300, 100, "%");

        p.section("حركة الزر عند الضغط");
        p.view(pressMotionGrid(a, ui));
        p.note("الزر يتحرك لحظة الضغط عليه. اضغط أي حركة لتجربتها، و«بدون» يوقفها.");

        p.section("الإضاءة عند الضغط");
        java.util.function.IntSupplier light = () -> Math.max(0, Math.min(4, Prefs.i(a, "press_light", 0)));
        p.choiceInt("press_light", "الإضاءة", "يضيء الزر ومن حوله عند الضغط. الموجة تنتشر من إصبعك، والانتشار يلوّن الأزرار المجاورة، والماء تموّجات تضيء الأزرار وهي تمرّ عليها",
                new int[]{0, 1, 2, 3, 4}, new String[]{"إيقاف", "توهج", "موجة", "انتشار", "ماء"}, 0);
        p.toggle("key_aura", "توهج دائم", "الأزرار الملونة (الإدخال وShift والحذف…) تلوّن الأزرار المجاورة لها دائماً، لا عند الضغط فقط", false);
        p.toggle("press_all", "تلوين كل الأزرار", "مع كل ضغطة يسري اللون على أزرار الكيبورد كلها، لا على المجاورة فقط", false)
                .when(() -> light.getAsInt() == 3);
        p.slider("press_spread", "مدى الانتشار", null, 1, 4, 2, "")
                .when(() -> (light.getAsInt() == 3 && !Prefs.b(a, "press_all", false)) || Prefs.b(a, "key_aura", false));
        p.slider("press_strength", "قوة اللون", null, 20, 100, 70, "%")
                .when(() -> light.getAsInt() > 0 || Prefs.b(a, "key_aura", false));
        p.choiceCustom("اللون", null, new String[]{"لون الثيم", "ألوان متغيرة"}, () -> Prefs.b(a, "press_rainbow", false) ? 1 : 0,
                i -> Prefs.put(a, "press_rainbow", i == 1))
                .sub(() -> Prefs.b(a, "press_rainbow", false) ? "لون جديد مع كل ضغطة يتدرج إلى الذي يليه" : null)
                .when(() -> light.getAsInt() > 0);

        p.section("أشكال عند الضغط");
        p.choiceInt("press_shapes", "أشكال تتطاير من الزر", "أشكال صغيرة تقفز من الزر مع كل ضغطة وتختفي، بلون الثيم (أو بالألوان المتغيرة إذا فعّلتها)",
                new int[]{0, 1, 2, 3, 4, 5}, new String[]{"بدون", "قلوب", "نجوم", "قطط", "لمعات", "منوّعة"}, 0);

        p.section("الإيموجي");
        p.toggle("emoji_wheel", "تأثير الدولاب عند التمرير", "أثناء التمرير تنحني الإيموجي عند الأطراف كأنها على دولاب، وترجع مستوية عند التوقف", true);

        p.section("الإيماءات");
        p.toggle("gesture_trail", "إظهار أثر السحب", null, true)
                .enabledWhen(() -> Prefs.b(a, "gesture", true) && !Prefs.b(a, "swipe1_on", false));
        p.toggle("cursor_label_fade", "تلاشي الحروف عند تحريك المؤشر", "تتلاشى الحروف والرموز عند التحكم بالمؤشر من زر المسافة، ثم تعود عند رفع إصبعك", true);

        p.section("التطبيق");
        p.toggle("high_refresh", "أعلى معدل تحديث للشاشة", "حركة أنعم في الكيبورد والتطبيق على الشاشات 90 و120 هرتز وأكثر. يستهلك بطارية أكثر قليلاً", false);
        p.toggle("splash_intro", "شاشة البداية", "حركة قصيرة بشعار التطبيق عند فتحه. أطفئها ليفتح التطبيق مباشرة.", true);

        p.onChange(Themes::invalidate);
        p.owns("key_popup", "preview_speed", "toolbar_animation", "panel_animation", "layout_transition", "press_motion", "press_light", "key_aura",
                "press_all", "press_spread", "press_strength", "press_rainbow", "press_shapes", "emoji_wheel", "gesture_trail", "cursor_label_fade",
                "high_refresh", "splash_intro", "popup_anim_speed", "popup_effect", "layout_transition_speed");
    }

    /** 3 × 3 grid of tiles, each an «A» key that plays its press motion; tapping selects it (press_motion). */
    private static View pressMotionGrid(Activity a, Ui ui) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        java.util.List<PressTile> tiles = new java.util.ArrayList<>();
        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 3; col++) {
                int k = r * 3 + col;
                PressTile t = new PressTile(a, ui, k);
                tiles.add(t);
                t.setOnClickListener(v -> {
                    Prefs.put(a, "press_motion", k);
                    for (PressTile x : tiles) x.setSelectedTile(x.motion == k);
                    t.play();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                if (col > 0) lp.setMarginStart(ui.dp(10));
                row.addView(t, lp);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
            if (r > 0) rl.topMargin = ui.dp(10);
            box.addView(row, rl);
        }
        int sel = Prefs.i(a, "press_motion", 0);
        for (PressTile x : tiles) x.setSelectedTile(x.motion == sel);
        return box;
    }

    /** One press-motion tile: rounded 14 dp card, a small «A» key (radius 10) that moves with the motion, and the name. */
    static final class PressTile extends View {
        final int motion;
        private final Ui ui;
        private boolean sel;
        private long start = -1;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF key = new RectF(), card = new RectF();

        PressTile(Activity a, Ui ui, int motion) {
            super(a);
            this.ui = ui;
            this.motion = motion;
            setContentDescription(Motion.PRESS_NAMES[motion]);
            txt.setTextAlign(Paint.Align.CENTER);
        }

        void setSelectedTile(boolean s) { sel = s; invalidate(); }
        void play() { start = SystemClock.uptimeMillis(); invalidate(); }

        @Override protected void onMeasure(int ws, int hs) { setMeasuredDimension(MeasureSpec.getSize(ws), ui.dp(92)); }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight();
            card.set(0, 0, W, H);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(sel ? Col.alpha(ui.accent, 0.14f) : Col.alpha(ui.ink, 0.04f));
            c.drawRoundRect(card, ui.dp(14), ui.dp(14), fill);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(ui.dp(sel ? 1.5f : 1));
            fill.setColor(sel ? ui.accent : Col.alpha(ui.ink, 0.08f));
            card.inset(fill.getStrokeWidth() / 2, fill.getStrokeWidth() / 2);
            c.drawRoundRect(card, ui.dp(14), ui.dp(14), fill);
            float ks = ui.dp(38);
            key.set(W / 2 - ks / 2, ui.dp(12), W / 2 + ks / 2, ui.dp(12) + ks);
            c.save();
            int ms = Motion.pressMs(motion);
            if (start >= 0 && ms > 0) {
                float pr = (SystemClock.uptimeMillis() - start) / (float) ms;
                if (pr >= 1f) start = -1;
                else { Motion.applyPress(c, key, motion, pr, false); postInvalidateOnAnimation(); }
            }
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(sel ? ui.accent : Col.alpha(ui.ink, 0.14f));
            c.drawRoundRect(key, ui.dp(10), ui.dp(10), fill);
            txt.setTypeface(Ui.w(700));
            txt.setTextSize(ui.dp(18));
            txt.setColor(sel ? Col.contrastText(ui.accent) : ui.text);
            Paint.FontMetrics fm = txt.getFontMetrics();
            c.drawText("A", key.centerX(), key.centerY() - (fm.ascent + fm.descent) / 2, txt);
            c.restore();
            txt.setTypeface(Ui.w(sel ? 600 : 400));
            txt.setTextSize(ui.dp(12));
            txt.setColor(sel ? ui.text : ui.muted);
            c.drawText(Motion.PRESS_NAMES[motion], W / 2, H - ui.dp(14), txt);
        }
    }

    // =====================================================================================================
    // 20 transitions (§4.1)
    // =====================================================================================================
    static void transitions(Page p) {
        Activity a = p.act;
        Ui ui = new Ui(a);
        LinearLayout holder = new LinearLayout(a);
        holder.setOrientation(LinearLayout.VERTICAL);
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            holder.removeAllViews();
            String cur = Prefs.s(a, "layout_transition", "slide");
            for (int sec = 0; sec < 2; sec++) {
                holder.addView(ui.header(sec == 0 ? "مجاناً" : "برو"));
                LinearLayout card = ui.card();
                for (int i = sec * 10; i < sec * 10 + 10; i++) {
                    final int k = i;
                    if (i % 10 != 0) card.addView(ui.divider());
                    LinearLayout row = ui.row();
                    row.setMinimumHeight(ui.dp(48));
                    row.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
                    row.addView(ui.tv(Motion.NAMES[i], 15, ui.text, 500), new LinearLayout.LayoutParams(0, -2, 1));
                    if (Motion.IDS[i].equals(cur)) {
                        View ic = ui.icon("check", 18, ui.accent);
                        ic.setContentDescription("مفعّل");
                        row.addView(ic);
                    }
                    row.setContentDescription(Motion.NAMES[i]);
                    row.setOnClickListener(v -> transitionDetail(a, ui, k, build[0]));
                    card.addView(row);
                }
                holder.addView(card);
            }
        };
        build[0].run();
        p.fullView(holder);
        p.owns("layout_transition");
    }

    /** The original opens each effect on its own screen: a live preview and «تطبيق». */
    private static void transitionDetail(Activity a, Ui ui, int k, Runnable rebuild) {
        LinearLayout box = ui.col(16);
        box.addView(ui.tv(Motion.NAMES[k], 18, ui.text, 600));
        TransitionView tv = new TransitionView(a, ui);
        tv.play(Motion.IDS[k]);
        box.addView(tv, ui.margins(-1, -2, 0, 12, 0, 8));
        if (!Prefs.b(a, "panel_animation", true)) box.addView(ui.note("حركة لوحات الكيبورد متوقفة في الإعدادات."));
        Dialog[] dl = new Dialog[1];
        box.addView(ui.primary("تطبيق", () -> {
            Prefs.put(a, "layout_transition", Motion.IDS[k]);
            Themes.invalidate();
            dl[0].dismiss();
            rebuild.run();
        }), ui.margins(-1, -2, 0, 8, 0, 0));
        dl[0] = ui.sheet(box);
        dl[0].show();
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
        // Sticky-style sample card: Arabic text in the Arabic font, English text in the English font
        LinearLayout sample = new LinearLayout(a);
        sample.setOrientation(LinearLayout.VERTICAL);
        sample.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(16));
        sample.setBackground(ui.roundStroke(Col.alpha(ui.ink, 0.05f), 24, Col.alpha(ui.ink, 0.08f), 1));
        TextView arS = ui.tv("أبجد هوز حطي كلمن", 24, ui.text, 500);
        TextView enS = ui.tv("The quick brown fox 123", 20, ui.text2, 400);
        arS.setSingleLine(true); enS.setSingleLine(true);
        enS.setPadding(0, ui.dp(6), 0, 0);
        sample.addView(arS);
        sample.addView(enS);
        Runnable paintSample = () -> {
            boolean linked = Prefs.b(a, "font_linked", true);
            String ar = Prefs.s(a, "font_ar", "system");
            arS.setTypeface(Fonts.get(a, ar, false));
            enS.setTypeface(Fonts.get(a, linked ? ar : Prefs.s(a, "font_latin", "app"), false));
        };
        paintSample.run();
        LinearLayout sw = new LinearLayout(a);
        sw.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(6));
        sw.addView(sample, new LinearLayout.LayoutParams(-1, -2));
        p.fullView(sw);

        p.toggle("font_linked", "خط واحد للعربي والإنجليزي", "أوقفه لاختيار خط مختلف لكل لغة", true);
        LinearLayout holder = new LinearLayout(a);
        holder.setOrientation(LinearLayout.VERTICAL);
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            holder.removeAllViews();
            paintSample.run();
            boolean linked = Prefs.b(a, "font_linked", true);
            fontList(a, ui, holder, linked ? "الخط" : "الخط العربي", linked ? "أبجد Abc" : "أبجد هوز", "font_ar", "system", build[0]);
            if (!linked) fontList(a, ui, holder, "الخط الإنجليزي", "Abc Def", "font_latin", "app", build[0]);
            // Ours (not in the original): open-licence fonts to download, since the original's own Arabic font can't be shipped.
            holder.addView(ui.header("خطوط مجانية للتحميل"));
            LinearLayout dl = ui.card();
            for (int i = 0; i < Fonts.FREE.length; i++) {
                String[] f = Fonts.FREE[i];
                if (i > 0) dl.addView(ui.divider());
                dl.addView(downloadRow(a, ui, f, build[0]));
            }
            holder.addView(dl);
            holder.addView(ui.note("الخطوط المجانية تُحمّل من مستودع Google Fonts وترخيصها SIL Open Font License 1.1."));
        };
        build[0].run();
        p.fullView(holder);
        p.section("الحجم");
        textSizeRows(p);
        p.note("الخطوط المضافة تُحفظ داخل التطبيق فقط ويمكنك حذفها في أي وقت.");
        p.onChange(() -> { Themes.invalidate(); build[0].run(); });
        p.owns("font_linked", "font_ar", "font_latin", "text_scale", "lang_text_scale", "lang_text_scales");
    }

    /** «إضافة خط من الملفات»: copies a TTF/OTF into the app and selects it for key. */
    private static void addFontFile(Activity a, Ui ui, String key, Runnable rebuild) {
        PickActivity.open(a, new String[]{"font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"}, uri -> {
            String name = queryName(a, uri);
            if (name == null) name = "font_" + System.currentTimeMillis() + ".ttf";
            String safe = name.replaceAll("[^\\p{L}\\p{N}._ -]", "_");
            File dest = new File(Fonts.dir(a), safe);
            try (java.io.InputStream in = a.getContentResolver().openInputStream(uri); java.io.OutputStream out = new java.io.FileOutputStream(dest)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                android.graphics.Typeface.createFromFile(dest);
                Fonts.clearCache();
                Prefs.put(a, key, "file:" + safe);
                Themes.invalidate();
                ui.toast("أُضيف الخط");
            } catch (Throwable e) { dest.delete(); ui.toast("هذا ليس ملف خط"); }
            rebuild.run();
        });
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
            if (!free && !n.endsWith(".part") && !n.endsWith(".txt")) ids.add("file:" + n);
        }
        String cur = Prefs.s(a, key, def);
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            boolean sel = id.equals(cur);
            if (i > 0) card.addView(ui.divider());
            LinearLayout row = ui.row();
            row.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12));
            View check = ui.icon("check", 15, ui.accent);
            check.setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ui.dp(19), ui.dp(19));
            cl.setMarginEnd(ui.dp(10));
            row.addView(check, cl);
            LinearLayout texts = new LinearLayout(a);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView nm = ui.tv(Fonts.label(a, id), 14, sel ? ui.text : ui.text2, sel ? 600 : 500);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(nm);
            TextView s = ui.tv(sample, 20, ui.text, 400);
            s.setSingleLine(true);
            s.setTypeface(Fonts.get(a, id, false));
            texts.addView(s);
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            if (id.startsWith("file:")) {
                View del = ui.icon("trash", 20, ui.muted);
                del.setContentDescription("حذف");
                del.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
                del.setOnClickListener(v -> {
                    File f = Fonts.fileFor(a, id);
                    if (f != null) f.delete();
                    Fonts.clearCache();
                    if (id.equals(Prefs.s(a, "font_ar", "system"))) Prefs.put(a, "font_ar", "system");
                    if (id.equals(Prefs.s(a, "font_latin", "app"))) Prefs.put(a, "font_latin", "app");
                    Themes.invalidate();
                    rebuild.run();
                });
                row.addView(del, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)));
            }
            row.setOnClickListener(v -> { Prefs.put(a, key, id); Themes.invalidate(); rebuild.run(); });
            card.addView(row);
        }
        // «إضافة خط من الملفات» — last row of the same card
        card.addView(ui.divider());
        LinearLayout add = ui.row();
        add.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        android.widget.FrameLayout bub = new android.widget.FrameLayout(a);
        bub.setBackground(Ui.round(Col.alpha(ui.accent, 0.14f), ui.dp(12)));
        View plus = ui.icon("plus", 20, ui.accent);
        bub.addView(plus, new android.widget.FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ui.dp(36), ui.dp(36));
        bl.setMarginEnd(ui.dp(12));
        add.addView(bub, bl);
        LinearLayout at = new LinearLayout(a);
        at.setOrientation(LinearLayout.VERTICAL);
        at.addView(ui.tv("إضافة خط من الملفات", 15, ui.text, 500));
        at.addView(ui.tv("ملف TTF أو OTF", 12, ui.muted, 400));
        add.addView(at, new LinearLayout.LayoutParams(0, -2, 1));
        add.setOnClickListener(v -> addFontFile(a, ui, key, rebuild));
        card.addView(add);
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
        // «لوحة الإيموجي», «صف الإيموجي», «صفحة إيموجي خاصة» (the emoji panel's own settings)
        ly.emad.midad.tools.EmojiSettings.panelSection(p);
        ly.emad.midad.tools.EmojiSettings.rowSection(p);
        ly.emad.midad.tools.EmojiSettings.myPageSection(p);

        p.section("نمط الإيموجي");
        LinearLayout styles = new LinearLayout(a);
        styles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout files = new LinearLayout(a);
        files.setOrientation(LinearLayout.VERTICAL);
        Runnable[] build = new Runnable[1];
        build[0] = () -> {
            styles.removeAllViews();
            String cur = Prefs.s(a, "emoji_style", "system");
            styles.addView(emojiCard(a, ui, "system", "إيموجي الجوال", "الشكل الافتراضي لهاتفك", null, null, cur, build[0]));
            for (String[] pk : EmojiStyles.PACKS) {
                if (!EmojiStyles.supported(pk)) continue;
                styles.addView(emojiCard(a, ui, pk[0], pk[1], pk[2], pk[3], pk, cur, build[0]));
            }
            files.removeAllViews();
            File[] fs = EmojiStyles.dir(a).listFiles();
            if (fs != null) for (File f : fs) if (f.getName().startsWith("user_"))
                files.addView(emojiCard(a, ui, "file:" + f.getName().substring(5), f.getName().substring(5), "خط إيموجي أضفته من ملف", null, null, cur, build[0]));
        };
        build[0].run();
        p.fullView(styles);
        p.note("النمط يغيّر شكل الإيموجي داخل الكيبورد فقط. الإيموجي تُرسل كرموز عادية، فيراها الطرف الآخر بإيموجي جهازه.");

        p.section("خطوط من جهازك");
        p.fullView(files);
        LinearLayout add = ui.row();
        add.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        TextView[] addBtn = new TextView[1];
        addBtn[0] = ui.secondary("إضافة خط إيموجي من ملف", () -> PickActivity.open(a, new String[]{"*/*"}, uri -> {
            addBtn[0].setText("جارٍ الاستيراد…");
            addBtn[0].setEnabled(false);
            String n = queryName(a, uri);
            String id = EmojiStyles.importFile(a, uri, n == null ? "emoji.ttf" : n);
            addBtn[0].setText("إضافة خط إيموجي من ملف");
            addBtn[0].setEnabled(true);
            if (id == null) ui.toast("هذا ليس خط إيموجي يعمل على هذا الهاتف");
            else { Prefs.put(a, "emoji_style", id); EmojiStyles.clear(); }
            build[0].run();
        }));
        add.addView(addBtn[0], new LinearLayout.LayoutParams(-1, -2));
        p.fullView(add);
        p.note("يقبل خطوط الإيموجي الملوّنة بصيغة TTF أو OTF (CBDT، أو COLR على أندرويد 13 وأحدث).");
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
