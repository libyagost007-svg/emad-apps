package ly.emad.jalib

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Rec(
    val id: String = UUID.randomUUID().toString().take(12), val title: String, val site: String, val audio: Boolean,
    val uri: String, val size: Long, val duration: Int, val date: Long = System.currentTimeMillis(), val mime: String,
    val thumb: String? = null, val name: String,
    val vc: String = "",   // فحص الصيغة (جالب 1.7): «ok:H.264 · 720×1280» أو «bad:VP9 · 1080×1920»، فاضي = ما تفحصش
) {
    /** مخفي من المعرض: الملف في مكان جالب الخاص. */
    val hidden get() = uri.startsWith("file:")
    val image get() = mime.startsWith("image")
    fun json() = JSONObject().apply {
        put("id", id); put("title", title); put("site", site); put("audio", audio); put("uri", uri); put("size", size)
        put("dur", duration); put("date", date); put("mime", mime); put("thumb", thumb ?: ""); put("name", name); put("vc", vc)
    }
    companion object {
        fun from(o: JSONObject) = Rec(o.getString("id"), o.getString("title"), o.optString("site"), o.optBoolean("audio"), o.getString("uri"),
            o.optLong("size"), o.optInt("dur"), o.optLong("date"), o.optString("mime"), o.optString("thumb").ifBlank { null }, o.optString("name"), o.optString("vc"))
    }
}

/** المكتبة: كل ما حُمّل، والملفات نفسها في «الأفلام/جالب» و«الموسيقى/جالب» فتظهر في المعرض والمشغلات أيضًا. */
object Library {
    val items = mutableStateListOf<Rec>()
    private lateinit var file: File

    fun load(c: Context) {
        file = File(c.filesDir, "library.json")
        val arr = runCatching { JSONArray(file.readText()) }.getOrNull() ?: JSONArray()
        items.clear(); items.addAll((0 until arr.length()).mapNotNull { runCatching { Rec.from(arr.getJSONObject(it)) }.getOrNull() })
    }

    @Synchronized fun save() {
        val arr = JSONArray(); items.toList().forEach { arr.put(it.json()) }
        val t = File(file.path + ".tmp"); t.writeText(arr.toString()); t.renameTo(file)
    }

