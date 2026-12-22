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
                "voice_keep_keys", "voice_service", "voice_ime", "ai_voice", "ai_voice_auto_lang");
        java.util.function.BooleanSupplier sugg = () -> Prefs.b(a, "suggestions", true);

        p.toggle("handwriting_enabled", "الكتابة بخط اليد", "اكتب على لوحة خط اليد، أو مباشرة في الحقول المدعومة على Android 13 فأحدث.", false);

        p.section("الاقتراحات");
        p.toggle("suggestions", "إظهار الاقتراحات", "شريط الكلمات المقترحة أثناء الكتابة", true);
        p.choiceInt("suggestion_count", "عدد الاقتراحات", "يعرض وضع «تمرير» حتى 20 اقتراحًا. إذا ضاق الشريط، مرّر لرؤية بقية الكلمات. اضغط مطوّلًا على كلمة لإزالتها.",
                new int[]{0, 3, 5, 7, 9}, new String[]{"تمرير", "3", "5", "7", "9"}, 0);
        p.toggle("preview_truncated_suggestions", "معاينة الاقتراحات المقتطعة", "اضغط على اقتراح ظاهر جزئيًا لقراءته كاملًا، ثم اضغط «إدراج» لاختياره.", true);
        p.slider("suggestion_text_scale", "حجم خط الاقتراحات", null, 75, 150, 100, "%");
        p.nav("لون الاقتراحات", null, "palette", () -> Pages.open(a, "suggestion_colors")).sub(() -> colorLabel(Prefs.i(a, "suggestion_color", 0)));
        p.nav("لون الاقتراحات المميّزة", null, "palette", () -> Pages.open(a, "suggestion_colors"))
                .sub(() -> colorLabel(Prefs.i(a, "suggestion_highlight_color", 0)));
        p.toggle("suggestion_contrast", "تحسين تباين الاقتراحات", "يضبط اللون عند الحاجة حتى تبقى الكلمات واضحة على خلفية الكيبورد.", true);
        p.toggle("tool_suggest", "اقتراح الأدوات", "حين تكتب كلمة أداة، مثل ai، يظهر في الشريط زر يفتحها: المساعد أو الترجمة أو الحافظة أو أي أداة تختارها", false)
                .enabledWhen(sugg);
        p.nav("كلمات الأدوات", null, "shortcut", () -> toolWords(p)).sub(() -> triggersSummary(a))
                .when(() -> Prefs.b(a, "tool_suggest", false) && sugg.getAsBoolean());
        p.toggle("spell_underline", "خط أحمر تحت الكلمات الخاطئة", "الكلمة التي لا يعرفها القاموس يظهر تحتها خط أحمر بعد كتابتها، بالعربية والإنجليزية. اضغط عليها لترى التصحيح في الشريط. بعض التطبيقات لا تُظهر الخط", false)
                .enabledWhen(sugg);
        p.toggle("hide_composing_line", "إخفاء الخط تحت الكلمة أثناء كتابتها", "بعض التطبيقات مثل انستغرام ترسم خطاً تحت الكلمة التي ما زلت تكتبها، علامةً على أن الاقتراحات قد تستبدلها. عند تفعيله تُكتب الكلمة بدون هذا الخط", false);
        p.toggle("literal_quotes", "الكلمة كما كتبتها بين «»", "حين لا يعرف القاموس كلمتك تظهر في الشريط بين علامتين لتختارها كما هي. أطفئه لتظهر بدونهما", true);
        p.toggle("item_suggest", "اقتراح الإيميلات والروابط والأرقام", "يتعلّم الإيميل أو الرابط أو رقم الهاتف كاملاً حين تكتبه، ويقترحه عندما تكتب أوله. لا يعمل في خانات كلمات المرور. اضغط مطوّلاً على الاقتراح لإزالته", false);
        p.toggle("autocorrect", "التصحيح التلقائي", "يصحح الأخطاء والهمزات عند المسافة (اضغط حذف للتراجع)", false).enabledWhen(sugg);
        p.nav("لغات التصحيح التلقائي", null, "language", () -> autocorrectLangs(p)).sub(() -> autocorrectSummary(a))
                .when(() -> Prefs.b(a, "autocorrect", false) && sugg.getAsBoolean());
        p.toggle("fix_contractions", "تصحيح اختصارات الإنجليزية", "cant تصير can't و iam تصير I am. وتقترح I'll لكلمة ill", true)
                .enabledWhen(sugg).when(() -> Langs.enabled(a).contains("en"));
        p.toggle("capital_i", "i وحدها تصير I", "في الإنجليزية، حرف i حين يكون كلمة وحده يصير I بعد المسافة. الحذف بعدها مباشرة يرجعه كما كتبته", false)
                .enabledWhen(sugg).when(() -> Langs.enabled(a).contains("en"));
        p.toggle("smart_touch", "اللمس الذكي", "حين تضغط على الحد بين حرفين يختار الكيبورد الحرف الأقرب لإكمال الكلمة التي تكتبها، مثل Gboard والآيفون، فتقل الحروف الخطأ. الضغطة في وسط الزر تبقى كما هي", false)
                .enabledWhen(sugg);
        p.toggle("split_words", "فصل الكلمات الملزوقة", "whatif تقترح what if، وكيفحالك تقترح كيف حالك", true).enabledWhen(sugg);
        p.toggle("hamza_fix", "مدقق الهمزات والتاء المربوطة", "يصحح الهمزة والتاء المربوطة والألف المقصورة فقط (انا ← أنا، مدرسه ← مدرسة، الى ← إلى) حتى مع إطفاء التصحيح التلقائي. اضغط حذف للتراجع", true)
                .enabledWhen(sugg);
        p.toggle("next_word", "توقع الكلمة التالية", "حسب طريقة كتابتك", true).enabledWhen(sugg);
        p.toggle("smart_punct", "مسافة ذكية مع علامات الترقيم", "النقطة والفاصلة وعلامة الاستفهام تلتصق بآخر الكلمة حتى لو كتبت مسافة قبلها، وتُضاف مسافة بعدها", true);
        p.toggle("emoji_sugg", "اقتراح الإيموجي", "مثلاً: حب ← ❤️", true).enabledWhen(sugg);
        p.toggle("athkar_suggest", "اقتراح الأذكار بأسمائها", "اكتب «آية الكرسي» أو «أذكار الصباح» فيقترح الشريط الذكر كاملاً", true).enabledWhen(sugg);
        p.toggle("arabizi", "العربيزي (فرانكو)", "تكتب 7abibi أو kifak فيقترح حبيبي وكيفك", true).enabledWhen(sugg);
        p.toggle("calc", "الآلة الحاسبة", "اكتب 15×3+2= فيظهر الناتج 47 لتضيفه بلمسة", true);
        p.toggle("learn", "تعلّم كلماتي", "يحفظ الكلمات الجديدة على جهازك فقط", true);
        p.toggle("inline_autofill", "الملء التلقائي في الشريط", "تظهر الحسابات وبطاقات الدفع التي تقترحها خدمة الملء التلقائي في شريط الكيبورد عند تسجيل الدخول أو الدفع.", true);
        p.toggle("sms_codes", "رموز التحقق من الرسائل", "تظهر رموز التحقق في شريط الكيبورد عندما تفتح حقل الرمز.", true);
        p.toggle("sms_autofill_permission", "السماح مرة واحدة لرموز الرسائل", "بعد منح الإذن مرة واحدة، اضغط على الرمز في الشريط لإدخاله.", false)
                .when(() -> Prefs.b(a, "sms_codes", true));
        p.toggle("sms_auto_fill", "إدخال الرمز تلقائياً", "بعد سماحك بقراءة الرسالة يُكتب الرمز في حقله بنفسه دون ضغطة، وإن لم تكن في حقل الرمز يُنسخ لتلصقه", false)
                .when(() -> Prefs.b(a, "sms_codes", true) && !Prefs.b(a, "sms_autofill_permission", false));
        p.toggle("hard_kb_language", "الكيبورد الخارجي يتبع لغة الكتابة", "بدّل بين العربية والإنجليزية من مِداد لتتبعها أحرف الكيبورد الخارجي.", true);
        p.toggle("hard_kb_hide", "الإخفاء مع لوحة مفاتيح فعلية", "عند الكتابة بلوحة مفاتيح متصلة (بلوتوث أو غطاء بلوحة مفاتيح) يختفي الكيبورد، ويعود في الحقل التالي", true);
        p.chipsBool("hard_kb_bar", "يبقى ظاهراً", null, "لا شيء", "الشريط فقط", true)
                .sub(() -> Prefs.b(a, "hard_kb_bar", true) ? "تختفي الأزرار ويبقى الشريط باقتراحات ما تكتبه وأدواته، وزر في طرفه يعيد الأزرار" : null)
                .when(() -> Prefs.b(a, "hard_kb_hide", true));

        p.section("التنسيق");
        p.toggle("autocap", "الحرف الكبير تلقائياً", "في بداية الجمل الإنجليزية", true);
        p.toggle("double_space", "نقطة بمسافتين", "الضغط مرتين على المسافة يضيف نقطة", true);
        p.toggle("mirror_brackets", "الأقواس كما تظهر في النص العربي", "في الكتابة من اليمين لليسار ينقلب شكل القوس، فالقوس الذي تضغطه يظهر معكوساً. عند تفعيله يُرسم على الزر بالشكل الذي سيظهر به في النص، ومثله « » و[ ] و{ }", false);

        AppPages.dateTime(p, false);

        p.section("اللهجات العربية");
        p.cardNote("كلمات اللهجات تظهر في الاقتراحات ولا يغيّرها التصحيح التلقائي.");
        String[][] dialects = {{"levant", "الشامية", "سوريا، لبنان، الأردن، فلسطين"}, {"egypt", "المصرية", null},
                {"gulf", "الخليجية والسعودية", "السعودية، الكويت، الإمارات، قطر، البحرين، عُمان"}, {"iraq", "العراقية", null}};
        for (String[] d : dialects) {
            p.toggleCustom(d[1], d[2], () -> dialects(a).contains(d[0]), v -> {
                Set<String> s = dialects(a);
                if (v) s.add(d[0]); else s.remove(d[0]);
                Prefs.get(a).edit().putStringSet("ar_dialects", s).apply();
            });
        }
        try { ly.emad.midad.smart.LibyanPages.rows(p); } catch (Throwable ignored) { } // smart: «القاموس الليبي» (libyan_east / libyan_west / prefix_learn / كلمات ما يلمسهاش)

        voiceSection(p);
        aiVoiceSection(p);
    }

    static boolean mic(Activity a) { return a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }

    static void askMic(Page p) {
        Activity a = p.act;
        if (!mic(a)) a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 31);
        p.content.postDelayed(p::changed, 1500);
    }

    /** «الكتابة بالصوت»: in-keyboard voice (tones, keep keys, engine, mic permission) or, when off, the voice keyboard the mic opens. */
    static void voiceSection(Page p) {
        Activity a = p.act;
        java.util.function.BooleanSupplier on = () -> Prefs.b(a, "voice_in_keyboard", true);
        p.section("الكتابة بالصوت");
        p.toggle("voice_in_keyboard", "الكتابة بالصوت داخل الكيبورد", "المايك يفتح لوحة صوت في الكيبورد نفسه ويكتب كلامك وأنت تتكلم، بدل التبديل إلى كيبورد آخر", true);
        p.toggle("voice_tones", "نغمة بداية الاستماع ونهايته", "نغمتان قصيرتان مثل Google: صاعدة حين يبدأ الاستماع ونازلة حين ينتهي. لا تُسمع والهاتف على الصامت", false).when(on);
        p.toggle("voice_keep_keys", "إبقاء الأزرار أثناء الكتابة بالصوت", "بدل لوحة الصوت يظهر المايك في شريط فوق الأزرار، فتعدّل النص وأنت تتكلم. ضغطة أي زر توقف الاستماع وتبقي ما قلته، واضغط المايك لتكمل", false).when(on);
        List<String> vals = new ArrayList<>(), labels = new ArrayList<>();
        vals.add("");
        labels.add("محرك الهاتف");
        try {
            android.content.pm.PackageManager pm = a.getPackageManager();
            for (android.content.pm.ResolveInfo r : pm.queryIntentServices(new android.content.Intent(android.speech.RecognitionService.SERVICE_INTERFACE), 0)) {
                vals.add(new android.content.ComponentName(r.serviceInfo.packageName, r.serviceInfo.name).flattenToString());
                labels.add(String.valueOf(r.loadLabel(pm)));
            }
        } catch (Throwable ignored) { }
        p.choice("voice_service", "محرك التعرّف على الكلام", "Google أو سامسونج أو تطبيق مثبّت مثل Marmalade STT، الذي يعمل بلا إنترنت",
                vals.toArray(new String[0]), labels.toArray(new String[0]), "").when(on);
        p.nav("السماح بالميكروفون", "يُطلب مرة واحدة، ويسمع الكيبورد فقط بعد ضغطك المايك", "mic", () -> askMic(p))
                .when(() -> on.getAsBoolean() && !mic(a));
        List<String[]> imes = VoiceIme.list(a);
        String[] iv = new String[imes.size() + 1], il = new String[imes.size() + 1];
        iv[0] = "";
        il[0] = "تلقائي";
        for (int i = 0; i < imes.size(); i++) { iv[i + 1] = imes.get(i)[0]; il[i + 1] = imes.get(i)[1]; }
        p.choice("voice_ime", "الإدخال الصوتي", "ما يفتحه زر المايك: Google أو سامسونج أو غيرهما", iv, il, "").when(() -> !on.getAsBoolean());
        p.nav("إضافة إدخال صوتي", "فعّل «الكتابة بالصوت من Google» أو «إدخال سامسونج الصوتي» من قائمة لوحات المفاتيح", "keyboard", () -> {
            try { a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)); } catch (Exception ignored) { }
        }).when(() -> !on.getAsBoolean());
    }

    /** «الكتابة بالصوت بالذكاء الاصطناعي»: Whisper / Gemini through the assistant's key. */
    static void aiVoiceSection(Page p) {
        Activity a = p.act;
        java.util.function.BooleanSupplier on = () -> Prefs.b(a, "ai_voice", false);
        p.section("الكتابة بالصوت بالذكاء الاصطناعي");
        p.toggle("ai_voice", "الكتابة بالصوت بالذكاء الاصطناعي", "يسجّل كلامك ويحوّله إلى نص بنموذج Whisper أو Gemini بمفتاح المساعد نفسه. يفهم اللهجات وخلط اللغات ويضع علامات الترقيم. يذهب الصوت من هاتفك مباشرة إلى المزوّد الذي اخترته", false);
        String pid, pname;
        String[] models;
        boolean key;
        try {
            ly.emad.midad.smart.Ai.Provider pr = ly.emad.midad.smart.Ai.provider(a);
            pid = pr.id;
            pname = pr.name;
            models = ly.emad.midad.smart.AiVoice.models(pr.id);
            key = ly.emad.midad.smart.Ai.hasKey(a);
        } catch (Throwable e) {
            pid = "";
            pname = "";
            models = null;
            key = false;
        }
        if (!key) {
            p.cardNote("أضف مفتاح المساعد أولاً من صفحة «AI Keyboard» في الإعدادات. حتى ذلك يكتب محرك الهاتف").when(on);
        } else if (models == null) {
            p.cardNote(pname + " لا يحوّل الكلام إلى نص. اختر Groq أو OpenAI أو Gemini في إعدادات المساعد").when(on);
        } else {
            String[] ml = new String[models.length];
            String[] desc;
            try { desc = ly.emad.midad.smart.AiVoice.modelLabels(pid); } catch (Throwable e) { desc = new String[0]; }
            for (int i = 0; i < models.length; i++) ml[i] = (i < desc.length ? desc[i] : models[i]) + " (" + models[i] + ")";
            p.choice("ai_voice_model_" + pid, "نموذج تحويل الكلام", "groq".equals(pid) ? "Groq مجاني بحد يومي، وهو الأسرع" : null, models, ml, models[0]).when(on);
            p.toggle("ai_voice_auto_lang", "اكتشاف اللغة تلقائياً", "للكلام المخلوط بين لغتين. بدونه يكتب بلغة لوحة الصوت، وهو أدق في الجمل القصيرة", false).when(on);
        }
        p.nav("السماح بالميكروفون", "يُطلب مرة واحدة، ويسمع الكيبورد فقط بعد ضغطك المايك", "mic", () -> askMic(p))
                .when(() -> on.getAsBoolean() && !mic(a));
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
