package ly.emad.matn.fonts

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import ly.emad.matn.FontFiles
import ly.emad.matn.model.Face
import ly.emad.matn.model.FontProbe
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.security.MessageDigest

/** خط أضافه المستخدم. [gone] حُذف ملفه وبقي اسمه، لأن مستندًا قد يستعمله. */
data class OwnFont(val face: Face, val name: String, val arabic: Boolean, val latin: Boolean, val bold: Boolean, val size: Long, val hash: String, val gone: Boolean = false)

/** نتيجة قراءة ملف اختاره المستخدم، قبل أن يُضاف. */
sealed interface Picked {
    class Ready(val file: File, val fileName: String, val font: OwnFont) : Picked
    class No(val why: Why, val fileName: String, val size: Long = 0, val missing: Long = 0, val name: String = "") : Picked
    enum class Why { EMPTY, TYPE, DAMAGED, NO_LETTERS, BIG, SPACE, READ, SAME }
}

/** ملفات خطوط المستخدم داخل مساحة التطبيق وحدها، وقائمتها بجانبها. لا يخرج منها شيء. */
class OwnFontFiles private constructor(private val app: Context) {
    private val dir = File(app.filesDir, "fonts"); private val list = File(dir, "list.json"); private val inbox = File(app.cacheDir, "font-in")
    private val _all = MutableStateFlow(load()); val all: StateFlow<List<OwnFont>> = _all
    private val _revision = MutableStateFlow(0); val revision: StateFlow<Int> = _revision
    val here get() = _all.value.filter { !it.gone }
    fun of(f: Face) = _all.value.firstOrNull { it.face === f }
    fun file(f: Face): File? = if (of(f)?.gone == false) File(dir, f.code).takeIf { it.exists() } else null
    fun bytes(): Long = here.sumOf { it.size }

    /** قائمة تالفة لا توقف التطبيق: ما لا يُقرأ منها يُترك. */
    private fun load(): List<OwnFont> = try {
        val a = JSONArray(list.readText()); (0 until a.length()).mapNotNull { i -> val o = a.optJSONObject(i) ?: return@mapNotNull null; val f = Face.of(o.optString("code"))?.takeIf { it.own } ?: return@mapNotNull null
            OwnFont(f, o.optString("name").ifBlank { f.code }, o.optBoolean("ar"), o.optBoolean("en"), o.optBoolean("bold"), o.optLong("size"), o.optString("hash"), o.optBoolean("gone") || !File(dir, f.code).exists()) }.distinctBy { it.face }
    } catch (_: Exception) { emptyList() }
    private fun store(l: List<OwnFont>) {
        dir.mkdirs(); val t = File(dir, "list.new"); val a = JSONArray(); for (x in l) a.put(JSONObject().put("code", x.face.code).put("name", x.name).put("ar", x.arabic).put("en", x.latin).put("bold", x.bold).put("size", x.size).put("hash", x.hash).put("gone", x.gone))
        t.outputStream().use { it.write(a.toString().toByteArray()); it.fd.sync() }; if (!t.renameTo(list)) throw IOException("rename"); _all.value = l
    }

