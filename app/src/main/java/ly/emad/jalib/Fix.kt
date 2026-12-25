package ly.emad.jalib

import android.content.ContentValues
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * جالب 1.7: فيديو يترفع لأي تطبيق.
 * قسنا تحميلات حقيقية (12-25): ريلات إنستغرام الجديدة أعلى دقة فيها VP9 داخل mp4، وجالب 1.6 كان ياخذها زي ما هي،
 * وتيك توك رفض واحد منها («تعذّر فك الشفرة»). تيك توك يوصي بـ H.264، فنخليو كل فيديو H.264 (أو H.265) وصوته AAC.
 * التحويل بمرمّز الفيديو في الجوال (Media3 Transformer، أقل بطارية)، ولو فشل بـ ffmpeg اللي داخل جالب.
 */
object Fix {
    private val OK_V = setOf(MimeTypes.VIDEO_H264, MimeTypes.VIDEO_H265)
    private val OK_A = setOf(MimeTypes.AUDIO_AAC, MimeTypes.AUDIO_MPEG)

    data class Info(val video: String?, val audio: String?, val w: Int, val h: Int, val durUs: Long, val fps: Int) {
        val videoOk get() = video == null || video in OK_V
        val audioOk get() = audio == null || audio in OK_A
        val ok get() = videoOk && audioOk
        /** «VP9 · 1080×1920» للعرض في المكتبة. */
        val label get() = listOfNotNull(name(video), if (w > 0) "${w}×${h}" else null).joinToString(" · ")
        fun tag() = (if (ok) "ok:" else "bad:") + label + (if (!audioOk) "|" + (name(audio) ?: "") else "")
    }

    fun name(mime: String?): String? = when {
        mime == null -> null
        mime == MimeTypes.VIDEO_H264 -> "H.264"
        mime == MimeTypes.VIDEO_H265 -> "H.265"
        mime == MimeTypes.VIDEO_VP9 -> "VP9"
        mime == MimeTypes.VIDEO_VP8 -> "VP8"
        mime == MimeTypes.VIDEO_AV1 -> "AV1"
        mime == MimeTypes.AUDIO_AAC -> "AAC"
        mime == MimeTypes.AUDIO_OPUS -> "Opus"
        mime == MimeTypes.AUDIO_VORBIS -> "Vorbis"
        mime == MimeTypes.AUDIO_MPEG -> "MP3"
        else -> mime.substringAfter('/').uppercase()
    }

