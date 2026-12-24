package ly.emad.jalib

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * صورة + موسيقى = فيديو واحد، على الجوال نفسه بمحرك ffmpeg اللي داخل جالب أصلًا.
 * إنستغرام ما يعطيش موسيقى منشورات الصور بدون دخول، فالمستخدم يختار الصوت بنفسه:
 * من رابط ريل أو فيديو، أو من مكتبة جالب، أو من ملف على الجوال.
 *
 * البطارية: ما فيش خدمة ولا منبّه؛ الشغل يبدأ بضغطة ويوقف وحده. الفيديو 5 إطارات في الثانية
 * (الصورة ثابتة، فما فيش فرق في الشكل) فالترميز قصير.
 */
object Mix {
    const val FPS = 5
    const val MAX_SIDE = 1920

    /** صوت جاهز للاستعمال: ملف محلي ومدته بالثواني. */
    data class Sound(val file: File, val title: String, val seconds: Int, val site: String)

    sealed class St {
        object Idle : St()
        data class Fetching(val what: String) : St()
        data class Making(val p: Float, val audioOnly: Boolean) : St()
        data class Done(val rec: Rec) : St()
        data class Failed(val msg: String) : St()
    }

    var state by mutableStateOf<St>(St.Idle)
    /** للاختبار: يكتب رابطًا في حقل «من رابط» (كتابة الحقل من أداة الاختبار تفشل أحيانًا بعد تغيّر الشاشة). */
    var testUrl by mutableStateOf<String?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var proc: Process? = null
    @Volatile private var cancelled = false

    fun online(c: Context): Boolean {
        val cm = c.getSystemService(android.net.ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    fun dir(c: Context) = File(c.cacheDir, "mix").apply { mkdirs() }

    /** مدة ملف صوت أو فيديو بالثواني (0 = ما فيهوش صوت أو ما انقراش). */
    fun seconds(f: File): Int = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.absolutePath)
            if (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != "yes") 0
            else ((r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000).toInt()
        } finally { r.release() }
    }.getOrDefault(0)

