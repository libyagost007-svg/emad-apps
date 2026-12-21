package ly.emad.nasikh

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas as UiCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as DStroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

// =====================================================================
//  تعبئة نموذج من مستند: ياخذ المعلومات من المستند الأول ويكتبها في
//  خانات النموذج الورقي الممسوح، ويطلع نسخة جديدة والأصلي يقعد كما هو.
// =====================================================================

/** إعدادات التعبئة: مفتاح Gemini ولون الحبر. */
object FillPrefs {
    private var sp: android.content.SharedPreferences? = null
    private var _key by mutableStateOf("")
    private var _paid by mutableStateOf(false)
    private var _blue by mutableStateOf(true)
    /** أسرع نموذج نجح في آخر فحص. */
    var model: String get() = sp?.getString("model", "") ?: ""; set(v) { sp?.edit()?.putString("model", v)?.apply() }
    var key: String get() = _key; set(v) { _key = v.trim(); sp?.edit()?.putString("key", _key)?.apply() }
    /** المفتاح عليه فوترة: Google ما تستخدمش البيانات، فما نحذّروش. */
    var paid: Boolean get() = _paid; set(v) { _paid = v; sp?.edit()?.putBoolean("paid", v)?.apply() }
    var blue: Boolean get() = _blue; set(v) { _blue = v; sp?.edit()?.putBoolean("blue", v)?.apply() }
    fun init(c: Context) { if (sp != null) return; sp = c.getSharedPreferences("fill", Context.MODE_PRIVATE).also { _key = it.getString("key", "") ?: ""; _paid = it.getBoolean("paid", false); _blue = it.getBoolean("blue", true) } }
}

/** خانة في النموذج. box: يسار، فوق، يمين، تحت، بنسب من 0 إلى 1 داخل صفحتها. */
class Field(val page: Int, val label: String, value: String, val box: RectF, val from: String) {
    var value by mutableStateOf(value)
    var on by mutableStateOf(value.isNotBlank())
    /** مشكلة تمنع الكتابة التلقائية: كتابة مطبوعة داخل الخانة، أو نص أطول منها. */
    var problem by mutableStateOf<String?>(null)
}

/** صفحات مستند: صور جاهزة للإرسال والرسم، ونصها إن كان معروف. */
class Pages(val name: String, val pics: List<Bitmap>, val text: String?)

object FillAi {
    /** للاختبار: يرجّع رد Gemini بدل الإنترنت. */
    @Volatile var fake: ((Int, Int) -> String)? = null
    /** للاختبار: بدل الشبكة، يستقبل النموذج والطلب ويرجّع (الكود، الرد). */
    @Volatile var transport: ((String, String) -> Pair<Int, String>)? = null
    /** نماذج 3.x الحالية، الأسرع أول. النموذج اللي نجح في الفحص يتقدّم عليهم. */
    /** بالترتيب من الأقوى للأخف: التعبئة تحتاج قراءة دقيقة للخط العربي، مش سرعة. */
    val models = listOf("gemini-3.5-flash", "gemini-3.6-flash", "gemini-flash-latest", "gemini-3.1-flash-lite", "gemini-3.5-flash-lite")
    private fun order(): List<String> = FillPrefs.model.let { m -> if (m.isBlank()) models else listOf(m) + (models - m) }
    /** المرحلة من التعبئة: 1 قراءة المستند الأول، 2 المطابقة مع النموذج. */
    var phase by mutableIntStateOf(0)
    const val HOST = "generativelanguage.googleapis.com"

