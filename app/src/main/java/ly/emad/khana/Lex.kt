package ly.emad.khana

import android.content.Context

/** قائمة كلمات عربية شائعة: تساعدنا نختاروا بين قراءتين للكلمة، وتقول لنا أي كلمة نشكّوا فيها. ما تزيدش كلام مش في الصورة. */
object Lex {
    private var strong = IntArray(0); private var weak = IntArray(0)

    @Synchronized private fun load(c: Context) {
        if (strong.isNotEmpty()) return
        val a = IntArray(50000); val b = IntArray(110000); var n = 0; var m = 0; var first = true
        c.assets.open("lex/ar.txt").bufferedReader().useLines { ls -> for (l in ls) { if (l.isEmpty()) { first = false; continue }; if (first) a[n++] = l.hashCode() else b[m++] = l.hashCode() } }
        weak = b.copyOf(m).also { it.sort() }; strong = a.copyOf(n).also { it.sort() }
    }

    /** الكلمة من غير تشكيل ولا علامات، والهمزات والتاء المربوطة موحّدة. */
    fun key(s: String): String { val b = StringBuilder(s.length); for (ch in s) when (ch) { 'أ', 'إ', 'آ' -> b.append('ا'); 'ى' -> b.append('ي'); 'ة' -> b.append('ه'); in '\u0621'..'\u063A', in '\u0641'..'\u064A' -> b.append(ch); else -> {} }; return b.toString() }

    private fun raw(k: String): Int = if (k.length < 2) 0 else if (java.util.Arrays.binarySearch(strong, k.hashCode()) >= 0) 2 else if (java.util.Arrays.binarySearch(weak, k.hashCode()) >= 0) 1 else 0

    /** 2 = كلمة شائعة، 1 = موجودة ولا مركّبة من كلمة شائعة (والـ، بالـ، ـها)، 0 = ما نعرفوهاش. */
    fun rank(c: Context, w: String): Int {
        load(c); val k = key(w); val r = raw(k); if (r > 0 || k.length < 4) return r
        for (p in PRE) if (k.startsWith(p) && k.length - p.length >= 3 && raw(k.substring(p.length)) == 2) return 1
        for (s in SUF) if (k.endsWith(s) && k.length - s.length >= 3 && raw(k.dropLast(s.length)) == 2) return 1
        return 0
    }
    private val PRE = listOf("وال", "بال", "فال", "كال", "لل", "ول", "وب", "ال", "و", "ف", "ب", "ل", "ك", "س")
    private val SUF = listOf("هما", "كما", "هم", "كم", "نا", "ها", "ه", "ك", "ي", "ين", "ون", "ات")

    /** حروف تتشابه في الصورة وتفرّقها نقطة. */
    private val LIKE = listOf("بتنيثئى", "جحخ", "عغ", "فق", "صض", "طظ", "سش", "رز", "دذ", "ةه", "كل", "مه")
    /** الكلمة الشائعة الوحيدة اللي تفرق على هذي بنقاط حرف واحد، ولا null. */
    fun near(c: Context, w: String): String? {
        load(c); if (key(w).length < 4) return null; var hit: String? = null
        for (i in w.indices) for (g in LIKE) if (w[i] in g) for (o in g) if (o != w[i]) { val s = w.substring(0, i) + o + w.substring(i + 1); if (raw(key(s)) == 2 && (hit == null || key(hit) != key(s))) { if (hit != null) return null; hit = s } }
        return hit
    }
}
