package ly.emad.docslab
/** نصوص تجربة مصنوعة. */
object Gen {
    private val A = ("اجتمعت لجنة المتابعة صباح اليوم في مقر الإدارة وناقشت خطة العمل للربع القادم وأقرت توزيع المهام على الأقسام بحيث يلتزم كل قسم بتسليم تقريره في موعده المحدد " +
        "وأكد الحاضرون أهمية مراجعة البيانات قبل اعتمادها وضرورة حفظ نسخة احتياطية من كل مستند كما اتفقوا على أن يكون التواصل عبر البريد الرسمي وأن تُرفق الجداول والصور مع كل تقرير " +
        "أما الملاحظات الواردة من الفروع فتُجمع في ملف واحد ثم تُعرض في الاجتماع التالي").split(" ")
    private val X = listOf("Android", "PDF", "2026/12/24", "report v2.1", "(12.5%)", "email", "A4")
    fun par(seed: Int, words: Int = 34): String { val r = java.util.Random(seed.toLong()); val s = r.nextInt(A.size); return buildString { for (i in 0 until words) { if (i > 0) append(' '); append(if (r.nextInt(14) == 0) X[r.nextInt(X.size)] else A[(s + i) % A.size]) }; append('.') } }
    fun pages(n: Int): List<String> = List(n * 9) { par(it) }
}