    /** ينسخ الملف إلى مكان مؤقت ويفحصه كاملًا. لا يُضاف شيء هنا. */
    suspend fun read(uri: Uri): Picked = withContext(Dispatchers.IO) {
        var name = ""; var said = -1L
        try { app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { q -> if (q.moveToFirst()) { name = q.getString(0).orEmpty(); if (!q.isNull(1)) said = q.getLong(1) } } } catch (_: Exception) { }
        if (name.isEmpty()) name = uri.lastPathSegment?.substringAfterLast('/').orEmpty(); name = name.take(80)
        if (said > LIMIT) return@withContext Picked.No(Picked.Why.BIG, name, said)
        val free = app.filesDir.usableSpace - SPARE; if (said > 0 && said * 2 > free) return@withContext Picked.No(Picked.Why.SPACE, name, said, said * 2 - free)
        inbox.mkdirs(); inbox.listFiles()?.forEach { it.delete() }; val f = File(inbox, "font"); val sha = MessageDigest.getInstance("SHA-256"); var n = 0L
        try { (app.contentResolver.openInputStream(uri) ?: throw IOException("closed")).use { s -> f.outputStream().use { o -> val b = ByteArray(65536)
            while (true) { val k = s.read(b); if (k < 0) break; n += k; if (n > LIMIT) { f.delete(); return@withContext Picked.No(Picked.Why.BIG, name, n) }; o.write(b, 0, k); sha.update(b, 0, k) } } }
        } catch (e: Exception) { f.delete(); return@withContext Picked.No(if (full(e) || app.filesDir.usableSpace < SPARE) Picked.Why.SPACE else Picked.Why.READ, name, maxOf(n, said), maxOf(0, maxOf(n, said) * 2 + SPARE - app.filesDir.usableSpace)) }
        val hash = sha.digest().joinToString("") { "%02x".format(it) }
        here.firstOrNull { it.hash == hash }?.let { f.delete(); return@withContext Picked.No(Picked.Why.SAME, name, n, name = it.name) }
        val info = try { RandomAccessFile(f, "r").use { r -> if (n == 0L) throw FontProbe.Refused(FontProbe.Bad.EMPTY); FontProbe.read(r.channel.map(FileChannel.MapMode.READ_ONLY, 0, n)) } } catch (e: FontProbe.Refused) { f.delete(); return@withContext Picked.No(Picked.Why.valueOf(e.why.name), name, n) }
        catch (_: Exception) { f.delete(); return@withContext Picked.No(Picked.Why.READ, name, n) }
        // آخر حكم للنظام نفسه: خط لا يفتحه الهاتف تالف عندنا
        if (FontFiles.trial(app, f) == null) { f.delete(); return@withContext Picked.No(Picked.Why.DAMAGED, name, n) }
        val title = info.name.ifBlank { name.substringBeforeLast('.').ifBlank { name } }
        // الملف نفسه، أو خط بالاسم نفسه حُذف ملفه، يأخذ رمزه القديم، فترجع المستندات التي استعملته إلى شكلها
        val old = _all.value.firstOrNull { it.gone && it.hash == hash } ?: _all.value.firstOrNull { it.gone && it.name == title }
        Picked.Ready(f, name, OwnFont(old?.face ?: Face.of(Face.OWN + hash.take(16))!!, title, info.arabic, info.latin, info.bold, n, hash))
    }
    /** يضيف ما فُحص. false إن لم يتسع الهاتف. */
    suspend fun keep(p: Picked.Ready): Boolean = withContext(Dispatchers.IO) { try {
        dir.mkdirs(); val to = File(dir, p.font.face.code); if (!p.file.renameTo(to)) { p.file.copyTo(to, true); p.file.delete() }
        store(_all.value.filter { it.face !== p.font.face } + p.font); FontFiles.forget(p.font.face); _revision.value++; true
    } catch (_: IOException) { false } }
    fun drop(p: Picked.Ready) { p.file.delete() }
    suspend fun remove(f: Face) = withContext(Dispatchers.IO) { val x = of(f) ?: return@withContext; store(_all.value.map { if (it === x) x.copy(gone = true) else it }); File(dir, f.code).delete(); FontFiles.forget(f); _revision.value++ }
    suspend fun clear() = withContext(Dispatchers.IO) { val old = _all.value; dir.deleteRecursively(); inbox.deleteRecursively(); _all.value = emptyList(); for (x in old) FontFiles.forget(x.face); _revision.value++ }
    private fun full(e: Throwable) = generateSequence(e) { it.cause }.any { "ENOSPC" in it.message.orEmpty() || "EDQUOT" in it.message.orEmpty() }

    companion object {
        const val LIMIT = 30L * 1024 * 1024; const val SPARE = 20L * 1024 * 1024
        @SuppressLint("StaticFieldLeak") @Volatile private var one: OwnFontFiles? = null
        fun of(c: Context): OwnFontFiles = one ?: synchronized(this) { one ?: OwnFontFiles(c.applicationContext).also { one = it } }
    }
}