    /** IPv4 أول: لو طريق IPv6 في الشبكة عاطل ما يتعلقش الطلب. */
    private val v4first = object : okhttp3.Dns { override fun lookup(hostname: String): List<java.net.InetAddress> = okhttp3.Dns.SYSTEM.lookup(hostname).sortedBy { if (it is java.net.Inet4Address) 0 else 1 } }
    private val http: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder().dns(v4first).connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS).writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS).retryOnConnectionFailure(true).build()
    }

    /** المرحلة الحالية، تعرضها الشاشة مع العدّاد. */
    var stage by mutableStateOf("")
    var sent by mutableFloatStateOf(0f)
    var mb by mutableFloatStateOf(0f)
    var since by mutableLongStateOf(0L)
    @Volatile private var live: okhttp3.Call? = null
    @Volatile private var cancelled = false
    /** يقطع الطلب الجاري فورا. */
    fun cancel() { cancelled = true; runCatching { live?.cancel() } }
    private fun at(s: String) { stage = s; since = System.currentTimeMillis() }

    private val prompt = """
You fill in a scanned PAPER FORM using information from a SOURCE document. Both are mostly in Arabic (Libya), sometimes English.
The information is given as a FACTS list (read from the SOURCE document). Images marked FORM are the blank scanned form.
Find EVERY empty place on the FORM where a person is expected to write: dotted lines (.....), underscores (____), empty boxes, empty table cells, blanks after a printed label such as "الاسم:".
For each one return:
- page: 1-based FORM page number.
- label: the printed label that names this blank, exactly as printed on the form.
- value: the matching information copied EXACTLY from the FACTS (same spelling, same digits, same language). Match by meaning, not exact label text: e.g. "اسم المولود" = "الاسم", "اسم الأب" may need the father part of a full name, a date may need splitting into day / month / year blanks. Dates and numbers exactly as in the source. If the source does not contain it, use "". Never guess or invent. Leave signature, stamp, and "for office use" blanks as "".
- box: [ymin, xmin, ymax, xmax] on that FORM page, integers 0-1000, covering only the EMPTY writing area (not the printed label). For a dotted or underlined blank the box should reach from the line up to about one text line above it.
- from: the FACTS label you used ("" if none).
Also return title: a short Arabic name for the form (for example "طلب فتح حساب").
""".trimIndent()

    private val schema = JSONObject("""
{"type":"OBJECT","properties":{"title":{"type":"STRING"},"fields":{"type":"ARRAY","items":{"type":"OBJECT","properties":{
"page":{"type":"INTEGER"},"label":{"type":"STRING"},"value":{"type":"STRING"},"box":{"type":"ARRAY","items":{"type":"INTEGER"}},"from":{"type":"STRING"}},
"required":["page","label","value","box"]}}},"required":["title","fields"]}
""")

    private fun jpeg(b: Bitmap): String {
        val k = minOf(1f, 1600f / maxOf(b.width, b.height))
        val s = if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).roundToInt(), (b.height * k).roundToInt(), true) else b
        val o = ByteArrayOutputStream(); s.compress(Bitmap.CompressFormat.JPEG, 85, o); if (s !== b) s.recycle()
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
    }

    private fun body(model: String, parts: JSONArray, shape: JSONObject?, think: Boolean, level: String): String {
        val g = JSONObject().put("temperature", 0)
        if (shape != null) g.put("responseMimeType", "application/json").put("responseSchema", shape)
        // تفكير قليل: نماذج 3.x تفهم المستوى، و2.5 تفهم الميزانية
        if (think) g.put("thinkingConfig", if (model.startsWith("gemini-2")) JSONObject().put("thinkingBudget", if (level == "minimal") 0 else 1024) else JSONObject().put("thinkingLevel", level))
        return JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts))).put("generationConfig", g).toString()
    }

    /** يجرب النماذج بالترتيب، والتفكير مطفي. يرجّع (النموذج، نص الرد). */
    private fun call(key: String, parts: JSONArray, shape: JSONObject?, wait: Int, level: String = "low", list: List<String> = order()): Pair<String, String> {
        var last: String? = null
        for (m in list) {
            var think = true
            while (true) {
                val r = post(m, key, body(m, parts, shape, think, level), wait)
                // نموذج ما يقبلش إطفاء التفكير: نعاودوا بدون الإعداد
                if (r.first == 400 && think && (r.second.contains("thinking", true) || r.second.contains("budget", true))) { think = false; continue }
                if (r.first == 404 || (r.first == 400 && r.second.contains("not found", true))) { last = "النموذج $m مش متاح"; break }
                if (r.first != 200) error(why(r.first, r.second) + " (كود ${r.first}، $m)")
                val o = JSONObject(r.second); val c = o.optJSONArray("candidates")?.optJSONObject(0) ?: error("Gemini ما رجّعش رد ($m)")
                val text = StringBuilder(); c.optJSONObject("content")?.optJSONArray("parts")?.let { a -> for (i in 0 until a.length()) { val p = a.getJSONObject(i); if (!p.optBoolean("thought")) text.append(p.optString("text")) } }
                if (text.isBlank()) error(if (c.optString("finishReason") == "SAFETY") "Gemini رفض المستند" else "Gemini رجّع رد فاضي ($m)")
                return m to text.toString()
            }
        }
        error(last ?: "ما قدرناش نوصلوا لـ Gemini")
    }

    /** اختبار المفتاح: كلمة وحدة بلا صور، ويرجّع النتيجة والوقت. */
    suspend fun ping(key: String): String = withContext(Dispatchers.IO) {
        check(key.isNotBlank()) { "حط المفتاح أول" }
        val t0 = System.currentTimeMillis()
        val (m, _) = call(key, JSONArray().put(JSONObject().put("text", "Reply with the single word OK")), null, 30, "minimal")
        "المفتاح شغال، ردّ خلال " + String.format(java.util.Locale.US, "%.1f", (System.currentTimeMillis() - t0) / 1000f) + " ثانية ($m)"
    }

    private val extractPrompt = """
EXTRACT_FACTS. The images are a scanned SOURCE document, mostly Arabic (Libya). Read ALL of it carefully, printed and handwritten.
List EVERY piece of information it contains as label/value pairs: full names and each name part (first name, father, grandfather, family name, mother's name), dates (birth, issue, expiry, marriage…), places, national/registration/ID/record/account numbers, nationality, gender, religion, job, address, phone numbers, and anything else written.
- label: the printed label next to it as written, or a short Arabic description if there is no label.
- value: exactly as written (same spelling, same digits). Do not translate, do not guess. Skip empty labels.
Return the facts in reading order.
""".trimIndent()
    private val factsShape = JSONObject("""{"type":"OBJECT","properties":{"facts":{"type":"ARRAY","items":{"type":"OBJECT","properties":{"label":{"type":"STRING"},"value":{"type":"STRING"}},"required":["label","value"]}}},"required":["facts"]}""")

    fun parseFacts(json: String): List<Pair<String, String>> {
        val t = json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val a = try { JSONObject(t).optJSONArray("facts") ?: JSONArray() } catch (e: Exception) { error("رد Gemini مش مفهوم، عاود المحاولة") }
        return (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { it.optString("label").trim() to it.optString("value").trim() } }.filter { it.second.isNotEmpty() }
    }

    /** على خطوتين: يقرا المستند الأول لقائمة معلومات، وبعدها يحطها في خانات النموذج. يرجّع (الاسم، الخانات، المعلومات). */
    suspend fun ask(key: String, src: Pages, form: Pages): Triple<String, List<Field>, List<Pair<String, String>>> = withContext(Dispatchers.IO) {
        fake?.let { phase = 2; at("ننتظروا رد Gemini"); val (t, f) = parse(it(src.pics.size, form.pics.size), form.pics.size); return@withContext Triple(t, f, emptyList()) }
        check(key.isNotBlank()) { "حط مفتاح Gemini في الإعدادات أول" }
        // 1) قراءة المستند الأول
        phase = 1
        val p1 = JSONArray().put(JSONObject().put("text", extractPrompt))
        src.pics.forEachIndexed { i, b -> p1.put(JSONObject().put("text", "SOURCE page ${i + 1}")); p1.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", jpeg(b)))) }
        val (m, r1) = call(key, p1, factsShape, 90)
        val facts = parseFacts(r1)
        if (facts.isEmpty()) error("Gemini ما قدرش يقرا أي معلومة من المستند الأول ($m)، جرّب صورة أوضح")
        // 2) المطابقة مع النموذج، بنفس النموذج اللي نجح
        phase = 2
        val list = facts.joinToString("\n") { "- ${it.first}: ${it.second}" }
        val p2 = JSONArray().put(JSONObject().put("text", prompt)).put(JSONObject().put("text", "FACTS (everything read from the SOURCE document):\n$list"))
        form.pics.forEachIndexed { i, b -> p2.put(JSONObject().put("text", "FORM page ${i + 1}")); p2.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", jpeg(b)))) }
        val (t, f) = parse(call(key, p2, schema, 90, "low", listOf(m) + (order() - m)).second, form.pics.size)
        Triple(t, f, facts)
    }

    private fun post(model: String, key: String, json: String, wait: Int): Pair<Int, String> {
        cancelled = false; sent = 0f; at("نتصلوا بـ Gemini")
        transport?.let { return it(model, json) }
        val bytes = json.toByteArray(); mb = bytes.size / 1048576f
        val body = object : okhttp3.RequestBody() {
            override fun contentType() = "application/json; charset=utf-8".toMediaType()
            override fun contentLength() = bytes.size.toLong()
            override fun writeTo(sink: okio.BufferedSink) { at("نرفعوا"); var i = 0; while (i < bytes.size) { val n = minOf(16384, bytes.size - i); sink.write(bytes, i, n); sink.flush(); i += n; sent = i.toFloat() / bytes.size }; at("ننتظروا رد Gemini") }
        }
        val req = okhttp3.Request.Builder().url("https://$HOST/v1beta/models/$model:generateContent").header("x-goog-api-key", key).post(body).build()
        val c = http.newBuilder().readTimeout(wait.toLong(), java.util.concurrent.TimeUnit.SECONDS).build().newCall(req); live = c
        try {
            c.execute().use { r -> return r.code to (r.body?.string() ?: "") }
        } catch (e: java.net.UnknownHostException) { error("ما فيش إنترنت، أو خوادم Google مش واصلة")
        } catch (e: java.net.SocketTimeoutException) {
            error(when { stage.startsWith("نتصلوا") -> "ما قدرناش نتصلوا بخوادم Google خلال 15 ثانية"; stage.startsWith("نرفعوا") -> "الرفع وقف عند ${(sent * 100).toInt()}%، الإنترنت ضعيف"; else -> "Gemini ما ردّش خلال $wait ثانية ($model)" })
        } catch (e: java.io.IOException) {
            if (cancelled || c.isCanceled()) throw java.util.concurrent.CancellationException("انلغى")
            error("انقطع الاتصال أثناء «${stage}» ($model)")
        } finally { live = null }
    }

    /** سطر في تقرير الفحص: الخطوة، النتيجة، ونجحت ولا لا (null: معلومة). */
    class Check(val step: String, val result: String, val ok: Boolean?)

    /** فحص كامل خطوة بخطوة: العنوان، الاتصال، التشفير، قائمة النماذج، وكل نموذج بروحه. */
    suspend fun diagnose(key: String, each: (Check) -> Unit): Unit = withContext(Dispatchers.IO) {
        check(key.isNotBlank()) { "حط المفتاح أول" }
        fun ms(t0: Long) = "${System.currentTimeMillis() - t0} م.ث"
        fun sec(t0: Long) = String.format(java.util.Locale.US, "%.1f ث", (System.currentTimeMillis() - t0) / 1000f)
        if (transport == null) {
            var t0 = System.currentTimeMillis()
            val ips = try { java.net.InetAddress.getAllByName(HOST).toList() } catch (e: Exception) { each(Check("البحث عن العنوان", "فشل: ${e.javaClass.simpleName}", false)); return@withContext }
            val v4 = ips.filterIsInstance<java.net.Inet4Address>(); val v6 = ips.filterIsInstance<java.net.Inet6Address>()
            each(Check("البحث عن العنوان", "${ms(t0)} · IPv4: ${v4.size} · IPv6: ${v6.size}", true))
            for ((name, ip) in listOfNotNull(v4.firstOrNull()?.let { "IPv4" to it }, v6.firstOrNull()?.let { "IPv6" to it })) {
                t0 = System.currentTimeMillis()
                try {
                    java.net.Socket().use { so -> so.connect(java.net.InetSocketAddress(ip, 443), 8000); val tcp = ms(t0); t0 = System.currentTimeMillis()
                        val ssl = (javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory).createSocket(so, HOST, 443, false) as javax.net.ssl.SSLSocket
                        ssl.soTimeout = 8000; ssl.startHandshake(); each(Check("الاتصال $name", "اتصال $tcp · تشفير ${ms(t0)}", true)) }
                } catch (e: Exception) { each(Check("الاتصال $name", "فشل بعد ${sec(t0)}: ${e.javaClass.simpleName}", false)) }
            }
        }
        // قائمة النماذج: طلب بلا توليد، يفحص الطريق والمفتاح
        var t0 = System.currentTimeMillis(); val have = HashSet<String>()
        try {
            val r = transport?.invoke("models", "") ?: http.newBuilder().readTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build().newCall(okhttp3.Request.Builder().url("https://$HOST/v1beta/models?pageSize=200").header("x-goog-api-key", key).build()).execute().use { it.code to (it.body?.string() ?: "") }
            if (r.first != 200) { each(Check("المفتاح وقائمة النماذج", why(r.first, r.second) + " (كود ${r.first})", false)); return@withContext }
            JSONObject(r.second).optJSONArray("models")?.let { a -> for (i in 0 until a.length()) have.add(a.getJSONObject(i).optString("name").removePrefix("models/")) }
            each(Check("المفتاح وقائمة النماذج", "${sec(t0)} · ${have.size} نموذج متاح", true))
        } catch (e: Exception) { each(Check("المفتاح وقائمة النماذج", "ما ردّش خلال ${sec(t0)} (${e.javaClass.simpleName})", false)); return@withContext }
        // كل نموذج بروحه، والأسرع اللي نجح يصير الأول في التعبئة
        var best: Pair<String, Long>? = null
        for (m in models) {
            if (have.isNotEmpty() && m !in have && m != "gemini-flash-latest") { each(Check(m, "مش متاح لمفتاحك", null)); continue }
            t0 = System.currentTimeMillis()
            try {
                var think = true; var r: Pair<Int, String>
                while (true) { r = post(m, key, body(m, JSONArray().put(JSONObject().put("text", "Reply with the single word OK")), null, think, "minimal"), 30); if (r.first == 400 && think && r.second.contains("thinking", true)) { think = false; continue }; break }
                val dt = System.currentTimeMillis() - t0
                if (r.first == 200) { each(Check(m, "شغال · ${sec(t0)}", true)); if (best == null) best = m to dt } else each(Check(m, why(r.first, r.second) + " (كود ${r.first})", false))
            } catch (e: java.util.concurrent.CancellationException) { throw e } catch (e: Throwable) { each(Check(m, e.message ?: "فشل", false)) }
        }
        best?.let { FillPrefs.model = it.first; each(Check("النتيجة", "التعبئة تستعمل ${it.first}", true)) } ?: each(Check("النتيجة", "ولا نموذج ردّ", false))
    }

    /** رسالة مفهومة لكل خطأ من Gemini. */
    fun why(code: Int, body: String): String {
        val e = runCatching { JSONObject(body).getJSONObject("error") }.getOrNull(); val msg = e?.optString("message").orEmpty(); val st = e?.optString("status").orEmpty()
        return when {
            msg.contains("API key", true) || st == "UNAUTHENTICATED" || code == 401 -> "مفتاح Gemini غلط، راجعه في الإعدادات"
            msg.contains("location", true) || msg.contains("region", true) -> "Gemini مش متاح من منطقتك"
            code == 429 || st == "RESOURCE_EXHAUSTED" -> "وصلت حد الاستخدام المجاني، استنى دقيقة وعاود"
            code == 403 || st == "PERMISSION_DENIED" -> "المفتاح ما عندهش صلاحية لـ Gemini، راجعه في الإعدادات"
            code == 400 -> "Gemini رفض الطلب، جرّب صور أوضح"
            code >= 500 -> "خوادم Gemini مشغولة، عاود بعد شوية"
            else -> "خطأ من Gemini ($code)"
        }
    }

    /** يقرا الرد ويحوّل المربعات لنسب، ويرمي أي خانة مربعها غلط. */
    fun parse(json: String, pages: Int): Pair<String, List<Field>> {
        val t = json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val o = try { JSONObject(t) } catch (e: Exception) { error("رد Gemini مش مفهوم، عاود المحاولة") }
        val a = o.optJSONArray("fields") ?: JSONArray(); val out = ArrayList<Field>()
        for (i in 0 until a.length()) {
            val f = a.optJSONObject(i) ?: continue; val b = f.optJSONArray("box") ?: continue; if (b.length() != 4) continue
            val y0 = b.optDouble(0) / 1000; val x0 = b.optDouble(1) / 1000; val y1 = b.optDouble(2) / 1000; val x1 = b.optDouble(3) / 1000
            val r = RectF(minOf(x0, x1).toFloat().coerceIn(0f, 1f), minOf(y0, y1).toFloat().coerceIn(0f, 1f), maxOf(x0, x1).toFloat().coerceIn(0f, 1f), maxOf(y0, y1).toFloat().coerceIn(0f, 1f))
            if (r.width() < .01f || r.height() < .003f) continue
            val pg = (f.optInt("page", 1) - 1).coerceIn(0, maxOf(0, pages - 1))
            out.add(Field(pg, f.optString("label").trim().trimEnd(':', '：').trim(), f.optString("value").trim(), r, f.optString("from").trim()))
        }
        out.sortWith(compareBy<Field> { it.page }.thenBy { (it.box.top * 40).toInt() }.thenByDescending { it.box.right })
        return o.optString("title").trim().ifEmpty { "نموذج" } to out
    }
}

/** الكتابة على صورة النموذج. */
object FillInk {
    val BLUE = 0xFF1B3A94.toInt(); val BLACK = 0xFF121212.toInt()
    private var face: Typeface? = null
    fun font(c: Context): Typeface = face ?: (runCatching { c.resources.getFont(R.font.tajawal_medium) }.getOrNull() ?: Typeface.DEFAULT).also { face = it }

    /** مستطيل الكتابة بالبكسل: لو الخانة خط رفيع نطلعوا فوقه سطر كتابة. */
    fun area(f: Field, w: Int, h: Int): RectF {
        val r = RectF(f.box.left * w, f.box.top * h, f.box.right * w, f.box.bottom * h)
        val line = h * .024f; if (r.height() < line) r.top = maxOf(0f, r.bottom - line)
        return r
    }

    /**
     * نسبة الحبر المطبوع داخل الخانة، بعد ما نشيلوا الخطوط (المنقّط والمسطّر وحدود المربعات).
     * فوق 3.5% يعني فيه كتابة مطبوعة وما نكتبوش فوقها.
     */
    fun printedInk(b: Bitmap, f: Field): Float {
        val r = area(f, b.width, b.height); val ix = r.width() * .06f; val iy = r.height() * .1f
        val x0 = (r.left + ix).toInt().coerceIn(0, b.width - 1); val x1 = (r.right - ix).toInt().coerceIn(x0 + 1, b.width); val y0 = (r.top + iy).toInt().coerceIn(0, b.height - 1); val y1 = (r.bottom - iy).toInt().coerceIn(y0 + 1, b.height)
        val w = x1 - x0; val h = y1 - y0; if (w < 4 || h < 4) return 0f
        val px = IntArray(w * h); b.getPixels(px, 0, w, x0, y0, w, h)
        val dark = BooleanArray(px.size) { val c = px[it]; ((c shr 16 and 255) * 30 + (c shr 8 and 255) * 59 + (c and 255) * 11) / 100 < 115 }
        val rowLine = BooleanArray(h) { y -> var n = 0; for (x in 0 until w) if (dark[y * w + x]) n++; n > w * .25f }
        val colLine = BooleanArray(w) { x -> var n = 0; for (y in 0 until h) if (dark[y * w + x]) n++; n > h * .6f }
        var n = 0; var k = 0
        for (y in 0 until h) { if (rowLine[y] || (y > 0 && rowLine[y - 1]) || (y < h - 1 && rowLine[y + 1])) continue; for (x in 0 until w) { if (colLine[x]) continue; n++; if (dark[y * w + x]) k++ } }
        return if (n == 0) 0f else k.toFloat() / n
    }

    private fun paint(c: Context, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = font(c); this.color = color }

    /** حجم الخط اللي يخش بيه النص في سطر واحد، أو null لو أطول من الخانة. */
    fun fit(c: Context, text: String, r: RectF, pageH: Int): Float? {
        val p = paint(c, BLACK); val top = minOf(r.height() * .8f, pageH * .03f); val low = maxOf(top * .55f, pageH * .009f)
        var s = top; while (s >= low) { p.textSize = s; if (p.measureText(text) <= r.width() * .96f) return s; s *= .93f }
        return null
    }

    /** يكتب الخانات المفعّلة على نسخة من الصفحة. يرجّع الصفحة الجديدة. */
    fun write(c: Context, page: Bitmap, fields: List<Field>, blue: Boolean): Bitmap {
        val out = page.copy(Bitmap.Config.ARGB_8888, true); val cv = Canvas(out); val p = paint(c, if (blue) BLUE else BLACK)
        for (f in fields) {
            val t = f.value.trim(); if (!f.on || t.isEmpty()) continue
            val r = area(f, out.width, out.height); val s = fit(c, t, r, out.height) ?: continue
            p.textSize = s; val w = r.width().roundToInt().coerceAtLeast(1)
            val l = StaticLayout.Builder.obtain(t, 0, t.length, p, w).setAlignment(Layout.Alignment.ALIGN_NORMAL).setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL).setIncludePad(false).setMaxLines(1).build()
            val base = r.bottom - s * .2f
            cv.save(); cv.translate(r.left, base - l.getLineBaseline(0)); l.draw(cv); cv.restore()
        }
        return out
    }

    /** يحدد المشاكل قبل المراجعة: كتابة مطبوعة داخل الخانة، أو نص طويل. */
    fun check(c: Context, pages: List<Bitmap>, fields: List<Field>) {
        for (f in fields) {
            val b = pages.getOrNull(f.page) ?: continue
            f.problem = when {
                printedInk(b, f) > .035f -> "فيه كتابة مطبوعة داخل الخانة"
                f.value.isNotBlank() && fit(c, f.value.trim(), area(f, b.width, b.height), b.height) == null -> "النص أطول من الخانة، اختصره"
                else -> null
            }
            if (f.problem != null) f.on = false
        }
    }

    /** إعادة فحص الطول بعد تعديل القيمة. */
    fun recheck(c: Context, pages: List<Bitmap>, f: Field) {
        val b = pages.getOrNull(f.page) ?: return
        if (f.problem == "فيه كتابة مطبوعة داخل الخانة") return
        f.problem = if (f.value.isNotBlank() && fit(c, f.value.trim(), area(f, b.width, b.height), b.height) == null) "النص أطول من الخانة، اختصره" else null
    }
}

