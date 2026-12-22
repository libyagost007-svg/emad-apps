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
    private var _blue by mutableStateOf(false)
    var key: String get() = _key; set(v) { val t = v.trim(); if (t != _key) models = emptyList(); _key = t; sp?.edit()?.putString("key", _key)?.apply() }
    /** المفتاح عليه فوترة: Google ما تستخدمش البيانات، فما نحذّروش. */
    var paid: Boolean get() = _paid; set(v) { _paid = v; sp?.edit()?.putBoolean("paid", v)?.apply() }
    var blue: Boolean get() = _blue; set(v) { _blue = v; sp?.edit()?.putBoolean("ink_blue", v)?.apply() }
    /** النماذج اللي لقيناها متاحة لمفتاحك (تتمسح لو المفتاح تغيّر). */
    var models: List<String> = emptyList(); set(v) { field = v; sp?.edit()?.putString("models", v.joinToString(","))?.apply() }
    fun init(c: Context) { if (sp != null) return; sp = c.getSharedPreferences("fill", Context.MODE_PRIVATE).also { _key = it.getString("key", "") ?: ""; _paid = it.getBoolean("paid", false); _blue = it.getBoolean("ink_blue", false) /* الافتراضي: كأنه مطبوع (اختيار «أ») */; models = (it.getString("models", "") ?: "").split(',').filter { m -> m.isNotBlank() } } }
}

/** خانة في النموذج. box: يسار، فوق، يمين، تحت، بنسب من 0 إلى 1 داخل صفحتها. */
class Field(val page: Int, val label: String, value: String, val box: RectF, val from: String) {
    var value by mutableStateOf(value)
    var on by mutableStateOf(value.isNotBlank())
    /** مشكلة تمنع الكتابة التلقائية: كتابة مطبوعة داخل الخانة، أو نص أطول منها. */
    var problem by mutableStateOf<String?>(null)
}

/** عنصر ينقل كصورة من المستند الأول للنموذج: رمز QR، باركود، صورة شخصية، جدول، صورة أو رسم، فقرة مطبوعة. المربعات بنسب من 0 إلى 1.
 *  الختم والدمغة والتوقيع ما ينقلوش أبدا: يخلّوا الورقة تبان مختومة أو موقّعة وهي مش كذا. */
class Element(val kind: String, val srcPage: Int, val src: RectF, val page: Int, val box: RectF) {
    var on by mutableStateOf(true)
    val label get() = when (kind) { "qr" -> "رمز QR"; "barcode" -> "باركود"; "photo" -> "الصورة الشخصية"; "table" -> "جدول"; "image" -> "صورة"; "text" -> "فقرة مطبوعة"; else -> "عنصر" }
    /** الرموز تتكبّر بلا تنعيم وتنقص لحدود الحبر، والصور تقعد كاملة. */
    val sharp get() = kind == "qr" || kind == "barcode"
    val whole get() = kind == "photo" || kind == "image"

    companion object { val KINDS = listOf("qr", "barcode", "photo", "table", "image", "text") }
}

/** صفحات مستند: صور جاهزة للإرسال والرسم، ونصها إن كان معروف. */
class Pages(val name: String, val pics: List<Bitmap>, val text: String?)

object FillAi {
    /** للاختبار: يرجّع رد Gemini بدل الإنترنت. */
    @Volatile var fake: ((Int, Int) -> String)? = null
    /** للاختبار: بدل الشبكة، يستقبل النموذج والطلب ويرجّع (الكود، الرد). */
    @Volatile var transport: ((String, String) -> Pair<Int, String>)? = null
    /** لو ما قدرناش نقراو قائمة النماذج: الأسماء الثابتة اللي Google تحوّلها لآخر نسخة.
     *  (gemini-2.5-flash ما عادش يشتغل للمفاتيح الجديدة، وكان هو الأول فيطلع 404 ونمشوا للي بعده.) */
    val fallback = listOf("gemini-flash-latest", "gemini-flash-lite-latest", "gemini-2.5-flash")
    /** النماذج اللي نستعملوها توا، بالترتيب: من قائمة مفتاحك لو قريناها، وإلا الاحتياط. */
    val models: List<String> get() = FillPrefs.models.ifEmpty { fallback }

    /** رقم نسخة النموذج من اسمه (gemini-3.8-flash → 3.8)، أو null للأسماء العامة. */
    fun version(m: String): Double? = Regex("^gemini-(\\d+(?:\\.\\d+)?)-").find(m)?.groupValues?.get(1)?.toDoubleOrNull()

