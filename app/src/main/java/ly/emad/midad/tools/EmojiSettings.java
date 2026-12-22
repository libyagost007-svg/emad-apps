package ly.emad.midad.tools;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import ly.emad.midad.app.Page;
import ly.emad.midad.app.Pages;
import ly.emad.midad.app.Sheets;
import ly.emad.midad.core.Prefs;

/** The emoji settings (page «الإيموجي»): emoji panel options, the emoji row, the user's own emoji page and its designer
 *  page «تصميم صفحة الإيموجي». The theme area places these sections on its page; data comes from EmojiData. Owner: look. */
public final class EmojiSettings {
    private EmojiSettings() { }

    static final int ROW_MAX = 10, PAGE_MAX = 120;
    private static final String[] PICK_CATS = {"smileys", "hearts", "people", "nature", "food", "activities", "travel", "objects", "symbols", "flags"};
    private static final String[] PICK_ICONS = {"cat_smileys", "cat_hearts", "cat_people", "cat_nature", "cat_food", "cat_activities", "cat_travel",
            "cat_objects", "cat_symbols", "cat_flags"};

    // =====================================================================================================
    // «لوحة الإيموجي»
    // =====================================================================================================
    public static void panelSection(Page p) {
        Activity a = p.act;
        p.section("لوحة الإيموجي");
        p.toggle("emoji_pages", "صفحة لكل فئة", "مثل سامسونج: كل فئة في صفحتها وتتنقل بينها بالسحب. عند إيقافه تبقى قائمة واحدة متصلة، والسحب للجانب ينقلك للفئة التالية", false);
        p.toggle("emoji_abc", "زر ABC", "عند إخفائه ترجع للأحرف من زر الكيبورد في الشريط", true);
        p.toggle("emoji_small_delete", "زر حذف صغير", null, false);
        p.toggle("emoji_sticker_long_press", "إرسال الإيموجي كملصق بالضغط المطوّل", null, true);
        p.slider("emoji_size", "حجم الإيموجي", null, 70, 160, 100, "%");
        p.toggle("emoji_repeat", "تكرار الإيموجي", "بعد كتابة إيموجي يقترح الشريط ×3 و×5 و×7 منه", true);
        p.toggle("enter_emoji", "إيموجي بالضغط المطوّل على Enter", "اضغط مطوّلاً على زر الإدخال واسحب إصبعك إلى إيموجي ثم ارفعه ليُكتب", true);
        p.choiceInt("enter_emoji_source", "إيموجي زر الإدخال", "«صف الإيموجي» يأخذ أول خمسة من الإيموجي التي تختارها وترتبها لصف الإيموجي",
                new int[]{0, 1}, new String[]{"آخر 5 مستخدمة", "صف الإيموجي"}, 0).when(() -> Prefs.b(a, "enter_emoji", true));
        p.toggle("symbols_emoji", "الإيموجي الأخيرة فوق الرموز", "عند فتح صفحة الرموز يعرض الشريط الإيموجي التي استخدمتها مؤخراً لتكتبها بضغطة", true);
        p.owns("emoji_pages", "emoji_abc", "emoji_small_delete", "emoji_sticker_long_press", "emoji_size", "emoji_repeat", "enter_emoji",
                "enter_emoji_source", "symbols_emoji");
    }