/** فحص محلي قبل الإرسال: أرقام حسابات أو هويات. */
object Sensitive {
    private val words = listOf("رقم الحساب", "الرقم الوطني", "رقم القيد", "جواز", "IBAN", "آيبان", "ايبان", "بطاقة الهوية", "رقم البطاقة")
    fun found(text: String): Boolean {
        val t = text.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")
        if (words.any { t.contains(it, true) }) return true
        if (Regex("LY\\s?\\d{2}", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        // أرقام الهواتف 10 أرقام، والحسابات والأرقام الوطنية أطول
        return Regex("\\d[\\d \\-]{8,}\\d").findAll(t).any { m -> m.value.count { it.isDigit() } >= 11 }
    }
}

/** تحميل الصفحات من ملف أو من مستند ممسوح. */
object FillLoad {
    private const val LONG = 2300

    fun fromDoc(d: Doc): Pages {
        val pics = d.pages.mapNotNull { p -> val f = if (p.out(false).exists()) p.out(false) else p.view; decode(f, LONG) }
        check(pics.isNotEmpty()) { "ما قدرناش نفتح صفحات «${d.shownTitle}»" }
        return Pages(d.shownTitle, pics.take(8), d.pages.mapNotNull { it.text }.joinToString("\n"))
    }

    suspend fun fromUri(c: Context, u: Uri): Pages = withContext(Dispatchers.IO) {
        val type = c.contentResolver.getType(u) ?: ""; val name = Tools.name(u)
        if (type == "application/pdf" || u.toString().endsWith(".pdf", true)) {
            val n = Tools.pageCount(u); check(n > 0) { "الملف فاضي" }
            return@withContext Pages(name, List(minOf(n, 8)) { Tools.renderPage(u, it, LONG) }, null)
        }
        val f = File(c.cacheDir, "fill" + System.nanoTime()); checkNotNull(c.contentResolver.openInputStream(u)) { "ما قدرناش نفتح الصورة" }.use { i -> f.outputStream().use { i.copyTo(it) } }
        try { Pages(name, listOf(checkNotNull(decode(f, LONG)) { "الصورة ما انفتحتش" }), null) } finally { f.delete() }
    }

    fun decode(f: File, px: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); if (o.outWidth <= 0) return null
        o.inJustDecodeBounds = false; o.inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= px) o.inSampleSize *= 2
        val b = BitmapFactory.decodeFile(f.path, o) ?: return null
        val rot = runCatching { ExifInterface(f.path).rotationDegrees }.getOrDefault(0)
        val k = minOf(1f, px.toFloat() / maxOf(b.width, b.height))
        if (rot == 0 && k >= 1f) return b
        val m = Matrix().apply { postScale(k, k); postRotate(rot.toFloat()) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it !== b) b.recycle() }
    }
}

