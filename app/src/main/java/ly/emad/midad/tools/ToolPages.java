package ly.emad.midad.tools;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.UserDictionary;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import ly.emad.midad.app.Page;
import ly.emad.midad.app.Pages;
import ly.emad.midad.app.Sheets;
import ly.emad.midad.app.Ui;
import ly.emad.midad.app.Widgets;
import ly.emad.midad.core.Prefs;

/** The tools' settings pages: clipboard, shortcuts, decorate, reply_templates, app_profiles, quick_row.
 *  Rows, order, wording and defaults follow the original screens item by item. */
final class ToolPages {
    private ToolPages() { }

    static void register() {
        Pages.register("clipboard", "الحافظة", ToolPages::clipboard);
        Pages.register("shortcuts", "الاختصارات", ToolPages::shortcuts);
        Pages.register("decorate", "الزخرفة", ToolPages::decorate);
        Pages.register("reply_templates", "قوالب الرد", ToolPages::templates);
        Pages.register("app_profiles", "كيبورد لكل تطبيق", ToolPages::profiles);
        Pages.register("quick_row", "سطر الإجراءات السريعة", ToolPages::quickRow);
    }

    // ================================================================= clipboard
    /** Photo permission that lets the keyboard see new screenshots. */
    static String photoPermission() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static boolean screenshotsOn(Context c) {
        return Prefs.b(c, "clip_screenshots", false) && c.checkSelfPermission(photoPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    static void clipboard(Page p) {
        Activity a = p.act;
        p.section("سجل الحافظة")
                .toggle("clip_history", "حفظ سجل الحافظة", "افتحه من زر الحافظة في شريط الأدوات", true)
                .toggle("clip_folders_enabled", "تفعيل مجلدات الحافظة", null, false)
                .chipsCustom("مدة بقاء المنسوخ", "بعدها يُحذف المقطع من السجل. المقاطع المثبّتة لا تُحذف أبداً", TDb.KEEP_LABELS,
                        () -> TDb.indexOf(TDb.KEEP_VALUES, TDb.keep(a)), i -> TDb.setKeep(a, TDb.KEEP_VALUES[i]))
                .choiceInt("clip_max", "أقصى عدد للمقاطع", "لما يتعبّى السجل، المنسوخ الجديد يحل محل أقدم مقطع غير مثبّت",
                        TDb.MAX_VALUES, TDb.MAX_LABELS, TDb.MAX_DEFAULT)
                .toggle("clip_sections", "فصل المثبّتة عن الأحدث", "قسمان منفصلان: الأحدث والمثبّتة، مثل كيبورد سامسونج", true)
                .toggle("clip_pinned_on_top", "قسم المثبّتة في الأعلى", "اضغط مطوّلاً على مقطع مثبّت واسحبه لتغيير مكانه", false)
                .when(() -> Prefs.b(a, "clip_sections", true))
                .toggle("clip_pinned_first", "المثبّتة أولاً", " ", true)
                .sub(() -> Prefs.b(a, "clip_pinned_first", true) ? "اضغط مطوّلاً على مقطع مثبّت واسحبه لتغيير مكانه" : "كل المقاطع بالترتيب الذي تختاره تحت")
                .when(() -> !Prefs.b(a, "clip_sections", true))
                .chipsBool("clip_oldest_first", "ترتيب المقاطع", "تبدّله أيضاً من زر في شريط الحافظة", "الأحدث أولاً", "الأقدم أولاً", false)
                .toggle("clip_suggest", "اقتراح آخر نص منسوخ", "يظهر في شريط الأدوات للصق السريع", true)
                .choiceCustom("عرض آخر نص منسوخ", " ", new String[]{"جزئي: بجانب أزرار الشريط", "كامل: مكان الشريط"},
                        () -> Prefs.b(a, "clip_full_bar", false) ? 1 : 0, i -> Prefs.put(a, "clip_full_bar", i == 1))
                .sub(() -> Prefs.b(a, "clip_full_bar", false) ? "يأخذ الشريط كله مثل Gboard، وزر × يرجع الأزرار" : "مختصر بجانب أزرار الشريط")
                .when(() -> Prefs.b(a, "clip_suggest", true))
                .toggle("clip_confirm_clear", "تأكيد قبل مسح الحافظة", "زر الحذف في حافظة الكيبورد يسألك قبل مسح كل المقاطع غير المثبّتة", true)
                .toggleCustom("نسخ لقطات الشاشة", "كل لقطة شاشة تأخذها تُنسخ إلى الحافظة وتُحفظ في سجلها، وتظهر في الشريط للصق السريع",
                        () -> screenshotsOn(a), v -> {
                            Prefs.put(a, "clip_screenshots", v);
                            if (v && a.checkSelfPermission(photoPermission()) != PackageManager.PERMISSION_GRANTED)
                                a.requestPermissions(new String[]{photoPermission()}, 41);
                        });
        PageBits.cardNote(p, "لا يتم حفظ كلمات المرور أو النصوص التي يحددها التطبيق كحساسة.");
        // «مسح سجل الحافظة»: a full-width button under the card, with the original's confirm dialog
        p.fullView(PageBits.inset(a, PageBits.secondary(a, "مسح سجل الحافظة", false, v -> Pages.confirmDanger(a, "مسح سجل الحافظة؟",
                "تُحذف كل المقاطع، والمثبّتة أيضاً. لا يمكن التراجع.", "مسح", () -> {
                    TDb.get(a).clearAll();
                    Sheets.toast(a, "تم مسح سجل الحافظة");
                }))));
        p.owns("clip_history", "clip_suggest", "clip_full_bar", "clip_sections", "clip_pinned_on_top", "clip_pinned_first", "clip_oldest_first",
                "clip_confirm_clear", "clip_expire", "clip_keep", "clip_max", "clip_screenshots", "clip_folders_enabled");
    }

    // ================================================================= shortcuts
    static void shortcuts(Page p) {
        Activity a = p.act;
        p.section("");
        PageBits.cardNote(p, "اكتب الاختصار في أي مكان، فتظهر عبارته أولاً في شريط الاقتراحات باللون المميز. اضغطها لإدراجها. تعمل حتى لو كانت الاقتراحات مطفأة.");
        p.toggle("shortcuts_on", "تفعيل الاختصارات", "أطفئها لتتوقف كلها مؤقتاً: لا تظهر ولا تُستبدل، وتبقى محفوظة كما هي حتى تشغّلها", true)
                .toggle("shortcut_auto", "استبدال تلقائي عند المسافة", "يصبح الاختصار عبارته عند الضغط على المسافة. زر الحذف بعدها يعيده كما كتبته.", false)
                .enabledWhen(() -> Prefs.b(a, "shortcuts_on", true));
        // search + «إضافة»
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 10));
        EditText search = PageBits.field(a, "ابحث في الاختصارات…", "", false);
        search.setContentDescription("ابحث في الاختصارات");
        top.addView(search, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView add = PageBits.primary(a, "إضافة", null);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        al.setMarginStart(Ui.dp(a, 10));
        top.addView(add, al);
        p.fullView(top);
        LinearLayout headerRow = (LinearLayout) Ui.sectionHeader(a, " ");
        TextView header = (TextView) headerRow.getChildAt(1);
        p.fullView(headerRow);
        LinearLayout list = Ui.vbox(a);
        Ui.card(list, null);
        LinearLayout listWrap = Ui.vbox(a);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
        ll.setMargins(Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 16), Ui.dp(a, 6));
        listWrap.addView(list, ll);
        p.fullView(listWrap);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            String q = norm(search.getText().toString().trim());
            List<TDb.Sc> shown = new ArrayList<>();
            for (TDb.Sc s : TDb.get(a).shortcuts()) if (q.isEmpty() || norm(s.key).contains(q) || norm(s.phrase).contains(q)) shown.add(s);
            header.setText(shown.size() + " اختصار");
            if (shown.isEmpty()) {
                TextView e = Ui.text(a, q.isEmpty() ? "لا توجد اختصارات بعد." : "لا نتائج.", 12.5f, 400, Ui.MUTED);
                e.setPaddingRelative(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 14));
                list.addView(e);
            }
            int n = 0;
            for (TDb.Sc s : shown) {
                if (n >= 400) break;
                if (n++ > 0) list.addView(PageBits.divider(a));
                View edit = PageBits.iconButton(a, "edit", "تعديل", Ui.MUTED, v -> shortcutDialog(a, s, false, fill[0]));
                View del = PageBits.iconButton(a, "trash", "حذف", Ui.MUTED, v -> Pages.confirmDanger(a, "حذف الاختصار «" + s.key + "»؟", null, "حذف", () -> {
                    TDb.get(a).deleteShortcut(s.key);
                    fill[0].run();
                }));
                LinearLayout r = PageBits.row(a, s.key, 17, s.phrase, 2, edit, del);
                r.setContentDescription(s.key);
                r.setOnClickListener(v -> shortcutDialog(a, s, false, fill[0]));
                list.addView(r);
            }
        };
        add.setOnClickListener(v -> shortcutDialog(a, null, false, fill[0]));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { fill[0].run(); }
            @Override public void afterTextChanged(android.text.Editable e) { }
        });
        fill[0].run();
        p.fullView(PageBits.inset(a, PageBits.secondary(a, "استعادة الاختصارات الجاهزة", false, v -> { TDb.get(a).restoreDefaultShortcuts(); fill[0].run(); })));
        p.fullView(PageBits.inset(a, PageBits.secondary(a, "استيراد اختصارات", false, v -> importSheet(a, fill[0]))));
        p.owns("shortcuts_on", "shortcut_auto");
    }

    /** Lower-case, no tashkeel/tatweel, alef forms unified (search). */
    static String norm(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if (ch >= 0x064B && ch <= 0x0652 || ch == 'ـ') continue;
            if (ch == 'أ' || ch == 'إ' || ch == 'آ') ch = 'ا';
            b.append(ch);
        }
        return b.toString();
    }

    /** New / edit shortcut sheet: «الاختصار», «العبارة», «قالب بمتغيّرات» (+ note), حفظ / إلغاء. */
    static void shortcutDialog(Activity a, TDb.Sc s, boolean templateDefault, Runnable done) {
        Sheets.Sheet sh = new Sheets.Sheet(a, s == null ? "اختصار جديد" : "تعديل الاختصار");
        LinearLayout box = PageBits.box(a);
        box.addView(PageBits.label(a, "الاختصار"));
        EditText key = PageBits.field(a, "مثلاً: س1", s == null ? "" : s.key, false);
        box.addView(key);
        box.addView(PageBits.label(a, "العبارة"), PageBits.top(a, 10));
        EditText phrase = PageBits.field(a, "مثلاً: السلام عليكم ورحمة الله وبركاته", s == null ? "" : s.phrase, true);
        box.addView(phrase);
        LinearLayout tplRow = new LinearLayout(a);
        tplRow.setGravity(Gravity.CENTER_VERTICAL);
        tplRow.addView(Ui.text(a, "قالب بمتغيّرات", 15, 500, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        Widgets.MSwitch tpl = new Widgets.MSwitch(a, s != null ? s.template : templateDefault);
        tpl.setContentDescription("قالب بمتغيّرات");
        tplRow.addView(tpl);
        tplRow.setOnClickListener(v -> tpl.toggle());
        tplRow.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 4));
        box.addView(tplRow);
        TextView note = Ui.text(a, "اكتب المتغيّر بين قوسين مزدوجين مثل {{الاسم}}، ثم افتح القالب من شريط الأدوات.", 13, 400, Ui.MUTED);
        note.setVisibility(tpl.isChecked() ? View.VISIBLE : View.GONE);
        tpl.setListener(v -> note.setVisibility(v ? View.VISIBLE : View.GONE));
        box.addView(note);
        sh.body.addView(box);
        LinearLayout btns = new LinearLayout(a);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        btns.setPadding(Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 16), Ui.dp(a, 14));
        TextView save = PageBits.primary(a, "حفظ", v -> {
            String k = key.getText().toString().trim(), ph = phrase.getText().toString();
            if (k.isEmpty() || k.contains(" ")) { key.setError("اكتب اختصاراً بدون مسافات"); return; }
            if (ph.trim().isEmpty()) { phrase.setError("اكتب العبارة"); return; }
            boolean template = tpl.isChecked();
            if (template && Templates.vars(ph).isEmpty()) { phrase.setError("اكتب متغيّراً واحداً على الأقل مثل {{الاسم}}"); return; }
            TDb.get(a).putShortcut(s == null ? null : s.key, k, ph, template);
            sh.dismiss();
            done.run();
        });
        btns.addView(save, new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(Ui.textButton(a, "إلغاء", Ui.ACCENT, v -> sh.dismiss()));
        sh.body.addView(btns);
        sh.show();
        (s == null ? key : phrase).requestFocus();
    }

    /** «استيراد اختصارات»: from Android's personal dictionary, or from a file (Gboard export, or one «key = phrase» per line). */
    private static void importSheet(Activity a, Runnable done) {
        Sheets.Sheet sh = new Sheets.Sheet(a, "استيراد اختصارات");
        TextView body = Ui.text(a, "كيبورد سامسونج لا يسمح لأي تطبيق بقراءة اختصاراته، لكن يمكن جلبها من القاموس الشخصي في Android إن كانت محفوظة فيه، أو من ملف قاموس Gboard المُصدَّر، أو من ملف نصي: في كل سطر الاختصار ثم = ثم العبارة.",
                14, 400, Ui.MUTED);
        body.setLineSpacing(Ui.dpf(a, 4), 1f);
        body.setPadding(Ui.dp(a, 22), Ui.dp(a, 4), Ui.dp(a, 22), Ui.dp(a, 12));
        sh.body.addView(body);
        sh.body.addView(PageBits.inset(a, PageBits.primary(a, "من القاموس الشخصي في Android", v -> {
            sh.dismiss();
            int n = 0;
            try (Cursor c = a.getContentResolver().query(UserDictionary.Words.CONTENT_URI,
                    new String[]{UserDictionary.Words.WORD, UserDictionary.Words.SHORTCUT}, null, null, null)) {
                while (c != null && c.moveToNext()) {
                    String word = c.getString(0), sc = c.getString(1);
                    if (sc != null && !sc.trim().isEmpty() && word != null && !word.isEmpty()) { TDb.get(a).putShortcut(null, sc.trim(), word, false); n++; }
                }
            } catch (Exception ignored) { }
            Sheets.toast(a, n == 0 ? "لم يُعثر على اختصارات في القاموس الشخصي" : "استُورد " + n + " اختصار");
            done.run();
        })));
        sh.body.addView(PageBits.inset(a, PageBits.secondary(a, "من ملف", false, v -> {
            sh.dismiss();
            ly.emad.midad.theme.PickActivity.open(a, new String[]{"text/plain", "application/zip", "text/*", "application/octet-stream"}, uri -> {
                if (uri == null) return;
                int n = importFile(a, uri);
                Sheets.toast(a, n <= 0 ? "لم يُعثر على اختصارات في الملف" : "استُورد " + n + " اختصار");
                done.run();
            });
        })));
        sh.show();
    }

    /** Reads a Gboard dictionary export (zip with dictionary.txt, or the txt: word TAB shortcut TAB locale) or «key = phrase» lines. */
    static int importFile(Context c, Uri uri) {
        String text;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) return 0;
            byte[] b = readAll(in, 8_000_000);
            if (b.length > 4 && b[0] == 'P' && b[1] == 'K') {
                text = "";
                try (ZipInputStream z = new ZipInputStream(new java.io.ByteArrayInputStream(b))) {
                    ZipEntry e;
                    while ((e = z.getNextEntry()) != null) {
                        if (!e.isDirectory() && e.getName().toLowerCase(Locale.ROOT).endsWith(".txt")) { text = new String(readAll(z, 8_000_000), StandardCharsets.UTF_8); break; }
                    }
                }
            } else text = new String(b, StandardCharsets.UTF_8);
        } catch (Exception e) { return 0; }
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        int n = 0;
        for (String line : text.split("\r?\n")) {
            if (line.trim().isEmpty() || line.startsWith("#")) continue;
            String k, ph;
            int eq = line.indexOf('=');
            String[] parts = line.split("\t");
            if (parts.length >= 2 && eq < 0) { ph = parts[0].trim(); k = parts[1].trim(); }
            else if (eq > 0) { k = line.substring(0, eq).trim(); ph = line.substring(eq + 1).trim(); }
            else continue;
            if (k.isEmpty() || ph.isEmpty() || k.contains(" ")) continue;
            TDb.get(c).putShortcut(null, k, ph, Templates.isTemplate(ph));
            n++;
        }
        return n;
    }

    static byte[] readAll(InputStream in, int max) throws java.io.IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int r;
        while ((r = in.read(buf)) > 0) { o.write(buf, 0, r); if (o.size() > max) throw new java.io.IOException("too big"); }
        return o.toByteArray();
    }

    // ================================================================= decorate
    /** Turning zakhrafa on also starts it and puts its ✦ button first on the bar (and takes it out of the hidden tools), as the original does. */
    static void setDecoEnabled(Context c, boolean on) {
        Prefs.put(c, "deco_enabled", on);
        if (!on) return;
        Prefs.put(c, "deco_active", true);
        List<String> hidden = splitList(Prefs.s(c, "hidden_tools", ""));
        if (hidden.remove("decorate")) Prefs.put(c, "hidden_tools", String.join(",", hidden));
        String barPref = Prefs.s(c, "toolbar_tools", null);
        List<String> bar = barPref == null ? new ArrayList<>(Arrays.asList(Tools.DEFAULT_BAR)) : splitList(barPref);
        if (!bar.contains("decorate")) {
            bar.add(0, "decorate");
            Prefs.put(c, "toolbar_tools", String.join(",", bar));
        }
    }

    static List<String> splitList(String s) {
        List<String> l = new ArrayList<>();
        if (s == null) return l;
        for (String x : s.split(",")) if (!x.trim().isEmpty()) l.add(x.trim());
        return l;
    }

    static void decorate(Page p) {
        Activity a = p.act;
        p.section("");
        p.toggleCustom("تفعيل الزخرفة", "تزخرف الكلام وأنت تكتب، بالعربي والإنجليزي", () -> Prefs.b(a, "deco_enabled", false), v -> setDecoEnabled(a, v));
        PageBits.cardNote(p, "بعد التفعيل يظهر زر الزخرفة ✦ بشريط الكيبورد: اضغطه لإيقاف الزخرفة مؤقتاً أو تشغيلها، ومن شريط الزخرفة فوق الأحرف تختار شكلاً آخر بلمسة. لا تُزخرف حقول كلمات السر والإيميل والروابط.");
        decoList(p, "الزخرفة العربية", Deco.AR_IDS, "deco_ar", Deco.DEF_AR, true);
        decoList(p, "الزخرفة الإنجليزية", Deco.LA_IDS, "deco_la", Deco.DEF_LA, false);
        p.owns("deco_enabled", "deco_active", "deco_ar", "deco_la");
    }

    /** One card of radio rows: «بدون زخرفة», then each style shown on the sample («مثال على الزخرفة» / «Hello World 123»). */
    private static void decoList(Page p, String title, String[] ids, String key, String def, boolean ar) {
        Activity a = p.act;
        p.section(title);
        LinearLayout box = Ui.vbox(a);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            box.removeAllViews();
            String cur = Prefs.s(a, key, def);
            for (int i = 0; i < ids.length; i++) {
                String id = ids[i];
                if (i > 0) box.addView(PageBits.divider(a));
                String label = id.endsWith("_none") ? "بدون زخرفة" : ar ? Deco.arabic(id, "مثال على الزخرفة") : Deco.latin(id, "Hello World 123");
                box.addView(PageBits.radioRow(a, i, label, id.equals(cur), v -> {
                    Prefs.put(a, key, id);
                    fill[0].run();
                }));
            }
        };
        fill[0].run();
        p.view(box);
    }

    // ================================================================= reply templates
    static void templates(Page p) {
        Activity a = p.act;
        p.note("القالب عبارة فيها متغيّرات بين قوسين مزدوجين مثل {{الاسم}}. اختره من «قوالب الرد» في الشريط، واملأ المتغيّرات، ثم «إدراج الرد».");
        p.section("القوالب الجاهزة");
        LinearLayout built = Ui.vbox(a);
        for (String[] b : Templates.BUILTIN) {
            if (built.getChildCount() > 0) built.addView(PageBits.divider(a));
            built.addView(PageBits.row(a, b[0], 15, b[1], 2));
        }
        p.view(built);
        p.section("قوالبك");
        LinearLayout mine = Ui.vbox(a);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            mine.removeAllViews();
            int n = 0;
            for (TDb.Sc s : TDb.get(a).shortcuts()) {
                if (!s.template && !Templates.isTemplate(s.phrase)) continue;
                if (n++ > 0) mine.addView(PageBits.divider(a));
                View edit = PageBits.iconButton(a, "edit", "تعديل", Ui.MUTED, v -> shortcutDialog(a, s, true, fill[0]));
                View del = PageBits.iconButton(a, "trash", "حذف", Ui.MUTED, v -> Pages.confirmDanger(a, "حذف القالب «" + s.key + "»؟", null, "حذف", () -> {
                    TDb.get(a).deleteShortcut(s.key);
                    fill[0].run();
                }));
                mine.addView(PageBits.row(a, s.key, 16, s.phrase, 2, edit, del));
            }
            if (n == 0) mine.addView(PageBits.row(a, "لا توجد قوالب بعد", 15, "أضف قالباً، مثلاً: مرحباً {{الاسم}}، موعدك {{الوقت}}", 2));
        };
        fill[0].run();
        p.view(mine);
        p.button("قالب جديد", () -> shortcutDialog(a, null, true, fill[0]));
    }

    // ================================================================= app profiles
    static void profiles(Page p) {
        Activity a = p.act;
        p.note("لكل تطبيق كيبورده: لغة الكتابة، وصف الأرقام، وأزرار الشريط. افتح الكيبورد داخل التطبيق الذي تريد تخصيصه، ثم اضغط «كيبورد لكل تطبيق» في الشريط.");
        p.section("التطبيقات المخصّصة");
        LinearLayout box = Ui.vbox(a);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            box.removeAllViews();
            List<String> pk = Profiles.packages(a);
            if (pk.isEmpty()) box.addView(PageBits.row(a, "لا توجد تطبيقات مخصّصة بعد", 15, null, 0));
            for (String pkg : pk) {
                if (box.getChildCount() > 0) box.addView(PageBits.divider(a));
                LinearLayout r = PageBits.row(a, Profiles.appName(a, pkg), 15, Profiles.summary(a, pkg), 2);
                r.setOnClickListener(v -> editProfile(a, pkg, fill[0]));
                box.addView(r);
            }
        };
        fill[0].run();
        p.view(box);
        p.section("الشرائط الجاهزة");
        for (int i = 1; i < Profiles.BAR_IDS.length; i++) {
            StringBuilder sb = new StringBuilder();
            for (String t : Profiles.BAR_TOOLS[i]) { if (sb.length() > 0) sb.append("، "); sb.append(Tools.label(t)); }
            p.info(Profiles.BAR_NAMES[i], sb.toString());
        }
        p.owns("app_keyboard_profiles");
    }

    private static void editProfile(Activity a, String pkg, Runnable done) {
        new AlertDialog.Builder(a).setTitle(Profiles.appName(a, pkg))
                .setItems(new String[]{"أزرار الشريط", "لغة الكتابة", "صف الأرقام", "استعادة الافتراضي"}, (d, w) -> {
                    org.json.JSONObject pr = Profiles.get(a, pkg);
                    if (w == 0) {
                        String bar = pr == null ? "" : pr.optString("bar", "");
                        int sel = 0; for (int i = 0; i < Profiles.BAR_IDS.length; i++) if (Profiles.BAR_IDS[i].equals(bar)) sel = i;
                        Sheets.pick(a, "أزرار الشريط", Profiles.BAR_NAMES, sel, k -> { Profiles.put(a, pkg, "bar", k == 0 ? null : Profiles.BAR_IDS[k]); done.run(); });
                    } else if (w == 1) {
                        List<String> codes = new ArrayList<>(); List<String> names = new ArrayList<>();
                        codes.add(""); names.add("تلقائي");
                        for (String l : LangPanel.enabled(a)) { codes.add(l); names.add(LangPanel.name(l)); }
                        String cur = pr == null ? "" : pr.optString("lang", "");
                        Sheets.pick(a, "لغة الكتابة", names.toArray(new String[0]), Math.max(0, codes.indexOf(cur)), k -> {
                            Profiles.put(a, pkg, "lang", codes.get(k).isEmpty() ? null : codes.get(k)); done.run();
                        });
                    } else if (w == 2) {
                        int cur = pr == null ? -1 : pr.optInt("digits", -1);
                        Sheets.pick(a, "صف الأرقام", Profiles.DIGIT_NAMES, cur + 1, k -> { Profiles.put(a, pkg, "digits", k == 0 ? null : (Object) (k - 1)); done.run(); });
                    } else { Profiles.remove(a, pkg); done.run(); }
                }).show();
    }

    // ================================================================= quick row
    static String quickSummary(Context c) {
        StringBuilder sb = new StringBuilder();
        for (String s : QuickRow.items(c)) { if (sb.length() > 0) sb.append("، "); sb.append(Tools.label(s)); }
        return sb.length() == 0 ? "لا شيء" : sb.toString();
    }

    /** Toggle (as in Appearance ← Toolbar) and the editor «أزرار سطر الإجراءات»: «الظاهرة بالترتيب» (↑ ↓ ✕) and «أضف». */
    static void quickRow(Page p) {
        Activity a = p.act;
        p.section("")
                .toggle("quick_row", "سطر الإجراءات السريعة", "سطر فوق الشريط فيه نسخ ولصق وتحديد الكل وحذف الكل وتراجع وإعادة، أو أي زر تختاره. يُمرَّر يميناً ويساراً إذا كثرت أزراره", false)
                .nav("أزرار سطر الإجراءات", " ", "grid", () -> quickSheet(a, p::changed)).sub(() -> quickSummary(a))
                .when(() -> Prefs.b(a, "quick_row", false));
        p.owns("quick_row", "quick_row_items");
    }

    private static void fillQuick(Activity a, LinearLayout shown, LinearLayout avail, Runnable refill) {
        shown.removeAllViews();
        avail.removeAllViews();
        List<String> items = new ArrayList<>(Arrays.asList(QuickRow.items(a)));
        if (items.isEmpty()) shown.addView(PageBits.row(a, "لا شيء", 14, null, 0));
        int dim = Ui.alpha(Ui.MUTED, 0.4f);
        for (int i = 0; i < items.size(); i++) {
            final int k = i;
            if (i > 0) shown.addView(PageBits.divider(a));
            View up = PageBits.iconButton(a, "arrow_up", "لأعلى", k > 0 ? Ui.ACCENT : dim,
                    v -> { if (k > 0) { java.util.Collections.swap(items, k, k - 1); QuickRow.save(a, items); refill.run(); } });
            View down = PageBits.iconButton(a, "arrow_down", "لأسفل", k < items.size() - 1 ? Ui.ACCENT : dim,
                    v -> { if (k < items.size() - 1) { java.util.Collections.swap(items, k, k + 1); QuickRow.save(a, items); refill.run(); } });
            View rm = PageBits.iconButton(a, "close", "إزالة", Ui.DANGER, v -> { items.remove(k); QuickRow.save(a, items); refill.run(); });
            shown.addView(PageBits.row(a, Tools.label(items.get(i)), 15, null, 0, up, down, rm));
        }
        Set<String> have = new LinkedHashSet<>(items);
        int n = 0;
        for (String s : QuickRow.available()) {
            if (have.contains(s)) continue;
            if (n++ > 0) avail.addView(PageBits.divider(a));
            View plus = PageBits.iconButton(a, "plus", "أضف", Ui.ACCENT, v -> { items.add(s); QuickRow.save(a, items); refill.run(); });
            LinearLayout r = PageBits.row(a, Tools.label(s), 15, null, 0, plus);
            r.setOnClickListener(v -> { items.add(s); QuickRow.save(a, items); refill.run(); });
            avail.addView(r);
        }
    }

    /** The same editor as a bottom sheet (what the original opens from «أزرار سطر الإجراءات»). */
    static void quickSheet(Activity a, Runnable after) {
        Sheets.Sheet sh = new Sheets.Sheet(a, "أزرار سطر الإجراءات");
        sh.body.addView(Ui.sectionHeader(a, "الظاهرة بالترتيب"));
        LinearLayout shown = Ui.vbox(a);
        sh.body.addView(shown);
        sh.body.addView(Ui.sectionHeader(a, "أضف"));
        LinearLayout avail = Ui.vbox(a);
        sh.body.addView(avail);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> fillQuick(a, shown, avail, fill[0]);
        fill[0].run();
        sh.primaryButton("تم", v -> sh.dismiss());
        sh.onDismiss(() -> { if (after != null) after.run(); });
        sh.show();
    }
}
