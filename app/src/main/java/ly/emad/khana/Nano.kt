package ly.emad.khana

import android.graphics.Bitmap
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * جيمناي نانو: الذكاء اللي داخل الهاتف نفسه (Samsung S25 فيه). يشوف صورة الكلام ويقول نوع الخط (نسخ، كوفي، رقعة…)
 * وهل هو عريض. ما يمشي شي للإنترنت. لو الهاتف ما فيهوش، ولا ما خلصش تنزيله، ولا تأخر، نكملوا بالمطابقة العادية من غيره.
 */
object Nano {
    enum class State { NONE, DOWNLOADABLE, DOWNLOADING, READY }
    class Hint(val style: String, val bold: Boolean)

    /** الأنواع، وعائلات الخطوط اللي معانا من كل نوع. */
    val styles = mapOf(
        "naskh" to setOf("naskh", "scheherazade", "amiri", "markazi", "lateef", "harmattan", "mirza"),
        "kufi" to setOf("kufi", "reemkufi", "kufam"),
        "sans" to setOf("sans", "tajawal", "cairo", "almarai", "plex", "readex", "vazir", "rubik", "mada", "alexandria", "estedad", "zain", "changa"),
        "ruqaa" to setOf("ruqaa"),
        "display" to setOf("lalezar", "jomhuria", "rakkas", "blaka", "lemonada", "baloo", "marhey", "katibeh", "qahiri", "vibes", "playpen", "messiri"),
    )

    private val model by lazy { Generation.getClient() }
    @Volatile var state = State.NONE; private set
    @Volatile var lastUsed = false; private set

    suspend fun check(): State = runCatching {
        when (model.checkStatus()) {
            FeatureStatus.AVAILABLE -> State.READY
            FeatureStatus.DOWNLOADABLE -> State.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> State.DOWNLOADING
            else -> State.NONE
        }
    }.getOrDefault(State.NONE).also { state = it }

    /** ينزّل النموذج مرة وحدة من جوجل (هذا الشي الوحيد اللي يحتاج إنترنت، وما فيهش أي بيانات منك). */
    suspend fun download(progress: (Long) -> Unit = {}): Boolean {
        var ok = false
        runCatching {
            model.download().collect { s ->
                when (s) {
                    is DownloadStatus.DownloadProgress -> progress(s.totalBytesDownloaded)
                    is DownloadStatus.DownloadCompleted -> ok = true
                    is DownloadStatus.DownloadFailed -> ok = false
                    else -> {}
                }
            }
        }
        check(); return ok
    }

    /** يسأل نانو على صورة كلام. يرجّع null لو مش جاهز ولا ما جاوبش في 6 ثواني. */
    fun hint(crop: Bitmap): Hint? = runCatching {
        runBlocking {
            withTimeoutOrNull(7000) {
                if (check() != State.READY) return@withTimeoutOrNull null
                val q = "This image is a piece of Arabic text from a printed form. Classify its typeface style as exactly one of: " +
                    "naskh, kufi, sans, ruqaa, display. Then say bold or regular. Answer with two words only, like: naskh bold"
                val r = model.generateContent(generateContentRequest(ImagePart(crop), TextPart(q)) { temperature = 0f })
                parse(r.candidates.firstOrNull()?.text ?: "")
            }
        }
    }.getOrNull().also { lastUsed = it != null }

    internal fun parse(a: String): Hint? {
        val t = a.lowercase()
        val st = styles.keys.firstOrNull { t.contains(it) } ?: return null
        return Hint(st, t.contains("bold") && !t.contains("not bold"))
    }
}
