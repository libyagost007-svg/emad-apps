package ly.emad.matn.paper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class NotAPicture(message: String) : IOException(message)
class LockedPdf : IOException("locked")

/**
 * ملفات الأوراق، كل ورقة في مجلد باسم رقمها، داخل مساحة التطبيق الخاصة.
 * لكل صفحة: src الصورة كما جاءت ولا تتغيّر، وflat بعد فردها، وp صور السطور المعدّلة، وpage.json كل ما عُمل.
 */
class PaperStore(private val context: Context) {
    private val root = File(context.filesDir, "papers"); val shots = File(context.cacheDir, "shots")
    fun dir(id: Long) = File(root, id.toString()); private fun page(id: Long, n: Int) = File(dir(id), n.toString())
    /** كتابة كاملة أو لا شيء: ملف مؤقت ثم تسمية. */
    private fun put(f: File, write: (FileOutputStream) -> Unit) { f.parentFile!!.mkdirs(); val t = File(f.path + ".tmp"); try { FileOutputStream(t).use { write(it); it.flush(); it.fd.sync() }; if (!t.renameTo(f)) throw IOException("rename") } catch (e: Throwable) { t.delete(); throw e } }

    fun state(id: Long): PaperState = File(dir(id), "paper.json").takeIf { it.exists() }?.let { runCatching { PaperJson.decodeFromString<PaperState>(it.readText()) }.getOrNull() } ?: run { val l = dir(id).listFiles { f -> f.isDirectory && File(f, "src.jpg").exists() }.orEmpty().mapNotNull { it.name.toIntOrNull() }.sorted(); PaperState(l.size, l) }
    fun save(id: Long, s: PaperState) = put(File(dir(id), "paper.json")) { it.write(PaperJson.encodeToString(PaperState.serializer(), s).toByteArray()) }
    fun load(id: Long, n: Int): PageState = File(page(id, n), "page.json").takeIf { it.exists() }?.let { runCatching { PaperJson.decodeFromString<PageState>(it.readText()) }.getOrNull() } ?: PageState(n)
    fun save(id: Long, p: PageState) = put(File(page(id, p.n), "page.json")) { it.write(PaperJson.encodeToString(PageState.serializer(), p).toByteArray()) }

