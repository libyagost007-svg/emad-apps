package ly.emad.jalib

import android.webkit.CookieManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * مختبر فقط (فرع jalib-lab-ig): ليش ريلز إنستغرام المقيّدة تطيح، وهل ملف الكوكيز اللي يكتبه التطبيق
 * يدخّل yt-dlp في طريق «مسجّل دخول». ما فيه حساب حقيقي: نستعملوا sessionid وهمي.
 */
@RunWith(AndroidJUnit4::class)
class LabTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext
    private val dir = File(c.getExternalFilesDir(null), "lab").apply { mkdirs() }
    private val log = StringBuilder()
    private fun note(s: String) { log.append(s).append('\n'); android.util.Log.i("jalib-lab", s.take(3000)); File(dir, "lab.txt").writeText(log.toString()) }

    private fun run(tag: String, url: String, extra: List<String> = emptyList()) {
        note("\n===== $tag  $url")
        val r = YoutubeDLRequest(url)
        r.addOption("-J"); r.addOption("--no-playlist"); r.addOption("-v")
        Engine.common(c, r)
        extra.forEach { r.addOption(it) }
        val t0 = System.currentTimeMillis()
        try {
            val res = YoutubeDL.getInstance().execute(r)
            val js = res.out.lineSequence().lastOrNull { it.trim().startsWith("{") }
            note("RESULT OK in ${System.currentTimeMillis() - t0}ms; json=${js?.length ?: 0} chars")
            if (js != null) runCatching { val i = Engine.parse(url, org.json.JSONObject(js)); note("title=${i.title.take(60)} site=${i.site} qualities=${i.qualities}") }
            note("STDERR:\n" + res.err.lines().filter { interesting(it) }.joinToString("\n"))
        } catch (t: Throwable) {
            note("RESULT FAIL in ${System.currentTimeMillis() - t0}ms")
            val m = t.message ?: t.toString()
            note("STDERR:\n" + m.lines().filter { interesting(it) }.joinToString("\n"))
            note("FRIENDLY (current app): " + Engine.friendly(m))
        }
    }
    private fun interesting(l: String) = l.contains("[Instagram]") || l.contains("ERROR") || l.contains("WARNING") ||
        l.contains("cookie", true) || l.contains("impersonat", true) || l.contains("[debug] Optional libraries") || l.contains("yt-dlp version")

    /** نفس طريقة شاشة الحسابات في التطبيق بالضبط. */
    private fun captureLikeApp(): List<String> {
        val cm = CookieManager.getInstance(); cm.flush()
        val exp = System.currentTimeMillis() / 1000 + 365L * 86400
        return listOf("https://www.instagram.com").flatMap { h -> (cm.getCookie(h) ?: "").split(";").mapNotNull { kv ->
            val p = kv.trim().split("=", limit = 2); if (p.size == 2 && p[0].isNotBlank()) ".instagram.com\tTRUE\t/\tTRUE\t$exp\t${p[0]}\t${p[1]}" else null } }.distinct()
    }

    @Test fun lab() {
        Engine.init(c)
        note("bundled yt-dlp ${Engine.version(c)}")
        runCatching { note("update: " + Engine.update(c)) }.onFailure { note("update failed: ${it.message}") }
        note("yt-dlp now ${Engine.version(c)}")
        Cookies.remove(c, "instagram")
        note("cookie file bytes (should be small): ${Engine.cookieFile(c).length()}")

        val restricted = listOf("https://www.instagram.com/reel/DhIauppNAde/", "https://www.instagram.com/reel/DhlauppNAde/")
        val public = listOf("https://www.instagram.com/reel/Chunk8-jurw/", "https://www.instagram.com/p/BQ0eAlwhDrw/")

        // ١) بدون حساب: اللي يصير على جواله اليوم
        restricted.forEach { run("A logged-out restricted", it) }
        public.forEach { run("B logged-out public", it) }

        // ٢) كوكيز وهمية بنفس طريقة التطبيق: نحطوها في CookieManager (sessionid HttpOnly) ونلقطوها كيف التطبيق
        ins.runOnMainSync {
            val cm = CookieManager.getInstance()
            cm.setCookie("https://www.instagram.com", "sessionid=12345678%3AFAKEFAKEFAKE%3A1%3AAYfake; Domain=.instagram.com; Path=/; Secure; HttpOnly")
            cm.setCookie("https://www.instagram.com", "csrftoken=fakecsrf123; Domain=.instagram.com; Path=/; Secure")
            cm.setCookie("https://www.instagram.com", "ds_user_id=12345678; Domain=.instagram.com; Path=/; Secure")
            cm.flush()
        }
        Thread.sleep(800)
        var lines: List<String> = emptyList()
        ins.runOnMainSync { lines = captureLikeApp() }
        note("\ncaptured ${lines.size} cookie lines; names=${lines.map { it.split("\t")[5] }}; sessionid captured=${lines.any { it.contains("\tsessionid\t") }}")
        Cookies.save(c, "instagram", lines)
        note("cookie file:\n" + Engine.cookieFile(c).readText().lines().joinToString("\n") { l -> l.split("\t").let { if (it.size == 7) it.take(6).joinToString("\t") + "\t<value ${it[6].length}ch>" else l } })
        run("C fake-session restricted", restricted[0])
        run("D fake-session public", public[0])
        Cookies.remove(c, "instagram")
        ins.runOnMainSync { CookieManager.getInstance().removeAllCookies(null) }
        note("\nDONE")
    }
}
