package ly.emad.matn

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.util.LruCache
import androidx.core.content.res.ResourcesCompat
import ly.emad.matn.editor.EditorFonts
import ly.emad.matn.fonts.Catalog
import ly.emad.matn.fonts.OwnFontFiles
import ly.emad.matn.model.Face
import ly.emad.matn.paper.OwnFonts
import java.io.File

/** ملفات خطوط المستند. الملف يُفتح عند أول حرف يحتاجه، ثم يبقى مفتوحًا. قائمة الاختيار تفتح ما يظهر منها فقط، وتنسى القديم. */
object FontFiles {
    private const val NORMAL = 400; private const val BOLD = 700
    /** الخطوط الستة الأولى من res، وتُفتح كما كانت تُفتح، فلا يتغيّر سطر في مستند قديم. */
    fun of(f: Face, bold: Boolean): Int = when (f) {
        Face.PLEX -> if (bold) R.font.plex_b else R.font.plex; Face.CAIRO -> if (bold) R.font.cairo_b else R.font.cairo; Face.ALMARAI -> if (bold) R.font.almarai_b else R.font.almarai
        Face.MARKAZI -> if (bold) R.font.markazi_b else R.font.markazi; Face.RUQAA -> if (bold) R.font.ruqaa_b else R.font.ruqaa; else -> if (bold) R.font.amiri_b else R.font.amiri
    }
    private val open = HashMap<Pair<Face, Boolean>, Typeface>(); private val seen = LruCache<Face, Typeface>(28)
    private val lock = Any()

    /** خط لا نعرفه أو حُذف ملفه يظهر بخط المستند الأصلي. */
    fun face(c: Context, f: Face, bold: Boolean): Typeface = synchronized(lock) { open.getOrPut(f to bold) { make(c.applicationContext, f, bold) ?: face(c, Face.AMIRI, bold) } }
    /** للقائمة وحدها: ما يظهر منها يُفتح، وما ابتعد يُترك. */
    fun shown(c: Context, f: Face): Typeface { synchronized(lock) { open[f to false] ?: seen.get(f) }?.let { return it }; val t = make(c.applicationContext, f, false) ?: return face(c, Face.AMIRI, false); synchronized(lock) { seen.put(f, t) }; return t }
    /** ملف لم يُقبل بعد، ليُرى شكله قبل إضافته. null إن لم يقبله نظام الهاتف. */
    fun trial(c: Context, file: File): Typeface? = try { build(c.applicationContext, FontFamily.Builder(Font.Builder(file).setWeight(NORMAL).setSlant(FontStyle.FONT_SLANT_UPRIGHT).build()).build(), false, true) } catch (_: Exception) { null }
    fun forget(f: Face) = synchronized(lock) { open.remove(f to false); open.remove(f to true); seen.remove(f); Unit }

    private fun six(c: Context, f: Face, bold: Boolean) = ResourcesCompat.getFont(c, of(f, bold))!!
    private fun make(c: Context, f: Face, bold: Boolean): Typeface? {
        if (f in Face.entries) return six(c, f, bold)
        return try {
            val a = Catalog.of(f)
            if (a != null) { fun font(x: String, w: Int) = Font.Builder(c.assets, a.path + x + ".ttf").setWeight(w).setSlant(FontStyle.FONT_SLANT_UPRIGHT).build()
                val family = FontFamily.Builder(font("", NORMAL)); if (a.bold) family.addFont(font("_b", BOLD)); build(c, family.build(), bold, a.group == 0 || a.latin && a.group == 3) }
            else { val file = OwnFontFiles.of(c).file(f) ?: return null; build(c, FontFamily.Builder(Font.Builder(file).setWeight(NORMAL).setSlant(FontStyle.FONT_SLANT_UPRIGHT).build()).build(), bold, true) }
        } catch (_: Exception) { null }
    }
    private val behind = HashMap<Boolean, FontFamily>()
    /** حرف ناقص يظهر من أميري أو بلكس لا مربعًا فارغًا. والغامق الناقص يُثخَّن من العادي تلقائيًا. */
    private fun build(c: Context, family: FontFamily, bold: Boolean, serif: Boolean): Typeface {
        val b = synchronized(lock) { behind.getOrPut(serif) { val x = if (serif) Face.AMIRI else Face.PLEX; FontFamily.Builder(Font.Builder(c.resources, of(x, false)).setWeight(NORMAL).build()).addFont(Font.Builder(c.resources, of(x, true)).setWeight(BOLD).build()).build() } }
        return Typeface.CustomFallbackBuilder(family).addCustomFallback(b).setSystemFallback("sans-serif").setStyle(FontStyle(if (bold) BOLD else NORMAL, FontStyle.FONT_SLANT_UPRIGHT)).build()
    }

    /** الخطوط المشتركة بين المستند ومطابقة خط الورقة، فلا تُحمل مرتين في ملف التثبيت. */
    fun forPaper(c: Context): OwnFonts { val app = c.applicationContext; return OwnFonts { face, bold -> when (face) { 0 -> Face.AMIRI; 2 -> Face.CAIRO; 3 -> Face.ALMARAI; 4 -> Face.PLEX; 5 -> Face.MARKAZI; 15 -> Face.RUQAA; else -> null }?.let { app.resources.openRawResource(of(it, bold)).use { s -> s.readBytes() } } } }
    /** [revision] يتغيّر حين تُضاف ملفات أو تُحذف، فيُعاد رسم المستند المفتوح بها. */
    fun forDocument(c: Context, revision: Int = 0): EditorFonts { val app = c.applicationContext; return EditorFonts("matn$revision") { f, bold -> face(app, f ?: Face.AMIRI, bold) } }
}
