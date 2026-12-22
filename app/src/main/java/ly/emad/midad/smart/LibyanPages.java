package ly.emad.midad.smart;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import ly.emad.midad.Store;
import ly.emad.midad.app.Page;
import ly.emad.midad.app.Pages;
import ly.emad.midad.app.Sheets;
import ly.emad.midad.app.Ui;
import ly.emad.midad.core.Prefs;

/**
 * «القاموس الليبي» rows of «الكتابة الذكية» (Libyan words east / west, picks first, protected words) and the page
 * «كلمات ما يلمسهاش». Prefs: libyan_east, libyan_west, prefix_learn (all true by default), ac_keep_words (a word a line).
 */
public final class LibyanPages {
    private LibyanPages() { }

    public static final String KEEP_PAGE = "keep_words";

    static void register() { Pages.register("keep_words", "كلمات ما يلمسهاش", LibyanPages::keepWords); }

    /** Rows for the smart typing page (TypingPage calls this in its dialects section). */
    public static void rows(Page p) {
        Activity a = p.act;
        java.util.function.BooleanSupplier sugg = () -> Prefs.b(a, "suggestions", true);
        p.section("القاموس الليبي");
        p.cardNote("كلمات ليبية زي ما نكتبوها في الدردشة: شن، توا، هلبا، باهي، نبي، زعمة، امتاع… تطلع في الاقتراحات، والتصحيح التلقائي ما يبدّلهاش لفصحى.");
        p.toggle(Store.LY_EAST, "كلمات الشرق (بنغازي)", "هضا، واجد، ياسر، زين…", true).enabledWhen(sugg);
        p.toggle(Store.LY_WEST, "كلمات الغرب (طرابلس)", "هادا، برشا، كيفاش، ديما…", true).enabledWhen(sugg);
        p.toggle(Store.PREFIX_LEARN, "اللي تختاره يطلع أول",
                "من أول حرفين: الكلمة اللي تختارها من الشريط يحفظها، والمرة الجاية لما تكتب نفس الحرفين تطلع هي الأولى. كل ما تختارها تثبت أكثر. ضغط مطوّل عليها في الشريط يمسحها",
                true).enabledWhen(sugg);
        p.nav("كلمات ما يلمسهاش", null, "shield", () -> Pages.open(a, KEEP_PAGE)).sub(() -> {
            int n = Store.keepWords(a).size();
            return n == 0 ? "التصحيح التلقائي ما يبدّلهاش. لو مسحت تصحيح نفس الكلمة مرتين تنزاد هني لوحدها" : n + " كلمة";
        });
    }

    static void keepWords(Page p) {
        Activity a = p.act;
        p.cardNote("التصحيح التلقائي ما يلمسش الكلمات هذي. أي كلمة يصلّحها وترجّعها بزر الحذف مرتين، يتعلّمها لوحده ويزيدها هني. كلماتك الليبية وكلماتك المتعلّمة محمية من غير ما تزيدها.");
        p.section("الكلمات");
        LinearLayout box = Ui.vbox(a);
        box.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 6));
        LinearLayout addRow = Ui.hbox(a);
        EditText add = Sheets.field(a, "كلمة جديدة…", null, false);
        addRow.addView(add, Ui.lp(0, Ui.WRAP, 1));
        TextView addBtn = Ui.primary(a, "زيد", null);
        addBtn.setPadding(Ui.dp(a, 18), Ui.dp(a, 10), Ui.dp(a, 18), Ui.dp(a, 10));
        LinearLayout.LayoutParams al = Ui.lp(Ui.WRAP, Ui.WRAP);
        al.setMarginStart(Ui.dp(a, 8));
        addRow.addView(addBtn, al);
        box.addView(addRow);
        TextView empty = Ui.text(a, "ما فيش كلمات لتوا.", 12, 400, Ui.MUTED);
        empty.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 4));
        LinearLayout list = Ui.vbox(a);
        box.addView(list);
        box.addView(empty);
        Runnable fill = () -> {
            list.removeAllViews();
            List<String> all = Store.keepWords(a);
            empty.setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
            for (String w : all) {
                LinearLayout r = Ui.hbox(a);
                r.setPaddingRelative(Ui.dp(a, 6), Ui.dp(a, 4), 0, Ui.dp(a, 4));
                r.setMinimumHeight(Ui.dp(a, 44));
                r.addView(Ui.text(a, w, 15, 400, Ui.TEXT), Ui.lp(0, Ui.WRAP, 1));
                FrameLayout del = new FrameLayout(a);
                del.addView(new Ui.Icon(a, "trash", 18, Ui.MUTED, false), new FrameLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22), Gravity.CENTER));
                del.setContentDescription("امسح " + w);
                Ui.pressable(del, 0.9f);
                del.setOnClickListener(v -> { Store.removeKeepWord(a, w); p.changed(); });
                r.addView(del, Ui.lp(Ui.dp(a, 40), Ui.dp(a, 40)));
                list.addView(r, Ui.lp(Ui.MATCH, Ui.WRAP));
            }
        };
        addBtn.setOnClickListener(v -> {
            int n = 0;
            for (String w : add.getText().toString().trim().split("[\\s,،]+")) if (!w.isEmpty() && Store.addKeepWord(a, w)) n++;
            add.setText("");
            Sheets.toast(a, n == 0 ? "الكلمة موجودة" : n == 1 ? "تزادت" : "تزادت " + n + " كلمات");
            p.changed();
        });
        fill.run();
        p.view(box);
        p.onChange(fill);

        p.section("التوقع من أول حرفين");
        p.nav("امسح الكلمات المحفوظة للحروف", null, "trash", () -> Pages.confirmDanger(a, "تمسح اللي حفظه من اختياراتك؟",
                "الاقتراحات ترجع لترتيبها العادي. الكلمات المتعلّمة تبقى.", "امسح", () -> {
                    Store.clearPicks(a);
                    Sheets.toast(a, "تمسحت");
                    p.changed();
                })).sub(() -> {
            int n = Store.pickCount(a);
            return n == 0 ? "ما حفظ حتى كلمة لتوا" : n + " كلمة محفوظة";
        });
    }
}
