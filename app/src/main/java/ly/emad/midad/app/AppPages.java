package ly.emad.midad.app;

import android.app.Activity;
import android.content.Context;
import android.icu.util.IslamicCalendar;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import ly.emad.midad.core.Prefs;

/** The settings tree (groups of the Settings tab) and the pages owned by the app area. Owner: app. */
public final class AppPages {
    private AppPages() { }

    /** Titles for pages owned by other areas, used until (or if) they register. */
    static final Map<String, String> FALLBACK_TITLES = new HashMap<>();

    /** Settings groups in spec order: {group title, {pageId, title, subtitle, icon}...}. */
    static final Object[][] GROUPS = {
            {"اللغات والكتابة", new String[][]{
                    {"languages", "اللغات والتخطيط", "لغات الكتابة، الأرقام، تخطيط آيفون", "language"},
                    {"typing", "الكتابة الذكية", "الاقتراحات، التصحيح التلقائي، التوقع", "sparkle"},
                    {"bank_apps", "تطبيقات البنوك", "تطبيقات بكيبورد الهاتف", "bank"},
                    {"hw_shortcuts", "اختصارات الكيبورد الخارجي", "تخصيص مفاتيح الإملاء الصوتي وتحرير النص", "external_keyboard"},
                    {"translate", "الترجمة", "ترجمة المنسوخ والمحدد، الترجمة الفورية، لغات بدون إنترنت", "translate"},
                    {"dictionary", "القاموس الشخصي", "الكلمات التي تعلّمها الكيبورد منك", "dictionary"},
                    {"shortcuts", "الاختصارات", "عبارات كاملة تكتبها بكلمة قصيرة", "shortcut"}}},
            {"الشكل والتصميم", new String[][]{
                    {"appearance", "المظهر", "الخلفية، شكل الأزرار، الحجم، شريط الأدوات", "palette"},
                    {"fonts", "الخطوط", "خط عربي وإنجليزي، خط النظام، أو من ملف", "font"},
                    {"key_order", "ترتيب الأزرار", "غيّر أماكن الحروف والأرقام وأزرار الشريط واحفظها كتصميم", "layout"}}},
            {"الإيموجي والملصقات", new String[][]{
                    {"emoji_style", "الإيموجي", "نمط الإيموجي وترتيبها وأزرارها", "emoji"},
                    {"my_stickers", "ملصقاتي", "اصنع ملصقات وGIF من صورك وكلامك وفيديوهاتك", "sticker"},
                    {"decorate", "الزخرفة", "زخرفة الكلام وأنت تكتب، عربي وإنجليزي", "decorate"}}},
            {"السحب واللمس والاهتزاز", new String[][]{
                    {"motion", "الحركة", "معاينة الحروف، انتقالات الشريط، وتأثيرات الضغط", "motion"},
                    {"gestures", "الإيماءات", "الكتابة بالسحب، تحريك المؤشر، الحذف بالسحب", "gesture"},
                    {"feedback", "الاهتزاز والصوت", "ردة الفعل عند الضغط على المفاتيح", "vibrate"}}},
            {"الحافظة وكلمات المرور", new String[][]{
                    {"clipboard", "الحافظة", "سجل النسخ واللصق", "clipboard"},
                    {"passwords", "Keyboard Pass", "حساباتك وبطاقاتك والآيبان، تكتبها بالبصمة", "password"}}},
            {"النسخ الاحتياطي والمزامنة", new String[][]{
                    {"backup", "النسخ الاحتياطي", "حفظ واستعادة التصميم والقاموس وكل الإعدادات", "backup"},
                    {"sync", "مزامنة الأجهزة", "نفس الكلمات والاقتراحات على كل أجهزتك عبر ملف على Google Drive", "sync"}}},
            {"عام", new String[][]{
                    {"requests", "الطلبات والاقتراحات", "اطلب ميزة أو بلّغ عن مشكلة أو شاركنا اقتراحك", "request"}}},
    };

