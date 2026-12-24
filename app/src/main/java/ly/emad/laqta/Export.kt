package ly.emad.laqta

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val project: String, val pct: Int, val short: Int, val hot: Boolean = false) : ExportState
    data class Done(val project: String, val uri: Uri, val bytes: Long, val w: Int, val h: Int, val ms: Long, val note: String?) : ExportState
    data class Failed(val project: String, val say: String, val lower: Int = 0) : ExportState
}

/** Turns a project into a finished file. The service below lives only while this works. */
object Exporter {
    val state = MutableStateFlow<ExportState>(ExportState.Idle)
    /** 0 = full speed, 1 = slower (warm phone), 2 = wait (hot phone). Read by the frame pipeline during an export only. */
    @Volatile var heat = 0
    @Volatile var lastCause: Throwable? = null
    private fun mark(c: Context) = File(c.filesDir, "export.mark")
    fun temp(c: Context) = File(c.cacheDir, "export").apply { mkdirs() }

    fun start(c: Context, p: Project, short: Int) {
        if (state.value is ExportState.Running) return
        val need = Sums.need(Timeline(p).total, short)
        if (Store.free(c) < need) { state.value = ExportState.Failed(p.id, "المساحة غير كافية: يحتاج هذا الفيديو إلى ${Sums.mb(need)} والمتاح ${Sums.mb(Store.free(c))}. مشروعك محفوظ.", if (short > 720) 720 else 0); return }
        val lost = p.clips.count { !Media.readable(c, it.uri) }
        if (lost > 0) { state.value = ExportState.Failed(p.id, if (lost == 1) "أحد المقاطع لم يعد موجودًا في الهاتف. احذفه أو استبدله ثم أعد المحاولة." else "$lost مقاطع لم تعد موجودة في الهاتف. احذفها أو استبدلها ثم أعد المحاولة."); return }
        if (p.music != null && !Media.readable(c, p.music.uri)) { state.value = ExportState.Failed(p.id, "ملف الموسيقى لم يعد موجودًا في الهاتف. اختر غيره أو أزله ثم أعد المحاولة."); return }
        Store.save(c, p); mark(c).writeText(p.id); state.value = ExportState.Running(p.id, 0, short)
        try { c.startForegroundService(Intent(c, ExportService::class.java).putExtra("id", p.id).putExtra("short", short)) }
        catch (e: Exception) { mark(c).delete(); state.value = ExportState.Failed(p.id, "تعذّر بدء التصدير. افتح التطبيق وأعد المحاولة.") }
    }
    fun cancel(c: Context) { if (state.value is ExportState.Running) c.startService(Intent(c, ExportService::class.java).setAction("cancel")) }
    fun finished(c: Context) { mark(c).delete(); temp(c).listFiles()?.forEach { it.delete() } }
    /** An export that died with the app: its project's id, once. */
    fun interrupted(c: Context): String? { if (state.value is ExportState.Running || !mark(c).exists()) return null; val id = mark(c).readText(); finished(c); return id }
    fun say(e: Throwable?, hdr: Boolean): String = when ((e as? ExportException)?.errorCode) {
        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND, ExportException.ERROR_CODE_IO_NO_PERMISSION -> "أحد الملفات لم يعد متاحًا. افتح المشروع واستبدله ثم أعد المحاولة."
        ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, ExportException.ERROR_CODE_DECODER_INIT_FAILED, ExportException.ERROR_CODE_DECODING_FAILED -> if (hdr) "لا يستطيع هذا الهاتف تحويل مقطع HDR. سجّل المقطع مع إيقاف HDR من إعدادات الكاميرا." else "تعذّرت قراءة أحد المقاطع. مشروعك محفوظ."
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED, ExportException.ERROR_CODE_ENCODING_FAILED, ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED -> "لا يدعم الهاتف هذه الدقة. اختر دقة أقل. مشروعك محفوظ."
        else -> "توقّف التصدير قبل أن يكتمل. مشروعك محفوظ، أعد المحاولة."
    }
}

