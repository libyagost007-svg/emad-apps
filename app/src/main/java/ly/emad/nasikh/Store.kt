package ly.emad.nasikh

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class Mode(val label: String, val native: Int, val long: Int) {
    COLOR("ملوّن", 0, 2300), GRAY("رمادي", 1, 2300), BW("أبيض وأسود", 2, 3300), RAW("بلا تعديل", 3, 2300),
    /** كأنه من ماسحة ضوئية: الألوان والصورة والحروف الدقيقة كما هي، بأعلى دقة في الصورة نفسها (بلا تكبير وهمي). */
    SCAN("ممسوح ضوئيًا", 4, 4096);
    companion object { /** ترتيب الأزرار: الماسح أولا. */ val shown = listOf(SCAN, COLOR, GRAY, BW, RAW) }
}

/** خط ممحاة: عرضه نسبة من أطول ضلع، ونقاطه x,y بنسب من 0 إلى 1. */
class Stroke(val width: Float, val pts: FloatArray)

/** تحويل نقطة بين إطار الصفحة الأصلي وإطارها بعد rot تدويرات. */
object Frame {
    fun toBase(x: Float, y: Float, rot: Int): Pair<Float, Float> { var a = x; var b = y; repeat(rot) { val u = b; val v = 1 - a; a = u; b = v }; return a to b }
    fun fromBase(u: Float, v: Float, rot: Int): Pair<Float, Float> { var a = u; var b = v; repeat(rot) { val x = 1 - b; val y = a; a = x; b = y }; return a to b }
}

class PageItem(val doc: Doc, val id: String = UUID.randomUUID().toString().take(12)) {
    /** زوايا الورقة بنسب من 0 إلى 1. */
    var quad by mutableStateOf<FloatArray?>(null)
    var rot by mutableIntStateOf(0)
    var w = 0; var h = 0; var bw = false
    /** أبعاد قناع «الطبقتين» للـPDF (0 = الصفحة JPG عادية). */
    var mw = 0; var mh = 0
    var upright = false
    var ver by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var failed by mutableStateOf(false)
    /** فشلت لأن الصورة مظلمة. */
    var dark by mutableStateOf(false)
    var reading by mutableStateOf(false)
    /** كم قراية شغالة على الصفحة (لو دوّرها وهي تنقرا، القديمة تنلغي والجديدة تكمّل). */
    var readers = 0
    /** عدّاد اللفات من فتح التطبيق، واللفات اللي في الصورة المجهزة: الفرق بينهم ينعرض دوران على طول لين تتجهز الصورة. */
    var turns by mutableIntStateOf(0); var vturns = 0
    /** تدوير الصورة المجهزة على القرص. */
    var vrot = 0
    /** خطوط الممحاة في إطار الصفحة قبل أي تدوير. */
    var strokes = listOf<Stroke>()
    /** نص الصفحة كما قراه التطبيق. */
    var text: String? = null
    /** صفحة بطاقة: وجه وظهر مركّبين على A4. */
    var card = false
    /** صورة كما هي: بلا قص ولا تنظيف، بأبعادها الأصلية. */
    var plain = false
    val done get() = !busy && !reading
    @Volatile var token = 0
    val raw get() = File(doc.dir, "$id.raw")
    val src get() = File(doc.dir, "$id.src.jpg")
    val view get() = File(doc.dir, "$id.view.jpg")
    fun out(b: Boolean = bw) = File(doc.dir, if (b) "$id.g4" else "$id.out.jpg")
    /** «طبقتين» للـPDF: $id.mrc.m.g4 (الكتابة السودة) و$id.mrc.bg.jpg (الباقي). */
    val mrc get() = File(doc.dir, "$id.mrc")
    val mrcMask get() = File(doc.dir, "$id.mrc.m.g4")
    val mrcBg get() = File(doc.dir, "$id.mrc.bg.jpg")
    val hasMrc get() = !bw && mw > 0 && mh > 0 && mrcMask.exists() && mrcBg.exists()
    fun dropMrc() { mw = 0; mh = 0; mrcMask.delete(); mrcBg.delete() }
    fun wipe() { listOf(raw, src, view, out(true), out(false), mrcMask, mrcBg).forEach { it.delete() } }
}