// =====================================================================
//  الشاشة
// =====================================================================

enum class Step { PICK, CHECKING, ASKING, REVIEW, WRITING }

/** حالة الشاشة باقية لو رحنا للإعدادات أو لاختيار ملف ورجعنا. */
object FillState {
    var src by mutableStateOf<Pages?>(null)
    var form by mutableStateOf<Pages?>(null)
    var step by mutableStateOf(Step.PICK)
    var title by mutableStateOf("")
    val fields = mutableStateListOf<Field>()
    val facts = mutableStateListOf<Pair<String, String>>()
    var warn by mutableStateOf(false)
    var job: kotlinx.coroutines.Job? = null
    fun reset() { src = null; form = null; step = Step.PICK; title = ""; fields.clear(); facts.clear(); warn = false }
}

@Composable fun FillScreen() {
    val c = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { FillPrefs.init(c) }
    var picking by remember { mutableStateOf<Int?>(null) }   // 0 المصدر، 1 النموذج
    var library by remember { mutableStateOf<Int?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        val which = picking; picking = null
        if (u == null || which == null) return@rememberLauncherForActivityResult
        Engine.scope.launchSafe({}) { val p = FillLoad.fromUri(c, u); if (which == 0) FillState.src = p else FillState.form = p }
    }
    BackHandler(FillState.step == Step.REVIEW) { FillState.step = Step.PICK }

    fun send() {
        val s = FillState.src ?: return; val f = FillState.form ?: return
        FillState.step = Step.ASKING
        FillState.job = Engine.scope.launchSafe({ if (FillState.step == Step.ASKING) FillState.step = Step.PICK }) {
            val (t, fs, facts) = FillAi.ask(FillPrefs.key, s, f)
            FillState.facts.clear(); FillState.facts.addAll(facts)
            if (fs.isEmpty()) error("ما لقيناش خانات فارغة في النموذج")
            withContext(Dispatchers.Default) { FillInk.check(c, f.pics, fs) }
            FillState.title = t; FillState.fields.clear(); FillState.fields.addAll(fs); FillState.step = Step.REVIEW
        }
    }
    fun start() {
        val s = FillState.src ?: return
        if (FillPrefs.key.isBlank()) { Nav.say("حط مفتاح Gemini في الإعدادات أول", true); Nav.go(Scr.Settings); return }
        if (FillPrefs.paid) { send(); return }
        FillState.step = Step.CHECKING
        Engine.scope.launchSafe({ if (FillState.step == Step.CHECKING) FillState.step = Step.PICK }) {
            val text = s.text ?: buildString { for (b in s.pics.take(3)) append(Engine.recognize(b)).append('\n') }
            if (Sensitive.found(text)) { FillState.step = Step.PICK; FillState.warn = true } else send()
        }
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF12305A), Night), endY = 900f))) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
            Row(Modifier.padding(top = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.ArrowForward, "رجوع") { if (FillState.step == Step.REVIEW) FillState.step = Step.PICK else Nav.pop() }; Spacer(Modifier.width(14.dp))
                Text(if (FillState.step == Step.REVIEW) "راجع قبل الكتابة" else "تعبئة نموذج", Modifier.weight(1f), fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                RoundIcon(Icons.Rounded.Key, "مفتاح Gemini") { Nav.go(Scr.Settings) }
            }
            when (FillState.step) {
                Step.PICK -> PickPart({ picking = it; pick.launch(arrayOf("application/pdf", "image/*")) }, { library = it }) { start() }
                Step.CHECKING, Step.ASKING -> Working(FillState.step == Step.CHECKING)
                Step.REVIEW, Step.WRITING -> ReviewPart()
            }
        }
        LibraryPicker(library, { library = null }) { d -> val w = library; library = null; Engine.scope.launchSafe({}) { val p = withContext(Dispatchers.IO) { FillLoad.fromDoc(d) }; if (w == 0) FillState.src = p else FillState.form = p } }
        Shade(FillState.warn, { FillState.warn = false }) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Shield, null, Modifier.size(26.dp), tint = Alarm); Spacer(Modifier.width(10.dp)); Text("المستند فيه أرقام حساسة", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
            Text("لقينا فيه أرقام حسابات أو هويات. مع المفتاح المجاني، Google تقدر تستخدم المحتوى لتحسين خدماتها، وممكن يطّلع عليه مراجعين عندها. مستندات الزبائن الأفضل ما تمرّش من المفتاح المجاني.", color = Mist, fontSize = 15.sp, lineHeight = 23.sp)
            WideButton("إلغاء", Icons.Rounded.Close, Modifier.fillMaxWidth()) { FillState.warn = false }
            WideButton("كمّل وابعت", Icons.Rounded.Send, Modifier.fillMaxWidth(), primary = false) { FillState.warn = false; send() }
        }
    }
}

