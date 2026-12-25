package ly.emad.madd;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

/** زر بأيقونة واسم تحته. المشغل لؤلؤي، والمطفأ شفاف، والسهم يعني أنه يفتح صفحة النظام. */
final class Tile extends LinearLayout {
    final FrameLayout box;
    final ImageView icon;
    final Txt label;
    private final ImageView arrow;
    private boolean on;
    String name = "";

    Tile(Context c, float size, float textPx, boolean page) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        box = new FrameLayout(c);
        icon = new ImageView(c);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int i = Math.round(size * .47f), s = Math.round(size);
        box.addView(icon, new FrameLayout.LayoutParams(i, i, Gravity.CENTER));
        arrow = Ui.icon(c, R.drawable.i_open, Ui.AQUA);
        arrow.setScaleType(ImageView.ScaleType.FIT_CENTER);
        arrow.setVisibility(page ? VISIBLE : GONE);
        FrameLayout.LayoutParams ap = new FrameLayout.LayoutParams(Math.round(size * .32f), Math.round(size * .32f), Gravity.TOP | Gravity.LEFT);
        ap.leftMargin = ap.topMargin = Math.round(size * .06f);
        box.addView(arrow, ap);
        addView(box, new LayoutParams(s, s));
        label = Ui.text(c, "", 12, Ui.med, Ui.PEARL).one().center();
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx);
        LayoutParams lp = new LayoutParams(Ui.MATCH, Ui.WRAP);
        lp.topMargin = Ui.dp(c, 3);
        addView(label, lp);
        setClickable(true);
        look(false);
    }

    void set(String name, int res, boolean on) {
        this.name = name;
        label.setText(name);
        icon.setImageResource(res);
        look(on);
    }

    /** اختصار تطبيق بأيقونته الأصلية. */
    void app(String name, Drawable d) {
        this.name = name;
        label.setText(name);
        icon.setImageDrawable(d);
        icon.setImageTintList(null);
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) icon.getLayoutParams();
        p.width = p.height = FrameLayout.LayoutParams.MATCH_PARENT;
        icon.setLayoutParams(p);
        box.setBackground(null);
        setContentDescription(name);
    }

    boolean on() { return on; }

    /** ينتظر جواب النظام: يخفت قليلًا ولا يغير حاله قبل أن تتغير فعلًا. */
    void waiting(boolean v) { icon.animate().alpha(v ? .35f : 1).setDuration(120).start(); }

    void look(boolean v) {
        on = v;
        float r = getResources().getDisplayMetrics().density;
        box.setBackground(Ui.round(getContext(), v ? Ui.PEARL : Ui.FAINT, box.getLayoutParams() == null ? 19 : box.getLayoutParams().width / r * .36f));
        icon.setImageTintList(ColorStateList.valueOf(v ? Ui.INK : Ui.PEARL));
        arrow.setImageTintList(ColorStateList.valueOf(v ? 0xFF0C5A55 : Ui.AQUA));
        setContentDescription(name + (arrow.getVisibility() == VISIBLE ? "، يفتح صفحة" : v ? "، مشغّل" : "، متوقف"));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) box.animate().scaleX(.91f).scaleY(.91f).setDuration(70).start();
        else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) box.animate().scaleX(1).scaleY(1).setDuration(140).start();
        return super.onTouchEvent(e);
    }
}