    static {
        for (Object[] g : GROUPS) for (String[] r : (String[][]) g[1]) { FALLBACK_TITLES.put(r[0], r[1]); Pages.ICONS.put(r[0], r[3]); }
        String[][] more = {{"ai", "AI Keyboard", "ai"}, {"ai_voice", "الكتابة بالصوت بالذكاء الاصطناعي", "mic"}, {"voice", "الكتابة بالصوت", "mic"},
                {"theme_editor", "محرر الثيم", "brush"}, {"suggestion_colors", "ألوان الاقتراحات", "palette"}, {"theme_schedule", "جدولة الثيم التلقائي", "clock"},
                {"toolbar", "أزرار شريط الأدوات", "grid"}, {"reply_templates", "قوالب الرد", "request"}, {"app_profiles", "كيبورد لكل تطبيق", "phone"},
                {"quick_row", "سطر الإجراءات السريعة", "shortcut"}, {"whats_new", "ما الجديد", "star"}, {"date_time", "التاريخ والوقت", "calendar"},
                {"app_language", "لغة التطبيق", "globe"}};
        for (String[] m : more) { FALLBACK_TITLES.put(m[0], m[1]); Pages.ICONS.put(m[0], m[2]); }
    }

    static void register() {
        Pages.register("languages", "اللغات والتخطيط", AppPages::languages);
        Pages.register("typing", "الكتابة الذكية", TypingPage::build);
        Pages.register("date_time", "التاريخ والوقت", p -> dateTime(p, true));
        Pages.register("gestures", "الإيماءات", InputPages::gestures);
        Pages.register("feedback", "الاهتزاز والصوت", InputPages::feedback);
        Pages.register("hw_shortcuts", "اختصارات الكيبورد الخارجي", InputPages::hwShortcuts);
        Pages.register("bank_apps", "تطبيقات البنوك", DataPages::bankApps);
        Pages.register("dictionary", "القاموس الشخصي", DataPages::dictionary);
        Pages.register("backup", "النسخ الاحتياطي", DataPages::backup);
        Pages.register("sync", "مزامنة الأجهزة", DataPages::sync);
        Pages.register("whats_new", "ما الجديد", AppPages::whatsNew);
    }