class Doc(val id: String, val dir: File, val created: Long) {
    var title by mutableStateOf("")
    var autoTitle by mutableStateOf(true)
    var naming by mutableStateOf(false)
    /** عناوين مقترحة من نص أول صفحة، يختار منها المستخدم (التطبيق ما يسمّيش من راسه). */
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var mode by mutableStateOf(Mode.COLOR)
    /** وثيقة شخصية (جواز، بطاقة): خيار «ممسوح ضوئيًا» بدقة عالية يخصها هي بس. paper = "passport" لصفحة الجواز (125×88 ملم). */
    var personal by mutableStateOf(false)
    var paper by mutableStateOf("")
    /** الخيارات اللي تبان للمستند: «ممسوح ضوئيًا» للوثائق الشخصية فقط. */
    val modes get() = if (personal) Mode.shown else Mode.shown - Mode.SCAN
    /** «مستنداتي الخاصة»: القسم (الهوية، السيارة…)، والوثيقة المربوطة في «صلاحية وثائق». */
    var category by mutableStateOf("")
    var due by mutableStateOf<String?>(null)
    val pages = mutableStateListOf<PageItem>()
    val shownTitle get() = title.trim().ifEmpty { "مستند " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date(created)) }
    fun bytes() = pages.sumOf { it.ver; it.out().length() }
}

/** إعدادات المستخدم. */
object Prefs {
    private lateinit var sp: android.content.SharedPreferences
    private var _outlook by mutableStateOf(true)
    var outlook: Boolean get() = _outlook; set(v) { _outlook = v; sp.edit().putBoolean("outlook", v).apply() }
    var cardMode by mutableStateOf(false)
    /** الكاميرا على «جواز»: صفحة وحدة، وثيقة شخصية بخيار «ممسوح ضوئيًا». */
    var passMode by mutableStateOf(false)
    private var _images by mutableStateOf(false)
    /** الحفظ والإرسال: صورة لكل صفحة بدل PDF واحد. */
    var images: Boolean get() = _images; set(v) { _images = v; sp.edit().putBoolean("images", v).apply() }
    private var _multi by mutableStateOf(false)
    /** الكاميرا: عدة مستندات ورا بعض (كل واحد بعنوانه) تطلع في PDF واحد. */
    var multi: Boolean get() = _multi; set(v) { _multi = v; sp.edit().putBoolean("multi", v).apply() }
    private var _auto by mutableStateOf(true)
    /** الكاميرا تصوّر وحدها لما تلقى الورقة (تلقائي)، ولا بس بالزر (يدوي). يتفكر آخر وضع. */
    var auto: Boolean get() = _auto; set(v) { _auto = v; sp.edit().putBoolean("auto", v).apply() }
    private var _modeBtn by mutableStateOf(true)
    /** الإعدادات: زر «تلقائي / يدوي» تحت في الكاميرا. */
    var modeBtn: Boolean get() = _modeBtn; set(v) { _modeBtn = v; sp.edit().putBoolean("modeBtn", v).apply() }
    private var _askEach by mutableStateOf(true)
    /** الإعدادات: بعد كل صورة الكاميرا توقف وتسأل «صفحة ثانية» ولا «إنهاء». */
    var askEach: Boolean get() = _askEach; set(v) { _askEach = v; sp.edit().putBoolean("askEach", v).apply() }
    private var _picsAsked = false
    /** سألناه مرة عن الصور القديمة اللي برا المعرض (أو ما فيش). */
    var picsAsked: Boolean get() = _picsAsked; set(v) { _picsAsked = v; sp.edit().putBoolean("picsAsked", v).apply() }
    fun init(c: Context) { sp = c.getSharedPreferences("settings", Context.MODE_PRIVATE); _outlook = sp.getBoolean("outlook", true); _images = sp.getBoolean("images", false); _multi = sp.getBoolean("multi", false)
        // الوضع التلقائي كان محفوظ قبل 2.4 في ملف ثاني: ناخذوه منه أول مرة
        _auto = if (sp.contains("auto")) sp.getBoolean("auto", true) else c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("auto", true)
        _modeBtn = sp.getBoolean("modeBtn", true); _askEach = sp.getBoolean("askEach", true); _picsAsked = sp.getBoolean("picsAsked", false) }
}

object Store {
    val docs = mutableStateListOf<Doc>()
    private lateinit var root: File
    private var ready = false

    fun init(c: Context) {
        if (ready) return
        ready = true
        Prefs.init(c)
        root = File(c.filesDir, "docs").apply { mkdirs() }
        Vault.root = File(c.filesDir, "private").apply { mkdirs() }
        docs.addAll(scan(root)); Vault.docs.addAll(scan(Vault.root))
    }

