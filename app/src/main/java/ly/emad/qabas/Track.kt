package ly.emad.qabas

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The last steps of the app itself, so that one look tells where it stopped. Only steps and times: never a word, a number or a picture of any screen, and no name of another app. */
object Track {
    private const val MOST = 40; private var list: ArrayDeque<String>? = null
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("track", Context.MODE_PRIVATE)
    @Synchronized private fun all(c: Context) = list ?: ArrayDeque(sp(c).getString("t", "")!!.split("\n").filter { it.isNotEmpty() }).also { list = it }
    @Synchronized fun add(c: Context, s: String) { runCatching { val l = all(c); l.addLast(SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date()) + " " + s); while (l.size > MOST) l.removeFirst(); sp(c).edit().putString("t", l.joinToString("\n")).apply() } }
    /** For the tests. */
    @Synchronized fun clear(c: Context) { list = ArrayDeque(); sp(c).edit().clear().apply() }
    @Synchronized fun read(c: Context): List<String> = runCatching { all(c).toList() }.getOrDefault(emptyList())
}
