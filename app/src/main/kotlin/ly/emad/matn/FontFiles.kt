package ly.emad.matn

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import ly.emad.matn.editor.EditorFonts
import ly.emad.matn.model.Face

/** ملفات خطوط المستند. الملف يُفتح عند أول حرف يحتاجه، ثم يبقى مفتوحًا. */
object FontFiles {
    fun of(f: Face, bold: Boolean): Int = when (f) {
        Face.AMIRI -> if (bold) R.font.amiri_b else R.font.amiri; Face.PLEX -> if (bold) R.font.plex_b else R.font.plex; Face.CAIRO -> if (bold) R.font.cairo_b else R.font.cairo
        Face.ALMARAI -> if (bold) R.font.almarai_b else R.font.almarai; Face.MARKAZI -> if (bold) R.font.markazi_b else R.font.markazi; Face.RUQAA -> if (bold) R.font.ruqaa_b else R.font.ruqaa
    }
    private val open = HashMap<Int, Typeface>()
    fun face(c: Context, f: Face, bold: Boolean): Typeface = of(f, bold).let { id -> open.getOrPut(id) { ResourcesCompat.getFont(c.applicationContext, id)!! } }
    fun forDocument(c: Context): EditorFonts { val app = c.applicationContext; return EditorFonts("matn") { f, bold -> face(app, f ?: Face.AMIRI, bold) } }
}
