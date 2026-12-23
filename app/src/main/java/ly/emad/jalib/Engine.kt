package ly.emad.jalib

import android.content.Context
import android.net.Uri
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Quality(val height: Int, val size: Long)
data class Entry(val url: String, val title: String)

/** ما يعرفه التطبيق عن الرابط قبل التحميل. */
data class Info(
    val url: String, val title: String, val thumb: String?, val duration: Int, val site: String,
    val qualities: List<Quality>, val audioSize: Long, val hasSubs: Boolean,
    val playlist: Boolean = false, val entries: List<Entry> = emptyList(),
)

/** للاختبارات فقط: معلومات جاهزة بدل الجلب من الموقع (فاضية في الاستعمال العادي). */
object TestHooks { @Volatile var info: Info? = null; @Volatile var err: String? = null }

/** ليش الجلب طاح، لو السبب حساب إنستغرام (مش خطأ عادي). */
enum class Gate { NONE, IG_LOGIN, IG_VISITOR_LIMIT, IG_EXPIRED, IG_BLOCKED }

/** محرك yt-dlp: الجلب والتحميل والتحويل والتحديث. */
object Engine {
    @Volatile var ready = false; private set
    @Volatile var initError: String? = null; private set
    private val lock = Any()
    // تحديث المحرك يكتب فوق ملف yt-dlp: ما يصيرش وفي جلب ولا تحميل شغال (كان يطيّح أول جلب بعد فتح جالب)
    private val rw = java.util.concurrent.locks.ReentrantReadWriteLock()
    fun <T> using(f: () -> T): T { rw.readLock().lock(); try { return f() } finally { rw.readLock().unlock() } }

    fun init(c: Context) {
        synchronized(lock) {
            if (ready) return
            try {
                YoutubeDL.getInstance().init(c.applicationContext)
                FFmpeg.getInstance().init(c.applicationContext)
                ready = true; initError = null
            } catch (t: Throwable) { initError = t.message ?: t.toString(); throw t }
        }
    }

    fun version(c: Context): String = runCatching {
        init(c)
        val r = YoutubeDLRequest(emptyList<String>()); r.addOption("--version")
        using { YoutubeDL.getInstance().execute(r).out }.trim().lines().last().trim()
    }.getOrDefault("؟")

    fun update(c: Context, waitSec: Long = 60): String {
        init(c)
        if (!rw.writeLock().tryLock(waitSec, java.util.concurrent.TimeUnit.SECONDS)) throw IllegalStateException("في تحميل شغال، المحرك يتحدّث بعد ما يكمل")
        try {
            val st = synchronized(lock) { YoutubeDL.getInstance().updateYoutubeDL(c.applicationContext) }
            return st?.name ?: "DONE"
        } finally { rw.writeLock().unlock() }
    }

    /** المحرك المدمج في التطبيق يقدم بسرعة، فيتحدّث تلقائيًا مرة في اليوم. */
    fun autoUpdate(c: Context) {
        val sp = c.getSharedPreferences("engine", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - sp.getLong("upd", 0) < 20 * 3600_000L) return
        // نمسك نفس القفل حتى لا يبدأ تحميل والمحرك يُستبدل
        runCatching { update(c, waitSec = 5) }.onSuccess { sp.edit().putLong("upd", System.currentTimeMillis()).apply(); android.util.Log.i("jalib", "engine auto-update: $it") }
            .onFailure { android.util.Log.w("jalib", "engine auto-update failed: ${it.message}") }
    }

    fun cookieFile(c: Context) = File(c.filesDir, "cookies.txt")

    fun common(c: Context, r: YoutubeDLRequest) {
        r.addOption("--no-mtime")
        r.addOption("--socket-timeout", "20")
        r.addOption("--retries", "10")
        r.addOption("--fragment-retries", "10")
        r.addOption("--no-cache-dir")
        // المحرك يكتب فوق ملف الكوكيز بعد كل تشغيل (وممكن يمسح الجلسة)، فنرجعوه من حسابات المواقع قبل كل طلب
        Cookies.sync(c)
        val ck = cookieFile(c)
        if (ck.length() > 40) r.addOption("--cookies", ck.absolutePath)
    }

