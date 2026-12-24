package ly.emad.matn.model

import java.text.Collator
import java.util.Locale

/** ترتيب القائمة. الأسماء بترتيب الحروف العربية ثم اللاتينية، والتساوي يُحسم بالأحدث. */
object DocumentList {
    fun sorted(all: List<Document>, sort: Sort): List<Document> {
        val c: Comparator<Document> = when (sort.by) {
            SortBy.UPDATED -> compareBy { it.updatedAt }
            SortBy.CREATED -> compareBy { it.createdAt }
            SortBy.NAME -> { val col = Collator.getInstance(Locale("ar")).apply { strength = Collator.SECONDARY }
                val keys = all.associate { it.id to col.getCollationKey(it.title.trim()) }
                Comparator { a, b -> keys.getValue(a.id).compareTo(keys.getValue(b.id)) } }
        }
        val d = if (sort.descending) c.reversed() else c
        return all.sortedWith(d.thenByDescending { it.updatedAt }.thenByDescending { it.id })
    }
    /** الأيام الباقية قبل الحذف النهائي. */
    fun daysLeft(trashedAt: Long, now: Long): Int = (Limits.TRASH_DAYS - ((now - trashedAt).coerceAtLeast(0) / DAY).toInt()).coerceAtLeast(0)
    /** ما حُذف قبل هذا الوقت يُمسح نهائيًا. يُحسب من آخر فتح للتطبيق، حتى لا يمسح شيئًا إذا قفز تاريخ الهاتف خطأً. */
    fun purgeBefore(now: Long, lastOpen: Long): Long = minOf(now, lastOpen) - Limits.TRASH_DAYS * DAY
    const val DAY = 86_400_000L
}
