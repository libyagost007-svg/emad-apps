package ly.emad.roam;

import android.content.Context;
import android.widget.TextView;

/**
 * نص بخط تجوال: ارتفاع السطر في الخط 0.64 من الحجم، والهمزة فوق الألف توصل 0.88، وأندرويد يقص اللي يطلع فوق النص
 * («يقرأ» كانت تبان «يقرا»). نزيدوا فراغ فوق أول سطر قد اللي يطلع، والباقي زي ما هو.
 */
public class Txt extends TextView {
    /** (878 - 643) / 1000: أعلى همزة في الخط العريض. */
    static final float RISE = 0.24f;

    public Txt(Context c) { super(c); setIncludeFontPadding(false); }

    @Override public int getCompoundPaddingTop() { return super.getCompoundPaddingTop() + (getPaint() == null ? 0 : (int) Math.ceil(getTextSize() * RISE)); }
}
