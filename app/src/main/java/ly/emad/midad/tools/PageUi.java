package ly.emad.midad.tools;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Helpers for custom rows inside the app's settings pages (colours come from the activity theme). */
final class PageUi {
    private PageUi() { }

    static int attr(Context c, int a, int def) {
        TypedArray ta = c.obtainStyledAttributes(new int[]{a});
        try { return ta.getColor(0, def); } catch (Exception e) { return def; } finally { ta.recycle(); }
    }

    static int fg(Context c) { return attr(c, android.R.attr.textColorPrimary, Color.BLACK); }
    static int fg2(Context c) { return attr(c, android.R.attr.textColorSecondary, Color.GRAY); }
    static int accent(Context c) { return attr(c, android.R.attr.colorAccent, 0xFF007AFF); }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(v.getTypeface(), android.graphics.Typeface.BOLD);
        return v;
    }

    /** Two-line row (title over subtitle) with optional trailing view; press feedback. */
    static LinearLayout row(Context c, CharSequence title, CharSequence sub, View trailing, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.px(c, 52));
        r.setPadding(Ui.px(c, 4), Ui.px(c, 8), Ui.px(c, 4), Ui.px(c, 8));
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView a = text(c, title, 15.5f, fg(c), false);
        a.setMaxLines(2); a.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(a);
        if (sub != null && sub.length() > 0) {
            TextView b = text(c, sub, 13, fg2(c), false);
            b.setMaxLines(3); b.setEllipsize(TextUtils.TruncateAt.END);
            b.setPadding(0, Ui.px(c, 2), 0, 0);
            tx.addView(b);
        }
        r.addView(tx, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (trailing != null) r.addView(trailing);
        if (l != null) {
            TypedValue tv = new TypedValue();
            c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            r.setBackgroundResource(tv.resourceId);
            r.setOnClickListener(l);
        }
        return r;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Ui.alpha(fg(c), 0.10f));
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Ui.px(c, 0.6f))));
        return v;
    }

    static EditText edit(Context c, String hint, String value, boolean multi) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value);
        e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        if (multi) { e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE); e.setMinLines(2); e.setMaxLines(6); }
        else e.setSingleLine(true);
        return e;
    }

    static LinearLayout dialogBox(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.px(c, 22), Ui.px(c, 8), Ui.px(c, 22), 0);
        return box;
    }

    static AlertDialog.Builder dialog(Activity a, String title) {
        return new AlertDialog.Builder(a).setTitle(title);
    }
}
