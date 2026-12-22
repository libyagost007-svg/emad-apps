package ly.emad.midad.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Bottom sheets and dialogs in the app style. Owner: app. */
public final class Sheets {
    private Sheets() { }

    public interface OnPick { void on(int index); }
    public interface OnText { void on(String text); }

    public static Activity activity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    public static void toast(Context c, String s) { Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_SHORT).show(); }

    /** A bottom sheet: rounded top 28 dp, surface gradient, handle, title 18 sp / 600 and a scrolling body. */
    public static final class Sheet {
        public final Dialog dialog;
        public final LinearLayout body;
        public final LinearLayout footer;
        final LinearLayout panel;
        final Context c;
        boolean closing;
        Runnable onDismiss;

        public Sheet(Context ctx, String title) {
            c = ctx;
            dialog = new Dialog(ctx);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            panel = Ui.vbox(ctx);
            panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.SHEET1, Ui.SHEET2});
            float r = Ui.dpf(ctx, 28);
            bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            if (Ui.dark) bg.setStroke(Math.max(1, Ui.dp(ctx, 1)), 0x14FFFFFF);
            panel.setBackground(bg);
            View handle = new View(ctx);
            handle.setBackground(Ui.round(Ui.ink(0.18f), Ui.dp(ctx, 3)));
            LinearLayout.LayoutParams hl = Ui.lp(Ui.dp(ctx, 38), Ui.dp(ctx, 4));
            hl.gravity = Gravity.CENTER_HORIZONTAL;
            hl.topMargin = Ui.dp(ctx, 10);
            panel.addView(handle, hl);
            if (title != null) {
                TextView t = Ui.text(ctx, title, 18, 600, Ui.TEXT);
                t.setPaddingRelative(Ui.dp(ctx, 22), Ui.dp(ctx, 14), Ui.dp(ctx, 22), Ui.dp(ctx, 8));
                panel.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
            }
            ScrollView sv = new ScrollView(ctx);
            sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            body = Ui.vbox(ctx);
            body.setPadding(0, Ui.dp(ctx, 4), 0, Ui.dp(ctx, 8));
            sv.addView(body);
            panel.addView(sv, Ui.lp(Ui.MATCH, Ui.WRAP, 1));
            footer = Ui.vbox(ctx);
            footer.setPadding(Ui.dp(ctx, 16), 0, Ui.dp(ctx, 16), Ui.dp(ctx, 14));
            panel.addView(footer, Ui.lp(Ui.MATCH, Ui.WRAP));
            FrameLayout root = new FrameLayout(ctx) {
                @Override protected void onMeasure(int w, int h) {
                    int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.86f);
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.min(MeasureSpec.getSize(h), max), MeasureSpec.AT_MOST));
                }
            };
            root.addView(panel, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
            dialog.setContentView(root);
            root.setOnApplyWindowInsetsListener((v, ins) -> {
                int nav = ins.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.ime()).bottom;
                panel.setPadding(0, 0, 0, nav);
                return ins;
            });
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                w.setGravity(Gravity.BOTTOM);
                w.setDimAmount(Ui.dark ? 0.6f : 0.35f);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                w.setDecorFitsSystemWindows(false);
                w.setNavigationBarColor(Color.TRANSPARENT);
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                w.setWindowAnimations(0);
            }
            dialog.setOnShowListener(d -> {
                panel.setTranslationY(Ui.dpf(ctx, 400));
                panel.animate().translationY(0).setDuration(320).setInterpolator(Ui.EASE).start();
            });
            dialog.setOnDismissListener(d -> { if (onDismiss != null) onDismiss.run(); });
        }

        public Sheet onDismiss(Runnable r) { onDismiss = r; return this; }

        public Sheet show() { dialog.show(); return this; }

        public void dismiss() {
            if (closing) return;
            closing = true;
            View f = dialog.getCurrentFocus();
            if (f != null) ((InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
            panel.animate().translationY(panel.getHeight() + Ui.dpf(c, 40)).setDuration(200).setInterpolator(Ui.EASE)
                    .withEndAction(() -> { try { dialog.dismiss(); } catch (Exception ignored) { } }).start();
        }

        /** A radio row (title + optional subtitle), selected shows an accent check. */
        public View option(String title, String sub, boolean selected, Runnable onClick) {
            LinearLayout row = Ui.hbox(c);
            row.setPaddingRelative(Ui.dp(c, 22), Ui.dp(c, 12), Ui.dp(c, 18), Ui.dp(c, 12));
            row.setMinimumHeight(Ui.dp(c, 54));
            LinearLayout texts = Ui.vbox(c);
            TextView t = Ui.text(c, title, 15, selected ? 600 : 400, selected ? Ui.ACCENT : Ui.TEXT);
            texts.addView(t);
            if (sub != null && !sub.isEmpty()) texts.addView(Ui.text(c, sub, 12, 400, Ui.MUTED));
            row.addView(texts, Ui.lp(0, Ui.WRAP, 1));
            View mark = selected ? new Ui.Bubble(c, "check").iconSize(14) : new View(c);
            if (!selected) mark.setBackground(ringDrawable());
            row.addView(mark, Ui.lp(Ui.dp(c, 22), Ui.dp(c, 22)));
            Ui.pressable(row, 1f);
            row.setContentDescription(title);
            row.setOnClickListener(v -> onClick.run());
            body.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP));
            return row;
        }

        GradientDrawable ringDrawable() {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setStroke(Ui.dp(c, 2), Ui.ink(0.25f));
            return g;
        }

        public TextView primaryButton(String s, View.OnClickListener l) {
            TextView b = Ui.primary(c, s, l);
            LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, Ui.WRAP);
            p.topMargin = Ui.dp(c, 8);
            footer.addView(b, p);
            return b;
        }
    }

    /** Option picker sheet (dropdown rows). */
    public static void pick(Context c, String title, String[] labels, int selected, OnPick cb) {
        final Sheet[] s = {null};
        s[0] = new Sheet(c, title);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            s[0].option(labels[i], null, i == selected, () -> { s[0].dismiss(); cb.on(idx); });
        }
        s[0].show();
    }

    /** Centred dialog: optional icon bubble, title, body, confirm (accent / danger) and cancel. */
    public static Dialog confirm(Context c, String icon, String title, String body, String yes, boolean danger, Runnable onYes) {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(c);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(Ui.dp(c, 22), Ui.dp(c, 22), Ui.dp(c, 22), Ui.dp(c, 14));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.SHEET1, Ui.SHEET2});
        bg.setCornerRadius(Ui.dpf(c, 28));
        if (Ui.dark) bg.setStroke(Math.max(1, Ui.dp(c, 1)), 0x14FFFFFF);
        box.setBackground(bg);
        if (icon != null) {
            Ui.Bubble b = new Ui.Bubble(c, icon);
            if (danger) b.colors(0xFFEB5757, 0xFF7A1C1C, Color.WHITE);
            LinearLayout.LayoutParams bl = Ui.lp(Ui.dp(c, 48), Ui.dp(c, 48));
            bl.bottomMargin = Ui.dp(c, 12);
            box.addView(b, bl);
        }
        TextView t = Ui.text(c, title, 18, 600, Ui.TEXT);
        box.addView(t);
        if (body != null) {
            TextView m = Ui.text(c, body, 14, 400, Ui.MUTED);
            m.setLineSpacing(Ui.dpf(c, 3), 1f);
            m.setPadding(0, Ui.dp(c, 8), 0, 0);
            box.addView(m);
        }
        LinearLayout btns = Ui.hbox(c);
        btns.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        btns.setPadding(0, Ui.dp(c, 18), 0, 0);
        if (yes != null) {
            TextView y;
            if (danger) {
                y = Ui.text(c, yes, 15, 600, Color.WHITE);
                y.setGravity(Gravity.CENTER);
                y.setPadding(Ui.dp(c, 20), Ui.dp(c, 10), Ui.dp(c, 20), Ui.dp(c, 10));
                y.setBackground(Ui.round(Ui.DANGER, Ui.dp(c, 22)));
                y.setContentDescription(yes);
                y.setOnClickListener(v -> { d.dismiss(); if (onYes != null) onYes.run(); });
                Ui.pressScale(y, 0.97f);
            } else {
                y = Ui.primary(c, yes, v -> { d.dismiss(); if (onYes != null) onYes.run(); });
                y.setPadding(Ui.dp(c, 22), Ui.dp(c, 10), Ui.dp(c, 22), Ui.dp(c, 10));
            }
            btns.addView(y);
        }
        TextView no = Ui.textButton(c, yes == null ? "إغلاق" : "إلغاء", Ui.ACCENT, v -> d.dismiss());
        LinearLayout.LayoutParams nl = Ui.lp(Ui.WRAP, Ui.WRAP);
        nl.setMarginStart(Ui.dp(c, 6));
        btns.addView(no, nl);
        box.addView(btns, Ui.lp(Ui.MATCH, Ui.WRAP));
        FrameLayout wrap = new FrameLayout(c);
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER);
        wl.leftMargin = wl.rightMargin = Ui.dp(c, 24);
        wrap.addView(box, wl);
        d.setContentView(wrap);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(Ui.dark ? 0.6f : 0.35f);
            w.setWindowAnimations(0);
        }
        d.setOnShowListener(x -> {
            box.setAlpha(0f);
            box.setScaleX(0.92f);
            box.setScaleY(0.92f);
            box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(new Ui.Spring(0.75, 420)).start();
        });
        d.show();
        return d;
    }

    /** Single text input dialog-sheet. */
    public static void input(Context c, String title, String hint, String initial, String okLabel, OnText cb) {
        Sheet s = new Sheet(c, title);
        EditText e = field(c, hint, initial, false);
        LinearLayout.LayoutParams l = Ui.lp(Ui.MATCH, Ui.WRAP);
        l.setMargins(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
        s.body.addView(e, l);
        s.primaryButton(okLabel, v -> { s.dismiss(); cb.on(e.getText().toString()); });
        s.show();
        e.requestFocus();
        e.postDelayed(() -> ((InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(e, 0), 250);
    }

    /** Text field in app style (rounded, ink 6 % fill). */
    public static EditText field(Context c, String hint, String initial, boolean multi) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setContentDescription(hint);
        if (initial != null) e.setText(initial);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.MUTED);
        e.setTypeface(Ui.font(c, 400));
        e.setTextSize(15);
        e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        e.setGravity(Gravity.START | (multi ? Gravity.TOP : Gravity.CENTER_VERTICAL));
        e.setBackground(Ui.round(Ui.ink(0.06f), Ui.dp(c, 16)));
        e.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 12));
        android.graphics.drawable.GradientDrawable cur = new android.graphics.drawable.GradientDrawable();
        cur.setColor(Ui.ACCENT);
        cur.setSize(Ui.dp(c, 2), Ui.dp(c, 20));
        e.setTextCursorDrawable(cur);
        e.setHighlightColor(Ui.alpha(Ui.ACCENT, 0.3f));
        if (multi) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(4);
        } else {
            e.setSingleLine(true);
        }
        return e;
    }
}
