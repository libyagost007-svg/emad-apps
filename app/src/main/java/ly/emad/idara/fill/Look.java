package ly.emad.idara.fill;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import ly.emad.roam.BuildInfo;
import ly.emad.roam.Ui;

/** شكل واحد لشاشات المحفوظات: كحلي وذهبي، بخط تجوال، والأزرار تحت عند الإبهام. */
final class Look {
    private Look() { }

    /** الاختبارات تصوّر الشاشات؛ في ملف التثبيت الحماية دائمًا تعمل. */
    static volatile boolean shots;

    /** لا لقطة شاشة ولا صورة في التطبيقات الأخيرة، ولا نافذة تطبيق آخر فوق شاشتنا. */
    static void guard(Window w) {
        if (!(shots && BuildInfo.DEBUG)) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        try { w.setHideOverlayWindows(true); } catch (RuntimeException ignored) { }
    }

    static int dp(Context c, float v) { return Ui.dpi(c, v); }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return l;
    }

    static LinearLayout line(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        l.setBackground(Ui.round(c, 0xFF121A2A, 0x66C79A3E, 1, 20));
        return l;
    }

    static LinearLayout.LayoutParams lp(Context c, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(c, top);
        return p;
    }

    static TextView gold(Context c, String s, View.OnClickListener go) {
        TextView t = Ui.text(c, s, 16, Ui.bold, Ui.INK);
        t.setBackground(Ui.grad(c, Ui.GOLD1, Ui.GOLD3, 18, GradientDrawable.Orientation.TL_BR));
        return button(c, t, go);
    }

    static TextView dark(Context c, String s, int color, View.OnClickListener go) {
        TextView t = Ui.text(c, s, 15, Ui.bold, color);
        t.setBackground(Ui.round(c, 0xFF141D2F, color == Ui.RED1 ? 0x99FF5A6E : 0x99C79A3E, 1, 18));
        return button(c, t, go);
    }

    private static TextView button(Context c, TextView t, View.OnClickListener go) {
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 12), dp(c, 15), dp(c, 12), dp(c, 15));
        t.setOnClickListener(v -> { Ui.buzz(c, false); go.onClick(v); });
        return t;
    }

    static ImageView icon(Context c, int res, int size) {
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setBackgroundResource(ly.emad.roam.R.drawable.fill_icon_bg);
        int p = dp(c, size * 0.24f);
        i.setPadding(p, p, p, p);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size)));
        return i;
    }

    /** خانة كتابة عندنا: لا تعبئة تلقائية فيها ولا تعلّم من لوحة المفاتيح. */
    static EditText input(Context c, String hint, int type) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setSingleLine(true);        // قبل النوع: بعده يلغي النقاط ويكشف كلمة المرور
        e.setInputType(type);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(0xFF6E7A95);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        e.setTypeface(Ui.med);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_DONE);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setSaveEnabled(false);
        e.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        e.setBackground(Ui.round(c, 0xFF0B111D, 0x66C79A3E, 1, 16));
        boolean text = (type & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT && (type & InputType.TYPE_MASK_VARIATION) == 0;
        e.setTextDirection(text ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        e.setGravity((text ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        return e;
    }

    static TextView label(Context c, String s) { return Ui.text(c, s, 13, Ui.med, Ui.LABEL); }

    /** ورقة تطلع من تحت، فيها ما تضعه فيها. */
    static Dialog sheet(Activity a, LinearLayout body) {
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        body.setPadding(dp(a, 20), dp(a, 20), dp(a, 20), dp(a, 24));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0F1626);
        float r = Ui.dp(a, 26);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        g.setStroke(dp(a, 1), 0x66C79A3E);
        body.setBackground(g);
        d.setContentView(body);
        Window w = d.getWindow();
        guard(w);
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(0.6f);
        w.setWindowAnimations(android.R.style.Animation_InputMethod);
        d.setCanceledOnTouchOutside(true);
        return d;
    }

    static Dialog message(Activity a, String title, String text, String ok, Runnable go) {
        LinearLayout b = col(a);
        b.addView(Ui.text(a, title, 19, Ui.bold, Ui.GOLD1));
        b.addView(Ui.text(a, text, 14, Ui.reg, Ui.TEXT), lp(a, 8));
        Dialog d = sheet(a, b);
        b.addView(gold(a, ok, v -> { d.dismiss(); if (go != null) go.run(); }), lp(a, 18));
        return d;
    }
}
