package ly.emad.midad.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ly.emad.midad.core.Prefs;

/** «الكتابة الذكية» page (suggestions, autocorrect, prediction, formatting, date & time, dialects, voice). Owner: app. */
final class TypingPage {
    private TypingPage() { }

    static void build(Page p) {
        Activity a = p.act;
        p.owns("handwriting_enabled", "hard_kb_language", "arabizi", "autocap", "autocorrect", "calc", "double_space", "emoji_sugg", "hard_kb_hide",
                "hard_kb_bar", "inline_autofill", "learn", "next_word", "athkar_suggest", "smart_punct", "fix_contractions", "split_words", "sms_codes",
                "sms_autofill_permission", "suggestions", "suggestion_count", "preview_truncated_suggestions", "date_stamps", "date_format",
                "hijri_format", "time_24", "date_ar_digits", "hamza_fix", "suggestion_color", "suggestion_highlight_color", "suggestion_text_scale",
                "suggestion_contrast", "tool_suggest", "tool_triggers", "spell_underline", "hide_composing_line", "literal_quotes", "item_suggest",
                "autocorrect_off", "capital_i", "smart_touch", "sms_auto_fill", "mirror_brackets", "ar_dialects", "voice_in_keyboard", "voice_tones",
                "voice_keep_keys", "ai_voice", "ai_voice_auto_lang");

        p.toggle("handwriting_enabled", "الكتابة بخط اليد", "اكتب بإصبعك أو بالقلم في الخانات التي تدعمها (أندرويد 13 فأحدث)", false);

        p.section("الاقتراحات");
        p.toggle("suggestions", "إظهار الاقتراحات", "شريط الكلمات المقترحة أثناء الكتابة", true);
        p.choiceInt("suggestion_count", "عدد الاقتراحات", null, new int[]{0, 3, 5, 7, 9}, new String[]{"تمرير", "3", "5", "7", "9"}, 0)
                .sub(() -> Prefs.i(a, "suggestion_count", 0) == 0 ? "تمرير: حتى 20 اقتراحاً، اضغط مطوّلاً على اقتراح لحذفه" : "عدد ثابت والأفضل في الوسط")
                .enabledWhen(() -> Prefs.b(a, "suggestions", true));
        p.toggle("preview_truncated_suggestions", "معاينة الاقتراحات المقتطعة", "اضغط مطوّلاً على الاقتراح الطويل لترى كلمته كاملة", true)
                .enabledWhen(() -> Prefs.b(a, "suggestions", true));
        p.slider("suggestion_text_scale", "حجم خط الاقتراحات", null, 75, 150, 100, "%");
        p.nav("لون الاقتراحات", null, "palette", () -> Pages.open(a, "suggestion_colors"))
                .value(() -> colorLabel(Prefs.i(a, "suggestion_color", 0)));
        p.nav("لون الاقتراحات المميّزة", null, "palette", () -> Pages.open(a, "suggestion_colors"))
                .value(() -> colorLabel(Prefs.i(a, "suggestion_highlight_color", 0)));
        p.toggle("suggestion_contrast", "تحسين تباين الاقتراحات", "يغمّق أو يفتّح لون الاقتراحات إذا كان صعب القراءة على الخلفية", true);
        p.toggle("tool_suggest", "اقتراح الأدوات", "اكتب كلمة مثل «ai» فيظهر زر الأداة في الاقتراحات", false);
        p.nav("كلمات الأدوات", null, "shortcut", () -> toolWords(p)).sub(() -> triggersSummary(a)).when(() -> Prefs.b(a, "tool_suggest", false));
        p.toggle("spell_underline", "خط أحمر تحت الكلمات الخاطئة", null, false);
        p.toggle("hide_composing_line", "إخفاء الخط تحت الكلمة أثناء كتابتها", "مفيد في التطبيقات التي تُظهر خطاً أبيض تحت الكلمة", false);
        p.toggle("literal_quotes", "الكلمة كما كتبتها بين «»", "تظهر كلمتك كما هي بين علامتي تنصيص في الاقتراحات", true);
        p.toggle("item_suggest", "اقتراح الإيميلات والروابط والأرقام", "يقترح الإيميل أو الرابط أو الرقم كاملاً من الحافظة وكلماتك", false);
        p.toggle("autocorrect", "التصحيح التلقائي", "يصحح الأخطاء والهمزات عند المسافة (اضغط حذف للتراجع)", false);
        p.nav("لغات التصحيح التلقائي", null, "language", () -> autocorrectLangs(p)).sub(() -> autocorrectSummary(a))
                .enabledWhen(() -> Prefs.b(a, "autocorrect", false));
        p.toggle("fix_contractions", "تصحيح اختصارات الإنجليزية", "dont ← don't و im ← I'm", true);
        p.toggle("capital_i", "i وحدها تصير I", null, false);
        p.toggle("smart_touch", "اللمس الذكي", "يتوقع الحرف الذي تقصده إذا ضغطت بين زرين", false);
        p.toggle("split_words", "فصل الكلمات الملزوقة", "يقترح الكلمتين مفصولتين إذا نسيت المسافة", true);
        p.toggle("hamza_fix", "مدقق الهمزات والتاء المربوطة", "يقترح الكلمة بالهمزة أو التاء المربوطة الصحيحة", true);
        p.toggle("next_word", "توقع الكلمة التالية", "حسب طريقة كتابتك", true);
        p.toggle("smart_punct", "مسافة ذكية مع علامات الترقيم", "يحذف المسافة قبل النقطة والفاصلة ويضيفها بعدها", true);
        p.toggle("emoji_sugg", "اقتراح الإيموجي", "مثلاً: حب ← ❤️", true);
        p.toggle("athkar_suggest", "اقتراح الأذكار بأسمائها", "اكتب «آية الكرسي» أو «أذكار الصباح» فيظهر الذكر كاملاً", true);
        p.toggle("arabizi", "العربيزي (فرانكو)", "اكتب «7abibi» فيقترح «حبيبي»", true);
        p.toggle("calc", "الآلة الحاسبة", "اكتب 15×3+2= فيظهر الناتج 47 في الاقتراحات", true);
        p.toggle("learn", "تعلّم كلماتي", "يحفظ الكلمات الجديدة على جهازك فقط", true);
        p.toggle("inline_autofill", "الملء التلقائي في الشريط", "اقتراحات الحسابات وكلمات المرور من مدير كلمات المرور", true);
        p.toggle("sms_codes", "رموز التحقق من الرسائل", "يظهر رمز التحقق الذي وصلك في الشريط لتكتبه بلمسة", true);
        p.toggle("sms_autofill_permission", "السماح مرة واحدة لرموز الرسائل", "يقرأ الرمز من الرسالة الجديدة فقط بعد موافقتك", false)
                .enabledWhen(() -> Prefs.b(a, "sms_codes", true));
        p.toggle("sms_auto_fill", "إدخال الرمز تلقائياً", "يكتب الرمز في الخانة مباشرة بدون ضغط", false)
                .enabledWhen(() -> Prefs.b(a, "sms_codes", true));
        p.toggle("hard_kb_language", "الكيبورد الخارجي يتبع لغة الكتابة", "يكتب الكيبورد الخارجي باللغة المختارة في مِداد", true);
        p.toggle("hard_kb_hide", "الإخفاء مع لوحة مفاتيح فعلية", "تختفي الأزرار عند توصيل كيبورد خارجي", true);
        p.chipsBool("hard_kb_bar", "يبقى ظاهراً", null, "لا شيء", "الشريط فقط", true).when(() -> Prefs.b(a, "hard_kb_hide", true));

        p.section("التنسيق");
        p.toggle("autocap", "الحرف الكبير تلقائياً", "أول حرف في الجملة كبير بالإنجليزية", true);
        p.toggle("double_space", "نقطة بمسافتين", "اضغط المسافة مرتين لكتابة نقطة ومسافة", true);
        p.toggle("mirror_brackets", "الأقواس كما تظهر في النص العربي", "يعكس الأقواس عند الكتابة بالعربية", false);

        AppPages.dateTime(p, false);

        p.section("اللهجات العربية");
        String[][] dialects = {{"levant", "الشامية"}, {"egypt", "المصرية"}, {"gulf", "الخليجية والسعودية"}, {"iraq", "العراقية"}};
        for (String[] d : dialects) {
            p.toggleCustom(d[1], null, () -> dialects(a).contains(d[0]), v -> {
                Set<String> s = dialects(a);
                if (v) s.add(d[0]); else s.remove(d[0]);
                Prefs.get(a).edit().putStringSet("ar_dialects", s).apply();
            });
        }
        p.note("الشامية والمصرية والخليجية والعراقية: كلماتها في الاقتراحات ولا يغيّرها التصحيح. ويعرف منها مساعد الذكاء الاصطناعي لهجتك.");

        p.section("الكتابة بالصوت");
        p.toggle("voice_in_keyboard", "الكتابة بالصوت داخل الكيبورد", "تتحول كلماتك إلى نص بدون الخروج من الكيبورد", true);
        p.toggle("voice_tones", "نغمة بداية الاستماع ونهايته", null, false);
        p.toggle("voice_keep_keys", "إبقاء الأزرار أثناء الكتابة بالصوت", "تعدّل النص وأنت تتكلم", false);
        p.link("محرك التعرّف على الكلام", "محرك الهاتف أو غيره، والإدخال الصوتي", "mic", "voice");
        p.nav("السماح بالميكروفون", null, "mic", () -> {
            if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 31);
            else Sheets.toast(a, "الميكروفون مسموح");
        }).sub(() -> a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                ? "مسموح ✓" : "مطلوب للكتابة بالصوت داخل الكيبورد");

