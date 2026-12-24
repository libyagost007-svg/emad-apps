package ly.emad.nasikh

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** بيانات الأوتلوك التجريبي: أسماء وإيميلات أمثلة بس، ورسايل أمثلة. */
object FakeData {
    class P(val name: String, val mail: String)
    class Msg(val id: Int, val folder: String, val from: P, val to: List<P>, val cc: List<P>, val subject: String, val body: String, val time: String, var unread: Boolean)

    val dir = listOf(
        P("Amal Example", "amal.example@alwaha.test"), P("Amani Example", "amani.example@alwaha.test"), P("Amer Example", "amer.example@alwaha.test"),
        P("Amina Example", "amina.example@alwaha.test"), P("Amjad Example", "amjad.example@alwaha.test"), P("Amran Example", "amran.example@alwaha.test"),
        P("Amira Example", "amira.example@alwaha.test"), P("Hazem Example", "hazem.example@alwaha.test"), P("Hamam Example", "hamam.example@alwaha.test"),
        P("Hamdi Example", "hamdi.example@alwaha.test"), P("Branches Example", "branches@alwaha.test"), P("Afaf Example", "afaf.example@alwaha.test"))
    fun isMail(s: String) = Regex("^[^@\\s]+@[^@\\s]+\\.[a-z]{2,}$").matches(s)
    fun byMail(m: String) = dir.firstOrNull { it.mail.equals(m, true) } ?: P(m, m)
    fun search(q: String): List<P> { val l = q.lowercase(); return dir.filter { p -> p.name.lowercase().split(' ').any { it.startsWith(l) } || p.mail.startsWith(l) } }

    val msgs = ArrayList<Msg>()
    /** أوتلوك بطيء: الرسايل تبان بعد كم ثانية. */
    @Volatile var slowMs = 0L
    /** أسطر كيف Compose: كل سطر عنصر واحد بوصف واحد مدموج، بلا نصوص تحته. */
    @Volatile var merged = false
    /** نفس شجرة أوتلوك 5.26 على تلفون عماد: أسطر تنضغط بلا ولا نص ولا وصف. */
    @Volatile var blank = false
    /** تجربة: نفس الأسطر العادية بس معلّمة «بيانات حساسة» (أندرويد 14) — هل تختفي نصوصها على مِرسال؟ */
    @Volatile var sensitive = false
    /** نفس أوتلوك 5.2649 على تلفون عماد (فحص 1.3): السطر بلا نص ولا وصف، ونصه كامل في «الحالة» (stateDescription) مفصول بالفاصل هذا. */
    @Volatile var stateSep: String? = null
    /** الرسالة المفتوحة مرسومة بلا نص (لو أوتلوك ما يعطيش نص الرسالة). */
    @Volatile var blankBody = false
    /** أنماط أوتلوك 5.2649 في فيديو عماد (1.4.1): كلمات الحالة («رسالة غير مقروءة»، «يحتوي على مرفق») أجزاء في السطر قبل الموضوع،
     *  المقتطف ممكن يبدا بـ«هناك تفاعل like في هذه المحادثة»، وأول نص الرسالة المفتوحة: المستلم (اسم، إيميل)، اسمه، «1 من تفاعل إعجاب»، «1». */
    @Volatile var o526 = false
    /** الرد في أوتلوك 5.2649: شاشة كتابة بلا خانة «إلى» ولا موضوع (ملخص المستلمين فوق)، وزر الإرسال full_compose_send، و«المزيد» تحت. */
    @Volatile var collapsedReply = false
    fun reset() {
        msgs.clear(); slowMs = 0; merged = false; blank = false; sensitive = false; stateSep = null; blankBody = false; o526 = false; collapsedReply = false
        val me = P("Emad Example", "emad.example@alwaha.test")
        for (k in 0 until 30) {
            val f = dir[k % dir.size]
            msgs.add(Msg(k, "الوارد", f, listOf(me, dir[(k + 3) % dir.size]), listOf(dir[(k + 5) % dir.size]),
                if (k == 0) "تخويل الحركات" else "موضوع تجريبي رقم ${k + 1}",
                if (k == 0) "السادة مدراء الفروع،\nتحية طيبة،\nنأمل تخويل الحركات قبل نهاية الدوام." else if (k % 4 == 1) "نص تجريبي، فيه فاصلة، رقم ${k + 1}." else "نص الرسالة التجريبية رقم ${k + 1}.",
                "${1 + (k % 11)}:${10 + k}", k < 3))
        }
        for (k in 0 until 4) msgs.add(Msg(100 + k, "المرسل", me, listOf(dir[k]), emptyList(), "رد مرسل رقم ${k + 1}", "نص مرسل.", "12:0$k", false))
    }
    init { reset() }
}

