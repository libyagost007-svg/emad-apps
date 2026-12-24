package ly.emad.laqta

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Native speech engine (whisper.cpp). One run at a time. */
object Whisper {
    @JvmStatic external fun nInit(path: String, turbo: Boolean): Long
    @JvmStatic external fun nFree(ctx: Long)
    @JvmStatic external fun nStop(on: Boolean)
    @JvmStatic external fun nProgress(): Int
    @JvmStatic external fun nRun(ctx: Long, pcm: FloatArray, prompt: String, threads: Int, audioCtx: Int): ByteArray?
    /** The engine is built for processors of the last few years; older ones get a clear message, not a crash. */
    fun problem(): String? {
        if (Build.SUPPORTED_ABIS.firstOrNull()?.startsWith("arm64") == true) { val info = runCatching { File("/proc/cpuinfo").readText() }.getOrDefault(""); if (info.isNotEmpty() && listOf("asimddp", "fphp", "i8mm").any { !info.contains(" $it") }) return "معالج هذا الهاتف لا يدعم كتابة الكلام تلقائيًا" }
        return if (runCatching { System.loadLibrary("laqtaasr") }.isFailure) "تعذّر تشغيل محرك الكلام" else null
    }
}

enum class Model(val file: String, val bytes: Long, val ar: String, val turbo: Boolean) {
    FAST("ggml-small-q8_0.bin", 264_464_607, "السريع", false), EXACT("ggml-large-v3-turbo-q8_0.bin", 874_188_075, "الدقيق", true);
    val url get() = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$file"
    fun at(c: Context) = File(c.getExternalFilesDir("speech"), file)
    fun ready(c: Context) = at(c).length() == bytes
    /** The system reserves the whole size before the first byte, so the file gets its real name only when it is complete. */
    fun part(c: Context) = File(at(c).path + ".${System.currentTimeMillis()}.part")
    fun sweep(c: Context) { at(c).parentFile?.listFiles()?.forEach { if (it.name.startsWith(file)) it.delete() } }
}

/** The system's own downloader fetches the engine: it survives a closed app and a lost network, and costs us nothing meanwhile. */
object Fetch {
    sealed interface S { data object None : S; data class Going(val pct: Int, val waiting: String?) : S; data class Bad(val say: String) : S }
    private fun pref(c: Context) = c.getSharedPreferences("laqta", 0)
    fun start(c: Context, m: Model, wifiOnly: Boolean): String? {
        if (m.ready(c)) return null
        val free = c.getExternalFilesDir(null)?.usableSpace ?: 0; if (free < m.bytes + 100L * 1048576) return "المساحة غير كافية: يحتاج المحرك إلى ${Sums.mb(m.bytes)} والمتاح ${Sums.mb(free)}"
        stop(c, m); m.sweep(c)
        val d = c.getSystemService(DownloadManager::class.java)
        val id = d.enqueue(DownloadManager.Request(Uri.parse(m.url)).setTitle("لقطة: محرك كتابة الكلام ${m.ar}").setDestinationUri(Uri.fromFile(m.part(c))).setAllowedOverMetered(!wifiOnly).setAllowedOverRoaming(false).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE))
        pref(c).edit().putLong("dl_${m.name}", id).apply(); return null
    }
    fun stop(c: Context, m: Model) { val id = pref(c).getLong("dl_${m.name}", -1); if (id >= 0) { c.getSystemService(DownloadManager::class.java).remove(id); m.sweep(c); pref(c).edit().remove("dl_${m.name}").apply() } }
    fun look(c: Context, m: Model): S {
        val id = pref(c).getLong("dl_${m.name}", -1); if (id < 0) return S.None
        c.getSystemService(DownloadManager::class.java).query(DownloadManager.Query().setFilterById(id)).use { q ->
            if (q == null || !q.moveToFirst()) { pref(c).edit().remove("dl_${m.name}").apply(); return S.None }
            fun n(k: String) = q.getLong(q.getColumnIndexOrThrow(k))
            val done = n(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR); val pct = (done * 100 / m.bytes).toInt().coerceIn(0, 100)
            return when (n(DownloadManager.COLUMN_STATUS).toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> { val f = q.getString(q.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))?.let { Uri.parse(it).path }?.let { File(it) }
                    if (f != null && f.length() == m.bytes && f.renameTo(m.at(c))) { pref(c).edit().remove("dl_${m.name}").apply(); S.None } else { stop(c, m); S.Bad("وصل الملف ناقصًا، أعد التنزيل") } }
                DownloadManager.STATUS_FAILED -> { val r = n(DownloadManager.COLUMN_REASON).toInt(); stop(c, m); S.Bad(if (r == DownloadManager.ERROR_INSUFFICIENT_SPACE) "المساحة غير كافية للمحرك" else "تعذّر التنزيل، تحقّق من الاتصال ثم أعد المحاولة") }
                DownloadManager.STATUS_PAUSED -> S.Going(pct, if (n(DownloadManager.COLUMN_REASON).toInt() == DownloadManager.PAUSED_QUEUED_FOR_WIFI) "بانتظار شبكة Wi-Fi" else "بانتظار الاتصال")
                DownloadManager.STATUS_PENDING -> S.Going(pct, "بانتظار الاتصال")
                else -> S.Going(pct, null)
            }
        }
    }
}

