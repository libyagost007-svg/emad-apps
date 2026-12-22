package ly.emad.midad.theme;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.midad.core.Prefs;

/** Theme detail sheet: live preview, «ماذا تأخذ منه؟» switches, تطبيق / إغلاق (spec themes §2.4–2.5). */
final class Detail {
    private Detail() { }

    static void show(Activity a, Ui ui, KTheme template, Runnable after) {
        int[] parts = {Prefs.i(a, "apply_parts", 7) & 7};
        LinearLayout box = ui.col(14);
        Previews.Live live = new Previews.Live(a, ui);
        live.aspect = 1.35f;
        live.radiusDp = 20;
        box.addView(live, new LinearLayout.LayoutParams(-1, -2));
        Runnable refresh = () -> live.setTheme(previewTheme(a, template, parts[0]));
        refresh.run();

        TextView name = ui.tv(template.name, 20, ui.text, 700);
        name.setMaxLines(2);
        name.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(4));
        box.addView(name);
        if (template.isPro()) {
            LinearLayout pr = ui.row();
            TextView badge = ui.tv("Pro", 11, 0xFF2A1E04, 700);
            badge.setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2));
            badge.setBackground(Ui.round(0xFFE9B949, ui.dp(100)));
            pr.addView(badge);
            pr.setPadding(ui.dp(4), 0, 0, ui.dp(4));
            box.addView(pr);
        }
        TextView q = ui.tv("ماذا تأخذ منه؟", 15, ui.text, 700);
        q.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(8));
        box.addView(q);
        LinearLayout sw = new LinearLayout(a);
        sw.setOrientation(LinearLayout.VERTICAL);
        sw.setBackground(Ui.round(Col.alpha(ui.ink, 0.05f), ui.dp(18)));
        TextView[] applyBtn = new TextView[1];
        String[] titles = {"الألوان والخلفية", "ترتيب الأزرار", "التخصيص"};
        int[] bits = {1, 2, 4};
        for (int i = 0; i < 3; i++) {
            final int bit = bits[i];
            LinearLayout r = ui.switchRow(titles[i], null, (parts[0] & bit) != 0, on -> {
                parts[0] = on ? parts[0] | bit : parts[0] & ~bit;
                refresh.run();
                boolean any = parts[0] != 0;
                applyBtn[0].setEnabled(any);
                applyBtn[0].setAlpha(any ? 1f : 0.4f);
            });
            if (i > 0) sw.addView(ui.divider());
            sw.addView(r);
        }
        box.addView(sw);
        LinearLayout btns = ui.row();
        btns.setPadding(0, ui.dp(14), 0, 0);
        Dialog[] dl = new Dialog[1];
        applyBtn[0] = ui.primary("تطبيق", () -> {
            Themes.apply(a, template, parts[0]);
            dl[0].dismiss();
            if (after != null) after.run();
        });
        btns.addView(applyBtn[0], new LinearLayout.LayoutParams(0, -2, 1));
        btns.addView(ui.textBtn("إغلاق", () -> dl[0].dismiss()));
        box.addView(btns);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        dl[0] = ui.sheet(box);
        dl[0].show();
    }

    /** What the keyboard would look like after applying the chosen parts. */
    static KTheme previewTheme(Activity a, KTheme template, int parts) {
        KTheme t = (parts & 1) != 0 ? Themes.resolve(a, template.id, Themes.AUTO) : Themes.resolve(a, Prefs.s(a, "theme", "ios"), Themes.AUTO);
        Themes.decorate(a, t);
        if ((parts & 4) != 0) {
            KTheme def = new KTheme();
            t.keyBorders = def.keyBorders; t.roundCustom = def.roundCustom; t.keyRound = def.keyRound; t.squircle = def.squircle;
            t.userOutline = false; t.user3d = false; t.transparency = 0; t.glassKeys = false; t.pressLight = 0; t.keyAura = false;
        }
        if ((parts & 1) != 0) t.user3d = false;
        return t;
    }
}
