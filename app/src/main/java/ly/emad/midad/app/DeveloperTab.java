package ly.emad.midad.app;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Developer tab — our own content: app identity, share, contact (requests), privacy, about this personal build. */
final class DeveloperTab extends MainActivity.Tab {
    static final String[] PRIVACY = {
            "الكلمات التي يتعلّمها الكيبورد وسجل الحافظة تبقى على جهازك فقط.",
            "لا يتعلّم الكيبورد شيئاً مما تكتبه في خانات كلمات المرور.",
            "الترجمة الأدق عبر الإنترنت ترسل نص مربع الترجمة فقط، وعند طلبك.",
            "الذكاء الاصطناعي يعمل بمفتاحك أنت، ويُرسل النص إلى المزوّد الذي تختاره فقط.",
            "وضع التخفي يوقف التعلّم والسجل مؤقتاً.",
            "لا يوجد خادم لمِداد: النسخ الاحتياطي والمزامنة ملفات تحفظها أنت حيث تريد."};

    DeveloperTab(MainActivity a) {
        super(a, "مِداد");
        Page p = new Page(a, "developer");
        p.fullView(header());

        p.section("ادعم التطبيق");
        p.nav("شارك التطبيق", "أرسله لأصدقائك", "share", () -> {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "جرّب مِداد — كيبورد عربي وإنجليزي بثيمات جميلة وخصوصية تامة.");
            a.startActivity(Intent.createChooser(i, "شارك التطبيق"));
        });

        p.section("تواصل");
        p.nav("الطلبات والاقتراحات", "اطلب ميزة أو بلّغ عن مشكلة أو شاركنا اقتراحك", "request", () -> a.selectTab(2));

        p.section("خصوصيتك أولاً");
        LinearLayout list = Ui.vbox(a);
        list.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 12));
        for (String s : PRIVACY) {
            LinearLayout r = Ui.hbox(a);
            r.setGravity(Gravity.TOP);
            r.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
            Ui.Icon ic = new Ui.Icon(a, "shield", 18, Ui.SUCCESS, false);
            LinearLayout.LayoutParams il = Ui.lp(Ui.dp(a, 22), Ui.dp(a, 22));
            il.setMarginEnd(Ui.dp(a, 10));
            r.addView(ic, il);
            TextView t = Ui.text(a, s, 14, 400, Ui.TEXT2);
            t.setLineSpacing(Ui.dpf(a, 3), 1f);
            r.addView(t, Ui.lp(0, Ui.WRAP, 1));
            list.addView(r);
        }
        p.view(list);
        p.nav("سياسة الخصوصية", "ما الذي يبقى على جهازك وما الذي يُرسل", "lock", () -> privacy(a));

        p.section("عن هذه النسخة");
        p.info("نسخة شخصية", "مِداد نسخة خاصة بُنيت لاستخدام شخصي، وليست منشورة على المتاجر.");
        p.nav("المصادر", "الخط والأيقونات", "info", () -> sources(a));
        p.footer("مِداد · نسخة شخصية · " + new java.text.SimpleDateFormat("yyyy", java.util.Locale.ROOT).format(new java.util.Date()));
        body.addView(p.content, Ui.lp(Ui.MATCH, Ui.WRAP));
    }

    View header() {
        LinearLayout card = Ui.vbox(a);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 24), Ui.dp(a, 16), Ui.dp(a, 20));
        Ui.card(card, null);
        Drawable icon = null;
        try { icon = a.getPackageManager().getApplicationIcon(a.getPackageName()); } catch (Exception ignored) { }
        View logo;
        if (icon != null) {
            ImageView iv = new ImageView(a);
            iv.setImageDrawable(icon);
            logo = iv;
        } else logo = new Ui.Bubble(a, "keyboard").iconSize(36);
        card.addView(logo, Ui.lp(Ui.dp(a, 76), Ui.dp(a, 76)));
        TextView n = Ui.text(a, "مِداد", 22, 700, Ui.TEXT);
        n.setGravity(Gravity.CENTER);
        n.setPadding(0, Ui.dp(a, 12), 0, 0);
        card.addView(n);
        TextView v = Ui.text(a, "الإصدار " + Backup.appVersion(a), 13, 400, Ui.MUTED);
        v.setGravity(Gravity.CENTER);
        card.addView(v);
        card.setContentDescription("مِداد");
        card.setOnClickListener(x -> sources(a));
        Ui.pressScale(card, 0.98f);
        LinearLayout wrap = Ui.vbox(a);
        LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
        l.setMargins(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 6));
        wrap.addView(card, l);
        return wrap;
    }

    static void sources(MainActivity a) {
        Sheets.confirm(a, "info", "المصادر",
                "الخط: Readex Pro، برخصة SIL Open Font License 1.1.\nالأيقونات والرسومات: من تصميم مِداد.", null, false, null);
    }

    static void privacy(MainActivity a) {
        Sheets.Sheet s = new Sheets.Sheet(a, "سياسة الخصوصية");
        String text = "مِداد كيبورد يعمل على جهازك.\n\n"
                + "• ما تكتبه لا يُرسل لأي مكان. الكلمات المتعلّمة وسجل الحافظة والاختصارات محفوظة على جهازك فقط.\n"
                + "• في خانات كلمات المرور ووضع التخفي لا يتعلّم الكيبورد ولا يحفظ شيئاً.\n"
                + "• الترجمة عبر الإنترنت والذكاء الاصطناعي والكتابة بالصوت بالذكاء الاصطناعي تعمل فقط عندما تطلبها، وتُرسل النص أو الصوت المطلوب فقط إلى الخدمة التي تختارها.\n"
                + "• النسخ الاحتياطي والمزامنة ملفات تحفظها أنت في المكان الذي تختاره، ولا تمر بأي خادم.\n"
                + "• الطلبات والاقتراحات تُرسل من خلال التطبيق الذي تختاره (واتساب أو البريد).";
        TextView t = Ui.text(a, text, 14, 400, Ui.TEXT2);
        t.setLineSpacing(Ui.dpf(a, 4), 1f);
        t.setPadding(Ui.dp(a, 22), Ui.dp(a, 4), Ui.dp(a, 22), Ui.dp(a, 12));
        s.body.addView(t);
        s.primaryButton("حسناً", v -> s.dismiss());
        s.show();
    }
}