    fun scan(dir: File): List<Doc> {
        val found = dir.listFiles().orEmpty().filter { it.isDirectory }.mapNotNull { d -> runCatching { load(d) }.getOrNull().also { r ->
            // مجلد كاميرا تسكّرت بلا صفحات: نمسحوه باش ما يتجمّعوش
            if ((r == null || r.pages.isEmpty()) && System.currentTimeMillis() - d.lastModified() > 60_000) d.deleteRecursively() } }
        return found.filter { it.pages.isNotEmpty() }.sortedByDescending { it.created }
    }

    fun create(mode: Mode): Doc {
        val t = System.currentTimeMillis()
        return Doc(t.toString(36), File(root, t.toString(36)).apply { mkdirs() }, t).also { it.mode = mode }
    }

    fun keep(d: Doc) { if (Vault.owns(d)) { if (d !in Vault.docs) { Vault.docs.add(0, d); Vault.changed() } } else if (d !in docs) docs.add(0, d) }

    fun delete(d: Doc) { d.pages.forEach { it.token++ }; docs.remove(d); val v = Vault.docs.remove(d); d.dir.deleteRecursively(); if (v) Vault.changed() }

    fun save(d: Doc) {
        if (!d.dir.exists()) return
        val o = JSONObject().put("t", d.created).put("title", d.title).put("auto", d.autoTitle).put("mode", d.mode.name).put("sugg", JSONArray(d.suggestions)).put("cat", d.category).put("due", d.due ?: "").put("personal", d.personal).put("paper", d.paper)
        o.put("pages", JSONArray().apply {
            d.pages.forEach { p ->
                put(JSONObject().put("id", p.id).put("rot", p.rot).put("vrot", p.vrot).put("w", p.w).put("h", p.h).put("mw", p.mw).put("mh", p.mh).put("bw", p.bw).put("up", p.upright)
                    .put("q", p.quad?.let { q -> JSONArray().apply { q.forEach { put(it.toDouble()) } } }).put("text", p.text).put("card", p.card).put("plain", p.plain)
                    .put("er", JSONArray().apply { p.strokes.forEach { s -> put(JSONObject().put("w", s.width.toDouble()).put("p", JSONArray().apply { s.pts.forEach { put(it.toDouble()) } })) } }))
            }
        })
        val tmp = File(d.dir, "doc.tmp")
        runCatching { tmp.writeText(o.toString()); tmp.renameTo(File(d.dir, "doc.json")) }
        if (Vault.owns(d)) Vault.changed()
    }

    fun load(dir: File): Doc {
        val o = JSONObject(File(dir, "doc.json").readText())
        val d = Doc(dir.name, dir, o.getLong("t"))
        d.title = o.getString("title"); d.autoTitle = o.getBoolean("auto"); d.mode = Mode.valueOf(o.getString("mode")); d.personal = o.optBoolean("personal", false); d.paper = o.optString("paper", "")
        o.optJSONArray("sugg")?.let { a -> d.suggestions = List(a.length()) { a.getString(it) } }
        d.category = o.optString("cat"); d.due = o.optString("due").ifEmpty { null }
        val a = o.getJSONArray("pages")
        for (i in 0 until a.length()) {
            val j = a.getJSONObject(i); val p = PageItem(d, j.getString("id"))
            p.rot = j.getInt("rot"); p.vrot = j.optInt("vrot", p.rot); p.w = j.getInt("w"); p.h = j.getInt("h"); p.mw = j.optInt("mw"); p.mh = j.optInt("mh"); p.bw = j.getBoolean("bw"); p.upright = j.getBoolean("up")
            j.optJSONArray("q")?.let { q -> p.quad = FloatArray(8) { q.getDouble(it).toFloat() } }
            p.text = if (j.isNull("text")) null else j.optString("text"); p.card = j.optBoolean("card"); p.plain = j.optBoolean("plain")
            j.optJSONArray("er")?.let { a2 -> p.strokes = List(a2.length()) { k -> val s = a2.getJSONObject(k); val pa = s.getJSONArray("p"); Stroke(s.getDouble("w").toFloat(), FloatArray(pa.length()) { pa.getDouble(it).toFloat() }) } }
            if (p.src.exists() || p.raw.exists()) d.pages.add(p)
        }
        return d
    }
}