/** للاختبار بس: الوارد كيف أوتلوك (عنوان المجلد، درج المجلدات، البحث، القايمة، رسالة جديدة). */
/** شاشات أوتلوك التجريبي المفتوحة (مهمّة لحالها): الاختبار يسكّرهم كلهم قبل ما يبدا. */
object Fakes {
    val open: MutableSet<Activity> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())
    fun closeAll() { open.toList().forEach { runCatching { it.finish() } }; open.clear() }
}

class FakeInbox : Activity() {
    override fun onDestroy() { Fakes.open.remove(this); super.onDestroy() }
    private var folder = "الوارد"
    private var query: String? = null
    private lateinit var list: ListView
    private lateinit var title: TextView
    private lateinit var drawer: LinearLayout
    private lateinit var search: EditText
    private lateinit var up: ImageButton
    private val shown = ArrayList<FakeData.Msg>()
    /** القايمة كيف أوتلوك الحقيقي: عنوان تاريخ («اليوم»، «أمس») فوق كل مجموعة. */
    private val items = ArrayList<Any>()

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(p: Int) = items[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun isEnabled(p: Int) = items[p] is FakeData.Msg
        override fun getView(p: Int, v: View?, parent: ViewGroup?): View {
            val it0 = items[p]
            if (it0 is String) return TextView(this@FakeInbox).apply { text = it0; textSize = 12f; setTextColor(Color.GRAY); setPadding(24, 14, 24, 4) }
            val m = it0 as FakeData.Msg
            FakeData.stateSep?.let { sep -> return object : View(this@FakeInbox) {
                val pt = android.graphics.Paint().apply { textSize = 34f; color = Color.BLACK }
                override fun onDraw(cv: android.graphics.Canvas) { cv.drawText(m.from.name, 24f, 44f, pt); cv.drawText(m.subject, 24f, 90f, pt); cv.drawText(m.time, 24f, 136f, pt) }
            }.apply { minimumHeight = 200; layoutParams = android.widget.AbsListView.LayoutParams(-1, 200)
                stateDescription = if (FakeData.o526) listOfNotNull(m.from.name, if (m.unread) "رسالة غير مقروءة" else null, if (m.id % 3 == 0) "يحتوي على مرفق" else null, m.subject,
                        (if (m.id == 0) "هناك تفاعل like في هذه المحادثة " else "") + m.body.lines().first(), m.time).joinToString(sep)
                    else listOfNotNull(if (m.unread) "غير مقروءة" else null, m.from.name, m.subject, m.body.lines().first(), m.time).joinToString(sep) } }
            if (FakeData.blank) return object : View(this@FakeInbox) {
                val pt = android.graphics.Paint().apply { textSize = 34f; color = Color.BLACK }
                override fun onDraw(cv: android.graphics.Canvas) { cv.drawText(m.from.name, 24f, 44f, pt); cv.drawText(m.subject, 24f, 90f, pt); cv.drawText(m.time, 24f, 136f, pt) }
            }.apply { minimumHeight = 200; layoutParams = android.widget.AbsListView.LayoutParams(-1, 200) }
            if (FakeData.merged) return object : View(this@FakeInbox) {
                val pt = android.graphics.Paint().apply { textSize = 34f; color = Color.BLACK }
                override fun onDraw(cv: android.graphics.Canvas) { cv.drawText(m.from.name, 24f, 44f, pt); cv.drawText(m.subject, 24f, 90f, pt); cv.drawText(m.time, 24f, 136f, pt) }
            }.apply { minimumHeight = 160; layoutParams = android.widget.AbsListView.LayoutParams(-1, 160)
                contentDescription = (if (m.unread) "غير مقروءة، " else "") + m.from.name + "، " + m.subject + "، " + m.body.lines().first() + "، " + m.time }
            val r = LinearLayout(this@FakeInbox).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 18, 24, 18)
                if (FakeData.sensitive && android.os.Build.VERSION.SDK_INT >= 34) setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES) }
            if (m.unread) r.addView(TextView(this@FakeInbox).apply { text = "غير مقروءة"; textSize = 9f; setTextColor(Color.BLUE) })
            r.addView(TextView(this@FakeInbox).apply { text = m.from.name; setTypeface(null, if (m.unread) Typeface.BOLD else Typeface.NORMAL) })
            r.addView(TextView(this@FakeInbox).apply { text = m.time; setTextColor(Color.GRAY) })
            r.addView(TextView(this@FakeInbox).apply { text = m.subject })
            r.addView(TextView(this@FakeInbox).apply { text = m.body.lines().first(); setTextColor(Color.GRAY) })
            return r
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Fakes.open.add(this)
        opened++
        val root = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 80, 0, 0) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(16, 0, 16, 0) }
        bar.addView(ImageButton(this).apply { id = R.id.account_button; contentDescription = "فتح درج التنقل"; setImageResource(android.R.drawable.ic_menu_sort_by_size); setOnClickListener { drawer.visibility = View.VISIBLE } })
        up = ImageButton(this).apply { contentDescription = "الانتقال لأعلى"; setImageResource(android.R.drawable.ic_menu_revert); visibility = View.GONE; setOnClickListener { endSearch() } }
        bar.addView(up)
        title = TextView(this).apply { text = folder; textSize = 20f }
        bar.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        search = EditText(this).apply { hint = "بحث"; visibility = View.GONE; isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_SEARCH; setOnEditorActionListener { v, _, _ -> query = v.text.toString(); load(); true }
            // أوتلوك يدوّر وانت تكتب
            addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}; override fun afterTextChanged(s: android.text.Editable?) { if (visibility == View.VISIBLE && !s.isNullOrBlank()) { query = s.toString(); load() } } }) }
        bar.addView(search, LinearLayout.LayoutParams(0, -2, 2f))
        bar.addView(ImageButton(this).apply { contentDescription = "بحث"; setImageResource(android.R.drawable.ic_menu_search); setOnClickListener { search.visibility = View.VISIBLE; up.visibility = View.VISIBLE; title.visibility = View.GONE } })
        col.addView(bar)
        // تبويبات أوتلوك فوق القايمة
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(24, 6, 24, 6) }
        listOf("المركّز عليه", "أخرى").forEachIndexed { i, t -> tabs.addView(TextView(this).apply { text = t; isClickable = true; isSelected = i == 0; setPadding(20, 10, 20, 10); setTextColor(if (i == 0) Color.BLUE else Color.DKGRAY) }) }
        col.addView(tabs)
        list = ListView(this).apply { adapter = this@FakeInbox.adapter; setOnItemClickListener { _, _, p, _ -> val m = items[p] as? FakeData.Msg ?: return@setOnItemClickListener; m.unread = false; this@FakeInbox.adapter.notifyDataSetChanged(); startActivity(Intent(this@FakeInbox, FakeMessage::class.java).putExtra("id", m.id)) } }
        col.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        col.addView(Button(this).apply { id = R.id.fabmenuview_primary_button; text = "رسالة جديدة"; contentDescription = "New email"; setOnClickListener { startActivity(Intent(this@FakeInbox, FakeCompose::class.java)) } })
        root.addView(col)
        drawer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(245, 245, 245)); setPadding(30, 120, 30, 30); visibility = View.GONE }
        drawer.addView(TextView(this).apply { text = "emad.example@alwaha.test" })
        listOf("الوارد" to 3, "المرسل" to 0, "المسودات" to 2, "المؤرشف" to 0, "العناصر المحذوفة" to 0, "بريد غير هام" to 0).forEach { (f, n) ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; isClickable = true; setPadding(0, 22, 0, 22); setOnClickListener { folder = f; title.text = f; drawer.visibility = View.GONE; load() } }
            r.addView(TextView(this).apply { text = f; textSize = 16f }, LinearLayout.LayoutParams(0, -2, 1f))
            if (n > 0) r.addView(TextView(this).apply { text = "$n" })
            drawer.addView(r)
        }
        root.addView(drawer, FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * .8).toInt(), -1, android.view.Gravity.START))
        setContentView(root)
        load()
    }
    override fun onResume() { super.onResume(); load() }
    private fun endSearch() { query = null; search.setText(""); search.visibility = View.GONE; up.visibility = View.GONE; title.visibility = View.VISIBLE; load() }
    private var since = 0L
    private fun load() {
        if (since == 0L) since = System.currentTimeMillis()
        val wait = FakeData.slowMs - (System.currentTimeMillis() - since)
        if (wait > 0) { list.postDelayed({ load() }, wait); items.clear(); adapter.notifyDataSetChanged(); return }
        shown.clear()
        shown.addAll(FakeData.msgs.filter { it.folder == folder && (query == null || it.subject.contains(query!!) || it.from.name.contains(query!!, true)) })
        items.clear()
        shown.forEachIndexed { i, m -> val h = if (i < 4) "اليوم" else "أمس"; if (i == 0 || (i == 4)) items.add(h); items.add(m) }
        adapter.notifyDataSetChanged()
    }
    @Deprecated("") override fun onBackPressed() { if (drawer.visibility == View.VISIBLE) drawer.visibility = View.GONE else if (query != null || search.visibility == View.VISIBLE) endSearch() else super.onBackPressed() }
    companion object { @Volatile var opened = 0 }
}

