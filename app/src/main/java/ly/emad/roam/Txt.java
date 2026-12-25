package ly.emad.roam;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

/**
 * نص بخط تجوال: ارتفاع السطر في الخط 0.64 من الحجم، والهمزة فوق الألف توصل 0.88، وأندرويد يقص اللي يطلع فوق النص
 * («يقرأ» كانت تبان «يقرا»). نزيدوا فراغ فوق أول سطر قد اللي يطلع بالضبط (العريض أكثر من العادي)، والباقي زي ما هو.
 */
public class Txt extends TextView {
    private static final String TALL = "أآٱ";
    private float size;
    private Object face;
    private int rise;

    public Txt(Context c) { super(c); setIncludeFontPadding(false); }

    /** قداش تطلع الهمزة فوق سطر الخط، بالبكسل. */
    private int rise() {
        Paint p = getPaint();
        if (p == null) return 0;                     // وقت بناء النص نفسه
        if (p.getTextSize() != size || p.getTypeface() != face) {
            size = p.getTextSize();
            face = p.getTypeface();
            Rect r = new Rect();
            // الهمزة فوق الألف والمدة («آخر») أعلى حاجة في الخط؛ وبكسل زيادة للتنعيم
            p.getTextBounds(TALL, 0, TALL.length(), r);
            rise = Math.max(0, (int) Math.ceil(p.getFontMetrics().ascent - r.top) + 1);
        }
        return rise;
    }

    @Override public int getCompoundPaddingTop() { return super.getCompoundPaddingTop() + rise(); }

    /**
     * اسم تطبيق ولا شخص ولا خط: يبدا من اليمين جنب أيقونته مهما كانت حروفه («TikTok» كان يلصق في النسبة يسار).
     * المحاذاة يمين ثابتة، والنص نفسه يقعد باتجاهه (فـ«Snap!» ما يتقلبش).
     */
    public static <T extends TextView> T name(T t) {
        t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        t.setGravity((t.getGravity() & Gravity.VERTICAL_GRAVITY_MASK) | Gravity.RIGHT);
        return t;
    }
}
