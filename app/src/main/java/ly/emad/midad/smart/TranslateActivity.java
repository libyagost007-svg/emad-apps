package ly.emad.midad.smart;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import ly.emad.midad.core.Prefs;

/** Translucent sheet for the text-selection menu ("ترجمة") and for shared text. */
public class TranslateActivity extends Activity {
    String text = "", result = "";
    boolean readOnly;
    TextView fromBtn, toBtn, out, status;
    AppUi.Pal p;
    String from = "auto", to;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        CharSequence cs = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        if (cs == null) cs = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        text = cs == null ? "" : cs.toString();
        readOnly = i.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false) || !Intent.ACTION_PROCESS_TEXT.equals(i.getAction());
        to = Prefs.s(this, "tr_to", "en");
        if (PanelUi.hasArabic(text) && "ar".equals(to)) to = "en";
        else if (!PanelUi.hasArabic(text) && "en".equals(to)) to = "ar";
        p = AppUi.pal(this);
        Window w = getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0x99000000));
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> finish());
        LinearLayout sheet = PanelUi.col(this);
        sheet.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sheet.setClickable(true);
        int pd = AppUi.dp(this, 20);
        sheet.setPadding(pd, pd, pd, AppUi.dp(this, 24));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{p.s1, p.s2});
        float r = AppUi.dp(this, 26);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(g);
        sheet.addView(AppUi.text(this, "ترجمة", 18, p.text, true));

        LinearLayout langs = PanelUi.row(this);
        fromBtn = AppUi.secondary(this, Langs.name(from) + " ▾", v -> pick(true));
        toBtn = AppUi.secondary(this, Langs.name(to) + " ▾", v -> pick(false));
        TextView arrow = AppUi.text(this, "←", 18, p.muted, false);
        arrow.setPadding(AppUi.dp(this, 10), 0, AppUi.dp(this, 10), 0);
        langs.addView(fromBtn, new LinearLayout.LayoutParams(0, -2, 1));
        langs.addView(arrow);
        langs.addView(toBtn, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = AppUi.dp(this, 14);
        sheet.addView(langs, lp);

        TextView orig = AppUi.text(this, text, 14, p.muted, false);
        orig.setMaxLines(4);
        orig.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lo = new LinearLayout.LayoutParams(-1, -2);
        lo.topMargin = AppUi.dp(this, 14);
        sheet.addView(orig, lo);

        LinearLayout card = AppUi.card(this);
        card.setPadding(AppUi.dp(this, 16), AppUi.dp(this, 12), AppUi.dp(this, 16), AppUi.dp(this, 12));
        out = AppUi.text(this, "", 16, p.text, false);
        out.setTextIsSelectable(true);
        card.addView(out);
        status = AppUi.text(this, "جارٍ الترجمة…", 12, p.muted, false);
        card.addView(status);
        ScrollView sv = PanelUi.vscrollMax(this, card, getResources().getDisplayMetrics().heightPixels * 2 / 5);
        LinearLayout.LayoutParams ls = new LinearLayout.LayoutParams(-1, -2);
        ls.topMargin = AppUi.dp(this, 10);
        sheet.addView(sv, ls);

        LinearLayout btns = PanelUi.col(this);
        if (!readOnly) btns.addView(AppUi.primary(this, "استبدال بالترجمة", v -> {
            if (result.isEmpty()) return;
            setResult(RESULT_OK, new Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, result));
            finish();
        }), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = PanelUi.row(this);
        row.addView(AppUi.secondary(this, "نسخ الترجمة", v -> {
            if (result.isEmpty()) return;
            SmartBus.copy(this, "ترجمة", result, false);
            AppUi.toast(this, "نُسخت الترجمة");
        }), new LinearLayout.LayoutParams(0, -2, 1));
        View sp = new View(this);
        row.addView(sp, new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
        row.addView(AppUi.secondary(this, "إغلاق", v -> finish()), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lr = new LinearLayout.LayoutParams(-1, -2);
        lr.topMargin = AppUi.dp(this, 8);
        btns.addView(row, lr);
        LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams(-1, -2);
        lb.topMargin = AppUi.dp(this, 14);
        sheet.addView(btns, lb);

        root.addView(sheet, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
        run();
    }

    void pick(boolean source) {
        int n = Langs.CODES.length + (source ? 1 : 0);
        String[] labels = new String[n], codes = new String[n];
        int k = 0, sel = -1;
        if (source) { codes[k] = "auto"; labels[k++] = "كشف اللغة تلقائياً"; }
        for (int i = 0; i < Langs.CODES.length; i++) { codes[k] = Langs.CODES[i]; labels[k++] = Langs.NAMES[i]; }
        String cur = source ? from : to;
        for (int i = 0; i < n; i++) if (codes[i].equals(cur)) sel = i;
        AppUi.sheet(this, source ? "ترجم من" : "ترجم إلى", labels, null, sel, idx -> {
            if (source) from = codes[idx]; else { to = codes[idx]; Prefs.put(this, "tr_to", to); }
            fromBtn.setText(Langs.name(from) + " ▾");
            toBtn.setText(Langs.name(to) + " ▾");
            run();
        });
    }

    void run() {
        if (text.trim().isEmpty()) { status.setText("لا يوجد نص للترجمة"); return; }
        status.setText("جارٍ الترجمة…");
        Translator.translate(this, text, from, to, false, false, new Translator.Done() {
            @Override public void ok(String r, String engine, String det, String note) {
                result = r;
                out.setText(r);
                if ("auto".equals(from) && det != null) fromBtn.setText("تلقائي · " + Langs.name(Langs.norm(det)) + " ▾");
                status.setText(note == null ? "" : note);
                status.setVisibility(note == null ? View.GONE : View.VISIBLE);
            }
            @Override public void err(String msg) { status.setText(msg); }
        });
    }

    @Override public void finish() { super.finish(); overridePendingTransition(0, android.R.anim.fade_out); }

}