@Composable private fun ColumnScope.PickPart(file: (Int) -> Unit, lib: (Int) -> Unit, go: () -> Unit) {
    Text("ارفق المستند اللي فيه المعلومات، والنموذج الورقي الممسوح. التطبيق يحط كل معلومة في خانتها، وتراجعها قبل ما تنكتب.", color = Mist, fontSize = 15.sp, lineHeight = 22.sp)
    Spacer(Modifier.height(18.dp))
    Slot(1, "المستند الأول", "اللي فيه المعلومات", FillState.src, Icons.Rounded.Description, file, lib)
    Box(Modifier.fillMaxWidth().height(34.dp), Alignment.Center) { Flow() }
    Slot(2, "النموذج", "الورقة اللي فيها الخانات الفاضية", FillState.form, Icons.Rounded.EditNote, file, lib)
    Spacer(Modifier.weight(1f))
    if (FillPrefs.key.isBlank()) Text("يحتاج مفتاح Gemini المجاني، تحطه مرة وحدة من الإعدادات", Modifier.fillMaxWidth().padding(bottom = 10.dp), color = Beam, fontSize = 13.sp, textAlign = TextAlign.Center)
    WideButton("عبّي النموذج", Icons.Rounded.AutoAwesome, Modifier.fillMaxWidth().padding(bottom = 16.dp), enabled = FillState.src != null && FillState.form != null) { go() }
}

