package ly.emad.midad.tools;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.database.Cursor;
import android.provider.UserDictionary;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.app.Page;
import ly.emad.midad.app.Pages;
import ly.emad.midad.core.Prefs;

/** The tools' settings pages: clipboard, shortcuts, decorate, reply_templates, app_profiles, quick_row. */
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
    static void clipboard(Page p) {
        Activity a = p.act;
        p.section("سجل الحافظة")
                .toggle("clip_history", "حفظ سجل الحافظة", "لا يتم حفظ كلمات المرور أو النصوص التي يحددها التطبيق كحساسة.", true)
                .toggle("clip_folders_enabled", "تفعيل مجلدات الحافظة", "رتّب مقاطعك في مجلدات مثل العمل والعناوين والدراسة", false)
                .toggle("clip_expire", "حذف تلقائي بعد 3 أيام", "المقاطع المثبّتة لا تُحذف", false)
                .toggle("clip_sections", "فصل المثبّتة عن الأحدث", "قسمان: الأحدث والمثبّتة", true)
                .toggle("clip_pinned_on_top", "قسم المثبّتة في الأعلى", "عند فصل المثبّتة عن الأحدث", false)
                .toggle("clip_pinned_first", "المثبّتة أولاً", "عند عرض المقاطع في قائمة واحدة", true)
                .toggle("clip_oldest_first", "الأقدم أولاً", "ترتيب المقاطع: الأحدث أولاً أو الأقدم أولاً", false)
                .toggle("clip_list", "عرض المقاطع كقائمة", "بدلاً من البطاقات", false)
                .toggle("clip_show_all", "عرض كل المقاطع", "عند تفعيل المجلدات: كل المقاطع بدل المجلد الحالي", true);
        p.section("آخر نص منسوخ")
                .toggle("clip_suggest", "اقتراح آخر نص منسوخ", "يظهر في الشريط للصق السريع، و× يخفيه حتى النسخ التالي", true)
                .toggle("clip_full_bar", "عرض آخر نص منسوخ كاملاً", "كامل: مكان الشريط. جزئي: بجانب أزرار الشريط", false);
        p.section("خيارات أخرى")
                .toggle("clip_confirm_clear", "تأكيد قبل مسح الحافظة", null, true)
                .toggle("clip_screenshots", "نسخ لقطات الشاشة", "يحتاج إذن الوصول إلى الصور", false)
                .danger("مسح سجل الحافظة", () -> Pages.confirm(a, "مسح سجل الحافظة؟", "تُحذف كل المقاطع، والمثبّتة أيضاً. لا يمكن التراجع.", "مسح", () -> {
                    TDb.get(a).clearAll();
                    android.widget.Toast.makeText(a, "تم مسح سجل الحافظة", android.widget.Toast.LENGTH_SHORT).show();
                }));
        p.section("مجلدات الحافظة");
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            box.removeAllViews();
            List<TDb.Folder> fs = TDb.get(a).folders();
            for (TDb.Folder f : fs) {
                box.addView(PageUi.row(a, f.name, null, null, v -> new AlertDialog.Builder(a).setTitle(f.name)
                        .setItems(new String[]{"إعادة تسمية", "حذف المجلد"}, (d, w) -> {
                            if (w == 0) folderDialog(a, f, fill[0]);
                            else Pages.confirm(a, "حذف المجلد", "تبقى مقاطعه في الحافظة بدون مجلد.", "حذف", () -> { TDb.get(a).deleteFolder(f.id); fill[0].run(); });
                        }).show()));
                box.addView(PageUi.divider(a));
            }
            box.addView(PageUi.row(a, "＋ مجلد جديد", null, null, v -> folderDialog(a, null, fill[0])));
        };
        fill[0].run();
        p.view(box);
        p.note("اضغط مطولاً على مقطع في الحافظة لتنقله إلى مجلد أو تثبته أو تعدّله.");
        p.owns("clip_history", "clip_suggest", "clip_full_bar", "clip_sections", "clip_pinned_on_top", "clip_pinned_first", "clip_oldest_first",
                "clip_list", "clip_show_all", "clip_confirm_clear", "clip_expire", "clip_screenshots", "clip_folders_enabled");
    }

    private static void folderDialog(Activity a, TDb.Folder f, Runnable done) {
        LinearLayout box = PageUi.dialogBox(a);
        EditText e = PageUi.edit(a, "اسم المجلد", f == null ? "" : f.name, false);
        box.addView(e);
        new AlertDialog.Builder(a).setTitle(f == null ? "مجلد جديد" : "إعادة تسمية").setView(box)
                .setPositiveButton("حفظ", (d, w) -> {
                    String n = e.getText().toString().trim();
                    if (n.isEmpty()) return;
                    boolean ok = f == null ? TDb.get(a).addFolder(n) >= 0 : TDb.get(a).renameFolder(f.id, n);
                    if (!ok) android.widget.Toast.makeText(a, "اسم المجلد مستخدم", android.widget.Toast.LENGTH_SHORT).show();
                    done.run();
                }).setNegativeButton("إلغاء", null).show();
    }

    // ================================================================= shortcuts
    static void shortcuts(Page p) {
        Activity a = p.act;
        p.note("اكتب الاختصار في أي مكان، فتظهر عبارته أولاً في شريط الاقتراحات باللون المميز، واضغطها لتكتبها.");
        p.section("الاختصارات")
                .toggle("shortcuts_on", "تفعيل الاختصارات", null, true)
                .toggle("shortcut_auto", "استبدال تلقائي عند المسافة", "يصبح الاختصار عبارته عند الضغط على المسافة. زر الحذف بعدها يعيده كما كتبته.", false);
        p.section("اختصاراتك");
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        EditText search = PageUi.edit(a, "ابحث في الاختصارات…", "", false);
        top.addView(search, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView add = PageUi.text(a, "إضافة", 15, PageUi.accent(a), true);
        add.setPadding(Ui.px(a, 14), Ui.px(a, 10), Ui.px(a, 8), Ui.px(a, 10));
        top.addView(add);
        box.addView(top);
        TextView count = PageUi.text(a, "", 13, PageUi.fg2(a), false);
        count.setPadding(Ui.px(a, 4), Ui.px(a, 8), Ui.px(a, 4), Ui.px(a, 4));
        box.addView(count);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            String q = search.getText().toString().trim();
            List<TDb.Sc> all = TDb.get(a).shortcuts();
            count.setText(all.size() + " اختصار");
            int shown = 0;
            for (TDb.Sc s : all) {
                if (!q.isEmpty() && !s.key.contains(q) && !s.phrase.contains(q)) continue;
                if (++shown > 300) break;
                list.addView(PageUi.row(a, s.key + "  ←  " + s.phrase.replace('\n', ' '), s.template ? "قالب بمتغيّرات" : null, null,
                        v -> new AlertDialog.Builder(a).setTitle(s.key).setItems(new String[]{"تعديل", "حذف"}, (d, w) -> {
                            if (w == 0) shortcutDialog(a, s, false, fill[0]);
                            else Pages.confirm(a, "حذف الاختصار «" + s.key + "»؟", null, "حذف", () -> { TDb.get(a).deleteShortcut(s.key); fill[0].run(); });
                        }).show()));
                list.addView(PageUi.divider(a));
            }
        };
        add.setOnClickListener(v -> shortcutDialog(a, null, false, fill[0]));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { fill[0].run(); }
            @Override public void afterTextChanged(Editable e) { }
        });
        fill[0].run();
        p.view(box);
        p.button("استعادة الاختصارات الجاهزة", () -> { TDb.get(a).restoreDefaultShortcuts(); fill[0].run(); });
        p.button("استيراد اختصارات", () -> importDialog(a, fill[0]));
        p.owns("shortcuts_on", "shortcut_auto");
    }

    static void shortcutDialog(Activity a, TDb.Sc s, boolean templateDefault, Runnable done) {
        LinearLayout box = PageUi.dialogBox(a);
        EditText key = PageUi.edit(a, "مثلاً: س1", s == null ? "" : s.key, false);
        EditText phrase = PageUi.edit(a, "مثلاً: السلام عليكم ورحمة الله وبركاته", s == null ? "" : s.phrase, true);
        TextView l1 = PageUi.text(a, "الاختصار", 13, PageUi.fg2(a), false), l2 = PageUi.text(a, "العبارة", 13, PageUi.fg2(a), false);
        l2.setPadding(0, Ui.px(a, 10), 0, 0);
        box.addView(l1); box.addView(key); box.addView(l2); box.addView(phrase);
        Switch tpl = new Switch(a);
        tpl.setText("قالب بمتغيّرات");
        tpl.setChecked(s != null ? s.template : templateDefault);
        tpl.setPadding(0, Ui.px(a, 12), 0, 0);
        box.addView(tpl);
        TextView note = PageUi.text(a, "اكتب المتغيّر بين قوسين مزدوجين مثل {{الاسم}}، ثم اختر القالب من «قوالب الرد» في الشريط لتملأه.", 12.5f, PageUi.fg2(a), false);
        note.setPadding(0, Ui.px(a, 4), 0, Ui.px(a, 4));
        box.addView(note);
        AlertDialog d = new AlertDialog.Builder(a).setTitle(s == null ? "اختصار جديد" : "تعديل الاختصار").setView(box)
                .setPositiveButton("حفظ", null).setNegativeButton("إلغاء", null).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String k = key.getText().toString().trim(), ph = phrase.getText().toString();
            if (k.isEmpty() || k.contains(" ")) { key.setError("اكتب اختصاراً بدون مسافات"); return; }
            if (ph.trim().isEmpty()) { phrase.setError("اكتب العبارة"); return; }
            boolean template = tpl.isChecked();
            if (template && Templates.vars(ph).isEmpty()) { phrase.setError("اكتب متغيّراً واحداً على الأقل مثل {{الاسم}}"); return; }
            TDb.get(a).putShortcut(s == null ? null : s.key, k, ph, template);
            d.dismiss();
            done.run();
        }));
        d.show();
    }

    private static void importDialog(Activity a, Runnable done) {
        new AlertDialog.Builder(a).setTitle("استيراد اختصارات")
                .setMessage("بعض الهواتف (مثل سامسونج) لا تسمح بقراءة اختصارات لوحة مفاتيحها. يمكنك الاستيراد من القاموس الشخصي في Android، أو لصق نص فيه سطر لكل اختصار بالشكل: الاختصار = العبارة")
                .setPositiveButton("من القاموس الشخصي في Android", (d, w) -> {
                    int n = 0;
                    try (Cursor c = a.getContentResolver().query(UserDictionary.Words.CONTENT_URI,
                            new String[]{UserDictionary.Words.WORD, UserDictionary.Words.SHORTCUT}, null, null, null)) {
                        while (c != null && c.moveToNext()) {
                            String word = c.getString(0), sc = c.getString(1);
                            if (sc != null && !sc.trim().isEmpty() && word != null && !word.isEmpty()) { TDb.get(a).putShortcut(null, sc.trim(), word, false); n++; }
                        }
                    } catch (Exception ignored) { }
                    android.widget.Toast.makeText(a, n == 0 ? "لم يُعثر على اختصارات" : "استُورد " + n + " اختصار", android.widget.Toast.LENGTH_SHORT).show();
                    done.run();
                })
                .setNeutralButton("من نص", (d, w) -> {
                    LinearLayout box = PageUi.dialogBox(a);
                    EditText e = PageUi.edit(a, "س1 = السلام عليكم\nشك = شكراً جزيلاً", "", true);
                    e.setMinLines(5);
                    box.addView(e);
                    new AlertDialog.Builder(a).setTitle("الصق الاختصارات").setView(box).setPositiveButton("استيراد", (d2, w2) -> {
                        int n = 0;
                        for (String line : e.getText().toString().split("\n")) {
                            String[] parts = line.split("\t");
                            int eq = line.indexOf('=');
                            String k, ph;
                            if (eq > 0) { k = line.substring(0, eq).trim(); ph = line.substring(eq + 1).trim(); }
                            else if (parts.length >= 2) { k = parts[1].trim(); ph = parts[0].trim(); } // Gboard export: word<TAB>shortcut<TAB>locale
                            else continue;
                            if (k.isEmpty() || ph.isEmpty() || k.contains(" ")) continue;
                            TDb.get(a).putShortcut(null, k, ph, Templates.isTemplate(ph));
                            n++;
                        }
                        android.widget.Toast.makeText(a, "استُورد " + n + " اختصار", android.widget.Toast.LENGTH_SHORT).show();
                        done.run();
                    }).setNegativeButton("إلغاء", null).show();
                })
                .setNegativeButton("إلغاء", null).show();
    }

    // ================================================================= decorate
    static void decorate(Page p) {
        Activity a = p.act;
        String[] arLabels = new String[Deco.AR_IDS.length], laLabels = new String[Deco.LA_IDS.length];
        for (int i = 0; i < Deco.AR_IDS.length; i++) arLabels[i] = Deco.sampleAr(Deco.AR_IDS[i]);
        for (int i = 0; i < Deco.LA_IDS.length; i++) laLabels[i] = Deco.sampleLa(Deco.LA_IDS[i]);
        TextView preview = PageUi.text(a, "", 18, PageUi.fg(a), false);
        preview.setGravity(Gravity.CENTER);
        preview.setPadding(Ui.px(a, 8), Ui.px(a, 12), Ui.px(a, 8), Ui.px(a, 12));
        Runnable upd = () -> preview.setText(Deco.apply(Prefs.s(a, "deco_ar", Deco.DEF_AR), Prefs.s(a, "deco_la", Deco.DEF_LA), "حبيبي يا قمر") + "\n"
                + Deco.apply(Prefs.s(a, "deco_ar", Deco.DEF_AR), Prefs.s(a, "deco_la", Deco.DEF_LA), "Hello World 123"));
        upd.run();
        p.section("الزخرفة")
                .toggle("deco_enabled", "تفعيل الزخرفة", "يظهر زر ✦ «الزخرفة» في الشريط لتشغيلها وإيقافها أثناء الكتابة", false)
                .toggle("deco_active", "الزخرفة أثناء الكتابة", "تتزخرف الكلمات وأنت تكتب. لا تُزخرف حقول كلمات المرور والبريد والروابط.", false)
                .choice("deco_ar", "الزخرفة العربية", null, Deco.AR_IDS, arLabels, Deco.DEF_AR)
                .choice("deco_la", "الزخرفة الإنجليزية", null, Deco.LA_IDS, laLabels, Deco.DEF_LA);
        p.section("مثال على الZخرفة".replace("Z", "ز")).view(preview).onChange(upd);
        p.owns("deco_enabled", "deco_active", "deco_ar", "deco_la");
    }

    // ================================================================= reply templates
    static void templates(Page p) {
        Activity a = p.act;
        p.note("القالب عبارة فيها متغيّرات بين قوسين مزدوجين مثل {{الاسم}}. اختره من «قوالب الرد» في الشريط، واملأ المتغيّرات، ثم «إدراج الرد».");
        p.section("القوالب الجاهزة");
        LinearLayout built = new LinearLayout(a);
        built.setOrientation(LinearLayout.VERTICAL);
        for (String[] b : Templates.BUILTIN) {
            built.addView(PageUi.row(a, b[0], b[1], null, null));
            built.addView(PageUi.divider(a));
        }
        p.view(built);
        p.section("قوالبك");
        LinearLayout mine = new LinearLayout(a);
        mine.setOrientation(LinearLayout.VERTICAL);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            mine.removeAllViews();
            int n = 0;
            for (TDb.Sc s : TDb.get(a).shortcuts()) {
                if (!s.template && !Templates.isTemplate(s.phrase)) continue;
                n++;
                mine.addView(PageUi.row(a, s.key, s.phrase, null, v -> new AlertDialog.Builder(a).setTitle(s.key).setItems(new String[]{"تعديل", "حذف"}, (d, w) -> {
                    if (w == 0) shortcutDialog(a, s, true, fill[0]);
                    else Pages.confirm(a, "حذف القالب «" + s.key + "»؟", null, "حذف", () -> { TDb.get(a).deleteShortcut(s.key); fill[0].run(); });
                }).show()));
                mine.addView(PageUi.divider(a));
            }
            if (n == 0) mine.addView(PageUi.row(a, "لا توجد قوالب بعد", "أضف قالباً، مثلاً: مرحباً {{الاسم}}، موعدك {{الوقت}}", null, null));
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
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            box.removeAllViews();
            List<String> pk = Profiles.packages(a);
            if (pk.isEmpty()) box.addView(PageUi.row(a, "لا توجد تطبيقات مخصّصة بعد", null, null, null));
            for (String pkg : pk) {
                box.addView(PageUi.row(a, Profiles.appName(a, pkg), Profiles.summary(a, pkg), null, v -> editProfile(a, pkg, fill[0])));
                box.addView(PageUi.divider(a));
            }
        };
        fill[0].run();
        p.view(box);
        p.section("الشرائط الجاهزة");
        for (int i = 1; i < Profiles.BAR_IDS.length; i++) {
            StringBuilder sb = new StringBuilder();
            for (String t : Profiles.BAR_TOOLS[i]) { if (sb.length() > 0) sb.append("، "); sb.append(Tools.label(t)); }
            p.note(Profiles.BAR_NAMES[i] + ": " + sb);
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
                        new AlertDialog.Builder(a).setTitle("أزرار الشريط").setSingleChoiceItems(Profiles.BAR_NAMES, sel, (d2, k) -> {
                            Profiles.put(a, pkg, "bar", k == 0 ? null : Profiles.BAR_IDS[k]); d2.dismiss(); done.run();
                        }).show();
                    } else if (w == 1) {
                        List<String> codes = new ArrayList<>(); List<String> names = new ArrayList<>();
                        codes.add(""); names.add("تلقائي");
                        for (String l : LangPanel.enabled(a)) { codes.add(l); names.add(LangPanel.name(l)); }
                        String cur = pr == null ? "" : pr.optString("lang", "");
                        new AlertDialog.Builder(a).setTitle("لغة الكتابة").setSingleChoiceItems(names.toArray(new String[0]), Math.max(0, codes.indexOf(cur)), (d2, k) -> {
                            Profiles.put(a, pkg, "lang", codes.get(k).isEmpty() ? null : codes.get(k)); d2.dismiss(); done.run();
                        }).show();
                    } else if (w == 2) {
                        int cur = pr == null ? -1 : pr.optInt("digits", -1);
                        new AlertDialog.Builder(a).setTitle("صف الأرقام").setSingleChoiceItems(Profiles.DIGIT_NAMES, cur + 1, (d2, k) -> {
                            Profiles.put(a, pkg, "digits", k == 0 ? null : (Object) (k - 1)); d2.dismiss(); done.run();
                        }).show();
                    } else { Profiles.remove(a, pkg); done.run(); }
                }).show();
    }

    // ================================================================= quick row
    static void quickRow(Page p) {
        Activity a = p.act;
        p.section("سطر الإجراءات السريعة")
                .toggle("quick_row", "سطر الإجراءات السريعة", "سطر يتمرّر أفقياً فوق الشريط فيه أزرار النسخ واللصق والتحديد وأي أداة تختارها", false);
        p.section("أزرار سطر الإجراءات");
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            box.removeAllViews();
            List<String> items = new ArrayList<>(java.util.Arrays.asList(QuickRow.items(a)));
            for (int i = 0; i < items.size(); i++) {
                final int k = i;
                LinearLayout btns = new LinearLayout(a);
                btns.addView(small(a, "▲", k > 0, () -> { java.util.Collections.swap(items, k, k - 1); QuickRow.save(a, items); fill[0].run(); }));
                btns.addView(small(a, "▼", k < items.size() - 1, () -> { java.util.Collections.swap(items, k, k + 1); QuickRow.save(a, items); fill[0].run(); }));
                btns.addView(small(a, "✕", true, () -> { items.remove(k); QuickRow.save(a, items); fill[0].run(); }));
                box.addView(PageUi.row(a, Tools.label(items.get(i)), items.get(i).startsWith("t:") ? "أداة" : null, btns, null));
                box.addView(PageUi.divider(a));
            }
            box.addView(PageUi.row(a, "＋ إضافة زر", null, null, v -> {
                List<String> avail = new ArrayList<>();
                for (String s : QuickRow.available()) if (!items.contains(s)) avail.add(s);
                String[] labels = new String[avail.size()];
                for (int i = 0; i < labels.length; i++) labels[i] = Tools.label(avail.get(i));
                new AlertDialog.Builder(a).setTitle("إضافة زر").setItems(labels, (d, w) -> { items.add(avail.get(w)); QuickRow.save(a, items); fill[0].run(); }).show();
            }));
        };
        fill[0].run();
        p.view(box);
        p.button("استعادة الافتراضي", () -> { Prefs.put(a, "quick_row_items", null); fill[0].run(); });
        p.owns("quick_row", "quick_row_items");
    }

    private static View small(Context c, String s, boolean enabled, Runnable r) {
        TextView v = PageUi.text(c, s, 15, enabled ? PageUi.accent(c) : Ui.alpha(PageUi.fg2(c), 0.4f), false);
        v.setGravity(Gravity.CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.px(c, 40), Ui.px(c, 40)));
        if (enabled) v.setOnClickListener(x -> r.run());
        return v;
    }
}
