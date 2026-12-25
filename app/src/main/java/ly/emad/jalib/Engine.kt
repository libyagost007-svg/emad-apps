package ly.emad.jalib

import android.content.Context
import android.net.Uri
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** compat = في الجودة هذي نسخة H.264/H.265 (تترفع لتيك توك وغيره بلا تحويل). */
data class Quality(val height: Int, val size: Long, val compat: Boolean = true)
/** مقطع من قائمة. index = رقمه داخل المنشور (لمنشورات إنستغرام اللي ما لعناصرها روابط)، image = صورة مش فيديو. */
data class Entry(val url: String, val title: String, val index: Int = 0, val image: Boolean = false, val thumb: String? = null, val imageUrl: String? = null)

/** ما يعرفه التطبيق عن الرابط قبل التحميل. */
data class Info(
    val url: String, val title: String, val thumb: String?, val duration: Int, val site: String,
    val qualities: List<Quality>, val audioSize: Long, val hasSubs: Boolean,
    val playlist: Boolean = false, val entries: List<Entry> = emptyList(),
    val image: Boolean = false, val imageUrl: String? = null, val imageW: Int = 0, val imageH: Int = 0,   // منشور صورة (إنستغرام)
) {
    val hasVideo get() = !image && (!playlist || entries.any { !it.image })
}

/** للاختبارات فقط: معلومات جاهزة بدل الجلب من الموقع (فاضية في الاستعمال العادي). */
/** أوقات آخر جلب بالملي ثانية (تجربة السرعة تقراها، والسجل يكتبها): وين راح الوقت قبل ما تبان الخيارات. */
object Speed {
    @Volatile var last: Map<String, Long> = emptyMap()
    /** من ضغطة الجلب لين تبان الخيارات: وقت الضغطة، ووقت وصول البيانات، وأول رسم للخيارات. */
    @Volatile var tapAt = 0L; @Volatile var gotAt = 0L; @Volatile var shownAt = 0L
    fun put(m: Map<String, Long>) { last = m; android.util.Log.i("jalib-speed", m.entries.joinToString(" ") { "${it.key}=${it.value}" }) }
}

object TestHooks { @Volatile var info: Info? = null; @Volatile var err: String? = null; @Volatile var refresh: Info? = null; @Volatile var fetches = 0 }

/** ليش الجلب طاح، لو السبب حساب إنستغرام (مش خطأ عادي). */
enum class Gate { NONE, IG_LOGIN, IG_VISITOR_LIMIT, IG_EXPIRED, IG_BLOCKED }

/** محرك yt-dlp: الجلب والتحميل والتحويل والتحديث. */
object Engine {
    @Volatile var ready = false; private set
    @Volatile var initError: String? = null; private set
    private val lock = Any()
    // تحديث المحرك يكتب فوق ملف yt-dlp: ما يصيرش وفي جلب ولا تحميل شغال (كان يطيّح أول جلب بعد فتح جالب)
    private val rw = java.util.concurrent.locks.ReentrantReadWriteLock()
    fun <T> using(f: () -> T): T { rw.readLock().lock(); try { return f() } finally { rw.readLock().unlock(); appContext?.let { installPending(it) } } }
    @Volatile private var appContext: Context? = null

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

