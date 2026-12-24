package ly.emad.marsam

import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import kotlin.math.min

/** Reading: thirty made-up pages (clean, scanned, photographed) in ten typefaces, scored letter by letter. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class ReadTest {
    private val c = Lab.c
    private class Sum { var bad = 0; var all = 0; var wb = 0; var w = 0; var nb = 0; var n = 0; val ms = ArrayList<Long>() }
    private fun score(o: Sum, want: List<String>, got: List<String>) { val left = got.toMutableList(); for (t in want) { val a = Order.plain(t); val q = left.minByOrNull { Order.distance(Order.plain(it), a) }; val b = q?.let { Order.plain(it) } ?: ""; o.bad += min(Order.distance(b, a), a.length); o.all += a.length; val x = a.split(' ').filter { it.isNotEmpty() }; val y = b.split(' ').toMutableList(); for (k in x) { o.w++; if (!y.remove(k)) o.wb++; if (k.any { it.isDigit() }) { o.n++; if (k !in b.split(' ')) o.nb++ } }; if (q != null) left.remove(q) } }
    @Test fun a_pages() { val T = Lab.json("pages/truth.json"); val by = HashMap<String, Sum>(); val worst = ArrayList<Pair<Double, String>>()
        for (n in T.keys()) { val j = T.getJSONObject(n); val want = j.getJSONArray("lines").let { a -> List(a.length()) { a.getString(it) } }; val s = Source.open(Lab.file("pages/$n"), n); val t0 = System.nanoTime(); val k = Gate.look(c, s.view); assertTrue("$n is a page", k.page); val p = Paper(s, k.quad ?: Core.page(s.view).let { if (it[8] > .3f) it.copyOf(8) else null }); val l = p.read(c).map { it.text }; val ms = (System.nanoTime() - t0) / 1_000_000; val one = Sum(); score(one, want, l); for (o in listOf(by.getOrPut(j.getString("kind")) { Sum() }, by.getOrPut("all") { Sum() })) { score(o, want, l); o.ms += ms }; val e = 100.0 * one.bad / one.all; Lab.log("page", "file", n, "font", j.getString("font"), "cer", Lab.f(e, 2), "lines", "${l.size}/${want.size}", "ms", ms); worst += e to n }
        for ((k, o) in by) Lab.log("read_$k", "cer", Lab.f(100.0 * o.bad / o.all, 2), "wer", Lab.f(100.0 * o.wb / o.w, 2), "numbers", "${o.n - o.nb}/${o.n}", "ms", o.ms.sorted()[o.ms.size / 2]); val (e, n) = worst.maxBy { it.first }; val p = Paper(Source.open(Lab.file("pages/$n"), n), null); Lab.save(p.look(Paper.Tone.COLOR), "worst_page"); Lab.log("worst", "file", n, "cer", Lab.f(e, 2)); assertTrue(100.0 * by["all"]!!.bad / by["all"]!!.all < 3.0) }
    /** A page photographed at an angle comes out straight and evenly lit, in all looks. */
    @Test fun b_flat() { for (n in listOf("pages/02_photo.jpg", "pages/hard_bad_light.jpg", "pages/hard_certificate_table.jpg")) { val s = Source.open(Lab.file(n), n); val q = Core.page(s.view); val p = Paper(s, if (q[8] > .3f) q.copyOf(8) else null); for (t in Paper.Tone.entries) Lab.save(p.look(t), n.substringAfter('/').removeSuffix(".jpg") + "_" + t.name.lowercase()); Lab.log("flat", "file", n, "sure", q[8], "size", "${p.flat.width}x${p.flat.height}", "paper", Lab.f(Gate.paper(p.look(Paper.Tone.COLOR)).toDouble())) } }
    /** With Gemini: a matching answer is taken, a line that says something else is not. */
    @Test fun c_doubtful() { val b = Trial.pages(c)[0].first; val mine = Reader.read(c, b); val s = Lab.Server { _, j -> val t = j.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").let { it.getJSONObject(it.length() - 1).getString("text") }; val ids = Regex("(?m)^(\\d+):").findAll(t).map { it.groupValues[1].toInt() }.toList(); assertEquals(mine.size, ids.size); Lab.good(org.json.JSONObject().put("lines", org.json.JSONArray(ids.map { org.json.JSONObject().put("id", it).put("text", if (it == 2) "كلام آخر لا علاقة له بالسطر إطلاقا" else mine[it - 1].text) })).toString()) }
        val g = Lab.work(s).read(b, Mode.GEMINI, "t"); assertEquals(Mode.GEMINI, g.by); assertEquals(listOf(1), g.value.doubtful); assertEquals(mine[1].text, g.value.lines[1].text); assertTrue(s.keys.all { it == "a-pretend-key" }); assertTrue(s.asked.all { it.first.startsWith("https://generativelanguage.googleapis.com/") && "key" !in it.first }) }
    @Test fun d_stop() { val b = Trial.pages(c)[0].first; var n = 0; val l = Reader.read(c, b, stop = { n++ >= 2 }); assertTrue("${l.size}", l.size <= 2) }
    @Test fun e_empty() { assertEquals(0, Reader.read(c, Lab.scene(1200, 900)).size) }
    /** The reading trial the person runs on the phone. */
    @Test fun f_trial() { val (e, ms) = Trial.reading(c, { i, w, g -> Lab.log("trial_line", "page", i, "want", w, "got", g) }); Lab.log("trial_reading", "cer", Lab.f(e, 2), "ms", ms); assertTrue("$e", e < 3.0) }
}
