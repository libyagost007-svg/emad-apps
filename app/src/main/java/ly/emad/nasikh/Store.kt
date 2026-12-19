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
    COLOR("ملوّن", 0, 2300), GRAY("رمادي", 1, 2300), BW("أبيض وأسود", 2, 3300), RAW("بلا تعديل", 3, 2300)
}

class PageItem(val doc: Doc, val id: String = UUID.randomUUID().toString().take(12)) {
    /** زوايا الورقة بنسب من 0 إلى 1. */
    var quad by mutableStateOf<FloatArray?>(null)
    var rot by mutableIntStateOf(0)
    var w = 0; var h = 0; var bw = false
    var upright = false
    var ver by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var failed by mutableStateOf(false)
    /** فشلت لأن الصورة مظلمة. */
    var dark by mutableStateOf(false)
    var reading by mutableStateOf(false)
    val done get() = !busy && !reading
    @Volatile var token = 0
    val raw get() = File(doc.dir, "$id.raw")
    val src get() = File(doc.dir, "$id.src.jpg")
    val view get() = File(doc.dir, "$id.view.jpg")
    fun out(b: Boolean = bw) = File(doc.dir, if (b) "$id.g4" else "$id.out.jpg")
    fun wipe() { listOf(raw, src, view, out(true), out(false)).forEach { it.delete() } }
}

class Doc(val id: String, val dir: File, val created: Long) {
    var title by mutableStateOf("")
    var autoTitle by mutableStateOf(true)
    var naming by mutableStateOf(false)
    var mode by mutableStateOf(Mode.COLOR)
    val pages = mutableStateListOf<PageItem>()
    val shownTitle get() = title.trim().ifEmpty { "مستند " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date(created)) }
    fun bytes() = pages.sumOf { it.ver; it.out().length() }
}

object Store {
    val docs = mutableStateListOf<Doc>()
    private lateinit var root: File
    private var ready = false

    fun init(c: Context) {
        if (ready) return
        ready = true
        root = File(c.filesDir, "docs").apply { mkdirs() }
        val found = root.listFiles().orEmpty().mapNotNull { d -> runCatching { load(d) }.getOrNull() }
        docs.addAll(found.filter { it.pages.isNotEmpty() }.sortedByDescending { it.created })
    }

    fun create(mode: Mode): Doc {
        val t = System.currentTimeMillis()
        return Doc(t.toString(36), File(root, t.toString(36)).apply { mkdirs() }, t).also { it.mode = mode }
    }

    fun keep(d: Doc) { if (d !in docs) docs.add(0, d) }

    fun delete(d: Doc) { d.pages.forEach { it.token++ }; docs.remove(d); d.dir.deleteRecursively() }

    fun save(d: Doc) {
        if (!d.dir.exists()) return
        val o = JSONObject().put("t", d.created).put("title", d.title).put("auto", d.autoTitle).put("mode", d.mode.name)
        o.put("pages", JSONArray().apply {
            d.pages.forEach { p ->
                put(JSONObject().put("id", p.id).put("rot", p.rot).put("w", p.w).put("h", p.h).put("bw", p.bw).put("up", p.upright)
                    .put("q", p.quad?.let { q -> JSONArray().apply { q.forEach { put(it.toDouble()) } } }))
            }
        })
        val tmp = File(d.dir, "doc.tmp")
        runCatching { tmp.writeText(o.toString()); tmp.renameTo(File(d.dir, "doc.json")) }
    }

    private fun load(dir: File): Doc {
        val o = JSONObject(File(dir, "doc.json").readText())
        val d = Doc(dir.name, dir, o.getLong("t"))
        d.title = o.getString("title"); d.autoTitle = o.getBoolean("auto"); d.mode = Mode.valueOf(o.getString("mode"))
        val a = o.getJSONArray("pages")
        for (i in 0 until a.length()) {
            val j = a.getJSONObject(i); val p = PageItem(d, j.getString("id"))
            p.rot = j.getInt("rot"); p.w = j.getInt("w"); p.h = j.getInt("h"); p.bw = j.getBoolean("bw"); p.upright = j.getBoolean("up")
            j.optJSONArray("q")?.let { q -> p.quad = FloatArray(8) { q.getDouble(it).toFloat() } }
            if (p.src.exists() || p.raw.exists()) d.pages.add(p)
        }
        return d
    }
}
