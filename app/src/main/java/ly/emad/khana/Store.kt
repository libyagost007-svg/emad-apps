package ly.emad.khana

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/** نموذج محفوظ: الملف الأصلي زي ما هو، وصفحاته، ونصوصه اللي تتعدّل. */
class Template(val id: String, var name: String, val kind: Kind, val created: Long, val ext: String, val pages: List<PageInfo>, var items: List<Item>, val glyphs: List<Glyph>, var used: Long) {
    val dir get() = File(Store.root, "t/$id")
    fun page(i: Int) = File(dir, "p$i.png")
    val src get() = File(dir, "src.$ext")
    fun json() = JSONObject().put("id", id).put("name", name).put("kind", kind.name).put("created", created).put("ext", ext).put("used", used)
        .put("pages", JSONArray().apply { pages.forEach { put(it.json()) } })
        .put("items", JSONArray().apply { items.forEach { put(it.json()) } })
        .put("glyphs", JSONArray().apply { glyphs.forEach { put(it.json()) } })
    val values get() = items.count { it.role == Role.VALUE }

    companion object {
        fun from(o: JSONObject): Template {
            fun <T> arr(k: String, f: (JSONObject) -> T): List<T> { val a = o.optJSONArray(k) ?: return emptyList(); return List(a.length()) { f(a.getJSONObject(it)) } }
            return Template(o.getString("id"), o.getString("name"), Kind.valueOf(o.getString("kind")), o.getLong("created"), o.getString("ext"),
                arr("pages") { PageInfo.from(it) }, arr("items") { Item.from(it) }, arr("glyphs") { Glyph.from(it) }, o.optLong("used", o.getLong("created")))
        }
    }
}

/** نسخة طالعة من نموذج بعد التعديل. changes: ملخص اللي تغيّر. */
class Output(val id: String, val tpl: String, val name: String, val kind: Kind, val created: Long, val changes: List<String>, val pages: Int, val ext: String) {
    val dir get() = File(Store.root, "o/$id")
    fun page(i: Int) = File(dir, "p$i.$ext")
    val docx get() = File(dir, "out.docx")
    fun json() = JSONObject().put("id", id).put("tpl", tpl).put("name", name).put("kind", kind.name).put("created", created).put("pages", pages).put("ext", ext)
        .put("changes", JSONArray().apply { changes.forEach { put(it) } })
    companion object {
        fun from(o: JSONObject) = Output(o.getString("id"), o.getString("tpl"), o.getString("name"), Kind.valueOf(o.getString("kind")), o.getLong("created"),
            o.optJSONArray("changes")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(), o.optInt("pages", 1), o.optString("ext", "png"))
    }
}

object Store {
    lateinit var root: File
    lateinit var app: Context
    val templates = mutableStateListOf<Template>()
    val outputs = mutableStateListOf<Output>()
    private const val LONG = 2600

    fun init(c: Context) {
        if (::root.isInitialized) return
        app = c.applicationContext; root = File(app.filesDir, "khana").apply { mkdirs() }
        Fonts.init(app)
        templates.clear(); outputs.clear()
        File(root, "t").listFiles()?.mapNotNull { d -> runCatching { Template.from(JSONObject(File(d, "meta.json").readText())) }.getOrNull() }?.sortedByDescending { it.used }?.let { templates.addAll(it) }
        File(root, "o").listFiles()?.mapNotNull { d -> runCatching { Output.from(JSONObject(File(d, "meta.json").readText())) }.getOrNull() }?.sortedByDescending { it.created }?.let { outputs.addAll(it) }
    }

    fun newId() = System.currentTimeMillis().toString(36) + (100..999).random()

