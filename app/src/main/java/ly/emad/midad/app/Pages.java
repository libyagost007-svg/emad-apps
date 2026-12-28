package ly.emad.midad.app;

import android.Manifest;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.Cmd;
import ly.emad.midad.kb.Design;
import ly.emad.midad.kb.Keyboard;
import ly.emad.midad.kb.KeyDef;

/** The simple settings pages (each item = one core/Prefs key). */
final class Pages {
    private Pages() { }

    /** Page ids (deep link `--es page <id>`) and titles in the order of the home list. */
    static final String[][] ALL = {
            {"fx", "تأثيرات الكتابة"},
            {"themes", "السمات"}, {"style", "اللون والخط والشريط"}, {"editor", "الترتيب وتعديل الأزرار"}, {"typing", "الكتابة والاقتراحات"},
            {"phrases", "الاختصارات"}, {"clipboard", "الحافظة"}, {"emoji", "الرموز التعبيرية"}, {"motion", "الحركة والسرعة"},
            {"languages", "اللغات وزر المسافة"}, {"translate", "الترجمة العائمة"}, {"feedback", "الصوت والاهتزاز"},
            {"profiles", "الإعدادات المحفوظة"}};

    static String title(String id) {
        for (String[] p : ALL) if (p[0].equals(id)) return p[1];
        return null;
    }

    static Page make(MainActivity a, String id) {
        switch (id) {
            case "fx": return new FxPage(a);
            case "themes": return new ThemesPage(a);
            case "style": return new StylePage(a);
            case "editor": return new KeyEditor(a);
            case "typing": return new Typing(a);
            case "phrases": return new PhrasesPage(a);
            case "clipboard": return new Clipboard(a);
            case "emoji": return new EmojiPage(a);
            case "motion": return new Motion(a);
            case "languages": return new Languages(a);
            case "translate": return new Translate(a);
            case "feedback": return new Feedback(a);
            case "profiles": return new ProfilesPage(a);
            default: return null;
        }
    }

