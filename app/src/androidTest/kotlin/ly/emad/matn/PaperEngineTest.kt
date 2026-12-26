package ly.emad.matn

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Debug
import ly.emad.matn.fonts.Catalog
import ly.emad.matn.fonts.OwnFontFiles
import ly.emad.matn.fonts.Picked
import ly.emad.matn.model.Face
import ly.emad.matn.paper.Change
import ly.emad.matn.paper.ChangeResult
import ly.emad.matn.paper.CleanDoc
import ly.emad.matn.paper.Exporter
import ly.emad.matn.paper.Flaw
import ly.emad.matn.paper.PageState
import ly.emad.matn.paper.PaperEngine
import ly.emad.matn.paper.PaperState
import ly.emad.matn.paper.PaperStore
import ly.emad.matn.paper.ReadLine
import ly.emad.matn.paper.ReadWord
import ly.emad.matn.paper.Refusal
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters
import java.io.File

/** محرّك الأوراق المصوّرة نفسه على الجهاز، بأوراق مصنوعة لمتجر لا وجود له. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) class PaperEngineTest {
    @get:Rule val watch = Watch()
    private val store = PaperStore(Kit.app); private val fonts = FontFiles.forPaper(Kit.app)
    @Before fun before() { Kit.stop(); Kit.io { Kit.repo.eraseAll() }; store.eraseAll() }
    @After fun after() { store.eraseAll() }
    private fun asset(n: String): File = File(Kit.app.cacheDir, n).also { f -> Kit.ins.context.assets.open(n).use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun save(n: String, b: Bitmap) = File(Kit.out, "$n.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    private class Open(val page: PageState, val flat: Bitmap, val engine: PaperEngine)
    private fun open(name: String, id: Long = 1): Open {
        val n = store.add(id, Uri.fromFile(asset("$name.jpg"))).single(); val src = store.source(id, n); val (q, sure) = PaperEngine.corners(src); Kit.log("PAPER $name corners ${q.map { Kit.fmt("%.2f", it) }} sure ${Kit.fmt("%.2f", sure)}")
        var t = System.nanoTime(); val flat = store.putFlat(id, n, PaperEngine.flatten(src, if (name == "notice") NOTICE else if (sure > .3f) q else PageState.FULL, 0)); val a = ms(t); t = System.nanoTime(); val e = PaperEngine(Kit.app, fonts, flat); val lines = e.read()!!; val r = ms(t); t = System.nanoTime(); val s = e.structure(); Kit.log("SPEED paper $name ${flat.width}×${flat.height}: flat $a ms, read $r ms, structure ${ms(t)} ms, ${lines.sumOf { it.words.size }} words, tables ${s?.tables}, family ${s?.family}, flaws ${PaperEngine.flaws(flat)}")
        return Open(PageState(n, src.width, src.height, q, placed = true, lines = lines, structure = s), flat, e)
    }
    private fun ms(t: Long) = (System.nanoTime() - t) / 1_000_000
    private fun text(l: List<ReadLine>) = CleanDoc.plain(PageState(1, lines = l)).joinToString("\n")
    private fun find(l: List<ReadLine>, w: String): Pair<Int, Int> { for ((i, x) in l.withIndex()) for ((j, y) in x.words.withIndex()) if (y.text.trim('.', '،', ':') == w) return i to j; error("«$w» not read in: " + text(l)) }
    private fun edit(o: Open, name: String, l: List<Pair<String, String>>): PageState { var p = o.page
        for ((a, b) in l) { val (i, w) = find(p.lines!!, a); val m = p.changes[i].orEmpty() + (w to Change(b)); val t = System.nanoTime(); val r = o.engine.change(i, m); check(r is ChangeResult.Done) { "«$a» refused: ${(r as ChangeResult.Refused).why}" }; val d = r.patch.done.first { it.word == w }; Kit.log("SPEED paper change $name «$a» → «$b» ${ms(t)} ms, face ${d.face}, fit ${d.fit}, own ${d.own}"); store.putPatch(1, p.n, i, r.patch, r.image); p = p.copy(changes = p.changes + (i to m), patches = p.patches + (i to r.patch)) }
        return p }
    private fun reread(b: Bitmap): String = PaperEngine(Kit.app, fonts, b).use { text(it.read()!!) }

    /** يغيّر كل كلمة في الورقة، واحدة بعد أخرى. لا يُقبل إلا رفض واحد: كلام أطول من مكانه. */
    private fun everyWord(name: String, atLeast: Int) { val o = open(name); var n = 0; val no = ArrayList<String>(); val t = System.nanoTime()
        o.page.lines!!.forEachIndexed { i, l -> l.words.forEachIndexed { w, x -> if (x.text.count { it in '\u0621'..'\u064A' } >= 3) { n++; val r = o.engine.change(i, mapOf(w to Change(if ("بنغاز" in x.text) "طرابلس" else "بنغازي"))); if (r is ChangeResult.Refused) { no += "${r.why} ${r.detail}"; assertTrue("no word of the paper in «${r.detail}»", r.detail.none { it in '\u0600'..'\u06FF' }); assertEquals("«${x.text}» ${r.detail}", Refusal.NO_ROOM, r.why) } } } }
        Kit.log("CASE every word of $name: $n tried, ${no.size} without room $no, ${ms(t) / maxOf(1, n)} ms each"); assertTrue("$n words", n >= atLeast); assertTrue("$no", no.size <= n / 20); o.engine.close() }
    @Test fun m_every_word_of_a_small_photo_changes() = everyWord("chat", 60)
    @Test fun n_every_word_between_ruled_lines_changes() = everyWord("ruled", 60)
    /** المسار الذي بُلّغ عنه: «بنغازي» واضحة في صورة صغيرة أو في قصاصة. */
    @Test fun o_benghazi_is_changed_and_read_again() { for (name in listOf("chat", "ruled", "heading")) { val o = open(name); val (i, w) = find(o.page.lines!!, "بنغازي"); val r = o.engine.change(i, mapOf(w to Change("طرابلس"))); check(r is ChangeResult.Done) { "$name: ${(r as ChangeResult.Refused).detail}" }; store.putPatch(1, o.page.n, i, r.patch, r.image); val whole = store.whole(1, o.page.copy(changes = mapOf(i to mapOf(w to Change("طرابلس"))), patches = mapOf(i to r.patch)), o.flat); save("paper_fix_$name", whole); val again = reread(whole); Kit.log("CASE $name after the change: fit ${r.patch.done.map { it.fit }}, «طرابلس» read again: ${"طرابلس" in again}"); assertTrue("$name: $again", "طرابلس" in again); o.engine.close(); store.eraseAll() } }
    /** القفل في المحرّك نفسه: لا يفتحه اختيار الكلمة باليد ولا نداء مباشر، ولو كان في الصورة جزء من الوثيقة فقط. */
    /** حبر الكلمة الجديدة كحبر جارتها: الدرجة نفسها والتفاوت نفسه، لا أغمق ولا أملس. */
    @Test fun q_the_new_ink_looks_like_its_neighbour() { val o = open("toner"); val W = o.flat.width; val H = o.flat.height
        class Ink(val level: Double, val spread: Double, val paper: Double)
        fun ink(b: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int, r: Int): Ink? { val x = x0.coerceIn(0, b.width - 1); val y = y0.coerceIn(0, b.height - 1); val w = (x1.coerceIn(0, b.width) - x); val h = (y1.coerceIn(0, b.height) - y); if (w < 8 || h < 8) return null; val px = IntArray(w * h); b.getPixels(px, 0, w, x, y, w, h)
            val g = DoubleArray(px.size) { (Color.red(px[it]) + Color.green(px[it]) + Color.blue(px[it])) / 3.0 }; val q = g.sortedArray(); val paper = q[q.size * 9 / 10]; val half = (paper + q[q.size / 25]) / 2; val v = ArrayList<Double>()
            for (j in r until h - r) for (i in r until w - r) { var all = true; for (dj in -r..r) for (di in -r..r) if (g[(j + dj) * w + i + di] >= half) all = false; if (all) v += g[j * w + i] }
            if (v.size < 80) return null; val m = v.average(); return Ink(m, kotlin.math.sqrt(v.sumOf { (it - m) * (it - m) } / v.size), paper) }
        val level = ArrayList<Double>(); val spread = ArrayList<Double>()
        o.page.lines!!.forEachIndexed { i, l -> val r = (l.height * .03f).toInt().coerceAtLeast(2); fun near(w: Int) = l.words.getOrNull(w)?.takeIf { it.text.length > 2 }?.let { ink(o.flat, minOf(it.p[4], it.p[6]).toInt(), (it.p[5] - l.height * .6f).toInt(), maxOf(it.p[4], it.p[6]).toInt(), (it.p[5] + l.height * .6f).toInt(), r) }
            for (w in l.words.indices) { if (w % 2 == 0 || l.words[w].text.count { it in '\u0621'..'\u064A' } < 3) continue; val a = listOfNotNull(near(w - 1), near(w + 1)); if (a.isEmpty()) continue
                val c = o.engine.change(i, mapOf(w to Change(if ("بنغاز" in l.words[w].text) "طرابلس" else "بنغازي"))) as? ChangeResult.Done ?: continue; val d = c.patch.done.single().box; val n = ink(c.image.composed(o.flat, c.patch.x, c.patch.y), d[0] - c.patch.x - 3, d[1] - c.patch.y - 3, d[2] - c.patch.x + 3, d[3] - c.patch.y + 3, r) ?: continue
                val la = a.map { it.level }.average(); level += (n.level - la) / (n.paper - la) * 100; spread += (n.spread + .3) / (a.map { it.spread }.average() + .3) } }
        if (level.isEmpty()) error("nothing measured"); val lm = level.sorted()[level.size / 2]; val sm = spread.sorted()[spread.size / 2]; Kit.log(Kit.fmt("INK toner ${W}×$H, ${level.size} words: level %.1f%% (worst %.1f), unevenness ×%.2f", lm, level.maxBy { kotlin.math.abs(it) }, sm))
        assertTrue("${level.size} words", level.size >= 8); assertTrue("level $lm", kotlin.math.abs(lm) < 5); assertTrue("too smooth or too rough ×$sm", sm in .6..1.5); val z = edit(o, "toner", listOf("النسيم" to "بنغازي")); save("toner_after", store.whole(1, z, o.flat)); save("toner_before", o.flat); o.engine.close() }
    private fun Bitmap.composed(under: Bitmap, x: Int, y: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b); c.drawBitmap(under, -x.toFloat(), -y.toFloat(), null); c.drawBitmap(this, 0f, 0f, null) }
    private val arabicLines = listOf("متجر النسيم للتجارة العامة", "نفيدكم بأن مخزن المتجر استلم البضاعة كاملة", "يرجى ترتيب موعد الزيارة قبل نهاية الشهر", "تفضلوا بقبول فائق الاحترام والتقدير", "كشف الأصناف المطلوبة للفرع الرئيسي", "التسليم صباح الخميس في شارع البحر")
    private val latinLines = listOf("Naseem General Trading Store", "The warehouse received the goods from Tripoli", "Please arrange the next visit this month", "Kindly send the list of missing items", "Delivery takes place on Thursday morning", "Thank you for choosing our company again")
    /** ورقة بخط معيّن، منعّمة كصورة هاتف. */
    private fun written(code: String, bold: Boolean = false, tf: android.graphics.Typeface = FontFiles.face(Kit.app, Face.of(code)!!, bold), arabic: Boolean = Catalog.of(Face.of(code)!!)?.latin != true): Bitmap {
        val b = Bitmap.createBitmap(1700, 1000, Bitmap.Config.ARGB_8888); b.eraseColor(Color.rgb(236, 234, 226)); val c = android.graphics.Canvas(b); val t = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 58f; color = Color.rgb(34, 34, 40); textAlign = if (arabic) android.graphics.Paint.Align.RIGHT else android.graphics.Paint.Align.LEFT }
        (if (arabic) arabicLines else latinLines).forEachIndexed { i, x -> c.drawText(x, if (arabic) 1600f else 100f, 130f + i * 155, t) }
        val small = Bitmap.createScaledBitmap(b, 1020, 600, true); val f = File(Kit.app.cacheDir, "written.jpg"); f.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 82, it) }; return PaperEngine.flatten(PaperEngine.argb(BitmapFactory.decodeFile(f.path)), PageState.FULL, 0) }
    /** عند لمس كلمة يُعرف خطها من كل خطوط التطبيق، وتُكتب الجديدة به. */
    private fun names(codes: List<String>): Triple<Int, Int, List<String>> { var ok = 0; var n = 0; val wrong = ArrayList<String>()
        for (code in codes) { val f = written(code); val e = PaperEngine(Kit.app, fonts, f); val l = e.read()!!; val words = l.flatMapIndexed { i, x -> x.words.indices.filter { x.words[it].text.length >= 4 && x.words[it].sure > .8f }.map { i to it } }; var first = 0L; var next = 0L; var shown = false
            for ((k, at) in words.filterIndexed { k, _ -> k % maxOf(1, words.size / 5) == 0 }.take(5).withIndex()) { val t = System.nanoTime(); val q = e.fonts(at.first, at.second, 3); if (k == 0) first = ms(t) else next = maxOf(next, ms(t)); n++; val same = q.firstOrNull()?.font == code; if (same) ok++ else wrong += "$code→${q.map { it.font + Kit.fmt(" %.3f", it.fit) }}"
                if (!shown) { shown = true; val r = e.change(at.first, mapOf(at.second to Change(if (Catalog.of(Face.of(code)!!)?.latin == true) "Benghazi" else "بنغازي"))); if (r is ChangeResult.Done) { val d = r.patch.done.single(); assertEquals("written in another font", q.first().font, d.font); val z = f.copy(Bitmap.Config.ARGB_8888, true); android.graphics.Canvas(z).drawBitmap(r.image, r.patch.x.toFloat(), r.patch.y.toFloat(), null); save("font_$code", z) } else Kit.log("FONT $code not changed: ${(r as ChangeResult.Refused).why} ${r.detail}") } }
            Kit.log("FONT $code: ${words.size} words read, first ${first} ms, next up to $next ms"); e.close() }
        return Triple(ok, n, wrong) }
    @Test fun r_names_the_arabic_font_of_the_paper() { val (ok, n, wrong) = names(listOf("amiri", "noto-naskh-arabic", "cairo", "tajawal", "parastoo", "beiruti", "fustat", "noto-sans-arabic", "playpen-sans-arabic", "lalezar", "marhey", "ruqaa")); Kit.log("CASE arabic fonts named: $ok of $n, wrong $wrong"); assertTrue("$ok of $n: $wrong", n >= 45 && ok >= n * .85f) }
    @Test fun s_names_the_english_font_of_the_paper() { val (ok, n, wrong) = names(listOf("tinos", "arimo", "carlito", "roboto", "lora", "montserrat", "oswald", "roboto-mono")); Kit.log("CASE english fonts named: $ok of $n, wrong $wrong"); assertTrue("$ok of $n: $wrong", n >= 30 && ok >= n * .75f) }
    /** ملف أضافه المستخدم يدخل المطابقة، وورقة مقفلة لا يُعرف خطها، وورقة بيضاء بلا نتيجة. */
    @Test fun t_own_files_locked_papers_and_no_ink() { val own = OwnFontFiles.of(Kit.app); Kit.io { own.clear() }; val f = File(Kit.app.cacheDir, "mine.ttf"); Kit.app.assets.open("fonts/katibeh.ttf").use { i -> f.outputStream().use { i.copyTo(it) } }
        val p = Kit.io { own.read(Uri.fromFile(f)) } as Picked.Ready; assertTrue(Kit.io { own.keep(p) }); val with = FontFiles.forPaper(Kit.app); assertEquals(Catalog.all.size + 1, with.arabic.size); assertEquals(p.font.face.code, with.code(with.arabic.size - 1)); assertTrue(with.bytes(with.arabic.size - 1, false)!!.size > 20_000); assertNull(with.bytes(with.arabic.size - 1, true))
        val o = written("katibeh"); PaperEngine(Kit.app, with, o).use { e -> val l = e.read()!!; val i = l.indices.first { l[it].words.size > 2 }; val q = e.fonts(i, 1, 4).map { it.font }; Kit.log("FONT own file: $q"); assertTrue("$q", p.font.face.code in q || "katibeh" in q)
            e.load(l + ReadLine(l[0].q, false, listOf(ReadWord("شهادة", 1f, l[0].words[0].p), ReadWord("ميلاد", 1f, l[0].words[0].p)))); if (e.locked != null) assertTrue(e.fonts(i, 1).isEmpty()) }; Kit.io { own.clear() }
        assertEquals("every family once", Catalog.all.size, (0 until fonts.arabic.size).map { fonts.code(it) }.toSet().size)
        val b = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE); PaperEngine(Kit.app, fonts, b).use { it.read(); assertTrue(it.fonts(0, 0).isEmpty()); assertTrue(it.fonts(-1, 3).isEmpty()) } }
    @Test fun p_the_lock_holds_inside_the_engine() { val o = open("chat"); val l = o.page.lines!!; val (i, w) = find(l, "بنغازي"); assertNull(o.engine.locked); for (t in listOf("شهادة ميلاد", "تاريخ الوفاة", "مكتب السجل المدني", "جواز سفر", "ادفعوا لأمر")) { val words = t.split(" "); val odd = l[0].copy(words = words.mapIndexed { k, x -> l[0].words[0].copy(text = x, p = l[0].words[0].p.mapIndexed { q, v -> if (q % 2 == 0) v - k * 90 else v }) }); val e = PaperEngine(Kit.app, fonts, o.flat); e.load(listOf(odd) + l.drop(1)); assertTrue(t, e.locked != null); val r = e.change(i, mapOf(w to Change("طرابلس"))); assertEquals(t, Refusal.LOCKED, (r as ChangeResult.Refused).why); e.close() }; o.engine.close() }

    @Test fun a_reads_and_changes_a_price_list() {
        val o = open("prices"); val t = text(o.page.lines!!); for (w in listOf("كشف أسعار متجر النسيم", "الصنف", "22.75", "بسمتي", "طحين فاخر", "الخميس من كل أسبوع", "2026/12/31")) assertTrue("$w in $t", w in t)
        assertTrue("table known", CleanDoc.hasTable(o.page.structure))
        val p = edit(o, "prices", listOf("زيتون" to "سمسم", "22.75" to "19.50", "40" to "65", "الخميس" to "الأربعاء", "10%" to "15%")); val whole = store.whole(1, p, o.flat); save("paper_prices_changed", whole); val again = reread(whole); for (w in listOf("سمسم", "19.50", "65", "الأربعاء", "15%")) assertTrue("$w after the change in $again", w in again); for (w in listOf("زيت", "بكر", "قهوة عربية", "طحين فاخر", "الصنف")) assertTrue("$w kept", w in again); if ("48.00" !in again) Kit.log("CASE 48.00 read differently after the change; before: ${"48.00" in t}")
        // خارج صور السطور لا يتغيّر شيء
        val a = IntArray(o.flat.width); val b = IntArray(o.flat.width); for (y in 0 until o.flat.height step 7) { if (p.patches.values.any { y in it.y..(it.y + it.h) }) continue; o.flat.getPixels(a, 0, a.size, 0, y, a.size, 1); whole.getPixels(b, 0, b.size, 0, y, b.size, 1); assertTrue("row $y", a.contentEquals(b)) }
        val t0 = System.nanoTime(); val out = Exporter.page(store, 1, p, o.flat, o.engine, FontFiles.face(Kit.app, Face.PLEX, true)); Kit.log("SPEED paper marks ${ms(t0)} ms"); save("paper_prices_marked", out); assertEquals(o.flat.width, out.width); assertTrue("band under the page", out.height > o.flat.height * 1.03); assertEquals(Color.rgb(196, 30, 44), out.getPixel(20, out.height - 8)); assertTrue("marks on the page", differs(whole, out) > 2000); assertTrue("the words still read", "19.50" in reread(Bitmap.createBitmap(out, 0, 0, whole.width, whole.height))); o.engine.close() }
    private fun differs(a: Bitmap, b: Bitmap): Int { var n = 0; for (y in 0 until a.height step 3) for (x in 0 until a.width step 3) if (a.getPixel(x, y) != b.getPixel(x, y)) n++; return n }

    @Test fun b_reads_and_changes_a_bent_notice() { val o = open("notice"); val p = edit(o, "notice", listOf("السبت" to "الاثنين", "2027/01/16" to "2027/01/25", "5:30" to "6:15", "15%" to "30%")); val whole = store.whole(1, p, o.flat); save("paper_notice_changed", whole); val again = reread(whole); for (w in listOf("الاثنين", "2027/01/25", "6:15")) assertTrue("$w in $again", w in again)
        val blocks = CleanDoc.blocks(o.page, { 1 }); Kit.log("CASE clean notice: " + blocks.joinToString(" / ") { "${it.style.look}:${it.text}" }); assertTrue(blocks.any { "افتتاح الفرع الجديد" in it.text }); save("paper_notice_marked", Exporter.page(store, 1, p, o.flat, o.engine, FontFiles.face(Kit.app, Face.PLEX, true))); o.engine.close() }
    @Test fun c_dark_paper_is_known_and_still_changes() { val o = open("letter"); assertTrue("dark", Flaw.DARK in PaperEngine.flaws(o.flat)); val p = edit(o, "letter", listOf("48213" to "48321", "الأول" to "الثاني")); val whole = store.whole(1, p, o.flat); save("paper_letter_changed", whole); assertTrue("48321" in reread(whole)); save("paper_letter_marked", Exporter.page(store, 1, p, o.flat, o.engine, FontFiles.face(Kit.app, Face.PLEX, true))); o.engine.close() }
    @Test fun d_reopened_page_gives_the_same_change() { val o = open("prices"); val (i, w) = find(o.page.lines!!, "22.75"); val a = o.engine.change(i, mapOf(w to Change("19.50"))) as ChangeResult.Done; o.engine.close(); store.save(1, o.page); val p = store.load(1, o.page.n); assertEquals(o.page, p); PaperEngine(Kit.app, fonts, store.flat(1, p.n)!!).use { e -> e.load(p.lines!!); val b = e.change(i, mapOf(w to Change("19.50"))) as ChangeResult.Done; /* المواضع تُحفظ بخانتين بعد الفاصلة، فتختلف درجة المطابقة في خانتها الثالثة وحدها */ val same = { p: ly.emad.matn.paper.LinePatch -> p.copy(done = p.done.map { it.copy(fit = 0f) }) }; assertEquals(same(a.patch), same(b.patch)); assertEquals(a.patch.done[0].fit, b.patch.done[0].fit, .005f); var most = 0; for (y in 0 until a.image.height) for (x in 0 until a.image.width) { val c = a.image.getPixel(x, y); val d = b.image.getPixel(x, y); most = maxOf(most, kotlin.math.abs(Color.red(c) - Color.red(d))) }; Kit.log("CASE reopened: at most $most grey levels apart"); assertTrue("same picture", most <= 24) } }
    @Test fun e_refuses_what_cannot_be_done() { val o = open("prices"); val (i, w) = find(o.page.lines!!, "الخميس"); val long = o.engine.change(i, mapOf(w to Change("الخميس والجمعة والسبت والأحد والاثنين والثلاثاء والأربعاء من كل أسبوع ما عدا العطل الرسمية"))); assertEquals(Refusal.NO_ROOM, (long as ChangeResult.Refused).why); val odd = o.engine.change(i, mapOf(w to Change("漢字"))); assertEquals(Refusal.NO_LETTER, (odd as ChangeResult.Refused).why); assertTrue(o.engine.change(i, mapOf(w to Change("الجمعة"))) is ChangeResult.Done); o.engine.close() }
    @Test fun f_tuning_and_deleting() { val o = open("prices"); val (i, w) = find(o.page.lines!!, "الخميس"); val a = o.engine.change(i, mapOf(w to Change("الجمعة"))) as ChangeResult.Done; for (c in listOf(Change("الجمعة", weight = 3), Change("الجمعة", ink = -3), Change("الجمعة", size = 2), Change("الجمعة", up = 2))) { val b = o.engine.change(i, mapOf(w to c)) as ChangeResult.Done; assertTrue("$c changes the picture", !a.image.sameAs(b.image)) }
        val d = o.engine.change(i, mapOf(w to Change(""))) as ChangeResult.Done; val whole = store.whole(1, o.page.copy(patches = mapOf(i to d.patch)).also { store.putPatch(1, it.n, i, d.patch, d.image) }, o.flat); assertTrue("deleted", "الخميس" !in reread(whole)); o.engine.close() }
    @Test fun g_stops_when_asked() { val n = store.add(1, Uri.fromFile(asset("prices.jpg"))).single(); val e = PaperEngine(Kit.app, fonts, store.source(1, n)); var calls = 0; assertNull(e.read(stop = { ++calls > 2 })); assertTrue(e.read()!!.isNotEmpty()); e.close() }
    @Test fun h_pdf_pages_come_one_by_one() { val b = BitmapFactory.decodeFile(asset("prices.jpg").path); fun pdf(n: Int) = File(Kit.app.cacheDir, "t$n.pdf").also { f -> val d = PdfDocument(); repeat(n) { val p = d.startPage(PdfDocument.PageInfo.Builder(595, 793, it + 1).create()); if (it < 2) p.canvas.drawBitmap(b, null, android.graphics.Rect(0, 0, 595, 793), null); d.finishPage(p) }; f.outputStream().use { d.writeTo(it) }; d.close() }
        val seen = ArrayList<Pair<Int, Int>>(); assertEquals(3, store.add(1, Uri.fromFile(pdf(3))) { x, y -> seen += x to y }.size); assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), seen); assertEquals(PaperState(3, listOf(1, 2, 3)), store.state(1)); assertTrue(store.load(1, 2).placed); assertEquals("no more than 30 pages", 30, store.add(2, Uri.fromFile(pdf(34))).size); store.removePage(1, 2); assertEquals(listOf(1, 3), store.state(1).order) }
    @Test fun i_bad_files_leave_nothing_behind() { val f = File(Kit.app.cacheDir, "bad.jpg").also { it.writeText("ليست صورة") }; assertTrue(runCatching { store.add(5, Uri.fromFile(f)) }.exceptionOrNull() is ly.emad.matn.paper.NotAPicture); assertTrue(store.state(5).order.isEmpty()); val g = File(Kit.app.cacheDir, "bad.pdf").also { it.writeText("%PDF-1.4 broken") }; assertTrue(runCatching { store.add(5, Uri.fromFile(g)) }.exceptionOrNull() is ly.emad.matn.paper.NotAPicture) }
    @Test fun j_copy_erase_and_no_room_on_the_phone() { val n = store.add(1, Uri.fromFile(asset("prices.jpg"))).single(); store.copy(1, 2); assertEquals(store.state(1), store.state(2)); store.erase(1); assertTrue(store.state(1).order.isEmpty()); val d = File(store.dir(2), "$n"); val before = store.load(2, n); d.setWritable(false); try { assertTrue("a full phone is told", runCatching { store.save(2, before.copy(turn = 1)) }.isFailure); assertEquals("what was saved stays", before, store.load(2, n)) } finally { d.setWritable(true) } }
    @Test fun k_memory_comes_back() { fun used(): Long { repeat(3) { Runtime.getRuntime().gc(); System.runFinalization(); Thread.sleep(200) }; return Debug.getNativeHeapAllocatedSize() / 1048576 }; open("prices").engine.close(); val a = used(); repeat(3) { i -> val o = open("prices", 10L + i); val (l, w) = find(o.page.lines!!, "22.75"); o.engine.change(l, mapOf(w to Change("19.50"))); o.engine.close(); o.flat.recycle() }; val b = used(); val m = Debug.MemoryInfo(); Debug.getMemoryInfo(m); Kit.log("SPEED paper native memory after closing $a MB, after three more $b MB, whole app ${m.totalPss / 1024} MB"); assertTrue("leaks: $a → $b", b - a < 24) }
    @Test fun l_blank_page_reads_nothing() { val b = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE); PaperEngine(Kit.app, fonts, b).use { assertTrue(it.read()!!.isEmpty()); it.structure() }; val thin = Bitmap.createBitmap(2400, 12, Bitmap.Config.ARGB_8888); thin.eraseColor(Color.GRAY); PaperEngine.corners(thin); PaperEngine(Kit.app, fonts, thin).use { it.read(); it.structure() } }
    companion object { /** زوايا الإعلان كما يضعها المستخدم بإصبعه. */ val NOTICE = listOf(.0742f, .064f, .9362f, .0774f, .8987f, .9038f, .0946f, .9167f) }
}
