package ly.emad.qabas

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.widget.FrameLayout
import ly.emad.qabas.Look.dp
import ly.emad.qabas.Look.lp

/** Why there is nothing to select, and the one step that helps. */
enum class Words(val title: String, val body: String, val res: Int, val step: String) {
    SHUT("هذه الشاشة محميّة", "التطبيق المفتوح يمنع التقاط شاشته، ولا يتجاوز «قَبَس» هذا المنع. يستطيع أن يقرأ النص الذي يتيحه التطبيق نفسه، إن فعّلت ذلك.", R.drawable.i_lock, "قراءة النص"),
    MUTE("هذا التطبيق يحجب محتواه", "يمنع التقاط شاشته ويحجب نصّها عن القراءة، ولا يتجاوز «قَبَس» ذلك. إن كان في التطبيق «مشاركة» أو «تصدير» فأرسل منه إلى «قَبَس»، أو انسخ منه ثم اضغط الزر.", R.drawable.i_lock, "قراءة المنسوخ"),
    DRAWN("نص هذه الشاشة مرسوم", "يمنع التطبيق التقاط شاشته، ويرسم نصّها رسمًا فلا يُتاح للقراءة. إن كان فيه «مشاركة» أو «تصدير» فأرسل منه إلى «قَبَس»، أو انسخ منه ثم اضغط الزر.", R.drawable.i_lock, "قراءة المنسوخ"),
    LOCKED("الهاتف مقفل", "افتح قفل الهاتف أولًا، ثم اضغط «قَبَس».", R.drawable.i_lock, ""),
    SEES("ينقص إذن واحد", "اسمح لـ«قَبَس» بالاطّلاع على محتوى الشاشة عندما تفتحه. يسألك الهاتف مرة واحدة فقط.", R.drawable.i_warn, "فتح الإذن"),
    OFF("الهاتف لم يسلّم صورة الشاشة", "افتح صفحة المساعد الرقمي، وفعّل استخدام النص ولقطة الشاشة.", R.drawable.i_warn, "فتح الصفحة"),
    LATE("تأخّرت صورة الشاشة", "أغلق هذه النافذة ثم اضغط «قَبَس» مرة أخرى.", R.drawable.i_warn, ""),
    HALF("تعذّر الالتقاط من نصف الشاشة", "افتح «قَبَس» من مربعه في الإعدادات السريعة، فيلتقط الشاشة كاملة.", R.drawable.i_warn, "")
}

class Notice(c: Context, val w: Words, host: Board.Host) : FrameLayout(c) {
    init { Look.init(c); layoutDirection = LAYOUT_DIRECTION_RTL; setBackgroundColor(0x99080914.toInt()); setOnClickListener { host.close() }
        val b = Look.col(c); b.background = Look.round(Look.DEEP or (0xFF shl 24), c.dp(26f), Look.HAIR, c.dp(1)); b.setPadding(c.dp(20), c.dp(20), c.dp(20), c.dp(18)); b.isClickable = true
        b.addView(Look.row(c).apply { addView(Look.icon(c, w.res, Look.EMBER), lp(c.dp(26), c.dp(26))); addView(Look.text(c, w.title, 18f, Look.bold, Look.PEARL), lp(0, Look.WRAP, 1f).apply { marginStart = c.dp(10) }) }); b.addView(Look.text(c, w.body, 15f, Look.reg, Look.MUTED).apply { setLineSpacing(0f, 1.15f) }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(10)))
        b.addView(Look.row(c).apply { if (w.step.isNotEmpty()) addView(Look.button(c, w.step, 0, 2) { host.go(when (w) { Words.SEES -> Intent(c, Permit::class.java); Words.SHUT -> Intent(c, Listen::class.java); Words.MUTE, Words.DRAWN -> Intent(c, Ask::class.java).setAction(Ask.PASTE); else -> Setup.assistant() }) }, lp(0, c.dp(50), 1.3f).apply { marginEnd = c.dp(9) }); addView(Look.button(c, "إغلاق", 0, 0) { host.close() }, lp(0, c.dp(50), 1f)) }, lp(Look.FULL, Look.WRAP, 0f, 0, c.dp(18)))
        addView(b, LayoutParams(Look.FULL, Look.WRAP, Gravity.BOTTOM).apply { setMargins(c.dp(12), 0, c.dp(12), c.dp(12)) }); setOnApplyWindowInsetsListener { _, i -> (b.layoutParams as LayoutParams).bottomMargin = i.getInsets(android.view.WindowInsets.Type.systemBars()).bottom + c.dp(12); b.requestLayout(); i } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() }
}

/** The phone's own page where the assistant is chosen. An app may not ask for that role itself: the phone shuts such a question at once and shows nothing. */
object Setup {
    const val PATH = "إعدادات الهاتف، ثم التطبيقات، ثم اختيار التطبيقات الافتراضية، ثم تطبيق المساعد الرقمي"
    fun assistant(): Intent = Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)
    /** Opens the nearest page this phone has, and says over it what to press there. */
    fun open(c: Context): Boolean { for (i in listOf(assistant(), Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS), Intent(android.provider.Settings.ACTION_SETTINGS))) if (runCatching { c.startActivity(if (c is android.app.Activity) i else i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) { android.widget.Toast.makeText(c, "اختر «قَبَس» في تطبيق المساعد الرقمي.", android.widget.Toast.LENGTH_LONG).show(); return true }; return false }
}

/** Asks for the screen's content. When the phone shuts its own question at once, as if it had been answered, the settings page opens instead, so a press never leads nowhere. */
class Permit : android.app.Activity() {
    private var at = 0L
    override fun onCreate(b: android.os.Bundle?) { super.onCreate(b); if (b == null) { at = android.os.SystemClock.uptimeMillis(); val i = Keep.ask(this); try { if (i == null) page() else @Suppress("DEPRECATION") startActivityForResult(i, 1) } catch (e: Exception) { page() } } }
    @Deprecated("") override fun onActivityResult(q: Int, r: Int, d: Intent?) { if (at > 0 && android.os.SystemClock.uptimeMillis() - at < 900 && (Keep.off(this) || Keep.sees(this) != true)) page() else finish() }
    private fun page() { try { startActivity(Setup.assistant()) } catch (e: Exception) { runCatching { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) } }; finish() }
}
