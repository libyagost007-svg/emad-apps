package ly.emad.matn

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.text.StaticLayout
import android.text.TextPaint
import androidx.test.ext.junit.runners.AndroidJUnit4
import ly.emad.matn.Kit.app
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.log
import ly.emad.matn.Kit.ui
import ly.emad.matn.editor.EditorEngine
import ly.emad.matn.fonts.Catalog
import ly.emad.matn.fonts.OwnFontFiles
import ly.emad.matn.fonts.Picked
import ly.emad.matn.model.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** كل خط في القائمة يُفتح ويُرسم، ولكل لغة خطها، وملفات المستخدم. */
@RunWith(AndroidJUnit4::class)
class FontTest {
    @get:org.junit.Rule val watch = Watch()
    private val own = OwnFontFiles.of(app); private var ids = 0L
    @Before @After fun fresh() { io { own.clear() } }
    private fun engine(t: String, w: Int = 900): EditorEngine { val e = EditorEngine(t.split("\n").mapIndexed { i, x -> Block(++ids, (i + 1) * 1000L, x) }, { ++ids }); e.style(FontFiles.forDocument(app, own.revision.value), 48f, Color.BLACK, 16, 40, 200); e.resize(w, 1500); return e }
    private fun paint(t: Typeface, size: Float = 100f) = TextPaint(1).apply { textSize = size; typeface = t }
    private fun ink(t: Typeface, s: String): Pair<Int, Int> { val b = Bitmap.createBitmap(1200, 400, Bitmap.Config.ARGB_8888); Canvas(b).drawText(s, 60f, 240f, paint(t)); val px = IntArray(1200 * 400); b.getPixels(px, 0, 1200, 0, 0, 1200, 400); for (i in px.indices) px[i] = Color.alpha(px[i]); return px.count { it > 120 } to px.contentHashCode() }
    private fun copy(asset: String, name: String): Uri { val f = File(Kit.app.cacheDir, name); app.assets.open(asset).use { i -> f.outputStream().use { i.copyTo(it) } }; return Uri.fromFile(f) }

