package ly.emad.marsam

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * «نسخة معدّلة» on every page whose content was changed here. It is drawn into the pixels by the one function that all exports pass through.
 * There is no setting, no parameter and no saved value that leaves it out.
 */
object Mark {
    const val TEXT = "نسخة معدّلة"
    fun draw(b: Bitmap, changed: List<RectF>) {
        val c = Canvas(b); val w = b.width.toFloat(); val h = b.height.toFloat(); val s = min(w, h); val face = Typeface.create("sans-serif", Typeface.BOLD)
        // across the page, close enough together that no useful piece can be cut out without it
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(84, 200, 30, 40); textSize = max(12f, s * .052f); typeface = face; textAlign = Paint.Align.CENTER }
        val step = p.textSize * 3.1f; val wide = p.measureText(TEXT) + p.textSize * 1.4f; val d = hypot(w, h); c.save(); c.translate(w / 2, h / 2); c.rotate(-28f); var y = -d / 2; var odd = false; while (y < d / 2) { var x = -d / 2 + if (odd) wide / 2 else 0f; while (x < d / 2) { c.drawText(TEXT, x, y, p); x += wide }; y += step; odd = !odd }; c.restore()
        // round each changed place, with its own small label
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(2f, s * .003f); color = Color.rgb(200, 30, 40) }; val tag = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = max(9f, s * .018f); typeface = face; color = Color.WHITE; textAlign = Paint.Align.CENTER }; val fill = Paint().apply { color = Color.rgb(200, 30, 40) }
        for (r in changed) { c.drawRect(r, edge); val tw = tag.measureText(TEXT) + tag.textSize; val x = r.left.coerceIn(0f, max(0f, w - tw)); val y0 = if (r.top > tag.textSize * 1.5f) r.top - tag.textSize * 1.5f else r.bottom; c.drawRect(x, y0, x + tw, y0 + tag.textSize * 1.5f, fill); c.drawText(TEXT, x + tw / 2, y0 + tag.textSize * 1.1f, tag) }
        // and a solid band along the bottom
        val bh = max(22f, s * .042f); c.drawRect(0f, h - bh, w, h, fill); tag.textSize = bh * .56f; c.drawText("$TEXT · ليست النسخة الأصلية", w / 2, h - bh * .3f, tag)
    }
}