    // =====================================================================================
    // اللغات والتخطيط
    // =====================================================================================
    static void languages(Page p) {
        Activity a = p.act;
        p.owns("ar_digits", "field_western_digits", "row_digits_switch", "lang_layouts", "calc_first", "calc_grid", "num_sym_page", "num_sym_when",
                "calc_pad", "emoji_key", "tashkeel_key", "globe_key", "ios_bottom_bar", "ios_layout", "ios_bar_left", "ios_bar_right", "langs",
                "number_row", "side_numpad", "merged_langs", "emoji_with_globe");

        // لغات الكتابة: one row (names of the enabled languages) that opens the sheet, and the switching hint
        p.section("لغات الكتابة");
        p.nav("لغات الكتابة", null, "language", () -> langSheet(p)).sub(() -> {
            List<String> n = new ArrayList<>();
            for (String l : Langs.enabled(a)) n.add(Langs.name(l));
            return String.join("، ", n);
        });
        p.cardNote("").sub(() -> Prefs.i(a, "space_swipe", 1) == 1
                ? "للتبديل بين اللغات اسحب على زر المسافة يميناً أو يساراً. الضغط المطوّل على المسافة يفتح قائمة لوحات المفاتيح."
                : "للتبديل بين اللغات اضغط زر الكرة. الضغط المطوّل عليه أو على المسافة يفتح قائمة لوحات المفاتيح.");

        // دمج اللغات: a switch per enabled language with Latin (or Cyrillic / Bengali) letters, in the order of the list
        p.section("دمج اللغات");
        List<String> mergeable = Langs.mergeable(a);
        if (mergeable.size() < 2) {
            p.cardNote("أضف لغتين أو أكثر بالحروف اللاتينية إلى لغات الكتابة (مثل الإنجليزية والإسبانية والألمانية) لتكتب بها معاً على كيبورد واحد.");
        } else {
            for (String code : mergeable) {
                p.toggleCustom(Langs.name(code), null, () -> Langs.merged(a).contains(code), v -> {
                    Set<String> s = Langs.merged(a);
                    if (v) s.add(code); else s.remove(code);
                    Prefs.get(a).edit().putStringSet("merged_langs", s).apply();
                });
            }
            p.cardNote("اختر لغتين أو أكثر فتصير كيبورداً واحداً بترتيب أولها: الاقتراحات والكتابة بالسحب من قواميسها كلها معاً، والتصحيح التلقائي لا يغيّر كلمة إلا إذا كانت خطأ فيها كلها. والحروف مثل ñ وü وß بالضغط المطوّل. العربية تبقى وحدها، تبدّل إليها كالعادة.");
        }

        // ترتيب الحروف: only for enabled languages that have other letter orders; chips up to 4 options, a list above that
        List<String> withLayouts = new ArrayList<>();
        for (String l : Langs.enabled(a)) if (Langs.LAYOUTS.containsKey(l)) withLayouts.add(l);
        if (!withLayouts.isEmpty()) {
            p.section("ترتيب الحروف");
            for (String code : withLayouts) {
                String[][] opts = Langs.LAYOUTS.get(code);
                String[] labels = new String[opts.length];
                for (int i = 0; i < opts.length; i++) labels[i] = opts[i][1];
                java.util.function.IntSupplier get = () -> {
                    String cur = Langs.layouts(a).get(code);
                    for (int i = 0; i < opts.length; i++) if (opts[i][0].equals(cur == null ? "" : cur)) return i;
                    return 0;
                };
                java.util.function.IntConsumer set = i -> Langs.setLayout(a, code, opts[i][0]);
                if (opts.length <= 4) p.chipsCustom(Langs.name(code), null, labels, get, set);
                else p.choiceCustom(Langs.name(code), null, labels, get, set);
            }
            p.cardNote("مثلاً الفرنسية بترتيب QWERTY مثل الإنجليزية، مع اقتراحاتها وحروفها بالضغط المطوّل. وللعربية ترتيب الآيفون أو الكمبيوتر وغيرهما، فوق تصميمك في «ترتيب الأزرار».");
        }

        p.section("التخطيط");
        p.toggle("ios_layout", "تخطيط آيفون", "صف سفلي مثل الآيفون (123 · الإيموجي · المسافة · رجوع) وصفحات رموز الآيفون", false);
        p.toggle("globe_key", "زر تغيير اللغة بدل الإيموجي", "زر الكرة في مكان زر الإيموجي، وبالضغط المطوّل عليه تظهر الإيموجي وبعض الرموز", false);
        p.toggle("emoji_with_globe", "زر الإيموجي مع زر اللغة", "حين يظهر زر تغيير اللغة يبقى زر الإيموجي بجانبه بدل أن يأخذ مكانه، وتصغر المسافة قليلاً", false);
        p.toggle("emoji_key", "زر الإيموجي في الصف السفلي", "عند إخفائه تتسع المسافة مكانه، والإيموجي تبقى في شريط الأدوات وبالضغط المطوّل على الفاصلة", true)
                .when(() -> !Prefs.b(a, "globe_key", false));
        p.toggle("tashkeel_key", "زر التشكيل بجانب النقطة", "زر ـَ في الصف السفلي للعربية: الضغط يفتح صفحة التشكيل، والضغط المطوّل يُظهر الحركات. عند إيقافه تكون الحركات بالضغط المطوّل على النقطة", false);
        p.toggle("ios_bottom_bar", "شريط آيفون تحت الكيبورد", "زر الكرة لتبديل اللغة يساراً والمايك للكتابة بالصوت يميناً، مثل الآيفون", false);
        String[][] barOpts = iosBarOptions();
        p.choiceCustom("الزر الأيسر", null, barOpts[1], () -> Page.indexOf(barOpts[0], Prefs.s(a, "ios_bar_left", "globe")),
                i -> Prefs.put(a, "ios_bar_left", barOpts[0][i])).when(() -> Prefs.b(a, "ios_bottom_bar", false));
        p.choiceCustom("الزر الأيمن", null, barOpts[1], () -> Page.indexOf(barOpts[0], Prefs.s(a, "ios_bar_right", "voice")),
                i -> Prefs.put(a, "ios_bar_right", barOpts[0][i])).when(() -> Prefs.b(a, "ios_bottom_bar", false));
        p.cardNote("يناسبه ثيم «آيفون» من المظهر والثيمات.");

        p.section("الأرقام");
        p.toggle("ar_digits", "أرقام عربية مشرقية (١٢٣)", "في العربية والفارسية والأوردو والكردية (۱۲۳) بدلاً من 123", false);
        p.toggle("field_western_digits", "أرقام إنجليزية في خانات الأرقام والأكواد",
                "تبدأ خانات الأرقام والأكواد والبطاقات وكلمات المرور بـ123، لأن أغلبها يرفض ١٢٣. ويمكنك التبديل من زر في لوحة الأرقام", true)
                .enabledWhen(() -> Prefs.b(a, "ar_digits", false));
        p.toggle("side_numpad", "لوحة أرقام بالوضع الأفقي", "عندما يكون الجوال أفقياً تظهر الأرقام على يمين الحروف مثل كيبورد الكمبيوتر، ويختفي صف الأرقام", true);
        String[] padLabels = {"الرموز فقط", "الرموز ثم الحاسبة", "الحاسبة مباشرة", "الرموز ثم لوحة ٤×٣", "لوحة ٤×٣ مباشرة"};
        p.choiceCustom("زر ?123 يفتح", "الحاسبة: أرقام كبيرة مع + − × ÷ =. لوحة ٤×٣: أرقام فقط، ٤ صفوف في ٣ أعمدة مثل الهاتف. «الرموز ثم…»: اضغط 123 في صفحة الرموز. «…مباشرة»: زر !?# فيها يفتح الرموز", padLabels, () -> {
            boolean pad = Prefs.b(a, "calc_pad", false), first = Prefs.b(a, "calc_first", false), grid = Prefs.b(a, "calc_grid", false);
            if (!pad) return 0;
            return (first ? 2 : 1) + (grid ? 2 : 0);
        }, i -> {
            Prefs.put(a, "calc_pad", i > 0);
            Prefs.put(a, "calc_first", i == 2 || i == 4);
            Prefs.put(a, "calc_grid", i >= 3);
        });
        p.toggle("num_sym_page", "صفحة الأرقام والرموز الجديدة", "صفحة الرموز تصير أرقاماً كبيرة في الوسط مثل الحاسبة (٧ ٨ ٩ في الأعلى) والرموز على جانبيها، ولكل زر رمز ثانٍ بالضغط المطوّل، وبقية الرموز من أول زر في الصف الثالث", false);
        p.choiceCustom("متى تظهر", "في غيرها تبقى صفحة الرموز المعتادة", new String[]{"دائماً", "والجوال عمودي فقط", "والجوال أفقي فقط"},
                () -> Math.max(0, Math.min(2, Prefs.i(a, "num_sym_when", 0))), i -> Prefs.put(a, "num_sym_when", i))
                .when(() -> Prefs.b(a, "num_sym_page", false));
        p.toggle("number_row", "صف الأرقام", null, true);
        p.toggle("row_digits_switch", "زر تبديل الأرقام في صف الأرقام", "زر في آخر صف الأرقام يبدّل بين ١٢٣ و123 بضغطة، ويبقى اختيارك حتى تضغطه مرة أخرى", false)
                .enabledWhen(() -> Prefs.b(a, "number_row", true));

        // lists above depend on the enabled languages: rebuild the page when they change
        String[] sig = {langSignature(a)};
        p.onChange(() -> {
            String now = langSignature(a);
            if (!now.equals(sig[0])) { sig[0] = now; p.rebuild(); }
        });
    }

