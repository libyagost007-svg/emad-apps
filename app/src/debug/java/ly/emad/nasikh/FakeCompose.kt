package ly.emad.nasikh

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** للاختبار بس: شاشة كتابة إيميل فيها زر «إرسال» كيف أوتلوك. */
class FakeCompose : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val i = intent; opened++
        last = Got(i.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList() ?: emptyList(), i.getStringArrayExtra(Intent.EXTRA_CC)?.toList() ?: emptyList(),
            i.getStringExtra(Intent.EXTRA_SUBJECT) ?: "", i.getStringExtra(Intent.EXTRA_TEXT) ?: "", i.type ?: "",
            stream(i)?.let { u -> runCatching { contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() })
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 120, 40, 40) }
        from?.let { l.addView(TextView(this).apply { text = "من: $it" }) }
        l.addView(TextView(this).apply { text = "إلى: " + last!!.to.joinToString(", ") })
        l.addView(EditText(this).apply { setText(last!!.subject) })
        l.addView(EditText(this).apply { setText(last!!.text) })
        if (button) l.addView(Button(this).apply { text = "إرسال"; contentDescription = "إرسال"; setOnClickListener { sent++; finish() } })
        setContentView(l)
    }
    @Suppress("DEPRECATION") private fun stream(i: Intent): Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)

    class Got(val to: List<String>, val cc: List<String>, val subject: String, val text: String, val type: String, val file: ByteArray?)
    companion object {
        @Volatile var last: Got? = null
        @Volatile var opened = 0
        @Volatile var sent = 0
        @Volatile var from: String? = null
        @Volatile var button = true
        fun reset() { last = null; opened = 0; sent = 0; from = null; button = true }
    }
}
