package ly.emad.matn.paper

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

/** كلمة قُرئت من الورقة. [p] ثماني إحداثيات: الحدّان بينها وبين جارتيها، ثم أول الحبر وآخره. */
@Serializable data class ReadWord(@SerialName("t") val text: String, @SerialName("s") val sure: Float, val p: List<Float>)
@Serializable data class ReadLine(val q: List<Float>, val inv: Boolean = false, @SerialName("w") val words: List<ReadWord>) {
    val height get() = kotlin.math.hypot(q[6] - q[0], q[7] - q[1])
    /** من بداية السطر كما يُقرأ: العربي من اليمين. */
    val order: List<Int> get() = words.indices.toList().let { if (Letters.ltr(words.map { w -> w.text })) it.sortedBy { i -> words[i].p[4] } else it.sortedByDescending { i -> words[i].p[4] } }
}
/** تغيير كلمة فوق الصورة. نص فارغ يعني حذفها. الأربعة الباقية درجات الضبط اليدوي. */
@Serializable data class Change(@SerialName("t") val text: String, val weight: Int = 0, val ink: Int = 0, val size: Int = 0, val up: Int = 0) { val tuned get() = weight != 0 || ink != 0 || size != 0 || up != 0 }
@Serializable data class DoneWord(val word: Int, val box: List<Int>, val face: Int, val fit: Float, val own: Boolean, /** رمز الخط. فارغ في ورقة عُدّلت قبل 0.4.2، فيُعرف من [face]. */ val font: String = "")
/** خط كلمة كما عُرف من الورقة. [font] رمز عائلته، و[fit] فرقه عن حروفها: الأصغر أقرب. */
data class PaperFont(val font: String, val bold: Boolean, val fit: Float) { val matched get() = fit < MATCH; companion object { const val MATCH = .125f } }
/** سطر بعد التغيير: صورة صغيرة توضع فوق الورقة. [shift] كم تحركت كل كلمة نحو نهاية السطر. */
@Serializable data class LinePatch(val x: Int, val y: Int, val w: Int, val h: Int, val shift: List<Float>, val done: List<DoneWord>, val rev: Int = 0)
/** وصف سطر للمستند النظيف. */
@Serializable data class LineLook(val i: Int, val y: Float, val x0: Float, val x1: Float, val h: Float, val pt: Float, val bold: Boolean, val mid: Boolean, val ink: List<Int>, val bg: List<Int>, val inv: Boolean, val t: Int)
@Serializable data class Structure(val lines: List<LineLook> = emptyList(), val left: Float = 0f, val right: Float = 0f, val w: Int = 1, val h: Int = 1, val body: Float = 12f, val tables: List<List<Int>> = emptyList(), val family: Int = 0)

enum class Flaw { DARK, BLURRED, FAR }
/** صفحة واحدة من الورقة بكل ما عُمل فيها. الصور في ملفات بجانبها، والصورة الأصلية لا تتغيّر أبدًا. */
@Serializable data class PageState(
    val n: Int, val srcW: Int = 0, val srcH: Int = 0,
    /** زوايا الورقة كنسبة من الصورة: أعلى اليسار ثم مع عقارب الساعة. */
    val quad: List<Float> = FULL, val found: Boolean = false, val placed: Boolean = false, val turn: Int = 0, val flaws: List<Flaw> = emptyList(),
    val lines: List<ReadLine>? = null, val structure: Structure? = null, val guard: String? = null,
    val changes: Map<Int, Map<Int, Change>> = emptyMap(), val patches: Map<Int, LinePatch> = emptyMap(),
    /** تصحيح القراءة للمستند النظيف، والكلمات التي راجعها المستخدم. لا علاقة لهما بالصورة. */
    val fixes: Map<String, String> = emptyMap(), val reviewed: Set<String> = emptySet(),
) {
    val changed get() = changes.values.sumOf { it.size }
    fun textOf(l: Int, w: Int) = changes[l]?.get(w)?.text ?: lines!![l].words[w].text
    fun cleanText(l: Int, w: Int) = fixes["$l:$w"] ?: lines!![l].words[w].text
    /** الكلمات التي لم يتأكد منها القارئ ولم تُراجع بعد، بترتيب الصفحة. */
    fun doubts(): List<Pair<Int, Int>> = lines.orEmpty().withIndex().sortedBy { it.value.q[1] + it.value.q[5] }.flatMap { (l, x) -> x.order.filter { w -> "$l:$w" !in reviewed && Letters.doubtful(x.words[w]) }.map { l to it } }
    /** يُختم التعديل فوق الصورة على هذه الورقة بعلامته ما دام فيها تغيير. */
    val marked get() = patches.values.any { it.done.isNotEmpty() }
    fun words() = lines.orEmpty().sumOf { it.words.size }
    companion object { val FULL = listOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f) }
}
@Serializable data class PaperState(val pages: Int = 0, val order: List<Int> = emptyList(), val version: Int = 1,
    /** آخر صفحة عمل عليها، وهل اختار التعديل فوق الصورة. */
    val at: Int = 0, val editing: Boolean = false)
val PaperJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

object Letters {
    private fun arabic(c: Char) = c in '\u0600'..'\u06FF' || c in '\uFB50'..'\uFEFF'
    fun latin(t: String) = t.none { it in '\u0600'..'\u06FF' }
    fun number(t: String) = t.any { it.isDigit() } && t.all { it.isDigit() || it in ".,:/%-٫٬٪" }
    fun ltr(words: List<String>) = words.all { latin(it) } && words.any { w -> w.any { it.isLetter() } }
    /** الرقم يُعلَّم عند أقل شك: القياس كشف به 64 من 67 رقمًا قُرئت خطأ. */
    fun doubtful(w: ReadWord) = w.sure < if (w.text.any { it.isDigit() }) .95f else .9f
    /** اسم خط المطابقة كما يُعرض. */
    val faces = listOf("أميري", "نسخ", "القاهرة", "المراعي", "بلكس", "مركزي", "تجوال", "كوفي", "شهرزاد", "ريدكس", "المسيري", "تشانغا", "الإسكندرية", "ليمونادا", "ريم كوفي", "رقعة", "هرمتان", "روبيك", "زين", "لطيف", "وزير", "كوفام", "استعداد", "مدى", "ميرزا", "بالو")
}

/**
 * أوراق لا يُفتح فيها التعديل فوق الصورة: الهوية والجواز والرخصة والشهادة والصك. يعرفها من كلامها، وقد يخطئ في الحالتين.
 * المستند النظيف يبقى متاحًا لأنه لا يشبه الأصل ولا يُستعمل مكانه.
 */
