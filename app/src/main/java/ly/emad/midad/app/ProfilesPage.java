package ly.emad.midad.app;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** «الإعدادات المحفوظة»: his named copies of all settings. Use one (applies all its settings), rename, delete (not the one in use). */
final class ProfilesPage extends Page {
    private LinearLayout list;

    ProfilesPage(MainActivity a) { super(a); }

    @Override String id() { return "profiles"; }

    @Override String title() { return "الإعدادات المحفوظة"; }

    @Override View build() {
        LinearLayout col = column();
        col.addView(Ui.section(c, "إعداداتك"));
        col.addView(noteBox("كل واحدة نسخة كاملة من الإعدادات والترتيب، و«استخدم» يطبّقها على لوحة المفاتيح فورًا."));
        list = Ui.vbox(c);
        col.addView(list, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 14, 4, 14, 6));
        fill();
        return scroll(col);
    }

    void fill() {
        if (list == null) return;
        list.removeAllViews();
        String cur = a.saver.inUse();
        for (Profiles.Profile p : a.saver.profiles().list) {
            final String name = p.name;
            boolean inUse = name.equals(cur);
            LinearLayout card = Ui.cardBox(c);
            LinearLayout head = Ui.hbox(c);
            TextView t = Ui.text(c, name, 16, 700, inUse ? Ui.GOLD2 : Ui.TEXT);
            head.addView(t, Ui.lp(0, Ui.WRAP, 1));
            if (inUse) {
                TextView badge = Ui.text(c, "المستخدمة الآن", 12, 700, Ui.ON_GOLD);
                badge.setPadding(Ui.dp(c, 10), Ui.dp(c, 3), Ui.dp(c, 10), Ui.dp(c, 3));
                badge.setBackground(Ui.goldGradient(Ui.dp(c, 12)));
                head.addView(badge);
            }
            card.addView(head);
            int changed = 0;
            for (java.util.Map.Entry<String, Object> e : p.values.entrySet()) {
                Keys.K k = Keys.ALL.get(e.getKey());
                if (k != null && !e.getValue().equals(k.def)) changed++;
            }
            TextView sub = Ui.note(c, changed == 0 ? "كلها على الوضع الافتراضي" : changed + " إعداد مختلف عن الافتراضي");
            card.addView(sub);
            LinearLayout btns = Ui.hbox(c);
            btns.setPadding(0, Ui.dp(c, 8), 0, 0);
            if (!inUse) {
                TextView use = Ui.secondary(c, "استخدم", v -> a.whenSettled(() -> {
                    a.saver.switchTo(name);
                    a.toast("أصبحت «" + name + "» هي المستخدمة");
                    fill();
                }));
                use.setContentDescription("استخدم " + name);
                btns.addView(use);
            }
            TextView ren = Ui.secondary(c, "تغيير الاسم", v -> a.askName("اسم جديد لـ«" + name + "»", name, "تغيير الاسم", n -> {
                String err = a.saver.rename(name, n);
                if (err == null) { a.toast("تغيّر الاسم"); fill(); a.refreshBar(); }
                return err;
            }));
            ren.setContentDescription("تغيير اسم " + name);
            btns.addView(ren, margin());
            if (!inUse) {
                TextView del = Ui.danger(c, "حذف", v -> a.confirm("هل تريد حذف «" + name + "»؟", "احذف", () -> {
                    String err = a.saver.delete(name);
                    a.toast(err == null ? "حُذفت «" + name + "»" : err);
                    fill();
                }));
                del.setContentDescription("حذف " + name);
                btns.addView(del, margin());
            }
            card.addView(btns);
            LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
            l.bottomMargin = Ui.dp(c, 10);
            list.addView(card, l);
        }
    }

    private LinearLayout.LayoutParams margin() {
        LinearLayout.LayoutParams l = Ui.lp(Ui.WRAP, Ui.WRAP);
        l.setMarginStart(Ui.dp(c, 8));
        return l;
    }

    @Override void onResume() { fill(); }
}
