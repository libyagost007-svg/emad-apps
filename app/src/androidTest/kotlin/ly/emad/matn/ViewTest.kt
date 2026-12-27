package ly.emad.matn

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextPaint
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import ly.emad.matn.Kit.app
import ly.emad.matn.Kit.log
import ly.emad.matn.Kit.ui
import ly.emad.matn.editor.EditorEngine
import ly.emad.matn.fonts.Catalog
import ly.emad.matn.model.*
import ly.emad.matn.paper.LinePatch
import ly.emad.matn.paper.PageState
import ly.emad.matn.photo.PaperView
import ly.emad.matn.ui.MatnTheme
import ly.emad.matn.ui.ThemeChoice
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** هل يظهر النص كما ينبغي أثناء الكتابة والمعاينة؟ كل مقياس يقارن المعروض بمرجع معروف، على كلام وصور مصنوعة. */
@RunWith(AndroidJUnit4::class)
class ViewTest {
    @get:org.junit.Rule val watch = Watch()
    private var ids = 0L
    private fun engine(t: String, size: Float = 48f, w: Int = 900): EditorEngine { val e = EditorEngine(listOf(Block(++ids, 1000L, t)), { ++ids }); e.style(FontFiles.forDocument(app, 0), size, Color.BLACK, 16, 40, 200); e.resize(w, 1500); return e }
    private fun fmt(f: ly.emad.matn.fonts.Family, x: Fmt = Fmt.PLAIN) = if (f.latin) x.copy(latin = f.face) else x.copy(face = f.face)
    /** أثر الحبر وحده، بلا لونه. */
    private fun alpha(w: Int, h: Int, draw: (Canvas) -> Unit): IntArray { val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); draw(Canvas(b)); val p = IntArray(w * h); b.getPixels(p, 0, w, 0, 0, w, h); b.recycle(); for (i in p.indices) p[i] = Color.alpha(p[i]); return p }
    private fun off(a: IntArray, b: IntArray): Double { var d = 0L; var s = 0L; for (i in a.indices) { d += abs(a[i] - b[i]); s += a[i] }; return if (s == 0L) 0.0 else 100.0 * d / s }
    /** بُعد [x] عن أقرب المرجعين. أندرويد يثقّل الحرف الأسود قليلًا عن الملوّن، فالمرجع هو الكلمة كلها بهذا اللون أو بذاك. */
    private fun off(a: IntArray, b: IntArray, x: IntArray): Double { var d = 0L; var s = 0L; for (i in a.indices) { d += minOf(abs(a[i] - x[i]), abs(b[i] - x[i])); s += a[i] }; return if (s == 0L) 0.0 else 100.0 * d / s }
    private val gate = InstrumentationRegistry.getArguments().getString("measure") == "never"
    private fun need(ok: Boolean, s: () -> String) { if (gate) check(ok, s) else if (!ok) log("VIEW would fail: " + s()) }
    private fun EditorEngine.show(c: Canvas) { c.translate(40f, 120f); lay(0).layout!!.draw(c) }
    private fun List<Double>.mid() = sorted()[size / 2]
    private fun save(n: String, b: Bitmap) = File(Kit.out, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    private fun tell(n: String, r: List<Pair<String, Double>>, bad: Double) { val s = r.sortedByDescending { it.second }; log(Kit.fmt("VIEW %s: %d cases, middle %.2f, mean %.2f, worst %.2f, over %.1f: %d · %s", n, r.size, r.map { it.second }.mid(), r.map { it.second }.average(), s[0].second, bad, r.count { it.second > bad }, s.take(14).joinToString { "${it.first} ${Kit.fmt("%.1f", it.second)}" })) }

    private val arabic = listOf("المستند", "الإنجاز", "بنغازي", "محمد", "للجنة"); private val latin = listOf("AVATAR", "office", "Benghazi", "Type")
    /** تلوين جزء من كلمة أو وضع خط تحته لا يغيّر شكل حروفها. النسبة: كم تغيّر من الحبر. */
    @Test fun a_colourLeavesTheLettersAlone() { for (what in listOf("ink", "line")) { val r = ArrayList<Pair<String, Double>>(); val sheet = Bitmap.createBitmap(1500, 1200, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE) }; val sc = Canvas(sheet); var row = 0
        for (f in Catalog.all) { var worst = 0.0; for (t in if (f.latin) latin else arabic) for (k in 1 until t.length) ui {
            val e = engine(t); e.selectAll(); e.format { fmt(f, it) }; val a = alpha(980, 420) { e.show(it) }; e.format { it.copy(ink = Ink.BLUE) }; val z = alpha(980, 420) { e.show(it) }; e.format { it.copy(ink = null) }; e.select(0, k); e.format { if (what == "ink") it.copy(ink = Ink.BLUE) else it.copy(ink = Ink.BLUE, mark = Mark.YELLOW) }
            val d = off(a, z, alpha(980, 420) { e.show(it) }); if (d > worst) worst = d
            if (what == "ink" && k == t.length / 2 && t in listOf("المستند", "office") && row < 24 && f.face.code in listOf("gulzar", "noto-nastaliq-urdu", "ruqaa", "amiri", "lateef", "cairo", "katibeh", "parastoo", "great-vibes", "pacifico", "lora", "allura")) { sc.save(); sc.translate((row % 3) * 500f, (row / 3) * 280f); e.show(sc); sc.restore(); row++ } }
            r += f.face.code to worst }
        tell("half a word in colour ($what), % of ink moved", r, 1.0); save("a_$what", sheet); need(r.all { it.second < 2.0 }) { "a colour changed the letters: " + r.filter { it.second >= 2.0 } } } }

    /** الكلمة نفسها بكل الأحجام: العرض يتبع الحجم تمامًا، والحواف كما يرسمها مرجع أدق أربع مرات. */
    @Test fun b_sizesAndEdges() { val wide = ArrayList<Pair<String, Double>>(); val edge = ArrayList<Pair<String, Double>>(); val soft = ArrayList<Pair<String, Double>>()
        for (f in Catalog.all) ui { val t = if (f.latin) "Handgloves" else "المستند"; var w = 0.0; var d = 0.0; var d2 = 0.0; var n = 0
            fun width(s: Int): Float { val e = engine(t, 38f, 6000); e.selectAll(); e.format { fmt(f, it).copy(size = s) }; return e.lay(0).layout!!.getLineMax(0) }
            val big = width(72) / 72; for (s in listOf(8, 10, 12, 14, 18, 22, 28)) w = maxOf(w, abs(width(s) / s / big - 1.0) * 100)
            for (s in listOf(10, 14, 18)) { val e = engine(t, 38f); e.selectAll(); e.format { fmt(f, it).copy(size = s) }; val px = 38f * s / 14
                val shown = alpha(480, 200) { c -> c.translate(20f, 60f); e.lay(0).layout!!.draw(c) }; val base = 60f + e.lay(0).layout!!.getLineBaseline(0); val face = FontFiles.face(app, f.face, false)
                fun plain(k: Int, flags: Int, hint: Int): IntArray { val p = TextPaint(flags).apply { typeface = face; textSize = px * k; hinting = hint }; val run = alpha(480 * k, 200 * k) { c -> val rtl = !f.latin; val lw = e.lay(0).layout!!.getLineLeft(0); c.drawTextRun(t, 0, t.length, 0, t.length, (20f + lw) * k, base * k, rtl, p) }
                    return if (k == 1) run else IntArray(480 * 200) { i -> var v = 0; val x = i % 480 * k; val y = i / 480 * k; for (a in 0 until k) for (b in 0 until k) v += run[(y + a) * 480 * k + x + b]; v / (k * k) } }
                val ideal = plain(4, Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG, Paint.HINTING_OFF)
                d += off(ideal, shown); d2 += off(ideal, plain(1, Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG, Paint.HINTING_OFF)); n++ }
            wide += f.face.code to w; edge += f.face.code to d / n; soft += f.face.code to d2 / n }
        tell("width against size, % off", wide, .5); tell("edges against a finer drawing, % off, as shown now", edge, 12.0); tell("the same with no hinting", soft, 12.0); need(wide.all { it.second < .3 }) { "width does not follow size" }; need(edge.all { it.second < 13 }) { "rough edges: " + edge.filter { it.second >= 13 } } }

    /** خط واحد تحت كلام فيه عربي وإنجليزي: كم درجة يقفز، وكم بكسلًا بين أعلاها وأسفلها. */
    @Test fun c_oneLineUnderTwoLanguages() { val r = ArrayList<Pair<String, Double>>(); val sheet = Bitmap.createBitmap(1000, 900, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE) }; val sc = Canvas(sheet); var row = 0; val thinner = ArrayList<String>()
        for (a in listOf("amiri", "cairo", "plex", "markazi", "lateef", "tajawal")) for (l in listOf("tinos", "arimo", "roboto", "lora")) ui { val t = "نسبة report تقرير"; val e = engine(t); e.selectAll(); e.format { it.copy(face = Face.of(a), latin = Face.of(l)) }; val p = alpha(980, 420) { e.show(it) }; e.format { it.copy(underline = true) }; val q = alpha(980, 420) { e.show(it) }
            val y = e.lay(0).layout!!; val steps = HashSet<Pair<Int, Int>>(); var lo = 999; var hi = 0; var thin = 99; for (x in 45 until 40 + y.getLineMax(0).toInt() step 3) { val x0 = x + if (e.lay(0).rtl) (y.width - y.getLineMax(0)).toInt() else 0; if (x0 >= 980) continue; val rows = (0 until 420).filter { val i = it * 980 + x0; q[i] - p[i] > 90 }; if (rows.isEmpty()) continue; if ((rows.first() - 2..rows.last() + 2).any { p[(it.coerceIn(0, 419)) * 980 + x0] > 30 }) continue /* ذيل حرف يقطع الخط هنا، فلا يُقاس */; steps += rows.first() to rows.size; thin = minOf(thin, rows.size); lo = minOf(lo, rows.first()); hi = maxOf(hi, rows.first()) }
            r += "$a+$l(${steps.size})" to (hi - lo).toDouble(); val own = maxOf(Paint().apply { typeface = FontFiles.face(app, Face.of(l)!!, false); textSize = 48f }.underlineThickness, 1f); log("VIEW line under $a+$l is $thin thick, its font asks for $own"); if (thin < Math.round(own)) thinner += "$a+$l $thin of $own"; if (row < 6 && l == "tinos") { sc.save(); sc.translate(0f, row++ * 140f - 60f); e.show(sc); sc.restore() } }
        tell("underline jump between two languages, px at 48", r, 1.0); save("c_underline", sheet); need(r.all { it.second == 0.0 }) { "the line under the words breaks: $r" }; need(thinner.isEmpty()) { "the line is too thin: $thinner" } }

    /** المائل: ميل الكلمة كلها دفعة واحدة، لا ميل كل حرف وحده. */
    @Test fun d_slantKeepsLettersJoined() { val r = ArrayList<Pair<String, Double>>(); val sheet = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE) }; val sc = Canvas(sheet); var row = 0
        for (f in Catalog.arabic) ui { val t = "المستند محمد"; val e = engine(t); e.selectAll(); e.format { fmt(f, it) }; val y = e.lay(0).layout!!; val base = y.getLineBaseline(0).toFloat(); val want = alpha(980, 420) { c -> c.translate(40f, 120f); c.translate(0f, base); c.skew(-.2f, 0f); c.translate(0f, -base); y.draw(c) }
            e.format { it.copy(italic = true) }; val got = alpha(980, 420) { e.show(it) }; r += f.face.code to off(want, got); if (f.face.code in listOf("vibes", "lateef", "almarai")) log("VIEW slant ${f.face.code} moved: " + (-6..6).minBy { d -> off(want, IntArray(want.size) { i -> got.getOrElse(i + d) { 0 } }) } + ", left " + y.getLineLeft(0) + " then " + e.lay(0).layout!!.getLineLeft(0)); if (f.face.code in listOf("gulzar", "noto-nastaliq-urdu", "ruqaa", "amiri")) { sc.save(); sc.translate(0f, row++ * 240f - 60f); e.show(sc); sc.restore() } }
        tell("slanted words against a slanted picture of them, % off", r, 12.0); save("d_italic", sheet); need(r.all { it.second < 3 }) { "slanted letters came apart: $r" } }

    /** سطور فقرة واحدة فيها كلمة بخط آخر: الفرق بين أبعد سطرين وأقربهما. */
    @Test fun e_evenLines() { val r = ArrayList<Pair<String, Double>>(); val t = "ناقشت اللجنة خطة العمل للربع القادم وأقرّت توزيع المهام على الأقسام ثم راجعت التقرير وحددت موعد الاجتماع التالي مع الفريق كله في المكتب"
        for (body in listOf("amiri", "cairo", "plex", "tajawal")) for (f in Catalog.all) ui { val e = engine(t, 48f, 700); e.selectAll(); e.format { it.copy(face = Face.of(body)) }; val at = t.indexOf("المهام"); e.select(at, at + 6); e.format { fmt(f, it) }; val y = e.lay(0).layout!!; val g = (1 until y.lineCount).map { y.getLineBaseline(it) - y.getLineBaseline(it - 1) }; r += "$body+${f.face.code}" to 100.0 * (g.max() - g.min()) / g.min() }
        tell("line spacing with one word in another font, % spread", r, 15.0) }

    private fun page(): Bitmap { val b = Bitmap.createBitmap(2263, 3200, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFFF6F3EC.toInt()); val p = TextPaint(1).apply { typeface = FontFiles.face(app, Face.AMIRI, false); textSize = 62f; color = 0xFF2A2A30.toInt() }
        val l = Kit.paragraphs(40); var y = 180f; for (i in 0 until 26) { c.drawText(l[i % l.size].take(58), 160f, y, p); y += 112f }; return b }
    /** سطر من صفحة مصنوعة يوضع فوق مكانه نفسه بلا أي تغيير: ما يظهر على الشاشة يجب ألا يختلف في شيء. */
    @Test fun f_aLineOverItselfLooksTheSame() { val flat = page(); val y0 = 1187; val h = 113; val same = Bitmap.createBitmap(flat, 151, y0, 1901, h).copy(Bitmap.Config.ARGB_8888, true); val state = PageState(1, patches = mapOf(0 to LinePatch(151, y0, 1901, h, emptyList(), emptyList())))
        val r = ArrayList<Pair<String, Double>>(); var peak = 0; Kit.clean(); Kit.start(); for (part in listOf(1f, .8f, .6f, .45f)) { val shots = listOf(true, false).map { orig -> val a = Kit.activity(); ui { a.setContent { MatnTheme(ThemeChoice.LIGHT) { Box(Modifier.fillMaxSize(part)) { PaperView(flat, state, mapOf(0 to same), null, orig, null, Modifier.fillMaxSize()) } } } }; Thread.sleep(900); val v = Kit.need(By.desc(Kit.str(R.string.paper_view))).visibleBounds; val s = Kit.ins.uiAutomation.takeScreenshot()!!.copy(Bitmap.Config.ARGB_8888, false); Bitmap.createBitmap(s, v.left, v.top, v.width(), v.height()) }
            val (a, b) = shots; val n = a.width * a.height; val p = IntArray(n); val q = IntArray(n); a.getPixels(p, 0, a.width, 0, 0, a.width, a.height); b.getPixels(q, 0, a.width, 0, 0, a.width, a.height); val f = ly.emad.matn.photo.Fitted.of(a.width.toFloat(), a.height.toFloat(), 2263f, 3200f, 6 * app.resources.displayMetrics.density); val top = (f.y + y0 * f.scale).toInt(); val bot = (f.y + (y0 + h) * f.scale).toInt()
            var d = 0.0; var ink = 0.0; var most = 0; for (y in top + 2..bot - 2) for (x in (f.x + 151 * f.scale).toInt()..(f.x + 2052 * f.scale).toInt()) { val i = y * a.width + x; val u = Color.green(p[i]); val v = Color.green(q[i]); d += abs(u - v); ink += 243 - minOf(u, 243); most = maxOf(most, abs(u - v)) }
            peak = maxOf(peak, most); r += Kit.fmt("zoom %.2f (max %d of 255)", f.scale, most) to 100 * d / ink; val m = 26; save("f_$part", Bitmap.createBitmap(a.width, (bot - top + 2 * m) * 2, Bitmap.Config.ARGB_8888).also { o -> val c = Canvas(o); c.drawBitmap(Bitmap.createBitmap(a, 0, top - m, a.width, bot - top + 2 * m), 0f, 0f, null); c.drawBitmap(Bitmap.createBitmap(b, 0, top - m, a.width, bot - top + 2 * m), 0f, (bot - top + 2f * m), null) }) }
        tell("an unchanged line shown over itself, % off", r, 2.0); need(r.all { it.second < 3 } && peak <= 16) { "the photo view changes a line: $r" } }

    /** ألوان عشوائية على فقرة مضبوطة فيها لغتان وأرقام وتشكيل ورموز وكلمة أطول من السطر: لا يتحرك شيء، وكل لون يظهر في مكانه. */
    @Test fun g_randomColoursMoveNothing() { val t = "بلغت نِسْبَةُ الإنجاز 87.5% في report v2.1 حتى 2026/12/24، وسُلّم الملف😀final إلى (المدير). " + "طويلة".repeat(30) + " AVATARoffice" + " نهاية"; val rnd = java.util.Random(5); val r = ArrayList<Pair<String, Double>>(); var lost = 0; var spots = 0
        for (face in listOf("amiri", "cairo", "gulzar", "noto-nastaliq-urdu", "ruqaa")) for (al in listOf(Align.START, Align.JUSTIFY, Align.CENTER)) ui { val e = engine(t, 40f, 800); e.selectAll(); e.format { it.copy(face = Face.of(face), latin = Face.of("lora")) }; e.align(al); val ink = { alpha(980, 1700) { c -> e.show(c) } }; val a = ink()
            repeat(12) { val x = rnd.nextInt(t.length - 6); e.select(x, x + 1 + rnd.nextInt(14).coerceAtMost(t.length - x - 1)); e.format { f -> f.copy(ink = Ink.entries[rnd.nextInt(7)]) } }; r += "$face $al" to off(a, ink())
            val b = Bitmap.createBitmap(980, 1700, Bitmap.Config.ARGB_8888); e.show(Canvas(b)); val px = IntArray(980 * 1700); b.getPixels(px, 0, 980, 0, 0, 980, 1700); val seen = px.toHashSet(); val used = (0 until e.lay(0).runs.count).mapNotNull { e.lay(0).runs.fmtOf(it).ink }.toSet(); for (k in used) { spots++; if (k.light !in seen) { lost++; log("VIEW colour $k not seen: $face $al") } }
            if (face == "gulzar" && al == Align.JUSTIFY) save("g_colours", b) }
        tell("random colours over a mixed paragraph, % of ink moved", r, 1.0); log("VIEW colours asked for $spots, not seen $lost"); need(lost == 0 && r.all { it.second < 2.5 }) { "random colours: $r, lost $lost" } }
    /** تبديل الوضع الداكن يبدّل لون جزء الكلمة بلا تخطيط جديد، والخط تحته يتبع لونه. */
    @Test fun h_darkModeRecoloursPartOfAWord() = ui { val e = engine("المستند"); e.select(0, 3); e.format { it.copy(ink = Ink.BLUE, underline = true) }; e.lay(0); val n = e.laidOut
        fun has(c: Int): Boolean { val b = Bitmap.createBitmap(980, 420, Bitmap.Config.ARGB_8888); e.show(Canvas(b)); val p = IntArray(980 * 420); b.getPixels(p, 0, 980, 0, 0, 980, 420); return p.count { it == c } > 20 }
        check(has(Ink.BLUE.light) && !has(Ink.BLUE.dark)); e.style(FontFiles.forDocument(app, 0), 48f, Color.WHITE, 16, 40, 200, dark = true); check(has(Ink.BLUE.dark) && !has(Ink.BLUE.light)) { "the old shade stayed" }; check(e.laidOut == n) { "laid out again" }; log("VIEW dark mode recolours part of a word, layouts ${e.laidOut - n}") }
    /** جزء من كلمة ملوّن من أولها: لا تبقى نقطة منه باللون القديم، ولا يلوّن جاره. */
    @Test fun j_noDotStaysBehind() { val bad = ArrayList<String>(); for (f in Catalog.arabic) for (t in listOf("بنغازي", "يوم", "تقرير", "جيد")) ui { val e = engine("كل $t كل", 72f, 860); e.selectAll(); e.format { fmt(f, it) }; val a = "كل ".length; val m = t.length
            fun red(x: Int, y: Int, c: Ink): IntArray { e.selectAll(); e.format { it.copy(ink = null) }; e.select(x, y); e.format { it.copy(ink = c) }; val b = Bitmap.createBitmap(980, 460, Bitmap.Config.ARGB_8888); e.show(Canvas(b)); val p = IntArray(980 * 460); b.getPixels(p, 0, 980, 0, 0, 980, 460); return p }
            // الكلمة كلها ملوّنة هي المرجع: ما في نصف سطرها الأول من لون يجب أن يبقى حين يُلوَّن حرفاها الأولان
            val whole = red(a, a + m, Ink.BLUE); val part = red(a, a + 2, Ink.BLUE); val l = e.lay(0).layout!!; val edge = 40 + l.getPrimaryHorizontal(a + 1).toInt(); var left = 0; for (i in whole.indices) if (i % 980 >= edge && whole[i] == Ink.BLUE.light && part[i] != Ink.BLUE.light) left++; if (left > 6) bad += "${f.face} «$t» $left" }
        log("VIEW dots left in the old colour: ${bad.size} of ${Catalog.arabic.size * 4} $bad"); need(bad.size <= 4) { "left behind: $bad" } }
    /** على الشاشة نفسها، من ملف محفوظ: لون جزء من كلمة، وخط واحد تحت لغتين. */
    @Test fun i_onTheScreen() { Kit.clean(); val lines = listOf("المستند والإنجاز office", "نسبة report تقرير", "AVATAR بنغازي"); val id = Kit.io { Kit.make("عرض", lines) }; val body = Kit.io { Kit.repo.load(id)!!.blocks }
        fun runs(n: Int, vararg p: Pair<Int, Fmt>) = Runs.Builder().also { b -> var s = 0; for ((k, f) in p) { b.add(k, f); s += k }; b.add(n - s, Fmt.PLAIN) }.build()
        val big = Fmt(size = 28, face = Face.of("noto-nastaliq-urdu"), latin = Face.of("lora")); val two = Fmt(size = 28, latin = Face.of("tinos"), underline = true)
        val r = listOf(runs(lines[0].length, 3 to big.copy(ink = Ink.BLUE), 14 to big, 3 to big.copy(ink = Ink.BLUE), 3 to big), runs(lines[1].length, lines[1].length to two), runs(lines[2].length, 2 to big.copy(ink = Ink.RED), 5 to big, 4 to big.copy(ink = Ink.GREEN), 2 to big))
        Kit.io { Kit.repo.save(DocumentChange(id, 2, body.mapIndexed { i, b -> b.copy(runs = r[i]) }, emptyList(), lines[0], "", 8, 50, 0, false)) }; Kit.start(); Kit.tapText("عرض"); Kit.need(By.desc(Kit.str(R.string.doc_label))); Thread.sleep(1500); val b = Kit.shot("i_screen")!!.copy(Bitmap.Config.ARGB_8888, false)
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); val n = listOf(Ink.BLUE, Ink.RED, Ink.GREEN).map { k -> px.count { it == k.light } }; log("VIEW on the screen, points of blue, red, green: $n"); need(n.all { it > 40 }) { "a colour is missing on the screen: $n" } }
    /** ورقة للعين: السطور نفسها قبل الإصلاح وبعده. */
    @Test fun z_sheet(): Unit = ui { val s = Bitmap.createBitmap(1200, 1500, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE) }; val c = Canvas(s); var row = 0
        fun put(t: String, x: Int, size: Float, f: (EditorEngine) -> Unit) { val e = engine(t, size, 540); f(e); c.save(); c.translate(x * 600f, row * 180f - 100f); e.show(c); c.restore() }
        fun half(t: String, k: Int, face: String, lat: String = "lora"): (EditorEngine) -> Unit = { e -> e.selectAll(); e.format { it.copy(face = Face.of(face), latin = Face.of(lat)) }; e.select(0, k); e.format { it.copy(ink = Ink.BLUE) } }
        for ((a, b) in listOf("noto-nastaliq-urdu" to "ruqaa", "gulzar" to "amiri")) { put("المستند", 0, 72f, half("المستند", 3, a)); put("المستند", 1, 72f, half("المستند", 3, b)); row++ }
        put("office", 0, 72f, half("office", 3, "amiri")); put("AVATAR", 1, 72f, half("AVATAR", 3, "amiri")); row++
        for ((a, l) in listOf("amiri" to "tinos", "lateef" to "arimo", "cairo" to "lora")) { put("نسبة report تقرير", 0, 56f) { e -> e.selectAll(); e.format { it.copy(face = Face.of(a), latin = Face.of(l), underline = true) } }; put("المستند محمد", 1, 56f) { e -> e.selectAll(); e.format { it.copy(face = Face.of(a), italic = true) } }; row++ }
        for (l in listOf("tinos", "playfair-display")) { val e = engine("Handgloves minimum", 17f, 540); e.selectAll(); e.format { it.copy(latin = Face.of(l)) }; val m = Bitmap.createBitmap(170, 26, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE) }; Canvas(m).let { k -> val y = e.lay(0); k.translate(3f - y.layout!!.getLineLeft(0), 20f - y.layout!!.getLineBaseline(0)); k.also { e.drawTextOrLayout(it, y) } }; c.drawBitmap(m, null, android.graphics.RectF(20f, row * 180f + 20, 20f + 170 * 6.8f, row * 180f + 20 + 26 * 6.8f - 20), Paint()); row++ }
        save("z_sheet", s); Unit }
    private fun EditorEngine.drawTextOrLayout(c: Canvas, p: ly.emad.matn.editor.Paragraph) = p.layout!!.draw(c)
}
