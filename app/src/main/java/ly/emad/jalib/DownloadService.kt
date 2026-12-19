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
        startForeground(ID, note("جالب يحمّل", "", -1f), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        synchronized(netLock) { netLock.notifyAll() }
        if (worker?.isAlive != true) worker = thread(name = "dl") { loop() }
        return START_STICKY
    }

    override fun onDestroy() {
        cb?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun canRun(): String? {
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "بانتظار الإنترنت"
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return "بانتظار الإنترنت"
        if (Prefs.wifiOnly && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) return "بانتظار الواي فاي (توفير البيانات)"
        return null
    }

    private fun loop() {
        try {
            Engine.init(this)
            while (true) {
                val j = Queue.next() ?: break
                if (j.kind != Kind.CONVERT) {
                    val why = canRun()
                    if (why != null) {
                        Queue.update(j.id) { it.copy(state = St.WAITING, msg = why) }
                        show(note("بانتظار الاتصال", why, -1f))
                        synchronized(netLock) { netLock.wait(30_000) }
                        continue
                    }
                }
                run(j)
            }
        } catch (t: Throwable) {
            android.util.Log.e("jalib", "loop", t)
        } finally {
            worker = null
            wake?.let { if (it.isHeld) it.release() }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            if (Queue.next() != null) kick(this)
        }
    }

    private fun run(j0: Job) {
        val dir = File(cacheDir, "jobs/${j0.id}").apply { mkdirs() }
        Queue.update(j0.id) { it.copy(state = St.RUNNING, msg = "يبدأ…", tries = it.tries + 1) }
        val j = Queue.get(j0.id) ?: return
        wake?.acquire(3 * 60 * 60 * 1000L)
        var last = 0L
        try {
            Engine.init(this) // ينتظر لو المحرك يتحدّث الآن
            val req = Engine.request(this, j, dir)
            YoutubeDL.getInstance().execute(req, processId = j.id, callback = { p: Float, eta: Long, line: String ->
                val now = System.currentTimeMillis()
                if (now - last > 400) {
                    last = now
                    val stage = when {
                        line.contains("[Merger]") -> "دمج الصوت والصورة…"
                        line.contains("[ExtractAudio]") -> "تحويل الصوت…"
                        line.contains("[EmbedSubtitle]") -> "إضافة الترجمة…"
                        p > 0 -> ""
                        else -> "يجهّز…"
                    }
                    Queue.update(j.id, persist = false) { it.copy(progress = p.coerceIn(0f, 100f) / 100f, eta = eta, msg = stage) }
                    show(note(j.title, if (p > 0) "${p.toInt()}%" else stage, p / 100f, j.id))
                }
            })
            val f = dir.listFiles()?.filter { it.isFile && it.extension.lowercase() !in setOf("part", "ytdl", "vtt", "srt", "ass", "jpg", "webp", "png", "json", "temp") && !it.name.contains(".part") && !it.name.startsWith("in.") }
                ?.maxByOrNull { it.length() } ?: throw IllegalStateException("لم يُعثر على الملف بعد التحميل")
            val rec = Library.publish(this, f, j)
            Queue.update(j.id) { it.copy(state = St.DONE, progress = 1f, msg = "", recId = rec.id) }
            dir.deleteRecursively()
            done(j.title, true)
        } catch (t: Throwable) {
            val cur = Queue.get(j.id)
            if (cur == null || cur.state == St.CANCELLED || t is YoutubeDL.CanceledException) { dir.deleteRecursively(); return }
            val m = t.message ?: t.toString()
            android.util.Log.w("jalib", "job ${j.id} failed: $m")
            if (Engine.isNetwork(m) && cur.tries < 8) {
                // نحتفظ بالجزء المحمّل ونكمل منه لما يرجع النت
                Queue.update(j.id) { it.copy(state = St.WAITING, msg = "انقطع الاتصال، سيكمل تلقائيًا") }
                synchronized(netLock) { netLock.wait(10_000) }
            } else {
                Queue.update(j.id) { it.copy(state = St.FAILED, msg = Engine.friendly(m)) }
                done(j.title, false)
            }
        }
    }

    private fun cancel(id: String) {
        Queue.update(id) { it.copy(state = St.CANCELLED, msg = "") }
        runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
        thread { Thread.sleep(1500); File(cacheDir, "jobs/$id").deleteRecursively() }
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
        fun kick(c: Context) { runCatching { c.startForegroundService(Intent(c, DownloadService::class.java)) } }
        fun cancel(c: Context, id: String) { runCatching { c.startForegroundService(Intent(c, DownloadService::class.java).putExtra("cancel", id)) } }
    }
}
