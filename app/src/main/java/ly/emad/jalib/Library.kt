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
) {
    fun json() = JSONObject().apply {
        put("id", id); put("title", title); put("site", site); put("audio", audio); put("uri", uri); put("size", size)
        put("dur", duration); put("date", date); put("mime", mime); put("thumb", thumb ?: ""); put("name", name)
    }
    companion object {
        fun from(o: JSONObject) = Rec(o.getString("id"), o.getString("title"), o.optString("site"), o.optBoolean("audio"), o.getString("uri"),
            o.optLong("size"), o.optInt("dur"), o.optLong("date"), o.optString("mime"), o.optString("thumb").ifBlank { null }, o.optString("name"))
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
        val audio = j.kind != Kind.VIDEO || ext in setOf("mp3", "m4a", "opus", "ogg", "aac", "wav", "flac")
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: if (audio) "audio/mpeg" else "video/mp4"
        val col = if (audio) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val dir = if (audio) "Music/جالب" else "Movies/جالب"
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
        val dur = j.to?.let { t -> t - (j.from ?: 0) } ?: j.duration
        val rec = Rec(title = j.title, site = j.site, audio = audio, uri = uri.toString(), size = f.length(), duration = dur, mime = mime, thumb = j.thumb, name = name)
        runOnMain { items.add(0, rec); save() }
        return rec
    }

    fun delete(c: Context, r: Rec) {
        runCatching { c.contentResolver.delete(Uri.parse(r.uri), null, null) }
        runOnMain { items.removeAll { it.id == r.id }; save() }
    }

    /** يحذف من القائمة ما حذفه المستخدم من المعرض. */
    fun prune(c: Context) {
        val gone = items.filter { r -> runCatching { c.contentResolver.openFileDescriptor(Uri.parse(r.uri), "r")?.close(); false }.getOrDefault(true) }
        if (gone.isNotEmpty()) runOnMain { items.removeAll(gone.toSet()); save() }
    }
}