    /** من رد قائمة النماذج: أحدث Flash ثابت، واللي قبله، وأحدث Flash-Lite، وبعدين الأسماء العامة احتياط. */
    fun pick(listJson: String): List<String> {
        val a = runCatching { JSONObject(listJson).optJSONArray("models") }.getOrNull() ?: return emptyList()
        val names = ArrayList<String>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue; val n = o.optString("name").removePrefix("models/")
            val meth = o.optJSONArray("supportedGenerationMethods"); var gen = meth == null
            if (meth != null) for (j in 0 until meth.length()) if (meth.optString(j) == "generateContent") gen = true
            if (gen) names.add(n)
        }
        val flash = names.filter { Regex("^gemini-\\d+(\\.\\d+)?-flash$").matches(it) }.sortedByDescending { version(it) }
        val lite = names.filter { Regex("^gemini-\\d+(\\.\\d+)?-flash-lite$").matches(it) }.sortedByDescending { version(it) }
        val out = LinkedHashSet<String>(); out.addAll(flash.take(2)); out.addAll(lite.take(1))
        if ("gemini-flash-latest" in names) out.add("gemini-flash-latest"); if ("gemini-flash-lite-latest" in names) out.add("gemini-flash-lite-latest")
        return out.toList().take(5)
    }

    /** إعدادات التفكير بالترتيب: الأقل تفكير أول (أسرع)، ولو النموذج رفضها نجربوا اللي بعدها. */
    fun thinkings(m: String): List<JSONObject?> {
        val v = version(m)
        val budget0 = JSONObject().put("thinkingBudget", 0)
        val minimal = JSONObject().put("thinkingLevel", "minimal"); val low = JSONObject().put("thinkingLevel", "low")
        return when { v != null && v < 3 -> listOf(budget0, null); else -> listOf(minimal, low, null) }
    }

    /** المرحلة الحالية، تعرضها الشاشة مع العدّاد. */
    var stage by mutableStateOf("")
    var sent by mutableFloatStateOf(0f)
    var mb by mutableFloatStateOf(0f)
    var since by mutableLongStateOf(0L)
    @Volatile private var live: HttpURLConnection? = null
    @Volatile private var cancelled = false
    /** يقطع الطلب الجاري فورا. */
    fun cancel() { cancelled = true; runCatching { live?.disconnect() } }
    private fun at(s: String) { stage = s; since = System.currentTimeMillis() }

    private val prompt = """
You fill in a scanned PAPER FORM using information from a SOURCE document. Both are mostly in Arabic (Libya), sometimes English.
Images marked SOURCE hold the information. Images marked FORM are the blank scanned form.
Find EVERY empty place on the FORM where a person is expected to write: dotted lines (.....), underscores (____), empty boxes, empty table cells, blanks after a printed label such as "الاسم:".
For each one return:
- page: 1-based FORM page number.
- label: the printed label that names this blank, exactly as printed on the form.
- value: the matching information copied EXACTLY from the SOURCE (same spelling, same digits, same language). Dates and numbers exactly as in the source. If the source does not contain it, use "". Never guess or invent. Leave signature, stamp, and "for office use" blanks as "".
- box: [ymin, xmin, ymax, xmax] on that FORM page, integers 0-1000, covering only the EMPTY writing area (not the printed label). For a dotted or underlined blank the box should reach from the line up to about one text line above it.
- from: the few words in the SOURCE where you found the value ("" if none).
Also return title: a short Arabic name for the form (for example "طلب فتح حساب").
Also return elements: visual items on the SOURCE that should be COPIED as images into an empty place on the FORM: QR codes (kind "qr"), barcodes ("barcode"), a personal photo of the person ("photo"), a table ("table"), a picture, map or drawing ("image"), a printed text block such as an address block or a list ("text").
NEVER return stamps, seals, revenue stamps (دمغة), signatures, initials, logos or emblems of any organization, even if the FORM has a place for them.
Include one ONLY when the FORM has a clear empty place meant for that item (for example an empty box labeled QR / رمز التحقق / باركود / صورة شخصية, an empty table area, or an empty frame for an attachment).
Also return font: the style of the PRINTED Arabic text on the FORM: "naskh" (like Times New Roman, Simplified Arabic, Traditional Arabic), "sans" (like Arial, Tahoma, Segoe UI), or "geometric" (modern like Cairo, Dubai, Tajawal).
For each: kind; src_page (1-based SOURCE page); src_box [ymin, xmin, ymax, xmax] 0-1000 tightly around the item on the SOURCE page; page (1-based FORM page); box [ymin, xmin, ymax, xmax] 0-1000 of the empty place on the FORM. If nothing fits, return an empty list.
""".trimIndent()

    private val schema = JSONObject("""
{"type":"OBJECT","properties":{"title":{"type":"STRING"},"fields":{"type":"ARRAY","items":{"type":"OBJECT","properties":{
"page":{"type":"INTEGER"},"label":{"type":"STRING"},"value":{"type":"STRING"},"box":{"type":"ARRAY","items":{"type":"INTEGER"}},"from":{"type":"STRING"}},
"required":["page","label","value","box"]}},
"elements":{"type":"ARRAY","items":{"type":"OBJECT","properties":{"kind":{"type":"STRING"},"src_page":{"type":"INTEGER"},"src_box":{"type":"ARRAY","items":{"type":"INTEGER"}},"page":{"type":"INTEGER"},"box":{"type":"ARRAY","items":{"type":"INTEGER"}}},
"required":["kind","src_page","src_box","page","box"]}},"font":{"type":"STRING"}},"required":["title","fields"]}
""")

    private fun jpeg(b: Bitmap): String {
        val k = minOf(1f, 1600f / maxOf(b.width, b.height))
        val s = if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).roundToInt(), (b.height * k).roundToInt(), true) else b
        val o = ByteArrayOutputStream(); s.compress(Bitmap.CompressFormat.JPEG, 85, o); if (s !== b) s.recycle()
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
    }

    private fun body(parts: JSONArray, json: Boolean, think: JSONObject?): String {
        val g = JSONObject().put("temperature", 0)
        if (json) g.put("responseMimeType", "application/json").put("responseSchema", schema)
        if (think != null) g.put("thinkingConfig", JSONObject(think.toString()))
        return JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts))).put("generationConfig", g).toString()
    }

    /** يجرب النماذج بالترتيب، بأقل تفكير يقبله كل نموذج. يرجّع (النموذج، نص الرد).
     *  nextOnTimeout: لو نموذج ما ردّش في الوقت نجربوا اللي بعده (في اختبار المفتاح). */
    private fun call(key: String, parts: JSONArray, json: Boolean, wait: Int, nextOnTimeout: Boolean = false, log: MutableList<String>? = null, slow: MutableList<String>? = null, max: Int = 9): Pair<String, String> {
        var last: String? = null
        for (m in models.take(max)) {
            val opts = thinkings(m); var k = 0
            while (true) {
                val r = try { post(m, key, body(parts, json, opts.getOrNull(k)), wait) } catch (e: Slow) {
                    last = e.message; slow?.add(m); if (nextOnTimeout) break else error(e.message ?: "")
                }
                // نموذج ما يقبلش إعداد التفكير هذا: نجربوا الإعداد اللي بعده
                if (r.first == 400 && k < opts.size - 1 && Regex("think|budget|level", RegexOption.IGNORE_CASE).containsMatchIn(r.second)) { k++; continue }
                if (r.first == 404) { last = "النموذج $m مش متاح لمفتاحك"; log?.add(last); break }
                if (r.first != 200) error(why(r.first, r.second) + " (كود ${r.first}، $m)")
                val o = JSONObject(r.second); val c = o.optJSONArray("candidates")?.optJSONObject(0) ?: error("Gemini ما رجّعش رد ($m)")
                val text = StringBuilder(); c.optJSONObject("content")?.optJSONArray("parts")?.let { a -> for (i in 0 until a.length()) { val p = a.getJSONObject(i); if (!p.optBoolean("thought")) text.append(p.optString("text")) } }
                if (text.isBlank()) error(if (c.optString("finishReason") == "SAFETY") "Gemini رفض المستند" else "Gemini رجّع رد فاضي ($m)")
                return m to text.toString()
            }
        }
        error(last ?: "ما قدرناش نوصلوا لـ Gemini")
    }

    /** النموذج ما ردّش في الوقت (الاتصال والرفع تموا). */
    class Slow(msg: String) : IllegalStateException(msg)

    /** يقرا النماذج المتاحة لمفتاحك من Google ويحفظ أحسنها. سريع: ما فيه حتى توليد.
     *  يفرّق بين: ما فيش إنترنت، مفتاح غلط، منطقة مش مدعومة. */
    fun refresh(key: String): List<String> {
        val r = get("models?pageSize=1000", key)
        if (r.first != 200) error(why(r.first, r.second) + " (كود ${r.first})")
        val ms = pick(r.second); if (ms.isNotEmpty()) FillPrefs.models = ms
        return ms
    }

    /** اختبار المفتاح على مرحلتين: قائمة النماذج (توصّل، مفتاح، منطقة)، وبعدين رد قصير.
     *  يرجّع النتيجة والوقت، ولو فشل يقول وين بالضبط. */
    suspend fun ping(key: String): String = withContext(Dispatchers.IO) {
        check(key.isNotBlank()) { "حط المفتاح أول" }
        val t0 = System.currentTimeMillis()
        at("نقراو النماذج المتاحة لمفتاحك")
        val ms = refresh(key)
        val log = ArrayList<String>(); val slow = ArrayList<String>()
        val (m, _) = try { call(key, JSONArray().put(JSONObject().put("text", "Reply with the single word OK")), false, 15, nextOnTimeout = true, log = log, slow = slow, max = 3) } catch (e: Slow) { throw e } catch (e: IllegalStateException) {
            val why = when {
                slow.isNotEmpty() && log.isEmpty() -> "خوادم Gemini ما ردّتش خلال 15 ثانية على: " + slow.joinToString("، ") + ". عاود بعد شوية"
                log.isNotEmpty() || slow.isNotEmpty() -> (log + slow.map { "$it ما ردّش" }).joinToString("، ")
                else -> e.message
            }
            error("الإنترنت والمفتاح تمام، لكن $why")
        }
        FillPrefs.models = listOf(m) + models.filter { it != m } // اللي ردّ يولّي الأول في التعبئة
        "المفتاح شغال، ردّ خلال " + String.format(java.util.Locale.US, "%.1f", (System.currentTimeMillis() - t0) / 1000f) + " ثانية ($m)"
    }

    /** يرسل المستندين ويرجّع اسم النموذج وخاناته. */
    suspend fun ask(key: String, src: Pages, form: Pages): Pair<String, List<Field>> = withContext(Dispatchers.IO) {
        elements = emptyList()
        fake?.let { at("ننتظروا رد Gemini"); val r = it(src.pics.size, form.pics.size); elements = elements(r, src.pics.size, form.pics.size); font = fontOf(r); return@withContext parse(r, form.pics.size) }
        check(key.isNotBlank()) { "حط مفتاح Gemini في الإعدادات أول" }
        if (FillPrefs.models.isEmpty()) runCatching { at("نقراو النماذج المتاحة لمفتاحك"); refresh(key) }
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        src.pics.forEachIndexed { i, b -> parts.put(JSONObject().put("text", "SOURCE page ${i + 1}")); parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", jpeg(b)))) }
        form.pics.forEachIndexed { i, b -> parts.put(JSONObject().put("text", "FORM page ${i + 1}")); parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", jpeg(b)))) }
        val r = call(key, parts, true, 90).second; elements = elements(r, src.pics.size, form.pics.size); font = fontOf(r)
        return@withContext parse(r, form.pics.size)
    }

    /** العناصر اللي لقاها Gemini في آخر طلب (QR وغيره). */
    @Volatile var elements: List<Element> = emptyList()
    /** شكل خط النموذج المطبوع: naskh أو sans أو geometric. */
    @Volatile var font: String = "sans"
    fun fontOf(json: String) = runCatching { JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()).optString("font").lowercase().trim() }.getOrDefault("").let { if (it in listOf("naskh", "sans", "geometric")) it else "sans" }

    private fun box(b: JSONArray?): RectF? {
        if (b == null || b.length() != 4) return null
        val y0 = b.optDouble(0) / 1000; val x0 = b.optDouble(1) / 1000; val y1 = b.optDouble(2) / 1000; val x1 = b.optDouble(3) / 1000
        val r = RectF(minOf(x0, x1).toFloat().coerceIn(0f, 1f), minOf(y0, y1).toFloat().coerceIn(0f, 1f), maxOf(x0, x1).toFloat().coerceIn(0f, 1f), maxOf(y0, y1).toFloat().coerceIn(0f, 1f))
        return if (r.width() < .02f || r.height() < .01f) null else r
    }

    fun elements(json: String, srcPages: Int, formPages: Int): List<Element> {
        val o = runCatching { JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()) }.getOrNull() ?: return emptyList()
        val a = o.optJSONArray("elements") ?: return emptyList(); val out = ArrayList<Element>()
        for (i in 0 until a.length()) {
            val e = a.optJSONObject(i) ?: continue; val s = box(e.optJSONArray("src_box")) ?: continue; val f = box(e.optJSONArray("box")) ?: continue
            val k = e.optString("kind").lowercase().trim(); if (k !in Element.KINDS) continue // ختم أو دمغة أو توقيع أو شعار: ما ينقلش
            out.add(Element(k, (e.optInt("src_page", 1) - 1).coerceIn(0, maxOf(0, srcPages - 1)), s, (e.optInt("page", 1) - 1).coerceIn(0, maxOf(0, formPages - 1)), f))
        }
        return out.take(6)
    }

    private fun post(model: String, key: String, json: String, wait: Int): Pair<Int, String> = request(model, "models/$model:generateContent", key, json, wait)

    private fun get(path: String, key: String): Pair<Int, String> = request("LIST", path, key, null, 15)

    /** طلب واحد لـ Gemini. الأخطاء بالعربي وتقول وين وقف: البحث عن الخادم، الاتصال، الأمان، الرفع، أو الرد. */
    private fun request(model: String, path: String, key: String, json: String?, wait: Int): Pair<Int, String> {
        cancelled = false; sent = 0f; if (json != null) at("نتصلوا بـ Gemini")
        transport?.let { return it(model, json ?: "") }
        val body = json?.toByteArray(); mb = (body?.size ?: 0) / 1048576f
        val host = "generativelanguage.googleapis.com"
        try { java.net.InetAddress.getByName(host) } catch (e: java.net.UnknownHostException) { error("ما فيش إنترنت، أو الشبكة ما لقتش خوادم Google") }
        val c = try { (URL("https://$host/v1beta/$path").openConnection() as HttpURLConnection) } catch (e: Exception) { error("ما فيش إنترنت") }
        live = c; var phase = "connect"
        try {
            c.connectTimeout = 15000; c.readTimeout = wait * 1000; c.setRequestProperty("x-goog-api-key", key)
            if (body != null) {
                c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.connect(); phase = "upload"
                c.outputStream.use { o -> at("نرفعوا"); var i = 0; while (i < body.size) { val n = minOf(16384, body.size - i); o.write(body, i, n); i += n; sent = i.toFloat() / body.size } }
                at("ننتظروا رد Gemini")
            } else { c.requestMethod = "GET"; c.connect() }
            phase = "wait"
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            return code to text
        } catch (e: java.net.UnknownHostException) { error("ما فيش إنترنت، أو الشبكة ما لقتش خوادم Google")
        } catch (e: java.net.SocketTimeoutException) {
            when (phase) {
                "connect" -> error("ما قدرناش نتصلوا بخوادم Google خلال 15 ثانية، الشبكة ضعيفة أو تحجبها")
                "upload" -> error("الرفع وقف عند ${(sent * 100).toInt()}%، الإنترنت ضعيف")
                else -> if (json == null) error("Google ما ردّتش على قائمة النماذج خلال $wait ثانية، الشبكة ضعيفة") else throw Slow("Gemini ما ردّش خلال $wait ثانية ($model)")
            }
        } catch (e: javax.net.ssl.SSLException) {
            error("الاتصال الآمن بـ Google انقطع، ممكن الشبكة أو برنامج VPN يحجبها")
        } catch (e: java.io.IOException) {
            if (cancelled) throw java.util.concurrent.CancellationException("انلغى")
            error(if (phase == "connect") "ما قدرناش نتصلوا بخوادم Google (${e.javaClass.simpleName})" else "انقطع الاتصال أثناء «${stage}» ($model)")
        } finally { live = null; c.disconnect() }
    }

    /** رسالة مفهومة لكل خطأ من Gemini. */
    fun why(code: Int, body: String): String {
        val e = runCatching { JSONObject(body).getJSONObject("error") }.getOrNull(); val msg = e?.optString("message").orEmpty(); val st = e?.optString("status").orEmpty()
        return when {
            msg.contains("API key", true) || body.contains("API_KEY_INVALID") || st == "UNAUTHENTICATED" || code == 401 -> "مفتاح Gemini غلط، راجعه في الإعدادات"
            msg.contains("location", true) || msg.contains("region", true) || st == "FAILED_PRECONDITION" -> "Google ما تسمحش باستعمال Gemini من موقعك الحالي"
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

    private val faces = HashMap<String, Typeface>()
    /** خط قريب من خط النموذج المطبوع. */
    fun face(c: Context, kind: String): Typeface = faces.getOrPut(kind) {
        val id = when (kind) { "naskh" -> R.font.amiri_regular; "geometric" -> R.font.tajawal_medium; else -> R.font.noto_sans_arabic }
        runCatching { c.resources.getFont(id) }.getOrNull() ?: font(c)
    }

    private fun lum(c: Int) = ((c shr 16 and 255) * 30 + (c shr 8 and 255) * 59 + (c and 255) * 11) / 100

    /** صف الخط المنقّط أو المسطّر اللي ينكتب فوقه، بالبكسل، أو -1. */
    fun lineY(b: Bitmap, r: RectF): Float {
        val x0 = r.left.toInt().coerceIn(0, b.width - 1); val x1 = r.right.toInt().coerceIn(x0 + 1, b.width); val w = x1 - x0
        val y0 = (r.top + r.height() * .3f).toInt().coerceIn(0, b.height - 1); val y1 = (r.bottom + r.height() * .6f).toInt().coerceIn(y0 + 1, b.height)
        val row = IntArray(w); var best = -1; var bn = 0
        for (y in y0 until y1) { b.getPixels(row, 0, w, x0, y, w, 1); var n = 0; for (v in row) if (lum(v) < 130) n++; if (n > bn) { bn = n; best = y } }
        return if (bn > w * .12f) best.toFloat() else -1f
    }

    /** ارتفاع كتابة عنوان الخانة المطبوع جنبها (يمين أو يسار)، بالبكسل، أو 0. */
    fun labelInk(b: Bitmap, r: RectF, skipY: Float): Float {
        fun side(xa: Float, xb: Float): Float {
            val x0 = xa.toInt().coerceIn(0, b.width - 1); val x1 = xb.toInt().coerceIn(x0 + 1, b.width); val w = x1 - x0; if (w < 8) return 0f
            val y0 = (r.top - r.height() * .6f).toInt().coerceIn(0, b.height - 1); val y1 = (r.bottom + r.height() * .3f).toInt().coerceIn(y0 + 1, b.height)
            // صف فيه خط طويل (المنقّط أو المسطّر لو امتدّ تحت العنوان) ما يتحسبش كتابة، لكنه ما يقطعش الكتابة اللي فوقه وتحته
            val row = IntArray(w); val st = IntArray(y1 - y0) { k -> b.getPixels(row, 0, w, x0, y0 + k, w, 1); var n = 0; for (v in row) if (lum(v) < 120) n++; when { n > w * 6 / 10 -> 2; n >= 2 -> 1; else -> 0 } }
            val ink = BooleanArray(st.size) { k -> st[k] == 1 || (st[k] == 2 && k > 0 && k < st.size - 1 && st[k - 1] == 1 && st[k + 1] == 1) }
            return longestRun(ink).toFloat()
        }
        val span = r.height() * 7
        return maxOf(side(r.right + 3, r.right + span), side(r.left - span, r.left - 3))
    }

    /** حجم الخط اللي يخلّي الكتابة بنفس ارتفاع عنوان الخانة المطبوع.
     *  العنوان يتقاس في الصفحة بأطول كتلة صفوف (الهمزة والنقط المنفصلة بفراغ ممكن تطيح منها)،
     *  فنرسم نفس العنوان بخطنا ونقيسه بنفس القاعدة وبحجم قريب من حجمه في الصفحة، باش المقارنة عادلة. */
    fun matchSize(p: TextPaint, label: String, inkH: Float, pageH: Int): Float? {
        if (inkH < pageH * .006f || label.isBlank()) return null
        var s = 100f; var best = s; var err = Float.MAX_VALUE
        repeat(4) { val h = probeInk(p, label, s); if (h <= 0) return null; val e = kotlin.math.abs(h - inkH); if (e < err) { err = e; best = s }; s = (s * inkH / h).coerceIn(pageH * .009f, pageH * .03f) }
        return best.coerceIn(pageH * .009f, pageH * .03f)
    }

    /** أطول كتلة صفوف فيها حبر. الفراغ المسموح يكبر مع الكتلة (خُمسها، وأقله صفين)
     *  باش الهمزة والنقط تنحسب مع الكلمة في أي حجم. */
    fun longestRun(ink: BooleanArray): Int {
        var best = 0; var i = 0
        while (i < ink.size) { if (!ink[i]) { i++; continue }; var j = i; var gap = 0; while (j + 1 < ink.size && gap <= maxOf(2, (j - i) / 5)) { j++; if (ink[j]) gap = 0 else gap++ }; val len = j - gap - i + 1; if (len > best) best = len; i = j + 1 }
        return best
    }

    /** ارتفاع حبر النص مرسوم بحجم معيّن، مقاس بنفس قاعدة الصفحة. */
    fun probeInk(p: TextPaint, label: String, size: Float): Float {
        val q = TextPaint(p); q.textSize = size; q.maskFilter = null; q.color = android.graphics.Color.BLACK; q.isAntiAlias = true
        val w = (q.measureText(label) + 40).toInt().coerceIn(40, 4000); val hh = (size * 3.2f).toInt().coerceAtLeast(40)
        val bm = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888); val cv = Canvas(bm); cv.drawColor(android.graphics.Color.WHITE)
        cv.drawText(label, 20f, size * 2.2f, q)
        val row = IntArray(w); val ink = BooleanArray(hh) { y -> bm.getPixels(row, 0, w, 0, y, w, 1); var n = 0; for (v in row) if (lum(v) < 120) n++; n >= 2 }
        lastProbe?.recycle(); lastProbe = bm; return longestRun(ink).toFloat()
    }

    /** خانة مقسومة مربعات لكل حرف (الرقم الوطني مثلا): حدود المربعات من اليسار لليمين، أو null. */
    fun combCells(b: Bitmap, r: RectF): List<ClosedFloatingPointRange<Float>>? {
        val x0 = r.left.toInt().coerceIn(0, b.width - 1); val x1 = r.right.toInt().coerceIn(x0 + 1, b.width); val y0 = r.top.toInt().coerceIn(0, b.height - 1); val y1 = r.bottom.toInt().coerceIn(y0 + 1, b.height)
        val w = x1 - x0; val h = y1 - y0; if (w < 40 || h < 8) return null
        val col = IntArray(h); val dark = BooleanArray(w) { x -> b.getPixels(col, 0, 1, x0 + x, y0, 1, h); var n = 0; for (v in col) if (lum(v) < 130) n++; n > h * .6f }
        val lines = ArrayList<Float>(); var i = 0; while (i < w) { if (!dark[i]) { i++; continue }; var j = i; while (j + 1 < w && dark[j + 1]) j++; lines.add(x0 + (i + j) / 2f); i = j + 1 }
        if (lines.size < 5) return null
        val gaps = lines.zipWithNext { a, c -> c - a }; val mean = gaps.average().toFloat(); if (mean < 8) return null
        if (gaps.any { kotlin.math.abs(it - mean) > mean * .25f }) return null
        return lines.zipWithNext { a, c -> a..c }
    }

    /** نسخة من العنصر داخل حدوده بس، بهامش أبيض صغير (منطقة هادية لرمز QR). */
    fun cut(src: Bitmap, e: Element): Bitmap {
        val pad = .03f; val x0 = ((e.src.left - pad * e.src.width()) * src.width).toInt().coerceIn(0, src.width - 2); val y0 = ((e.src.top - pad * e.src.height()) * src.height).toInt().coerceIn(0, src.height - 2)
        val x1 = ((e.src.right + pad * e.src.width()) * src.width).toInt().coerceIn(x0 + 2, src.width); val y1 = ((e.src.bottom + pad * e.src.height()) * src.height).toInt().coerceIn(y0 + 2, src.height)
        val w = x1 - x0; val h = y1 - y0; val px = IntArray(w * h); src.getPixels(px, 0, w, x0, y0, w, h)
        var l = w; var t = h; var rr = -1; var bb = -1
        for (y in 0 until h) for (x in 0 until w) if (lum(px[y * w + x]) < 110) { if (x < l) l = x; if (x > rr) rr = x; if (y < t) t = y; if (y > bb) bb = y }
        if (rr < l || bb < t || e.whole) { l = 0; t = 0; rr = w - 1; bb = h - 1 }
        val q = if (e.whole) 0 else ((maxOf(rr - l, bb - t)) * (if (e.sharp) .06f else .02f)).toInt()
        val out = Bitmap.createBitmap(rr - l + 1 + 2 * q, bb - t + 1 + 2 * q, Bitmap.Config.ARGB_8888); out.eraseColor(android.graphics.Color.WHITE)
        Canvas(out).drawBitmap(Bitmap.createBitmap(src, x0 + l, y0 + t, rr - l + 1, bb - t + 1), q.toFloat(), q.toFloat(), null); return out
    }

    /** للاختبار: قياسات آخر خانة انكتبت. */
    @Volatile var debug = ""
    @Volatile var lastProbe: Bitmap? = null

    /** يكتب الخانات المفعّلة ويحط العناصر المنقولة على نسخة من الصفحة. الحبر يتضرب في الورقة كأنه مطبوع، والصفحة تتنقّى بعدها كأنها ممسوحة. */
    fun write(c: Context, page: Bitmap, fields: List<Field>, blue: Boolean, kind: String = "sans", elements: List<Element> = emptyList(), src: List<Bitmap> = emptyList()): Bitmap {
        val out = page.copy(Bitmap.Config.ARGB_8888, true); val ink = Bitmap.createBitmap(out.width, out.height, Bitmap.Config.ARGB_8888); val cv = Canvas(ink)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face(c, kind); color = if (blue) BLUE else 0xFF1A1A1A.toInt(); maskFilter = android.graphics.BlurMaskFilter(maxOf(.4f, out.height / 2900f), android.graphics.BlurMaskFilter.Blur.NORMAL) }
        for (f in fields) {
            val t = f.value.trim(); if (!f.on || t.isEmpty()) continue
            val r = area(f, out.width, out.height)
            // مربعات حرف حرف: كل رقم في مربعه
            val comb = if (t.none { it.isWhitespace() }) combCells(page, r) else null
            if (comb != null && t.length <= comb.size) {
                val cw = comb[0].endInclusive - comb[0].start; p.textSize = minOf(r.height() * .62f, cw * 1.05f)
                val start = comb.size - t.length // الأرقام تتعبّى من اليمين لو المربعات أكثر من الأرقام
                val digitsLtr = t.all { it.isDigit() || it in "/-." || it in 'A'..'Z' || it in 'a'..'z' }
                t.forEachIndexed { k, ch -> val cell = comb[if (digitsLtr) start + k else comb.size - 1 - k]; val cs = ch.toString(); val tw = p.measureText(cs); cv.drawText(cs, (cell.start + cell.endInclusive) / 2 - tw / 2, r.centerY() + p.textSize * .35f, p) }
                continue
            }
            val line = lineY(page, r)
            val fitted = fit(c, t, r, out.height) ?: continue
            p.textSize = 100f; val k = (r.width() * .96f) / maxOf(1f, p.measureText(t)) * 100f   // أكبر حجم يخش في العرض
            val inkH = labelInk(page, r, line); val want = matchSize(p, f.label, inkH, out.height) ?: fitted
            val s = minOf(want, k, r.height().coerceAtLeast(out.height * .012f) * 1.15f).coerceAtLeast(out.height * .008f); p.textSize = s
            val w = r.width().roundToInt().coerceAtLeast(1)
            val l = StaticLayout.Builder.obtain(t, 0, t.length, p, w).setAlignment(Layout.Alignment.ALIGN_NORMAL).setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL).setIncludePad(false).setMaxLines(1).build()
            // فوق الخط المنقّط بشوية، وفي خانة جدول عالية: في نصها
            val base = if (r.height() > s * 2.2f || line < 0) r.centerY() + s * .35f else line - maxOf(3f, s * (if (kind == "naskh") .32f else .18f)) // النسخ نقطه ونهاياته تنزل أكثر تحت السطر
            cv.save(); cv.translate(r.left, base - l.getLineBaseline(0)); l.draw(cv); cv.restore()
            debug = "kind=$kind inkH=$inkH h100=${probeInk(p, f.label, 100f)} label=${f.label} want=$want fitted=$fitted k=$k s=$s line=$line base=$base lb=${l.getLineBaseline(0)} w=${l.getLineWidth(0)} r=$r"
        }
        val pp = Paint(Paint.FILTER_BITMAP_FLAG)
        for (e in elements) {
            if (!e.on) continue; val sb = src.getOrNull(e.srcPage) ?: continue; val piece = cut(sb, e)
            val bx = RectF(e.box.left * out.width, e.box.top * out.height, e.box.right * out.width, e.box.bottom * out.height); val m = minOf(bx.width(), bx.height()) * .06f; bx.inset(m, m)
            val sc = minOf(bx.width() / piece.width, bx.height() / piece.height); val dw = piece.width * sc; val dh = piece.height * sc
            val d = RectF(bx.centerX() - dw / 2, bx.centerY() - dh / 2, bx.centerX() + dw / 2, bx.centerY() + dh / 2)
            pp.isFilterBitmap = !e.sharp || sc < 1f // الرموز تتكبّر بلا تنعيم باش تقعد حادة
            Canvas(ink).drawBitmap(piece, null, d, pp); piece.recycle()
        }
        val blend = Paint(); if (android.os.Build.VERSION.SDK_INT >= 29) blend.blendMode = android.graphics.BlendMode.MULTIPLY // الحبر يتضرب في لون الورقة
        Canvas(out).drawBitmap(ink, 0f, 0f, blend); ink.recycle(); return out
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
        // صورة نموذج متصوّرة بالكاميرا العادية: نسوّوها كأنها ممسوحة قبل ما نكتبوا فيها
        try { Pages(name, listOf(Engine.flatten(f, LONG) ?: checkNotNull(decode(f, LONG)) { "الصورة ما انفتحتش" }), null) } finally { f.delete() }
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
    val elements = mutableStateListOf<Element>()
    var font = "sans"
    var warn by mutableStateOf(false)
    var job: kotlinx.coroutines.Job? = null
    fun reset() { src = null; form = null; step = Step.PICK; title = ""; fields.clear(); elements.clear(); font = "sans"; warn = false }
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
            val (t, fs) = FillAi.ask(FillPrefs.key, s, f)
            if (fs.isEmpty() && FillAi.elements.isEmpty()) error("ما لقيناش خانات فارغة في النموذج")
            withContext(Dispatchers.Default) { FillInk.check(c, f.pics, fs) }
            FillState.title = t; FillState.fields.clear(); FillState.fields.addAll(fs); FillState.elements.clear(); FillState.elements.addAll(FillAi.elements); FillState.font = FillAi.font; FillState.step = Step.REVIEW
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
        st.startsWith("ننتظروا") -> "ننتظروا رد Gemini" to "$secs ثانية · عادة أقل من 30"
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
    val els = FillState.elements
    val on = fs.count { it.on && it.value.isNotBlank() } + els.count { it.on }; val empty = fs.count { it.value.isBlank() }; val bad = fs.count { it.problem != null }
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
                els.filter { it.page == page }.forEach { e ->
                    val tl = Offset(e.box.left * size.width, e.box.top * size.height); val sz = Size(e.box.width() * size.width, e.box.height() * size.height)
                    val col = if (e.on) Color(0xFF9B7BFF) else Mist; drawRect(col.copy(alpha = .16f), tl, sz); drawRect(col, tl, sz, style = DStroke(1.6.dp.toPx()))
                }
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
        items(els) { e -> ElementRow(e) { page = e.page } }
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
                    val files = form.pics.mapIndexed { i, b -> val o = FillInk.write(c, b, fs.filter { it.page == i }, FillPrefs.blue, FillState.font, FillState.elements.filter { it.page == i }, FillState.src?.pics.orEmpty()); File(c.cacheDir, "filled_$i.jpg").also { f -> f.outputStream().use { o.compress(Bitmap.CompressFormat.JPEG, 92, it) }; o.recycle() } }
                    Store.create(if (FillPrefs.blue) Mode.COLOR else Mode.GRAY).also { it.title = Namer.clean(FillState.title).ifEmpty { form.name } + " - معبّأ"; it.autoTitle = false } to files
                }
                Engine.importAll(d.first, d.second.map { Uri.fromFile(it) }, plain = true); d.second.forEach { it.delete() }
                FillState.reset(); Nav.say("انكتب النموذج، والأصلي ما تغيّرش"); Nav.swap(Scr.Docu(d.first, false))
            }
        }
    }
}