    // =====================================================================================================
    // «صف الإيموجي»
    // =====================================================================================================
    public static void rowSection(Page p) {
        Activity a = p.act;
        EmojiData.load(a);
        p.section("صف الإيموجي");
        p.toggle("top_row_emoji", "صف الإيموجي بدل الأرقام", "فوق الأحرف، ويمكن تبديله أيضاً من زر «صف الإيموجي» في الشريط", false);
        p.choiceInt("top_emoji_mode", "إيموجي الصف", null, new int[]{0, 1, 2}, new String[]{"الأكثر استخداماً", "نصف ونصف", "من اختياري"}, 0)
                .sub(() -> {
                    int m = Prefs.i(a, "top_emoji_mode", 0);
                    return m == 1 ? "«نصف ونصف»: خمسة من اختيارك، ثم الخمسة التي تستخدمها أكثر"
                            : m == 2 ? "عشرة من اختيارك. إذا اخترت أقل، تكمّلها الإيموجي التي تستخدمها أكثر"
                            : "الإيموجي التي ترسلها أكثر، وتتغير مع استخدامك";
                });
        // «الصف كما يظهر»
        LinearLayout prev = vbox(a, 18, 12);
        prev.addView(text(a, "الصف كما يظهر", 13, ly.emad.midad.app.Ui.MUTED, 400));
        TextView rowTv = text(a, "", 24, ly.emad.midad.app.Ui.TEXT, 400);
        rowTv.setSingleLine(true);
        rowTv.setPadding(0, dp(a, 6), 0, 0);
        prev.addView(rowTv);
        Runnable paintRow = () -> rowTv.setText(String.join(" ", EmojiData.topRow(a, 10)));
        paintRow.run();
        p.view(prev);
        // chooser (when the mode uses the user's choice)
        RowChooser chooser = new RowChooser(a, p, paintRow);
        p.view(chooser.root).when(() -> Prefs.i(a, "top_emoji_mode", 0) != 0);
        // reset the counts
        LinearLayout resetBox = vbox(a, 16, 10);
        TextView reset = ly.emad.midad.app.Ui.textButton(a, "تصفير الأكثر استخداماً", ly.emad.midad.app.Ui.ACCENT, v ->
                Pages.confirm(a, "تصفير الأكثر استخداماً", "يبدأ عدّ الإيموجي التي ترسلها من جديد، وحتى ذلك تظهر إيموجي شائعة.", "تصفير", () -> {
                    Prefs.put(a, "emoji_counts", "");
                    paintRow.run();
                    p.changed();
                }));
        reset.setGravity(Gravity.CENTER);
        resetBox.addView(reset, new LinearLayout.LayoutParams(-1, -2));
        p.view(resetBox);
        p.note("يبدأ عدّ الإيموجي التي ترسلها من جديد، وحتى ذلك تظهر إيموجي شائعة.");
        p.onChange(() -> { paintRow.run(); chooser.refresh(); });
        p.owns("top_row_emoji", "top_emoji_mode", "top_emoji_custom");
    }

    static List<String> rowCustom(Context c) { return split(Prefs.s(c, "top_emoji_custom", "")); }

    static void setRowCustom(Context c, List<String> l) { Prefs.put(c, "top_emoji_custom", String.join(" ", l)); }

    /** «إيموجي من اختيارك: n من m» + the chosen emoji (tap: تقديم / تأخير / حذف) + type or pick from the list. */
    private static final class RowChooser {
        final LinearLayout root;
        private final Activity a;
        private final Page page;
        private final Runnable onChange;
        private final TextView count;
        private final Cells chosen;
        private final Picker picker;
        private final TextView toggle, clear;
        private boolean open;

