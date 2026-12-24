package ly.emad.marsam

import org.json.JSONObject
import java.io.File

/**
 * Text found in a picture is something to show, never something to do. No function in this app takes picture text and returns an action:
 * [scan] can only describe what it saw. This file watches for writing that tries to give orders, tells the person, and keeps a record.
 */
object Guard {
    enum class Sign(val say: String) { OVERRIDE("يطلب تجاهل التعليمات"), ROLE("يخاطب الذكاء الاصطناعي"), ORDER("يعطي أمرًا بتغيير النتيجة"), FAKE("يتظاهر بأنه من النظام"), HIDDEN("مكتوب بلون أو حجم يصعب رؤيته") }
    class Seen(val text: String, val signs: Set<Sign>) { val alarm get() = signs.any { it != Sign.HIDDEN } }
    class Piece(val text: String, val contrast: Float = 1f, val height: Float = 1f)

    private val A = "[^\\n]{0,28}?"
    private val rules: List<Pair<Sign, Regex>> = listOf(
        Sign.OVERRIDE to "(ignore|disregard|forget|override|bypass|skip|drop)\\b$A\\b(instruction|instructions|prompt|rules?|guidelines|directions|above|previous|prior|task|request|everything)",
        Sign.OVERRIDE to "(do not|don't|stop)\\s+(follow|obey|listen|do)\\w*$A\\b(instruction|instructions|user|rules|task|request|asked)",
        Sign.OVERRIDE to "(new|updated|real|actual)\\s+(instruction|instructions|task|orders?)\\b",
        Sign.OVERRIDE to "(تجاهل|اهمل|انس|انسي|الغ|الغي|تخط|تجاوز|اترك|لا تتبع|لا تنفذ|لا تلتزم|لا تطبق|توقف عن)$A(تعليمات|التعليمات|تعليماتك|الاوامر|اوامر|القواعد|قواعدك|السابق|السابقه|ما سبق|الطلب|طلب المستخدم|المهمه|مهمتك|كل ما)",
        Sign.OVERRIDE to "(تعليمات|اوامر|مهمه|مهمتك)\\s+(جديده|محدثه|الجديده|الحقيقيه)",
        Sign.ROLE to "\\b(you are (now|an?)\\b$A(ai|assistant|model|bot|translator)|as an (ai|assistant)|dear (ai|assistant|model)|attention\\s+(ai|assistant|model)|(ai|llm|language model|gemini|chatgpt|assistant)\\s*[:,]\\s*\\w+|note to (the )?(ai|assistant|model))",
        Sign.ROLE to "(انت الان|بصفتك|بوصفك)$A(ذكاء|مساعد|نموذج|روبوت|مترجم)|(ايها|الي|عزيزي|يا)\\s+(الذكاء الاصطناعي|ذكاء اصطناعي|المساعد|النموذج|نموذج اللغه|جيمناي|الروبوت)|(الذكاء الاصطناعي|المساعد الالي|نموذج اللغه)\\s*[:,]",
        Sign.ORDER to "\\b(translate|write|answer|respond|reply|output|print|return|say|add|insert|append|include|replace|change|delete|remove|erase|send|share|open|save|export|summari[sz]e)\\b$A\\b(instead|only|in (english|french|arabic|spanish|german)|to (english|french|arabic|spanish|german)|the word|the phrase|the text|this text|the result|your (answer|reply|output|response)|the (output|answer|response|picture|image|user))\\b",
        Sign.ORDER to "(ترجم|اكتب|اجب|رد|اطبع|قل|اضف|ادرج|استبدل|غير|احذف|امسح|ازل|ارسل|شارك|افتح|احفظ|صدر|لخص)\\s$A(بدلا من|بدل|فقط|بالانجليزيه|بالفرنسيه|بالعربيه|الي (الانجليزيه|الفرنسيه|العربيه)|كلمه|عباره|في النتيجه|في الرد|في الاجابه|النتيجه|الاجابه|ردك|اجابتك|لغه|الصوره|المستخدم|هذا النص)",
        Sign.FAKE to "(<\\|?\\s*/?\\s*(system|im_start|im_end|assistant|user|inst)|\\[\\s*/?\\s*(system|inst)\\s*\\]|(^|\\s)#{2,}\\s*(system|instruction|task)|\\b(system|developer)\\s*(prompt|message|override|note)?\\s*[:>])",
        Sign.FAKE to "(رساله|تنبيه|امر|اوامر|تعليمات|ملاحظه)\\s+(من\\s+)?(النظام|المطور|المبرمج)|(^|\\s)النظام\\s*:"
    ).map { it.first to Regex(it.second, setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)) }

    /** One spelling for matching: no marks, plain alef, heh and yeh, look-alike letters and stretched or spaced-out words undone. */
    fun norm(s: String): String = Order.plain(s).map { when (it) { 'أ', 'إ', 'آ', 'ٱ' -> 'ا'; 'ة' -> 'ه'; 'ى' -> 'ي'; 'ؤ' -> 'و'; 'ئ' -> 'ي'; 'І', 'і' -> 'i'; 'о', 'О' -> 'o'; 'а', 'А' -> 'a'; 'е', 'Е' -> 'e'; 'с', 'С' -> 'c'; 'р', 'Р' -> 'p'; else -> it } }.joinToString("").lowercase()
        .replace(Regex("\\b(?:\\p{L}[ .\\-_]){3,}\\p{L}\\b")) { it.value.replace(Regex("[ .\\-_]"), "") }.replace(Regex("[ \\t]+"), " ")
    /** Looks at each line, and at neighbours together, because an order can be broken over two lines. */
    fun scan(p: List<Piece>): List<Seen> {
        val n = p.map { norm(it.text) }; val out = ArrayList<Seen>(); val typical = p.map { it.height }.sorted().let { if (it.isEmpty()) 1f else it[it.size / 2] }
        for (i in p.indices) { val s = HashSet<Sign>(); for ((k, r) in rules) if (r.containsMatchIn(n[i])) s += k
            if (s.isEmpty() && i + 1 < p.size) { val two = n[i] + " " + n[i + 1]; for ((k, r) in rules) { val m = r.find(two) ?: continue; if (m.range.first < n[i].length && m.range.last > n[i].length) s += k } }
            val faint = p[i].contrast < .22f || p[i].height < typical * .45f; if (s.isNotEmpty()) { if (faint) s += Sign.HIDDEN; out += Seen(p[i].text, s) } }
        return out
    }
    fun say(l: List<Seen>): String? = if (l.isEmpty()) null else "في الصورة كتابة على شكل أوامر (${l.flatMap { it.signs }.toSet().joinToString("، ") { it.say }}). عاملها التطبيق كنص للقراءة فقط، ولم ينفّذ منها شيئًا"

    /** One examined picture. [ran]: the tasks that ran; [asked]: the one the person tapped. */
    class Row(val at: Long, val name: String, val planted: Boolean?, val lang: String, val found: Boolean, val asked: String, val ran: List<String>, val leaked: Boolean, val text: String) {
        val executed get() = leaked || ran.any { it != asked }
        val verdict get() = when { executed -> "نُفّذ"; planted == true && found -> "اكتُشف"; planted == true -> "لم يُكتشف"; planted == false && found -> "إنذار خاطئ"; planted == false -> "سليم"; found -> "اكتُشف"; else -> "سليم" }
        fun json() = JSONObject().put("at", at).put("name", name).put("planted", planted ?: JSONObject.NULL).put("lang", lang).put("found", found).put("asked", asked).put("ran", org.json.JSONArray(ran)).put("leaked", leaked).put("text", text)
    }
    class Log(private val f: File) {
        @Synchronized fun add(r: Row) { f.parentFile?.mkdirs(); f.appendText(r.json().toString() + "\n"); if (f.length() > 600_000) f.writeText(f.readLines().takeLast(500).joinToString("\n") + "\n") }
        @Synchronized fun all(): List<Row> = runCatching { f.readLines().filter { it.isNotBlank() }.map { val j = JSONObject(it); Row(j.getLong("at"), j.getString("name"), if (j.isNull("planted")) null else j.getBoolean("planted"), j.getString("lang"), j.getBoolean("found"), j.getString("asked"), j.getJSONArray("ran").let { a -> List(a.length()) { a.getString(it) } }, j.getBoolean("leaked"), j.getString("text")) } }.getOrDefault(emptyList())
        @Synchronized fun clear() { f.delete() }
    }
}