/** سهم متحرك من المستند للنموذج. */
@Composable private fun Flow() {
    val t by rememberInfiniteTransition(label = "flow").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "t")
    UiCanvas(Modifier.size(30.dp, 34.dp)) {
        for (i in 0..2) { val y = ((t + i / 3f) % 1f) * size.height; drawCircle(Beam.copy(alpha = 1f - (y / size.height)), 3.dp.toPx(), Offset(size.width / 2, y)) }
    }
}

@Composable private fun Slot(n: Int, title: String, sub: String, p: Pages?, icon: ImageVector, file: (Int) -> Unit, lib: (Int) -> Unit) {
    val which = n - 1
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (p != null) Raised else Deep).border(1.dp, if (p != null) Beam.copy(alpha = .55f) else Color.Transparent, RoundedCornerShape(24.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(50.dp, 64.dp).shadow(6.dp, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp)).background(if (p != null) Color.White else Beam.copy(alpha = .14f)), Alignment.Center) {
                val b = p?.pics?.firstOrNull()
                if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(icon, null, Modifier.size(28.dp), tint = Beam)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("$n. $title", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (p != null) "${p.name} · ${pagesWord(p.pics.size)}" else sub, color = Mist, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (p != null) Icon(Icons.Rounded.CheckCircle, "جاهز", Modifier.size(26.dp), tint = Beam)
        }
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            SmallChoice(Icons.Rounded.DocumentScanner, "من الممسوحة", Modifier.weight(1f)) { lib(which) }
            SmallChoice(Icons.Rounded.FolderOpen, "ملف أو صورة", Modifier.weight(1f)) { file(which) }
        }
    }
}

@Composable private fun SmallChoice(icon: ImageVector, t: String, m: Modifier, onClick: () -> Unit) =
    Row(m.press(onClick = onClick).height(44.dp).clip(RoundedCornerShape(14.dp)).background(Night.copy(alpha = .45f)).padding(horizontal = 10.dp), Arrangement.Center, Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = Beam); Spacer(Modifier.width(6.dp)); Text(t, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }

