package ly.emad.jalib

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class Kind { VIDEO, AUDIO, CONVERT, IMAGE }
enum class St { QUEUED, RUNNING, WAITING, DONE, FAILED, CANCELLED }

data class Job(
    val id: String = UUID.randomUUID().toString().take(12),
    val url: String, val title: String, val thumb: String? = null, val site: String,
    val kind: Kind, val height: Int = 0, val audioFmt: String = "mp3", val subs: Boolean = false,
    val from: Int? = null, val to: Int? = null, val duration: Int = 0,
    val state: St = St.QUEUED, val progress: Float = 0f, val eta: Long = -1, val msg: String = "",
    val tries: Int = 0, val created: Long = System.currentTimeMillis(), val recId: String? = null,
    val size: Long = 0,            // الحجم المتوقع بالبايت (0 = مش معروف): حد الواي فاي
    val autoTitle: Boolean = false, // انضاف من لصق كذا رابط: العنوان يتعرف وقت التحميل
    val item: Int = 0,              // رقم العنصر داخل منشور فيه أكثر من حاجة (0 = الرابط كله)
    val imageUrl: String? = null,   // الصورة بأعلى دقة (منشورات إنستغرام)
    val pref: Boolean = true,       // فضّل H.264/H.265 (تترفع لتيك توك بلا تحويل)
) {
    fun json() = JSONObject().apply {
        put("id", id); put("url", url); put("title", title); put("thumb", thumb ?: ""); put("site", site); put("kind", kind.name)
        put("height", height); put("afmt", audioFmt); put("subs", subs); put("from", from ?: -1); put("to", to ?: -1); put("dur", duration)
        put("state", state.name); put("progress", progress.toDouble()); put("msg", msg); put("tries", tries); put("created", created); put("rec", recId ?: "")
        put("size", size); put("autot", autoTitle); put("item", item); put("img", imageUrl ?: ""); put("pref", pref)
    }
    val active get() = state == St.QUEUED || state == St.RUNNING || state == St.WAITING

    companion object {
        fun from(o: JSONObject) = Job(
            o.getString("id"), o.getString("url"), o.getString("title"), o.optString("thumb").ifBlank { null }, o.optString("site"),
            Kind.valueOf(o.getString("kind")), o.optInt("height"), o.optString("afmt", "mp3"), o.optBoolean("subs"),
            o.optInt("from", -1).takeIf { it >= 0 }, o.optInt("to", -1).takeIf { it >= 0 }, o.optInt("dur"),
            St.valueOf(o.getString("state")), o.optDouble("progress").toFloat(), -1, o.optString("msg"), o.optInt("tries"),
            o.optLong("created"), o.optString("rec").ifBlank { null }, o.optLong("size"), o.optBoolean("autot"),
            o.optInt("item"), o.optString("img").ifBlank { null }, o.optBoolean("pref", true),
        )
    }
}

/** طابور التحميل: محفوظ في الجهاز ويكمل بعد إغلاق التطبيق. */
object Queue {
    val jobs = mutableStateListOf<Job>()
    private lateinit var file: File

    fun load(c: Context) {
        file = File(c.filesDir, "jobs.json")
        val arr = runCatching { JSONArray(file.readText()) }.getOrNull() ?: JSONArray()
        val list = (0 until arr.length()).mapNotNull { runCatching { Job.from(arr.getJSONObject(it)) }.getOrNull() }
        // ما كان جاريًا عند إغلاق التطبيق يرجع للطابور ويكمل من مكانه
        jobs.clear(); jobs.addAll(list.map { if (it.state == St.RUNNING) it.copy(state = St.QUEUED) else it })
    }

    @Synchronized fun save() {
        val arr = JSONArray(); jobs.toList().forEach { arr.put(it.json()) }
        val t = File(file.path + ".tmp"); t.writeText(arr.toString()); t.renameTo(file)
    }

    fun add(c: Context, j: Job) { runOnMain { jobs.add(0, j); save() }; DownloadService.kick(c) }
    fun addAll(c: Context, l: List<Job>) { runOnMain { jobs.addAll(0, l); save() }; DownloadService.kick(c) }

    fun get(id: String) = jobs.firstOrNull { it.id == id }

    fun update(id: String, persist: Boolean = true, f: (Job) -> Job) = runOnMain {
        val i = jobs.indexOfFirst { it.id == id }
        if (i >= 0) { jobs[i] = f(jobs[i]); if (persist) save() }
    }

    fun remove(id: String) = runOnMain { jobs.removeAll { it.id == id }; save() }
    fun clearFinished() = runOnMain { jobs.removeAll { it.state == St.DONE || it.state == St.CANCELLED }; save() }

    fun next(): Job? = jobs.lastOrNull { it.state == St.QUEUED || it.state == St.WAITING }

    /** المهام اللي تستنى دورها، الأقدم أول. */
    fun pending(): List<Job> = jobs.toList().filter { it.state == St.QUEUED || it.state == St.WAITING }.reversed()
}

private val main = android.os.Handler(android.os.Looper.getMainLooper())
fun runOnMain(f: () -> Unit) {
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) f() else {
        val l = java.util.concurrent.CountDownLatch(1); main.post { try { f() } finally { l.countDown() } }; l.await()
    }
}
