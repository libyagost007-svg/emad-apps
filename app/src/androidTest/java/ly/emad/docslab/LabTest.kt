package ly.emad.docslab

import android.content.*
import android.graphics.*
import android.os.*
import android.text.*
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.*
import kotlinx.coroutines.runBlocking
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

@RunWith(AndroidJUnit4::class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
class LabTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val out = c.getExternalFilesDir(null)!!; private val dev = UiDevice.getInstance(ins)
    private val corpus = File("/data/local/tmp/docslab")
    private fun log(s: String) { File(out, "log.txt").appendText("api${Build.VERSION.SDK_INT} $s\n") }
    private fun shot(n: String) { dev.waitForIdle(1500); val b = ins.uiAutomation.takeScreenshot() ?: return; File(out, "$n-${Build.VERSION.SDK_INT}.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
    private fun <T> ui(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    private fun open(kind: String, pages: Int): LabActivity {
        LabActivity.now?.let { a -> ui { a.finish() }; Thread.sleep(400) }; LabActivity.now = null; LabActivity.insert = null
        c.startActivity(Intent(c, LabActivity::class.java).putExtra("kind", kind).putExtra("pages", pages).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val t = SystemClock.uptimeMillis(); while ((LabActivity.now == null || LabActivity.insert == null) && SystemClock.uptimeMillis() - t < 60000) Thread.sleep(30)
        ins.waitForIdleSync(); Thread.sleep(800); return LabActivity.now!!
    }

    private fun typing(kind: String, pages: Int) {
        val a = open(kind, pages); val fr = LinkedBlockingQueue<Long>(); val h = HandlerThread("m").apply { start() }
        val l = Window.OnFrameMetricsAvailableListener { _, m, _ -> val f = FrameMetrics(m); fr += f.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) + f.getMetric(FrameMetrics.ANIMATION_DURATION) + f.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) + f.getMetric(FrameMetrics.DRAW_DURATION) }
        ui { a.window.addOnFrameMetricsAvailableListener(l, Handler(h.looper)) }; Thread.sleep(500)
        val r = ArrayList<Double>(); val txt = "كتابة سريعة في وسط المستند "
        val n = if (pages >= 100) 24 else 40
        for (i in 0 until n) { fr.clear(); val e = ui { val t0 = System.nanoTime(); LabActivity.insert!!(txt[i % txt.length].toString()); System.nanoTime() - t0 }; var s = e; fr.poll(3, TimeUnit.SECONDS)?.let { s += it }; Thread.sleep(35); r += s / 1e6 }
        r.sort(); val mi = Debug.MemoryInfo(); Debug.getMemoryInfo(mi)
        log("TYPE kind=$kind pages=$pages median=%.1fms p90=%.1fms max=%.1fms pss=%dMB".format(java.util.Locale.US, r[n / 2], r[n * 9 / 10], r.last(), mi.totalPss / 1024))
        if (pages == 5) shot("type_$kind"); ui { a.window.removeOnFrameMetricsAvailableListener(l) }; h.quitSafely()
    }
    @Test fun a1_typing_ed() { for (p in listOf(1, 1, 5, 25, 100)) typing("ed", p) }
    @Test fun a2_typing_field5() { for (p in listOf(1, 1, 5, 25)) typing("field", p) }
    @Test fun a3_typing_field100() { typing("field", 100) }
    @Test fun a4_typing_edit() { for (p in listOf(1, 1, 5, 25, 100)) typing("edit", p) }
    @Test fun a5_typing_blocks() { for (p in listOf(1, 1, 5, 25, 100)) typing("blocks", p) }

    /** الكيبورد: تركيب عربي، حذف، دمج فقرات، تحديد عبر الفقرات والجدول والصورة، والكتابة في خلية. */
    @Test fun b1_ime() {
        open("table", 1); val ed = LabActivity.ed!!; ui { LabActivity.focus!!() }; Thread.sleep(2500)
        val ic = lastIc(); log("IME session=${ic != null} keyboardShown=${dev.executeShellCommand("dumpsys input_method").contains("mInputShown=true")}")
        ic!!; val n0 = ed.pars.size
        ui { ic.setSelection(0, 0); ic.setComposingText("مر", 1); ic.setComposingText("مرح", 1); ic.setComposingText("مرحبا", 1); ic.commitText("مرحبا ", 1) }
        log("IME compose ok=${ed.text.startsWith("مرحبا ")} composingLeft=${android.view.inputmethod.BaseInputConnection.getComposingSpanStart(ed.text)}")
        ui { ic.deleteSurroundingText(2, 0) }; log("IME delete ok=${ed.text.startsWith("مرحب") && !ed.text.startsWith("مرحبا")} head=«${ed.text.take(14)}» calls=${ic.log.takeLast(12)}")
        ui { ic.commitText("\n", 1) }; val n1 = ed.pars.size; ui { key(ed, android.view.KeyEvent(0, android.view.KeyEvent.KEYCODE_DEL)) }
        log("IME enter+backspace paragraphs $n0 -> $n1 -> ${ed.pars.size} sum=${ed.pars.sumOf { it.len }} text=${ed.text.length}")
        ui { ed.relaid = 0; ic.commitText("ا", 1) }; Thread.sleep(300); log("IME relaid after one letter=${ed.relaid} of ${ed.pars.size}")
        ui { Selection.setSelection(ed.text, 5, ed.text.length); ed.version.intValue++ }; Thread.sleep(300); shot("select_across")
        val copied = ed.text.substring(5); log("SELECT across paragraphs, table, picture: ${copied.count { it == '\n' }} breaks, objects=${copied.count { it == OBJ }}")
        // خلية جدول
        ui { var y = 0; for (p in ed.pars) { if (p.st.obj is Table) break; y += p.h }; ed.tap(980f * 0.5f, y + 20f); }
        ui { lastIc()!!.commitText(" نص طويل داخل الخلية يلتف على أكثر من سطر", 1); lastIc()!!.setComposingText("جاري", 1) }; Thread.sleep(400); shot("cell")
        val t = ed.pars.first { it.st.obj is Table }.st.obj as Table; log("CELL typed=${t.cells.any { it.text.contains("داخل الخلية") }} composing=${t.cells.any { it.text.endsWith("جاري") }} calls=${lastIc()!!.log.size}")
    }
    @Test fun b12_real_keyboard() {
        val pkg = dev.executeShellCommand("ime list -a -s").lines().firstOrNull { it.contains("midad") }; if (pkg == null) { log("MIDAD not installed"); return }
        dev.executeShellCommand("ime enable $pkg"); dev.executeShellCommand("ime set $pkg"); Thread.sleep(5000); log("MIDAD default=" + dev.executeShellCommand("settings get secure default_input_method").trim())
        val w = dev.displayWidth; val h = dev.displayHeight
        for (kind in listOf("edit", "ed", "field", "ed")) { open(kind, 0); Thread.sleep(1500); dev.click(w / 2, h / 4); Thread.sleep(1500); ui { LabActivity.focus!!() }; Thread.sleep(5000)
            val im = dev.executeShellCommand("dumpsys input_method"); log("MIDAD $kind shown=${im.contains("mInputShown=true")} ${Regex("m(InputShown|WindowVisible|DecorViewVisible|IsInputViewShown|ImeWindowVis|CurId|ServedView|CurMethodId|ShowRequested)=\\S+").findAll(im).map { it.value }.distinct().take(12).joinToString(" ")}"); shot("mk_${kind}")
            for (x in listOf(.75, .55, .35)) { dev.click((w * x).toInt(), (h * .77).toInt()); Thread.sleep(250) }; Thread.sleep(700)
            log("MIDAD $kind typed «${ui { when (kind) { "edit" -> LabActivity.edit!!.text.toString(); "field" -> LabActivity.state!!.text.toString(); else -> LabActivity.ed!!.text.toString() } }}»"); shot("mk2_${kind}") }
        dev.executeShellCommand("logcat -d -t 4000").lines().filter { it.contains("midad", true) || it.contains("InputMethod") || it.contains("AndroidRuntime") }.takeLast(80).let { File(out, "midadlog.txt").writeText(it.joinToString("\n")) }
    }
    /** حذف واستبدال عشوائي: طول الفقرات لازم يساوي النص، والتخطيط لازم يساوي تخطيطًا من الصفر. */
    @Test fun b2_fuzz() {
        val tp = TextPaint().apply { textSize = 40f; typeface = c.resources.getFont(R.font.tajawal) }; val r = java.util.Random(9); var bad = 0; var why = ""
        ui { repeat(20) { val e = Ed(SpannableStringBuilder(Gen.pages(1).joinToString("\n")), tp); e.width(900)
            repeat(150) { val a = r.nextInt(e.text.length + 1); val b = minOf(e.text.length, a + r.nextInt(80)); val s = when (r.nextInt(5)) { 0 -> "\n"; 1 -> ""; 2 -> "سطر\nثاني\n"; 3 -> "abc 12"; else -> "كلمة" }; e.text.replace(a, b, s); e.lay()
                val parts = e.text.split("\n"); if (e.pars.sumOf { it.len } != e.text.length || e.pars.size != parts.size) { bad++; if (why.isEmpty()) why = "a=$a b=$b s=${s.length} pars=${e.pars.size}/${parts.size} sum=${e.pars.sumOf { it.len }}/${e.text.length}" } }
            val h = e.total(); val f = Ed(SpannableStringBuilder(e.text.toString()), tp).apply { width(900) }; if (f.total() != h) { bad++; if (why.isEmpty()) why = "height $h ${f.total()}" } } }
        log("FUZZ 3000 edits, wrong=$bad $why")
    }
    /** الضبط على الجهتين: مكان المؤشر مقابل مكان الحبر. */
    @Test fun b3_justify() {
        for (font in listOf("amiri.ttf", "cairo.ttf", "plex.ttf")) { val tp = TextPaint(1).apply { textSize = 40f; typeface = Typeface.createFromAsset(c.assets, font) }
            val t = Gen.par(3, 60); fun mk(j: Int) = StaticLayout.Builder.obtain(t, 0, t.length, tp, 900).setIncludePad(true).setTextDirection(TextDirectionHeuristics.RTL).setJustificationMode(j).build()
            val j = mk(1); val p = mk(0); fun ink(l: StaticLayout, ln: Int): Pair<Int, Int> { val b = Bitmap.createBitmap(1000, l.height, Bitmap.Config.ARGB_8888); val k = Canvas(b); k.translate(50f, 0f); l.draw(k); var lo = 9999; var hi = -1; for (y in l.getLineTop(ln) until l.getLineBottom(ln)) for (x in 0 until 1000) if (Color.alpha(b.getPixel(x, y)) > 90) { lo = minOf(lo, x); hi = maxOf(hi, x) }; return lo - 50 to hi - 50 }
            val ln = 1; val s = j.getLineStart(ln); val e = j.getLineVisibleEnd(ln)
            log("JUSTIFY $font line ink ${ink(j, ln)} plain ${ink(p, ln)} cursorStart=%.0f cursorEnd=%.0f plainEnd=%.0f back=${j.getOffsetForHorizontal(ln, j.getPrimaryHorizontal(s + 20)) - (s + 20)}".format(java.util.Locale.US, j.getPrimaryHorizontal(s), j.getPrimaryHorizontal(e), p.getPrimaryHorizontal(e)))
        }
    }
    /** مكان المؤشر المصحّح في سطر مضبوط، مقابل مكان الحرف المرسوم فعلًا (خلفية ملوّنة تحت حرف واحد). */
    @Test fun b31_justify_cursor() {
        for (font in listOf("amiri.ttf", "cairo.ttf", "plex.ttf")) { val tp = TextPaint(1).apply { textSize = 40f; typeface = Typeface.createFromAsset(c.assets, font) }; val err = ArrayList<Float>(); val raw = ArrayList<Float>()
            for (seed in 0 until 12) { val t = SpannableString(Gen.par(seed, 60)); val sp = android.text.style.BackgroundColorSpan(0xFFFF0000.toInt())
                fun mk() = StaticLayout.Builder.obtain(t, 0, t.length, tp, 900).setIncludePad(true).setTextDirection(TextDirectionHeuristics.RTL).setJustificationMode(1).build()
                val l0 = mk(); for (ln in 0 until l0.lineCount - 1) { val a = l0.getLineStart(ln); val e = l0.getLineVisibleEnd(ln); for (o in (a + 3 until e - 3).filter { t[it] == ' ' }.filterIndexed { i, _ -> i % 3 == 1 }) { if (t[o + 1] !in '\u0600'..'\u06FF' || t[o - 1] !in '\u0600'..'\u06FF') continue
                    t.setSpan(sp, o + 1, o + 2, 33); val l = mk(); if (l.getLineForOffset(o + 1) != ln) { t.removeSpan(sp); continue }; val y = (l.getLineTop(ln) + l.getLineBottom(ln)) / 2; val b = Bitmap.createBitmap(900, l.height, Bitmap.Config.ARGB_8888); l.draw(Canvas(b)); var right = -1; for (yy in listOf(l.getLineTop(ln) + 3, y)) for (x in 899 downTo 0) if (Color.red(b.getPixel(x, yy)) > 200 && Color.alpha(b.getPixel(x, yy)) > 200) { right = maxOf(right, x); break }
                    t.removeSpan(sp); val lc = mk(); if (right > 0) { err += kotlin.math.abs(xOf(lc, o + 1, true) - (right + 1)).also { if (it > 4 && err.count { e -> e > 4 } < 3) log("JC off $font line=$ln off=$o x=${xOf(lc, o + 1, true)} real=$right «${t.subSequence(o - 6, o + 6)}»") }; raw += kotlin.math.abs(lc.getPrimaryHorizontal(o + 1) - (right + 1)) }; b.recycle() } } }
            err.sort(); raw.sort(); log("JCURSOR $font n=${err.size} android median=${raw[raw.size / 2]} max=${raw.last()} | corrected median=${err[err.size / 2]} p95=${err[err.size * 95 / 100]} max=${err.last()}") }
    }
    /** الهمزة أول سطر: حبر الحروف داخل حدود السطر. */
    @Test fun b4_hamza() {
        for ((n, tf) in listOf("tajawal" to c.resources.getFont(R.font.tajawal), "amiri" to Typeface.createFromAsset(c.assets, "amiri.ttf"), "cairo" to Typeface.createFromAsset(c.assets, "cairo.ttf"), "almarai" to Typeface.createFromAsset(c.assets, "almarai.ttf"), "plex" to Typeface.createFromAsset(c.assets, "plex.ttf"))) {
            val tp = TextPaint(1).apply { textSize = 100f; typeface = tf }; val t = "أإآ لأُلُّ ـًّ"
            fun over(pad: Boolean, fb: Boolean): Pair<Int, Int> { val l = StaticLayout.Builder.obtain(t, 0, t.length, tp, 1200).setIncludePad(pad).setUseLineSpacingFromFallbacks(fb).build(); val b = Bitmap.createBitmap(1200, l.height + 400, Bitmap.Config.ARGB_8888); val k = Canvas(b); k.translate(0f, 200f); l.draw(k); var top = 0; var bot = 0; for (y in 0 until b.height) { var hit = false; for (x in 0 until 1200) if (Color.alpha(b.getPixel(x, y)) > 60) { hit = true; break }; if (hit) { if (y < 200) top = maxOf(top, 200 - y); if (y >= 200 + l.height) bot = y - 200 - l.height + 1 } }; return top to bot }
            log("HAMZA $n size100 cutTop/cutBottom px: pad=true ${over(true, true)} pad=false ${over(false, true)}")
        }
    }
    @Test fun b5_compose_field_clip() {
        open("field", 0); ui { LabActivity.state!!.edit { append("أإآ لأُلُّ") } }; Thread.sleep(500); shot("field_hamza")
        open("field", 1); ui { LabActivity.state!!.edit { val t = asCharSequence().toString(); val e = t.indexOf('\n'); addStyle(androidx.compose.ui.text.ParagraphStyle(textAlign = androidx.compose.ui.text.style.TextAlign.Justify), androidx.compose.ui.text.TextRange(0, e + 1), androidx.compose.foundation.text.input.ExpandPolicy.InsideOnly); val g = t.indexOf('\n', e + 1); addStyle(androidx.compose.ui.text.ParagraphStyle(textAlign = androidx.compose.ui.text.style.TextAlign.Center), androidx.compose.ui.text.TextRange(e + 1, g + 1), androidx.compose.foundation.text.input.ExpandPolicy.InsideOnly); append("\n$OBJ\nبعد الصورة") } }; Thread.sleep(500); shot("field_styles")
        log("FIELD styled ok spans=${ui { LabActivity.state!!.text.length }}")
    }
    @Test fun c1_pdf_out() {
        for (font in listOf("amiri.ttf", "almarai.ttf", "plex.ttf")) { val tf = Typeface.createFromAsset(c.assets, font); val e = Ed(SpannableStringBuilder(File(corpus, "truth.txt").readText()), TextPaint()); val r = PdfOut.write(e, tf, File(out, "own_$font.pdf")); log("PDFOUT $font pages=${r.pages} ms=${r.ms} bytes=${r.bytes}") }
        val tf = Typeface.createFromAsset(c.assets, "amiri.ttf"); val e = Ed(SpannableStringBuilder(Gen.pages(100).joinToString("\n")), TextPaint(), Gen.pages(100).indices.map { PStyle(justify = it % 2 == 0) }); val r = PdfOut.write(e, tf, File(out, "own_long.pdf")); File(out, "own_long.txt").writeText(e.text.toString()); log("PDFOUT long pages=${r.pages} ms=${r.ms} bytes=${r.bytes} paragraphsSplitAcrossPages=${r.splitLines}")
    }
    /** بعد إصلاح جدول الحروف: النص المنسوخ من الملف. */
    @Test fun c11_pdf_text() {
        val fs = if (Build.VERSION.SDK_INT < 31) return else listOf("amiri.ttf", "almarai.ttf", "plex.ttf", "cairo.ttf"); val t = File(corpus, "truth.txt").readText()
        for (font in fs) { val tf = Typeface.createFromAsset(c.assets, font); val a = File(out, "own_$font.pdf"); PdfOut.write(Ed(SpannableStringBuilder(t), TextPaint()), tf, a); log("PDFFIX $font " + PdfText.fix(c, a, File(out, "fixed_$font.pdf"), t, tf)) }
        val tf = Typeface.createFromAsset(c.assets, "amiri.ttf"); log("PDFFIX long " + PdfText.fix(c, File(out, "own_long.pdf"), File(out, "fixed_long.pdf"), File(out, "own_long.txt").readText(), tf))
    }
    /** قارئ خانة على نفس الملفات. */
    @Test fun d2_khana_reader() {
        for (f in (corpus.listFiles()!!.filter { Regex("(cr|lo)_.*pdf|scan.pdf").matches(it.name) } + out.listFiles()!!.filter { it.name.startsWith("fixed_") && "long" !in it.name }).sortedBy { it.name }) { val l = File(c.cacheDir, "k.pdf"); f.copyTo(l, true); val t0 = SystemClock.uptimeMillis()
            val r = runCatching { ly.emad.khana.PdfPages.open(c, l).use { d -> (0 until d.count).joinToString("\n") { i -> val p = d.page(i); if (p == null) "[picture page: ${d.why}]" else (p.lines + p.tables.flatMap { t -> t.cells.flatMap { it.lines } }).sortedBy { it.baseline }.joinToString("\n") { it.text } } } }.getOrElse { "ERR $it" }
            File(out, "txt").mkdirs(); File(out, "txt/${f.name}.khana.${Build.VERSION.SDK_INT}.txt").writeText(r); log("KHANA ${f.name} ${SystemClock.uptimeMillis() - t0}ms len=${r.length} ${r.take(60).replace('\n', ' ')}") }
    }
    @Test fun c2_print() {
        val a = open("ed", 1); val f = File(out, "own_long.pdf"); ui { a.getSystemService(android.print.PrintManager::class.java).print("تجربة", object : android.print.PrintDocumentAdapter() {
            override fun onLayout(o: android.print.PrintAttributes?, n: android.print.PrintAttributes, cs: CancellationSignal?, cb: LayoutResultCallback, x: Bundle?) { log("PRINT layout media=${n.mediaSize?.id}"); cb.onLayoutFinished(android.print.PrintDocumentInfo.Builder("t.pdf").setContentType(0).build(), true) }
            override fun onWrite(p: Array<out android.print.PageRange>, d: ParcelFileDescriptor, cs: CancellationSignal?, cb: WriteResultCallback) { f.inputStream().use { i -> FileOutputStreamOf(d).use { i.copyTo(it) } }; log("PRINT written"); cb.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES)) } }, null) }
        Thread.sleep(6000); shot("print"); dev.pressBack(); Thread.sleep(500)
    }
    private fun FileOutputStreamOf(d: ParcelFileDescriptor) = java.io.FileOutputStream(d.fileDescriptor)

    // ---------- قراءة PDF في عملية معزولة ----------
    private var bind: IBinder? = null; private var conn: ServiceConnection? = null
    private fun iso(): IBinder { bind?.let { if (it.isBinderAlive) return it }; conn?.let { runCatching { c.unbindService(it) } }; val q = LinkedBlockingQueue<IBinder>(); conn = object : ServiceConnection { override fun onServiceConnected(n: ComponentName?, b: IBinder) { q += b }; override fun onServiceDisconnected(n: ComponentName?) {} }; c.bindService(Intent(c, Iso::class.java), conn!!, Context.BIND_AUTO_CREATE); return (q.poll(20, TimeUnit.SECONDS) ?: error("no service")).also { bind = it } }
    private val ex = Executors.newCachedThreadPool()
    private fun ask(code: Int, f: File?, sec: Long): String { val b = iso(); val t = ex.submit(Callable { val d = Parcel.obtain(); val r = Parcel.obtain(); if (f != null) { d.writeInt(1); ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).writeToParcel(d, 0) } else d.writeInt(0); b.transact(code, d, r, 0); r.readException(); val p = ParcelFileDescriptor.CREATOR.createFromParcel(r); ParcelFileDescriptor.AutoCloseInputStream(p).use { it.readBytes().toString(Charsets.UTF_8) } })
        return try { t.get(sec, TimeUnit.SECONDS) } catch (e: TimeoutException) { c.unbindService(conn!!); conn = null; bind = null; "TIMEOUT stopped" } catch (e: ExecutionException) { bind = null; "DIED " + e.cause?.javaClass?.simpleName } }
    @Test fun d1_import() {
        log("ISO " + ask(3, null, 20))
        val fs = corpus.listFiles()!!.filter { it.name.endsWith(".pdf") }.sorted() + out.listFiles()!!.filter { it.name.startsWith("own_") && it.name.endsWith(".pdf") && "long" !in it.name }
        for (f in fs) { val local = File(c.cacheDir, "in.pdf"); f.copyTo(local, true); for ((code, n) in listOf(1 to "pdfbox", 2 to "system")) { val t = SystemClock.uptimeMillis(); val r = ask(code, local, 20); val ms = SystemClock.uptimeMillis() - t; File(out, "txt").mkdirs(); File(out, "txt/${f.name}.$n.${Build.VERSION.SDK_INT}.txt").writeText(r); log("IMPORT ${f.name} $n ${ms}ms len=${r.length} ${if (r.startsWith("ERR") || r.startsWith("DIED") || r.startsWith("TIMEOUT")) r.take(120).replace('\n', ' ') else "ok"}") } }
        log("ISO kill: " + ask(4, null, 10) + " then " + ask(3, null, 20).take(30)); val t = SystemClock.uptimeMillis(); log("ISO hang: " + ask(5, null, 3) + " after ${SystemClock.uptimeMillis() - t}ms then " + ask(3, null, 20).take(30))
    }
    // ---------- قاعدة البيانات ----------
    @Test fun e1_db() = runBlocking {
        val db = Room.databaseBuilder<LabDb>(c, "t.db").setDriver(BundledSQLiteDriver()).build(); val d = db.dao(); val ps = Gen.pages(100); val id = d.add(Doc(title = "t", updated = 1))
        var t = System.nanoTime(); d.addAll(ps.mapIndexed { i, s -> Block(doc = id, pos = i.toDouble(), body = s) }); log("DB insert ${ps.size} blocks %.1fms".format((System.nanoTime() - t) / 1e6))
        t = System.nanoTime(); val bs = d.blocks(id); log("DB open doc %.1fms".format((System.nanoTime() - t) / 1e6))
        val one = (0 until 40).map { val q = System.nanoTime(); d.save(bs[it * 5].copy(body = bs[it * 5].body + " x")); (System.nanoTime() - q) / 1e6 }.sorted(); val json = ps.joinToString("\n")
        val all = (0 until 20).map { val q = System.nanoTime(); d.whole(Whole(1, json + it)); (System.nanoTime() - q) / 1e6 }.sorted(); log("DB save one block median %.2fms, whole doc (%d KB) median %.2fms".format(one[20], json.toByteArray().size / 1024, all[10]))
        log("DB 3MB row bundled: " + runCatching { d.whole(Whole(2, "م".repeat(1_500_000))); d.whole(2)!!.body.length }.toString())
        val fw = runCatching { val s = android.database.sqlite.SQLiteDatabase.create(null); s.execSQL("create table a(b)"); s.execSQL("insert into a values(?)", arrayOf("م".repeat(1_500_000))); s.rawQuery("select b from a", null).use { it.moveToFirst(); it.getString(0).length } }; log("DB 3MB row framework: " + fw.toString().take(140)); log("DB framework fts5: " + runCatching { android.database.sqlite.SQLiteDatabase.create(null).execSQL("create virtual table x using fts5(a, tokenize='trigram')"); "yes" }.toString().take(120))
        fun norm(s: String) = s.replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "").replace(Regex("[أإآٱ]"), "ا").replace('ى', 'ي').replace('ة', 'ه').lowercase()
        d.index(ps.mapIndexed { i, s -> Find("$i", norm(s)) } + Find("target", norm("محضر استلام: أحمد بن عُثمان، المُراجعة النهائيّة")))
        for (q in listOf("احمد", "أحمد", "عثمان", "مراجعه", "المراجعة", "نهائي", "راجع")) { val x = System.nanoTime(); val r = d.find("\"" + norm(q) + "\""); log("SEARCH «$q» hits=${r.size} target=${"target" in r} %.1fms".format((System.nanoTime() - x) / 1e6)) }
        db.close()
    }
    @Test fun f1_app() { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(3000); shot("hilt_room_nav") }
}