    /** ينسخ أي ملف (من المعرض، أو مخفي عند جالب، أو من الملفات) لمجلد مؤقت، لأن المحرك يقرا ملفات بس. */
    fun copyIn(c: Context, u: Uri, name: String, into: File = dir(c)): File {
        val f = File(into, name)
        if (u.scheme == "file") File(u.path!!).copyTo(f, true)
        else c.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it, 1 shl 16) } }
        if (!name.endsWith(".img")) return f
        // المحرك يعرف نوع الصورة من امتدادها: نقروا أول البايتات ونسمّوها صح
        val head = f.inputStream().use { val b = ByteArray(12); val n = it.read(b); b.copyOf(maxOf(n, 0)) }
        val ext = when {
            head.size >= 3 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() -> "jpg"
            head.size >= 4 && head[0] == 0x89.toByte() && head[1] == 'P'.code.toByte() -> "png"
            head.size >= 12 && String(head, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
            else -> "jpg"
        }
        val g = File(into, name.removeSuffix(".img") + "." + ext); f.renameTo(g)
        return g
    }

    /** يجيب صوت رابط (ريل، فيديو، أي موقع يدعمه جالب) كملف m4a. */
    fun fetchSound(c: Context, url: String): Sound {
        Engine.init(c)
        if (!online(c)) throw IllegalStateException(Engine.friendly("net::ERR_INTERNET_DISCONNECTED"))
        val d = File(dir(c), "link").apply { deleteRecursively(); mkdirs() }
        val r = YoutubeDLRequest(url)
        Engine.common(c, r)
        r.addOption("--no-playlist")
        r.addOption("-f", "ba/b")
        r.addOption("-x"); r.addOption("--audio-format", "m4a")
        r.addOption("-o", File(d, "s.%(ext)s").absolutePath)
        r.addOption("--print", "after_move:title")
        val res = try { Engine.using { YoutubeDL.getInstance().execute(r) } }
        catch (e: Throwable) {
            android.util.Log.w("jalib", "mix sound fetch: ${e.message?.takeLast(400)}")
            // نزل ملف بس ما فيهوش صوت (رابط صورة مثلًا): نقولوها صريحة
            val f = d.listFiles()?.firstOrNull { it.isFile && it.length() > 0 }
            if (f != null && seconds(f) <= 0) throw IllegalStateException(NO_SOUND)
            throw IllegalStateException(soundError(e.message))
        }
        val f = d.listFiles()?.firstOrNull { it.isFile && it.length() > 0 } ?: throw IllegalStateException(NO_SOUND)
        val s = seconds(f)
        if (s <= 0) throw IllegalStateException(NO_SOUND)
        val title = res.out.lines().lastOrNull { it.isNotBlank() }?.trim()?.take(80) ?: "صوت من رابط"
        return Sound(f, title, s, Engine.siteOf("", url))
    }

    const val NO_SOUND = "هذا الرابط لا يحتوي على صوت. انسخ رابط ريل أو فيديو فيه الأغنية نفسها."
    const val BAD_FILE = "تعذّرت قراءة ملف الصوت. اختر ملفًا آخر."

    /** رسالة الخطأ عند جلب صوت رابط: منشور صورة = ما فيهوش صوت، والباقي زي رسائل جالب العادية. */
    fun soundError(m: String?): String {
        val s = m ?: ""
        // منشور صورة، أو رابط ملف ما فيهوش صوت (صورة): المحرك يقول ما فيش فيديو، أو يفشل وهو يطلّع الصوت
        val noSound = listOf("no video", "No video formats", "Requested format is not available", "Postprocessing", "audio codec", "Unable to extract audio",
            "does not contain any stream", "matches no streams", "Output file is empty", "Unsupported URL")
        if (noSound.any { s.contains(it, true) }) return NO_SOUND
        return Engine.friendly(s)
    }

    /** أبعاد الفيديو: نفس الصورة الأولى، الجنب الطويل حده 1920، وأرقام زوجية (يطلبها الترميز). */
    fun frame(f: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        var w = o.outWidth; var h = o.outHeight
        if (w <= 0 || h <= 0) throw IllegalStateException("تعذّرت قراءة الصورة")
        val k = maxOf(w, h).toFloat() / MAX_SIDE
        if (k > 1f) { w = (w / k).toInt(); h = (h / k).toInt() }
        return (w / 2 * 2).coerceAtLeast(2) to (h / 2 * 2).coerceAtLeast(2)
    }

    /** المدة الحقيقية: لو الصوت أقصر من المدة المختارة، الفيديو يوقف مع آخر الصوت. */
    fun real(sound: Int, start: Int, want: Int) = minOf(want, sound - start).coerceAtLeast(1)

    /** أوامر المحرك لفيديو من صورة أو أكثر (منشور فيه عدة صور: كل صورة مدة متساوية، والمقاس المختلف بحواف سوداء). */
    fun videoArgs(photos: List<File>, audio: File, start: Int, dur: Int, w: Int, h: Int, out: File): List<String> {
        val a = mutableListOf("-y", "-hide_banner", "-nostdin")
        val seg = dur.toDouble() / photos.size
        photos.forEach { p -> a += listOf("-loop", "1", "-framerate", "$FPS", "-t", "%.3f".format(java.util.Locale.US, seg), "-i", p.absolutePath) }
        a += listOf("-ss", "$start", "-t", "$dur", "-i", audio.absolutePath)
        val n = photos.size
        val f = StringBuilder()
        for (i in 0 until n) f.append("[$i:v]scale=$w:$h:force_original_aspect_ratio=decrease,pad=$w:$h:(ow-iw)/2:(oh-ih)/2:color=black,setsar=1,format=yuv420p,fps=$FPS[v$i];")
        for (i in 0 until n) f.append("[v$i]")
        f.append("concat=n=$n:v=1:a=0[v]")
        a += listOf("-filter_complex", f.toString(), "-map", "[v]", "-map", "$n:a:0",
            "-c:v", "libx264", "-preset", "veryfast", "-tune", "stillimage", "-crf", "20", "-r", "$FPS", "-g", "${FPS * 2}",
            "-c:a", "aac", "-b:a", "192k", "-t", "$dur", "-movflags", "+faststart", out.absolutePath)
        return a
    }

    fun audioArgs(audio: File, start: Int, dur: Int, out: File) =
        listOf("-y", "-hide_banner", "-nostdin", "-ss", "$start", "-t", "$dur", "-i", audio.absolutePath, "-vn", "-map", "0:a:0", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", out.absolutePath)

    /** يشغّل ffmpeg اللي داخل جالب، ويقرا «time=» عشان شريط التقدم. يرجع رسالة الخطأ أو null. */
    fun ffmpeg(c: Context, args: List<String>, dur: Int, progress: (Float) -> Unit): String? {
        if (cancelled) return "أُلغي"
        Engine.init(c)
        val bin = File(c.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        val base = File(c.noBackupFilesDir, "youtubedl-android/packages")
        val pb = ProcessBuilder(listOf(bin.absolutePath) + args).redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] = "${base}/python/usr/lib:${base}/ffmpeg/usr/lib"
        pb.environment()["TMPDIR"] = c.cacheDir.absolutePath
        val p = pb.start(); proc = p
        val tail = ArrayDeque<String>()
        val rx = Regex("time=(\\d+):(\\d+):(\\d+)\\.(\\d+)")
        p.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { l ->
                tail.addLast(l); if (tail.size > 12) tail.removeFirst()
                rx.find(l)?.let { m -> val (hh, mm, ss) = m.destructured; progress(((hh.toInt() * 3600 + mm.toInt() * 60 + ss.toInt()).toFloat() / dur).coerceIn(0f, 1f)) }
            }
        }
        val code = p.waitFor(); proc = null
        if (code == 0) return null
        val t = tail.joinToString("\n")
        android.util.Log.w("jalib", "mix ffmpeg $code: $t")
        return when {
            cancelled -> "أُلغي"
            t.contains("No space left", true) -> "لا توجد مساحة كافية في الجوال"
            t.contains("does not contain any stream", true) || t.contains("matches no streams", true) || t.contains("Invalid data", true) -> BAD_FILE
            else -> "تعذّر إنشاء الفيديو"
        }
    }

    fun cancel() { cancelled = true; proc?.destroy() }

    val busy get() = state is St.Making || state is St.Fetching

    /** يبدأ الإنشاء في الخلفية (يكمل لو طلعت من الشاشة) ويحفظ النتيجة في ألبوم جالب. */
    fun start(c: Context, photos: List<Rec>, sound: Sound, startSec: Int, want: Int, audioOnly: Boolean) {
        if (busy) return
        val app = c.applicationContext
        cancelled = false
        state = St.Making(0f, audioOnly)
        scope.launch {
            val d = File(dir(app), "job").apply { deleteRecursively(); mkdirs() }
            state = try {
                val dur = real(sound.seconds, startSec, want)
                val base = Engine.safe(photos.firstOrNull()?.title?.takeIf { !audioOnly } ?: sound.title)
                val out = File(d, if (audioOnly) "$base.m4a" else "$base.mp4")
                val err = if (audioOnly) ffmpeg(app, audioArgs(sound.file, startSec, dur, out), dur) { state = St.Making(it, true) }
                else {
                    val files = photos.mapIndexed { i, r -> copyIn(app, Uri.parse(r.uri), "p$i.img", d) }
                    val (w, h) = frame(files.first())
                    ffmpeg(app, videoArgs(files, sound.file, startSec, dur, w, h, out), dur) { state = St.Making(it, false) }
                }
                if (err != null) St.Failed(err)
                else if (!out.exists() || out.length() < 100) St.Failed("تعذّر إنشاء الفيديو")
                else {
                    val site = if (audioOnly) sound.site else photos.firstOrNull()?.site ?: "local"
                    val j = Job(url = "", title = out.nameWithoutExtension, site = site, kind = if (audioOnly) Kind.AUDIO else Kind.VIDEO, duration = dur,
                        thumb = photos.firstOrNull()?.uri.takeIf { !audioOnly })
                    St.Done(Library.publish(app, out, j))
                }
            } catch (t: Throwable) {
                android.util.Log.w("jalib", "mix", t)
                St.Failed(if (cancelled) "أُلغي" else t.message?.takeIf { it.any { ch -> ch in '\u0600'..'\u06FF' } } ?: "تعذّر إنشاء الفيديو")
            } finally { d.deleteRecursively() }
            if (cancelled) state = St.Idle
            (state as? St.Done)?.let { dn -> runOnMain { android.widget.Toast.makeText(app, if (dn.rec.audio) "حُفظ الصوت في ألبوم جالب" else "حُفظ الفيديو في ألبوم جالب", android.widget.Toast.LENGTH_SHORT).show() } }
        }
    }

    /** يجيب صوت رابط في الخلفية؛ النتيجة توصل للشاشة عن طريق onDone. */
    fun fetch(c: Context, url: String, onDone: (Sound?) -> Unit) {
        if (busy) return
        val app = c.applicationContext
        state = St.Fetching(url)
        scope.launch {
            val r = runCatching { fetchSound(app, url) }
            state = r.exceptionOrNull()?.let { St.Failed(it.message ?: NO_SOUND) } ?: St.Idle
            runOnMain { onDone(r.getOrNull()) }
        }
    }
}
