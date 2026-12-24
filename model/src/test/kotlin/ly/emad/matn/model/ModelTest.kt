package ly.emad.matn.model

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ModelTest {
    @Test fun searchKeysIgnoreHamzaMarksAndDigits() {
        assertEquals(Arabic.key("احمد"), Arabic.key("أَحْمَد")); assertEquals(Arabic.key("مراجعه"), Arabic.key("مُراجعة"))
        assertEquals("2026", Arabic.key("٢٠٢٦")); assertEquals("على".let(Arabic::key), Arabic.key("علي")); assertEquals("report v2", Arabic.key("Report V2"))
        assertEquals(listOf("تقرير", "sara"), Arabic.words("  تقرير   Sara تقرير "))
        assertTrue(Arabic.words("ًٌ ـ").isEmpty())
    }
    @Test fun foldedMapPointsAtTheOriginal() {
        val s = "قال: مُـراجعةُ الأمر"; val f = Arabic.folded(s); val i = f.text.indexOf("مراجعه"); assertTrue(i >= 0); assertEquals('م', s[f.map[i]]); assertEquals('ة', s[f.map[i + 5]])
    }
    @Test fun snippetMarksTheWord() {
        val long = "كلام ".repeat(60) + "وصلت المُراجَعَة النهائية للأحمد" + " ثم كلام".repeat(60)
        val s = Snippet.of(long, Arabic.words("مراجعه")); assertTrue(s.text.startsWith("… ")); assertTrue(s.text.endsWith("…"))
        assertEquals("مُراجَعَة", s.text.substring(s.marks[0].first, s.marks[0].last + 1)); assertTrue(s.text.length < 100)
        assertEquals(Snippet("قصير", emptyList()), Snippet.of("قصير", listOf("غائب"))); assertEquals("", Snippet.of("", listOf("x")).text)
    }
    @Test fun counts() {
        assertEquals(0, Counter.words("")); assertEquals(0, Counter.words(" - … ")); assertEquals(4, Counter.words("بلغت النسبة 87.5% report\n"))
        assertEquals(3, Counter.chars("أب\n😀")); assertEquals(5, Counter.chars("مَتن\n".trimEnd()+" "))
    }
    @Test fun titles() {
        assertEquals("تقرير المتابعة", Titles.from("  تقرير   المتابعة ")); val t = Titles.from("كلمة طويلة ".repeat(20)); assertTrue(t.length in 20..60); assertFalse(t.endsWith(" "))
        assertEquals("سطر أول ثان", Titles.typed("سطر أول\r\nثان ")); assertEquals(Limits.TITLE_CHARS, Titles.typed("ا".repeat(500)).length)
        assertEquals("a b c", Titles.fileName("a/b:c", "x")); assertEquals("مستند", Titles.fileName(" ... ", "مستند")); assertTrue(Titles.fileName("خطة".repeat(200), "x").toByteArray().size <= 180)
        for (n in 1..130) { val e = Titles.typed("a".repeat(n % 3) + "😀".repeat(n)); assertFalse(Clean.needed(e)); assertFalse(Clean.needed(Titles.from("a".repeat(n % 2) + "😀".repeat(n)))); assertFalse(Clean.needed(Titles.fileName("😀".repeat(n), "x"))) }
    }
    @Test fun cleaning() {
        assertEquals("a\nb\nc\nd\ne", Clean.text("a\r\nb\rc\u2028d\u2029e")); assertEquals("ab😀", Clean.text("a\u0000b\uD83D😀\uDE00".replace("\uD83D😀\uDE00", "😀\uDE00")))
        val ok = "نص\tعادي\nEnglish 😀"; assertSame(ok, Clean.text(ok)); assertEquals("x", Clean.text("\uD800x\uDC00"))
    }
    @Test fun positionsStayInOrder() {
        val r = Random(5); val list = ArrayList<Long>(); var renumbered = 0
        repeat(4000) {
            if (list.size > 3 && r.nextInt(4) == 0) list.removeAt(r.nextInt(list.size)) else { val at = if (r.nextBoolean()) list.size / 2 else r.nextInt(list.size + 1); repeat(1 + r.nextInt(3)) { list.add(at, Positions.NEW) } }
            val a = list.toLongArray(); if (Positions.fill(a)) renumbered++; for (i in 1 until a.size) assertTrue(a[i] > a[i - 1]); for (i in a.indices) list[i] = a[i]
        }
        assertTrue("never ran out of room", renumbered > 0)
    }
    private fun d(id: Long, t: String, u: Long, c: Long = u) = Document(id, t, false, "", c, u, false, null, 0, 0, 0)
    @Test fun sorting() {
        val all = listOf(d(1, "تقرير", 10, 30), d(2, "أحمد", 20, 20), d(3, "Bank", 30, 10), d(4, "أحمد", 25, 5))
        assertEquals(listOf(3L, 4, 2, 1), DocumentList.sorted(all, Sort()).map { it.id }); assertEquals(listOf(1L, 2, 3, 4), DocumentList.sorted(all, Sort(SortBy.CREATED)).map { it.id })
        val n = DocumentList.sorted(all, Sort(SortBy.NAME, false)).map { it.id }; assertTrue(n.indexOf(4L) < n.indexOf(2L)); assertTrue(n.indexOf(2L) < n.indexOf(1L))
    }
    @Test fun trashWaitsThirtyDaysAndSurvivesAWrongDate() {
        val day = DocumentList.DAY; val now = 400 * day
        assertEquals(30, DocumentList.daysLeft(now, now)); assertEquals(24, DocumentList.daysLeft(now - 6 * day, now)); assertEquals(0, DocumentList.daysLeft(now - 60 * day, now)); assertEquals(30, DocumentList.daysLeft(now + 5 * day, now))
        assertTrue(now - 2 * day > DocumentList.purgeBefore(now + 365 * day, now))       // قفز التاريخ سنة: لا يُمسح شيء
        assertTrue(now - 31 * day < DocumentList.purgeBefore(now, now))
    }
}