    /** يضيف صفحات من صورة أو ملف PDF، ويعيد أرقامها. [say] صفحة من كم. */
    fun add(id: Long, uri: Uri, say: (Int, Int) -> Unit = { _, _ -> }): List<Int> {
        val pdf = head(uri).let { it.size >= 5 && it[0] == '%'.code.toByte() && it[1] == 'P'.code.toByte() && it[2] == 'D'.code.toByte() && it[3] == 'F'.code.toByte() }; val s = state(id); var next = (s.order.maxOrNull() ?: 0) + 1; val made = ArrayList<Int>()
        fun one(b: Bitmap) { val n = next++; val a = PaperEngine.argb(b); put(File(page(id, n), "src.jpg")) { if (!a.compress(Bitmap.CompressFormat.JPEG, 94, it)) throw IOException("jpeg") }; save(id, PageState(n, a.width, a.height, placed = pdf)); made += n }
        try {
            if (!pdf) one(decode(ImageDecoder.createSource(context.contentResolver, uri))) else {
                val copy = File(context.cacheDir, "in.pdf"); try {
                    (context.contentResolver.openInputStream(uri) ?: throw NotAPicture("gone")).use { i -> copy.outputStream().use { o -> i.copyTo(o) } }
                    val r = try { PdfRenderer(ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)) } catch (_: SecurityException) { throw LockedPdf() } catch (_: IOException) { throw NotAPicture("pdf") }
                    r.use { val left = MAX_PAGES - s.pages; val count = minOf(it.pageCount, left); for (k in 0 until count) { say(k + 1, count); it.openPage(k).use { p -> val z = 2600f / maxOf(p.width, p.height); val b = Bitmap.createBitmap(maxOf(1, (p.width * z).toInt()), maxOf(1, (p.height * z).toInt()), Bitmap.Config.ARGB_8888); b.eraseColor(-1); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT); one(b); b.recycle() } } }
                } finally { copy.delete() }
            }
        } catch (e: Throwable) { made.forEach { page(id, it).deleteRecursively() }; throw e }
        save(id, s.copy(pages = s.pages + made.size, order = s.order + made)); return made
    }
    private fun head(u: Uri): ByteArray = try { (context.contentResolver.openInputStream(u) ?: throw NotAPicture("gone")).use { i -> ByteArray(8).let { b -> val n = i.read(b); if (n <= 0) throw NotAPicture("empty"); b.copyOf(n) } } } catch (e: SecurityException) { throw NotAPicture("denied") }
    internal fun decode(s: ImageDecoder.Source): Bitmap = try { ImageDecoder.decodeBitmap(s) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB)); val k = maxOf(i.size.width, i.size.height).toFloat() / LONGEST; if (k > 1f) d.setTargetSize(maxOf(1, (i.size.width / k).toInt()), maxOf(1, (i.size.height / k).toInt())) } } catch (e: ImageDecoder.DecodeException) { throw NotAPicture(e.javaClass.simpleName) }

    private fun read(f: File): Bitmap? = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
    fun source(id: Long, n: Int): Bitmap = read(File(page(id, n), "src.jpg")) ?: throw NotAPicture("missing")
    fun flat(id: Long, n: Int): Bitmap? = File(page(id, n), "flat.jpg").takeIf { it.exists() }?.let(::read)
    /** تُحفظ الورقة المفرودة ثم تُقرأ من ملفها، فالمحرّك يرى الصورة نفسها اليوم وغدًا. */
    fun putFlat(id: Long, n: Int, b: Bitmap): Bitmap { put(File(page(id, n), "flat.jpg")) { if (!b.compress(Bitmap.CompressFormat.JPEG, 96, it)) throw IOException("jpeg") }; clearPatches(id, n); return flat(id, n)!! }
    /** كل تعديل في ملف باسم جديد، فلا يختلف الملف عن وصفه إذا أُغلق التطبيق بينهما. */
    private fun patchFile(id: Long, n: Int, line: Int, rev: Int) = File(page(id, n), "p$line-$rev.png")
    fun patch(id: Long, n: Int, line: Int, p: LinePatch): Bitmap? = read(patchFile(id, n, line, p.rev))
    fun putPatch(id: Long, n: Int, line: Int, p: LinePatch, b: Bitmap) = put(patchFile(id, n, line, p.rev)) { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    /** يمسح صور تغييرات لم يعد يرجع إليها شيء. */
    fun tidy(id: Long, p: PageState) { val keep = p.patches.map { (l, q) -> patchFile(id, p.n, l, q.rev).name }.toSet(); page(id, p.n).listFiles { f -> (f.name.startsWith("p") && f.name.endsWith(".png") && f.name !in keep) || f.name.endsWith(".tmp") }?.forEach { it.delete() } }
    private fun clearPatches(id: Long, n: Int) { page(id, n).listFiles { f -> f.name.startsWith("p") && f.name.endsWith(".png") }?.forEach { it.delete() } }
    fun hasPatch(id: Long, n: Int, line: Int, p: LinePatch) = patchFile(id, n, line, p.rev).exists()
    fun removeFiles(id: Long, n: Int) { page(id, n).deleteRecursively() }
    fun removePage(id: Long, n: Int) { val s = state(id); save(id, s.copy(pages = s.order.size - 1, order = s.order - n)); page(id, n).deleteRecursively() }
    /** جزء من الورقة كما كانت، لمقارنة الكلمة بأصلها. */
    fun crop(id: Long, n: Int, x0: Int, y0: Int, x1: Int, y1: Int): Bitmap? = File(page(id, n), "flat.jpg").takeIf { it.exists() }?.let { f -> val d = if (android.os.Build.VERSION.SDK_INT >= 31) android.graphics.BitmapRegionDecoder.newInstance(f.path) else @Suppress("DEPRECATION") android.graphics.BitmapRegionDecoder.newInstance(f.path, false); try { val r = android.graphics.Rect(x0.coerceIn(0, d.width), y0.coerceIn(0, d.height), x1.coerceIn(0, d.width), y1.coerceIn(0, d.height)); if (r.isEmpty) null else d.decodeRegion(r, null) } finally { d.recycle() } }
    fun small(id: Long, n: Int): Bitmap? = File(page(id, n), "flat.jpg").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 8 }) }

    fun copy(from: Long, to: Long) { val t = dir(to); try { if (dir(from).exists() && !dir(from).copyRecursively(t, overwrite = true)) throw IOException("copy") } catch (e: Throwable) { t.deleteRecursively(); throw e } }
    fun erase(id: Long) { dir(id).deleteRecursively() }
    fun eraseAll() { root.deleteRecursively(); shots.deleteRecursively() }
    /** يمسح مجلدات بقيت من عمل لم يكتمل. */
    fun sweep(alive: Set<Long>) { root.listFiles()?.forEach { f -> val id = f.name.toLongOrNull(); if (id == null || id !in alive) f.deleteRecursively() }; val old = System.currentTimeMillis() - 86_400_000; shots.listFiles()?.forEach { if (it.lastModified() < old) it.delete() } }
    fun bytes(): Long = root.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    /** صورة جديدة من الكاميرا تُكتب هنا، ثم تُنقل إلى مجلد الورقة. */
    fun shot(): File { shots.mkdirs(); shots.listFiles()?.forEach { it.delete() }; return File(shots, "shot-${System.currentTimeMillis()}.jpg") }

    /** الصفحة مع كل تغييراتها، بلا علامة. للعرض والعلامة فقط، ولا تخرج من التطبيق هكذا. */
    fun whole(id: Long, p: PageState, flat: Bitmap): Bitmap { val o = flat.copy(Bitmap.Config.ARGB_8888, true); val c = Canvas(o); for ((l, q) in p.patches) patch(id, p.n, l, q)?.let { c.drawBitmap(it, q.x.toFloat(), q.y.toFloat(), null) }; return o }
    companion object { const val LONGEST = 4096; const val MAX_PAGES = 30 }
}