@Composable private fun Pill(t: String, bg: Color, fg: Color) = Text(t, Modifier.clip(CircleShape).background(bg).padding(horizontal = 12.dp, vertical = 5.dp), color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)

/** عنصر منقول من المستند الأول (QR، صورة، جدول): معاينته وزر تشغيله. */
@Composable private fun ElementRow(e: Element, select: () -> Unit) {
    val src = FillState.src; val piece = remember(e) { src?.pics?.getOrNull(e.srcPage)?.let { runCatching { FillInk.cut(it, e) }.getOrNull() } }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (e.on) Raised else Deep).border(1.4.dp, Color(0xFF9B7BFF).copy(alpha = if (e.on) .8f else .3f), RoundedCornerShape(18.dp)).press(onClick = select).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Color.White), Alignment.Center) { piece?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().padding(3.dp)) } }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${e.label} من المستند الأول", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("ينحط في مربعه في النموذج، صفحة ${e.page + 1}", color = Mist, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.press { e.on = !e.on }.semantics { contentDescription = "انقل ${e.label}" }) { Switch(e.on) }
    }
}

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
        var test by remember { mutableStateOf<Pair<String, Boolean>?>(null) }; var testing by remember { mutableStateOf(false) }
        WideButton(if (testing) "نجربوا المفتاح…" else "اختبار المفتاح", Icons.Rounded.NetworkCheck, Modifier.padding(top = 10.dp).fillMaxWidth(), primary = false, enabled = k.isNotBlank(), busy = testing) {
            testing = true; test = null
            Engine.scope.launch { test = try { FillAi.ping(FillPrefs.key) to true } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { (e.message ?: "فشل الاختبار") to false } finally { testing = false } }
        }
        if (testing && FillAi.stage.isNotEmpty()) Text(FillAi.stage + "…", color = Mist, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        test?.let { (t, ok) -> Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null, Modifier.size(18.dp), tint = if (ok) Beam else Alarm); Spacer(Modifier.width(8.dp)); Text(t, color = if (ok) Beam else Alarm, fontSize = 14.sp, lineHeight = 20.sp) } }
        Row(Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 64.dp).press { FillPrefs.paid = !FillPrefs.paid }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("المفتاح عليه فوترة", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(if (FillPrefs.paid) "Google ما تستخدمش المستندات، وما نحذّروش قبل الإرسال" else "مجاني: نحذّروك لو المستند فيه أرقام حسابات أو هويات", color = Mist, fontSize = 13.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.width(12.dp)); Switch(FillPrefs.paid)
        }
    }
}
