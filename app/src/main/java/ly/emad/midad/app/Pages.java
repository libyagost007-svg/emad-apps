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
            {"themes", "الثيمات"}, {"style", "اللون والخط والشريط"}, {"editor", "الترتيب وتعديل الأزرار"}, {"typing", "الكتابة والاقتراحات"},
            {"phrases", "الاختصارات"}, {"clipboard", "الحافظة"}, {"emoji", "الإيموجي"}, {"motion", "الحركة والسرعة"},
            {"languages", "اللغات وزر المسافة"}, {"translate", "الترجمة العايمة"}, {"feedback", "الصوت والاهتزاز"},
            {"profiles", "الإعدادات المحفوظة"}};

    static String title(String id) {
        for (String[] p : ALL) if (p[0].equals(id)) return p[1];
        return null;
    }

    static Page make(MainActivity a, String id) {
        switch (id) {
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
                    slider(Prefs.SUG_COUNT, 3, 1, 7, 1, "", "عدد الاقتراحات", "كم كلمة تبان فوق الحروف"),
                    sw(Prefs.LY_EAST, true, "كلمات ليبية شرقاوية", "من القاموس الليبي، تبان في الاقتراحات"),
                    sw(Prefs.LY_WEST, true, "كلمات ليبية غرباوية", null),
                    sw(Prefs.PREFIX_LEARN, true, "يتعلم من أول حرفين", "الكلمة اللي تختارها تطلع أول مرة الجاية لما تكتب نفس أول حرفين")));
            col.addView(Ui.section(c, "التصحيح"));
            col.addView(group(sw(Prefs.AUTOCORRECT, true, "التصحيح التلقائي", "يصلّح الغلطات وما يغيرش الكلمات الليبية للفصحى")));
            col.addView(Ui.section(c, "الأزرار"));
            col.addView(group(
                    sw(Prefs.NUMBER_ROW, true, "صف الأرقام", "صف 1 لين 0 فوق الحروف"),
                    sw(Prefs.SYMBOL_HINTS, true, "الرموز في زوايا الحروف", "تنكتب بالضغط المطوّل والاختيار")));
            return scroll(col);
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
                    choice(Prefs.CLIP_KEEP, "7d", "يقعد المنسوخ قداش", "المثبّت ما يمشيش أبداً",
                            new String[][]{{"1h", "ساعة"}, {"1d", "يوم"}, {"3d", "3 أيام"}, {"7d", "أسبوع"}, {"30d", "شهر"}, {"forever", "للأبد"}}),
                    slider(Prefs.CLIP_MAX, 50, 10, 200, 10, "", "أقصى عدد للمنسوخ",
                            "لما يكمل، الجديد يكتب على أقدم واحد مش مثبّت")));
            col.addView(Ui.section(c, "آخر نسخ"));
            col.addView(group(
                    sw(Prefs.CLIP_CHIP, true, "آخر نسخ في الشريط", "حبة بيضاء في أول الشريط، تضغطها تتلصق، و× تخفيها لين تنسخ حاجة جديدة"),
                    sw(Prefs.CLIP_LAST_TOP, false, "آخر نسخ فوق التبويبات", "في الحافظة يبان فوق الشريط اللي فيه «أبج» وما يمشيش مع التمرير")));
            col.addView(Ui.section(c, "ثبّت نص جديد"));
            LinearLayout pin = Ui.vbox(c);
            pin.setPadding(Ui.dp(c, 16), Ui.dp(c, 10), Ui.dp(c, 16), Ui.dp(c, 12));
            pinField = Ui.field(c, "اكتب النص اللي تبي تثبّته", "نص جديد للمثبّتة");
            pinField.setMinLines(2);
            pin.addView(pinField, Ui.lp(Ui.MATCH, Ui.WRAP));
            pin.addView(Ui.primary(c, "ثبّت النص", v -> {
                String t = pinField.getText().toString();
                if (t.trim().isEmpty()) { a.toast("اكتب النص الأول"); return; }
                if (ly.emad.midad.clip.ClipStore.addPinned(a, t)) {
                    pinField.setText("");
                    a.hideKeyboard();
                    a.toast("تثبّت ✓ يبان في المثبّتة في الحافظة");
                }
            }), Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 8, 0, 0));
            col.addView(group(pin));
            if (a.takePinNew()) pinField.post(() -> { pinField.requestFocus(); a.showKeyboard(pinField); });
            col.addView(Ui.section(c, "جمل مزخرفة وحب"));
            LinearLayout tabsBox = Ui.vbox(c);
            tabsBox.setPadding(Ui.dp(c, 16), Ui.dp(c, 10), Ui.dp(c, 16), Ui.dp(c, 12));
            android.widget.EditText tabField = Ui.field(c, "اكتب الجملة", "جملة جديدة للتبويب");
            tabField.setMinLines(2);
            tabsBox.addView(tabField, Ui.lp(Ui.MATCH, Ui.WRAP));
            LinearLayout tabBtns = Ui.hbox(c);
            LinearLayout tabList = Ui.vbox(c);
            Runnable[] fill = new Runnable[1];
            fill[0] = () -> {
                tabList.removeAllViews();
                for (String[] t : new String[][]{{ly.emad.midad.clip.ClipTabs.DECO, "جمل مزخرفة"}, {ly.emad.midad.clip.ClipTabs.LOVE, "حب"}})
                    for (String line : ly.emad.midad.clip.ClipTabs.list(a, t[0])) {
                        LinearLayout r = Ui.hbox(c);
                        r.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 6));
                        TextView tv = Ui.text(c, line, 14, 400, Ui.TEXT2);
                        Ui.ellipsize(tv, 1);
                        r.addView(tv, Ui.lp(0, Ui.WRAP, 1));
                        r.addView(Ui.text(c, t[1], 11.5f, 600, Ui.MUTED));
                        r.addView(Ui.small(c, "✕", "احذف «" + line + "» من " + t[1], v -> { ly.emad.midad.clip.ClipTabs.remove(a, t[0], line); fill[0].run(); }));
                        tabList.addView(r);
                    }
                Ui.fontTree(tabList);
            };
            for (String[] t : new String[][]{{ly.emad.midad.clip.ClipTabs.DECO, "زيد لـ«جمل مزخرفة»"}, {ly.emad.midad.clip.ClipTabs.LOVE, "زيد لـ«حب»"}}) {
                View b = Ui.secondary(c, t[1], v -> {
                    String txt = tabField.getText().toString();
                    if (txt.trim().isEmpty()) { a.toast("اكتب الجملة الأول"); return; }
                    ly.emad.midad.clip.ClipTabs.add(a, t[0], txt);
                    tabField.setText("");
                    a.hideKeyboard();
                    a.toast("تزادت ✓ تبان في الحافظة");
                    fill[0].run();
                });
                tabBtns.addView(b, Ui.lpm(0, Ui.WRAP, c, 0, 0, 6, 0));
                ((LinearLayout.LayoutParams) b.getLayoutParams()).weight = 1;
            }
            tabsBox.addView(tabBtns, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 8, 0, 0));
            tabsBox.addView(tabList, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 8, 0, 0));
            fill[0].run();
            col.addView(group(tabsBox));
            col.addView(noteBox("تبويبات «جمل مزخرفة» و«حب» في الحافظة فيهن جملك انت بس."));
            if (a.takeTabNew() != null) tabField.post(() -> { tabField.requestFocus(); a.showKeyboard(tabField); });
            col.addView(Ui.section(c, "قفل الحافظة"));
            col.addView(group(sw(Prefs.CLIP_LOCK, false, "قفل الحافظة 🔒", "تفتحها ببصمتك ولا قفل تليفونك، وتتقفل لما تطلع من الخانة")));
            col.addView(Ui.section(c, "صور الشاشة"));
            LinearLayout perm = Ui.hbox(c);
            perm.setPadding(Ui.dp(c, 18), Ui.dp(c, 10), Ui.dp(c, 18), Ui.dp(c, 12));
            permState = Ui.text(c, "", 14, 600, Ui.TEXT2);
            perm.addView(permState, Ui.lp(0, Ui.WRAP, 1));
            permBtn = Ui.secondary(c, "اسمح بالوصول للصور", v -> a.askPhotos());
            perm.addView(permBtn);
            col.addView(group(sw(Prefs.CLIP_SCREENS, true, "صور الشاشة تبان في الحافظة",
                    "آخر لقطة شاشة بس تبان مع المنسوخ، وتختفي من الحافظة أول ما تبعثها"), perm));
            refresh();
            return scroll(col);
        }
        void refresh() {
            if (permState == null) return;
            boolean ok = photosAllowed(a);
            permState.setText(ok ? "إذن الصور: مسموح ✓" : "إذن الصور: مش مسموح");
            permState.setTextColor(ok ? Ui.OK : Ui.WARN);
            permState.setContentDescription(ok ? "إذن الصور مسموح" : "إذن الصور مش مسموح");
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
            col.addView(noteBox("الحواف والأزرار المختارة والعدسة وزر الإدخال تولّي باللون هذا. الثيمات تقعد بألوانها."));
            col.addView(Ui.section(c, "الخط"));
            String[][] fonts = new String[ly.emad.midad.core.Style.FONTS.length][];
            for (int i = 0; i < fonts.length; i++) fonts[i] = ly.emad.midad.core.Style.FONTS[i].clone();
            TextView sample = Ui.text(c, "السلام عليكم ورحمة الله · Hello 123", 18, 400, Ui.TEXT);
            sample.setPadding(Ui.dp(c, 18), Ui.dp(c, 4), Ui.dp(c, 18), Ui.dp(c, 14));
            sample.setContentDescription("مثال الخط");
            col.addView(group(choice(Prefs.FONT, ly.emad.midad.core.Style.DEFAULT_FONT, "خط صفحات الإعدادات",
                    "لصفحات مِداد بس. الكيبورد يقعد بخط التليفون زي ما كان. «آيفون القديم» أقرب بديل مجاني لخط iOS 7، و«آريل» هو Arimo بنفس مقاسات آريل", fonts), sample));
            col.addView(Ui.section(c, "الشريط"));
            col.addView(group(sw(Prefs.EDIT_ROW, true, "أزرار تحديد الكل ونسخ ولصق", "صف فوق الشريط، تخفيه وتظهره من هني")));
            col.addView(noteBox("جرّب في الكيبورد اللي تحت: كل تغيير يبان على طول."));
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
                    slider(Prefs.PRESS_SPEED, 100, 25, 300, 5, "%", "سرعة تأثير الضغط على الحرف", "أكثر = أسرع، والحرف ينكتب على طول")));
            col.addView(Ui.section(c, "الحرف فوق الزر"));
            col.addView(group(
                    sw(Prefs.PREVIEW, true, "يبان الحرف فوق الزر", "لما تضغط على حرف يكبر فوقه"),
                    slider(Prefs.PREVIEW_SPEED, 100, 25, 300, 5, "%", "سرعة ظهور المنبثق فوق الزر", "أكثر = أسرع")));
            col.addView(Ui.section(c, "الضغط المطوّل"));
            col.addView(group(
                    slider(Prefs.LONG_MS, 350, 150, 900, 50, " ms", "مدة الضغط المطوّل", "قداش تستنى قبل ما تطلع القائمة"),
                    slider(Prefs.POPUP_SPEED, 100, 25, 300, 5, "%", "سرعة القائمة المنبثقة", "أكثر = أسرع"),
                    choice(Prefs.POPUP_EFFECT, "expand", "شكل الانبثاق", null,
                            new String[][]{{"expand", "تكبير"}, {"slide", "انزلاق"}, {"fade", "تلاشي"}, {"bounce", "نطّة"}, {"none", "بدون"}})));
            col.addView(Ui.section(c, "تبديل اللغة"));
            col.addView(group(
                    choice(Prefs.LANG_EFFECT, "slide", "تأثير تبديل اللغة", null,
                            new String[][]{{"slide", "انزلاق"}, {"fade", "تلاشي"}, {"flip", "قلب"}, {"zoom", "تكبير"}, {"cube", "مكعب"}, {"none", "بدون"}}),
                    slider(Prefs.LANG_SPEED, 100, 25, 300, 5, "%", "سرعة تأثير تبديل اللغة", "أكثر = أسرع")));
            col.addView(noteBox("جرّب في الكيبورد اللي تحت: كل تغيير يبان على طول."));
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
            col.addView(group(choice(Prefs.LANGS, "ar,en", "لغات الكيبورد", null,
                    new String[][]{{"ar", "العربية بس"}, {"ar,en", "العربية والإنجليزي"}})));
            col.addView(Ui.section(c, "تبديل اللغة"));
            col.addView(group(choice(Prefs.LANG_SWITCH, "both", "كيف تبدّل اللغة", "سحب المسافة يمين أو يسار، أو زر اللغة",
                    new String[][]{{"swipe", "سحب المسافة"}, {"key", "زر اللغة"}, {"both", "الزوز"}})));
            warn = Ui.text(c, "", 13, 600, Ui.WARN);
            warn.setPadding(Ui.dp(c, 24), Ui.dp(c, 4), Ui.dp(c, 24), Ui.dp(c, 4));
            col.addView(warn);
            col.addView(Ui.section(c, "عدسة التكبير"));
            col.addView(group(sw(Prefs.LENS, true, "عدسة التكبير على المسافة",
                    "سحب سريع على المسافة = تبديل اللغة. اضغط واستنى واسحب = العدسة تكبّر الحروف والمؤشر يتحرك حرف حرف، "
                            + "ولو طلعت صبعك فوق الحروف يتحرك كلمة كلمة. ترفع صبعك تختفي العدسة.")));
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
            if (!two) w = "لغة وحدة بس: تبديل اللغة ما يخدمش لين تزيد الإنجليزي.";
            else if (!"swipe".equals(sw) && !hasLangKey(Keyboard.design(d)))
                w = "ترتيبك ما فيهاش زر «تبديل اللغة»، فالسحب على المسافة يبقى يبدّل اللغة لين تزيده من «الترتيب وتعديل الأزرار» ← «إضافة زر».";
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
        @Override String title() { return "الترجمة العايمة"; }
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
                    a.toast("ما قدرتش نفتح الإعداد");
                }
            });
            perm.addView(btn);
            col.addView(group(
                    sw(Prefs.FLOAT_TRANSLATE, false, "زر ترجمة عايم بعد النسخ", "أول ما تنسخ نص في أي تطبيق يطلع زر صغير يترجمه"),
                    choice(Prefs.TRANSLATE_TO, "en", "يترجم لـ", null,
                            new String[][]{{"en", "الإنجليزي"}, {"ar", "العربي"}, {"fr", "الفرنسي"}, {"it", "الإيطالي"}, {"tr", "التركي"}}),
                    perm));
            col.addView(noteBox("الزر يبيله إذن «الظهور فوق التطبيقات». أول ترجمة تنزّل ملف اللغة مرة وحدة."));
            refresh();
            return scroll(col);
        }
        void refresh() {
            if (state == null) return;
            boolean ok = Settings.canDrawOverlays(a);
            state.setText(ok ? "الظهور فوق التطبيقات: مسموح ✓" : "الظهور فوق التطبيقات: مش مسموح");
            state.setTextColor(ok ? Ui.OK : Ui.WARN);
            state.setContentDescription(ok ? "الظهور فوق التطبيقات مسموح" : "الظهور فوق التطبيقات مش مسموح");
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
            col.addView(Ui.section(c, "لما تضغط زر"));
            col.addView(group(
                    sw(Prefs.SOUND, false, "صوت الأزرار", null),
                    sw(Prefs.VIBRATE, true, "اهتزاز الأزرار", null)));
            return scroll(col);
        }
    }
}
