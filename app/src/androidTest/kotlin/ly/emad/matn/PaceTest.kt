package ly.emad.matn

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.test.ext.junit.runners.AndroidJUnit4
import ly.emad.matn.model.Face
import org.junit.Test
import org.junit.runner.RunWith

/** إعداد الحروف القديم والجديد بالتناوب في التشغيل نفسه وعلى الجهاز نفسه: التخطيط والرسم. */
@RunWith(AndroidJUnit4::class)
class PaceTest {
    @Test fun oldAndNewPaintInTurn() {
        val faces = listOf(Face.AMIRI, Face.PLEX)
        for (f in faces) for (size in listOf(46f)) {
            val t = FontFiles.face(Kit.app, f, false)
            fun paint(new: Boolean) = TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG or if (new) TextPaint.LINEAR_TEXT_FLAG else 0).apply { typeface = t; textSize = size; if (new) hinting = Paint.HINTING_OFF }
            val lay = Array(2) { ArrayList<Double>() }; val first = Array(2) { ArrayList<Double>() }; val again = Array(2) { ArrayList<Double>() }
            val b = Bitmap.createBitmap(1080, 2000, Bitmap.Config.ARGB_8888); val c = Canvas(b)
            for (round in 0 until 40) for (k in if (round % 2 == 0) listOf(0, 1) else listOf(1, 0)) {
                val p = paint(k == 1); val text = Kit.paragraphs(60).drop(round % 20).take(30).mapIndexed { i, s -> "$round$i " + s.split(" ").shuffled(kotlin.random.Random(round * 100L + i)).joinToString(" ") }
                var a = System.nanoTime(); val l = text.map { s -> StaticLayout.Builder.obtain(s, 0, s.length, p, 960).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build() }; lay[k] += (System.nanoTime() - a) / 1e6
                fun draw() { c.save(); for (x in l) { x.draw(c); c.translate(0f, x.height.toFloat()) }; c.restore() }
                a = System.nanoTime(); draw(); first[k] += (System.nanoTime() - a) / 1e6; a = System.nanoTime(); repeat(5) { draw() }; again[k] += (System.nanoTime() - a) / 5e6
            }
            fun m(l: List<Double>) = l.drop(4).sorted().let { "%.2f".format(java.util.Locale.US, it[it.size / 2]) }
            Kit.log("PACE $f: layout old ${m(lay[0])} new ${m(lay[1])} ms, first draw old ${m(first[0])} new ${m(first[1])}, drawing again old ${m(again[0])} new ${m(again[1])}, first round ${lay[0][0].toInt()}/${lay[1][0].toInt()} and ${first[0][0].toInt()}/${first[1][0].toInt()}")
        }
    }
}