object Guard {
    enum class Kind { IDENTITY, CERTIFICATE, CHEQUE }
    private fun norm(s: String) = s.map { when (it) { 'أ', 'إ', 'آ', 'ٱ' -> 'ا'; 'ى' -> 'ي'; 'ة' -> 'ه'; else -> it } }.filter { it !in '\u064B'..'\u0652' && it != 'ـ' }.joinToString("").lowercase()
    private val identity = listOf("جواز سفر", "بطاقه شخصيه", "البطاقه الشخصيه", "بطاقه هويه", "بطاقه الهويه", "بطاقه اثبات", "الرقم الوطني", "رخصه قياده", "رخصه القياده", "رخصه سوق", "passport", "identity card", "id card", "driving licence", "driving license", "driver license", "national id", "residence permit", "اقامه مؤقته", "كتيب عائله", "كتيب العائله")
    private val cheque = listOf("ادفعوا لامر", "ادفعوا بموجب", "ادفعوا لحامله", "صك مصدق", "شيك مصدق", "pay to the order", "pay against this cheque")
    private val certificate = listOf("شهاده ميلاد", "شهاده الميلاد", "شهاده وفاه", "شهاده زواج", "عقد زواج", "عقد قران", "وثيقه طلاق", "شهاده تخرج", "شهاده التخرج", "شهاده جامعيه", "شهاده خبره", "شهاده تقدير", "شهاده شكر", "شهاده اتمام", "شهاده حضور", "شهاده الوضع العائلي", "شهاده اقامه", "شهاده صحيه", "شهاده سلبيه", "الحاله الجنائيه", "تشهد الجامعه", "تشهد الكليه", "certificate of", "this is to certify", "diploma", "birth certificate")
    /** عبارات لا تأتي إلا في وثيقة من السجل المدني أو ما يشبهها، ولو ظهر جزء منها فقط في الصورة. */
    private val parts = listOf("السجل المدني", "الاحوال المدنيه", "اسم المتوفي", "اسم المتوفاه", "تاريخ الوفاه", "سبب الوفاه", "مكان الوفاه", "شهاده بوفاه", "رقم شهاده", "واقعه وفاه", "واقعه ميلاد", "قيد الوفيات", "سجل الوفيات", "سجل المواليد", "صوره قيد", "علم وخبر", "death certificate", "marriage certificate", "civil registry", "date of death")
    /** خانات تأتي في الوثائق وفي غيرها: ثلاث منها معًا تكفي للقفل. */
    private val fields = listOf("تاريخ الميلاد", "مكان الميلاد", "محل الميلاد", "اسم الام", "اسم الاب", "الجنسيه", "فصيله الدم", "رقم القيد", "رقم الجواز", "تاريخ الاصدار", "تاريخ الانتهاء", "جهه الاصدار", "مكان الاصدار", "رقم التسجيل", "ختم الجهه", "المعدل العام", "التقدير العام", "عميد الكليه", "مسجل الكليه", "date of birth", "place of birth", "nationality", "date of issue", "date of expiry")
    private val money = listOf("رقم الصك", "رقم الشيك", "المسحوب عليه", "الساحب", "المستفيد", "مبلغا وقدره", "مبلغ وقدره")
    /** العبارة موجودة، ولو التصقت كلماتها أو افترقت أو أخطأ القارئ في حرف واحد من عبارة طويلة. */
    private fun has(text: String, tight: String, p: String): Boolean { if (p in text) return true; val q = p.replace(" ", ""); if (q.length < 7) return false; if (q in tight) return true; if (q.length < 9) return false
        for (i in 0..tight.length - q.length + 1) { if (i >= tight.length || tight[i] != q[0]) continue; var j = 0; while (j < q.length && i + j < tight.length && tight[i + j] == q[j]) j++; val a = i + j; for ((s, t) in listOf(1 to 1, 1 to 0, 0 to 1)) if (tight.regionMatches(a + s, q, j + t, q.length - j - t) && j + t <= q.length) return true }; return false }
    fun check(lines: List<String>): Kind? {
        val all = lines.map(::norm).map { it.replace(Regex("\\s+"), " ") }; val text = all.joinToString("\n")
        // عنوان انقسم إلى قطعتين: يُجمع السطر مع جاره بالترتيبين
        val tight = (all.map { it.filter(Char::isLetter) } + all.zipWithNext().flatMap { (a, b) -> listOf(a + b, b + a) }.map { it.filter(Char::isLetter) }).joinToString("\n")
        fun any(l: List<String>) = l.any { has(text, tight, it) }
        fun count(l: List<String>) = l.count { it in text }
        if (any(identity) || lines.any { l -> l.count { it == '<' } >= 5 }) return Kind.IDENTITY
        if (any(cheque) || count(money) >= 2) return Kind.CHEQUE
        if (any(certificate) || any(parts) || count(fields) >= 3 || all.any { l -> l.trim() in setOf("شهاده", "certificate", "الشهاده") }) return Kind.CERTIFICATE
        return null
    }
    /** من الورقة كما قُرئت، لا كما غيّرها المستخدم. */
    fun of(lines: List<ReadLine>): Kind? = check(CleanDoc.plain(PageState(1, lines = lines)))
}

/** مكان كلمة على الورقة بعد التغييرات التي في سطرها، لِلَمسها ولتحديدها. */
class Spot(val line: Int, val word: Int, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val changed: Boolean)
fun PageState.spots(): List<Spot> = lines.orEmpty().flatMapIndexed { l, line ->
    val patch = patches[l]; val done = patch?.done?.associateBy { it.word }.orEmpty(); val h = line.height; val ux = (line.q[2] - line.q[0]); val uy = (line.q[3] - line.q[1]); val n = kotlin.math.hypot(ux, uy).coerceAtLeast(1f)
    line.words.mapIndexed { w, x -> done[w]?.let { d -> Spot(l, w, d.box[0].toFloat(), d.box[1].toFloat(), d.box[2].toFloat(), d.box[3].toFloat(), true) } ?: run { val s = patch?.shift?.getOrNull(w) ?: 0f; val dx = -s * ux / n; val dy = -s * uy / n; val cy = (x.p[5] + x.p[7]) / 2; val tilt = abs(x.p[5] - x.p[7]) / 2; Spot(l, w, x.p[4] + dx, cy - h * .40f - tilt + dy, x.p[6] + dx, cy + h * .40f + tilt + dy, false) } }
}