    static String langSignature(Context c) { return Prefs.s(c, "langs", "") + "|" + Langs.enabled(c); }

    static String[][] iosBarOptions() {
        List<String> v = new ArrayList<>(), l = new ArrayList<>();
        v.add("globe"); l.add("اللغة");
        v.add("none"); l.add("لا شيء");
        try {
            for (String id : ly.emad.midad.tools.Tools.IDS) {
                if (v.contains(id)) continue;
                v.add(id);
                l.add(ly.emad.midad.tools.Tools.label(id));
            }
        } catch (Throwable ignored) { }
        return new String[][]{v.toArray(new String[0]), l.toArray(new String[0])};
    }

    static String langSub(Context c, String code) {
        List<String> parts = new ArrayList<>();
        String lay = Langs.layoutName(c, code);
        if (lay != null) parts.add(lay);
        if ("ar".equals(code)) parts.add("مع لوحة التشكيل (ـَ)");
        if (Langs.hasDict(c, code)) parts.add("اقتراحات وتصحيح");
        return String.join(" · ", parts);
    }

    /** Sheet «لغات الكتابة»: a switch per language (the last enabled one can't be turned off). */
    static void langSheet(Page p) {
        Activity a = p.act;
        Sheets.Sheet s = new Sheets.Sheet(a, "لغات الكتابة");
        List<Widgets.MSwitch> switches = new ArrayList<>();
        for (int i = 0; i < Langs.CODES.length; i++) {
            String code = Langs.CODES[i];
            LinearLayout r = Ui.hbox(a);
            r.setPaddingRelative(Ui.dp(a, 22), Ui.dp(a, 10), Ui.dp(a, 18), Ui.dp(a, 10));
            r.setMinimumHeight(Ui.dp(a, 56));
            LinearLayout tx = Ui.vbox(a);
            tx.addView(Ui.text(a, Langs.NAMES[i], 15, 500, Ui.TEXT));
            String sub = langSub(a, code);
            if (!sub.isEmpty()) tx.addView(Ui.text(a, sub, 12, 400, Ui.MUTED));
            r.addView(tx, Ui.lp(0, Ui.WRAP, 1));
            Widgets.MSwitch sw = new Widgets.MSwitch(a, Langs.enabled(a).contains(code));
            sw.setContentDescription(Langs.NAMES[i]);
            sw.setListener(v -> {
                List<String> en = Langs.enabled(a);
                if (v && !en.contains(code)) en.add(code);
                if (!v) en.remove(code);
                if (en.isEmpty()) { sw.set(true, true); return; }
                Langs.setEnabled(a, en);
                for (Widgets.MSwitch o : switches) o.setEnabled(!(o.isChecked() && Langs.enabled(a).size() == 1));
            });
            switches.add(sw);
            r.addView(sw);
            r.setOnClickListener(v -> sw.toggle());
            Ui.pressable(r, 1f);
            s.body.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        for (Widgets.MSwitch o : switches) o.setEnabled(!(o.isChecked() && Langs.enabled(a).size() == 1));
        s.primaryButton("تم", v -> s.dismiss());
        s.onDismiss(p::changed);
        s.show();
    }

    // =====================================================================================
    // التاريخ والوقت (also a section of الكتابة الذكية)
    // =====================================================================================
    static final String[] MONTHS = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};
    static final String[] MONTHS_LEVANT = {"كانون الثاني", "شباط", "آذار", "نيسان", "أيار", "حزيران", "تموز", "آب", "أيلول", "تشرين الأول", "تشرين الثاني", "كانون الأول"};
    static final String[] HIJRI = {"محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"};
    static final String[] DAYS = {"الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};

    static String date(int fmt, boolean ar) {
        Calendar c = Calendar.getInstance();
        int d = c.get(Calendar.DAY_OF_MONTH), m = c.get(Calendar.MONTH), y = c.get(Calendar.YEAR);
        String s;
        switch (fmt) {
            case 1: s = String.format(Locale.ROOT, "%04d-%02d-%02d", y, m + 1, d); break;
            case 2: s = d + " " + MONTHS[m] + " " + y; break;
            case 3: s = d + " " + MONTHS_LEVANT[m] + " " + y; break;
            case 4: s = DAYS[c.get(Calendar.DAY_OF_WEEK) - 1] + " " + d + " " + MONTHS[m] + " " + y; break;
            default: s = String.format(Locale.ROOT, "%02d/%02d/%04d", d, m + 1, y);
        }
        return digits(s, ar);
    }

    static String hijri(int fmt, boolean ar) {
        String s;
        try {
            IslamicCalendar c = new IslamicCalendar();
            c.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
            int d = c.get(IslamicCalendar.DAY_OF_MONTH), m = c.get(IslamicCalendar.MONTH), y = c.get(IslamicCalendar.YEAR);
            s = fmt == 1 ? String.format(Locale.ROOT, "%02d/%02d/%d هـ", d, m + 1, y) : d + " " + HIJRI[m] + " " + y + " هـ";
        } catch (Throwable e) {
            s = "—";
        }
        return digits(s, ar);
    }

    static String time(boolean h24, boolean ar) {
        Calendar c = Calendar.getInstance();
        int h = c.get(Calendar.HOUR_OF_DAY), mi = c.get(Calendar.MINUTE);
        String s = h24 ? String.format(Locale.ROOT, "%02d:%02d", h, mi)
                : String.format(Locale.ROOT, "%d:%02d %s", h % 12 == 0 ? 12 : h % 12, mi, h < 12 ? "ص" : "م");
        return digits(s, ar);
    }

    static String digits(String s, boolean ar) {
        if (!ar) return s;
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) b.append(ch >= '0' && ch <= '9' ? (char) (ch + 0x0630) : ch);
        return b.toString();
    }

