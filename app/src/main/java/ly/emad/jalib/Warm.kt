package ly.emad.jalib

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * محرك دافي (1.6): في 1.5 كل جلب يشغّل بايثون من الصفر ويحمّل yt-dlp (ثانية أو أكثر قبل ما يبدا يكلم الموقع).
 * هنا نشغّلوه مرة وحدة لما جالب يكون قدامك، ويستنى الطلبات. لما جالب يروح للخلفية يتسكّر (ما فيش أي شي يشتغل في الخلفية،
 * والعملية الواقفة تستنى بلا ما تصرف معالج). لو صار فيه أي غلط، الجلب يرجع للطريقة القديمة (عملية جديدة) وحده.
 */
object Warm {
    private const val SCRIPT = """import sys, io, json, contextlib
sys.path.insert(0, sys.argv[1])
import yt_dlp
out = sys.__stdout__
def run(args):
    o, e, code = io.StringIO(), io.StringIO(), 0
    try:
        with contextlib.redirect_stdout(o), contextlib.redirect_stderr(e):
            yt_dlp.main(args)
    except SystemExit as x:
        code = x.code if isinstance(x.code, int) else (0 if x.code is None else 1)
    except BaseException as x:
        code = 1; e.write(repr(x))
    return {"code": code, "out": o.getvalue(), "err": e.getvalue()}
run(["--version"])
out.write("READY\n"); out.flush()
while True:
    line = sys.stdin.readline()
    if not line: break
    out.write(json.dumps(run(json.loads(line))) + "\n"); out.flush()
"""

    @Volatile private var proc: Process? = null
    private var w: BufferedWriter? = null
    private var r: BufferedReader? = null
    @Volatile private var ready = false
    private val busy = AtomicBoolean(false)
    private val lock = Any()
    /** جالب قدامك (بين onStart وonStop): المحرك الدافي مطلوب. */
    @Volatile var wanted = false
    /** للتجربة والسجل: آخر خطأ رجّعه الدافي، وكم مرة رجعنا للطريقة العادية. */
    @Volatile var lastErr = ""
    @Volatile var fails = 0
    /** للتجربة والسجل: آخر محاولة تشغيل. */
    @Volatile var last = ""
    /** للتجربة: يقفل المحرك الدافي عشان نقيسوا الطريقة القديمة. */
    @Volatile var disabled = false

    /** يشغّل المحرك الدافي (لو مش شغال). يتنادى في خيط جانبي لما جالب يجي للمقدمة. */
    fun start(c: Context) {
        if (disabled) return
        synchronized(lock) {
            if (proc?.isAlive == true) return
            runCatching {
                Engine.init(c)
                val lib = File(c.applicationInfo.nativeLibraryDir)
                val base = File(c.noBackupFilesDir, "youtubedl-android")
                val pk = File(base, "packages")
                val py = File(pk, "python")
                val pb = ProcessBuilder(File(lib, "libpython.so").absolutePath, "-u", "-c", SCRIPT, File(base, "yt-dlp/yt-dlp").absolutePath)
                pb.environment().apply {
                    this["LD_LIBRARY_PATH"] = "${py}/usr/lib:${pk}/ffmpeg/usr/lib:${pk}/aria2c/usr/lib"
                    this["SSL_CERT_FILE"] = "${py}/usr/etc/tls/cert.pem"
                    this["PATH"] = System.getenv("PATH") + ":" + lib.absolutePath
                    this["PYTHONHOME"] = "${py}/usr"; this["HOME"] = "${py}/usr"
                    this["TMPDIR"] = c.cacheDir.absolutePath
                }
                pb.redirectError(File(c.cacheDir, "warm.err"))
                val p = pb.start()
                proc = p; w = p.outputStream.bufferedWriter(); r = p.inputStream.bufferedReader()
                ready = false
                val t0 = System.currentTimeMillis(); val seen = StringBuilder()
                // أول سطر لازم «READY»؛ أي سطر قبله (تحذيرات) نتجاوزوه
                while (true) {
                    val line = r!!.readLine() ?: break
                    if (line.trim() == "READY") { ready = true; break }
                    if (seen.length < 400) seen.append(line.take(120)).append(" | ")
                }
                last = "ready=$ready in ${System.currentTimeMillis() - t0}ms alive=${p.isAlive} out=$seen err=${runCatching { File(c.cacheDir, "warm.err").readText().takeLast(400) }.getOrDefault("")}"
                android.util.Log.i("jalib", "warm engine: $last")
                if (!ready || !wanted) stopLocked()
            }.onFailure { last = "fail ${it.message}"; android.util.Log.w("jalib", "warm engine: ${it.message}"); stopLocked() }
        }
    }

    /**
     * يسكّر المحرك الدافي من غير ما يستنى القفل: يتنادى من onStop في الخيط الرئيسي، والقفل ممكن يكون ماسكه جلب شغال
     * أو تشغيل المحرك نفسه (ثواني). سكّر العملية يخلّي الجلب الشغال يرجع للطريقة العادية وحده.
     */
    fun stop() { val p = proc; ready = false; proc = null; runCatching { p?.destroy() } }
    private fun stopLocked() { val p = proc; ready = false; proc = null; w = null; r = null; runCatching { p?.destroy() } }

    val alive get() = ready && proc?.isAlive == true

    /**
     * يشغّل أوامر المحرك في العملية الدافية. يرجع null لو مش جاهز أو مشغول (فالجلب يرجع للطريقة العادية).
     * لو رجع خطأ، يرجّع null كمان، والجلب يعاود بالطريقة العادية (نفس النتيجة ونفس رسالة الخطأ).
     */
    fun run(args: List<String>): String? {
        if (disabled || !alive || !busy.compareAndSet(false, true)) return null
        try {
            val res = synchronized(lock) {
                val ww = w ?: return null; val rr = r ?: return null
                runCatching { ww.write(JSONArray(args).toString()); ww.newLine(); ww.flush(); rr.readLine() }.getOrNull()
            } ?: run { stop(); return null }
            val o = JSONObject(res)
            // أي خطأ في الدافي: نرجعوا للطريقة العادية (عملية جديدة) عشان النتيجة تبقى نفسها بالضبط، ونسجلوا الخطأ
            if (o.optInt("code") != 0) { lastErr = o.optString("err").takeLast(1500); fails++; android.util.Log.w("jalib", "warm failed, falling back: ${lastErr.takeLast(300)}"); return null }
            return o.optString("out")
        } finally { busy.set(false) }
    }
}
