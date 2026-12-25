package ly.emad.jalib

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.IBinder
import android.os.PowerManager
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import kotlin.concurrent.thread

/** خدمة التحميل في الخلفية: تشتغل حتى لو قفلت التطبيق، مهمة وحدة في كل مرة، وتكمل من مكانها لو انقطع النت. */
class DownloadService : Service() {
    @Volatile private var worker: Thread? = null
    private val stateLock = Any()
    @Volatile private var lastStart = 0
    @Volatile private var sessionDone = 0   // كم مهمة خلصت من بداية هالدفعة: «2 من 4» في الإشعار
    private val netLock = Object()
    private var cb: ConnectivityManager.NetworkCallback? = null
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val cm = getSystemService(ConnectivityManager::class.java)
        cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) { synchronized(netLock) { netLock.notifyAll() } }
            override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { synchronized(netLock) { netLock.notifyAll() } }
        }
        cm.registerDefaultNetworkCallback(cb!!)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jalib:dl").apply { setReferenceCounted(false) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra("cancel")?.let { cancel(it) }
        // كل طلب تشغيل لازم يوصل لـ startForeground قبل أي إيقاف، وإلا أندرويد يطيّح التطبيق
        startForeground(ID, note("جالب يحمّل", "", -1f), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        synchronized(stateLock) {
            lastStart = startId
            if (worker == null) worker = thread(name = "dl") { loop() }
        }
        synchronized(netLock) { netLock.notifyAll() }
        return START_STICKY
    }

    override fun onDestroy() {
        cb?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    /** null = ما فيش إنترنت، true = بيانات الجوال (أو شبكة بفلوس)، false = واي فاي. */
    private fun netState(): Boolean? {
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return null
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return null
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun blocked(j: Job, net: Boolean?): String? = when {
        j.kind == Kind.CONVERT -> null
        net == null -> "بانتظار الإنترنت"
        Engine.waitsForWifi(Prefs.wifiOnly, net, Prefs.wifiLimit, j.size) ->
            if (Prefs.wifiLimit > 0) "بانتظار الواي فاي (أكبر من ${Prefs.wifiLimit} م.ب أو حجمه غير معروف)" else "بانتظار الواي فاي (توفير البيانات)"
        else -> null
    }

    @Volatile private var crashed = false

    private fun loop() {
        try {
            Engine.init(this)
            while (true) {
                val pend = Queue.pending()
                if (pend.isEmpty()) break
                val net = netState()
                // أول مهمة تقدر تمشي توا: الصغيرة تمشي على البيانات حتى لو قبلها كبيرة تستنى الواي فاي
                val j = pend.firstOrNull { blocked(it, net) == null }
                for (p in pend) if (p !== j) blocked(p, net)?.let { why -> if (p.state != St.WAITING || p.msg != why) Queue.update(p.id) { it.copy(state = St.WAITING, msg = why) } }
                if (j == null) {
                    show(note("بانتظار الاتصال", blocked(pend.first(), net) ?: "", -1f))
                    synchronized(netLock) { netLock.wait(30_000) }
                    continue
                }
                run(j)
            }
        } catch (t: Throwable) {
            android.util.Log.e("jalib", "loop", t)
            crashed = true
        } finally {
            wake?.let { if (it.isHeld) it.release() }
            synchronized(stateLock) {
                if (!crashed && Queue.pending().isNotEmpty()) {
                    // مهمة انضافت والحلقة تقفل: نكملوا بدل ما نوقفوا
                    worker = thread(name = "dl") { loop() }
                } else {
                    worker = null
                    // نوقفوا بس لو ما فيش طلب تشغيل أحدث (stopSelfResult)، باش ما يطيحش التطبيق
                    if (stopSelfResult(lastStart)) stopForeground(STOP_FOREGROUND_REMOVE)
                }
            }
        }
    }

    private fun run(j0: Job) {
        val dir = jobDir(this, j0.id)
        Queue.update(j0.id) { it.copy(state = St.RUNNING, msg = "يبدأ…", tries = it.tries + 1) }
        val j = Queue.get(j0.id) ?: return
        wake?.acquire(3 * 60 * 60 * 1000L)
        var last = 0L
        // «2 من 4» يتحسب كل مرة: الروابط اللي تنضاف وهالمقطع شغال تدخل في العدد
        val pos = { val total = sessionDone + Queue.jobs.count { it.active }; if (total > 1) "${sessionDone + 1} من $total · " else "" }
        try {
            // لقطة سناب فيديو: ملفها المباشر يتحمل عادي (جربناه)، فما نحتاجوش المحرك إلا لتحويله صوت
            val snapFile = j.site == "snapchat" && j.imageUrl != null && j.kind != Kind.IMAGE
            if (j.kind == Kind.IMAGE || (snapFile && j.kind == Kind.VIDEO)) {
                // الصورة: تحميل مباشر لأعلى دقة، بلا المحرك
                val f0 = image(j, dir, pos)
                val f = if (j.kind == Kind.VIDEO) compat(j, f0, pos) else f0
                val cur = Queue.get(j.id) ?: j
                val rec = Library.publish(this, f, cur)
                if (j.kind == Kind.VIDEO) Fix.probe(this, android.net.Uri.parse(rec.uri))?.let { Library.setVc(rec.id, it.tag()) }
                Queue.update(j.id) { it.copy(state = St.DONE, progress = 1f, msg = "", recId = rec.id) }
                dir.deleteRecursively(); sessionDone++; done(cur.title, true)
                return
            }
            Engine.init(this) // ينتظر لو المحرك يتحدّث الآن
            // صوت من لقطة سناب: نحملوا الفيديو أول (in.mp4) ونحولوه بالمحرك زي شاشة التحويل
            val req = if (snapFile) {
                val src = image(j, dir, pos, "in")
                Engine.request(this, j.copy(kind = Kind.CONVERT, url = android.net.Uri.fromFile(src).toString()), dir)
            } else Engine.request(this, j, dir)
            Engine.using { YoutubeDL.getInstance().execute(req, processId = j.id, callback = { p: Float, eta: Long, line: String ->
                if (line.contains("Destination:") && Queue.get(j.id)?.autoTitle == true)
                    Engine.titleFromLine(line)?.let { t -> Queue.update(j.id) { it.copy(title = t, autoTitle = false) } }
                val now = System.currentTimeMillis()
                if (now - last > 400) {
                    last = now
                    val stage = when {
                        line.contains("[Merger]") -> "دمج الصوت والصورة…"
                        line.contains("[ExtractAudio]") -> "تحويل الصوت…"
                        line.contains("[EmbedThumbnail]") -> "إضافة صورة الغلاف…"
                        line.contains("[EmbedSubtitle]") -> "إضافة الترجمة…"
                        p > 0 -> ""
                        else -> "جارٍ التجهيز…"
                    }
                    Queue.update(j.id, persist = false) { it.copy(progress = p.coerceIn(0f, 100f) / 100f, eta = eta, msg = stage) }
                    val title = Queue.get(j.id)?.title ?: j.title
                    show(note(title, pos() + if (p > 0) "${p.toInt()}%" else stage, p / 100f, j.id))
                }
            }) }
            val f0 = dir.listFiles()?.filter { it.isFile && it.extension.lowercase() !in setOf("part", "ytdl", "vtt", "srt", "ass", "jpg", "webp", "png", "json", "temp") && !it.name.contains(".part") && !it.name.startsWith("in.") }
                ?.maxByOrNull { it.length() } ?: throw IllegalStateException("لم يُعثر على الملف بعد التحميل")
            val f = if (j.kind == Kind.VIDEO) compat(j, f0, pos) else f0
            val cur = Queue.get(j.id) ?: j
            val rec = Library.publish(this, f, cur)
            if (j.kind == Kind.VIDEO) Fix.probe(this, android.net.Uri.parse(rec.uri))?.let { Library.setVc(rec.id, it.tag()) }
            Queue.update(j.id) { it.copy(state = St.DONE, progress = 1f, msg = "", recId = rec.id) }
            dir.deleteRecursively()
            sessionDone++
            done(cur.title, true)
        } catch (t: Throwable) {
            val cur = Queue.get(j.id)
            if (cur == null || cur.state == St.CANCELLED || t is YoutubeDL.CanceledException || t is InterruptedException) { dir.deleteRecursively(); return }
            val m = t.message ?: t.toString()
            android.util.Log.w("jalib", "job ${j.id} failed: $m")
            val offline = netState() == null
            // ملف لقطة سناب انتهى رابطه (موقّع لوقت): نجيبوا رابط جديد من نفس اللقطة ونعاودوا مرة
            val snapExpired = cur.site == "snapchat" && cur.imageUrl != null && cur.tries <= 1 && Regex("HTTP Error (403|404|410)").containsMatchIn(m)
            val fresh = if (snapExpired) freshImage(cur) else null
            if (fresh != null) {
                Queue.update(j.id) { it.copy(state = St.QUEUED, imageUrl = fresh, msg = "") }
            } else if (Engine.isNetwork(m) && (offline || cur.tries < 30)) {
                // نحتفظ بالجزء المحمّل ونكمل منه لما يرجع النت. لما النت طافي ما تتحسبش محاولة
                val pct = (cur.progress * 100).toInt()
                Queue.update(j.id) { it.copy(state = St.WAITING, msg = if (pct > 0) "انقطع الاتصال عند $pct%، وسيكمل تلقائيًا" else "انقطع الاتصال، سيكمل تلقائيًا", tries = if (offline) 0 else it.tries) }
                synchronized(netLock) { netLock.wait(if (offline) 30_000 else minOf(60_000L, 5_000L * cur.tries)) }
            } else {
                Queue.update(j.id) { it.copy(state = St.FAILED, msg = Engine.friendly(m)) }
                sessionDone++
                done(cur.title, false)
            }
        }
    }

    /**
     * جالب 1.7: الفيديو لازم يترفع لتيك توك وغيره. لو نزل بترميز مش H.264/H.265 أو صوت مش AAC/MP3 (مثلاً VP9 من إنستغرام)
     * نحولوه هنا قبل الحفظ، بمرمّز الجوال. لو فشل التحويل ينحفظ الأصلي (أحسن من لا شي) والمكتبة تعلّمه.
     */
    private fun compat(j: Job, f: File, pos: () -> String): File {
        var last = 0L
        return Fix.afterDownload(this, f, { Queue.get(j.id)?.state == St.CANCELLED }) { p ->
            val now = System.currentTimeMillis()
            if (now - last > 500) { last = now
                val m = "تحويل إلى صيغة تقبلها كل التطبيقات… ${(p * 100).toInt()}%"
                Queue.update(j.id, persist = false) { it.copy(progress = p, msg = m) }
                show(note(Queue.get(j.id)?.title ?: j.title, pos() + m, p, j.id)) }
        }
    }

    /**
     * يحمّل صورة المنشور. روابط صور إنستغرام موقّعة وتنتهي بعد ساعات: لو الموقع رفض (403/404/410)،
     * نجيبوا رابط جديد من نفس المنشور ونعاودوا مرة.
     */
    private fun image(j: Job, dir: File, pos: () -> String, base: String? = null): File {
        var link = j.imageUrl ?: throw IllegalStateException("الصورة بلا رابط")
        repeat(2) { attempt ->
            val c = (java.net.URL(link).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 20_000; readTimeout = 30_000; instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
                setRequestProperty("Referer", if (j.site == "snapchat") "https://www.snapchat.com/" else "https://www.instagram.com/")
            }
            try {
                val code = c.responseCode
                if (code in listOf(403, 404, 410) && attempt == 0) {
                    link = freshImage(j) ?: throw IllegalStateException("HTTP Error $code: الصورة حُذفت")
                    Queue.update(j.id) { it.copy(imageUrl = link) }
                    return@repeat
                }
                if (code !in 200..299) throw IllegalStateException("HTTP Error $code")
                val ct = c.contentType ?: ""
                val ext = when { ct.contains("mp4") || ct.startsWith("video") -> "mp4"; ct.contains("png") -> "png"; ct.contains("webp") -> "webp"; else -> "jpg" }
                val f = File(dir, (base ?: Engine.safe(j.title)) + ".$ext")
                val total = c.contentLengthLong
                var got = 0L; var last = 0L
                c.inputStream.use { i -> f.outputStream().use { o ->
                    val b = ByteArray(1 shl 15)
                    while (true) {
                        val n = i.read(b); if (n < 0) break
                        o.write(b, 0, n); got += n
                        val now = System.currentTimeMillis()
                        if (total > 0 && now - last > 400) { last = now; val p = got.toFloat() / total
                            Queue.update(j.id, persist = false) { it.copy(progress = p, msg = "") }; show(note(j.title, pos() + "${(p * 100).toInt()}%", p, j.id)) }
                    }
                } }
                check(got > 0 && (total <= 0 || got == total)) { "Connection reset: الصورة لم تكتمل" }
                return f
            } finally { c.disconnect() }
        }
        throw IllegalStateException("HTTP Error 403: لم تُحمَّل الصورة")
    }

    /** رابط جديد لنفس الصورة من المنشور (الرابط القديم انتهى). */
    private fun freshImage(j: Job): String? = runCatching {
        val inf = TestHooks.refresh ?: Engine.info(this, j.url)
        if (j.item > 0) inf.entries.firstOrNull { it.index == j.item }?.imageUrl else inf.imageUrl
    }.getOrNull()

    private fun cancel(id: String) {
        Queue.update(id) { it.copy(state = St.CANCELLED, msg = "") }
        runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
        thread { Thread.sleep(1500); jobDir(this, id).deleteRecursively() }
    }

    private fun open(): PendingIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra("tab", 1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun note(title: String, text: String, p: Float, cancelId: String? = null): Notification {
        val b = Notification.Builder(this, App.CH_DL).setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentText(text)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open()).setColor(0xFF1A47A0.toInt())
        if (p >= 0) b.setProgress(100, (p * 100).toInt(), false)
        if (cancelId != null) b.addAction(Notification.Action.Builder(null, "إلغاء",
            PendingIntent.getService(this, cancelId.hashCode(), Intent(this, DownloadService::class.java).putExtra("cancel", cancelId), PendingIntent.FLAG_IMMUTABLE)).build())
        return b.build()
    }

    private fun show(n: Notification) = getSystemService(NotificationManager::class.java).notify(ID, n)

    private fun done(title: String, ok: Boolean) {
        val n = Notification.Builder(this, App.CH_DONE).setSmallIcon(R.drawable.ic_note).setColor(0xFF1A47A0.toInt())
            .setContentTitle(if (ok) "اكتمل التحميل" else "تعذّر التحميل").setContentText(title).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java).putExtra("tab", if (ok) 2 else 1)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        getSystemService(NotificationManager::class.java).notify(title.hashCode(), n)
    }

    companion object {
        const val ID = 7
        /** الجزء المحمّل يتحفظ في مكان ما يمسحهوش أندرويد وحده (مش الكاش)، باش يكمل منه حتى بعد أيام. */
        fun jobDir(c: Context, id: String): File {
            val d = File(c.noBackupFilesDir, "jobs/$id")
            val old = File(c.cacheDir, "jobs/$id")
            if (!d.exists() && old.isDirectory && old.list()?.any { !it.startsWith("in.") } == true) { d.parentFile?.mkdirs(); old.renameTo(d) }
            return d.apply { mkdirs() }
        }
        fun kick(c: Context) { runCatching { c.startForegroundService(Intent(c, DownloadService::class.java)) } }
        fun cancel(c: Context, id: String) { runCatching { c.startForegroundService(Intent(c, DownloadService::class.java).putExtra("cancel", id)) } }
    }
}
