package ly.emad.midad.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.View;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import ly.emad.midad.core.Prefs;

/** Pages: تطبيقات البنوك، القاموس الشخصي، النسخ الاحتياطي، مزامنة الأجهزة. Owner: app. */
final class DataPages {
    private DataPages() { }

    // =====================================================================================
    // تطبيقات البنوك — other_kb_apps (string set of packages), other_kb (IME id)
    // =====================================================================================
    static Set<String> bankApps(Context c) {
        Set<String> s = Prefs.get(c).getStringSet("other_kb_apps", null);
        return s == null ? new LinkedHashSet<>() : new LinkedHashSet<>(s);
    }

    static List<InputMethodInfo> otherImes(Context c) {
        List<InputMethodInfo> out = new ArrayList<>();
        InputMethodManager im = c.getSystemService(InputMethodManager.class);
        if (im == null) return out;
        for (InputMethodInfo i : im.getEnabledInputMethodList()) if (!i.getPackageName().equals(c.getPackageName())) out.add(i);
        return out;
    }

    static String appLabel(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) { return null; }
    }

    /** Chosen apps that are installed: {package, label}, sorted by label. */
    static List<String[]> chosenApps(Context c) {
        List<String[]> l = new ArrayList<>();
        for (String pkg : bankApps(c)) { String n = appLabel(c, pkg); if (n != null) l.add(new String[]{pkg, n}); }
        l.sort((x, y) -> x[1].compareToIgnoreCase(y[1]));
        return l;
    }

    static void bankApps(Page p) {
        Activity a = p.act;
        p.owns("other_kb_apps", "other_kb");
        p.cardNote("بعض البنوك (مثل الراجحي) ترفض أي كيبورد غير كيبورد الهاتف. اختر هذه التطبيقات فيتحوّل الهاتف لكيبورده عند فتحها.");
        p.nav("التطبيقات", null, "bank", () -> appPicker(p)).sub(() -> {
            List<String> n = new ArrayList<>();
            for (String[] x : chosenApps(a)) n.add(x[1]);
            return n.isEmpty() ? "لم تختر أي تطبيق" : String.join("، ", n);
        });
        List<InputMethodInfo> others = otherImes(a);
        if (others.isEmpty()) {
            p.nav("فعّل كيبورد الهاتف", "لا توجد لوحة مفاتيح أخرى مفعّلة. فعّل كيبورد Google أو سامسونج من قائمة لوحات المفاتيح", "external_keyboard",
                    () -> { try { a.startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)); } catch (Exception ignored) { } });
        } else {
            String[] labels = new String[others.size() + 1];
            labels[0] = "كيبورد الهاتف";
            for (int i = 0; i < others.size(); i++) labels[i + 1] = String.valueOf(others.get(i).loadLabel(a.getPackageManager()));
            p.choiceCustom("الكيبورد فيها", null, labels, () -> {
                String cur = Prefs.s(a, "other_kb", "");
                for (int i = 0; i < others.size(); i++) if (others.get(i).getId().equals(cur)) return i + 1;
                return 0;
            }, i -> Prefs.put(a, "other_kb", i == 0 ? "" : others.get(i - 1).getId()));
            if (SafeOpen.supported(a)) {
                for (String[] x : chosenApps(a)) {
                    p.nav("أيقونة فتح آمن لـ" + x[1], "إن كان التطبيق ما زال يرفض الكيبورد: افتحه من هذه الأيقونة على الشاشة الرئيسية، فيتحوّل الهاتف لكيبورده قبل أن يفتح",
                            "home", () -> SafeOpen.pin(a, x[0], x[1]));
                }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                p.nav("اسمح بالإشعارات", "ليظهر إشعار الرجوع إلى مِداد", "bell", () -> {
                    if (a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                        a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 32);
                    p.content.postDelayed(p::changed, 1500);
                }).when(() -> !bankApps(a).isEmpty() && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED);
            }
            p.cardNote("بعد الخروج من التطبيق يظهر إشعار «الرجوع إلى مِداد»: اضغطه واختر مِداد، أو استخدم زر تبديل لوحة المفاتيح أو زر الكرة.");
        }
        // the safe-open rows follow the chosen apps
        String[] sig = {String.valueOf(bankApps(a))};
        p.onChange(() -> {
            String now = String.valueOf(bankApps(a));
            if (!now.equals(sig[0])) { sig[0] = now; p.rebuild(); }
        });
    }

    static String[] imeLabels(Activity a) {
        List<InputMethodInfo> l = otherImes(a);
        String[] s = new String[l.size()];
        for (int i = 0; i < s.length; i++) s[i] = String.valueOf(l.get(i).loadLabel(a.getPackageManager()));
        return s;
    }

    static void fillChosen(Page p, LinearLayout box) {
        Activity a = p.act;
        box.removeAllViews();
        PackageManager pm = a.getPackageManager();
        int i = 0;
        for (String pkg : bankApps(a)) {
            if (i++ > 0) box.addView(Ui.divider(a));
            LinearLayout r = Ui.hbox(a);
            r.setPaddingRelative(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
            ImageView ic = new ImageView(a);
            String label = pkg;
            try {
                ic.setImageDrawable(pm.getApplicationIcon(pkg));
                label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
            } catch (Exception ignored) { }
            LinearLayout.LayoutParams il = Ui.lp(Ui.dp(a, 36), Ui.dp(a, 36));
            il.setMarginEnd(Ui.dp(a, 12));
            r.addView(ic, il);
            r.addView(Ui.text(a, label, 15, 500, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
            View del = Nav.roundIcon(a, "close", "إزالة " + label, false, () -> {
                Set<String> s = bankApps(a);
                s.remove(pkg);
                Prefs.get(a).edit().putStringSet("other_kb_apps", s).apply();
                p.changed();
            });
            r.addView(del, Ui.lp(Ui.dp(a, 36), Ui.dp(a, 36)));
            box.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
    }

    static void appPicker(Page p) {
        Activity a = p.act;
        Sheets.Sheet s = new Sheets.Sheet(a, "تطبيقات بكيبورد الهاتف");
        Set<String> sel = bankApps(a);
        LinearLayout list = Ui.vbox(a);
        List<Object[]> apps = new ArrayList<>();
        String[] query = {""};
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            String q = query[0].trim().toLowerCase();
            for (Object[] app : apps) {
                String label = (String) app[0], pkg = (String) app[1];
                if (!q.isEmpty() && !label.toLowerCase().contains(q) && !pkg.contains(q)) continue;
                LinearLayout r = Ui.hbox(a);
                r.setPaddingRelative(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
                r.setMinimumHeight(Ui.dp(a, 54));
                ImageView ic = new ImageView(a);
                ic.setImageDrawable((Drawable) app[2]);
                LinearLayout.LayoutParams il = Ui.lp(Ui.dp(a, 34), Ui.dp(a, 34));
                il.setMarginEnd(Ui.dp(a, 12));
                r.addView(ic, il);
                r.addView(Ui.text(a, label, 15, 400, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
                InputPages.CheckBoxView cb = new InputPages.CheckBoxView(a, sel.contains(pkg));
                cb.setContentDescription(label);
                r.addView(cb, Ui.lp(Ui.dp(a, 40), Ui.dp(a, 36)));
                View.OnClickListener t = v -> {
                    if (sel.contains(pkg)) sel.remove(pkg); else sel.add(pkg);
                    cb.set(sel.contains(pkg));
                };
                r.setOnClickListener(t);
                cb.setOnClickListener(t);
                Ui.pressable(r, 1f);
                list.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
            }
        };
        EditText search = p.searchField("ابحث عن تطبيق", t -> { query[0] = t; fill[0].run(); });
        LinearLayout.LayoutParams sl = Ui.lp(Ui.MATCH, Ui.WRAP);
        sl.setMargins(Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 16), Ui.dp(a, 6));
        s.body.addView(search, sl);
        TextView loading = Ui.note(a, "جارٍ التحميل…");
        s.body.addView(loading);
        s.body.addView(list);
        s.primaryButton("تم", v -> s.dismiss());
        s.onDismiss(() -> {
            Prefs.get(a).edit().putStringSet("other_kb_apps", sel).apply();
            p.changed();
        });
        s.show();
        new Thread(() -> {
            PackageManager pm = a.getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
            Set<String> seen = new HashSet<>();
            List<Object[]> out = new ArrayList<>();
            for (ResolveInfo ri : ris) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(a.getPackageName()) || !seen.add(pkg)) continue;
                out.add(new Object[]{String.valueOf(ri.loadLabel(pm)), pkg, ri.loadIcon(pm)});
            }
            out.sort((x, y) -> {
                boolean sx = sel.contains(x[1]), sy = sel.contains(y[1]);
                if (sx != sy) return sx ? -1 : 1;
                return ((String) x[0]).compareToIgnoreCase((String) y[0]);
            });
            a.runOnUiThread(() -> {
                apps.addAll(out);
                loading.setVisibility(View.GONE);
                fill[0].run();
            });
        }).start();
    }

    // =====================================================================================
    // القاموس الشخصي — my_dict_words: words the user added ("\n"-joined); learned words live in the keyboard store
    // =====================================================================================
    static List<String> myWords(Context c) {
        List<String> l = new ArrayList<>();
        for (String w : Prefs.s(c, "my_dict_words", "").split("\n")) if (!w.trim().isEmpty() && !l.contains(w.trim())) l.add(w.trim());
        return l;
    }

    static void saveMyWords(Context c, List<String> l) { Prefs.put(c, "my_dict_words", String.join("\n", l)); }

    static final int MAX_WORDS = 10000;

    static String addedMsg(Context c, int n) {
        return myWords(c).size() >= MAX_WORDS ? "أضيفت " + num(n) + " كلمة. وصلت إلى الحد الأقصى " + num(MAX_WORDS) + " كلمة مستوردة."
                : "أضيفت " + num(n) + " كلمة جديدة";
    }

    static int addWords(Context c, List<String> words) {
        List<String> l = myWords(c);
        int n = 0;
        for (String w : words) {
            if (l.size() >= MAX_WORDS) break;
            w = w.trim();
            if (w.isEmpty() || w.length() > 48 || l.contains(w)) continue;
            l.add(w);
            Words.add(c, w);
            n++;
        }
        saveMyWords(c, l);
        return n;
    }

    static String num(int n) { return String.format(Locale.ROOT, "%,d", n); }

    static void dictionary(Page p) {
        Activity a = p.act;
        // what the keyboard learned (never listed, for privacy)
        p.cardNote("").sub(() -> {
            int n = Words.learnedCount(a);
            return n == 0 ? "لم يتعلّم الكيبورد أي كلمة بعد." : "الكيبورد تعلّم " + num(n) + " كلمة من كتابتك. لا تُعرض هنا حفاظاً على خصوصيتك.";
        });
        p.nav("حذف الكلمات المتعلّمة", "كلماتك المضافة تبقى", "trash", () -> Pages.confirmDanger(a, "حذف الكلمات المتعلّمة؟", "كلماتك المضافة تبقى.", "حذف", () -> {
            Words.clearLearned(a);
            for (String w : myWords(a)) Words.add(a, w);
            Sheets.toast(a, "حُذفت الكلمات المتعلّمة");
            p.changed();
        })).when(() -> Words.learnedCount(a) > 0);

        p.section("كلماتك");
        LinearLayout box = Ui.vbox(a);
        box.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 6));
        LinearLayout addRow = Ui.hbox(a);
        EditText add = Sheets.field(a, "كلمة جديدة…", null, false);
        addRow.addView(add, Ui.lp(0, Ui.WRAP, 1));
        TextView addBtn = Ui.primary(a, "إضافة", null);
        addBtn.setPadding(Ui.dp(a, 18), Ui.dp(a, 10), Ui.dp(a, 18), Ui.dp(a, 10));
        LinearLayout.LayoutParams al = Ui.lp(Ui.WRAP, Ui.WRAP);
        al.setMarginStart(Ui.dp(a, 8));
        addRow.addView(addBtn, al);
        box.addView(addRow);
        String[] query = {""};
        EditText search = p.searchField("ابحث في كلماتك…", null);
        LinearLayout.LayoutParams sl = Ui.lp(Ui.MATCH, Ui.WRAP);
        sl.topMargin = Ui.dp(a, 8);
        box.addView(search, sl);
        TextView count = Ui.text(a, "", 12, 400, Ui.MUTED);
        count.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 4));
        LinearLayout list = Ui.vbox(a);
        box.addView(list);
        box.addView(count);
        final int max = 50;
        Runnable fill = () -> {
            list.removeAllViews();
            List<String> all = myWords(a);
            search.setVisibility(all.size() > max ? View.VISIBLE : View.GONE);
            List<String> shown = new ArrayList<>();
            String q = all.size() > max ? query[0].trim() : "";
            for (String w : all) if (q.isEmpty() || w.contains(q)) shown.add(w);
            if (all.isEmpty()) count.setText("الكلمات التي تضيفها هنا تظهر في الاقتراحات ولا يغيّرها التصحيح التلقائي.");
            else if (shown.size() > max) count.setText("تظهر أول " + num(max) + " كلمة من " + num(shown.size()) + ". ابحث لتجد كلمة منها.");
            else count.setText("");
            count.setVisibility(count.getText().length() == 0 ? View.GONE : View.VISIBLE);
            for (int i = 0; i < Math.min(max, shown.size()); i++) {
                String w = shown.get(i);
                LinearLayout r = Ui.hbox(a);
                r.setPaddingRelative(Ui.dp(a, 6), Ui.dp(a, 4), 0, Ui.dp(a, 4));
                r.setMinimumHeight(Ui.dp(a, 44));
                r.addView(Ui.text(a, w, 15, 400, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
                View del = Nav.roundIcon(a, "trash", "حذف " + w, false, () -> {
                    List<String> l = myWords(a);
                    l.remove(w);
                    saveMyWords(a, l);
                    Words.remove(a, w);
                    p.changed();
                });
                r.addView(del, Ui.lp(Ui.dp(a, 36), Ui.dp(a, 36)));
                list.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
            }
        };
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(android.text.Editable s) { query[0] = s.toString(); fill.run(); }
        });
        addBtn.setOnClickListener(v -> {
            String w = add.getText().toString().trim();
            if (w.isEmpty()) return;
            int n = addWords(a, Arrays.asList(w.split("[\\s,،]+")));
            add.setText("");
            Sheets.toast(a, n == 0 ? "الكلمة موجودة" : "أضيفت " + num(n) + " كلمة جديدة");
            p.changed();
        });
        fill.run();
        p.view(box);
        p.onChange(fill);
        p.nav("إضافة كلمات كثيرة", "الصق قائمة كلمات أو اختر ملفاً نصياً", "plus", () -> bulkAdd(p));
        p.danger("مسح القاموس الشخصي", () -> Pages.confirmDanger(a, "مسح القاموس الشخصي؟", "تُحذف كل الكلمات التي أضفتها. لا يمكن التراجع.", "مسح", () -> {
            for (String w : myWords(a)) Words.remove(a, w);
            saveMyWords(a, new ArrayList<>());
            Sheets.toast(a, "مُسح القاموس الشخصي");
            p.changed();
        })).when(() -> !myWords(a).isEmpty());
    }

    static void bulkAdd(Page p) {
        Activity a = p.act;
        Sheets.Sheet s = new Sheets.Sheet(a, "إضافة كلمات كثيرة");
        s.body.addView(Ui.note(a, "اكتب أو الصق الكلمات، كل كلمة في سطر أو بينها مسافة أو فاصلة."));
        EditText e = Sheets.field(a, "الكلمات…", null, true);
        LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
        l.setMargins(Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 16), Ui.dp(a, 4));
        s.body.addView(e, l);
        s.primaryButton("إضافة", v -> {
            int n = addWords(a, Arrays.asList(e.getText().toString().split("[\\s,،]+")));
            s.dismiss();
            Sheets.toast(a, addedMsg(a, n));
            p.changed();
        });
        TextView file = Ui.textButton(a, "من ملف", Ui.ACCENT, v -> {
            BaseActivity b = BaseActivity.of(a);
            if (b == null) return;
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/*");
            b.launch(i, data -> {
                Uri u = data.getData();
                if (u == null) return;
                List<String> words = new ArrayList<>();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(a.getContentResolver().openInputStream(u), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null && words.size() < 50000) words.addAll(Arrays.asList(line.split("[\\s,،\\t]+")));
                } catch (Exception ex) {
                    Sheets.toast(a, "تعذّر قراءة الملف");
                    return;
                }
                int n = addWords(a, words);
                s.dismiss();
                Sheets.toast(a, addedMsg(a, n));
                p.changed();
            });
        });
        s.footer.addView(file, Ui.lp(Ui.MATCH, Ui.WRAP));
        s.show();
    }

    // =====================================================================================
    // النسخ الاحتياطي
    // =====================================================================================
    static String stamp() { return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()); }

    static void restartApp(Activity a) {
        Intent i = new Intent(a, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        a.startActivity(i);
        a.getWindow().getDecorView().postDelayed(() -> Runtime.getRuntime().exit(0), 350);
    }

    static String restoredMsg(Backup.Result r) {
        String when = r.created > 0 ? new SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.US).format(new Date(r.created)) : (r.version.isEmpty() ? "سابقة" : r.version);
        String s = r.themes > 0 ? "تمت الاستعادة من نسخة " + when + "، ومعها " + r.themes + " من ثيماتك." : "تمت الاستعادة من نسخة " + when + ".";
        if (r.other) s += "\nنُقل " + r.prefs + " إعداد من كيبوردك السابق" + (r.skipped > 0 ? "، وبقي " + r.skipped + " عنصراً لا يوجد مثله هنا." : ".");
        return s;
    }

    static void backup(Page p) {
        Activity a = p.act;
        p.owns("backup_emoji_fonts", "backup_clipboard");
        p.section("أخذ نسخة احتياطية");
        p.cardNote("تشمل النسخة: الثيم وشكل الأزرار وكل التصميم، صورة الخلفية والخطوط المستوردة، الاختصارات، القاموس الشخصي، اللغات والأصوات وكل الإعدادات.");
        p.toggle("backup_emoji_fonts", "خطوط الإيموجي المضافة من ملفات", "قد تكبّر حجم النسخة", false);
        p.toggle("backup_clipboard", "سجل الحافظة", "يحتوي ما نسخته من نصوص، فاحفظ الملف في مكان آمن", false);
        LinearLayout bw = Ui.vbox(a);
        bw.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 14));
        TextView[] btn = new TextView[1];
        btn[0] = Ui.primary(a, "حفظ نسخة احتياطية", v -> {
            BaseActivity b = BaseActivity.of(a);
            if (b == null) return;
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                    .putExtra(Intent.EXTRA_TITLE, "midad-backup-" + stamp() + ".zip");
            b.launch(i, data -> {
                Uri u = data.getData();
                if (u == null) return;
                btn[0].setText("جارٍ العمل…");
                btn[0].setEnabled(false);
                boolean clip = Prefs.b(a, "backup_clipboard", false), fonts = Prefs.b(a, "backup_emoji_fonts", false);
                new Thread(() -> {
                    Backup.Result r = Backup.write(a, u, Backup.TYPE_BACKUP, clip, fonts, null);
                    a.runOnUiThread(() -> {
                        btn[0].setText("حفظ نسخة احتياطية");
                        btn[0].setEnabled(true);
                        if (r.error != null) Sheets.confirm(a, "backup", "تعذّر حفظ النسخة", r.error, null, false, null);
                        else Sheets.toast(a, "تم حفظ النسخة الاحتياطية (" + r.prefs + " إعداد و" + r.files + " ملف).");
                    });
                }).start();
            });
        });
        btn[0].setContentDescription("حفظ نسخة احتياطية");
        bw.addView(btn[0], Ui.lp(Ui.MATCH, Ui.WRAP));
        p.view(bw);

        p.section("استعادة");
        p.cardNote("اختر ملف نسخة احتياطية من هذا الهاتف أو من Google Drive. ستُستبدل الإعدادات الحالية. ويقبل أيضاً ملف النسخة الاحتياطية (zip) من كيبوردك السابق لتنقل منه إعداداتك وكلماتك واختصاراتك وثيماتك.");
        p.textAction("استعادة من ملف", 0, () -> {
            BaseActivity b = BaseActivity.of(a);
            if (b == null) return;
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/octet-stream", "*/*"});
            b.launch(i, data -> {
                Uri u = data.getData();
                if (u == null) return;
                Sheets.confirm(a, "backup", "استعادة النسخة الاحتياطية؟", "ستُستبدل كل الإعدادات الحالية والقاموس الشخصي وثيماتك بما في النسخة.", "استعادة", false, () -> {
                    Sheets.toast(a, "جارٍ العمل…");
                    new Thread(() -> {
                        Backup.Result r = Backup.restore(a, u);
                        a.runOnUiThread(() -> {
                            if (r.error != null) { Sheets.confirm(a, "info", "تعذّرت الاستعادة", r.error, null, false, null); return; }
                            Sheets.confirm(a, "check", "تمت الاستعادة", restoredMsg(r) + " يُعاد فتح التطبيق الآن.", "حسناً", false, () -> restartApp(a));
                        });
                    }).start();
                });
            });
        });

        p.section("إعادة التعيين");
        p.cardNote("ترجع كل الإعدادات والثيم كما كانت أول مرة. تبقى ثيماتك وتصاميمك والقاموس والملصقات والاختصارات وكلمات المرور. ولكل صفحة إعدادات زر ⋮ في زاويتها يرجعها وحدها.");
        p.textAction("إرجاع كل الإعدادات للافتراضي", Ui.DANGER, () -> Pages.confirmDanger(a, "إرجاع كل الإعدادات للافتراضي؟",
                "لا يمكن التراجع عنه. خذ نسخة احتياطية أولاً إذا أردت الرجوع لإعداداتك.", "إرجاع", () -> {
                    Backup.resetAll(a);
                    Sheets.toast(a, "رجعت الإعدادات للافتراضي");
                    restartApp(a);
                }));
        p.note("النسخة تُحفظ فقط في المكان الذي تختاره، ولا تُرسل إلى أي جهة. أنماط الإيموجي المحمّلة لا تُنسخ، فحمّلها من جديد بعد الاستعادة وسيعود النمط المختار تلقائياً.");
    }

    // =====================================================================================
    // مزامنة الأجهزة — through a file the user keeps (e.g. on Google Drive) via SAF, no server
    // =====================================================================================
    static final String[][] SYNC_PARTS = {
            {"sync_dict", "dict", "القاموس الشخصي", "الكلمات التي تعلّمها الكيبورد منك"},
            {"sync_look", "look", "الشكل والثيمات", "الثيم والألوان والخلفية والخطوط وشكل الأزرار وحجمها"},
            {"sync_layout", "layout", "ترتيب الأزرار واللغات", "تصاميم الأزرار، لغات الكتابة، الصف السفلي وشريط الأدوات"},
            {"sync_shortcuts", "shortcuts", "الاختصارات", "العبارات التي تكتبها بكلمة قصيرة"},
            {"sync_stickers", "stickers", "ملصقاتي", "الملصقات وصور GIF التي صنعتها"},
            {"sync_recent_emoji", "emoji", "الإيموجي المستخدمة مؤخراً", "آخر الإيموجي التي استعملتها وأكثرها استعمالاً"},
            {"sync_rest", "rest", "باقي الإعدادات", "الكتابة الذكية والاهتزاز والصوت والإيماءات والحافظة"}};

    static Set<String> syncParts(Context c) {
        Set<String> s = new HashSet<>();
        for (String[] x : SYNC_PARTS) if (Prefs.b(c, x[0], true)) s.add(x[1]);
        return s;
    }

    static void sync(Page p) {
        Activity a = p.act;
        p.owns("sync_dict", "sync_look", "sync_layout", "sync_shortcuts", "sync_stickers", "sync_recent_emoji", "sync_rest");
        p.note("اجعل الكيبورد نفسه على كل أجهزتك: الكلمات التي تعلّمها منك، وشكله وثيمه، وترتيب أزراره، واختصاراتك وإعداداتك. صدّر ملف المزامنة واحفظه في Google Drive أو أي مكان تختاره، ثم استورده على جهازك الآخر. لا يمر الملف على أي خادم لنا.");

        p.section("الحالة");
        p.info("آخر مزامنة", null).sub(() -> {
            long t = Prefs.get(a).getLong("sync_last", 0);
            if (t == 0) return "لم تتم بعد";
            return DateFormat.getMediumDateFormat(a).format(new Date(t)) + " " + DateFormat.getTimeFormat(a).format(new Date(t))
                    + " · " + ("import".equals(Prefs.s(a, "sync_last_kind", "")) ? "استيراد" : "تصدير");
        });
        p.button("تصدير ملف المزامنة", () -> {
            BaseActivity b = BaseActivity.of(a);
            if (b == null) return;
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                    .putExtra(Intent.EXTRA_TITLE, "midad-sync.midad");
            b.launch(i, data -> {
                Uri u = data.getData();
                if (u == null) return;
                Sheets.toast(a, "جارٍ المزامنة…");
                Set<String> parts = syncParts(a);
                new Thread(() -> {
                    Backup.Result r = Backup.write(a, u, Backup.TYPE_SYNC, false, false, parts);
                    a.runOnUiThread(() -> {
                        if (r.error != null) { Sheets.confirm(a, "sync", "تعذّرت المزامنة", r.error, null, false, null); return; }
                        Prefs.put(a, "sync_last", System.currentTimeMillis());
                        Prefs.put(a, "sync_last_kind", "export");
                        Sheets.toast(a, "حُفظ ملف المزامنة");
                        p.changed();
                    });
                }).start();
            });
        });
        p.nav("استيراد ملف المزامنة", "من Google Drive أو من هذا الهاتف", "download", () -> {
            BaseActivity b = BaseActivity.of(a);
            if (b == null) return;
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            b.launch(i, data -> {
                Uri u = data.getData();
                if (u == null) return;
                Sheets.toast(a, "جارٍ المزامنة…");
                Set<String> parts = syncParts(a);
                new Thread(() -> {
                    Backup.Result r = Backup.importSync(a, u, parts);
                    a.runOnUiThread(() -> {
                        if (r.error != null) { Sheets.confirm(a, "sync", "تعذّرت المزامنة", r.error, null, false, null); return; }
                        Prefs.put(a, "sync_last", System.currentTimeMillis());
                        Prefs.put(a, "sync_last_kind", "import");
                        Sheets.confirm(a, "check", "تمت المزامنة", "دُمجت البيانات المختارة مع هذا الجهاز. يُعاد فتح التطبيق الآن.", "حسناً", false, () -> restartApp(a));
                    });
                }).start();
            });
        });
        p.note("الملفات الأكبر من 40 ميغابايت تبقى على الجهاز.");

        p.section("ما يُزامَن");
        for (String[] x : SYNC_PARTS) p.toggle(x[0], x[2], x[3], true);
        p.cardNote("عند الاستيراد تُدمج الكلمات والاختصارات مع الموجودة، وتأخذ الإعدادات قيم الملف. كلمات المرور وسجل الحافظة لا تدخل في ملف المزامنة أبداً.");
    }
}
