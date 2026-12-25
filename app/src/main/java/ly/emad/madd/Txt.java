package ly.emad.madd;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.Gravity;
import android.widget.TextView;

/** نص بخط تجوال. الهمزة فوق الألف أعلى من سطر الخط، فنزيد فراغًا فوق السطر الأول بقدرها حتى لا تُقص. */
class Txt extends TextView {
    private static final String TALL = "أآٱ";
    private float size;
    private Object face;
    private int rise;

    Txt(Context c) { super(c); setIncludeFontPadding(false); setGravity(Gravity.START);
        // من بداية السطر العربي يمينًا، ولو كان الاسم لاتينيًّا
        setTextAlignment(TEXT_ALIGNMENT_VIEW_START); }

    private int rise() {
        Paint p = getPaint();
        if (p == null) return 0;
        if (p.getTextSize() != size || p.getTypeface() != face) {
            size = p.getTextSize();
            face = p.getTypeface();
            Rect r = new Rect();
            p.getTextBounds(TALL, 0, TALL.length(), r);
            rise = Math.max(0, (int) Math.ceil(p.getFontMetrics().ascent - r.top) + 1);
        }
        return rise;
    }

    @Override public int getCompoundPaddingTop() { return super.getCompoundPaddingTop() + rise(); }

    Txt one() { setSingleLine(true); setEllipsize(android.text.TextUtils.TruncateAt.END); return this; }
    Txt center() { setGravity(Gravity.CENTER); setTextAlignment(TEXT_ALIGNMENT_CENTER); return this; }
}
