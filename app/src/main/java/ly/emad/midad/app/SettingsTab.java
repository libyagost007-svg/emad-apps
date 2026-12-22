package ly.emad.midad.app;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

import ly.emad.midad.core.Prefs;

/** Settings tab: search over every option, a test field, app language / look, «ما الجديد», AI Keyboard, then the 7 groups. */
final class SettingsTab extends MainActivity.Tab {
    static final String[] APP_LANG_CODES = {"ar", "en", "fr", "es", "de", "tr", "ur", "fa", "id", "ms", "pt", "sv"};
    static final String[] APP_LANG_NAMES = {"العربية", "English", "Français", "Español", "Deutsch", "Türkçe", "اردو", "فارسی", "Bahasa Indonesia",
            "Bahasa Melayu", "Português", "Svenska"};

    final EditText search;
    final LinearLayout results, tree;
    Page rootPage;

    SettingsTab(MainActivity a) {
        super(a, "مِداد");
        // search pill
        LinearLayout pill = Ui.hbox(a);
        pill.setBackground(Ui.round(Ui.dark ? 0x14FFFFFF : 0xFFFFFFFF, Ui.dp(a, 30)));
        pill.setElevation(Ui.dark ? 0 : Ui.dpf(a, 2));
        pill.setPaddingRelative(Ui.dp(a, 16), 0, Ui.dp(a, 8), 0);
        Ui.Icon si = new Ui.Icon(a, "search", 20, Ui.MUTED, false);
        pill.addView(si, Ui.lp(Ui.dp(a, 22), Ui.dp(a, 22)));
        search = new EditText(a);
        search.setHint("ابحث في الإعدادات…");
        search.setContentDescription("ابحث في الإعدادات");
        search.setHintTextColor(Ui.MUTED);
        search.setTextColor(Ui.TEXT);
        android.graphics.drawable.GradientDrawable cur = new android.graphics.drawable.GradientDrawable();
        cur.setColor(Ui.ACCENT);
        cur.setSize(Ui.dp(a, 2), Ui.dp(a, 20));
        search.setTextCursorDrawable(cur);
        search.setTypeface(Ui.font(a, 400));
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        search.setPaddingRelative(Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 4), Ui.dp(a, 12));
        pill.addView(search, Ui.lp(0, Ui.WRAP, 1));
        View clear = Nav.roundIcon(a, "close", "مسح البحث", false, () -> search.setText(""));
        clear.setBackground(null);
        clear.setVisibility(View.GONE);
        pill.addView(clear, Ui.lp(Ui.dp(a, 36), Ui.dp(a, 36)));
        LinearLayout.LayoutParams pl = Ui.lp(Ui.MATCH, Ui.WRAP);
        pl.setMargins(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 8));
        body.addView(pill, pl);

        // test field (tests tap it to open the keyboard)
        LinearLayout tf = Ui.vbox(a);
        Ui.card(tf, null);
        EditText test = Sheets.field(a, "اكتب هنا لتجرّب الكيبورد", null, false);
        test.setContentDescription("خانة التجربة");
        test.setBackground(null);
        test.setSingleLine(false);
        test.setMaxLines(4);
        test.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 14));
        tf.addView(test, Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout.LayoutParams tl = Ui.lp(Ui.MATCH, Ui.WRAP);
        tl.setMargins(Ui.dp(a, 16), Ui.dp(a, 2), Ui.dp(a, 16), Ui.dp(a, 4));
        body.addView(tf, tl);

        results = Ui.vbox(a);
        results.setVisibility(View.GONE);
        body.addView(results, Ui.lp(Ui.MATCH, Ui.WRAP));
        tree = Ui.vbox(a);
        body.addView(tree, Ui.lp(Ui.MATCH, Ui.WRAP));
        buildTree();

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable s) {
                String q = s.toString();
                clear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                showResults(q);
            }
        });
        search.setOnEditorActionListener((v, id, ev) -> {
            ((InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0);
            return true;
        });
        search.setOnFocusChangeListener((v, f) -> { if (f) post(() -> SettingsIndex.entries(a)); });
    }

    void buildTree() {
        tree.removeAllViews();
        Page p = new Page(a, "settings_root");
        rootPage = p;
        p.nav("لغة التطبيق", null, "globe", this::appLanguage).value(() -> appLangName());
        p.chipsCustom("مظهر التطبيق", null, new String[]{"ليلي", "نهاري", "تلقائي"}, () -> Prefs.i(a, "app_look", 0), i -> {
            Prefs.put(a, "app_look", i);
            postDelayed(a::recreate, 280);
        });
        p.nav("جدولة الثيم التلقائي", "ليلي ونهاري حسب الوقت", "clock", () -> Pages.open(a, "theme_schedule"))
                .when(() -> Prefs.i(a, "app_look", 0) == 2);
        p.space(2);
        p.nav("ما الجديد", "سجل التغييرات", "star", () -> Pages.open(a, "whats_new"));
        p.space(2);
        p.nav("AI Keyboard", "صحّح وأعد الصياغة وترجم بمفتاح ذكاء اصطناعي مجاني منك", "ai", () -> Pages.open(a, "ai"));
        for (Object[] g : AppPages.GROUPS) {
            p.section((String) g[0]);
            for (String[] r : (String[][]) g[1]) {
                if (r[0].equals("requests")) {
                    p.nav(r[1], r[2], r[3], () -> a.selectTab(2))
                            .sub(() -> Prefs.b(a, "requests_updated", false) ? "يوجد تحديث جديد على طلبك" : r[2]);
                } else {
                    p.nav(r[1], r[2], r[3], () -> Pages.open(a, r[0]));
                }
            }
        }
        p.footer("مِداد " + Backup.appVersion(a));
        tree.addView(p.content, Ui.lp(Ui.MATCH, Ui.WRAP));
    }

    String appLangName() {
        String code = Prefs.s(a, "app_lang", null);
        if (code == null) code = Locale.getDefault().getLanguage();
        for (int i = 0; i < APP_LANG_CODES.length; i++) if (APP_LANG_CODES[i].equals(code)) return APP_LANG_NAMES[i];
        return APP_LANG_NAMES[0];
    }

    void appLanguage() {
        String code = Prefs.s(a, "app_lang", "ar");
        int sel = 0;
        for (int i = 0; i < APP_LANG_CODES.length; i++) if (APP_LANG_CODES[i].equals(code)) sel = i;
        Sheets.pick(a, "لغة التطبيق", APP_LANG_NAMES, sel, i -> {
            Prefs.put(a, "app_lang", APP_LANG_CODES[i]);
            if (i != 0) Sheets.toast(a, "واجهة مِداد بالعربية حالياً، وحُفظ اختيارك.");
            rootPage.refresh();
        });
    }

    void showResults(String q) {
        if (q.trim().isEmpty()) {
            results.setVisibility(View.GONE);
            tree.setVisibility(View.VISIBLE);
            return;
        }
        tree.setVisibility(View.GONE);
        results.setVisibility(View.VISIBLE);
        results.removeAllViews();
        List<String[]> res = SettingsIndex.search(a, q);
        if (res.isEmpty()) {
            TextView t = Ui.note(a, "لا توجد نتائج. جرّب كلمة أخرى.");
            t.setGravity(Gravity.CENTER);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            t.setPadding(Ui.dp(a, 22), Ui.dp(a, 30), Ui.dp(a, 22), Ui.dp(a, 30));
            results.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
            return;
        }
        Page p = new Page(a, "settings_search");
        for (String[] e : res) {
            String id = e[2];
            p.nav(e[0], e[1], Pages.icon(id), () -> openResult(id));
        }
        results.addView(p.content, Ui.lp(Ui.MATCH, Ui.WRAP));
    }

    void openResult(String id) {
        ((InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
        switch (id) {
            case "app_language": appLanguage(); break;
            case "app_look": search.setText(""); scrollTop(); break;
            case "requests": a.selectTab(2); break;
            default: Pages.open(a, id);
        }
    }
}