class ExportService : Service() {
    private var job: Transformer? = null; private val h = Handler(Looper.getMainLooper()); private var wake: PowerManager.WakeLock? = null; private var file: File? = null; private var id = ""; private var short = 1080
    private var heat: PowerManager.OnThermalStatusChangedListener? = null; private var shownPct = -1; private var hdr = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL; private var t0 = 0L; private var saving = false
    override fun onBind(i: Intent?): IBinder? = null
    private val nm get() = getSystemService(NotificationManager::class.java)

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == "cancel") { if (job != null) end(ExportState.Idle) else if (!saving) stopSelf(); return START_NOT_STICKY }
        id = i?.getStringExtra("id") ?: ""; short = i?.getIntExtra("short", 1080) ?: 1080
        nm.createNotificationChannel(NotificationChannel("export", "التصدير", NotificationManager.IMPORTANCE_LOW)); nm.createNotificationChannel(NotificationChannel("done", "اكتمال التصدير", NotificationManager.IMPORTANCE_DEFAULT))
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        try { startForeground(1, note(0), type) } catch (e: Exception) { Exporter.lastCause = e; end(ExportState.Failed(id, "منع النظام بدء التصدير الآن. انتظر قليلًا ثم أعد المحاولة.")); return START_NOT_STICKY }
        val p = Store.load(this, id); if (p == null) { end(ExportState.Failed(id, "تعذّر فتح المشروع.")); return START_NOT_STICKY }
        val pm = getSystemService(PowerManager::class.java); wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "laqta:export").apply { acquire(5 * 3600_000L) }
        heat = PowerManager.OnThermalStatusChangedListener { s -> Exporter.heat = when { s >= PowerManager.THERMAL_STATUS_CRITICAL -> 2; s >= PowerManager.THERMAL_STATUS_SEVERE -> 1; else -> 0 } }.also { pm.addThermalStatusListener(mainExecutor, it) }
        t0 = android.os.SystemClock.elapsedRealtime(); run(p); return START_NOT_STICKY
    }

    private fun run(p: Project) {
        val f = File(Exporter.temp(this), "out-${Media.id()}.mp4"); file = f; val live = Live(Timeline(p)); exporting = true
        val t = Transformer.Builder(this).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC).setPortraitEncodingEnabled(true).setVideoFrameProcessorFactory(Engine.frames())
            .setMaxDelayBetweenMuxerSamplesMs(15 * 60_000L)
            .setEncoderFactory(DefaultEncoderFactory.Builder(this).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(Sums.videoBitrate(short)).build()).build())
            .addListener(object : Transformer.Listener {
                override fun onCompleted(c: Composition, r: ExportResult) = done(p, f, r)
                override fun onError(c: Composition, r: ExportResult, e: ExportException) {
                    Exporter.lastCause = e; val isHdr = p.clips.any { it.hdr }
                    if (isHdr && hdr == Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL) { hdr = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC; f.delete(); run(p); return }
                    val full = Store.free(this@ExportService) < 20L * 1048576
                    end(ExportState.Failed(id, if (full) "امتلأت ذاكرة الهاتف أثناء التصدير. أفرغ بعض المساحة ثم أعد المحاولة. مشروعك محفوظ." else Exporter.say(e, isHdr), if (short > 720) 720 else 0))
                }
            }).build()
        job = t
        try { t.start(Engine.composition(this, live, short, hdr), f.path) } catch (e: Exception) { Exporter.lastCause = e; end(ExportState.Failed(id, Exporter.say(e, false))); return }
        h.removeCallbacksAndMessages(null); h.postDelayed(tick, 300)
    }
    private val ph = ProgressHolder()
    private val tick = object : Runnable {
        override fun run() {
            val t = job ?: return; if (t.getProgress(ph) == Transformer.PROGRESS_STATE_AVAILABLE) { val v = ph.progress.coerceIn(0, 99); val hot = Exporter.heat > 0
                val s = Exporter.state.value; if (s !is ExportState.Running || s.pct != v || s.hot != hot) Exporter.state.value = ExportState.Running(id, v, short, hot)
                if (v / 2 != shownPct / 2 || shownPct < 0) { shownPct = v; nm.notify(1, note(v, hot)) } }
            h.postDelayed(this, 500)
        }
    }
    private fun done(p: Project, f: File, r: ExportResult) {
        job = null; saving = true; h.removeCallbacksAndMessages(null)
        Thread { // copying a long film into the gallery is no work for the main thread
            val res = runCatching { Media.saveVideo(this, f) }; val size = f.length()
            h.post { saving = false
                val got = minOf(r.width, r.height)
                res.fold({ u -> val n = if (got in 1 until short - 8) "صُدِّر بدقة $got لأن الهاتف لم يقبل $short" else null
                    end(ExportState.Done(id, u, size, r.width, r.height, android.os.SystemClock.elapsedRealtime() - t0, n)) }, { end(ExportState.Failed(id, it.message ?: "تعذّر الحفظ")) })
            }
        }.start()
    }
    private fun open() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("export", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun note(v: Int, hot: Boolean = false): Notification = Notification.Builder(this, "export").setSmallIcon(R.drawable.ic_note).setContentTitle("جارٍ التصدير").setContentText(if (hot) "$v٪ · الهاتف ساخن، نُبطئ قليلًا" else "$v٪")
        .setProgress(100, v, v == 0).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open())
        .addAction(Notification.Action.Builder(null, "إلغاء", PendingIntent.getService(this, 1, Intent(this, ExportService::class.java).setAction("cancel"), PendingIntent.FLAG_IMMUTABLE)).build()).build()

    private fun end(s: ExportState) {
        h.removeCallbacksAndMessages(null); exporting = false; Exporter.heat = 0
        runCatching { job?.cancel() }; job = null; file?.delete(); Exporter.finished(this)
        heat?.let { getSystemService(PowerManager::class.java).removeThermalStatusListener(it) }; heat = null
        wake?.let { if (it.isHeld) it.release() }; wake = null; Exporter.state.value = s
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (!MainActivity.visible) when (s) {
            is ExportState.Done -> nm.notify(2, Notification.Builder(this, "done").setSmallIcon(R.drawable.ic_note).setContentTitle("اكتمل التصدير").setContentText("حُفظ الفيديو في المعرض، ألبوم «${Media.ALBUM}»").setAutoCancel(true).setContentIntent(open()).build())
            is ExportState.Failed -> nm.notify(2, Notification.Builder(this, "done").setSmallIcon(R.drawable.ic_note).setContentTitle("لم يكتمل التصدير").setContentText(s.say).setStyle(Notification.BigTextStyle().bigText(s.say)).setAutoCancel(true).setContentIntent(open()).build())
            else -> {}
        }
        stopSelf()
    }
    override fun onTimeout(startId: Int, fgsType: Int) { end(ExportState.Failed(id, "أوقف النظام التصدير لأنه تجاوز المدة المسموح بها. قسّم الفيديو إلى جزأين. مشروعك محفوظ.")) }
    override fun onDestroy() { if (job != null) end(ExportState.Idle); super.onDestroy() }
    companion object {
        @Volatile var exporting = false
        /** Called once per finished frame while exporting: a hot phone gets breaks. */
        fun breathe() { if (!exporting) return; if (Exporter.heat == 1) Thread.sleep(35); while (exporting && Exporter.heat == 2) Thread.sleep(200) }
    }
}