    // ================================================================== الكتابة والاقتراحات
    static final class Typing extends Page {
        Typing(MainActivity a) { super(a); }
        @Override String id() { return "typing"; }
        @Override String title() { return "الكتابة والاقتراحات"; }
        @Override View build() {
            LinearLayout col = column();
            col.addView(Ui.section(c, "الاقتراحات"));
            col.addView(group(
                    slider(Prefs.SUG_COUNT, 3, 1, 7, 1, "", "عدد الاقتراحات", "عدد الكلمات التي تظهر فوق الحروف"),
                    sw(Prefs.LY_EAST, true, "كلمات ليبية شرقية", "من القاموس الليبي، وتظهر في الاقتراحات"),
                    sw(Prefs.LY_WEST, true, "كلمات ليبية غربية", null),
                    sw(Prefs.PREFIX_LEARN, true, "يتعلم من أول حرفين", "تظهر الكلمة التي تختارها أولًا في المرة القادمة عندما تكتب الحرفين الأولين نفسيهما")));
            // 3.1.15 his words «بعد نكتب جملة كاتبها قبل طول يطلعلي كلمة اللي بعدها»
            col.addView(Ui.section(c, "الكلمة التالية"));
            col.addView(group(
                    sw(Prefs.NEXT_WORD, true, "اقتراح الكلمة التالية من جملك",
                            "عندما تكرر جملة كتبتها من قبل تظهر كلمتها التالية أولًا. يبقى ما يتعلّمه في هاتفك ولا يُرسل إلى أي جهة، ولا يتعلّم من خانات كلمات المرور والرموز والبطاقات"),
                    Ui.navRow(c, "مسح ما تعلّمه", "الجمل وحدها، أو الكلمات والجمل معًا", v -> askClear())));
            col.addView(Ui.section(c, "التصحيح"));
            col.addView(group(sw(Prefs.SUGGEST_FIX, true, "اقتراح التصحيح في الشريط",
                    "تبقى كلمتك كما كتبتها دائمًا. وعند احتمال الخطأ تظهر الكلمة الصحيحة في الشريط بلون مختلف، ولا تُستبدل إلا إذا ضغطت عليها")));
            col.addView(Ui.section(c, "الأزرار"));
            col.addView(group(
                    sw(Prefs.NUMBER_ROW, true, "صف الأرقام", "صف من 1 إلى 0 فوق الحروف"),
                    sw(Prefs.SYMBOL_HINTS, true, "الرموز في زوايا الحروف", "تُكتب بالضغط المطوّل والاختيار")));
            // 3.1.6: the new groups go last, so the settings he knows keep their places on the page
            col.addView(Ui.section(c, "في الشريط"));
            // the autofill strip exists from Android 16 only (res/xml-v36/method.xml), so its switch shows there only
            if (android.os.Build.VERSION.SDK_INT >= 36)
                col.addView(group(
                        sw(Prefs.EMOJI_SUG, true, "الرموز التعبيرية والأعلام في الاقتراحات", "اكتب اسم دولة ليظهر علمها، أو كلمة مثل «حب» ليظهر رمزها"),
                        sw(Prefs.INLINE_AUTOFILL, true, "اقتراحات الملء التلقائي في الشريط",
                                "كلمات المرور والعناوين التي تحفظها خدمة الملء في الهاتف. ترسمها الخدمة نفسها، ولا يقرأ مِداد محتواها ولا يحفظه")));
            else
                col.addView(group(
                        sw(Prefs.EMOJI_SUG, true, "الرموز التعبيرية والأعلام في الاقتراحات", "اكتب اسم دولة ليظهر علمها، أو كلمة مثل «حب» ليظهر رمزها")));
            col.addView(Ui.section(c, "رموز التحقق"));
            col.addView(group(
                    sw(Prefs.OTP_STRIP, true, "رموز التحقق من «رسائلي» في الشريط",
                            "يظهر الرمز أول الشريط لخمس دقائق بعد وصول الرسالة، وتكتبه ضغطة واحدة. لا يحفظه مِداد ولا يتعلمه، ويختفي بعد استعماله أو بالضغط على × بجانبه"),
                    sw(Prefs.OTP_AUTO, true, "تعبئة الرمز دون ضغط",
                            "إذا وصل الرمز وخانة الرمز مفتوحة وفارغة، يكتبه مِداد وحده مرة واحدة، ولا يضغط تأكيدًا ولا إرسالًا. رموز المصارف والدفع تحتاج ضغطتك دائمًا، وفي غير خانة الرمز يبقى الرمز في الشريط")));
            col.addView(Ui.section(c, "الكتابة الذكية"));
            col.addView(group(sw(Prefs.SMART_TOUCH, false, "اللمس الذكي",
                    "عند الضغط بين حرفين يختار الحرف الذي يكمل كلمة، والحذف مرة واحدة يعيد الحرف الذي ضغطته. لا يعمل في خانات كلمات المرور والأرقام والبريد والروابط")));
            return scroll(col);
        }

        /** 3.1.15: works at once (not a setting that waits for «حفظ»); his phrases, shortcuts and settings stay. */
        private void askClear() {
            a.choose("مسح ما تعلّمه مِداد", "لا يمكن التراجع عن المسح. تبقى جملك المحفوظة واختصاراتك وإعداداتك كما هي",
                    new String[]{"مسح الجمل فقط", "مسح الكلمات والجمل"}, i -> {
                        ly.emad.midad.text.Suggest.clearLearned(c, i == 1);
                        a.toast(i == 1 ? "مُسحت الكلمات والجمل" : "مُسحت الجمل");
                    });
        }
    }

    // ================================================================== الحافظة
    static final class Clipboard extends Page {
        private android.widget.EditText pinField;
        private TextView permState;
        private View permBtn;

