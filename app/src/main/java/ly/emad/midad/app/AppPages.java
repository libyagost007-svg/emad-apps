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
                    {"passwords", "كلمات المرور", "حساباتك وبطاقاتك والآيبان، تكتبها بالبصمة", "password"}}},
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
        p.owns("ar_digits", "field_western_digits", "row_digits_switch", "lang_layouts", "lang_layouts_landscape", "layout_edit_landscape", "calc_first", "calc_grid", "num_sym_page", "num_sym_when",
                "calc_pad", "emoji_key", "tashkeel_key", "globe_key", "ios_bottom_bar", "ios_layout", "ios_bar_left", "ios_bar_right", "langs",
                "number_row", "side_numpad", "merged_langs", "emoji_with_globe", "key_design_landscape");

        p.section("لغات الكتابة");
        LinearLayout list = Ui.vbox(a);
        Runnable fill = () -> fillLangList(p, list);
        fill.run();
        p.view(list);
        p.nav("إضافة لغات", "اختر لغات الكتابة وترتيبها", "plus", () -> langSheet(p));
        p.note("").sub(() -> Prefs.i(a, "space_swipe", 1) == 1 && !Prefs.b(a, "globe_key", false)
                ? "للتبديل بين اللغات اسحب على زر المسافة يميناً أو يساراً. الضغط المطوّل على المسافة يفتح قائمة لوحات المفاتيح."
                : "للتبديل بين اللغات اضغط زر الكرة الأرضية. الضغط المطوّل عليه يفتح قائمة لوحات المفاتيح.");
        p.onChange(fill);

        p.section("دمج اللغات");
        for (String code : Langs.CODES) {
            if (!Langs.LATIN.contains(code)) continue;
            p.toggleCustom(Langs.name(code), null, () -> Langs.merged(a).contains(code), v -> {
                Set<String> s = Langs.merged(a);
                if (v) s.add(code); else s.remove(code);
                Prefs.get(a).edit().putStringSet("merged_langs", s).apply();
            }).when(() -> Langs.latinCount(a) >= 2 && Langs.enabled(a).contains(code));
        }
        p.note("").sub(() -> Langs.latinCount(a) >= 2
                ? "اختر لغتين أو أكثر فتصير كيبورداً واحداً بترتيب الأولى. الاقتراحات والكتابة بالسحب من كل القواميس، والتصحيح التلقائي يغيّر الكلمة فقط إذا كانت خاطئة في كل اللغات، والحروف الخاصة بالضغط المطوّل. العربية تبقى وحدها."
                : "أضف لغتين أو أكثر بالحروف اللاتينية (مثل الإنجليزية والفرنسية) لتدمجها في كيبورد واحد.");

        p.section("ترتيب الحروف").when(() -> {
            for (String l : Langs.enabled(a)) if (Langs.LAYOUTS.containsKey(l)) return true;
            return false;
        });
        for (Map.Entry<String, String[][]> e : Langs.LAYOUTS.entrySet()) {
            String code = e.getKey();
            String[][] opts = e.getValue();
            String[] labels = new String[opts.length];
            for (int i = 0; i < opts.length; i++) labels[i] = opts[i][1];
            p.choiceCustom(Langs.name(code), null, labels, () -> {
                String cur = Langs.layouts(a).get(code);
                for (int i = 0; i < opts.length; i++) if (opts[i][0].equals(cur == null ? "" : cur)) return i;
                return 0;
            }, i -> Langs.setLayout(a, code, opts[i][0])).when(() -> Langs.enabled(a).contains(code));
        }
        p.toggleCustom("نفس التخطيط للعمودي والأفقي", null, () -> "same".equals(Prefs.s(a, "key_design_landscape", "same")),
                v -> Prefs.put(a, "key_design_landscape", v ? "same" : Prefs.s(a, "key_design", "")));
        p.chipsCustom("التخطيط الذي تختاره الآن", null, new String[]{"العمودي", "الأفقي"},
                () -> Prefs.b(a, "layout_edit_landscape", false) ? 1 : 0, i -> Prefs.put(a, "layout_edit_landscape", i == 1))
                .when(() -> !"same".equals(Prefs.s(a, "key_design_landscape", "same")));
        p.note("مثلاً الفرنسية بترتيب QWERTY مثل الإنجليزية، وللعربية ترتيب الآيفون أو الكمبيوتر وغيرهما، فوق تصميمك في «ترتيب الأزرار».");

        p.section("التخطيط");
        p.toggle("ios_layout", "تخطيط آيفون", "الصف السفلي ورموز الأرقام مثل الآيفون", false);
        p.toggle("globe_key", "زر تغيير اللغة بدل الإيموجي", "الضغط المطوّل عليه يظهر الإيموجي والرموز", false);
        p.toggle("emoji_with_globe", "زر الإيموجي مع زر اللغة", "يبقى زر الإيموجي بجانب زر اللغة وتصغر المسافة", false)
                .when(() -> Prefs.b(a, "globe_key", false));
        p.toggle("emoji_key", "زر الإيموجي في الصف السفلي", "عند إيقافه تتسع المسافة، ويبقى الإيموجي في الشريط وبالضغط المطوّل على الفاصلة", true);
        p.toggle("tashkeel_key", "زر التشكيل بجانب النقطة", "زر «ـَ»: الضغط يفتح صفحة الحركات والمطوّل يظهرها", false);
        p.toggle("ios_bottom_bar", "شريط آيفون تحت الكيبورد", "زر اللغة يساراً والمايك يميناً", false);
        String[][] barOpts = iosBarOptions();
        p.choiceCustom("الزر الأيسر", null, barOpts[1], () -> Page.indexOf(barOpts[0], Prefs.s(a, "ios_bar_left", "globe")),
                i -> Prefs.put(a, "ios_bar_left", barOpts[0][i])).when(() -> Prefs.b(a, "ios_bottom_bar", false));
        p.choiceCustom("الزر الأيمن", null, barOpts[1], () -> Page.indexOf(barOpts[0], Prefs.s(a, "ios_bar_right", "voice")),
                i -> Prefs.put(a, "ios_bar_right", barOpts[0][i])).when(() -> Prefs.b(a, "ios_bottom_bar", false));
        p.note("يناسبه ثيم «آيفون» من المظهر والثيمات.");

        p.section("الأرقام");
        p.toggle("ar_digits", "أرقام عربية مشرقية (١٢٣)", "للعربية والفارسية والأردية والكردية", false);
        p.toggle("field_western_digits", "أرقام إنجليزية في خانات الأرقام والأكواد", "خانات الأرقام والرموز والبطاقات وكلمات المرور تبدأ بلوحة 123", true);
        p.toggle("side_numpad", "لوحة أرقام بالوضع الأفقي", "لوحة الأرقام بجانب الحروف ويختفي صف الأرقام", true);
        String[] padLabels = {"الرموز فقط", "الرموز ثم الحاسبة", "الحاسبة مباشرة", "الرموز ثم لوحة ٤×٣", "لوحة ٤×٣ مباشرة"};
        p.choiceCustom("زر ?123 يفتح", null, padLabels, () -> {
            boolean pad = Prefs.b(a, "calc_pad", false), first = Prefs.b(a, "calc_first", false), grid = Prefs.b(a, "calc_grid", false);
            if (!pad) return 0;
            if (grid) return first ? 4 : 3;
            return first ? 2 : 1;
        }, i -> {
            Prefs.put(a, "calc_pad", i > 0);
            Prefs.put(a, "calc_first", i == 2 || i == 4);
            Prefs.put(a, "calc_grid", i >= 3);
        });
        p.toggle("num_sym_page", "صفحة الأرقام والرموز الجديدة", "صفحة رموز مرتبة مثل الحاسبة", false);
        p.choiceInt("num_sym_when", "متى تظهر", null, new int[]{0, 1, 2}, new String[]{"دائماً", "والجوال عمودي فقط", "والجوال أفقي فقط"}, 0)
                .when(() -> Prefs.b(a, "num_sym_page", false));
        p.toggle("number_row", "صف الأرقام", "صف أرقام ثابت فوق الحروف", true);
        p.toggle("row_digits_switch", "زر تبديل الأرقام في صف الأرقام", "زر ١٢٣ / 123 في آخر صف الأرقام", false);
    }

    static String[][] iosBarOptions() {
        List<String> v = new ArrayList<>(), l = new ArrayList<>();
        v.add("globe"); l.add("اللغة");
        v.add("none"); l.add("لا شيء");
        v.add("voice"); l.add("الكتابة بالصوت");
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

    /** Enabled languages in order, each with up/down buttons. */
    static void fillLangList(Page p, LinearLayout list) {
        Activity a = p.act;
        list.removeAllViews();
        List<String> en = Langs.enabled(a);
        for (int i = 0; i < en.size(); i++) {
            final int idx = i;
            String code = en.get(i);
            if (i > 0) list.addView(Ui.divider(a));
            LinearLayout r = Ui.hbox(a);
            r.setPaddingRelative(Ui.dp(a, 18), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
            r.setMinimumHeight(Ui.dp(a, 60));
            TextView num = Ui.text(a, String.valueOf(i + 1), 13, 600, Ui.ACCENT);
            num.setGravity(Gravity.CENTER);
            num.setBackground(Ui.round(Ui.alpha(Ui.ACCENT, 0.14f), Ui.dp(a, 14)));
            LinearLayout.LayoutParams nl = Ui.lp(Ui.dp(a, 28), Ui.dp(a, 28));
            nl.setMarginEnd(Ui.dp(a, 12));
            r.addView(num, nl);
            LinearLayout tx = Ui.vbox(a);
            tx.addView(Ui.text(a, Langs.name(code), 15, 500, Ui.TEXT));
            String sub = langSub(a, code);
            if (!sub.isEmpty()) tx.addView(Ui.text(a, sub, 12, 400, Ui.MUTED));
            r.addView(tx, Ui.lp(0, Ui.WRAP, 1));
            if (en.size() > 1) {
                View up = Nav.roundIcon(a, "arrow_up", "تحريك لأعلى", false, () -> move(p, list, idx, -1));
                View down = Nav.roundIcon(a, "arrow_down", "تحريك لأسفل", false, () -> move(p, list, idx, 1));
                up.setAlpha(i == 0 ? 0.3f : 1f);
                up.setEnabled(i > 0);
                down.setAlpha(i == en.size() - 1 ? 0.3f : 1f);
                down.setEnabled(i < en.size() - 1);
                LinearLayout.LayoutParams bl = Ui.lp(Ui.dp(a, 36), Ui.dp(a, 36));
                bl.setMarginStart(Ui.dp(a, 6));
                r.addView(up, bl);
                LinearLayout.LayoutParams bl2 = Ui.lp(Ui.dp(a, 36), Ui.dp(a, 36));
                bl2.setMarginStart(Ui.dp(a, 6));
                r.addView(down, bl2);
            }
            r.setContentDescription(Langs.name(code));
            list.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
    }

    static void move(Page p, LinearLayout list, int idx, int dir) {
        List<String> en = Langs.enabled(p.act);
        int j = idx + dir;
        if (j < 0 || j >= en.size()) return;
        String x = en.remove(idx);
        en.add(j, x);
        Langs.setEnabled(p.act, en);
        p.changed();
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
        p.toggle("date_stamps", "اختصارات التاريخ والوقت", "اضغط مطوّلاً على «ت» للتاريخ، «ه» للتاريخ الهجري، «و» للوقت", true);
        boolean ar = Prefs.b(a, "date_ar_digits", false);
        String[] df = new String[5];
        for (int i = 0; i < 5; i++) df[i] = date(i, ar);
        p.choiceCustom("شكل التاريخ", null, df, () -> Prefs.i(a, "date_format", 0), i -> Prefs.put(a, "date_format", i))
                .enabledWhen(() -> Prefs.b(a, "date_stamps", true));
        String[] hf = {hijri(0, ar), hijri(1, ar)};
        p.choiceCustom("شكل التاريخ الهجري", null, hf, () -> Prefs.i(a, "hijri_format", 0), i -> Prefs.put(a, "hijri_format", i))
                .enabledWhen(() -> Prefs.b(a, "date_stamps", true));
        p.choiceCustom("شكل الوقت", null, new String[]{"12 ساعة (" + time(false, ar) + ")", "24 ساعة (" + time(true, ar) + ")"},
                () -> Prefs.b(a, "time_24", false) ? 1 : 0, i -> Prefs.put(a, "time_24", i == 1))
                .enabledWhen(() -> Prefs.b(a, "date_stamps", true));
        p.toggle("date_ar_digits", "أرقام عربية (١٢٣)", "للتاريخ والوقت", false).enabledWhen(() -> Prefs.b(a, "date_stamps", true));
        p.note("بالضغط المطوّل على «ت» يُكتب تاريخ اليوم، وعلى «ه» التاريخ الهجري، وعلى «و» الوقت الآن.");
    }

    // =====================================================================================
    // ما الجديد
    // =====================================================================================
    static final String[][] CHANGES = {
            {"2.0", "مِداد 2", "شكل جديد للتطبيق بالكامل: بطاقات زجاجية، شريط تنقل عائم، ووضع ليلي ونهاري وتلقائي.|إعدادات كاملة مرتبة في مجموعات مع بحث سريع في كل الخيارات.|ثيمات كثيرة جديدة ومحرر للثيم.|39 أداة في شريط الأدوات، والحافظة بمجلدات.|ترجمة وذكاء اصطناعي وكتابة بالصوت.|نسخ احتياطي ومزامنة عبر ملف تحفظه حيث تريد."},
            {"1.0", "الإصدار الأول", "كيبورد عربي وإنجليزي مع اقتراحات وتصحيح.|الحافظة والاختصارات.|ثيمات أساسية."},
    };

    static void whatsNew(Page p) {
        Activity a = p.act;
        for (String[] c : CHANGES) {
            p.section("الإصدار " + c[0]);
            LinearLayout box = Ui.vbox(a);
            box.setPaddingRelative(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 14));
            TextView t = Ui.text(a, c[1], 16, 600, Ui.TEXT);
            box.addView(t);
            for (String item : c[2].split("\\|")) {
                LinearLayout r = Ui.hbox(a);
                r.setGravity(Gravity.TOP);
                r.setPadding(0, Ui.dp(a, 8), 0, 0);
                View dot = new View(a);
                dot.setBackground(Ui.gradient(Ui.dp(a, 4)));
                LinearLayout.LayoutParams dl = Ui.lp(Ui.dp(a, 7), Ui.dp(a, 7));
                dl.topMargin = Ui.dp(a, 8);
                dl.setMarginEnd(Ui.dp(a, 10));
                r.addView(dot, dl);
                TextView it = Ui.text(a, item, 14, 400, Ui.TEXT2);
                it.setLineSpacing(Ui.dpf(a, 3), 1f);
                r.addView(it, Ui.lp(0, Ui.WRAP, 1));
                box.addView(r);
            }
            p.view(box);
        }
        Prefs.put(a, "whats_new_version_seen", Backup.appVersion(a).hashCode());
    }
}