    /** ينقل الملف المكتمل إلى ذاكرة الجهاز العامة ويضيفه للمكتبة. */
    fun publish(c: Context, f: File, j: Job): Rec {
        val ext = f.extension.lowercase()
        val img = j.kind == Kind.IMAGE || ext in setOf("jpg", "jpeg", "png", "webp")
        val audio = !img && (j.kind != Kind.VIDEO || ext in setOf("mp3", "m4a", "opus", "ogg", "aac", "wav", "flac"))
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: if (img) "image/jpeg" else if (audio) "audio/mpeg" else "video/mp4"
        val dur = j.to?.let { t -> t - (j.from ?: 0) } ?: j.duration
        if (!audio && !img && Prefs.hideVideos) {
            // الفيديوهات مخفية من المعرض: تتحفظ في مكان جالب الخاص، وتتشاف من المكتبة بس
            val dst = unique(hiddenDir(c), f.name)
            if (!f.renameTo(dst)) { f.inputStream().use { i -> dst.outputStream().use { i.copyTo(it, 1 shl 16) } } }
            val rec = Rec(title = j.title, site = j.site, audio = false, uri = Uri.fromFile(dst).toString(), size = dst.length(), duration = dur, mime = mime, thumb = j.thumb, name = dst.name)
            runOnMain { items.add(0, rec); save() }
            return rec
        }
        val col = when { img -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            audio -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) }
        // الصور في «Pictures/جالب»: ألبوم جالب في المعرض جنب الفيديوهات
        val dir = when { img -> "Pictures/جالب"; audio -> "Music/جالب"; else -> "Movies/جالب" }
        val name = f.name
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, dir); put(MediaStore.MediaColumns.IS_PENDING, 1)
            put(MediaStore.MediaColumns.TITLE, j.title)
        }
        val cr = c.contentResolver
        val uri = cr.insert(col, cv) ?: throw IllegalStateException("تعذّر الحفظ في ذاكرة الجهاز")
        try {
            cr.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o, 1 shl 16) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) { cr.delete(uri, null, null); throw t }
        val rec = Rec(title = j.title, site = j.site, audio = audio, uri = uri.toString(), size = f.length(), duration = dur, mime = mime, thumb = j.thumb, name = name)
        runOnMain { items.add(0, rec); save() }
        return rec
    }

    fun setVc(id: String, vc: String) = runOnMain { val k = items.indexOfFirst { it.id == id }; if (k >= 0 && items[k].vc != vc) { items[k] = items[k].copy(vc = vc); save() } }

    /**
     * يحط الفيديو المصلّح مكان القديم في ألبوم جالب، أو جنبه لو keep.
     * لو الملف مش ملك جالب (من نسخة قديمة انمسحت) ننزلوا نسخة جديدة ونحاولوا نمسحوا القديم.
     */
    fun replaceFile(c: Context, r: Rec, f: File, keep: Boolean, vc: String) {
        val newName = r.name.substringBeforeLast('.').ifBlank { Engine.safe(r.title) } + ".mp4"
        if (r.hidden) {
            val old = File(Uri.parse(r.uri).path!!)
            val dst = if (keep) unique(hiddenDir(c), newName) else File(old.parentFile, newName)
            val tmp = File(dst.path + ".tmp"); f.inputStream().use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 16) } }
            if (!keep && old != dst) old.delete()
            tmp.renameTo(dst)
            val nr = r.copy(uri = Uri.fromFile(dst).toString(), size = dst.length(), mime = "video/mp4", name = dst.name, vc = vc).let { if (keep) it.copy(id = UUID.randomUUID().toString().take(12), title = r.title + " (متوافق)") else it }
            runOnMain { if (keep) items.add(0, nr) else { val k = items.indexOfFirst { it.id == r.id }; if (k >= 0) items[k] = nr }; save() }
            return
        }
        // نسخة جديدة أول، والقديم ينمسح بس بعد ما الجديد يكمل: لو الجوال سكّر جالب في النص يبقى الأصلي سليم
        val cr = c.contentResolver
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, newName); put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/جالب"); put(MediaStore.MediaColumns.IS_PENDING, 1); put(MediaStore.MediaColumns.TITLE, r.title)
        }
        val uri = cr.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv) ?: throw IllegalStateException("تعذّر الحفظ في المعرض")
        try {
            cr.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o, 1 shl 16) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) { cr.delete(uri, null, null); throw t }
        if (!keep) runCatching { cr.delete(Uri.parse(r.uri), null, null) }
        val nr = r.copy(uri = uri.toString(), size = f.length(), mime = "video/mp4", name = newName, vc = vc).let { if (keep) it.copy(id = UUID.randomUUID().toString().take(12), title = r.title + " (متوافق)") else it }
        runOnMain { if (keep) items.add(0, nr) else { val k = items.indexOfFirst { it.id == r.id }; if (k >= 0) items[k] = nr }; save() }
    }

    fun delete(c: Context, r: Rec) {
        if (r.hidden) runCatching { File(Uri.parse(r.uri).path!!).delete() }
        else runCatching { c.contentResolver.delete(Uri.parse(r.uri), null, null) }
        runOnMain { items.removeAll { it.id == r.id }; save() }
    }

    /** يحذف من القائمة ما حذفه المستخدم من المعرض. */
    fun prune(c: Context) {
        val gone = items.filter { r ->
            if (r.hidden) !File(Uri.parse(r.uri).path ?: "").exists()
            else runCatching { c.contentResolver.openFileDescriptor(Uri.parse(r.uri), "r")?.close(); false }.getOrDefault(true)
        }
        if (gone.isNotEmpty()) runOnMain { items.removeAll(gone.toSet()); save() }
    }

    // ———————— إخفاء فيديوهات جالب من المعرض ————————

    /** مكان جالب الخاص: أندرويد ما يفهرسهوش، فالمعرض ما يشوفهوش. ينمسح لو انمسح جالب. */
    fun hiddenDir(c: Context): File = File(c.getExternalFilesDir(null) ?: c.filesDir, "Movies/جالب").apply { mkdirs() }

    private fun unique(dir: File, name: String): File {
        var f = File(dir, name); var i = 2
        while (f.exists()) { f = File(dir, name.substringBeforeLast('.') + " ($i)." + name.substringAfterLast('.', "mp4")); i++ }
        return f
    }

    data class Moved(val ok: Int, val failed: Int)

    /**
     * يخبّي فيديوهات جالب من المعرض (hide = true) أو يرجعهم (false)، ملف ملف:
     * ينسخ، يتأكد إن الحجم نفسه، وبعدين يمسح القديم. لو التطبيق تسكّر في النص، اللي ما كملش يقعد في مكانه القديم سليم.
     */
    fun moveVideos(c: Context, hide: Boolean, progress: (Int, Int) -> Unit = { _, _ -> }): Moved {
        val todo = items.toList().filter { !it.audio && !it.image && it.hidden != hide }
        var ok = 0; var failed = 0
        todo.forEachIndexed { i, r ->
            progress(i, todo.size)
            val res = runCatching { if (hide) hideOne(c, r) else showOne(c, r) }
            res.onSuccess { nr -> runOnMain { val k = items.indexOfFirst { it.id == r.id }; if (k >= 0) { items[k] = nr; save() } }; ok++ }
                .onFailure { android.util.Log.w("jalib", "move ${r.name}: ${it.message}"); failed++ }
        }
        progress(todo.size, todo.size)
        return Moved(ok, failed)
    }

    private fun hideOne(c: Context, r: Rec): Rec {
        val cr = c.contentResolver
        val src = Uri.parse(r.uri)
        val dst = unique(hiddenDir(c), r.name.ifBlank { "${Engine.safe(r.title)}.mp4" })
        try {
            cr.openInputStream(src)!!.use { i -> dst.outputStream().use { i.copyTo(it, 1 shl 16) } }
            val want = runCatching { cr.openFileDescriptor(src, "r")!!.use { it.statSize } }.getOrDefault(-1L)
            check(want <= 0 || dst.length() == want) { "النسخة ناقصة" }
            // لو ما قدرناش نمسحوه من المعرض (مثلاً تحمّل قبل ما يتعاود تركيب جالب)، نرجعوا كيف ما كان
            check(cr.delete(src, null, null) > 0) { "تعذّر حذفه من المعرض" }
        } catch (t: Throwable) { dst.delete(); throw t }
        return r.copy(uri = Uri.fromFile(dst).toString(), size = dst.length(), name = dst.name)
    }

    private fun showOne(c: Context, r: Rec): Rec {
        val f = File(Uri.parse(r.uri).path!!)
        check(f.exists()) { "الملف غير موجود" }
        val cr = c.contentResolver
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(MediaStore.MediaColumns.MIME_TYPE, r.mime.ifBlank { "video/mp4" })
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/جالب"); put(MediaStore.MediaColumns.IS_PENDING, 1); put(MediaStore.MediaColumns.TITLE, r.title)
        }
        val uri = cr.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv) ?: throw IllegalStateException("تعذّر الحفظ في المعرض")
        try {
            cr.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o, 1 shl 16) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) { cr.delete(uri, null, null); throw t }
        f.delete()
        return r.copy(uri = uri.toString())
    }

    // ———————— حالات واتساب ————————

    const val STATUS_DIR = "DCIM/جالب حالات"

    /** ينسخ حالة من مجلد واتساب لألبوم «جالب حالات» في المعرض. */
    fun saveStatus(c: Context, src: Uri, name: String, mime: String) {
        val video = mime.startsWith("video") || name.endsWith(".mp4", true)
        val col = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val cr = c.contentResolver
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime.ifBlank { if (video) "video/mp4" else "image/jpeg" })
            put(MediaStore.MediaColumns.RELATIVE_PATH, STATUS_DIR); put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = cr.insert(col, cv) ?: throw IllegalStateException("تعذّر الحفظ في المعرض")
        try {
            cr.openInputStream(src)!!.use { i -> cr.openOutputStream(uri)!!.use { i.copyTo(it, 1 shl 16) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) { cr.delete(uri, null, null); throw t }
    }
}