    /**
     * تحديث المحرك (1.6): ينزل النسخة الجديدة في ملف جانبي من غير ما يقفل شي، فالجلب والتحميل ما يستنوهش أبدًا
     * (في 1.5 كان يقفل وهو ينزّل 3 ميقا، وعلى نت بطيء الجلب الأول بعد فتح جالب يستنى دقايق).
     * التركيب نفسه لحظة (تبديل اسم ملف)، ويصير لما ما فيش جلب ولا تحميل شغال، لأن المحرك يقرا ملفه وهو شغال.
     */
    fun update(c: Context, waitSec: Long = 60): String {
        init(c); appContext = c.applicationContext
        val sp = c.getSharedPreferences("engine", Context.MODE_PRIVATE)
        val json = JSONObject(java.net.URL("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest").openConnection().apply { connectTimeout = 10_000; readTimeout = 15_000 }
            .getInputStream().use { it.readBytes().decodeToString() })
        val tag = json.getString("tag_name")
        val cur = sp.getString("ver", null) ?: YoutubeDL.getInstance().version(c)
        if (tag == cur && !pendingFile(c).exists()) return "ALREADY_UP_TO_DATE"
        if (tag != cur) {
            val assets = json.getJSONArray("assets")
            val url = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == "yt-dlp" }?.optString("browser_download_url")
                ?: throw IllegalStateException("لا يوجد ملف للمحرك في الإصدار الجديد")
            val tmp = File(c.cacheDir, "yt-dlp.download")
            java.net.URL(url).openConnection().apply { connectTimeout = 10_000; readTimeout = 30_000 }.getInputStream().use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 16) } }
            val head = tmp.inputStream().use { val h = ByteArray(2); it.read(h); h }
            if (tmp.length() < 1_000_000 || head[0] != '#'.code.toByte() || head[1] != '!'.code.toByte()) { tmp.delete(); throw IllegalStateException("ملف المحرك ناقص") }
            tmp.renameTo(pendingFile(c)); sp.edit().putString("pending", tag).apply()
        }
        // التحديث اليدوي يستنى شوية لين يخلص الشغال؛ التلقائي يركّب لما يفضى (آخر جلب أو تحميل)
        return if (installPending(c, waitSec)) "DONE" else "PENDING"
    }

    private fun pendingFile(c: Context) = File(c.noBackupFilesDir, "youtubedl-android/yt-dlp.next")

    /** يركّب النسخة اللي نزلت لو ما فيش جلب ولا تحميل شغال. يرجع true لو ركّبها. */
    fun installPending(c: Context, waitSec: Long = 0): Boolean {
        val f = pendingFile(c)
        if (!f.exists()) return false
        if (!rw.writeLock().tryLock(waitSec, java.util.concurrent.TimeUnit.SECONDS)) return false
        try {
            if (!f.exists()) return false
            // المحرك الدافي ماسك الملف القديم: نسكروه، ويرجع يشتغل بالجديد
            Warm.stop()
            val dir = File(c.noBackupFilesDir, "youtubedl-android/yt-dlp").apply { mkdirs() }
            if (!f.renameTo(File(dir, "yt-dlp"))) return false
            if (Warm.wanted) Thread({ Warm.start(c) }, "warm").start()
            val sp = c.getSharedPreferences("engine", Context.MODE_PRIVATE)
            sp.edit().putString("ver", sp.getString("pending", null)).remove("pending").apply()
            android.util.Log.i("jalib", "engine updated to ${sp.getString("ver", "?")}")
            return true
        } finally { rw.writeLock().unlock() }
    }

    /** المحرك المدمج في التطبيق يقدم بسرعة، فيتحدّث تلقائيًا مرة في اليوم. */
    fun autoUpdate(c: Context) {
        val sp = c.getSharedPreferences("engine", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - sp.getLong("upd", 0) < 20 * 3600_000L) return
        // نمسك نفس القفل حتى لا يبدأ تحميل والمحرك يُستبدل
        runCatching { update(c, waitSec = 0) }.onSuccess { sp.edit().putLong("upd", System.currentTimeMillis()).apply(); android.util.Log.i("jalib", "engine auto-update: $it") }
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

    // ذاكرة قصيرة (10 دقايق، في الذاكرة بس): نفس الرابط ما يتجابش مرتين، والجلب المسبق (لما ينسخ رابط) يلقاه جاهز
    private const val KEEP_MS = 10 * 60_000L
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Info>>()
    private val inflight = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.FutureTask<Info>>()
    fun forget() { cache.clear() }

    /** يجيب البيانات مرة وحدة لكل رابط: لو فيه جلب شغال لنفس الرابط (مثلاً جلب مسبق)، يستناه بدل ما يبدا ثاني. */
    fun info(c: Context, url: String): Info {
        val key = url.trim()
        if (Snap.hook != null) return fetchInfo(c, key)   // ردود الاختبار الجاهزة: بلا ذاكرة
        cache[key]?.let { (t, i) -> if (System.currentTimeMillis() - t < KEEP_MS) { Speed.put(mapOf("cache" to 1L, "total" to 0L)); return i } else cache.remove(key) }
        val mine = java.util.concurrent.FutureTask { fetchInfo(c, key) }
        val task = inflight.putIfAbsent(key, mine) ?: mine
        if (task === mine) try { mine.run() } finally { inflight.remove(key, mine) }
        val r = try { task.get() } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
        cache[key] = System.currentTimeMillis() to r
        if (cache.size > 30) cache.entries.minByOrNull { it.value.first }?.let { cache.remove(it.key) }
        return r
    }

    /** جلب مسبق: لما ينسخ رابط ويطلع سؤال «تحميله؟»، نبداو نجيبوا بياناته على طول، فلما يقول نعم تبان الخيارات فورًا. */
    fun prefetch(c: Context, url: String) {
        val key = url.trim()
        if (cache.containsKey(key) || inflight.containsKey(key)) return
        Thread({ runCatching { info(c.applicationContext, key) } }, "prefetch").start()
    }

    /** يجلب العنوان والصورة والجودات وأحجامها، أو محتوى القائمة إن كان الرابط قائمة تشغيل. */
    private fun fetchInfo(c: Context, url: String): Info {
        // قصص سناب: المحرك ما يعرفهاش وسناب يرفضه، نجيبوها بالمتصفح المخفي (Snap.kt)
        if (Snap.handles(url)) return Snap.info(c, url)
        val t0 = System.currentTimeMillis()
        init(c)
        val tInit = System.currentTimeMillis()
        val r = YoutubeDLRequest(url)
        r.addOption("-J"); r.addOption("--flat-playlist")
        if (isSingleVideo(url)) r.addOption("--no-playlist")
        // منشورات الصور: المحرك يقول «ما فيش فيديو» ويوقف. بهذا يكمل ويرجّع الصور بأحجامها
        if (isInstagram(url)) r.addOption("--ignore-no-formats-error")
        common(c, r)
        var tLock = 0L
        var warm = 0L; val f0 = Warm.fails
        val out = using {
            tLock = System.currentTimeMillis()
            // المحرك الدافي لو جاهز (بلا تشغيل بايثون من الصفر)، وإلا الطريقة العادية
            Warm.run(r.buildCommand() + listOf("--ffmpeg-location", File(c.applicationInfo.nativeLibraryDir, "libffmpeg.so").absolutePath))?.also { warm = 1 }
                ?: YoutubeDL.getInstance().execute(r).out
        }
        val tExec = System.currentTimeMillis()
        val line = out.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") } ?: throw IllegalStateException("لم يرجع المحرك أي معلومات")
        val res = parse(url, JSONObject(line))
        val tEnd = System.currentTimeMillis()
        Speed.put(mapOf("warm" to warm, "warmFail" to (Warm.fails - f0).toLong(), "init" to tInit - t0, "lock" to tLock - tInit, "exec" to tExec - tLock, "parse" to tEnd - tExec, "total" to tEnd - t0))
        return res
    }

    fun isInstagram(url: String) = runCatching { Uri.parse(url).host?.contains("instagram.com") == true }.getOrDefault(false) || url.contains("instagram.com/")

    private fun isSingleVideo(url: String) = url.contains("v=") || url.contains("youtu.be/") || url.contains("/shorts/")

    fun parse(url: String, j: JSONObject): Info {
        val site = siteOf(j.optString("extractor_key"), j.optString("webpage_url", url))
        val title = j.optString("title").ifBlank { j.optString("id").ifBlank { "مقطع" } }
        val ig = isInstagram(url) || j.optString("extractor_key").startsWith("Instagram")
        val owner = j.optString("channel").ifBlank { j.optString("uploader") }
        if (j.optString("_type") == "playlist") {
            val es = j.optJSONArray("entries") ?: JSONArray()
            val list = (0 until es.length()).mapNotNull { i ->
                val e = es.optJSONObject(i) ?: return@mapNotNull null
                val u = e.optString("url").ifBlank { e.optString("webpage_url") }.ifBlank { null }
                if (ig && !e.optString("url").startsWith("http") || u == null) {
                    // عنصر داخل منشور إنستغرام: ما عندهش رابط، يتحمّل برقمه من نفس المنشور
                    if (!ig) return@mapNotNull null
                    val img = isImage(e)
                    val best = bestThumb(e)
                    return@mapNotNull Entry(url, (if (img) "صورة ${i + 1}" else "فيديو ${i + 1}") + (if (owner.isNotBlank()) " · $owner" else ""),
                        index = i + 1, image = img, thumb = best?.first ?: thumbOf(e), imageUrl = if (img) best?.first else null)
                }
                Entry(if (u.startsWith("http")) u else "https://www.youtube.com/watch?v=$u", e.optString("title").ifBlank { "مقطع ${i + 1}" })
            }
            return Info(url, if (ig && owner.isNotBlank()) "منشور $owner (${list.size})" else title, thumbOf(j) ?: list.firstOrNull()?.thumb, 0, site, emptyList(), 0, false, true, list)
        }
        if (ig && isImage(j)) {
            val best = bestThumb(j)
            val cap = j.optString("description").lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(60)
            val t = cap?.takeIf { it.isNotBlank() } ?: if (owner.isNotBlank()) "صورة من $owner" else "صورة إنستقرام"
            return Info(url, t, best?.first, 0, site, emptyList(), 0, false, image = true, imageUrl = best?.first, imageW = best?.second ?: 0, imageH = best?.third ?: 0)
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
        val good = HashSet<Int>()   // جودات فيها H.264/H.265
        for (f in list) {
            val vc = if (f.isNull("vcodec")) "" else f.optString("vcodec")
            // إنستغرام: النسخ الكاملة (فيديو وصوت في ملف واحد) بلا ترميز ولا ارتفاع معروف، وقسناها H.264 بـ 720×1280 (12-25)
            if (site == "instagram" && vc.isBlank() && f.optInt("height", 0) <= 0 && !f.optString("format_id").startsWith("dash")) good += bucket(1280)
            if (COMPAT.containsMatchIn(vc)) f.optInt("height", 0).takeIf { it > 0 }?.let { good += bucket(it) }
        }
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
            .groupBy { bucket(it.height) }.map { (b, l) -> Quality(b, l.maxOf { it.size }, b in good) }
            .sortedByDescending { it.height }
        val qualities = qs.ifEmpty { listOf(Quality(0, single)) }
        val subs = (j.optJSONObject("subtitles")?.length() ?: 0) > 0
        return Info(url, title, thumbOf(j), dur, site, qualities, if (bestAudio > 0) bestAudio else single / 8, subs)
    }

    /** المنشور صورة: ما فيه حتى صيغة فيديو، وفيه صور. */
    fun isImage(j: JSONObject): Boolean {
        val fs = j.optJSONArray("formats")
        val video = fs != null && (0 until fs.length()).mapNotNull { fs.optJSONObject(it) }.any { f ->
            f.optString("vcodec", "none") != "none" || f.optInt("height", 0) > 0 || f.optString("ext") == "mp4" || f.optString("url").contains(".mp4") }
        return !video && (j.optJSONArray("thumbnails")?.length() ?: 0) > 0 && j.optString("url").isBlank()
    }

    /**
     * أعلى دقة من صور المنشور: الرابط والعرض والطول.
     * إنستغرام (بلا دخول) ما يعطيش العرض والطول، فنقروهم من الرابط نفسه: stp=…_p1080x1080 أو _s640x640،
     * والنسخ المقصوصة مربع (c0.240.1440.1440a) نتجنبوها، والرابط اللي ما فيهش حجم هو الصورة الأصلية بحجمها الكامل.
     */
    fun bestThumb(j: JSONObject): Triple<String, Int, Int>? {
        val ts = j.optJSONArray("thumbnails") ?: return null
        val all = (0 until ts.length()).mapNotNull { ts.optJSONObject(it) }.filter { it.optString("url").startsWith("http") }
        if (all.isEmpty()) return null
        return all.maxByOrNull { thumbScore(it.optString("url"), it.optInt("width", 0), it.optInt("height", 0)) }!!
            .let { Triple(it.optString("url"), it.optInt("width", 0), it.optInt("height", 0)) }
    }

    fun thumbScore(u: String, w: Int = 0, h: Int = 0): Long {
        val stp = Regex("""[?&]stp=([^&]+)""").find(u)?.groupValues?.get(1) ?: ""
        val crop = Regex("""(^|_)c\d+\.\d+\.\d+\.\d+a""").containsMatchIn(stp)
        val size = Regex("""_[ps](\d+)x(\d+)""").find(stp)?.let { it.groupValues[1].toLong() * it.groupValues[2].toLong() }
        val area = when { w > 0 && h > 0 -> w.toLong() * h; size != null -> size; stp.isNotEmpty() || u.contains("cdninstagram") || u.contains("fbcdn") -> 100_000_000L; else -> 1L }
        return if (crop) area / 1000 else area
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

    private val COMPAT = Regex("^(avc|h264|hev|hvc|h265)", RegexOption.IGNORE_CASE)
    private val THR = linkedMapOf(2160 to 2000, 1440 to 1400, 1080 to 1000, 720 to 700, 480 to 460, 360 to 340, 240 to 220, 144 to 0)

    /**
     * اختيار الصيغة (جالب 1.7). h = الجودة المختارة (اسم الخانة: 1080 تعني ارتفاع 1000 إلى 1399).
     * pref: الجودة هذي فيها نسخة H.264/H.265، فنفضلوها على VP9/AV1 بنفس الجودة (تترفع لتيك توك بلا تحويل):
     * H.264/H.265 (الأعلى دقة بينهم) مع AAC، ثم مع أي صوت، ثم النسخة الكاملة (إنستغرام: ترميزها مش مكتوب وهي H.264)،
     * ثم بلا صوت (المنشور ما فيه صوت أصلاً). بعدها أي ترميز بنفس الجودة (يتحول بعد التحميل)، وبعدها أقل.
     * مجرّبة على روابط عامة في المعمل قبل البناء.
     */
    fun select(h: Int, pref: Boolean): String {
        val c = "[vcodec~='^(avc|h264|hev|hvc|h265)']"
        val r: String; val ru: String; val tail: String
        if (h <= 0) { r = ""; ru = ""; tail = "bv*+ba/b" } else {
            val lo = THR[h] ?: 0; val hi = THR.values.filter { it > lo }.minOrNull() ?: 100000
            r = "[height>=$lo][height<$hi]"; ru = "[height>=?$lo][height<?$hi]"; tail = "bv*[height<$hi]+ba/b[height<$hi]/bv*+ba/b"
        }
        val comp = listOf("bv*$r$c+ba[acodec^=mp4a]", "bv*$r$c+ba", "b$r$c", "b$ru[vcodec^=?avc][acodec!=?none]", "bv*$r$c")
        val rest = if (h > 0) listOf("bv*$r+ba[ext=m4a]", "bv*$r+ba", "b$r") else emptyList()
        return ((if (pref) comp else emptyList()) + rest + tail).joinToString("/")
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
        // سناب: المحرك ياخذ ملف اللقطة نفسه (رابط sc-cdn اللي جبناه من الصفحة)، والاسم من عنوان القصة
        val snap = j.site == "snapchat" && j.imageUrl != null && j.kind != Kind.IMAGE && j.kind != Kind.CONVERT
        val r = YoutubeDLRequest(if (snap) j.imageUrl!! else j.url)
        if (snap) r.addOption("--referer", "https://www.snapchat.com/")
        val name = if (j.kind == Kind.CONVERT || snap) safe(j.title) else "%(title).90B"
        r.addOption("-o", File(dir, "$name.%(ext)s").absolutePath)
        // فيديو داخل منشور فيه أكثر من حاجة: نجيبوه برقمه
        if (j.item > 0) r.addOption("--playlist-items", j.item.toString()) else r.addOption("--no-playlist")
        r.addOption("--newline")
        common(c, r)
        when (j.kind) {
            Kind.VIDEO -> {
                r.addOption("-f", select(j.height, j.pref))
                r.addOption("--merge-output-format", "mp4")
                if (j.subs) { r.addOption("--write-subs"); r.addOption("--sub-langs", "ar.*,en.*"); r.addOption("--embed-subs") }
            }
            Kind.IMAGE -> {}   // الصور تتحمل مباشرة (DownloadService.image)، مش من المحرك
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
            m.contains("not a bot", true) -> "رفض يوتيوب الطلب مؤقتًا. حدّث المحرك من الإعدادات أو حاول بعد قليل"
            m.contains("Sign in to confirm", true) || m.contains("login required", true) || m.contains("log in", true) || m.contains("registered users", true) ->
                "الموقع يطلب تسجيل الدخول. سجّل الدخول من الإعدادات ← حسابات المواقع"
            m.contains("no video in this post", true) || m.contains("No video formats found", true) || m.contains("no video in", true) ->
                "هذا الرابط لا يحتوي على فيديو أو صور قابلة للتحميل"
            m.contains("stories", true) && m.contains("instagram", true) -> "قصص إنستقرام تتطلب تسجيل الدخول. سجّل الدخول من الإعدادات ← حسابات المواقع"
            m.contains("Private", true) || m.contains("only available for registered users who follow", true) -> "المنشور خاص، ولا يراه إلا متابعو صاحبه"
            m.contains("SNAP:ended") -> "انتهت هذه القصة. تبقى قصص سناب 24 ساعة فقط"
            m.contains("SNAP:nostory") -> "لا توجد لهذا الحساب قصة عامة الآن، أو قصته للأصدقاء فقط"
            m.contains("SNAP:nouser") -> "هذا الحساب غير موجود في سناب، أو الرابط ناقص"
            m.contains("SNAP:timeout") -> "لم يفتح سناب القصة في الوقت المحدد. حاول مرة أخرى"
            m.contains("Unsupported URL", true) -> "هذا الرابط غير مدعوم أو لا يحتوي فيديو"
            m.contains("Requested format is not available", true) -> "الجودة المطلوبة غير متوفرة"
            m.contains("HTTP Error 404", true) || m.contains("Video unavailable", true) || m.contains("has been removed", true) || m.contains("does not exist", true) || m.contains("not available", true) ->
                "المقطع محذوف أو غير متاح الآن"
            // رفض الموقع (403/429) قبل النت: «Unable to download webpage: HTTP Error 403» مش انقطاع نت (كان يطلع هكي في سناب)
            m.contains("HTTP Error 403", true) || m.contains("HTTP Error 429", true) || m.contains("rate-limit", true) || m.contains("rate limit", true) -> "رفض الموقع الطلب مؤقتًا. حاول بعد قليل"
            isNetwork(m) -> "انقطع الاتصال بالإنترنت"
            m.contains("DRM", true) -> "المقطع محمي ولا يمكن تحميله"
            m.contains("Unable to extract", true) || m.contains("Failed to parse", true) || m.contains("KeyError", true) || m.contains("Traceback", true) ->
                "غيّر الموقع طريقته. حدّث المحرك من الإعدادات وحاول من جديد"
            m.contains("لم يُعثر") || m.contains("تعذّر") -> m.trim().lines().last().take(160)
            // أي خطأ ثاني: رسالة عربية واضحة بدل سطر المحرك بالإنجليزي (السطر الأصلي في سجل التطبيق)
            else -> { android.util.Log.w("jalib", "engine error: ${m.takeLast(400)}"); "تعذّر جلب هذا الرابط. تأكد أنه يفتح لديك، وإن كان يفتح فحدّث المحرك من الإعدادات" }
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
            "Read timed out", "Remote end closed", "IncompleteRead", "No address associated", "Errno 101", "Errno 7",
            "Unable to resolve host", "failed to connect", "SocketTimeout", "SSLException", "unexpected end of stream",
            "ERR_INTERNET_DISCONNECTED", "ERR_NAME_NOT_RESOLVED", "ERR_CONNECTION_", "ERR_TIMED_OUT", "ERR_NETWORK_CHANGED", "ERR_ADDRESS_UNREACHABLE", "ERR_PROXY_CONNECTION_FAILED").any { m.contains(it, true) }
    }
}
