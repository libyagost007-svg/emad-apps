package ly.emad.matn

import android.content.Context
import android.content.res.Configuration
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import ly.emad.matn.model.Face
import ly.emad.matn.model.Sort
import ly.emad.matn.model.SortBy
import ly.emad.matn.ui.ThemeChoice
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class Language { SYSTEM, ARABIC, ENGLISH }
enum class WritingSize(val sp: Float) { SMALL(17f), MEDIUM(20f), LARGE(24f), LARGER(29f) }

/** إعدادات الشكل فقط: المظهر واللغة والترتيب وحجم النص. لا يُكتب هنا عنوان مستند ولا نصه. */
@Singleton class Prefs @Inject constructor(@ApplicationContext private val app: Context) {
    private val p = app.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private inline fun <reified E : Enum<E>> read(key: String, d: E): E = p.getString(key, null)?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: d
    private val _theme = MutableStateFlow(read("theme", ThemeChoice.SYSTEM)); val theme: StateFlow<ThemeChoice> = _theme
    private val _size = MutableStateFlow(read("size", WritingSize.MEDIUM)); val size: StateFlow<WritingSize> = _size
    private val _sort = MutableStateFlow(Sort(read("sort", SortBy.UPDATED), p.getBoolean("descending", true))); val sort: StateFlow<Sort> = _sort
    private val _language = MutableStateFlow(read("language", Language.SYSTEM)); val language: StateFlow<Language> = _language
    private fun faces(key: String) = p.getString(key, null).orEmpty().split(',').mapNotNull { Face.of(it) }.distinct()
    private val _stars = MutableStateFlow(faces("font_stars").toSet()); val stars: StateFlow<Set<Face>> = _stars
    private val _recent = MutableStateFlow(faces("font_ar") to faces("font_en"))
    /** آخر ما اختير من الخطوط: العربية ثم اللاتينية. */
    val recent: StateFlow<Pair<List<Face>, List<Face>>> = _recent
    fun star(f: Face, on: Boolean) { _stars.value = if (on) _stars.value + f else _stars.value - f; p.edit().putString("font_stars", _stars.value.joinToString(",") { it.code }).apply() }
    fun used(f: Face, latin: Boolean) {
        val (a, b) = _recent.value; fun top(l: List<Face>) = (listOf(f) + l.filter { it !== f }).take(8)
        _recent.value = if (latin) a to top(b) else top(a) to b
        p.edit().putString(if (latin) "font_en" else "font_ar", (if (latin) _recent.value.second else _recent.value.first).joinToString(",") { it.code }).apply()
    }
    fun theme(v: ThemeChoice) { _theme.value = v; p.edit().putString("theme", v.name).apply() }
    fun size(v: WritingSize) { _size.value = v; p.edit().putString("size", v.name).apply() }
    fun sort(v: Sort) { _sort.value = v; p.edit().putString("sort", v.by.name).putBoolean("descending", v.descending).apply() }
    fun language(v: Language) { _language.value = v; p.edit().putString("language", v.name).commit() }
    /** وقت الفتح السابق، حتى لا يُمسح شيء من المحذوفات إذا قفز تاريخ الهاتف. */
    fun opened(now: Long): Long { val last = p.getLong("opened", now); p.edit().putLong("opened", now).apply(); return last }

    val arabic get() = code(app) == "ar"

    companion object {
        const val FILE = "settings"
        /** لغة الواجهة: عربية إن كان الهاتف عربيًا أو اختارها المستخدم، وإلا إنجليزية. */
        fun localized(base: Context): Context {
            val l = Locale.forLanguageTag(code(base)); val c = Configuration(); c.setLocale(l); c.setLayoutDirection(l); return base.createConfigurationContext(c)
        }
        private fun code(c: Context) = when (c.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("language", null)) { "ARABIC" -> "ar"; "ENGLISH" -> "en"; else -> if (android.content.res.Resources.getSystem().configuration.locales[0].language == "ar") "ar" else "en"
        }
    }
}