    fun save(t: Template) {
        t.dir.mkdirs(); val tmp = File(t.dir, "meta.tmp"); tmp.writeText(t.json().toString()); tmp.renameTo(File(t.dir, "meta.json"))
        val i = templates.indexOfFirst { it.id == t.id }; if (i >= 0) templates[i] = t else templates.add(0, t)
    }
    fun save(o: Output) {
        o.dir.mkdirs(); val tmp = File(o.dir, "meta.tmp"); tmp.writeText(o.json().toString()); tmp.renameTo(File(o.dir, "meta.json"))
        val i = outputs.indexOfFirst { it.id == o.id }; if (i >= 0) outputs[i] = o else outputs.add(0, o)
    }
    fun touch(t: Template) { t.used = System.currentTimeMillis(); save(t); templates.remove(t); templates.add(0, t) }
    /** خانة جديدة زادها المستخدم في مكان فاضي: تتحفظ مع النموذج وتبان المرة الجاية كذلك. */
    fun addField(t: Template, it: Item) { t.items = t.items + it; save(t) }
    fun removeField(t: Template, id: Int) { t.items = t.items.filterNot { it.id == id && it.added }; save(t) }
    fun rename(t: Template, n: String) { t.name = n.trim().ifEmpty { t.name }; save(t) }
    fun delete(t: Template) { t.dir.deleteRecursively(); templates.removeAll { it.id == t.id } }
    fun delete(o: Output) { o.dir.deleteRecursively(); outputs.removeAll { it.id == o.id } }
    fun tpl(id: String) = templates.firstOrNull { it.id == id }