    /** يجلب العنوان والصورة والجودات وأحجامها، أو محتوى القائمة إن كان الرابط قائمة تشغيل. */
    fun info(c: Context, url: String): Info {
        init(c)
        val r = YoutubeDLRequest(url)
        r.addOption("-J"); r.addOption("--flat-playlist")
        if (isSingleVideo(url)) r.addOption("--no-playlist")
        common(c, r)
        val out = using { YoutubeDL.getInstance().execute(r).out }
        val line = out.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") } ?: throw IllegalStateException("لم يرجع المحرك أي معلومات")
        return parse(url, JSONObject(line))
    }

    private fun isSingleVideo(url: String) = url.contains("v=") || url.contains("youtu.be/") || url.contains("/shorts/")

    fun parse(url: String, j: JSONObject): Info {
        val site = siteOf(j.optString("extractor_key"), j.optString("webpage_url", url))
        val title = j.optString("title").ifBlank { j.optString("id").ifBlank { "مقطع" } }
        if (j.optString("_type") == "playlist") {
            val es = j.optJSONArray("entries") ?: JSONArray()
            val list = (0 until es.length()).mapNotNull { i ->
                val e = es.optJSONObject(i) ?: return@mapNotNull null
                val u = e.optString("url").ifBlank { e.optString("webpage_url") }.ifBlank { null } ?: return@mapNotNull null
                Entry(if (u.startsWith("http")) u else "https://www.youtube.com/watch?v=$u", e.optString("title").ifBlank { "مقطع ${i + 1}" })
            }
            return Info(url, title, thumbOf(j), 0, site, emptyList(), 0, false, true, list)
        }
        val dur = j.optDouble("duration", 0.0).toInt()
        val fs = j.optJSONArray("formats") ?: JSONArray()
        var bestAudio = 0L
        var single = 0L
        val list = (0 until fs.length()).mapNotNull { fs.optJSONObject(it) }
        for (f in list) {
            val size = sizeOf(f, dur); single = maxOf(single, size)
            if (f.optString("vcodec", "none") == "none" && f.optString("acodec", "none") != "none") bestAudio = maxOf(bestAudio, size)
        }
        val vid = HashMap<Int, Long>()
        for (f in list) {
            val h = f.optInt("height", 0)
            if (f.optString("vcodec", "none") == "none" || h <= 0) continue
            val size = sizeOf(f, dur)
            // الصيغ التي بلا صوت يُضاف لها حجم الصوت لأنها تُدمج معه
            val total = if (size <= 0) 0L else if (f.optString("acodec", "none") == "none") size + bestAudio else size
            vid[h] = maxOf(vid[h] ?: 0L, total)
        }
        if (fs.length() == 0) single = sizeOf(j, dur)
        val qs = vid.entries.map { (h, s) -> Quality(h, s) }
            .groupBy { bucket(it.height) }.map { (b, l) -> Quality(b, l.maxOf { it.size }) }
            .sortedByDescending { it.height }
        val qualities = qs.ifEmpty { listOf(Quality(0, single)) }
        val subs = (j.optJSONObject("subtitles")?.length() ?: 0) > 0
        return Info(url, title, thumbOf(j), dur, site, qualities, if (bestAudio > 0) bestAudio else single / 8, subs)
    }

    private fun thumbOf(j: JSONObject): String? {
        j.optString("thumbnail").takeIf { it.startsWith("http") }?.let { return it }
        val ts = j.optJSONArray("thumbnails") ?: return null
        return (ts.length() - 1 downTo 0).firstNotNullOfOrNull { ts.optJSONObject(it)?.optString("url")?.takeIf { u -> u.startsWith("http") } }
    }

