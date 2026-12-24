package ly.emad.docslab

import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import java.io.File

/** تصدير تجربة: نفس تخطيط الفقرات بالنقاط، والقطع بين الأسطر. */
object PdfOut {
    class R(val pages: Int, val ms: Long, val bytes: Long, val splitLines: Int)
    fun write(ed: Ed, tf: android.graphics.Typeface, f: File, pw: Int = 595, ph: Int = 842, m: Int = 56): R {
        val t0 = System.nanoTime(); val tp = TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG or TextPaint.LINEAR_TEXT_FLAG).apply { textSize = 12f; typeface = tf }
        val d = PdfDocument(); val w = pw - 2 * m; val bottom = ph - m; var n = 1; var pg = d.startPage(PdfDocument.PageInfo.Builder(pw, ph, n).create()); var y = m; var s = 0; var cut = 0
        fun next() { d.finishPage(pg); n++; pg = d.startPage(PdfDocument.PageInfo.Builder(pw, ph, n).create()); y = m }
        for (p in ed.pars) {
            if (p.st.obj == null) {
                val l = ed.make(s, p, w, tp); var a = 0
                while (a < l.lineCount) {
                    var b = a; while (b < l.lineCount && y + l.getLineBottom(b) - l.getLineTop(a) <= bottom) b++
                    if (b == a) { next(); continue }
                    val c = pg.canvas; c.save(); c.translate(m.toFloat(), (y - l.getLineTop(a)).toFloat()); c.clipRect(-m, l.getLineTop(a) - (if (a == 0) 4 else 0), pw, l.getLineBottom(b - 1)); l.draw(c); c.restore()
                    y += l.getLineBottom(b - 1) - l.getLineTop(a); if (b < l.lineCount) { cut++; next() }; a = b
                }
                y += 6
            }
            s += p.len
        }
        d.finishPage(pg); f.outputStream().use { d.writeTo(it) }; d.close()
        return R(n, (System.nanoTime() - t0) / 1_000_000, f.length(), cut)
    }
}
