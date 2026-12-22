package ly.emad.midad.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import ly.emad.midad.core.Host;
import ly.emad.midad.theme.KTheme;

/** A text box inside a panel. The keyboard's own keys cannot type into the panel, so a MiniKeys view feeds it. */
final class Field extends TextView {
    private final StringBuilder buf = new StringBuilder();
    private final KTheme t;
    private final Paint caret = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean active, blinkOn = true, masked;
    Runnable onChange;
    private final Runnable blink = new Runnable() { @Override public void run() { blinkOn = !blinkOn; invalidate(); postDelayed(this, 530); } };

    Field(Host h, String hint, boolean multiLine) {
        super(h.ctx());
        Context c = h.ctx();
        t = h.theme();
        setHint(hint);
        setHintTextColor(Ui.sub(t));
        setTextColor(t.text);
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        setTypeface(t.arFont);
        setIncludeFontPadding(false);
        setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        setTextDirection(TEXT_DIRECTION_FIRST_STRONG_RTL);
        setPadding(Ui.px(c, 12), Ui.px(c, 6), Ui.px(c, 12), Ui.px(c, 6));
        if (multiLine) { setMaxLines(4); setMinHeight(Ui.px(c, 38)); }
        else { setSingleLine(true); setEllipsize(TextUtils.TruncateAt.START); }
        caret.setColor(t.accent);
        caret.setStrokeWidth(Ui.dp(c, 2));
        setActive(false);
    }

    void setMasked(boolean m) { masked = m; refresh(); }
    boolean masked() { return masked; }

    void setActive(boolean a) {
        active = a;
        GradientDrawable g = Ui.round(Ui.card(t), Ui.dp(getContext(), 10));
        if (a) g.setStroke(Math.max(1, Ui.px(getContext(), 1.5f)), t.accent);
        setBackground(g);
        removeCallbacks(blink);
        blinkOn = true;
        if (a) postDelayed(blink, 530);
        invalidate();
    }

    boolean active() { return active; }

    String value() { return buf.toString(); }

    void set(String s) { buf.setLength(0); if (s != null) buf.append(s); refresh(); }

    void insert(String s) { buf.append(s); refresh(); }

    void backspace() {
        if (buf.length() == 0) return;
        int n = buf.length();
        int cut = Character.charCount(buf.codePointBefore(n));
        // remove a whole emoji sequence (ZWJ / variation selectors) at once
        int start = n - cut;
        while (start > 0) {
            char ch = buf.charAt(start - 1);
            if (ch == '\u200D' || ch == '\uFE0F') {
                start--;
                if (start > 0 && buf.charAt(start) == '\u200D') start -= Character.charCount(buf.codePointBefore(start));
            } else break;
        }
        buf.delete(Math.max(0, start), n);
        refresh();
    }

    void deleteWord() {
        int n = buf.length();
        int i = n;
        while (i > 0 && Character.isWhitespace(buf.charAt(i - 1))) i--;
        while (i > 0 && !Character.isWhitespace(buf.charAt(i - 1))) i--;
        buf.delete(i, n);
        refresh();
    }

    private void refresh() {
        if (masked) { StringBuilder m = new StringBuilder(); for (int i = 0; i < buf.length(); i++) m.append('•'); setText(m); }
        else setText(buf);
        setTypeface(Ui.face(t, buf, false));
        blinkOn = true;
        if (onChange != null) onChange.run();
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(blink); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (active) { removeCallbacks(blink); postDelayed(blink, 530); } }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (!active || !blinkOn) return;
        Layout l = getLayout();
        float x, top, bottom;
        if (l == null || length() == 0) {
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            x = rtl ? getWidth() - getPaddingRight() : getPaddingLeft();
            float h = getTextSize() * 1.15f;
            top = (getHeight() - h) / 2f; bottom = top + h;
        } else {
            int off = length();
            int line = l.getLineForOffset(off);
            x = l.getPrimaryHorizontal(off) + getCompoundPaddingLeft() - getScrollX();
            int vOff = getExtendedPaddingTop() + ((getGravity() & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.CENTER_VERTICAL
                    ? Math.max(0, (getHeight() - getExtendedPaddingTop() - getExtendedPaddingBottom() - l.getHeight()) / 2) : 0);
            top = l.getLineTop(line) + vOff; bottom = l.getLineBottom(line) + vOff;
        }
        c.drawLine(x, top + 2, x, bottom - 2, caret);
    }
}
