package ly.emad.midad.kb;

import android.graphics.Paint;
import android.graphics.Rect;

/** Where to draw a label so it sits in the middle of its box. */
public final class Ink {
    private Ink() { }

    private static final Rect R = new Rect();

    /** Baseline for a label centred on centerY: by the font for text, by the mark's own ink for a lone haraka (a shadda sits
     *  far above the line; his words: «علامة شدة ع زر تشكيل تكون ف وسط الزر»). Main thread only. */
    public static float baseline(String label, float centerY, Paint p) {
        if (TextLogic.loneMark(label)) {
            p.getTextBounds(label, 0, label.length(), R);
            if (!R.isEmpty()) return centerY - R.exactCenterY();
        }
        Paint.FontMetrics fm = p.getFontMetrics();
        return centerY - (fm.ascent + fm.descent) / 2f;
    }
}