    private fun sizeOf(f: JSONObject, dur: Int): Long {
        val s = f.optLong("filesize", 0).takeIf { it > 0 } ?: f.optLong("filesize_approx", 0)
        if (s > 0) return s
        val tbr = f.optDouble("tbr", 0.0)
        return if (tbr > 0 && dur > 0) (tbr * 125 * dur).toLong() else 0
    }

    fun bucket(h: Int) = when {
        h >= 2000 -> 2160; h >= 1400 -> 1440; h >= 1000 -> 1080; h >= 700 -> 720
        h >= 460 -> 480; h >= 340 -> 360; h >= 220 -> 240; else -> 144
    }

    fun qualityLabel(h: Int) = when (h) { 0 -> "أفضل جودة"; 2160 -> "4K"; 1440 -> "2K"; else -> "${h}p" }

    fun siteOf(key: String, url: String): String {
        val k = key.lowercase()
        val host = runCatching { Uri.parse(url).host ?: "" }.getOrDefault("").lowercase().removePrefix("www.").removePrefix("m.")
        return when {
            k.startsWith("youtube") || host.contains("youtu") -> "youtube"
            k.startsWith("tiktok") || host.contains("tiktok") -> "tiktok"
            k.startsWith("instagram") || host.contains("instagram") -> "instagram"
            k.startsWith("facebook") || host.contains("facebook") || host.contains("fb.watch") -> "facebook"
            k.startsWith("snapchat") || host.contains("snapchat") -> "snapchat"
            k == "twitter" || k.startsWith("twitter") || host == "x.com" || host.contains("twitter") -> "x"
            url.startsWith("file:") -> "local"
            else -> host.ifBlank { "web" }
        }
    }

    /** يبني طلب التحميل من خيارات المهمة. */
    fun request(c: Context, j: Job, dir: File): YoutubeDLRequest {
        val r = YoutubeDLRequest(j.url)
        val name = if (j.kind == Kind.CONVERT) safe(j.title) else "%(title).90B"
        r.addOption("-o", File(dir, "$name.%(ext)s").absolutePath)
        r.addOption("--no-playlist")
        r.addOption("--newline")
        common(c, r)
        when (j.kind) {
            Kind.VIDEO -> {
                val h = j.height
                val f = if (h > 0) "bv*[height<=$h][ext=mp4]+ba[ext=m4a]/bv*[height<=$h]+ba/b[height<=$h]/bv*+ba/b"
                else "bv*[ext=mp4]+ba[ext=m4a]/bv*+ba/b"
                r.addOption("-f", f)
                r.addOption("--merge-output-format", "mp4")
                if (j.subs) { r.addOption("--write-subs"); r.addOption("--sub-langs", "ar.*,en.*"); r.addOption("--embed-subs") }
            }
            Kind.AUDIO, Kind.CONVERT -> {
                if (j.kind == Kind.CONVERT) r.addOption("--enable-file-urls") else r.addOption("-f", "ba/b")
                r.addOption("-x")
                r.addOption("--audio-format", j.audioFmt)
                r.addOption("--audio-quality", if (j.audioFmt == "mp3") "320K" else "0")
                r.addOption("--embed-metadata")
                // صورة المقطع تتحط غلاف للصوت (لو للمقطع صورة)، والفنان من اسم القناة
                if (j.kind == Kind.AUDIO) { r.addOption("--embed-thumbnail"); r.addOption("--convert-thumbnails", "jpg") }
            }
        }
        if (j.from != null && j.to != null && j.to > j.from) {
            r.addOption("--download-sections", "*${j.from}-${j.to}")
            r.addOption("--force-keyframes-at-cuts")
        }
        return r
    }

    fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), " ").trim().take(90).ifBlank { "مقطع" }

    /** رسالة واضحة بالعربي بدل نص الخطأ الطويل. */
    fun friendly(msg: String?): String {
        val m = msg ?: return "تعذّر التحميل"
        return when {
            m.contains("not a bot", true) -> "يوتيوب رفض الطلب مؤقتًا. حدّث المحرك من الإعدادات أو جرّب بعد شوي"
            m.contains("Sign in to confirm", true) || m.contains("login required", true) || m.contains("log in", true) ->
                "الموقع يطلب تسجيل دخول. سجّل من الإعدادات ← حسابات المواقع"
            m.contains("Private", true) -> "المقطع خاص ولا يمكن الوصول إليه"
            m.contains("Unsupported URL", true) -> "هذا الرابط غير مدعوم أو لا يحتوي فيديو"
            m.contains("Unable to download", true) || m.contains("timed out", true) || m.contains("Network", true) ||
                m.contains("getaddrinfo", true) || m.contains("Connection", true) -> "انقطع الاتصال بالإنترنت"
            m.contains("Requested format is not available", true) -> "الجودة المطلوبة غير متوفرة"
            m.contains("DRM", true) -> "المقطع محمي ولا يمكن تحميله"
            else -> m.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("ERROR") }?.removePrefix("ERROR:")?.trim()?.take(160)
                ?: m.trim().lines().last().take(160)
        }
    }

    private val igGated = listOf("available to everyone", "certain audiences", "Restricted Video", "empty media response",
        "login required", "registered users", "rate-limit", "redirected to the login page", "log in")

    /** هل الريل يبيله دخول لإنستغرام، ولا الدخول انتهى، ولا حتى الحساب ممنوع منه. */
    fun gate(c: Context, msg: String?): Gate {
        val m = msg ?: return Gate.NONE
        if (!m.contains("[Instagram", true) || isNetwork(m)) return Gate.NONE
        val logged = Cookies.has(c, "instagram")
        // جلسة منتهية: المحرك يقول صراحة، أو إنستغرام يرجّع صفحة دخول بدل البيانات
        if (m.contains("cookies are no longer valid", true) || (logged && (m.contains("Failed to parse JSON", true) || m.contains("redirected to the login page", true))))
            return Gate.IG_EXPIRED
        if (logged) return if (m.contains("ERROR", true)) Gate.IG_BLOCKED else Gate.NONE
        // مقيّد حسب العمر أو البلد، ولا إنستقرام قافل الجلب كزائر (كثرة طلبات من نفس الشبكة)
        if (listOf("available to everyone", "certain audiences", "Restricted Video", "registered users").any { m.contains(it, true) }) return Gate.IG_LOGIN
        return if (igGated.any { m.contains(it, true) }) Gate.IG_VISITOR_LIMIT else Gate.NONE
    }

    /** هل المهمة تستنى الواي فاي: الخيار شغّال، والشبكة بالبيانات، والحجم فوق الحد (الحجم المجهول يتحسب كبير). */
    fun waitsForWifi(wifiOnly: Boolean, metered: Boolean, limitMb: Int, size: Long): Boolean =
        wifiOnly && metered && (limitMb <= 0 || size <= 0 || size > limitMb * 1_000_000L)

    /** اسم المقطع من سطر المحرك «Destination: …/الاسم.mp4» (للروابط اللي تنضاف للطابور قبل ما نعرفوا عنوانها). */
    fun titleFromLine(line: String): String? {
        val m = Regex("""Destination: (.+)$""").find(line.trim()) ?: return null
        val n = java.io.File(m.groupValues[1]).name.substringBeforeLast('.').replace(Regex("""\.f[\w-]+$"""), "").trim()
        return n.takeIf { it.isNotBlank() }
    }

    fun isNetwork(msg: String?): Boolean {
        val m = msg ?: return false
        return listOf("timed out", "Network is unreachable", "getaddrinfo", "Connection reset", "Connection refused", "Temporary failure",
            "Read timed out", "Remote end closed", "IncompleteRead", "No address associated", "Errno 101", "Errno 7").any { m.contains(it, true) }
    }
}
