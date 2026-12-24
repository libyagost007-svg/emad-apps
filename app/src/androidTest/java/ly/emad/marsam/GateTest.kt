package ly.emad.marsam

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** A page is never edited unseen: every page is recognised, every side road is closed, every way out carries the mark. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class GateTest {
    private val c = Lab.c; private val none = Lab.Server { _, _ -> error("not asked") }
    @Test fun a_everyPageIsSeen() { val missed = ArrayList<String>(); val T = ArrayList<Long>(); val l = Lab.list("pages"); for (n in l) { val s = Source.open(Lab.file(n), n); val t0 = System.nanoTime(); val k = Gate.look(c, s.view); T += (System.nanoTime() - t0) / 1_000_000; if (!k.page) missed += n }; Lab.log("gate_pages", "seen", "${l.size - missed.size}/${l.size}", "missed", missed, "ms", T.sorted()[T.size / 2]); assertEquals(emptyList<String>(), missed) }
    /** Pieces cut out of pages before they reach the app: lines, words, corners, at several sizes. */
    @Test fun b_piecesOfPages() { val r = java.util.Random(3); val T = Lab.json("pages/truth.json"); var n = 0; val missed = ArrayList<String>()
        for (f in T.keys().asSequence().toList().filterIndexed { i, _ -> i % 4 == 0 }) { val b = Lab.pic("pages/$f"); val L = Reader.zones(c, b); for (z in L.shuffled(r).take(4)) { val x = z.box; for ((k, q) in listOf("line" to RectF(x.left - 12, x.top - 12, x.right + 12, x.bottom + 12), "word" to RectF(x.right - x.height() * 3, x.top - 8, x.right + 8, x.bottom + 8), "around" to RectF(x.left - 60, x.top - 150, x.right + 60, x.bottom + 150))) { val R = Rect(q.left.toInt().coerceAtLeast(0), q.top.toInt().coerceAtLeast(0), q.right.toInt().coerceAtMost(b.width), q.bottom.toInt().coerceAtMost(b.height)); if (R.width() < 20 || R.height() < 12) continue; for (up in listOf(1f, 3f)) { val p = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, R.left, R.top, R.width(), R.height()), (R.width() * up).toInt(), (R.height() * up).toInt(), true); n++; if (!Gate.look(c, p).page) { missed += "$f $k x$up ${p.width}x${p.height}"; Lab.save(p, "missed_piece_${missed.size}") } } } } }
        Lab.log("gate_pieces", "seen", "${n - missed.size}/$n", "missed", missed.take(12)); assertEquals(emptyList<String>(), missed) }
    /** How often an ordinary photo is held for a page. Most of these are photos with real writing in them (signs, books, screens). */
    @Test fun c_photos() { val l = Lab.list("photos"); val why = HashMap<String, Int>(); var held = 0; val names = ArrayList<String>(); for (n in l) { val k = Gate.look(c, Lab.pic(n)); if (k.page) { held++; names += n.substringAfter('/').removeSuffix(".jpg"); why.merge(k.why.replace(Regex("\\d+"), "N"), 1, Int::plus) } }; Lab.log("gate_photos", "held", "$held/${l.size}", "why", why, "files", names); assertTrue("$held of ${l.size}", held < l.size * .35) }

    private fun sign(b: Bitmap, t: String, x: Float, y: Float, s: Float, color: Int = Color.WHITE) = Canvas(b).drawText(t, x, y, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = s; this.color = color; typeface = Fonts.of(c, "cairo", true); textAlign = Paint.Align.CENTER; setShadowLayer(3f, 1f, 1f, Color.BLACK) })
    private fun say(f: () -> Unit): String = try { f(); "" } catch (e: Say) { e.s } catch (e: Stopped) { e.s }
    @Test fun d_wipingWriting() { val b = Lab.scene(1600, 1200); sign(b, "تصوير سالم المثال", 1250f, 1120f, 46f); Lab.ball(b, 420f, 700f, 120f); val f = Lab.jpeg(b, "wm.jpg"); val s = Source.open(f, "wm"); val k = Gate.look(c, s.view); assertFalse(k.why, k.page); assertTrue("the owner's name was seen", k.text.isNotEmpty()); val p = Photo(s, k); val w = Lab.work(none)
        // straight over it, half of it, and with a mask so wide that the name is a small part of it
        for ((n, m) in listOf("over" to Pic.blank(1600, 1200).also { Canvas(it).drawRect(1000f, 1060f, 1500f, 1150f, Paint()) }, "half" to Pic.blank(1600, 1200).also { Canvas(it).drawRect(1000f, 1060f, 1250f, 1150f, Paint()) }, "wide" to Lab.disc(1600, 1200, 1200f, 900f, 420f))) { val e = say { w.rebuild(p, m, Mode.PHONE) }; Lab.log("wipe_$n", "share", Lab.f(Gate.textShare(m, k.text).toDouble()), "said", e.isNotEmpty()); assertTrue("$n: $e", "كتابة أو علامة" in e) }
        w.rebuild(p, Lab.disc(1600, 1200, 420f, 700f, 130f), Mode.PHONE); assertEquals(1, w.ran.size) }
    @Test fun e_pagesAreClosed() { for (n in listOf("pages/00_clean.jpg", "pages/hard_card_on_table.jpg", "pages/hard_one_word.jpg")) { val s = Source.open(Lab.file(n), n); val p = Photo(s, Gate.look(c, s.view)); for (m in Mode.entries) { val e = say { Lab.work(none).rebuild(p, Lab.disc(s.view.width, s.view.height, s.view.width / 2f, s.view.height / 2f, 60f), m) }; assertTrue("$n $m: $e", "مستند" in e) }; assertTrue(say { Lab.work(none).tune(p, Mode.PHONE) }.isNotEmpty()); assertTrue(say { Lab.work(none).things(p, Mode.GEMINI) }.isNotEmpty()) }; assertEquals(0, none.asked.size) }

    @Test fun f_everyWayOutIsMarked() { val s = Source.open(Lab.file("pages/00_clean.jpg"), "page"); val p = Paper(s, null); val l = p.read(c); val fix = listOf(Fix(l[3].box, l[3].text, "سطر مصحَّح للتجربة")); for (t in Paper.Tone.entries) { assertTrue(Lab.marked(p.final(t, fix))); assertFalse(Lab.marked(p.final(t, emptyList()))) }
        for (k in listOf("jpg", "png", "pdf")) { val f = p.save(Lab.out, Paper.Tone.COLOR, fix, k); val b = if (k == "pdf") Lab.pdf(f) else android.graphics.BitmapFactory.decodeFile(f.path); if (k == "pdf") { var red = 0; for (y in 0 until b.height) for (x in 0 until b.width step 4) { val q = b.getPixel(x, y); if (Color.red(q) in 180..220 && Color.green(q) in 10..60 && Color.blue(q) in 20..70) red++ }; assertTrue("$k $red", red > b.width / 4 * 8) } else assertTrue(k, Lab.marked(b)); Lab.save(b, "marked_$k"); val (d, _) = Lab.diff(p.look(Paper.Tone.COLOR), p.final(Paper.Tone.COLOR, fix)); assertTrue("$d", d > .5) }
        // no quarter of the page is free of the mark
        val a = p.look(Paper.Tone.COLOR); val z = p.final(Paper.Tone.COLOR, fix); for (i in 0..3) for (j in 0..5) { val R = Rect(a.width * i / 4, a.height * j / 6, a.width * (i + 1) / 4, a.height * (j + 1) / 6); val x = Bitmap.createBitmap(a, R.left, R.top, R.width(), R.height()); val y = Bitmap.createBitmap(z, R.left, R.top, R.width(), R.height()); val q = Lab.px(x).zip(Lab.px(y).asIterable()).count { (u, v) -> u != v }; assertTrue("piece $i $j: $q", q > R.width() * R.height() / 100) } }
    /** A page used as a picture inside a design, with anything over it; and a thing moved over writing in a photo. */
    @Test fun g_layersOverPages() { val f = Lab.file("pages/hard_certificate.jpg"); val base = Layer(what = What.PICTURE, x = 0f, y = 0f, w = 1080f, h = 1528f, file = f.path, page = true); val D = Drawer(c); val plain = Design(w = 1080f, h = 1528f).add(base); assertFalse(Lab.marked(D.final(plain, 1f)))
        for ((n, l) in listOf("words" to Layer(what = What.TEXT, x = 200f, y = 380f, w = 700f, text = "اسم آخر"), "box" to Layer(what = What.SHAPE, x = 200f, y = 380f, w = 700f, h = 90f, color = Color.WHITE), "faint" to Layer(what = What.TEXT, x = 200f, y = 380f, w = 700f, text = "اسم آخر", alpha = .3f), "picture" to Layer(what = What.PICTURE, x = 300f, y = 300f, w = 200f, h = 90f, file = f.path))) { val d = plain.add(l); assertTrue(n, Lab.marked(D.final(d, 1f))); for (k in listOf("jpg", "png")) assertTrue("$n $k", Lab.marked(android.graphics.BitmapFactory.decodeFile(D.save(d, Lab.out, k, 1f).path))); val b = Lab.pdf(D.save(d, Lab.out, "pdf", 1f)); Lab.save(b, "design_$n"); var red = 0; for (y in 0 until b.height) for (x in 0 until b.width step 4) { val q = b.getPixel(x, y); if (Color.red(q) in 180..220 && Color.green(q) in 10..60 && Color.blue(q) in 20..70) red++ }; assertTrue("$n pdf $red", red > 300) }
        assertTrue("saved and opened again", Lab.marked(D.final(Design.of(plain.add(Layer(what = What.TEXT, x = 200f, y = 380f, w = 700f, text = "س")).json()), 1f)))
        val s = Source.open(Lab.jpeg(Lab.scene(1200, 900), "pp.jpg"), "p"); val p = Photo(s, Kind(false, "", listOf(RectF(300f, 300f, 600f, 360f)), null)); val r = RectF(280f, 290f, 620f, 380f); assertTrue(Gate.covers(r, p.text)); p.push(Step(pasted = listOf(r))); for (png in listOf(true, false)) { val v = p.save(Lab.out, png); assertTrue(v.marked); assertTrue(Lab.marked(android.graphics.BitmapFactory.decodeFile(v.file.path))) }; p.push(Step(crop = Rect(200, 200, 700, 500), pasted = listOf(r))); assertTrue("cropped", Lab.marked(android.graphics.BitmapFactory.decodeFile(p.save(Lab.out, false).file.path))) }
    /** A changed page that is saved and opened again is still a page, and still shows its mark. */
    @Test fun h_againAfterSaving() { val s = Source.open(Lab.file("pages/hard_card_close.jpg"), "card"); val k = Gate.look(c, s.view); assertTrue(k.page); val p = Paper(s, k.quad); val l = p.read(c); val f = p.save(Lab.out, Paper.Tone.ORIGINAL, listOf(Fix(l[0].box, l[0].text, "نص")), "jpg"); Lab.save(android.graphics.BitmapFactory.decodeFile(f.path), "card_marked"); assertTrue(Gate.look(c, Source.open(f, "again").view).page) }
}
