package ly.emad.matn.model

/** بيانات المستند كما تظهر في القائمة، من غير نصه. */
data class Document(
    val id: Long,
    val title: String,
    /** العنوان مأخوذ من أول سطر، حتى يسمّي المستخدم المستند بنفسه. */
    val autoTitle: Boolean,
    val preview: String,
    val createdAt: Long,
    val updatedAt: Long,
    val favorite: Boolean,
    val trashedAt: Long?,
    val words: Int,
    val chars: Int,
    val cursor: Int,
    /** ورقة مصوّرة: صورها في مجلدها، ونصها هنا للبحث فقط. */
    val paper: Boolean = false,
)

/**
 * فقرة محفوظة. [position] ترتيبها داخل المستند بفراغات بين الأرقام، حتى لا يُعاد ترقيم الكل عند إدراج فقرة.
 * [joined] تعني أنها تكملة لما قبلها من غير سطر جديد (الفقرة الطويلة جدًا تُقسم للسرعة، ونصها لا يتغيّر).
 */
data class Block(val id: Long, val position: Long, val text: String, val joined: Boolean = false, val style: ParaStyle = ParaStyle.PLAIN,
    /** تنسيق الحروف، بطول النص أو أطول منه بواحد: الأخير لعلامة السطر الجديد. */
    val runs: Runs = Runs.of(text.length))

/** ما تغيّر في المستند منذ آخر حفظ ناجح، ولا شيء غيره. */
data class DocumentChange(
    val docId: Long,
    val revision: Long,
    val upserts: List<Block>,
    val removed: List<Long>,
    val title: String,
    val preview: String,
    val words: Int,
    val chars: Int,
    val cursor: Int,
    /** أول حفظ لمستند جديد. من غيرها لا يعود مستند حُذف وهو مفتوح. */
    val create: Boolean,
    val paper: Boolean = false,
    /** صفوف سجل التغييرات التي لم تُحفظ بعد. تُحفظ مع النص في عملية واحدة. */
    val trail: List<TrailEntry> = emptyList(),
    /** علامة آخر ما أُخذ من السجل، ليُعرف بعد الحفظ ما حُفظ منه. */
    val trailAt: Long = 0,
)

enum class SortBy { UPDATED, CREATED, NAME }
data class Sort(val by: SortBy = SortBy.UPDATED, val descending: Boolean = true)

sealed interface SaveState {
    data object Saved : SaveState
    data object Saving : SaveState
    data class Failed(val reason: SaveError) : SaveState
}
enum class SaveError { NO_SPACE, OTHER }

object Limits {
    /** أكبر مستند، بالحروف. */
    const val DOCUMENT_CHARS = 3_000_000
    const val TITLE_CHARS = 120
    const val TRASH_DAYS = 30
}