    static void dateTime(Page p, boolean ownSection) {
        Activity a = p.act;
        if (ownSection) p.owns("date_stamps", "date_format", "hijri_format", "time_24", "date_ar_digits");
        p.section("التاريخ والوقت");
        p.cardNote("اضغط مطوّلاً على «ت» للتاريخ، و«ه» للتاريخ الهجري، و«و» للوقت، أو أضف زر «التاريخ والوقت» للشريط.")
                .when(() -> Prefs.b(a, "date_stamps", true));
        p.toggle("date_stamps", "اختصارات التاريخ والوقت", "الضغط المطوّل على «ت» و«ه» و«و». زر الشريط له مكانه الخاص", true);
        boolean ar = Prefs.b(a, "date_ar_digits", false);
        String[] df = new String[5];
        for (int i = 0; i < 5; i++) df[i] = date(i, ar);
        p.choiceCustom("شكل التاريخ", null, df, () -> Prefs.i(a, "date_format", 0), i -> Prefs.put(a, "date_format", i));
        String[] hf = {hijri(0, ar), hijri(1, ar)};
        p.choiceCustom("شكل التاريخ الهجري", null, hf, () -> Prefs.i(a, "hijri_format", 0), i -> Prefs.put(a, "hijri_format", i));
        p.choiceCustom("شكل الوقت", null, new String[]{time(false, ar), time(true, ar)},
                () -> Prefs.b(a, "time_24", false) ? 1 : 0, i -> Prefs.put(a, "time_24", i == 1));
        p.toggle("date_ar_digits", "أرقام عربية (١٢٣)", "للتاريخ والوقت", false);
        // the format lists show today's date in the chosen digits: rebuild when the digits change
        boolean[] digits = {ar};
        p.onChange(() -> {
            boolean now = Prefs.b(a, "date_ar_digits", false);
            if (now != digits[0]) { digits[0] = now; p.rebuild(); }
        });
    }