    fun name(c: Context, u: Uri): String = runCatching {
        c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "نموذج"

    fun kindOf(c: Context, u: Uri): Kind? {
        val t = c.contentResolver.getType(u) ?: ""; val s = (runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: u.toString()).lowercase()
        return when {
            t == "application/pdf" || s.endsWith(".pdf") -> Kind.PDF
            t.contains("wordprocessingml") || s.endsWith(".docx") -> Kind.DOCX
            s.endsWith(".doc") -> null
            t.startsWith("image/") || s.endsWith(".jpg") || s.endsWith(".jpeg") || s.endsWith(".png") || s.endsWith(".webp") || s.endsWith(".heic") -> Kind.IMAGE
            else -> null
        }
    }

    /** يدخّل ملف ويقرا نصوصه. progress(صفحة، عدد الصفحات). */
    suspend fun import(c: Context, u: Uri, name: String? = null, progress: (Int, Int) -> Unit = { _, _ -> }): Template = withContext(Dispatchers.IO) {
        val kind = kindOf(c, u) ?: error("هذه الصيغة غير مدعومة. اختر صورة أو ملف PDF أو Word (docx)")
        val id = newId(); val dir = File(root, "t/$id").apply { mkdirs() }
        val ext = when (kind) { Kind.PDF -> "pdf"; Kind.DOCX -> "docx"; Kind.IMAGE -> if ((c.contentResolver.getType(u) ?: "").contains("png")) "png" else "jpg" }
        val src = File(dir, "src.$ext")
        try {
            checkNotNull(c.contentResolver.openInputStream(u)) { "تعذّر فتح الملف" }.use { i -> src.outputStream().use { i.copyTo(it) } }
            check(src.length() > 0) { "الملف فارغ" }
            build(c, id, name ?: name(c, u), kind, ext, progress)
        } catch (e: Throwable) { dir.deleteRecursively(); throw e }
    }

    /** نموذج من ملف موجود في مجلده (src.ext): يجهز صفحاته ويقرا نصوصه. */
    fun build(c: Context, id: String, name: String, kind: Kind, ext: String, progress: (Int, Int) -> Unit): Template {
        val dir = File(root, "t/$id"); val src = File(dir, "src.$ext")
        val pages = ArrayList<PageInfo>(); val items = ArrayList<Item>(); val glyphs = ArrayList<Glyph>()
        when (kind) {
            Kind.DOCX -> {
                val ps = Docx.paragraphs(src.readBytes())
                ps.forEachIndexed { i, t -> if (t.isNotBlank()) items += Item(i, i, t, RectF(), 100f, if (t.trimEnd().endsWith(":")) Role.LABEL else if (t.contains(":")) Role.VALUE else Role.OTHER, "", 0f, 0f, Color.BLACK, hasArabic(t), i) }
                check(items.isNotEmpty()) { "ملف Word هذا لا يحتوي على نص" }
            }
            Kind.IMAGE -> {
                val b = decode(src, LONG) ?: error("تعذّر فتح الصورة")
                check(b.width >= 40 && b.height >= 40) { "الصورة صغيرة جدًا" }
                save(b, File(dir, "p0.png")); pages += PageInfo(b.width, b.height, 595f, 595f * b.height / b.width)
                progress(0, 1); val (it, g) = Analyze.page(c, b, 0, 0); items += it; glyphs += g; b.recycle()
            }
            Kind.PDF -> {
                ParcelFileDescriptor.open(src, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { r ->
                        check(r.pageCount > 0) { "ملف PDF فارغ" }
                        val n = minOf(r.pageCount, 10)
                        for (i in 0 until n) {
                            progress(i, n)
                            val b = r.openPage(i).use { pg ->
                                val k = LONG.toFloat() / max(pg.width, pg.height)
                                val bm = Bitmap.createBitmap((pg.width * k).toInt(), (pg.height * k).toInt(), Bitmap.Config.ARGB_8888); bm.eraseColor(Color.WHITE)
                                pg.render(bm, null, Matrix().apply { setScale(k, k) }, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                pages += PageInfo(bm.width, bm.height, pg.width.toFloat(), pg.height.toFloat()); bm
                            }
                            save(b, File(dir, "p$i.png"))
                            val (it, g) = Analyze.page(c, b, i, i * 10000); items += it; glyphs += g; b.recycle()
                        }
                    }
                }
            }
        }
        val t = Template(id, name, kind, System.currentTimeMillis(), ext, pages, items, glyphs, System.currentTimeMillis())
        save(t); return t
    }

    fun save(b: Bitmap, f: File) { f.parentFile?.mkdirs(); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    fun decode(f: File, px: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); if (o.outWidth <= 0) return null
        o.inJustDecodeBounds = false; o.inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= px) o.inSampleSize *= 2
        val b = BitmapFactory.decodeFile(f.path, o) ?: return null
        val rot = runCatching { ExifInterface(f.path).rotationDegrees }.getOrDefault(0)
        val k = minOf(1f, px.toFloat() / maxOf(b.width, b.height))
        val base = if (rot == 0 && k >= 1f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(k, k); postRotate(rot.toFloat()) }, true).also { if (it !== b) b.recycle() }
        // صورة فيها شفافية (PNG): نحطوها على ورقة بيضاء
        if (!base.hasAlpha()) return base.copy(Bitmap.Config.ARGB_8888, true).also { if (it !== base) base.recycle() }
        val o2 = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888); o2.eraseColor(Color.WHITE); Canvas(o2).drawBitmap(base, 0f, 0f, null); base.recycle(); return o2
    }

    fun pageBitmap(t: Template, i: Int): Bitmap = BitmapFactory.decodeFile(t.page(i).path, BitmapFactory.Options().apply { inMutable = true }) ?: error("صفحة النموذج مفقودة")

    private fun stamp() = SimpleDateFormat("d/M HH:mm", Locale.US).format(Date())

    /** يطلّع نسخة جديدة بالتعديلات. الأصل ما يتلمسش. */
    suspend fun make(t: Template, edits: Map<Int, Edit>, swaps: List<Swap> = emptyList()): Output = withContext(Dispatchers.IO) {
        check(edits.isNotEmpty() || swaps.isNotEmpty()) { "لم تُجرِ أي تعديل" }
        val id = newId(); val dir = File(root, "o/$id").apply { mkdirs() }
        val changes = edits.mapNotNull { (k, e) -> val it = t.items.firstOrNull { x -> x.id == k } ?: return@mapNotNull null
            when { it.added -> "أُضيف: ${e.text}"; e.text.isBlank() -> "مُسح: ${it.text}"; else -> "${it.text} ← ${e.text}" } } +
            swaps.map { s -> if (s.text.isBlank()) "مُسح: ${s.old}" else "${s.old} ← ${s.text}" + if (s.patch != null) " (جيمناي)" else "" }
        val n = t.outputsCount() + 1
        try {
            val o = when (t.kind) {
                Kind.DOCX -> {
                    File(dir, "out.docx").writeBytes(Docx.edit(t.src.readBytes(), edits.mapValues { it.value.text }))
                    Output(id, t.id, "${t.name} · نسخة $n", t.kind, System.currentTimeMillis(), changes, 0, "docx")
                }
                else -> {
                    val ext = if (t.ext == "jpg") "jpg" else "png"
                    for (i in t.pages.indices) {
                        val src = pageBitmap(t, i); val pe = edits.filterKeys { k -> t.items.firstOrNull { it.id == k }?.page == i }
                        val ps = swaps.filter { it.page == i }
                        val b = if (pe.isEmpty() && ps.isEmpty()) src else Render.page(src, t.items.filter { it.page == i }, pe, t.glyphs.filter { it.page == i }, swaps = ps)
                        File(dir, "p$i.$ext").outputStream().use { b.compress(if (ext == "jpg") Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 95, it) }
                        if (b !== src) b.recycle(); src.recycle()
                    }
                    Output(id, t.id, "${t.name} · نسخة $n", t.kind, System.currentTimeMillis(), changes, t.pages.size, ext)
                }
            }
            save(o); keepEdits(o, edits); touch(t); o
        } catch (e: Throwable) { dir.deleteRecursively(); throw e }
    }

    private fun Template.outputsCount() = outputs.count { it.tpl == id }

    /** نموذج فاضي: يمسح القيم المختارة ويحفظ النتيجة نموذج جديد يتعبّى كل مرة. */
    /** تفريغ نصوص مختارة: تتمسح القيمة، والعنوان اللي قبل النقطتين (لو فيه) يقعد. */
    suspend fun blank(t: Template, ids: Set<Int>): Template {
        val by = t.items.associateBy { it.id }
        return blankWords(t) { item, i -> item in ids && by[item]?.let { it -> !Blank.keepByDefault(it.copy(role = Role.VALUE), Blank.tokens(it.text), i) } == true }
    }

    /** تفريغ كلمة كلمة: erased(نص، رقم الكلمة) = تتمسح. الأصل ما يتلمسش، والنتيجة نموذج جديد «(فاضي)». */
    suspend fun blankWords(t: Template, erased: (Int, Int) -> Boolean): Template = withContext(Dispatchers.IO) {
        val any = t.items.any { it -> Blank.tokens(it.text).indices.any { i -> erased(it.id, i) } }
        check(any) { "اختر ما تريد مسحه" }
        val id = newId(); val dir = File(root, "t/$id").apply { mkdirs() }
        try {
            when (t.kind) {
                Kind.DOCX -> {
                    val ed = t.items.mapNotNull { it -> Blank.docxText(it, erased)?.let { s -> it.page to s } }.toMap()
                    File(dir, "src.docx").writeBytes(Docx.edit(t.src.readBytes(), ed))
                    build(app, id, "${t.name} (فارغ)", Kind.DOCX, "docx") { _, _ -> }
                }
                else -> {
                    val keep = ArrayList<Item>()
                    for (i in t.pages.indices) {
                        val src = pageBitmap(t, i); val orig = Px(src)
                        val its = t.items.filter { it.page == i }
                        val ws = Blank.words(its, orig)
                        save(Blank.apply(orig, its, ws, erased).bitmap(), File(dir, "p$i.png")); src.recycle()
                        keep += Blank.keptItems(its, ws, erased)
                    }
                    t.src.copyTo(File(dir, "src.${t.ext}"), true)
                    val kb = keep.associateBy { it.id }
                    val gl = t.glyphs.filter { g -> kb[g.item]?.let { k -> RectF.intersects(k.box, g.box) } == true }
                    val nt = Template(id, "${t.name} (فارغ)", t.kind, System.currentTimeMillis(), t.ext, t.pages, keep, gl, System.currentTimeMillis())
                    save(nt); nt
                }
            }
        } catch (e: Throwable) { dir.deleteRecursively(); throw e }
    }

    // ===================== الحفظ والإرسال =====================

    private fun shareDir() = File(app.cacheDir, "share").apply { mkdirs() }
    internal fun safe(n: String) = n.replace(Regex("[\\\\/:*?\"<>|]"), "-").take(80)

    /** PDF للنسخة: كل صفحة بمقاسها الأصلي. */
    fun pdf(o: Output): File {
        val t = tpl(o.tpl); val f = File(shareDir(), safe(o.name) + ".pdf")
        val doc = PdfDocument()
        try {
            for (i in 0 until o.pages) {
                val b = BitmapFactory.decodeFile(o.page(i).path) ?: continue
                val info = t?.pages?.getOrNull(i) ?: PageInfo(b.width, b.height, 595f, 595f * b.height / b.width)
                val pw = info.ptW.toInt().coerceAtLeast(1); val ph = info.ptH.toInt().coerceAtLeast(1)
                val pg = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
                pg.canvas.drawBitmap(b, null, RectF(0f, 0f, pw.toFloat(), ph.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                doc.finishPage(pg); b.recycle()
            }
            f.outputStream().use { doc.writeTo(it) }
        } finally { doc.close() }
        return f
    }

    fun images(o: Output): List<File> = (0 until o.pages).map { i -> File(shareDir(), safe(o.name) + (if (o.pages > 1) "-${i + 1}" else "") + ".${o.ext}").also { o.page(i).copyTo(it, true) } }

    /** ملف Word كل نص فيه يتعدّل، والنموذج نفسه (الخطوط والجداول والشعار) صورة وراه. */
    fun word(o: Output): File {
        val f = File(shareDir(), safe(o.name) + ".docx")
        if (o.kind == Kind.DOCX) { o.docx.copyTo(f, true); return f }
        val t = tpl(o.tpl) ?: error("حُذف النموذج الأصلي")
        val edits = editsOf(o)
        val sheets = t.pages.indices.map { i -> sheet(t, i, edits) }
        f.writeBytes(Docx.fromSheets(sheets)); return f
    }

    /** التعديلات المحفوظة مع النسخة (باش نقدروا نطلعوا منها Word). */
    fun editsOf(o: Output): Map<Int, Edit> = runCatching {
        val a = JSONObject(File(o.dir, "edits.json").readText()); a.keys().asSequence().associate { it.toInt() to Edit.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyMap())

    fun keepEdits(o: Output, edits: Map<Int, Edit>) { File(o.dir, "edits.json").writeText(JSONObject().apply { edits.forEach { (k, v) -> put(k.toString(), v.json()) } }.toString()) }

    fun sheet(t: Template, i: Int, edits: Map<Int, Edit>): Docx.Sheet {
        val src = pageBitmap(t, i); val info = t.pages[i]; val k = info.ptW / info.w
        val its = t.items.filter { it.page == i }
        val bg = Render.page(src, its, its.associate { it.id to Edit("") }, emptyList())
        val png = java.io.ByteArrayOutputStream().also { bg.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(); bg.recycle(); src.recycle()
        val texts = its.mapNotNull { it ->
            val e = edits[it.id]; val text = (e?.text ?: it.text).trim(); if (text.isEmpty()) return@mapNotNull null
            val face = Fonts.get(e?.font ?: it.font); val size = it.size * (e?.scale ?: 1f)
            val wPx = Fonts.paint(face, size).measureText(text)
            val w = wPx * k * 1.3f + 8f; val h = size * k * 1.45f
            val x = if (it.rtl) it.box.right * k - w + 3f else it.box.left * k - 3f
            Docx.Text(x.coerceAtLeast(0f), (it.baseline * k - h * .78f).coerceAtLeast(0f), w, h, text, face.word, size * k, it.ink, it.rtl)
        }
        return Docx.Sheet(info.ptW, info.ptH, png, texts)
    }

    /** يحفظ ملف في التنزيلات، مجلد «خانة». */
    fun download(f: File, mime: String): Uri {
        val cv = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, f.name); put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/خانة"); put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val r = app.contentResolver; val u = checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)) { "تعذّر الحفظ في التنزيلات" }
        try { checkNotNull(r.openOutputStream(u)) { "تعذّرت كتابة الملف" }.use { o -> f.inputStream().use { it.copyTo(o) } } } catch (e: Throwable) { runCatching { r.delete(u, null, null) }; throw e }
        r.update(u, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        return u
    }

    /** يحفظ صورة في الاستوديو، ألبوم «خانة». */
    fun gallery(f: File, mime: String): Uri {
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, f.name); put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/خانة"); put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val r = app.contentResolver; val u = checkNotNull(r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)) { "تعذّر الحفظ في الاستوديو" }
        try { checkNotNull(r.openOutputStream(u)) { "تعذّرت كتابة الصورة" }.use { o -> f.inputStream().use { it.copyTo(o) } } } catch (e: Throwable) { runCatching { r.delete(u, null, null) }; throw e }
        r.update(u, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        return u
    }

    fun shareIntent(files: List<File>, mime: String, title: String): Intent {
        val uris = ArrayList(files.map { FileProvider.getUriForFile(app, "ly.emad.khana.files", it) })
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        i.type = mime; i.putExtra(Intent.EXTRA_SUBJECT, title); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(i, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    val mimeDocx = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
}