    @Test fun a_everyFontOpensAndDrawsItsOwnShapes() {
        val seen = HashMap<Int, String>(); var slow = 0.0; val bad = ArrayList<String>()
        for (f in Catalog.all) { val t0 = System.nanoTime(); val n = FontFiles.face(app, f.face, false); val ms = (System.nanoTime() - t0) / 1e6; slow = maxOf(slow, ms); val b = FontFiles.face(app, f.face, true)
            val word = if (f.latin) "Handgloves" else "بنغازي حفظ"; val a = ink(n, word); val z = ink(b, word); if (a.first < 800) bad += "${f.face} draws nothing"; seen.put(a.second, f.face.code)?.takeIf { f.face.code != "cascadia-mono" || it != "cascadia-code" }?.let { bad += "${f.face} looks like $it" }
            // خطوط العناوين وزنها واحد ثقيل، فالتثخين فيها قليل
            if (z.first < a.first * 1.01) bad += "${f.face} bold ${z.first} of ${a.first}"
            val p = Paint().apply { typeface = n }; val need = if (f.latin) "ABCXYZabcxyz0123456789.,:%()" else "ابتثجحخدذرزسشصضطظعغفقكلمنهويةىءأإآؤئ0123456789"; need.filter { !p.hasGlyph(it.toString()) }.let { if (it.isNotEmpty()) bad += "${f.face} lacks $it" } }
        log(Kit.fmt("FONT %d families open, slowest %.0f ms", Catalog.all.size, slow)); assertEquals(112, Catalog.all.size); assertEquals(49, Catalog.arabic.size); assertTrue("$bad", bad.isEmpty())
    }
    /** ورقة واحدة فيها كل الخطوط، لتُرى بالعين. */
    @Test fun b_sheetsOfAllFonts() { for ((name, list) in listOf("fonts_ar" to Catalog.arabic, "fonts_en" to Catalog.latin)) {
        val b = Bitmap.createBitmap(1500, (list.size + 2) / 3 * 100, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.WHITE); val small = Paint(1).apply { textSize = 18f; color = 0xFFA33A3A.toInt() }
        list.forEachIndexed { i, f -> val x = i % 3 * 500f; val y = i / 3 * 100f; for (k in 0..1) c.drawText(if (f.latin) "Benghazi 26%" else "أحوال بنغازي 26%", x + 10 + k * 245, y + 52, paint(FontFiles.face(app, f.face, k == 1), 30f)); c.drawText(f.face.code, x + 10, y + 92, small) }
        File(Kit.out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } } }
    /** لا يُقص حرف ولا نقطة في أي خط: ما يخرج عن سطره يُرسم في الفراغ بين السطور. */
    @Test fun c_noFontCutsItsLetters() { val bad = ArrayList<String>()
        for (f in Catalog.all) for (bold in listOf(false, true)) for (t in if (f.latin) listOf("Ägjp Éq") else listOf("أإآ لأُلُّ ـًّ", "اللَّهُ إِنَّ ٱلْحَمْدَ", "يَحْيَى ؤئء")) {
            val l = StaticLayout.Builder.obtain(t, 0, t.length, paint(FontFiles.face(app, f.face, bold)), 1500).setIncludePad(true).setUseLineSpacingFromFallbacks(true).build(); val b = Bitmap.createBitmap(1500, l.height + 400, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.translate(0f, 200f); l.draw(c)
            val row = IntArray(1500); var over = 0; for (y in 0 until b.height) { b.getPixels(row, 0, 1500, 0, y, 1500, 1); if (row.any { Color.alpha(it) > 60 }) over = maxOf(over, 200 - y, y - 200 - l.height + 1) }
            if (over > 35) bad += "${f.face}${if (bold) " bold" else ""} «$t» $over"; if (over > 0) log("FONT ${f.face} ${if (bold) "bold " else ""}outside its line $over of 100, line ${l.height}"); assertTrue("${f.face} «$t» $over", over <= 80); b.recycle() }
        log("FONT over the usual 35: ${bad.size} $bad") }
    @Test fun d_arabicAndEnglishEachTakeTheirFont() = ui {
        val t = "نسبة 87% في report v2.1 يوم"; val e = engine(t); val w0 = { a: String, b: String -> val l = e.lay(0).layout!!; abs(l.getPrimaryHorizontal(t.indexOf(a)) - l.getPrimaryHorizontal(t.indexOf(b))) }; val word = { val l = e.lay(0).layout!!; val i = t.indexOf("report"); abs(l.getPrimaryHorizontal(i + 5) - l.getPrimaryHorizontal(i + 1)) }
        val arabic = w0("نسبة", "في"); val tinos = Face.of("tinos")!!; val lato = Face.of("lato")!!; e.selectAll(); e.format { it.copy(latin = tinos) }; assertEquals("Arabic moved", arabic, w0("نسبة", "في"), 1f); assertEquals("the English word is not in Tinos", paint(FontFiles.face(app, tinos, false), 48f).measureText("epor"), word(), 2f)
        assertTrue(e.current().sameLatin); assertSame(tinos, e.current().fmt.latin); assertNull(e.current().fmt.face); e.format { it.copy(face = Face.CAIRO) }; assertEquals("English moved with the Arabic font", paint(FontFiles.face(app, tinos, false), 48f).measureText("epor"), word(), 2f); assertNotEquals(arabic, w0("نسبة", "في"), .5f)
        e.format { it.copy(latin = lato) }; assertEquals(paint(FontFiles.face(app, lato, false), 48f).measureText("epor"), word(), 2f); e.format { it.copy(latin = null) }; assertEquals("automatic does not follow the Arabic font", paint(FontFiles.face(app, Face.CAIRO, false), 48f).measureText("epor"), word(), 2f)
        repeat(4) { e.undo() }; assertTrue(e.runsOf(0, t.length).plain); assertEquals(arabic, w0("نسبة", "في"), .5f)
        // جزء من التحديد بخط آخر
        e.select(0, 6); e.format { it.copy(latin = tinos) }; e.selectAll(); assertFalse(e.current().sameLatin); assertTrue(e.current().sameFace)
    }
    /** المؤشر واللمس يتفقان، والحروف العربية تبقى متصلة، والسطور لا تخرج عن عرضها مع خطين. */
    @Test fun e_twoFontsKeepLinesCaretAndJoining() = ui {
        val t = "بلغت نسبة الإنجاز 87.5% في report v2.1 حتى تاريخ 2026/12/24، وسُلّم الملف final إلى مدير المشروع. ".repeat(6); val r = java.util.Random(3); var wrong = 0; var n = 0
        for (f in listOf("gulzar", "el-messiri", "noto-nastaliq-urdu", "lalezar", "cascadia-code")) for (l in listOf("great-vibes", "courier-prime", "anton")) { val e = engine(t); e.selectAll(); e.format { it.copy(face = Face.of(f), latin = Face.of(l)) }; e.align(Align.JUSTIFY); val y = e.lay(0).layout!!
            for (k in 0 until y.lineCount - 1) assertTrue("$f with $l line $k ${y.getLineMax(k)}", abs(900 - y.getLineMax(k)) <= 3f); for (k in 1 until y.lineCount) assertTrue(y.getLineTop(k) > y.getLineTop(k - 1))
            repeat(60) { val o = r.nextInt(t.length); val c = e.caretAt(o)!!; if (c.top >= 0 && c.bottom <= e.height) { n++; val q = e.caretAt(e.offsetAt(c.x, (c.top + c.bottom) / 2))!!; if (abs(q.x - c.x) > 4 || abs(q.top - c.top) > 4) wrong++ } } }
        log("FONT two fonts: $n taps, wrong $wrong"); assertTrue("$wrong of $n", wrong <= n / 25)
    }
    @Test fun f_openingAndTypingStayFast() = ui {
        val e = engine(Kit.paragraphs(1100).joinToString("\n")); fun ms(f: () -> Unit): Double { val t = System.nanoTime(); f(); return (System.nanoTime() - t) / 1e6 }
        e.selectAll(); val a = ms { e.format { it.copy(face = Face.of("tajawal"), latin = Face.of("lato")) } }; e.select(60_000); val c = ly.emad.matn.editor.EditorConnection(android.view.View(app), e, ly.emad.matn.editor.Clips(app, e)) { _, _ -> }
        val typed = (0 until 60).map { ms { c.commitText(if (it % 2 == 0) "ك" else "k", 1); e.scrollBy(0f); e.current() } }.sorted(); val find = ms { e.ownFaces() }
        log(Kit.fmt("FONT 100 pages: two fonts on all %.0f ms, a letter %.1f (max %.1f), looking for own fonts %.1f", a, typed[30], typed.last(), find)); assertTrue(a < 1500); assertTrue("${typed[30]}", typed[30] < 30); assertTrue(find < 60)
    }

    @Test fun g_aFontFileFromThePhone() {
        val u = copy("fonts/lalezar.ttf", "خط العناوين.ttf"); val p = io { own.read(u) } as Picked.Ready; assertEquals("Lalezar", p.font.name); assertTrue(p.font.arabic && p.font.latin && !p.font.bold); assertEquals("خط العناوين.ttf", p.fileName); assertTrue("added before he said so", own.here.isEmpty()); assertNull(own.file(p.font.face))
        assertTrue(io { own.keep(p) }); assertEquals(1, own.here.size); val f = p.font.face; assertTrue(f.own); assertNotNull(own.file(f)); assertEquals("not its shapes", ink(FontFiles.face(app, Face.of("lalezar")!!, false), "بنغازي").second, ink(FontFiles.face(app, f, false), "بنغازي").second); assertTrue(own.bytes() > 50_000)
        val again = io { own.read(copy("fonts/lalezar.ttf", "نسخة.ttf")) } as Picked.No; assertEquals(Picked.Why.SAME, again.why); assertEquals("Lalezar", again.name)
        // الحذف يُبقي الاسم، والنص يظهر بأميري، والملف نفسه يعيد الشكل بالرمز نفسه
        val id = io { Kit.make("بخطي", listOf("بنغازي", "بلا خط")) }; val body = io { Kit.repo.load(id)!!.blocks }; io { Kit.repo.save(DocumentChange(id, 2, listOf(body[0].copy(runs = Runs.of(body[0].runs.length, Fmt(face = f)))), emptyList(), "بخطي", "", 3, 15, 0, false)) }
        assertEquals(1, io { Kit.repo.countWithFont(f) }); assertEquals(0, io { Kit.repo.countWithFont(Face.of("tajawal")!!) }); io { own.remove(f) }; assertTrue(own.here.isEmpty()); assertEquals("Lalezar", own.of(f)!!.name); assertNull(own.file(f)); assertEquals(ink(FontFiles.face(app, Face.AMIRI, false), "بنغازي").second, ink(FontFiles.face(app, f, false), "بنغازي").second)
        assertEquals("the document lost the font name", f, io { Kit.repo.load(id)!!.blocks[0].runs.at(0).face }); val back = io { own.read(u) } as Picked.Ready; assertSame(f, back.font.face); assertTrue(io { own.keep(back) }); assertNotNull(own.file(f)); assertEquals(1, own.all.value.size)
    }
    @Test fun h_filesThatAreNotFonts() {
        fun give(name: String, b: ByteArray): Picked { val f = File(app.cacheDir, name); f.writeBytes(b); return io { own.read(Uri.fromFile(f)) } }; fun why(name: String, b: ByteArray) = (give(name, b) as Picked.No).why
        val ok = app.assets.open("fonts/lato.ttf").use { it.readBytes() }
        assertEquals(Picked.Why.EMPTY, why("empty.ttf", ByteArray(0))); assertEquals(Picked.Why.TYPE, why("photo.ttf", ByteArray(5000) { 9 })); assertEquals(Picked.Why.TYPE, why("a.zip", "PK\u0003\u0004".toByteArray() + ByteArray(300))); assertEquals(Picked.Why.DAMAGED, why("half.ttf", ok.copyOf(ok.size / 2))); assertEquals(Picked.Why.BIG, why("big.ttf", ByteArray(31 * 1024 * 1024)))
        assertEquals(Picked.Why.READ, (io { own.read(Uri.fromFile(File(app.cacheDir, "nothing.ttf"))) } as Picked.No).why); assertTrue(own.all.value.isEmpty()); File(app.cacheDir, "big.ttf").delete()
        val l = give("lato.ttf", ok) as Picked.Ready; assertTrue(l.font.latin && !l.font.arabic); own.drop(l); assertTrue("left behind", File(app.cacheDir, "font-in").listFiles().orEmpty().isEmpty())
        // ألف ملف عشوائي الخلل: يُرفض أو يُفتح، والتطبيق باقٍ
        val r = java.util.Random(11); var opened = 0; repeat(250) { val b = ok.clone(); repeat(1 + r.nextInt(30)) { b[r.nextInt(b.size)] = r.nextInt(256).toByte() }; val p = give("hurt.ttf", b); if (p is Picked.Ready) { opened++; FontFiles.trial(app, p.file)?.let { t -> ink(t, "Handgloves بنغازي") }; own.drop(p) } }; log("FONT hurt files that still opened: $opened of 250")
    }
    @Test fun i_unknownNamesNeverStopADocument() = ui {
        val e = engine("نص text"); e.selectAll(); e.format { it.copy(face = Face.of("u-0123456789abcdef"), latin = Face.of("from-a-later-version")) }; assertNotNull(e.lay(0).layout); assertEquals(setOf(Face.of("u-0123456789abcdef")), e.ownFaces()); assertEquals("from-a-later-version", e.runsOf(0, 7).at(5).latin!!.code)
    }
}