        p.section("الكتابة بالصوت بالذكاء الاصطناعي");
        p.toggle("ai_voice", "الكتابة بالصوت بالذكاء الاصطناعي", "تفريغ أدق للهجات عبر مفتاح الذكاء الاصطناعي الخاص بك", false);
        p.link("نموذج تحويل الكلام", "Groq مجاني بحد يومي، وهو الأسرع", "ai", "ai_voice").when(() -> Prefs.b(a, "ai_voice", false));
        p.toggle("ai_voice_auto_lang", "اكتشاف اللغة تلقائياً", null, false).when(() -> Prefs.b(a, "ai_voice", false));
        p.note("يحتاج مفتاحاً من «AI Keyboard». يُرسل الصوت إلى المزوّد الذي تختاره فقط.");
    }

    static String colorLabel(int c) {
        return c == 0 ? "الافتراضي" : String.format("#%06X", c & 0xFFFFFF);
    }

    static Set<String> dialects(Activity a) {
        Set<String> s = Prefs.get(a).getStringSet("ar_dialects", null);
        if (s == null) { s = new HashSet<>(); s.add("levant"); s.add("egypt"); s.add("gulf"); s.add("iraq"); }
        return new HashSet<>(s);
    }

    // ---------------- autocorrect languages ----------------
    static Set<String> acOff(Activity a) {
        Set<String> s = Prefs.get(a).getStringSet("autocorrect_off", null);
        return s == null ? new HashSet<>() : new HashSet<>(s);
    }

    static String autocorrectSummary(Activity a) {
        Set<String> off = acOff(a);
        List<String> on = new ArrayList<>();
        for (String l : Langs.enabled(a)) if (!off.contains(l)) on.add(Langs.name(l));
        return on.isEmpty() ? "متوقف في كل اللغات" : String.join("، ", on);
    }

    static void autocorrectLangs(Page p) {
        Activity a = p.act;
        Sheets.Sheet s = new Sheets.Sheet(a, "لغات التصحيح التلقائي");
        for (String code : Langs.enabled(a)) {
            LinearLayout r = Ui.hbox(a);
            r.setPaddingRelative(Ui.dp(a, 22), Ui.dp(a, 10), Ui.dp(a, 18), Ui.dp(a, 10));
            r.setMinimumHeight(Ui.dp(a, 56));
            r.addView(Ui.text(a, Langs.name(code), 15, 500, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
            Widgets.MSwitch sw = new Widgets.MSwitch(a, !acOff(a).contains(code));
            sw.setContentDescription(Langs.name(code));
            sw.setListener(v -> {
                Set<String> off = acOff(a);
                if (v) off.remove(code); else off.add(code);
                Prefs.get(a).edit().putStringSet("autocorrect_off", off).apply();
            });
            r.addView(sw);
            r.setOnClickListener(v -> sw.toggle());
            Ui.pressable(r, 1f);
            s.body.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        TextView n = Ui.note(a, "يصحح الكلمات في اللغات المفعّلة فقط، والاقتراحات تبقى في كل اللغات.");
        s.body.addView(n);
        s.primaryButton("تم", v -> s.dismiss());
        s.onDismiss(p::changed);
        s.show();
    }

    // ---------------- tool trigger words (word \u0001 "t:"+tool, entries joined by \u0002) ----------------
    static List<String[]> triggers(Activity a) {
        List<String[]> l = new ArrayList<>();
        String s = Prefs.s(a, "tool_triggers", null);
        if (s == null) { l.add(new String[]{"ai", "t:ai"}); return l; }
        for (String e : s.split("\u0002")) {
            String[] kv = e.split("\u0001");
            if (kv.length == 2 && !kv[0].trim().isEmpty()) l.add(kv);
        }
        return l;
    }

    static void saveTriggers(Activity a, List<String[]> l) {
        StringBuilder sb = new StringBuilder();
        for (String[] kv : l) { if (sb.length() > 0) sb.append('\u0002'); sb.append(kv[0]).append('\u0001').append(kv[1]); }
        Prefs.put(a, "tool_triggers", sb.toString());
    }

    static String toolLabel(String target) {
        String id = target.startsWith("t:") ? target.substring(2) : target;
        if ("ai".equals(id)) return "AI Keyboard";
        try { return ly.emad.midad.tools.Tools.label(id); } catch (Throwable e) { return id; }
    }

    static String triggersSummary(Activity a) {
        List<String> parts = new ArrayList<>();
        for (String[] kv : triggers(a)) parts.add(kv[0] + " ← " + toolLabel(kv[1]));
        return parts.isEmpty() ? "لا توجد كلمات" : String.join("، ", parts);
    }

    static void toolWords(Page p) {
        Activity a = p.act;
        Sheets.Sheet s = new Sheets.Sheet(a, "كلمات الأدوات");
        LinearLayout list = Ui.vbox(a);
        s.body.addView(list);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            List<String[]> l = triggers(a);
            for (int i = 0; i < l.size(); i++) {
                final int idx = i;
                LinearLayout r = Ui.hbox(a);
                r.setPaddingRelative(Ui.dp(a, 22), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
                r.setMinimumHeight(Ui.dp(a, 52));
                r.addView(Ui.text(a, l.get(i)[0] + "  ←  " + toolLabel(l.get(i)[1]), 15, 500, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
                View del = Nav.roundIcon(a, "trash", "حذف", false, () -> {
                    List<String[]> m = triggers(a);
                    if (idx < m.size()) m.remove(idx);
                    saveTriggers(a, m);
                    fill[0].run();
                });
                r.addView(del, Ui.lp(Ui.dp(a, 36), Ui.dp(a, 36)));
                list.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
            }
        };
        fill[0].run();
        LinearLayout add = Ui.hbox(a);
        add.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 4));
        EditText word = Sheets.field(a, "الكلمة", null, false);
        add.addView(word, Ui.lp(0, Ui.WRAP, 1));
        s.body.addView(add, Ui.lp(Ui.MATCH, Ui.WRAP));
        s.primaryButton("إضافة", v -> {
            String w = word.getText().toString().trim();
            if (w.isEmpty()) { Sheets.toast(a, "اكتب الكلمة أولاً"); return; }
            List<String> ids = new ArrayList<>(), labels = new ArrayList<>();
            ids.add("ai"); labels.add("AI Keyboard");
            try {
                for (String id : ly.emad.midad.tools.Tools.IDS) if (!ids.contains(id)) { ids.add(id); labels.add(ly.emad.midad.tools.Tools.label(id)); }
            } catch (Throwable ignored) { }
            Sheets.pick(a, "الأداة", labels.toArray(new String[0]), -1, i -> {
                List<String[]> m = triggers(a);
                m.add(new String[]{w, "t:" + ids.get(i)});
                saveTriggers(a, m);
                word.setText("");
                fill[0].run();
            });
        });
        s.onDismiss(p::changed);
        s.show();
    }
}