        Clipboard(MainActivity a) { super(a); }
        @Override String id() { return "clipboard"; }
        @Override String title() { return "الحافظة"; }
        @Override View build() {
            LinearLayout col = column();
            col.addView(Ui.section(c, "مدة بقاء المنسوخ"));
            col.addView(group(
                    choice(Prefs.CLIP_KEEP, "7d", "مدة بقاء المنسوخ", "المثبّت لا يُحذف أبدًا",
                            new String[][]{{"1h", "ساعة"}, {"1d", "يوم"}, {"3d", "3 أيام"}, {"7d", "أسبوع"}, {"30d", "شهر"}, {"forever", "للأبد"}}),
                    slider(Prefs.CLIP_MAX, 50, 10, 200, 10, "", "أقصى عدد للمنسوخ",
                            "عند الامتلاء يحلّ الجديد محل أقدم عنصر غير مثبّت")));
            col.addView(Ui.section(c, "الصور"));
            col.addView(group(
                    choice(Prefs.PIC_KEEP, ly.emad.midad.clip.PicShelf.DEFAULT_KEEP, "مدة بقاء الصور",
                            "لقطات الشاشة والصور المنسوخة في تبويب «الصور». المثبّتة تبقى، وتختفي الصورة فور إرسالها",
                            ly.emad.midad.clip.PicShelf.KEEPS)));
            col.addView(Ui.section(c, "البحث في الحافظة"));
            col.addView(group(sw(Prefs.CLIP_SEARCH, true, "زر البحث 🔍 في الحافظة",
                    "تكتب أول الكلمة أو الرقم فيظهر المنسوخ القديم. عند إلغائه تعود الحافظة بلا زر البحث")));
            col.addView(Ui.section(c, "آخر منسوخ"));
            col.addView(group(
                    sw(Prefs.CLIP_CHIP, true, "آخر منسوخ في الشريط", "زر أبيض في بداية الشريط، يُلصق عند الضغط عليه، وتخفيه × حتى تنسخ شيئًا جديدًا"),
                    sw(Prefs.CLIP_LAST_TOP, false, "آخر منسوخ فوق التبويبات", "يظهر في الحافظة فوق الشريط الذي فيه «أبج» ولا يتحرك مع التمرير")));
            col.addView(Ui.section(c, "أزرار المنسوخ في الشريط"));
            col.addView(group(
                    sw(Prefs.ACT_CALL, true, "زر الاتصال", "بجانب رقم الهاتف المنسوخ، يفتح لوحة الاتصال والرقم مكتوب فيها"),
                    sw(Prefs.ACT_WA, true, "زر واتساب", "يفتح محادثة الرقم المنسوخ إن كان واتساب مثبّتًا"),
                    sw(Prefs.ACT_CODE, true, "زر رمز الدولة", "يضيف رمز الدولة إلى الرقم أو يحذفه منه عند اللصق"),
                    sw(Prefs.ACT_OPEN, true, "زر فتح الرابط", "يعرض عنوان الرابط المنسوخ قبل فتحه"),
                    sw(Prefs.ACT_CLEAN, true, "زر التنظيف", "يظهر عندما تكون في النص مسافات أو أسطر أو رموز زائدة"),
                    Ui.note(c, "الزر الذي توقفه يختفي من الشريط، ويبقى في ⋮ بالحافظة")));
            col.addView(Ui.section(c, "ثبّت نص جديد"));
            LinearLayout pin = Ui.vbox(c);
            pin.setPadding(Ui.dp(c, 16), Ui.dp(c, 10), Ui.dp(c, 16), Ui.dp(c, 12));
            pinField = Ui.field(c, "اكتب النص الذي تريد تثبيته", "نص جديد للمثبّت");
            pinField.setMinLines(2);
            pin.addView(pinField, Ui.lp(Ui.MATCH, Ui.WRAP));
            pin.addView(Ui.primary(c, "ثبّت النص", v -> {
                String t = pinField.getText().toString();
                if (t.trim().isEmpty()) { a.toast("اكتب النص أولًا"); return; }
                if (ly.emad.midad.clip.ClipStore.addPinned(a, t)) {
                    pinField.setText("");
                    a.hideKeyboard();
                    a.toast("تم التثبيت ✓ ويظهر ضمن المثبّت في الحافظة");
                }
            }), Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 8, 0, 0));
            col.addView(group(pin));
            if (a.takePinNew()) pinField.post(() -> { pinField.requestFocus(); a.showKeyboard(pinField); });
            a.takeTabNew();  // 3.1.3: «جمل مزخرفة» / «حب» are gone from the clipboard (his sentences stay saved, unshown)
            col.addView(Ui.section(c, "قفل الحافظة"));
            col.addView(group(sw(Prefs.CLIP_LOCK, false, "قفل الحافظة 🔒", "تُفتح ببصمتك أو بقفل هاتفك، وتُقفل عند الخروج من الخانة")));
            col.addView(Ui.section(c, "صور الشاشة"));
            LinearLayout perm = Ui.hbox(c);
            perm.setPadding(Ui.dp(c, 18), Ui.dp(c, 10), Ui.dp(c, 18), Ui.dp(c, 12));
            permState = Ui.text(c, "", 14, 600, Ui.TEXT2);
            perm.addView(permState, Ui.lp(0, Ui.WRAP, 1));
            permBtn = Ui.secondary(c, "اسمح بالوصول إلى الصور", v -> a.askPhotos());
            perm.addView(permBtn);
            col.addView(group(sw(Prefs.CLIP_SCREENS, true, "تظهر صور الشاشة في الحافظة",
                    "تظهر لقطات الشاشة في تبويب «الصور» بالحافظة، وتختفي الصورة فور إرسالها"), perm));
            refresh();
            return scroll(col);
        }
        void refresh() {
            if (permState == null) return;
            boolean ok = photosAllowed(a);
            permState.setText(ok ? "إذن الصور: مسموح ✓" : "إذن الصور: غير مسموح");
            permState.setTextColor(ok ? Ui.OK : Ui.WARN);
            permState.setContentDescription(ok ? "إذن الصور مسموح" : "إذن الصور غير مسموح");
            permBtn.setVisibility(ok ? View.GONE : View.VISIBLE);
        }
        @Override void onResume() { refresh(); }
    }

    static String photoPermission() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static boolean photosAllowed(MainActivity a) {
        return a.checkSelfPermission(photoPermission()) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    // ================================================================== اللون والخط والشريط (3.1.1)
    static final class StylePage extends Page {
        StylePage(MainActivity a) { super(a); }
        @Override String id() { return "style"; }
        @Override String title() { return "اللون والخط والشريط"; }
        @Override View build() {
            LinearLayout col = column();
            col.addView(Ui.section(c, "لون مِداد"));
            col.addView(group(swatches()));
            col.addView(noteBox("تأخذ الحواف والأزرار المختارة والعدسة وزر الإدخال هذا اللون، وتبقى السمات بألوانها."));
            col.addView(Ui.section(c, "الخط"));
            String[][] fonts = new String[ly.emad.midad.core.Style.FONTS.length][];
            for (int i = 0; i < fonts.length; i++) fonts[i] = ly.emad.midad.core.Style.FONTS[i].clone();
            TextView sample = Ui.text(c, "السلام عليكم ورحمة الله · Hello 123", 18, 400, Ui.TEXT);
            sample.setPadding(Ui.dp(c, 18), Ui.dp(c, 4), Ui.dp(c, 18), Ui.dp(c, 14));
            sample.setContentDescription("مثال الخط");
            col.addView(group(choice(Prefs.FONT, ly.emad.midad.core.Style.DEFAULT_FONT, "خط صفحات الإعدادات",
                    "لصفحات مِداد فقط، وتبقى لوحة المفاتيح بخط الهاتف كما كانت. «آيفون القديم» أقرب بديل مجاني لخط iOS 7، و«آريل» هو Arimo بمقاسات آريل نفسها", fonts), sample));
            col.addView(Ui.section(c, "الشريط"));
            col.addView(group(sw(Prefs.EDIT_ROW, true, "أزرار تحديد الكل ونسخ ولصق", "صف فوق الشريط، تخفيه وتظهره من هنا")));
            col.addView(noteBox("جرّب في لوحة المفاتيح بالأسفل: يظهر كل تغيير فورًا."));
            return scroll(col);
        }

        /** The blues as round swatches with their names; the chosen one has a ring. */
        private View swatches() {
            LinearLayout row = Ui.hbox(c);
            row.setPadding(Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 12));
            String cur = d.s(Prefs.ACCENT, ly.emad.midad.core.Style.DEFAULT_ACCENT);
            for (String[] b : ly.emad.midad.core.Style.BLUES) {
                int col = 0xFF000000 | Integer.parseInt(b[0], 16);
                LinearLayout cell = Ui.vbox(c);
                cell.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
                View dot = new View(c);
                boolean on = b[0].equalsIgnoreCase(cur);
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                g.setColor(col);
                if (on) g.setStroke(Ui.dp(c, 3), 0xFFFFFFFF);
                dot.setBackground(g);
                cell.addView(dot, Ui.lp(Ui.dp(c, 42), Ui.dp(c, 42)));
                TextView name = Ui.text(c, b[1], 11.5f, on ? 700 : 400, on ? Ui.TEXT : Ui.MUTED);
                name.setGravity(android.view.Gravity.CENTER);
                name.setPadding(0, Ui.dp(c, 6), 0, 0);
                cell.addView(name, Ui.lp(Ui.MATCH, Ui.WRAP));
                cell.setContentDescription("لون مِداد: " + b[1] + (on ? "، مختار" : ""));
                cell.setOnClickListener(v -> d.put(Prefs.ACCENT, b[0]));
                Ui.press(cell);
                row.addView(cell, Ui.lp(0, Ui.WRAP, 1));
            }
            return row;
        }
    }

    // ================================================================== الحركة والسرعة
    static final class Motion extends Page {
        Motion(MainActivity a) { super(a); }
        @Override String id() { return "motion"; }
        @Override String title() { return "الحركة والسرعة"; }
        @Override View build() {
            LinearLayout col = column();
            col.addView(Ui.section(c, "تأثير الضغط على الزر"));
            String[][] fx = new String[ly.emad.midad.kb.PressFx.EFFECTS.length][];
            for (int i = 0; i < fx.length; i++) fx[i] = new String[]{ly.emad.midad.kb.PressFx.EFFECTS[i], ly.emad.midad.kb.PressFx.NAMES[i]};
            col.addView(group(
                    choice(Prefs.PRESS_EFFECT, "dark", "تأثير الضغط", null, fx),
                    slider(Prefs.PRESS_SPEED, 100, 25, 300, 5, "%", "سرعة تأثير الضغط على الحرف", "أكثر = أسرع، ويُكتب الحرف فورًا")));
            col.addView(Ui.section(c, "الحرف فوق الزر"));
            col.addView(group(
                    sw(Prefs.PREVIEW, true, "يظهر الحرف فوق الزر", "عند الضغط على حرف يكبر فوقه"),
                    slider(Prefs.PREVIEW_SPEED, 100, 25, 300, 5, "%", "سرعة ظهور المنبثق فوق الزر", "أكثر = أسرع")));
            col.addView(Ui.section(c, "الضغط المطوّل"));
            col.addView(group(
                    slider(Prefs.LONG_MS, 350, 150, 900, 50, " ms", "مدة الضغط المطوّل", "مدة الانتظار قبل ظهور القائمة"),
                    slider(Prefs.POPUP_SPEED, 100, 25, 300, 5, "%", "سرعة القائمة المنبثقة", "أكثر = أسرع"),
                    choice(Prefs.POPUP_EFFECT, "expand", "شكل الانبثاق", null,
                            new String[][]{{"expand", "تكبير"}, {"slide", "انزلاق"}, {"fade", "تلاشي"}, {"bounce", "قفزة"}, {"none", "بدون"}})));
            col.addView(Ui.section(c, "تبديل اللغة"));
            col.addView(group(
                    choice(Prefs.LANG_EFFECT, "slide", "تأثير تبديل اللغة", null,
                            new String[][]{{"slide", "انزلاق"}, {"fade", "تلاشي"}, {"flip", "قلب"}, {"zoom", "تكبير"}, {"cube", "مكعب"}, {"none", "بدون"}}),
                    slider(Prefs.LANG_SPEED, 100, 25, 300, 5, "%", "سرعة تأثير تبديل اللغة", "أكثر = أسرع")));
            col.addView(noteBox("جرّب في لوحة المفاتيح بالأسفل: يظهر كل تغيير فورًا."));
            return scroll(col);
        }
    }

    // ================================================================== اللغات وزر المسافة
    static final class Languages extends Page {
        private TextView warn;

        Languages(MainActivity a) { super(a); }
        @Override String id() { return "languages"; }
        @Override String title() { return "اللغات وزر المسافة"; }
        @Override View build() {
            LinearLayout col = column();
            col.addView(Ui.section(c, "اللغات"));
            col.addView(group(choice(Prefs.LANGS, "ar,en", "لغات لوحة المفاتيح", null,
                    new String[][]{{"ar", "العربية فقط"}, {"ar,en", "العربية والإنجليزية"}})));
            col.addView(Ui.section(c, "تبديل اللغة"));
            col.addView(group(choice(Prefs.LANG_SWITCH, "both", "طريقة تبديل اللغة", "سحب المسافة يمينًا أو يسارًا، أو زر اللغة",
                    new String[][]{{"swipe", "سحب المسافة"}, {"key", "زر اللغة"}, {"both", "كلاهما"}})));
            warn = Ui.text(c, "", 13, 600, Ui.WARN);
            warn.setPadding(Ui.dp(c, 24), Ui.dp(c, 4), Ui.dp(c, 24), Ui.dp(c, 4));
            col.addView(warn);
            col.addView(Ui.section(c, "عدسة التكبير"));
            col.addView(group(sw(Prefs.LENS, true, "عدسة التكبير على المسافة",
                    "سحب سريع على المسافة = تبديل اللغة. اضغط وانتظر ثم اسحب = تكبّر العدسة الحروف ويتحرك المؤشر حرفًا حرفًا، "
                            + "وإذا حرّكت إصبعك إلى الحروف يتحرك كلمةً كلمة، وعند رفع إصبعك تختفي العدسة."),
                    choice(Prefs.LENS_SPEED, "calm", "سرعة المؤشر في العدسة",
                            "هادئة: حرف لكل ثلاثة أرباع زر، والسحب السريع ينقل كلمةً كلمة. سريعة: عرض المسافة يقطع النص كله",
                            new String[][]{{"calm", "هادئة"}, {"normal", "متوسطة"}, {"fast", "سريعة"}})));
            listen(this::check);
            check();
            return scroll(col);
        }
        /** A setting that would leave him without a way to switch (no «تبديل اللغة» key in his layout) is pointed out. */
        void check() {
            if (warn == null) return;
            String w = "";
            boolean two = d.s(Prefs.LANGS, "ar,en").contains("en");
            String sw = d.s(Prefs.LANG_SWITCH, "both");
            if (!two) w = "لغة واحدة فقط: لا يعمل تبديل اللغة حتى تضيف الإنجليزية.";
            else if (!"swipe".equals(sw) && !hasLangKey(Keyboard.design(d)))
                w = "ترتيبك لا يحتوي على زر «تبديل اللغة»، لذا يبقى السحب على المسافة يبدّل اللغة حتى تضيفه من «الترتيب وتعديل الأزرار» ← «إضافة زر».";
            warn.setText(w);
            warn.setVisibility(w.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    static boolean hasLangKey(Design d) {
        for (String p : new String[]{"ar", "en", "numrow"})
            for (List<KeyDef> r : d.rows(p)) for (KeyDef k : r) if (Cmd.LANG.equals(k.cmd) || Cmd.LANG.equals(k.longCmd)) return true;
        return false;
    }

    // ================================================================== الترجمة العايمة
    static final class Translate extends Page {
        private TextView state;
        private View btn;

        Translate(MainActivity a) { super(a); }
        @Override String id() { return "translate"; }
        @Override String title() { return "الترجمة العائمة"; }
        @Override View build() {
            LinearLayout col = column();
            col.addView(Ui.section(c, "زر الترجمة"));
            LinearLayout perm = Ui.hbox(c);
            perm.setPadding(Ui.dp(c, 18), Ui.dp(c, 10), Ui.dp(c, 18), Ui.dp(c, 12));
            state = Ui.text(c, "", 14, 600, Ui.TEXT2);
            perm.addView(state, Ui.lp(0, Ui.WRAP, 1));
            btn = Ui.secondary(c, "اسمح بالظهور فوق التطبيقات", v -> {
                try {
                    a.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + a.getPackageName())));
                } catch (Throwable t) {
                    a.toast("تعذّر فتح الإعداد");
                }
            });
            perm.addView(btn);
            col.addView(group(
                    sw(Prefs.FLOAT_TRANSLATE, false, "زر ترجمة عائم بعد النسخ", "عند نسخ نص في أي تطبيق يظهر زر صغير لترجمته"),
                    choice(Prefs.TRANSLATE_DIR, ly.emad.midad.clip.Translate.target(d), "يترجم إلى",
                            "تلقائي: العربية إلى الإنجليزية، وأي لغة أخرى إلى العربية",
                            new String[][]{{"auto", "تلقائي"}, {"en", "الإنجليزية"}, {"ar", "العربية"}, {"fr", "الفرنسية"}, {"it", "الإيطالية"}, {"tr", "التركية"}}),
                    perm));
            col.addView(noteBox("يحتاج الزر إلى إذن «الظهور فوق التطبيقات»، وتنزّل أول ترجمة ملف اللغة مرة واحدة."));
            // 3.1.6: the language packs on the phone, so he knows what works without internet
            col.addView(Ui.section(c, "حزم اللغات"));
            packs = Ui.text(c, "…", 14, 500, Ui.TEXT2);
            packs.setPadding(Ui.dp(c, 18), Ui.dp(c, 12), Ui.dp(c, 18), Ui.dp(c, 12));
            col.addView(group(packs));
            refresh();
            return scroll(col);
        }
        private TextView packs;
        void refresh() {
            if (state == null) return;
            if (packs != null) {
                ly.emad.midad.clip.Translate t = ly.emad.midad.clip.Translate.get();
                if (t == null) packs.setText("الترجمة غير متاحة في هذه النسخة");
                else t.downloaded(a, l -> { String s = ly.emad.midad.clip.Translate.packsLine(l); packs.setText(s); });
            }
            boolean ok = Settings.canDrawOverlays(a);
            state.setText(ok ? "الظهور فوق التطبيقات: مسموح ✓" : "الظهور فوق التطبيقات: غير مسموح");
            state.setTextColor(ok ? Ui.OK : Ui.WARN);
            state.setContentDescription(ok ? "الظهور فوق التطبيقات مسموح" : "الظهور فوق التطبيقات غير مسموح");
            btn.setVisibility(ok ? View.GONE : View.VISIBLE);
        }
        @Override void onResume() { refresh(); }
    }

    // ================================================================== الصوت والاهتزاز
    static final class Feedback extends Page {
        Feedback(MainActivity a) { super(a); }
        @Override String id() { return "feedback"; }
        @Override String title() { return "الصوت والاهتزاز"; }
        @Override View build() {
            LinearLayout col = column();
            col.addView(Ui.section(c, "عند الضغط على زر"));
            col.addView(group(
                    sw(Prefs.SOUND, false, "صوت الأزرار", null),
                    sw(Prefs.VIBRATE, true, "اهتزاز الأزرار", null)));
            return scroll(col);
        }
    }
}
