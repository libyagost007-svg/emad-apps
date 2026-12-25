package ly.emad.matn

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import ly.emad.matn.editor.EditorFonts
import ly.emad.matn.model.Face
import ly.emad.matn.paper.OwnFonts

/** ملفات خطوط المستند. الملف يُفتح عند أول حرف يحتاجه، ثم يبقى مفتوحًا. */
object FontFiles {
    fun of(f: Face, bold: Boolean): Int = when (f) {
        Face.AMIRI -> if (bold) R.font.amiri_b else R.font.amiri; Face.PLEX -> if (bold) R.font.plex_b else R.font.plex; Face.CAIRO -> if (bold) R.font.cairo_b else R.font.cairo
        Face.ALMARAI -> if (bold) R.font.almarai_b else R.font.almarai; Face.MARKAZI -> if (bold) R.font.markazi_b else R.font.markazi; Face.RUQAA -> if (bold) R.font.ruqaa_b else R.font.ruqaa
    }
    private val open = HashMap<Int, Typeface>()
    fun face(c: Context, f: Face, bold: Boolean): Typeface = of(f, bold).let { id -> open.getOrPut(id) { ResourcesCompat.getFont(c.applicationContext, id)!! } }
    /** الخطوط المشتركة بين المستند ومطابقة خط الورقة، فلا تُحمل مرتين في ملف التثبيت. */
    fun forPaper(c: Context): OwnFonts { val app = c.applicationContext; return OwnFonts { face, bold -> when (face) { 0 -> Face.AMIRI; 2 -> Face.CAIRO; 3 -> Face.ALMARAI; 4 -> Face.PLEX; 5 -> Face.MARKAZI; 15 -> Face.RUQAA; else -> null }?.let { app.resources.openRawResource(of(it, bold)).use { s -> s.readBytes() } } } }
    fun forDocument(c: Context): EditorFonts { val app = c.applicationContext; return EditorFonts("matn") { f, bold -> face(app, f ?: Face.AMIRI, bold) } }
}