    // =====================================================================================
    // ما الجديد
    // =====================================================================================
    /** Changelog: per version {version, items}; item = {title, description, page id or ""}. Tapping an item opens its page. */
    static final Object[][] CHANGES = {
            {"2.0", new String[][]{
                    {"إعدادات مطابقة بالكامل", "كل صفحات الإعدادات بنفس الترتيب والخيارات، مع بحث في كل خيار.", ""},
                    {"دمج اللغات", "اكتب بالإنجليزية والفرنسية والإسبانية وغيرها معاً على كيبورد واحد دون تبديل. فعّله من «اللغات والتخطيط».", "languages"},
                    {"اختصارات الكيبورد الخارجي", "افتح الحافظة والإيموجي والترجمة وغيرها من لوحة مفاتيح موصولة، مثل Alt + D للكتابة بالصوت.", "hw_shortcuts"},
                    {"أيقونة فتح آمن للبنوك", "أيقونة على الشاشة الرئيسية تحوّل الهاتف لكيبورده قبل أن يفتح تطبيق البنك.", "bank_apps"},
                    {"انقل إعداداتك", "«استعادة من ملف» تقبل أيضاً النسخة الاحتياطية من كيبوردك السابق: الإعدادات والكلمات والاختصارات والثيمات.", "backup"},
                    {"الكتابة بالصوت", "داخل الكيبورد أو بكيبورد الصوت في هاتفك، وبالذكاء الاصطناعي بمفتاحك.", "typing"},
                    {"شكل جديد للتطبيق", "بطاقات زجاجية، شريط تنقل عائم، ووضع ليلي ونهاري وتلقائي.", ""},
                    {"ثيمات وأدوات", "ثيمات كثيرة ومحرر للثيم، و39 أداة في شريط الأدوات، والحافظة بمجلدات.", ""},
                    {"نسخ احتياطي ومزامنة", "ملف تحفظه حيث تريد، بلا أي خادم.", "backup"}}},
            {"1.0", new String[][]{
                    {"الإصدار الأول", "كيبورد عربي وإنجليزي مع اقتراحات وتصحيح، والحافظة والاختصارات، وثيمات أساسية.", ""}}},
    };

    static void whatsNew(Page p) {
        Activity a = p.act;
        for (Object[] c : CHANGES) {
            p.section("الإصدار " + c[0]);
            for (String[] it : (String[][]) c[1]) {
                if (it[2].isEmpty()) p.info(it[0], it[1]);
                else p.nav(it[0], it[1], Pages.icon(it[2]), () -> Pages.open(a, it[2]));
            }
        }
        Prefs.put(a, "whats_new_version_seen", Backup.appVersion(a).hashCode());
    }
}
