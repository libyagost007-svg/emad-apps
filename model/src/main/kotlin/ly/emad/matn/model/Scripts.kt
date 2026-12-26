package ly.emad.matn.model

/**
 * يقسم الفقرة إلى مقاطع عربية وأخرى لاتينية، ليأخذ كل قسم خطه. الأرقام والمسافات والعلامات بلا لغة، فتتبع الحرف الذي قبلها،
 * وما في أول الفقرة يتبع أول حرف بعده: «87% في report v2.1» رقمها الأول عربي والثاني لاتيني.
 */
class Scripts private constructor(private val latin: BooleanArray) {
    fun isLatin(at: Int) = latin[at]
    fun forEach(a: Int, b: Int, f: (Int, Int, Boolean) -> Unit) { var i = a; while (i < b) { var k = i + 1; while (k < b && latin[k] == latin[i]) k++; f(i, k, latin[i]); i = k } }
    companion object {
        /** 1 عربي، 2 لاتيني أو يوناني أو سيريلي، 0 بلا لغة. */
        fun kind(c: Char): Int { val n = c.code; return when {
            n < 0x41 -> 0
            n <= 0x5A || n in 0x61..0x7A -> 2
            n < 0xAA -> 0
            n == 0xAA || n == 0xB5 || n == 0xBA || n in 0xC0..0x2AF && n != 0xD7 && n != 0xF7 || n in 0x370..0x52F || n in 0x1E00..0x1FFF -> 2
            n in 0x660..0x669 || n in 0x6F0..0x6F9 || n == 0x60C || n == 0x61B || n == 0x61F || n == 0x640 || n in 0x66A..0x66C || n == 0x6D4 -> 1
            n in 0x600..0x6FF || n in 0x750..0x77F || n in 0x870..0x8FF || n in 0xFB50..0xFDFF || n in 0xFE70..0xFEFC -> 1
            else -> 0
        } }
        fun of(t: CharSequence): Scripts {
            val n = t.length; val out = BooleanArray(n); var last = 0; var first = -1
            for (i in 0 until n) { val k = kind(t[i]); if (k != 0) { if (last == 0) first = i; last = k }; out[i] = last == 2 }
            if (first > 0 && out[first]) out.fill(true, 0, first)
            return Scripts(out)
        }
    }
}
