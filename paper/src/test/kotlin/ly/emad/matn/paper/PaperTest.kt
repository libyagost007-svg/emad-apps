package ly.emad.matn.paper

import ly.emad.matn.model.Align
import ly.emad.matn.model.Look
import ly.emad.matn.model.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ورق مصنوع بالكلام والأرقام فقط. */
class PaperTest {
    private fun line(y: Float, right: Float, vararg w: String, sure: Float = 1f): ReadLine { var x = right; val l = w.map { t -> val a = x; x -= t.length * 20f; ReadWord(t, sure, listOf(x - 5, y, a + 5, y, x, y, a, y)).also { x -= 10 } }; return ReadLine(listOf(x, y - 20, right, y - 20, right, y + 20, x, y + 20), words = l.reversed()) }
    private fun look(i: Int, l: ReadLine, pt: Float = 14f, bold: Boolean = false, mid: Boolean = false, t: Int = -1) = LineLook(i, l.q[1] + 20, l.q[0], l.q[2], 40f, pt, bold, mid, listOf(20, 20, 24), listOf(255, 255, 255), false, t)
    private fun page(vararg l: ReadLine, looks: List<LineLook> = l.mapIndexed { i, x -> look(i, x) }) = PageState(1, lines = l.toList(), structure = Structure(looks, looks.minOf { it.x0 }, looks.maxOf { it.x1 }, 1000, 1400, 14f))
    private fun blocks(p: PageState): List<ly.emad.matn.model.Block> { var n = 0L; return CleanDoc.blocks(p, { ++n }) }

