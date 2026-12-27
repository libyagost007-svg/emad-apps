package ly.emad.qabas

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.detector.FinderPattern

/** QR codes in a picture, and what they hold. Nothing in a code is ever opened, called or joined here: it is only named and shown. */
object Qr {
    class Code(val text: String, val box: Box)
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)
    /** [px]: the picture's points, [w] by [h]. Dark on light first, then light on dark. */
    fun find(px: IntArray, w: Int, h: Int): List<Code> { val s = RGBLuminanceSource(w, h, px); return look(s).ifEmpty { look(s.invert()) } }
    private fun look(s: LuminanceSource): List<Code> { val b = BinaryBitmap(HybridBinarizer(s))
        // the reader for several codes now and then passes over a single one that the plain reader finds
        val l = runCatching { QRCodeMultiReader().decodeMultiple(b, hints).toList() }.getOrNull().orEmpty().ifEmpty { listOfNotNull(runCatching { QRCodeReader().decode(b, hints) }.getOrNull()) }
        return l.mapNotNull { r -> place(r)?.let { Code(r.text, it) } }.filter { it.text.isNotEmpty() }.distinctBy { it.text + (it.box.cx / 40).toInt() + "," + (it.box.cy / 40).toInt() } }
    /** From the middles of its three corner marks: the fourth corner lies across, and half a mark and the white edge stand round them. */
    private fun place(r: Result): Box? { val p = r.resultPoints?.filterNotNull()?.take(3) ?: return null; if (p.size < 3) return null; val x = p[0].x + p[2].x - p[1].x; val y = p[0].y + p[2].y - p[1].y; val m = p.mapNotNull { (it as? FinderPattern)?.estimatedModuleSize }.average().toFloat(); val b = Box(minOf(p.minOf { it.x }, x), minOf(p.minOf { it.y }, y), maxOf(p.maxOf { it.x }, x), maxOf(p.maxOf { it.y }, y)); val g = if (m.isNaN()) b.w * .2f else 4.2f * m; return b.grow(g) }

    /** What a code holds, named: [head] says what it is, [show] is the whole of it for his eyes, [copy] is what the copy button takes. */
    class Say(val head: String, val show: String, val copy: String, val button: String, val k: Kind.K?)
    fun say(raw: String): Say { val t = raw.trim(); val low = t.lowercase()
        fun rest(p: String) = t.substring(p.length)
        fun plain(s: String) = runCatching { java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
        if (low.startsWith("http://") || low.startsWith("https://")) { val h = host(t); return if (h == null) Say("نص الرمز", t, t, "نسخ النص", null) else Say("رابط إلى \u2068$h\u2069", t, t, "نسخ الرابط", Kind.K.LINK) }
        if (low.startsWith("tel:")) { val n = plain(rest("tel:")).filter { it.isDigit() || it == '+' }; if (n.isNotEmpty()) return Say("رقم هاتف", n, n, "نسخ الرقم", Kind.K.PHONE) }
        for (p in listOf("smsto:", "sms:")) if (low.startsWith(p)) { val q = rest(p).split(':', '?', limit = 2); val n = q[0].filter { it.isDigit() || it == '+' }; val m = plain(q.getOrElse(1) { "" }.removePrefix("body=")); if (n.isNotEmpty()) return Say("رسالة إلى رقم", if (m.isEmpty()) n else "$n\n$m", n, "نسخ الرقم", Kind.K.PHONE) }
        if (low.startsWith("mailto:")) { val a = plain(rest("mailto:").substringBefore('?')); if (a.contains('@')) return Say("بريد إلكتروني", a, a, "نسخ البريد", Kind.K.EMAIL) }
        if (low.startsWith("wifi:")) { val f = fields(rest("wifi:")); val n = f["S"].orEmpty(); val p = f["P"].orEmpty(); if (n.isNotEmpty()) return if (p.isEmpty()) Say("شبكة واي فاي مفتوحة", n, n, "نسخ اسم الشبكة", null) else Say("شبكة واي فاي", "الشبكة: \u2068$n\u2069\nكلمة المرور: \u2068$p\u2069", p, "نسخ كلمة المرور", null) }
        // a code that is nothing but one number, address or link says so
        val one = Kind.all(t).singleOrNull()?.takeIf { it.text.length == t.length }
        return when (one?.k) { Kind.K.PHONE -> Say("رقم هاتف", one.clean, one.clean, "نسخ الرقم", Kind.K.PHONE); Kind.K.IBAN -> Say("رقم آيبان", one.clean, one.clean, "نسخ الآيبان", Kind.K.IBAN); Kind.K.ACCOUNT, Kind.K.NUMBER -> Say("رقم", one.clean, one.clean, "نسخ الرقم", one.k); Kind.K.EMAIL -> Say("بريد إلكتروني", one.clean, one.clean, "نسخ البريد", Kind.K.EMAIL); Kind.K.LINK -> host("https://" + one.clean.removePrefix("https://")).let { h -> if (h == null) Say("نص الرمز", t, t, "نسخ النص", null) else Say("رابط إلى \u2068$h\u2069", one.clean, one.clean, "نسخ الرابط", Kind.K.LINK) }; else -> Say("نص الرمز", t, t, "نسخ النص", null) } }
    /** The site a link really leads to: what stands before an @ is no part of it. */
    fun host(u: String): String? { val a = u.substringAfter("://", "").takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }.substringAfterLast('@'); val h = if (a.startsWith("[")) a.substringBefore(']') + "]" else a.substringBefore(':'); return h.lowercase().takeIf { it.isNotEmpty() && it.none { c -> c.isWhitespace() } } }
    /** "S:name;T:WPA;P:word;;" with \\ before a sign that belongs to the word itself. */
    private fun fields(s: String): Map<String, String> { val o = HashMap<String, String>(); var k: String? = null; val b = StringBuilder(); var i = 0
        while (i < s.length) { val c = s[i]; when { c == '\\' && i + 1 < s.length -> { b.append(s[i + 1]); i++ }; c == ':' && k == null -> { k = b.toString().trim().uppercase(); b.clear() }; c == ';' -> { k?.let { if (it !in o) o[it] = b.toString() }; k = null; b.clear() }; else -> b.append(c) }; i++ }
        k?.let { if (it !in o) o[it] = b.toString() }; return o.mapValues { (_, v) -> if (v.length > 1 && v.startsWith("\"") && v.endsWith("\"")) v.drop(1).dropLast(1) else v } }
}
