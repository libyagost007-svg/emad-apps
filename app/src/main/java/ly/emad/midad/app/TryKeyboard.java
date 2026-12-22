package ly.emad.midad.app;

import android.app.Activity;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** Floating «إظهار الكيبورد» button at the bottom corner of the app (like the original): a tap opens a field «اكتب هنا للتجربة…»
 *  with the keyboard, a second tap hides it. Shown once the keyboard is enabled and chosen. Owner: app. */
final class TryKeyboard extends FrameLayout {
    final Activity a;
    final LinearLayout row;
    final EditText field;
    final Ui.Icon icon;
    final View button;
    boolean open;
    int navBottom, imeBottom;

    TryKeyboard(Activity a) {
        super(a);
        this.a = a;
        setClipChildren(false);
        row = Ui.hbox(a);
        row.setLayoutDirection(LAYOUT_DIRECTION_RTL);
        field = Sheets.field(a, "اكتب هنا للتجربة…", null, false);
        field.setContentDescription("اكتب هنا للتجربة");
        field.setBackground(Ui.round(Ui.dark ? 0xF0181A24 : 0xFFFFFFFF, Ui.dp(a, 28)));
        field.setElevation(Ui.dpf(a, 6));
        field.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 14));
        field.setVisibility(GONE);
        LinearLayout.LayoutParams fl = Ui.lp(0, Ui.WRAP, 1);
        fl.setMarginEnd(Ui.dp(a, 10));
        row.addView(field, fl);
        FrameLayout b = new FrameLayout(a);
        b.setBackground(Ui.gradient(Ui.dp(a, 28)));
        b.setElevation(Ui.dpf(a, 8));
        icon = new Ui.Icon(a, "keyboard", 26, Color.WHITE, false);
        b.addView(icon, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        b.setContentDescription("إظهار الكيبورد");
        Ui.pressable(b, 0.94f);
        b.setOnClickListener(v -> toggle());
        button = b;
        row.addView(b, Ui.lp(Ui.dp(a, 56), Ui.dp(a, 56)));
        LayoutParams rl = new LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM);
        addView(row, rl);
        setOnApplyWindowInsetsListener((v, ins) -> {
            navBottom = ins.getInsets(WindowInsets.Type.navigationBars()).bottom;
            imeBottom = ins.getInsets(WindowInsets.Type.ime()).bottom;
            place();
            return ins;
        });
    }

    void place() {
        LayoutParams l = (LayoutParams) row.getLayoutParams();
        int bottom = imeBottom > 0 ? imeBottom + Ui.dp(a, 12) : navBottom + Ui.dp(a, 104);
        l.setMargins(Ui.dp(a, 16), 0, Ui.dp(a, 16), bottom);
        row.setLayoutParams(l);
    }

    void toggle() {
        InputMethodManager im = a.getSystemService(InputMethodManager.class);
        open = !open;
        if (open) {
            field.setVisibility(VISIBLE);
            field.setAlpha(0f);
            field.animate().alpha(1f).setDuration(200).start();
            field.requestFocus();
            field.post(() -> { if (im != null) im.showSoftInput(field, 0); });
        } else {
            if (im != null) im.hideSoftInputFromWindow(field.getWindowToken(), 0);
            field.clearFocus();
            field.setVisibility(GONE);
        }
        icon.set(open ? "close" : "keyboard", Color.WHITE);
        button.setContentDescription(open ? "إخفاء الكيبورد" : "إظهار الكيبورد");
    }

    /** Shown only while the keyboard is enabled and chosen, and on the main screens (not over a settings page's own fields). */
    void refresh(boolean onPage) {
        boolean show = HomeTab.enabled(a) && HomeTab.selected(a) && !onPage;
        if (!show && open) toggle();
        setVisibility(show ? VISIBLE : GONE);
    }

    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent ev) { return false; }
}