/** للاختبار بس: قراءة رسالة كيف أوتلوك (رجوع فوق، المرسل والمستلمين، النص، رد / رد على الكل / إعادة توجيه). */
class FakeMessage : Activity() {
    override fun onDestroy() { Fakes.open.remove(this); super.onDestroy() }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Fakes.open.add(this)
        val m = FakeData.msgs.first { it.id == intent.getIntExtra("id", 0) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 80, 24, 24); setBackgroundColor(Color.WHITE) }
        col.addView(ImageButton(this).apply { contentDescription = "الانتقال لأعلى"; setImageResource(android.R.drawable.ic_menu_revert); setOnClickListener { finish() } })
        col.addView(TextView(this).apply { text = m.subject; textSize = 20f })
        if (FakeData.o526) {
            // كيف تلفون عماد: المستلم «اسم، إيميل» ثم اسمه، وعدد التفاعلات، قبل نص الرسالة
            val t0 = m.to.first()
            listOf("${t0.name}, ${t0.mail}", t0.name, "1 من تفاعل إعجاب", "1").forEach { l -> col.addView(TextView(this).apply { text = l }) }
        } else {
            col.addView(TextView(this).apply { text = m.from.name + " <" + m.from.mail + ">" })
            col.addView(TextView(this).apply { text = "إلى: " + m.to.joinToString("، ") { it.name } })
            if (m.cc.isNotEmpty()) col.addView(TextView(this).apply { text = "نسخة: " + m.cc.joinToString("، ") { it.name } })
        }
        if (FakeData.blankBody) col.addView(object : View(this) {
            val pt = android.graphics.Paint().apply { textSize = 40f; color = Color.BLACK }
            override fun onDraw(cv: android.graphics.Canvas) { m.body.lines().forEachIndexed { i, l -> cv.drawText(l, 24f, 50f + i * 54f, pt) } }
        }, LinearLayout.LayoutParams(-1, 400))
        else m.body.lines().forEach { l -> col.addView(TextView(this).apply { text = l; textSize = 15f }) }
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun go(mode: String) {
            val me = "emad.example@alwaha.test"
            val to = when (mode) { "fwd" -> emptyList(); else -> listOf(m.from.mail) }
            val cc = if (mode == "all") (m.to + m.cc).map { it.mail }.filter { it != me && it != m.from.mail } else emptyList()
            val subj = (if (mode == "fwd") "إعادة توجيه: " else "رد: ") + m.subject
            startActivity(Intent(this, FakeCompose::class.java).putExtra(Intent.EXTRA_EMAIL, to.toTypedArray()).putExtra(Intent.EXTRA_CC, cc.toTypedArray())
                .putExtra(Intent.EXTRA_SUBJECT, subj).putExtra(Intent.EXTRA_TEXT, "\n\n-----\nمن: ${m.from.name}\n${m.body}").putExtra("title", subj)
                .putExtra("collapsed", FakeData.collapsedReply && mode != "fwd"))
        }
        btns.addView(Button(this).apply { text = "رد"; setOnClickListener { go("one") } })
        btns.addView(Button(this).apply { text = "الرد على الكل"; setOnClickListener { go("all") } })
        btns.addView(Button(this).apply { text = "إعادة توجيه"; setOnClickListener { go("fwd") } })
        col.addView(btns)
        setContentView(col)
    }
}