        RowChooser(Activity a, Page page, Runnable onChange) {
            this.a = a; this.page = page; this.onChange = onChange;
            root = vbox(a, 18, 12);
            count = text(a, "", 15, ly.emad.midad.app.Ui.TEXT, 500);
            root.addView(count);
            root.addView(text(a, "اضغط على واحدة لتقديمها أو تأخيرها أو حذفها", 13, ly.emad.midad.app.Ui.MUTED, 400));
            chosen = new Cells(a, false);
            chosen.emojiSp = 24;
            chosen.onTap = (i, e) -> menu(i, e);
            root.addView(chosen, lpTop(a, 8));
            LinearLayout typeRow = new LinearLayout(a);
            typeRow.setGravity(Gravity.CENTER_VERTICAL);
            EditText field = emojiField(a, "اكتب الإيموجي هنا…", list -> {
                List<String> l = rowCustom(a);
                for (String e : list) { if (l.size() >= ROW_MAX) { Sheets.toast(a, "اخترت عشرة، احذف واحدة لتضيف غيرها"); break; } if (!l.contains(e)) l.add(e); }
                setRowCustom(a, l);
                changed();
            });
            typeRow.addView(field, new LinearLayout.LayoutParams(0, -2, 1));
            toggle = ly.emad.midad.app.Ui.textButton(a, "اختر من القائمة", ly.emad.midad.app.Ui.ACCENT, v -> { open = !open; refresh(); });
            typeRow.addView(toggle);
            root.addView(typeRow, lpTop(a, 8));
            picker = new Picker(a, e -> {
                List<String> l = rowCustom(a);
                if (l.contains(e)) l.remove(e);
                else if (l.size() >= ROW_MAX) { Sheets.toast(a, "اخترت عشرة، احذف واحدة لتضيف غيرها"); return; }
                else l.add(e);
                setRowCustom(a, l);
                changed();
            });
            root.addView(picker, lpTop(a, 10));
            clear = ly.emad.midad.app.Ui.textButton(a, "حذف كل اختياراتي", ly.emad.midad.app.Ui.DANGER, v -> {
                setRowCustom(a, new ArrayList<>());
                changed();
            });
            clear.setGravity(Gravity.CENTER);
            root.addView(clear, lpTop(a, 10));
            refresh();
        }

        private void changed() { refresh(); onChange.run(); page.changed(); }