    @Test fun a_words_come_in_reading_order() { val p = page(line(100f, 900f, "بلغت", "نسبة", "87.5%", "اليوم")); assertEquals("بلغت نسبة 87.5% اليوم", blocks(p).single().text); assertEquals(listOf("بلغت نسبة 87.5% اليوم"), CleanDoc.plain(p)) }
    @Test fun b_english_line_reads_from_the_left() { val w = listOf("Sara", "will", "send").mapIndexed { i, t -> val x = 100f + i * 120; ReadWord(t, 1f, listOf(x, 100f, x + 110, 100f, x, 100f, x + 100, 100f)) }; val l = ReadLine(listOf(100f, 80f, 460f, 80f, 460f, 120f, 100f, 120f), words = w); assertEquals("Sara will send", blocks(page(l)).single().text) }
    @Test fun c_a_long_line_goes_on_in_the_next() {
        val a = line(100f, 900f, "اجتمعت", "لجنة", "المتابعة", "صباح", "اليوم", "وناقشت"); val b = line(180f, 900f, "خطة", "العمل"); val c = line(260f, 900f, "فقرة", "أخرى")
        val r = blocks(page(a, b, c)); assertEquals(listOf("اجتمعت لجنة المتابعة صباح اليوم وناقشت خطة العمل", "فقرة أخرى"), r.map { it.text }) }
    @Test fun d_title_is_centred_and_bold() { val t = line(100f, 700f, "إعلان"); val a = line(250f, 900f, "نص", "عادي", "طويل", "هنا", "وهناك", "أيضا"); val r = blocks(page(t, a, looks = listOf(look(0, t, 24f, bold = true, mid = true), look(1, a)))); assertEquals(Look.TITLE, r[0].style.look); assertEquals(Align.CENTER, r[0].style.align); assertTrue(r[0].runs.at(0).bold); assertEquals(Look.BODY, r[1].style.look) }
    @Test fun e_doubtful_is_yellow_until_reviewed() { val p = page(line(100f, 900f, "رقم", "4812", sure = .93f)); val m = blocks(p).single(); assertNull(m.runs.at(0).mark); assertEquals(Mark.YELLOW, m.runs.at(5).mark); assertEquals(listOf(0 to 0), p.doubts()); val q = p.copy(reviewed = setOf("0:0"), fixes = mapOf("0:0" to "4813")); assertEquals("رقم 4813", blocks(q).single().text); assertNull(blocks(q).single().runs.at(5).mark); assertTrue(q.doubts().isEmpty()) }
    @Test fun f_changes_on_the_photo_stay_out_of_the_clean_text() { val p = page(line(100f, 900f, "السعر", "40")).copy(changes = mapOf(0 to mapOf(0 to Change("65")))); assertEquals("السعر 40", blocks(p).single().text); assertEquals("65", p.textOf(0, 0)); assertEquals("السعر 65", CleanDoc.plain(p).single()) }
    @Test fun g_table_is_known() { val a = line(100f, 900f, "الصنف"); assertTrue(CleanDoc.hasTable(page(a, looks = listOf(look(0, a, t = 0))).structure!!.copy(tables = listOf(listOf(3, 3))))); assertTrue(!CleanDoc.hasTable(page(a).structure)) }
    @Test fun h_guarded_papers() {
        assertEquals(Guard.Kind.IDENTITY, Guard.check(listOf("دولة ليبيا", "جَواز سفر"))); assertEquals(Guard.Kind.IDENTITY, Guard.check(listOf("P<LBYEXAMPLE<<SAMPLE<<<<<"))); assertEquals(Guard.Kind.IDENTITY, Guard.check(listOf("الرقم الوطني 0")))
        assertEquals(Guard.Kind.CHEQUE, Guard.check(listOf("ادفعوا لأمر"))); assertEquals(Guard.Kind.CERTIFICATE, Guard.check(listOf("شهادة تخرّج"))); assertEquals(Guard.Kind.CERTIFICATE, Guard.check(listOf("شهادة")))
        for (t in listOf("كشف أسعار متجر النسيم", "يجب إحضار شهادة من الإدارة قبل يوم الخميس", "محضر استلام بضاعة", "كشف حساب الزبون", "البطاقات الذهبية", "جواز المرور إلى القاعة")) assertNull(t, Guard.check(listOf(t))) }
    @Test fun k_part_of_an_official_paper_is_enough() {
        for (t in listOf(listOf("تاريخ الوفاة:"), listOf("مكتب السجل المدني"), listOf("مصلحة الأحوال المدنية"), listOf("وفاة", "شهادة"), listOf("شهادة", "ميلاد"), listOf("شهادةميلاد"), listOf("ةوفاة", "شهاد"), listOf("شهادة وفلة"), listOf("تاريخ الميلاد", "الجنسية:", "رقم القيد"))) assertEquals("$t", Guard.Kind.CERTIFICATE, Guard.check(t))
        assertEquals(Guard.Kind.CHEQUE, Guard.check(listOf("رقم الصك", "مبلغاً وقدره"))); assertEquals(Guard.Kind.IDENTITY, Guard.check(listOf("جوازسفر")))
        // أوراق عادية لا تُقفل
        for (t in listOf(listOf("استمارة طلب عمل", "الاسم", "تاريخ الميلاد", "الجنسية"), listOf("الفرع الرئيسي - بنغازي", "نفيدكم بأن مخزن بنغازي استلم البضاعة"), listOf("شهد السوق حركة", "وفاقت المبيعات التوقع"), listOf("رقم الصك 12", "دُفع نقدًا"), listOf("مدير الفرع", "كشف أسعار متجر النسيم"), listOf("Naseem Store", "price list"))) assertNull("$t", Guard.check(t)) }
    @Test fun i_state_survives_saving() { val p = page(line(100f, 900f, "السعر", "40")).copy(changes = mapOf(0 to mapOf(0 to Change("65", 1, -1))), patches = mapOf(0 to LinePatch(1, 2, 3, 4, listOf(0f, 1.5f), listOf(DoneWord(0, listOf(1, 2, 3, 4), 5, .1f, true)))), reviewed = setOf("0:1"), flaws = listOf(Flaw.DARK)); assertEquals(p, PaperJson.decodeFromString<PageState>(PaperJson.encodeToString(PageState.serializer(), p))) }
    @Test fun j_touch_boxes_follow_the_change() { val l = line(100f, 900f, "زيت", "زيتون", "بكر"); val p = page(l).copy(patches = mapOf(0 to LinePatch(0, 0, 1, 1, listOf(30f, 0f, 0f), listOf(DoneWord(1, listOf(700, 80, 790, 120), 3, .1f, false))))); val s = p.spots(); assertEquals(700f, s[1].x0); assertTrue(s[1].changed); assertEquals(l.words[0].p[4] - 30, s[0].x0, .01f); assertEquals(l.words[2].p[4], s[2].x0, .01f) }
}