object Captions {
    const val HINT = "كلام باللهجة الليبية من بنغازي. السلام عليكم، شن الأخبار، باهي، توا، هلبا، نبي، قداش، دينار."
    private const val SHIFT = 180L // the engine marks a word slightly late

    class Stopped : Exception()
    private val one = java.util.concurrent.locks.ReentrantLock() // a new hearing waits until the stopped one has left the engine

    /** Words of one clip, in the clip's own source time. [wait] is asked between pieces so that nothing runs while the app is out of sight. */
    fun hear(c: Context, clip: Clip, model: Model, names: String, stop: () -> Boolean, wait: () -> Unit, progress: (Float) -> Unit): List<Word> {
        Whisper.problem()?.let { throw Media.Bad(it) }
        while (!one.tryLock(100, java.util.concurrent.TimeUnit.MILLISECONDS)) if (stop()) throw Stopped()
        try { return listen(c, clip, model, names, stop, wait, progress) } finally { one.unlock() }
    }
    private fun listen(c: Context, clip: Clip, model: Model, names: String, stop: () -> Boolean, wait: () -> Unit, progress: (Float) -> Unit): List<Word> {
        Whisper.nStop(false); if (stop()) throw Stopped(); val ctx = Whisper.nInit(model.at(c).path, model.turbo); if (ctx == 0L) { model.at(c).delete(); throw Media.Bad("ملف المحرك تالف، أعد تنزيله") }
        val old = Process.getThreadPriority(Process.myTid())
        try {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY) }
            val cores = Runtime.getRuntime().availableProcessors(); val threads = min(4, max(2, cores / 2)); val out = ArrayList<Word>(); var at = clip.inMs
            while (at < clip.outMs) {
                if (stop()) throw Stopped(); wait()
                val pcm = Media.sound(c, clip.uri, 16000, at, min(clip.outMs, at + 28_000), stop) ?: if (stop()) throw Stopped() else throw Media.Bad("تعذّرت قراءة صوت المقطع")
                val last = at + 28_000 >= clip.outMs; val n = if (last) pcm.size else calm(pcm)
                if (n < 1600) { if (last) break; at += 28_000; continue }
                if (!silent(pcm, n)) {
                    val raw = Whisper.nRun(ctx, if (n < 16000) pcm.copyOf(16000) else pcm.copyOf(n), (names.trim() + " " + HINT).trim().take(700), threads, 0)
                    if (stop()) throw Stopped(); if (raw == null) throw Media.Bad("توقّف محرك الكتابة قبل أن يكتمل، أعد المحاولة"); add(out, words(raw, at, at + n / 16))
                }
                at += max(1000, n / 16); progress(((at - clip.inMs).toFloat() / (clip.outMs - clip.inMs)).coerceIn(0f, 1f))
            }
            return out
        } finally { Whisper.nFree(ctx); runCatching { Process.setThreadPriority(old) } }
    }
    /** A cut in the quietest moment of the last five seconds, so that no word is split. */
    fun calm(a: FloatArray): Int { val win = 1600; var best = a.size; var e0 = Double.MAX_VALUE; var s = max(0, a.size - 16000 * 5)
        while (s + win <= a.size) { var e = 0.0; for (i in s until s + win step 2) e += a[i] * a[i]; if (e < e0) { e0 = e; best = s + win / 2 }; s += win / 2 }; return best }
    fun silent(a: FloatArray, n: Int): Boolean { var p = 0f; for (i in 0 until n step 3) p = max(p, abs(a[i])); return p < .006f }

    /** Pieces to words. A piece that opens with a space opens a word; letters can be split between pieces, so bytes are joined first. */
    fun words(raw: ByteArray, fromMs: Long, toMs: Long): List<Word> {
        val out = ArrayList<Word>(); val buf = java.io.ByteArrayOutputStream(); var a = -1L; var p = 0.0; var n = 0
        fun close() { val t = buf.toString("UTF-8").trim(); buf.reset(); if (t.isNotEmpty() && a >= 0) { if (t.all { !it.isLetterOrDigit() } && out.isNotEmpty()) out[out.lastIndex] = out.last().let { it.copy(t = it.t + t) } else out += Word(t, a, a, p / max(1, n) >= .55) }; a = -1; p = 0.0; n = 0 }
        var i = 0
        while (i < raw.size) {
            var e = i; while (e < raw.size && raw[e] != 10.toByte()) e++
            if (raw[i] == '#'.code.toByte()) close() else {
                val t1 = (i until e).first { raw[it] == 9.toByte() }; val t2 = (t1 + 1 until e).first { raw[it] == 9.toByte() }
                val at = String(raw, i, t1 - i).toLong() * 10; val pr = String(raw, t1 + 1, t2 - t1 - 1).toInt() / 1000.0
                if (t2 + 1 < e) { if (raw[t2 + 1] == 32.toByte()) close(); if (a < 0) a = max(fromMs, fromMs + at - SHIFT); buf.write(raw, t2 + 1, e - t2 - 1); p += pr; n++ }
            }
            i = e + 1
        }
        close()
        for (k in out.indices) { val s = if (k > 0) max(out[k].a, out[k - 1].a + 40) else out[k].a; out[k] = out[k].copy(a = min(s, toMs)) }
        return clean(out.mapIndexed { k, w -> w.copy(b = min(max(w.a + 80, out.getOrNull(k + 1)?.a ?: (w.a + 600)), w.a + 1200)) })
    }
    private val junk = listOf("ترجمة نانسي قنقر", "نانسي قنقر", "اشتركوا في القناة", "اشترك في القناة", "شكرا للمشاهدة", "شكرا على المشاهدة", "لا تنسوا الاشتراك").map { it.split(" ") }
    private fun bare(s: String) = s.filter { it.isLetterOrDigit() }.replace("شكراً", "شكرا")
    /** Sentences the engine makes up in silence, and a word it repeats when it gets stuck. */
    fun clean(ws: List<Word>): List<Word> {
        val o = ArrayList(ws); for (j in junk) { var i = 0; while (i + j.size <= o.size) if (j.indices.all { bare(o[i + it].t) == bare(j[it]) }) repeat(j.size) { o.removeAt(i) } else i++ }
        var i = 0
        while (i < o.size) { for (n in 1..4) { var r = 1; while (i + (r + 1) * n <= o.size && (0 until n).all { bare(o[i + it].t) == bare(o[i + r * n + it].t) }) r++; if (r >= 3) repeat((r - 1) * n) { o.removeAt(i + n) } }; i++ }
        return o.filter { w -> !(w.t.startsWith("[") || w.t.startsWith("(") || w.t.contains('♪')) }
    }
    private fun add(all: ArrayList<Word>, got: List<Word>) { val a = all.takeLast(got.size).joinToString("") { bare(it.t) }; if (got.isNotEmpty() && got.size > 2 && a == got.joinToString("") { bare(it.t) }) return; all += got }
}