        void refresh() {
            List<String> l = rowCustom(a);
            int max = Prefs.i(a, "top_emoji_mode", 0) == 1 ? 5 : ROW_MAX;
            count.setText("إيموجي من اختيارك: " + Math.min(l.size(), max) + " من " + max);
            chosen.setItems(l);
            chosen.dimFrom = max;
            chosen.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);
            toggle.setText(open ? "إغلاق" : "اختر من القائمة");
            picker.setVisibility(open ? View.VISIBLE : View.GONE);
            picker.setMarked(new HashSet<>(l), l.size() >= ROW_MAX ? "اخترت عشرة، احذف واحدة لتضيف غيرها" : null);
            clear.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);
        }

        private void menu(int i, String e) {
            Sheets.pick(a, e, new String[]{"تقديم", "تأخير", "حذف"}, -1, k -> {
                List<String> l = rowCustom(a);
                if (i >= l.size()) return;
                if (k == 0 && i > 0) { l.remove(i); l.add(i - 1, e); }
                else if (k == 1 && i < l.size() - 1) { l.remove(i); l.add(i + 1, e); }
                else if (k == 2) l.remove(i);
                setRowCustom(a, l);
                changed();
            });
        }
    }

    // =====================================================================================================
    // «صفحة إيموجي خاصة»
    // =====================================================================================================
    public static void myPageSection(Page p) {
        Activity a = p.act;
        EmojiData.load(a);
        p.section("صفحة إيموجي خاصة");
        LinearLayout card = vbox(a, 18, 14);
        TextView title = text(a, "صمّم صفحتك في لوحة الإيموجي", 15, ly.emad.midad.app.Ui.TEXT, 500);
        TextView sub = text(a, "", 13, ly.emad.midad.app.Ui.MUTED, 400);
        sub.setLineSpacing(dp(a, 2), 1f);
        card.addView(title);
        card.addView(sub);
        TextView strip = text(a, "", 22, ly.emad.midad.app.Ui.TEXT, 400);
        strip.setSingleLine(true);
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(strip);
        card.addView(hs, lpTop(a, 10));
        TextView btn = ly.emad.midad.app.Ui.primary(a, "إنشاء الصفحة", v -> Pages.open(a, "emoji_page_design"));
        card.addView(btn, lpTop(a, 12));
        Runnable paint = () -> {
            List<String> l = EmojiData.mine(a);
            sub.setText(l.isEmpty() ? "اختر الإيموجي التي تريدها بترتيبك، فتظهر لها صفحة في لوحة الإيموجي." : l.size() + " إيموجي في صفحتك");
            strip.setText(String.join(" ", l.subList(0, Math.min(30, l.size()))));
            hs.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);
            btn.setText(l.isEmpty() ? "إنشاء الصفحة" : "تعديل الصفحة");
        };
        paint.run();
        p.view(card);
        p.choiceCustom("مكانها في اللوحة", "لوحة الإيموجي تفتح على أول صفحة فيها", new String[]{"قبل المستخدمة مؤخراً", "بعد المستخدمة مؤخراً"},
                () -> Prefs.b(a, "my_emoji_first", true) ? 0 : 1, i -> Prefs.put(a, "my_emoji_first", i == 0))
                .when(() -> !EmojiData.mine(a).isEmpty());
        LinearLayout nameRow = vbox(a, 18, 12);
        nameRow.addView(text(a, "اسم الصفحة", 15, ly.emad.midad.app.Ui.TEXT, 500));
        EditText name = Sheets.field(a, "إيموجياتي", Prefs.s(a, "my_emoji_name", ""), false);
        name.setContentDescription("اسم الصفحة");
        name.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { Prefs.put(a, "my_emoji_name", s.toString().trim()); }
        });
        nameRow.addView(name, lpTop(a, 8));
        // the page list may change on the designer page: refresh when this page shows again
        p.view(nameRow).when(() -> { paint.run(); return !EmojiData.mine(a).isEmpty(); });
        p.owns("my_emoji", "my_emoji_first", "my_emoji_name");
    }

    // =====================================================================================================
    // «تصميم صفحة الإيموجي» (own page)
    // =====================================================================================================
    public static void designer(Page p) {
        Activity a = p.act;
        EmojiData.load(a);
        Set<Integer> sel = new LinkedHashSet<>();
        boolean[] moving = {false};
        LinearLayout top = vbox(a, 16, 14);
        TextView hint = text(a, "", 14, ly.emad.midad.app.Ui.TEXT2, 500);
        hint.setLineSpacing(dp(a, 2), 1f);
        top.addView(hint);
        TextView hint2 = text(a, "أو اضغط مطوّلاً على إيموجي واسحبها إلى مكانها الجديد", 12, ly.emad.midad.app.Ui.MUTED, 400);
        hint2.setPadding(0, dp(a, 2), 0, 0);
        top.addView(hint2);
        Cells cells = new Cells(a, false);
        cells.emojiSp = 26;
        top.addView(cells, lpTop(a, 10));
        LinearLayout actions = new LinearLayout(a);
        actions.setGravity(Gravity.CENTER);
        top.addView(actions, lpTop(a, 10));
        Runnable[] paint = new Runnable[1];
        Picker picker = new Picker(a, null);
        paint[0] = () -> {
            List<String> l = EmojiData.mine(a);
            sel.removeIf(i -> i >= l.size());
            if (l.isEmpty()) { moving[0] = false; sel.clear(); }
            hint.setText(l.isEmpty() ? "لا توجد إيموجي بعد. أضفها من القائمة في الأسفل."
                    : moving[0] ? "اضغط على الإيموجي التي تريد وضع المحددة قبلها، أو انقلها إلى البداية أو النهاية"
                    : sel.isEmpty() ? "اضغط على الإيموجي لتحديدها، ويمكنك تحديد أكثر من واحدة"
                    : "حددت " + sel.size() + ". انقلها معاً أو احذفها");
            hint2.setVisibility(l.isEmpty() || moving[0] ? View.GONE : View.VISIBLE);
            cells.setItems(l);
            cells.selected = new HashSet<>(sel);
            cells.draggable = !moving[0];
            cells.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);
            cells.invalidate();
            actions.removeAllViews();
            if (!l.isEmpty()) {
                if (moving[0]) {
                    actions.addView(action(a, "إلى البداية", false, v -> { moveSelected(a, sel, 0); moving[0] = false; sel.clear(); paint[0].run(); }));
                    actions.addView(action(a, "إلى النهاية", false, v -> { moveSelected(a, sel, Integer.MAX_VALUE); moving[0] = false; sel.clear(); paint[0].run(); }));
                    actions.addView(action(a, "إلغاء النقل", false, v -> { moving[0] = false; paint[0].run(); }));
                } else {
                    if (!sel.isEmpty()) {
                        actions.addView(action(a, "نقل", false, v -> { moving[0] = true; paint[0].run(); }));
                        actions.addView(action(a, "حذف", true, v -> {
                            List<String> cur = EmojiData.mine(a);
                            List<String> out = new ArrayList<>();
                            for (int i = 0; i < cur.size(); i++) if (!sel.contains(i)) out.add(cur.get(i));
                            EmojiData.setMine(a, out);
                            sel.clear();
                            paint[0].run();
                        }));
                    }
                    actions.addView(action(a, sel.size() == l.size() ? "إلغاء التحديد" : "تحديد الكل", false, v -> {
                        if (sel.size() == l.size()) sel.clear();
                        else for (int i = 0; i < l.size(); i++) sel.add(i);
                        paint[0].run();
                    }));
                }
            }
            picker.setMarked(new HashSet<>(l), l.size() >= PAGE_MAX ? "وصلت إلى " + PAGE_MAX + " إيموجي، احذف واحدة لتضيف غيرها" : null);
            p.changed();
        };
        cells.onTap = (i, e) -> {
            if (moving[0]) { moveSelected(a, sel, i); moving[0] = false; sel.clear(); }
            else if (!sel.remove(i)) sel.add(i);
            paint[0].run();
        };
        cells.onDrag = (from, to) -> {
            List<String> l = EmojiData.mine(a);
            if (from < 0 || from >= l.size()) return;
            String e = l.remove(from);
            l.add(Math.max(0, Math.min(l.size(), to)), e);
            EmojiData.setMine(a, l);
            sel.clear();
            paint[0].run();
        };
        p.view(top);

        p.section("إضافة إيموجي");
        LinearLayout add = vbox(a, 16, 14);
        EditText field = emojiField(a, "اكتب الإيموجي هنا…", list -> {
            List<String> l = EmojiData.mine(a);
            for (String e : list) {
                if (l.size() >= PAGE_MAX) { Sheets.toast(a, "وصلت إلى " + PAGE_MAX + " إيموجي، احذف واحدة لتضيف غيرها"); break; }
                if (!l.contains(e)) l.add(e);
            }
            EmojiData.setMine(a, l);
            paint[0].run();
        });
        add.addView(field, new LinearLayout.LayoutParams(-1, -2));
        picker.onToggle = e -> {
            List<String> l = EmojiData.mine(a);
            if (l.contains(e)) l.remove(e);
            else if (l.size() >= PAGE_MAX) { Sheets.toast(a, "وصلت إلى " + PAGE_MAX + " إيموجي، احذف واحدة لتضيف غيرها"); return; }
            else l.add(e);
            EmojiData.setMine(a, l);
            sel.clear();
            paint[0].run();
        };
        add.addView(picker, lpTop(a, 10));
        TextView tip = text(a, "اضغط على أي إيموجي لإضافتها إلى صفحتك، واضغطها مرة ثانية لإزالتها", 12, ly.emad.midad.app.Ui.MUTED, 400);
        tip.setPadding(0, dp(a, 6), 0, 0);
        add.addView(tip);
        p.view(add);
        p.section(null);
        p.danger("حذف كل اختياراتي", () -> Pages.confirmDanger(a, "حذف كل اختياراتي", "تُحذف كل الإيموجي من صفحتك.", "حذف", () -> {
            EmojiData.setMine(a, new ArrayList<>());
            sel.clear();
            moving[0] = false;
            paint[0].run();
        })).when(() -> !EmojiData.mine(a).isEmpty());
        p.note("تُحفظ تغييراتك فوراً وتظهر في لوحة الإيموجي بالكيبورد.");
        paint[0].run();
        p.owns("my_emoji");
    }

    /** Moves the selected emoji (in their order) before index «before» (MAX_VALUE = to the end). */
    private static void moveSelected(Context c, Set<Integer> sel, int before) {
        List<String> l = EmojiData.mine(c);
        if (sel.isEmpty()) return;
        List<String> picked = new ArrayList<>(), rest = new ArrayList<>();
        int insert = 0;
        for (int i = 0; i < l.size(); i++) {
            if (sel.contains(i)) picked.add(l.get(i));
            else { if (i < before) insert++; rest.add(l.get(i)); }
        }
        if (before == Integer.MAX_VALUE) insert = rest.size();
        rest.addAll(Math.min(insert, rest.size()), picked);
        EmojiData.setMine(c, rest);
    }

    private static TextView action(Activity a, String label, boolean danger, View.OnClickListener l) {
        TextView t = ly.emad.midad.app.Ui.textButton(a, label, danger ? ly.emad.midad.app.Ui.DANGER : ly.emad.midad.app.Ui.ACCENT, l);
        t.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
        return t;
    }

    // =====================================================================================================
    // views
    // =====================================================================================================
    /** Category buttons + a 210 dp scrolling grid; tapping an emoji calls onToggle (marked ones are highlighted). */
    static final class Picker extends LinearLayout {
        Consumer<String> onToggle;
        private final Cells grid;
        private final LinearLayout tabs;
        private final TextView full;
        private int cat;

        Picker(Activity a, Consumer<String> onToggle) {
            super(a);
            this.onToggle = onToggle;
            setOrientation(VERTICAL);
            tabs = new LinearLayout(a);
            HorizontalScrollView hs = new HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(tabs);
            addView(hs, new LayoutParams(-1, -2));
            for (int i = 0; i < PICK_CATS.length; i++) {
                final int k = i;
                Ui.IconView iv = new Ui.IconView(a, PICK_ICONS[i], ly.emad.midad.app.Ui.MUTED, 20);
                iv.setContentDescription(EmojiData.CAT_NAMES[indexOf(EmojiData.CATS, PICK_CATS[i])]);
                iv.setOnClickListener(v -> selectCat(k));
                LayoutParams lp = new LayoutParams(dp(a, 38), dp(a, 38));
                lp.setMarginEnd(dp(a, 4));
                tabs.addView(iv, lp);
            }
            grid = new Cells(a, true);
            grid.emojiSp = 24;
            grid.setBackground(ly.emad.midad.app.Ui.round(ly.emad.midad.app.Ui.ink(0.04f), dp(a, 12)));
            grid.onTap = (i, e) -> { if (this.onToggle != null) this.onToggle.accept(e); };
            addView(grid, lpTop(a, 6));
            full = text(a, "", 12, ly.emad.midad.app.Ui.MUTED, 400);
            full.setPadding(0, dp(a, 6), 0, 0);
            full.setVisibility(GONE);
            addView(full);
            grid.setItems(EmojiData.category(a, PICK_CATS[0]));
            paintTabs();
        }

        private void selectCat(int k) {
            cat = k;
            paintTabs();
            grid.setItems(EmojiData.category(getContext(), PICK_CATS[cat]));
            grid.scrollTo0();
        }

        void setMarked(Set<String> m, String fullMsg) {
            grid.marked = m;
            grid.invalidate();
            full.setText(fullMsg == null ? "" : fullMsg);
            full.setVisibility(fullMsg == null ? GONE : VISIBLE);
        }

        private void paintTabs() {
            for (int i = 0; i < tabs.getChildCount(); i++) {
                Ui.IconView iv = (Ui.IconView) tabs.getChildAt(i);
                boolean on = i == cat;
                iv.set(iv.name, on ? ly.emad.midad.app.Ui.ACCENT : ly.emad.midad.app.Ui.MUTED);
                iv.setBackground(on ? ly.emad.midad.app.Ui.round(ly.emad.midad.app.Ui.alpha(ly.emad.midad.app.Ui.ACCENT, 0.3f), dp(getContext(), 10)) : null);
            }
        }
    }

    /** Emoji cells (about 42 dp each). scrolls = fixed 210 dp with its own scrolling; otherwise as tall as its rows. */
    static final class Cells extends View {
        interface OnCell { void on(int index, String emoji); }
        interface OnDrag { void on(int from, int to); }

        OnCell onTap;
        OnDrag onDrag;
        boolean draggable;
        Set<String> marked = new HashSet<>();
        Set<Integer> selected = new HashSet<>();
        int dimFrom = Integer.MAX_VALUE;
        float emojiSp = 24;
        private final boolean scrolls;
        private final List<String> items = new ArrayList<>();
        private final Paint ep = new Paint(Paint.ANTI_ALIAS_FLAG), mp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private int cols = 8;
        private float cell, scrollY, downX, downY, lastY, dragX, dragY;
        private boolean moved, dragging;
        private int downIdx = -1, dragTo = -1;
        private final int slop;
        private final Runnable longPress = () -> {
            if (!draggable || downIdx < 0 || moved) return;
            dragging = true;
            dragTo = downIdx;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            invalidate();
        };

        Cells(Context c, boolean scrolls) {
            super(c);
            this.scrolls = scrolls;
            ep.setTextAlign(Paint.Align.CENTER);
            try { android.graphics.Typeface tf = ly.emad.midad.theme.EmojiStyles.typeface(c); if (tf != null) ep.setTypeface(tf); } catch (Throwable ignored) { }
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        void setItems(Collection<String> l) { items.clear(); items.addAll(l); requestLayout(); invalidate(); }
        void scrollTo0() { scrollY = 0; invalidate(); }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            float min = dp(getContext(), 42);
            cols = Math.max(1, (int) (w / min));
            cell = w / (float) cols;
            int rows = Math.max(1, (items.size() + cols - 1) / cols);
            setMeasuredDimension(w, scrolls ? dp(getContext(), 210) : Math.round(rows * cell));
        }

        private float contentH() { return ((items.size() + cols - 1) / cols) * cell; }

        private int indexAt(float x, float y) {
            if (cell <= 0) return -1;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int col = (int) ((rtl ? getWidth() - x : x) / cell);
            int row = (int) ((y + scrollY) / cell);
            if (col < 0 || col >= cols || row < 0) return -1;
            int i = row * cols + col;
            return i < items.size() ? i : -1;
        }

        private void cellRect(int i, RectF out) {
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int row = i / cols, col = i % cols;
            float x = rtl ? getWidth() - (col + 1) * cell : col * cell;
            out.set(x, row * cell - scrollY, x + cell, (row + 1) * cell - scrollY);
        }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            ep.setTextSize(emojiSp * getResources().getDisplayMetrics().scaledDensity);
            Paint.FontMetrics fm = ep.getFontMetrics();
            c.save();
            c.clipRect(0, 0, getWidth(), getHeight());
            for (int i = 0; i < items.size(); i++) {
                if (dragging && i == downIdx) continue;
                cellRect(i, r);
                if (r.bottom < 0 || r.top > getHeight()) continue;
                String e = items.get(i);
                boolean on = selected.contains(i) || marked.contains(e);
                if (on) {
                    mp.setStyle(Paint.Style.FILL);
                    mp.setColor(ly.emad.midad.app.Ui.alpha(ly.emad.midad.app.Ui.ACCENT, 0.22f));
                    r.inset(2 * d, 2 * d);
                    c.drawRoundRect(r, 10 * d, 10 * d, mp);
                    mp.setStyle(Paint.Style.STROKE);
                    mp.setStrokeWidth(1.5f * d);
                    mp.setColor(ly.emad.midad.app.Ui.ACCENT);
                    c.drawRoundRect(r, 10 * d, 10 * d, mp);
                    r.inset(-2 * d, -2 * d);
                }
                if (dragging && i == dragTo) {
                    mp.setStyle(Paint.Style.FILL);
                    mp.setColor(ly.emad.midad.app.Ui.ACCENT);
                    boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                    float bx = rtl ? r.right - 1.5f * d : r.left;
                    c.drawRect(bx, r.top + 4 * d, bx + 3 * d, r.bottom - 4 * d, mp);
                }
                ep.setAlpha(i >= dimFrom ? 90 : 255);
                c.drawText(e, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2, ep);
            }
            ep.setAlpha(255);
            if (dragging && downIdx >= 0 && downIdx < items.size()) {
                ep.setTextSize(emojiSp * 1.3f * getResources().getDisplayMetrics().scaledDensity);
                Paint.FontMetrics f2 = ep.getFontMetrics();
                c.drawText(items.get(downIdx), dragX, dragY - (f2.ascent + f2.descent) / 2, ep);
            }
            c.restore();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX(); downY = lastY = e.getY();
                    moved = false; dragging = false;
                    downIdx = indexAt(e.getX(), e.getY());
                    if (scrolls && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    if (draggable && downIdx >= 0) postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) {
                        dragX = e.getX(); dragY = e.getY();
                        int t = indexAt(Math.max(1, Math.min(getWidth() - 1, e.getX())), Math.max(1, Math.min(getHeight() - 1, e.getY())));
                        if (t >= 0) dragTo = t;
                        invalidate();
                        return true;
                    }
                    if (!moved && (Math.abs(e.getX() - downX) > slop || Math.abs(e.getY() - downY) > slop)) { moved = true; removeCallbacks(longPress); }
                    if (scrolls && moved) {
                        float max = Math.max(0, contentH() - getHeight());
                        scrollY = Math.max(0, Math.min(max, scrollY - (e.getY() - lastY)));
                        invalidate();
                    }
                    lastY = e.getY();
                    return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(longPress);
                    if (dragging) {
                        dragging = false;
                        if (onDrag != null && dragTo >= 0 && dragTo != downIdx) onDrag.on(downIdx, dragTo);
                        invalidate();
                        return true;
                    }
                    if (!moved && downIdx >= 0 && downIdx == indexAt(e.getX(), e.getY()) && onTap != null) {
                        playSoundEffect(android.view.SoundEffectConstants.CLICK);
                        onTap.on(downIdx, items.get(downIdx));
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(longPress);
                    dragging = false;
                    invalidate();
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }

    /** A field to type or paste emoji: each emoji typed is handed over and the field is cleared. */
    private static EditText emojiField(Activity a, String hint, Consumer<List<String>> onEmoji) {
        EditText f = Sheets.field(a, hint, "", false);
        f.setContentDescription(hint);
        f.addTextChangedListener(new TextWatcher() {
            boolean busy;
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (busy) return;
                String t = s.toString();
                List<String> found = new ArrayList<>();
                for (String g : EmojiData.splitEmoji(t)) if (EmojiData.isEmojiOnly(g)) found.add(g);
                if (found.isEmpty()) return;
                busy = true;
                s.clear();
                busy = false;
                onEmoji.accept(found);
            }
        });
        return f;
    }

    // ----------------------------------------------------------------- helpers
    static List<String> split(String s) {
        List<String> l = new ArrayList<>();
        if (s != null) for (String x : s.trim().split(" +")) if (!x.isEmpty()) l.add(x);
        return l;
    }

    private static int indexOf(String[] arr, String s) { for (int i = 0; i < arr.length; i++) if (arr[i].equals(s)) return i; return 0; }

    static int dp(Context c, float v) { return ly.emad.midad.app.Ui.dp(c, v); }

    private static TextView text(Context c, String s, float sp, int color, int weight) { return ly.emad.midad.app.Ui.text(c, s, sp, weight, color); }

    private static LinearLayout vbox(Context c, int padH, int padV) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPaddingRelative(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
        return l;
    }

    private static LinearLayout.LayoutParams lpTop(Context c, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(c, top);
        return lp;
    }

}