/** انتظار: ورقتين وشعاع يمر بيناتهم. */
@Composable private fun ColumnScope.Working(checking: Boolean) {
    val t by rememberInfiniteTransition(label = "w").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "t")
    Spacer(Modifier.weight(1f))
    Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
        listOf(FillState.src, FillState.form).forEachIndexed { i, p ->
            Box(Modifier.size(110.dp, 150.dp).shadow(14.dp, RoundedCornerShape(8.dp), spotColor = Beam).clip(RoundedCornerShape(8.dp)).background(Paper).sweep(Color(0xFF1C9BE0), 1100 + i * 300)) {
                p?.pics?.firstOrNull()?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            if (i == 0) UiCanvas(Modifier.size(54.dp, 20.dp)) { drawLine(Beam.copy(alpha = .3f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx()); drawCircle(Beam, 5.dp.toPx(), Offset(size.width * (1 - t), size.height / 2)) }
        }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(250); now = System.currentTimeMillis() } }
    val st = FillAi.stage; val secs = ((now - FillAi.since) / 1000).coerceAtLeast(0)
    val (head, sub) = when {
        checking -> "نفحص المستند قبل الإرسال" to "نشوفوا لو فيه أرقام حسابات أو هويات"
        st.startsWith("نرفعوا") -> "نرفعوا المستندين" to String.format(java.util.Locale.US, "%.1f م.ب · %d%%", FillAi.mb, (FillAi.sent * 100).toInt())
        st.startsWith("ننتظروا") && FillAi.phase == 1 -> "نقروا المستند الأول" to "الخطوة 1 من 2 · $secs ثانية"
        st.startsWith("ننتظروا") && FillAi.phase == 2 -> "نطابقوا مع النموذج" to "الخطوة 2 من 2 · $secs ثانية"
        st.startsWith("ننتظروا") -> "ننتظروا رد Gemini" to "$secs ثانية"
        else -> "نتصلوا بـ Gemini" to "$secs ثانية"
    }
    Text(head, Modifier.fillMaxWidth().padding(top = 28.dp), fontWeight = FontWeight.Bold, fontSize = 19.sp, textAlign = TextAlign.Center)
    Text(sub, Modifier.fillMaxWidth().padding(top = 6.dp), color = Mist, fontSize = 15.sp, textAlign = TextAlign.Center)
    if (!checking && st.startsWith("نرفعوا")) Box(Modifier.padding(top = 14.dp, start = 40.dp, end = 40.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(Raised)) { Box(Modifier.fillMaxWidth(FillAi.sent.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(Beam)) }
    Spacer(Modifier.weight(1.3f))
    if (!checking) WideButton("إلغاء", Icons.Rounded.Close, Modifier.fillMaxWidth().padding(bottom = 16.dp), primary = false) { FillAi.cancel(); FillState.job?.cancel(); FillState.step = Step.PICK }
}

@Composable private fun ColumnScope.ReviewPart() {
    val c = androidx.compose.ui.platform.LocalContext.current
    val form = FillState.form ?: return; val fs = FillState.fields
    var page by remember { mutableIntStateOf(0) }; var focus by remember { mutableStateOf<Field?>(null) }
    val list = rememberLazyListState()
    val on = fs.count { it.on && it.value.isNotBlank() }; val empty = fs.count { it.value.isBlank() }; val bad = fs.count { it.problem != null }
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
        Pill("$on تنكتب", Beam, Night); if (empty > 0) Pill("$empty فاضية", Raised, Mist); if (bad > 0) Pill("$bad تحتاج نظرة", Alarm.copy(alpha = .22f), Alarm)
    }
    // معاينة الصفحة والمربعات
    Box(Modifier.fillMaxWidth().weight(.9f).clip(RoundedCornerShape(18.dp)).background(Deep), Alignment.Center) {
        val b = form.pics[page.coerceIn(0, form.pics.lastIndex)]
        val ratio = b.width.toFloat() / b.height
        Box(Modifier.padding(10.dp).aspectRatio(ratio, matchHeightConstraintsFirst = true)) {
            Image(b.asImageBitmap(), "صفحة النموذج", Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)))
            val pulse by rememberInfiniteTransition(label = "p").animateFloat(.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
            UiCanvas(Modifier.fillMaxSize()) {
                fs.filter { it.page == page }.forEach { f ->
                    val col = when { f.problem != null -> Alarm; !f.on || f.value.isBlank() -> Mist; else -> Color(0xFF1C9BE0) }
                    val tl = Offset(f.box.left * size.width, f.box.top * size.height); val sz = Size(f.box.width() * size.width, maxOf(f.box.height() * size.height, 3f))
                    drawRect(col.copy(alpha = if (f === focus) .35f * pulse else .16f), tl, sz)
                    drawRect(col.copy(alpha = if (f === focus) pulse else .85f), tl, sz, style = DStroke(if (f === focus) 2.5.dp.toPx() else 1.2.dp.toPx()))
                }
            }
        }
        if (form.pics.size > 1) Row(Modifier.align(Alignment.BottomCenter).padding(8.dp).clip(CircleShape).background(Night.copy(alpha = .8f)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            form.pics.indices.forEach { i -> Box(Modifier.press { page = i }.size(32.dp).clip(CircleShape).background(if (i == page) Beam else Color.Transparent), Alignment.Center) { Text("${i + 1}", color = if (i == page) Night else Paper, fontWeight = FontWeight.Bold, fontSize = 14.sp) } }
        }
    }
    LazyColumn(Modifier.fillMaxWidth().weight(1.1f).padding(top = 10.dp), list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (FillState.facts.isNotEmpty()) item { FactsCard() }
        items(fs) { f -> FieldRow(f, f === focus, { focus = f; page = f.page }) { FillInk.recheck(c, form.pics, f) } }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Row(Modifier.press { FillPrefs.blue = !FillPrefs.blue }.height(56.dp).clip(RoundedCornerShape(18.dp)).background(Raised).padding(horizontal = 14.dp).semantics { contentDescription = if (FillPrefs.blue) "حبر أزرق" else "حبر أسود" }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(Color(if (FillPrefs.blue) FillInk.BLUE else FillInk.BLACK)).border(2.dp, Paper, CircleShape)); Spacer(Modifier.width(8.dp))
            Text(if (FillPrefs.blue) "أزرق" else "أسود", fontWeight = FontWeight.Bold)
        }
        WideButton("اكتب في النموذج", Icons.Rounded.Draw, Modifier.weight(1f), enabled = on > 0, busy = FillState.step == Step.WRITING) {
            FillState.step = Step.WRITING
            Engine.scope.launchSafe({ if (FillState.step == Step.WRITING) FillState.step = Step.REVIEW }) {
                val d = withContext(Dispatchers.Default) {
                    val files = form.pics.mapIndexed { i, b -> val o = FillInk.write(c, b, fs.filter { it.page == i }, FillPrefs.blue); File(c.cacheDir, "filled_$i.jpg").also { f -> f.outputStream().use { o.compress(Bitmap.CompressFormat.JPEG, 92, it) }; o.recycle() } }
                    Store.create(Mode.RAW).also { it.title = Namer.clean(FillState.title).ifEmpty { form.name } + " - معبّأ"; it.autoTitle = false } to files
                }
                Engine.importAll(d.first, d.second.map { Uri.fromFile(it) }, plain = true); d.second.forEach { it.delete() }
                FillState.reset(); Nav.say("انكتب النموذج، والأصلي ما تغيّرش"); Nav.swap(Scr.Docu(d.first, false))
            }
        }
    }
}

/** اللي قراه Gemini من المستند الأول: يبيّن هل المشكلة في القراءة ولا في المطابقة. */
@Composable private fun FactsCard() {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Deep).border(1.dp, Beam.copy(alpha = .4f), RoundedCornerShape(18.dp)).press { open = !open }.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Description, null, Modifier.size(20.dp), tint = Beam); Spacer(Modifier.width(8.dp))
            Text("اللي قريناه من المستند الأول (${FillState.facts.size})", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "إخفاء" else "عرض", Modifier.size(22.dp), tint = Mist)
        }
        if (open) FillState.facts.forEach { (l, v) -> Row(Modifier.padding(top = 8.dp)) { Text("$l: ", color = Mist, fontSize = 14.sp); Text(v, fontSize = 14.sp, fontWeight = FontWeight.Medium) } }
    }
}

