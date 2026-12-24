package ly.emad.matn

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** الأعداد بأرقام 0-9 وفاصلة الآلاف، والتواريخ بلغة الواجهة. */
object Format {
    fun number(n: Number): String = NumberFormat.getIntegerInstance(Locale.US).format(n)
    fun plural(c: Context, @PluralsRes id: Int, n: Int): String {
        val r = c.resources
        // أندرويد يستعمل صيغة «صفر» و«مثنى» في العربية من القواعد نفسها
        return r.getQuantityString(id, n, number(n))
    }
    fun bytes(c: Context, b: Long): String = if (b < 1024 * 1024) c.getString(R.string.kb, number((b + 1023) / 1024)) else c.getString(R.string.mb, String.format(Locale.US, "%.1f", b / 1048576.0))
    fun date(c: Context, at: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        val lang = c.resources.configuration.locales[0]; val minutes = (now - at) / 60_000
        if (at <= now && minutes < 1) return c.getString(R.string.just_now)
        if (at <= now && minutes < 60) return plural(c, R.plurals.minutes_ago, minutes.toInt())
        val t = Instant.ofEpochMilli(at).atZone(zone); val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate(); val days = ChronoUnit.DAYS.between(t.toLocalDate(), today)
        return when {
            days == 0L -> c.getString(R.string.today_at, DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(c)) "H:mm" else "h:mm a", lang).format(t))
            days == 1L -> c.getString(R.string.yesterday)
            t.year == today.year -> DateTimeFormatter.ofPattern("d MMMM", lang).format(t)
            else -> DateTimeFormatter.ofPattern("d MMMM yyyy", lang).format(t)
        }
    }
}
/** ما بين ‎<b>‎ و‎</b>‎ في النصوص يظهر غامقًا. */
fun bold(s: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (true) { val a = s.indexOf("<b>", i); if (a < 0) { append(s.substring(i)); break }; val b = s.indexOf("</b>", a); append(s.substring(i, a)); withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s.substring(a + 3, b)) }; i = b + 4 }
}
