package ly.emad.nasikh

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * للاختبار بس: شاشة كتابة إيميل مبنية على شكل أوتلوك أندرويد في فيديوهات عماد:
 * زر «إرسال» فوق، «إلى» وجنبه سهم يفتح «نسخة» و«مخفية»، الموضوع، النص،
 * اقتراحات تحت الخانة (لين 5) و«البحث في الدليل»، ولما ترجع بلا إرسال: «تم حفظ المسودة» و«تجاهل».
 */
class FakeCompose : Activity() {
    private val chips = HashMap<String, LinearLayout>()
    private val mails = HashMap<String, MutableList<FakeData.P>>()
    private lateinit var edits: Map<String, EditText>
    private lateinit var sugg: LinearLayout
    private lateinit var subject: EditText
    private lateinit var body: EditText
    private var active = "to"
    private var done = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val i = intent; opened++
        val to = (i.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList() ?: emptyList()) + mailto(i)
        val cc = i.getStringArrayExtra(Intent.EXTRA_CC)?.toList() ?: emptyList()
        val subj = i.getStringExtra(Intent.EXTRA_SUBJECT) ?: ""
        val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        last = Got(to, cc, subj, text, i.type ?: "", stream(i)?.let { u -> runCatching { contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() })

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 90, 24, 24); setBackgroundColor(Color.WHITE) }
        // الشريط فوق: إغلاق، العنوان، إرسال
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(ImageButton(this).apply { contentDescription = "إغلاق"; setImageResource(android.R.drawable.ic_menu_close_clear_cancel); setOnClickListener { leave() } })
        bar.addView(TextView(this).apply { this.text = i.getStringExtra("title") ?: "رسالة جديدة"; textSize = 18f }, LinearLayout.LayoutParams(0, -2, 1f))
        val collapsed = i.getBooleanExtra("collapsed", false)
        if (button) bar.addView(Button(this).apply { id = if (collapsed) R.id.full_compose_send else R.id.send; this.text = "إرسال"; contentDescription = "إرسال"; setOnClickListener { send() } })
        root.addView(bar)
        // الرد في أوتلوك 5.2649: ملخص المستلمين بدل الخانات (ينضغط يفتحهم)
        val summary = TextView(this).apply { id = R.id.compose_header; isClickable = true; visibility = if (collapsed) View.VISIBLE else View.GONE
            this.text = "إلى: " + (to + cc).joinToString("، ") { FakeData.byMail(it).name } }
        root.addView(summary)
        from?.let { root.addView(TextView(this).apply { this.text = "من: $it" }) }

        val ccBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = if (cc.isEmpty()) View.GONE else View.VISIBLE }
        val es = HashMap<String, EditText>()
        fun row(k: String, label: String, parent: LinearLayout, expander: Boolean) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            r.addView(TextView(this).apply { this.text = label; setPadding(0, 0, 12, 0) })
            val ch = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; chips[k] = ch; mails[k] = mutableListOf()
            r.addView(ch)
            val e = EditText(this).apply { hint = label; isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_DONE }
            e.addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { active = k; show(s?.toString() ?: "", false) }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
            e.setOnEditorActionListener { v, _, _ -> val t = v.text.toString().trim(); if (FakeData.isMail(t)) { add(k, FakeData.P(t, t)); v.text = "" }; true }
            r.addView(e, LinearLayout.LayoutParams(0, -2, 1f)); es[k] = e
            if (expander) r.addView(ImageButton(this).apply { contentDescription = "إظهار نسخة ونسخة مخفية"; setImageResource(android.R.drawable.arrow_down_float); setOnClickListener { ccBox.visibility = View.VISIBLE } })
            parent.addView(r)
        }
        val heads = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = if (collapsed) View.GONE else View.VISIBLE }
        root.addView(heads)
        row("to", "إلى", heads, true)
        heads.addView(ccBox); row("cc", "نسخة", ccBox, false); row("bcc", "مخفية", ccBox, false)
        summary.setOnClickListener { summary.visibility = View.GONE; heads.visibility = View.VISIBLE; subject.visibility = View.VISIBLE }
        edits = es
        sugg = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(sugg)
        subject = EditText(this).apply { hint = "الموضوع"; setText(subj); visibility = if (collapsed) View.GONE else View.VISIBLE }; root.addView(subject)
        body = EditText(this).apply { hint = "النص"; minLines = 4; setText(text) }
        root.addView(body)
        if (collapsed) {
            // «المزيد» تحت (كيف شريط أدوات الكتابة في أوتلوك): يفتح قايمة جدولة الإرسال والأهمية…
            val sheet = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setBackgroundColor(Color.rgb(240, 240, 240)) }
            listOf("إعادة ترتيب", "جدولة الإرسال", "الأهمية", "خيارات الرسائل").forEach { t -> sheet.addView(TextView(this).apply { this.text = t; isClickable = true; setPadding(20, 16, 20, 16) }) }
            root.addView(Button(this).apply { this.text = "المزيد"; contentDescription = "المزيد"; setOnClickListener { moreOpened++; sheet.visibility = View.VISIBLE } })
            root.addView(sheet)
        }
        root.addView(TextView(this).apply { this.text = "Emad Example · توقيع أوتلوك"; setTextColor(Color.GRAY) })
        to.forEach { add("to", FakeData.byMail(it)) }; cc.forEach { add("cc", FakeData.byMail(it)) }
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun mailto(i: Intent): List<String> = i.data?.takeIf { it.scheme == "mailto" }?.schemeSpecificPart?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    private fun add(k: String, p: FakeData.P) {
        val l = mails[k]!!; if (l.any { it.mail == p.mail }) return
        l.add(p)
        val chip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(8, 4, 8, 4) }
        val name = TextView(this).apply { text = p.name; isClickable = true }
        val rm = Button(this).apply { text = "إزالة"; visibility = View.GONE; setOnClickListener { l.remove(p); chips[k]!!.removeView(chip) } }
        name.setOnClickListener { rm.visibility = View.VISIBLE }
        chip.addView(name); chip.addView(rm); chips[k]!!.addView(chip)
    }

    private fun show(q: String, all: Boolean) {
        sugg.removeAllViews()
        if (q.trim().length < 2) return
        val res = FakeData.search(q.trim()).take(if (all) 12 else 5)
        res.forEach { p ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; isClickable = true; setPadding(0, 10, 0, 10); setOnClickListener { add(active, p); edits[active]!!.setText(""); sugg.removeAllViews() } }
            r.addView(TextView(this).apply { text = p.name; textSize = 15f }); r.addView(TextView(this).apply { text = p.mail; setTextColor(Color.GRAY) })
            sugg.addView(r)
        }
        if (!all) sugg.addView(TextView(this).apply { text = "البحث في الدليل"; isClickable = true; setTextColor(Color.BLUE); setPadding(0, 14, 0, 14); setOnClickListener { show(q, true) } })
    }

    private fun send() {
        if (done) return; done = true
        sent++
        sentGot = Got(mails["to"]!!.map { it.mail }, mails["cc"]!!.map { it.mail }, subject.text.toString(), body.text.toString(), "", null, mails["bcc"]!!.map { it.mail })
        finish()
    }

    /** نرجعوا بلا إرسال: أوتلوك يحفظ مسودة ويطلّع «تجاهل» ثواني. */
    private fun leave() {
        if (done) return
        val has = mails.values.any { it.isNotEmpty() } || body.text.isNotEmpty() || subject.text.isNotEmpty() || edits.values.any { it.text.isNotEmpty() }
        if (!has) { done = true; finish(); return }
        done = true
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.DKGRAY); setPadding(20, 20, 20, 20) }
        bar.addView(TextView(this).apply { text = "تم حفظ المسودة"; setTextColor(Color.WHITE) }, LinearLayout.LayoutParams(0, -2, 1f))
        var gone = false
        bar.addView(Button(this).apply { id = R.id.snackbar_action; text = "تجاهل"; setOnClickListener { if (!gone) { gone = true; discarded++; finish() } } })
        addContentView(bar, android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM))
        Handler(Looper.getMainLooper()).postDelayed({ if (!gone) { gone = true; drafts++; finish() } }, 4000)
    }
    @Deprecated("") override fun onBackPressed() { leave() }

    @Suppress("DEPRECATION") private fun stream(i: Intent): Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)

    class Got(val to: List<String>, val cc: List<String>, val subject: String, val text: String, val type: String, val file: ByteArray?, val bcc: List<String> = emptyList())
    companion object {
        @Volatile var last: Got? = null
        @Volatile var sentGot: Got? = null
        @Volatile var opened = 0
        /** مرات فتح «المزيد» في شاشة الكتابة (مِرسال ما لازمش يفتحها). */
        @Volatile var moreOpened = 0
        @Volatile var sent = 0
        @Volatile var drafts = 0
        @Volatile var discarded = 0
        @Volatile var from: String? = null
        @Volatile var button = true
        fun reset() { last = null; sentGot = null; opened = 0; sent = 0; drafts = 0; discarded = 0; from = null; button = true; moreOpened = 0 }
    }
}