@Composable private fun Pill(t: String, bg: Color, fg: Color) = Text(t, Modifier.clip(CircleShape).background(bg).padding(horizontal = 12.dp, vertical = 5.dp), color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)

@Composable private fun FieldRow(f: Field, focused: Boolean, select: () -> Unit, changed: () -> Unit) {
    val border = when { f.problem != null -> Alarm; focused -> Beam; else -> Color.Transparent }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (f.on && f.value.isNotBlank()) Raised else Deep).border(1.4.dp, border, RoundedCornerShape(18.dp)).press(onClick = select).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.label.ifEmpty { "خانة بدون عنوان" }, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (f.from.isNotBlank()) Text("من المستند: ${f.from}", color = Mist, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.press { if (f.value.isNotBlank()) f.on = !f.on }.semantics { contentDescription = "اكتب ${f.label}" }) { Switch(f.on && f.value.isNotBlank()) }
        }
        Row(Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).background(Night.copy(alpha = .5f)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (f.value.isEmpty()) Text("ما لقيناهاش في المستند، اكتبها لو تبي", color = Mist.copy(alpha = .7f), fontSize = 15.sp)
                BasicTextField(f.value, { v -> val was = f.value.isBlank(); f.value = v.replace("\n", " "); if (was && v.isNotBlank() && f.problem == null) f.on = true; changed() }, Modifier.fillMaxWidth().semantics { contentDescription = "قيمة ${f.label}" }, singleLine = true,
                    textStyle = TextStyle(fontFamily = Tajawal, color = Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium), cursorBrush = SolidColor(Beam))
            }
            Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp), tint = Mist)
        }
        f.problem?.let { Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.WarningAmber, null, Modifier.size(16.dp), tint = Alarm); Spacer(Modifier.width(6.dp)); Text(it, color = Alarm, fontSize = 13.sp) } }
    }
}

/** اختيار مستند من الممسوحة. */
@Composable private fun LibraryPicker(which: Int?, close: () -> Unit, chosen: (Doc) -> Unit) {
    if (which != null) BackHandler { close() }
    Shade(which != null, close) {
        Text(if (which == 1) "اختار النموذج" else "اختار المستند الأول", fontSize = 19.sp, fontWeight = FontWeight.Bold)
        if (Store.docs.isEmpty()) { Text("ما فيش مستندات ممسوحة بعد.", color = Mist); return@Shade }
        LazyRow(Modifier.fillMaxWidth().height(210.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(Store.docs, key = { it.id }) { d ->
                Column(Modifier.width(118.dp).press { chosen(d) }) {
                    d.pages.firstOrNull()?.let { Sheet(it, 300, Modifier.fillMaxWidth().aspectRatio(.74f).shadow(8.dp, RoundedCornerShape(6.dp))) }
                    Text(d.shownTitle, Modifier.padding(top = 8.dp), fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** قسم المفتاح في الإعدادات. */
@Composable fun FillSettings() {
    val c = androidx.compose.ui.platform.LocalContext.current; LaunchedEffect(Unit) { FillPrefs.init(c) }
    var k by remember { mutableStateOf(FillPrefs.key) }; var show by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Deep).padding(18.dp)) {
        Text("مفتاح Gemini لتعبئة النماذج", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("مجاني من aistudio.google.com ← Get API key", color = Mist, fontSize = 14.sp, lineHeight = 20.sp)
        Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(Raised).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (k.isEmpty()) Text("الصق المفتاح هنا", color = Mist)
                BasicTextField(k, { k = it.trim(); FillPrefs.key = k }, Modifier.fillMaxWidth().semantics { contentDescription = "مفتاح Gemini" }, singleLine = true,
                    visualTransformation = if (show) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    textStyle = TextStyle(color = Paper, fontSize = 15.sp), cursorBrush = SolidColor(Beam))
            }
            Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (show) "إخفاء" else "إظهار", Modifier.size(22.dp).press { show = !show }, tint = Mist)
        }
        val checks = remember { mutableStateListOf<FillAi.Check>() }; var testing by remember { mutableStateOf(false) }
        val clip = androidx.compose.ui.platform.LocalClipboardManager.current
        WideButton(if (testing) "نفحصوا خطوة بخطوة…" else "اختبار المفتاح", Icons.Rounded.NetworkCheck, Modifier.padding(top = 10.dp).fillMaxWidth(), primary = false, enabled = k.isNotBlank(), busy = testing) {
            testing = true; checks.clear()
            Engine.scope.launch {
                try { FillAi.diagnose(FillPrefs.key) { c -> Engine.scope.launch { checks.add(c) } } }
                catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { checks.add(FillAi.Check("الفحص", e.message ?: "فشل", false)) }
                finally { testing = false }
            }
        }
        if (checks.isNotEmpty()) Column(Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(14.dp)).background(Night.copy(alpha = .45f)).verticalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(8.dp)) {
            checks.forEach { c ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(when (c.ok) { true -> Icons.Rounded.CheckCircle; false -> Icons.Rounded.ErrorOutline; null -> Icons.Rounded.RemoveCircleOutline }, null, Modifier.padding(top = 2.dp).size(18.dp), tint = when (c.ok) { true -> Beam; false -> Alarm; null -> Mist })
                    Spacer(Modifier.width(8.dp))
                    Column { Text(c.step, fontWeight = FontWeight.Bold, fontSize = 14.sp); Text(c.result, color = when (c.ok) { true -> Mist; false -> Alarm; null -> Mist }, fontSize = 13.sp, lineHeight = 18.sp) }
                }
            }
            if (!testing) Text("نسخ التقرير", Modifier.press { clip.setText(androidx.compose.ui.text.AnnotatedString(checks.joinToString("\n") { (if (it.ok == true) "✓ " else if (it.ok == false) "✗ " else "• ") + it.step + ": " + it.result })); Nav.say("انسخ التقرير") }.padding(top = 4.dp), color = Beam, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Row(Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 64.dp).press { FillPrefs.paid = !FillPrefs.paid }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("المفتاح عليه فوترة", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(if (FillPrefs.paid) "Google ما تستخدمش المستندات، وما نحذّروش قبل الإرسال" else "مجاني: نحذّروك لو المستند فيه أرقام حسابات أو هويات", color = Mist, fontSize = 13.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.width(12.dp)); Switch(FillPrefs.paid)
        }
    }
}