    /** يقرا رأس الملف بس (أجزاء من الثانية، ما يفكش الفيديو). null لو الملف مش فيديو أو ما يتقراش. */
    fun probe(c: Context, uri: Uri): Info? = runCatching {
        val x = MediaExtractor()
        try {
            if (uri.scheme == "file") x.setDataSource(uri.path!!) else x.setDataSource(c, uri, null)
            var v: MediaFormat? = null; var a: MediaFormat? = null
            for (i in 0 until x.trackCount) { val f = x.getTrackFormat(i); val m = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("video/") && v == null) v = f else if (m.startsWith("audio/") && a == null) a = f }
            if (v == null) return@runCatching null
            fun MediaFormat.int(k: String) = if (containsKey(k)) runCatching { getInteger(k) }.getOrDefault(0) else 0
            // مرمّز الجوال ممكن يكتب الفيديو بالعرض ومعاه «دوّره 90» (قسناها في المحاكي): المقاس اللي يبان هو المقلوب
            val rot = v.int(MediaFormat.KEY_ROTATION); val sw = rot == 90 || rot == 270
            val w = v.int(MediaFormat.KEY_WIDTH); val h = v.int(MediaFormat.KEY_HEIGHT)
            Info(v.getString(MediaFormat.KEY_MIME), a?.getString(MediaFormat.KEY_MIME), if (sw) h else w, if (sw) w else h,
                if (v.containsKey(MediaFormat.KEY_DURATION)) v.getLong(MediaFormat.KEY_DURATION) else 0L, v.int(MediaFormat.KEY_FRAME_RATE))
        } finally { x.release() }
    }.getOrNull()

    fun probe(f: File) = probe(App.ctx, Uri.fromFile(f))

    /** المساحة: الأصلي يبقى لين يكمل التحويل، والناتج ممكن يكون أكبر منه بمرتين (H.264 أقل ضغط من VP9). */
    fun spaceNeeded(size: Long) = size * 3 + 50L * 1024 * 1024
    fun freeSpace(c: Context) = runCatching { StatFs(c.cacheDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)

    @Volatile private var cancelFlag = false

    /**
     * يحوّل src إلى out (mp4، فيديو H.264، صوت AAC لو ما كانش AAC/MP3). يرجع null لو نجح، وإلا السبب بالعربي.
     * أول محاولة بمرمّز الجوال، وثانية بـ ffmpeg. يشتغل على خيط غير الرئيسي (يستنى).
     */
    fun convert(c: Context, src: Uri, out: File, info: Info, cancelled: () -> Boolean = { false }, progress: (Float) -> Unit): String? {
        out.delete()
        val hw = runCatching { hardware(c, src, out, info, cancelled, progress) }.getOrElse { it.message ?: "خطأ" }
        if (hw == null && probe(out)?.ok == true) { last = "hardware"; return null }
        if (cancelled()) { out.delete(); return CANCELLED }
        android.util.Log.w("jalib", "fix: hardware failed ($hw), trying ffmpeg")
        out.delete()
        val sw = software(c, src, out, info, cancelled, progress)
        if (sw == null && probe(out)?.ok == true) { last = "software"; return null }
        out.delete()
        return if (cancelled()) CANCELLED else sw ?: "تعذّر تحويل الفيديو"
    }
    const val CANCELLED = "أُلغي"
    /** للاختبار: أي طريقة نجحت آخر مرة. */
    @Volatile var last = ""
    /** للاختبار: يجبر الطريقة الثانية (ffmpeg). */
    @Volatile var forceSoftware = false

    @OptIn(UnstableApi::class)
    private fun hardware(c: Context, src: Uri, out: File, info: Info, cancelled: () -> Boolean, progress: (Float) -> Unit): String? {
        if (forceSoftware) return "forced"
        val main = Handler(Looper.getMainLooper())
        val done = CountDownLatch(1)
        var err: String? = null
        var tr: Transformer? = null
        val px = (if (info.w > 0) info.w else 1080).toLong() * (if (info.h > 0) info.h else 1920)
        val bitrate = (px * 4).coerceIn(1_500_000L, 12_000_000L).toInt()
        main.post {
            try {
                val enc = DefaultEncoderFactory.Builder(c).setEnableFallback(true)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build()
                val b = Transformer.Builder(c).setVideoMimeType(MimeTypes.VIDEO_H264).setEncoderFactory(enc)
                if (!info.audioOk) b.setAudioMimeType(MimeTypes.AUDIO_AAC)
                tr = b.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) { done.countDown() }
                    override fun onError(composition: Composition, result: ExportResult, e: ExportException) {
                        err = "${e.errorCodeName}: ${e.message}"; done.countDown() }
                }).build()
                tr!!.start(EditedMediaItem.Builder(MediaItem.fromUri(src)).build(), out.absolutePath)
            } catch (t: Throwable) { err = t.message ?: t.toString(); done.countDown() }
        }
        val ph = ProgressHolder()
        while (!done.await(400, TimeUnit.MILLISECONDS)) {
            if (cancelled()) { main.post { runCatching { tr?.cancel() } }; return CANCELLED }
            main.post { runCatching { if (tr?.getProgress(ph) == Transformer.PROGRESS_STATE_AVAILABLE) progress(ph.progress / 100f) } }
        }
        return err
    }

    private fun software(c: Context, src: Uri, out: File, info: Info, cancelled: () -> Boolean, progress: (Float) -> Unit): String? {
        // ffmpeg يقرا ملف: لو المصدر من المعرض ننسخوه للمؤقت أول
        val tmp = if (src.scheme == "file") null else File(c.cacheDir, "fix-in.${System.nanoTime()}").also { f ->
            c.contentResolver.openInputStream(src)!!.use { i -> f.outputStream().use { i.copyTo(it, 1 shl 16) } } }
        val input = tmp?.absolutePath ?: src.path!!
        try {
            val args = listOf("-y", "-hide_banner", "-nostdin", "-i", input, "-map", "0:v:0", "-map", "0:a:0?",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "21", "-pix_fmt", "yuv420p") +
                (if (info.audioOk) listOf("-c:a", "copy") else listOf("-c:a", "aac", "-b:a", "160k")) +
                listOf("-movflags", "+faststart", out.absolutePath)
            val dur = (info.durUs / 1_000_000).toInt().coerceAtLeast(1)
            Engine.init(c)
            val bin = File(c.applicationInfo.nativeLibraryDir, "libffmpeg.so")
            val base = File(c.noBackupFilesDir, "youtubedl-android/packages")
            val pb = ProcessBuilder(listOf(bin.absolutePath) + args).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = "${base}/python/usr/lib:${base}/ffmpeg/usr/lib"
            pb.environment()["TMPDIR"] = c.cacheDir.absolutePath
            val p = pb.start()
            val watch = thread { while (p.isAlive) { if (cancelled()) p.destroy(); Thread.sleep(300) } }
            val tail = ArrayDeque<String>()
            val rx = Regex("time=(\\d+):(\\d+):(\\d+)\\.(\\d+)")
            p.inputStream.bufferedReader().useLines { lines -> lines.forEach { l ->
                tail.addLast(l); if (tail.size > 10) tail.removeFirst()
                rx.find(l)?.let { m -> val (hh, mm, ss) = m.destructured; progress(((hh.toInt() * 3600 + mm.toInt() * 60 + ss.toInt()).toFloat() / dur).coerceIn(0f, 1f)) } } }
            val code = p.waitFor(); watch.join(1000)
            if (code == 0) return null
            val t = tail.joinToString("\n"); android.util.Log.w("jalib", "fix ffmpeg $code: $t")
            return when { cancelled() -> CANCELLED; t.contains("No space left", true) -> "لا توجد مساحة كافية في الجوال"; else -> "تعذّر تحويل الفيديو" }
        } finally { tmp?.delete() }
    }

    // ———————— إصلاح فيديوهات المكتبة ————————

    sealed class St { object Idle : St(); data class Busy(val done: Int, val total: Int, val p: Float, val name: String) : St(); data class Done(val ok: Int, val failed: Int, val msg: String?) : St() }
    var state by mutableStateOf<St>(St.Idle)
    val busy get() = state is St.Busy

    /** يفحص فيديوهات المكتبة اللي ما تفحصتش (رأس الملف بس، مرة لكل فيديو) ويحفظ النتيجة. */
    fun scan(c: Context) = thread(name = "fix-scan") {
        Library.items.toList().filter { !it.audio && !it.image && it.vc.isBlank() }.forEach { r ->
            val i = probe(c, Uri.parse(r.uri)) ?: return@forEach
            Library.setVc(r.id, i.tag())
        }
    }

    fun bad() = Library.items.filter { !it.audio && !it.image && it.vc.startsWith("bad:") }

    /** يصلح فيديوهات من المكتبة واحد واحد. keep = يخلي الأصلي ويضيف نسخة جديدة. */
    fun repair(c: Context, recs: List<Rec>, keep: Boolean = false) {
        if (busy || recs.isEmpty()) return
        cancelFlag = false
        state = St.Busy(0, recs.size, 0f, recs.first().title)
        thread(name = "fix") {
            var ok = 0; var failed = 0; var msg: String? = null
            recs.forEachIndexed { k, r ->
                if (cancelFlag) return@forEachIndexed
                runOnMain { state = St.Busy(k, recs.size, 0f, r.title) }
                val e = runCatching { repairOne(c, r, keep) { p -> runOnMain { state = St.Busy(k, recs.size, p, r.title) } } }.getOrElse { it.message ?: "تعذّر الإصلاح" }
                if (e == null) ok++ else { failed++; if (e != CANCELLED) msg = e }
            }
            runOnMain { state = St.Done(ok, failed, if (cancelFlag) CANCELLED else msg) }
        }
    }

    fun cancel() { cancelFlag = true }

    private fun repairOne(c: Context, r: Rec, keep: Boolean, progress: (Float) -> Unit): String? {
        val src = Uri.parse(r.uri)
        val info = probe(c, src) ?: return "تعذّر قراءة الفيديو"
        if (info.ok) { Library.setVc(r.id, info.tag()); return null }
        if (freeSpace(c) < spaceNeeded(r.size)) return "لا توجد مساحة كافية في الجوال (يلزم نحو ${spaceNeeded(r.size) / (1024 * 1024)} م.ب)"
        val out = File(c.cacheDir, "fix-out-${r.id}.mp4")
        try {
            convert(c, src, out, info, { cancelFlag }, progress)?.let { return it }
            val ni = probe(out) ?: return "تعذّر تحويل الفيديو"
            Library.replaceFile(c, r, out, keep, ni.tag())
            return null
        } finally { out.delete() }
    }

    /** إصلاح فيديو من الجوال (من تطبيق آخر): نسخة جديدة في «الأفلام/جالب»، والأصلي ما يتلمسش. */
    fun repairPicked(c: Context, uri: Uri, title: String) {
        if (busy) return
        cancelFlag = false
        state = St.Busy(0, 1, 0f, title)
        thread(name = "fix") {
            val out = File(c.cacheDir, "fix-pick-${System.nanoTime()}.mp4")
            val e = runCatching {
                val info = probe(c, uri) ?: return@runCatching "الملف ليس فيديو يمكن قراءته"
                if (info.ok) return@runCatching "ALREADY"
                convert(c, uri, out, info, { cancelFlag }) { p -> runOnMain { state = St.Busy(0, 1, p, title) } }?.let { return@runCatching it }
                val j = Job(url = uri.toString(), title = title, site = "", kind = Kind.VIDEO)
                val rec = Library.publish(c, File(out.parentFile, Engine.safe(title) + ".mp4").also { out.renameTo(it) }, j)
                Library.setVc(rec.id, probe(c, Uri.parse(rec.uri))?.tag() ?: "")
                null
            }.getOrElse { it.message ?: "تعذّر الإصلاح" }
            out.delete(); File(c.cacheDir, Engine.safe(title) + ".mp4").delete()
            runOnMain { state = when (e) { null -> St.Done(1, 0, null); "ALREADY" -> St.Done(0, 0, "هذا الفيديو بصيغة تقبلها التطبيقات، ولا يحتاج إصلاحًا"); else -> St.Done(0, 1, e) } }
        }
    }

    /** بعد التحميل: لو الملف مش متوافق نحولوه قبل ما ينحفظ. يرجع الملف اللي ينحفظ. */
    fun afterDownload(c: Context, f: File, cancelled: () -> Boolean, progress: (Float) -> Unit): File {
        val info = probe(f) ?: return f
        if (info.ok && f.extension.lowercase() in setOf("mp4", "mov", "m4v")) return f
        if (info.ok) {
            // ترميز سليم في حاوية غير mp4 (webm/mkv): ننقلوه لـ mp4 بلا تحويل (ثواني)
            val out = File(f.parentFile, f.nameWithoutExtension + ".mp4")
            if (remux(c, f, out)) { f.delete(); return out }
        }
        if (freeSpace(c) < spaceNeeded(f.length())) throw IllegalStateException("لا توجد مساحة كافية لتحويل الفيديو (يلزم نحو ${spaceNeeded(f.length()) / (1024 * 1024)} م.ب)")
        val out = File(f.parentFile, f.nameWithoutExtension + ".fixed.mp4")
        val e = convert(c, Uri.fromFile(f), out, info, cancelled, progress)
        if (e == CANCELLED) throw InterruptedException(e)
        if (e != null) { android.util.Log.w("jalib", "fix after download: $e, keeping original"); return f }
        f.delete()
        val final = File(f.parentFile, f.nameWithoutExtension + ".mp4"); out.renameTo(final)
        return final
    }

    private fun remux(c: Context, f: File, out: File): Boolean = runCatching {
        Engine.init(c)
        val bin = File(c.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        val base = File(c.noBackupFilesDir, "youtubedl-android/packages")
        val pb = ProcessBuilder(bin.absolutePath, "-y", "-hide_banner", "-nostdin", "-i", f.absolutePath, "-map", "0:v:0", "-map", "0:a:0?", "-c", "copy", "-movflags", "+faststart", out.absolutePath)
            .redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] = "${base}/python/usr/lib:${base}/ffmpeg/usr/lib"
        val p = pb.start(); p.inputStream.readBytes(); p.waitFor() == 0 && out.length() > 0
    }.getOrDefault(false)
}
