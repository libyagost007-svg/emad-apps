package ly.emad.nasikh

import org.junit.Assert.*
import org.junit.Test

class MLogicTest {
    private val exit = "إذن خروج · [التاريخ] · [من] – [إلى]"
    private val body = "نحيطكم علماً بإذن خروج [صاحب الإذن] يوم [اسم اليوم] [التاريخ] من الساعة [من] إلى الساعة [إلى]، وذلك لـ[السبب].\n[التوقيع]"

    @Test fun fieldsInOrderOnce() = assertEquals(listOf("التاريخ", "من", "إلى", "صاحب الإذن", "اسم اليوم", "السبب", "التوقيع"), MLogic.fields(exit, body))
    @Test fun fillAndMissing() {
        val v = mapOf("التاريخ" to "22/12/2026", "من" to "11:00 ص", "إلى" to "12:30 م")
        assertEquals("إذن خروج · 22/12/2026 · 11:00 ص – 12:30 م", MLogic.fill(exit, v))
        assertEquals(listOf("صاحب الإذن", "اسم اليوم", "السبب", "التوقيع"), MLogic.missing(body, v))
        // خانة فاضية تقعد مكتوبة كما هي
        assertTrue(MLogic.fill(body, v + ("السبب" to " ")).contains("[السبب]"))
    }
    @Test fun brokenBracketsIgnored() = assertEquals(emptyList<String>(), MLogic.fields("نص [ ] و[] و[سطر\nثاني]"))
    @Test fun kinds() {
        assertEquals(MLogic.Kind.DATE, MLogic.kind("التاريخ")); assertEquals(MLogic.Kind.DATE, MLogic.kind("من يوم")); assertEquals(MLogic.Kind.DATE, MLogic.kind("إلى يوم"))
        assertEquals(MLogic.Kind.TIME, MLogic.kind("من")); assertEquals(MLogic.Kind.TIME, MLogic.kind("إلى")); assertEquals(MLogic.Kind.TIME, MLogic.kind("ساعة الوصول"))
        assertEquals(MLogic.Kind.DAYS, MLogic.kind("عدد الأيام")); assertEquals(MLogic.Kind.DAYNAME, MLogic.kind("اسم اليوم")); assertEquals(MLogic.Kind.SIGN, MLogic.kind("التوقيع"))
        assertEquals(MLogic.Kind.TEXT, MLogic.kind("السبب")); assertEquals(MLogic.Kind.TEXT, MLogic.kind("صاحب الإذن"))
    }
    @Test fun dates() {
        val c = MLogic.cal(2026, 12, 22); assertEquals("22/12/2026", MLogic.date(c)); assertEquals("الثلاثاء", MLogic.dayName(c))
        assertNull(MLogic.parseDate("31/02/2026")); assertNull(MLogic.parseDate("كلام")); assertEquals("05/01/2027", MLogic.date(MLogic.parseDate("5-1-2027")!!))
        assertEquals("1:30 م", MLogic.time(13, 30)); assertEquals("12:05 ص", MLogic.time(0, 5)); assertEquals("12:00 م", MLogic.time(12, 0)); assertEquals("11:00 ص", MLogic.time(11, 0))
    }
    @Test fun workDays() {
        // الخميس 24 للأحد 27 ديسمبر 2026: الخميس والأحد بس
        assertEquals(2, MLogic.workDays(MLogic.cal(2026, 12, 24), MLogic.cal(2026, 12, 27)))
        assertEquals(5, MLogic.workDays(MLogic.cal(2026, 12, 27), MLogic.cal(2026, 12, 31)))
        assertEquals(0, MLogic.workDays(MLogic.cal(2026, 12, 25), MLogic.cal(2026, 12, 26)))
        assertEquals(0, MLogic.workDays(MLogic.cal(2026, 12, 30), MLogic.cal(2026, 12, 28)))
        val names = listOf("نوع الإجازة", "من يوم", "إلى يوم", "عدد الأيام")
        assertEquals("3 أيام", MLogic.autoDays(names, mapOf("من يوم" to "28/12/2026", "إلى يوم" to "30/12/2026")))
        assertEquals("يوم واحد", MLogic.autoDays(names, mapOf("من يوم" to "28/12/2026", "إلى يوم" to "28/12/2026")))
        assertNull("آخر قبل أول", MLogic.autoDays(names, mapOf("من يوم" to "30/12/2026", "إلى يوم" to "28/12/2026")))
        assertNull(MLogic.autoDays(names, mapOf("من يوم" to "28/12/2026")))
        assertEquals("الاثنين", MLogic.autoDayName(names, mapOf("من يوم" to "28/12/2026")))
        assertEquals("يومين", MLogic.daysWord(2)); assertEquals("11 يوم", MLogic.daysWord(11))
    }
    @Test fun mails() {
        assertTrue(MLogic.isMail("hr@alwaha.ly")); assertTrue(MLogic.isMail(" Emad.B@bank.com.ly "))
        listOf("abc", "a@b", "a@b.c", "a b@c.com", "@x.com", "a@@x.com", "a@x.com,").forEach { assertFalse(it, MLogic.isMail(it)) }
        assertEquals(listOf("a@x.com", "b@y.org"), MLogic.splitMails("a@x.com، <b@y.org>"))
    }
    @Test fun normalize() {
        assertEquals("اداره", MLogic.norm("إدارة")); assertEquals("الشوون", MLogic.norm("الشؤون")); assertEquals("مصطفي", MLogic.norm("مصطفى")); assertEquals("محمد", MLogic.norm("مُحَمَّد")); assertEquals("abc", MLogic.norm("ABC"))
    }
    @Test fun typeAhead() {
        val ppl = MLogic.merge(listOf(
            MLogic.Person("شؤون الموظفين", "hr@alwaha.ly", 23), MLogic.Person("شؤون الفروع", "branches@alwaha.ly", 5),
            MLogic.Person("الشؤون الإدارية", "admin@alwaha.ly", 0, true), MLogic.Person("الإدارة العامة", "gm@alwaha.ly", 11),
            MLogic.Person("Mohamed Salem", "m.salem@alwaha.ly", 0, true), MLogic.Person("أحمد", "ahmed@alwaha.ly", 2)))
        assertTrue("حرف واحد ما يطلعش شي", MLogic.search(ppl, "ش").isEmpty())
        val r = MLogic.search(ppl, "شؤ"); assertEquals(listOf("hr@alwaha.ly", "branches@alwaha.ly", "admin@alwaha.ly"), r.map { it.email })
        assertEquals(listOf("hr@alwaha.ly"), MLogic.search(ppl, "شؤون الم").map { it.email })
        assertEquals("إ = ا", listOf("gm@alwaha.ly", "admin@alwaha.ly"), MLogic.search(ppl, "إدار").map { it.email })
        assertEquals("ة = ه", listOf("gm@alwaha.ly"), MLogic.search(ppl, "اداره").map { it.email })
        assertEquals(listOf("m.salem@alwaha.ly"), MLogic.search(ppl, "sal").map { it.email })
        assertEquals(listOf("m.salem@alwaha.ly"), MLogic.search(ppl, "Moh").map { it.email })
        assertEquals("بالإيميل", listOf("branches@alwaha.ly"), MLogic.search(ppl, "bra").map { it.email })
        assertEquals("أ = ا", listOf("ahmed@alwaha.ly"), MLogic.search(ppl, "احم").map { it.email })
    }
    @Test fun mergeDedupesAndCounts() {
        val m = MLogic.merge(listOf(MLogic.Person("hr@x.ly", "HR@x.ly", 1), MLogic.Person("hr@x.ly", "hr@x.ly", 1)), listOf(MLogic.Person("شؤون الموظفين", "hr@x.ly", 0), MLogic.Person("خطأ", "not-mail", 9)))
        assertEquals(1, m.size); assertEquals(2, m[0].count); assertEquals("شؤون الموظفين", m[0].name)
        assertEquals("ش", MLogic.initial(m[0])); assertEquals("إ", MLogic.initial(MLogic.Person("الإدارة العامة", "g@x.ly")))
    }

    @Test fun outlookRows() {
        val a = MLogic.parseRow(listOf("غير مقروءة", "Amal Example", "2:53 م", "تخويل الحركات", "السادة مدراء الفروع"))!!
        assertEquals("Amal Example", a.sender); assertEquals("تخويل الحركات", a.subject); assertEquals("2:53 م", a.time); assertTrue(a.unread); assertEquals("السادة مدراء الفروع", a.preview)
        val b = MLogic.parseRow(listOf("Unread, Faez Example, Meeting today, 12:48 PM, The manager asked…"))!!
        assertEquals("Faez Example", b.sender); assertEquals("Meeting today", b.subject); assertEquals("12:48 PM", b.time); assertTrue(b.unread)
        val c = MLogic.parseRow(listOf("Suliman Example", "4", "ربط بطاقة الشخصية", "أمس", "تم الانتهاء"))!!
        assertEquals("ربط بطاقة الشخصية", c.subject); assertEquals("أمس", c.time); assertFalse(c.unread)
        assertNull(MLogic.parseRow(listOf("", " ")))
    }
    /** أوتلوك 5.2649 (فحص 1.3 من تلفون عماد): نص السطر كامل في «الحالة»، نص واحد. الأمثلة مخترعة. */
    @Test fun outlookStateRows() {
        for (sep in listOf("، ", ", ", "\n", "،", ". ", " · ")) {
            val s = listOf("غير مقروءة", "Huda Example", "طلب تخويل", "نرجو التخويل اليوم", "10:42 ص").joinToString(sep)
            val r = MLogic.parseRow(listOf(s), MLogic.bestSep(listOf(s)))!!
            assertEquals("sep=[$sep]", "Huda Example", r.sender); assertEquals("طلب تخويل", r.subject); assertEquals("10:42 ص", r.time); assertTrue(r.unread)
        }
        // فاصلة داخل المعاينة في سطر واحد بس: الفاصل الصحيح يتختار من كل الأسطر مع بعض
        val rows = listOf("Huda Example\nطلب تخويل\nنص، فيه، فواصل\n9:05 ص", "Omar Example\nتقرير الخزينة\nمرفق التقرير\nأمس", "Sara Example\nاجتماع\nغدًا الساعة العاشرة\n2:10 م")
        val sep = MLogic.bestSep(rows); assertEquals("\n", sep)
        val r0 = MLogic.parseRow(listOf(rows[0]), sep)!!; assertEquals("Huda Example", r0.sender); assertEquals("نص، فيه، فواصل", r0.preview); assertEquals("9:05 ص", r0.time)
        assertEquals("أمس", MLogic.parseRow(listOf(rows[1]), sep)!!.time)
        // الوقت لاصق في آخر النص
        val t = MLogic.parseRow(listOf("Omar Example، تقرير الخزينة، مرفق التقرير 11:30 ص"))!!
        assertEquals("11:30 ص", t.time); assertEquals("مرفق التقرير", t.preview)
        // بلا ولا فاصل: النص كامل يبان (أول كلمات مرسل والباقي معاينة)
        val n = MLogic.parseRow(listOf("Omar Example Senior وهذا نص طويل بلا أي فاصل بين أجزائه أبدًا"))!!
        assertEquals("Omar Example Senior", n.sender); assertTrue(n.preview.startsWith("وهذا نص طويل"))
    }
    /** أنماط أوتلوك 5.2649 من فيديو عماد مع 1.4.1 (الأسماء والنصوص مخترعة). */
    @Test fun outlook526StateWords() {
        val a = MLogic.parseRow(listOf("Huda Example، رسالة غير مقروءة، طلب تخويل، نرجو التخويل اليوم، أمس"))!!
        assertEquals("طلب تخويل", a.subject); assertTrue(a.unread); assertEquals("نرجو التخويل اليوم", a.preview); assertEquals("أمس", a.time)
        val b = MLogic.parseRow(listOf("Omar Example، يحتوي على مرفق، تقرير الخزينة، مرفق التقرير اليومي، أمس"))!!
        assertEquals("تقرير الخزينة", b.subject); assertTrue(b.attach); assertFalse(b.unread)
        val c = MLogic.parseRow(listOf("Sara Example، رسالة غير مقروءة، يحتوي على مرفق، اجتماع، التفاصيل في المرفق، 9:05 ص"))!!
        assertEquals("اجتماع", c.subject); assertTrue(c.unread); assertTrue(c.attach)
        val d = MLogic.parseRow(listOf("Huda Example، طلب تخويل، هناك تفاعل like في هذه المحادثة السادة مدراء الفروع، أمس"))!!
        assertEquals("طلب تخويل", d.subject); assertEquals("السادة مدراء الفروع", d.preview)
    }
    /** أوتلوك يحط عدد رسايل المحادثة في السطر: مش موضوع (كان يطلع «رد: 4 من الرسائل في المحادثة»). */
    @Test fun conversationCount() {
        val a = MLogic.parseRow(listOf("Huda Example، 4 من الرسائل في المحادثة، طلب تخويل، نرجو التخويل، أمس"))!!
        assertEquals("Huda Example", a.sender); assertEquals("طلب تخويل", a.subject); assertEquals("نرجو التخويل", a.preview)
        val b = MLogic.parseRow(listOf("Omar Example، تقرير الخزينة 3 رسائل في هذه المحادثة، التفاصيل، أمس"))!!
        assertEquals("تقرير الخزينة", b.subject)
        val c = MLogic.parseRow(listOf("Sara Example, 2 messages in conversation, Meeting, details, 9:05 AM"))!!
        assertEquals("Meeting", c.subject)
        assertEquals("", MLogic.noCount("4 من الرسائل في المحادثة")); assertEquals("", MLogic.noCount("١٢ رسالة في المحادثة"))
        val d = MLogic.parseRow(listOf("Huda Example، اجتماع، الساعة 4 من فضلك، أمس"))!!
        assertEquals("الساعة 4 من فضلك", d.preview)
        assertEquals(listOf("السادة"), MLogic.bodyLines(listOf("4 من الرسائل في المحادثة", "السادة"), emptyList()))
    }
    @Test fun outlook526MessageHead() {
        val (h, b) = MLogic.splitHead(listOf("Team Example, team.example@alwaha.test", "Team Example", "1 من تفاعل إعجاب", "1", "السادة / مدراء الفروع", "تحية طيبة"), "Huda Example")
        assertEquals("Team Example", h.to); assertEquals(listOf("السادة / مدراء الفروع", "تحية طيبة"), b)
        // رقم في النص بعد ما يبدا ما يتشالش
        val (_, b2) = MLogic.splitHead(listOf("السادة", "1", "شكرًا"), "Huda Example")
        assertEquals(listOf("السادة", "1", "شكرًا"), b2)
    }
    @Test fun messageHead() {
        val (h, b) = MLogic.splitHead(listOf("Huda Example <huda.example@alwaha.test>", "إلى: Emad Example، Omar Example", "نسخة: Sara Example", "السادة،", "نرجو التخويل."), "Huda Example")
        assertEquals("huda.example@alwaha.test", h.from); assertEquals("Emad Example، Omar Example", h.to); assertEquals("Sara Example", h.cc)
        assertEquals(listOf("السادة،", "نرجو التخويل."), b)
        // سطر في نص الرسالة فيه إيميل بعد الرأس ما يتشالش
        val (_, b2) = MLogic.splitHead(listOf("To: Emad Example", "Hello", "contact omar.example@alwaha.test"), "Huda Example")
        assertEquals(listOf("Hello", "contact omar.example@alwaha.test"), b2)
    }
    @Test fun outlookSuggestionsAndFolders() {
        val p = MLogic.parseSuggestion(listOf("Amal Example", "Amal.Example@alwaha.test"))!!
        assertEquals("Amal Example", p.name); assertEquals("amal.example@alwaha.test", p.email)
        assertEquals("ayman.x@a.ly", MLogic.parseSuggestion(listOf("ayman x <ayman.x@a.ly>"))!!.email)
        assertNull(MLogic.parseSuggestion(listOf("البحث في الدليل")))
        assertEquals("الوارد" to 67, MLogic.parseFolder(listOf("الوارد", "67")))
        assertEquals("المرسل" to 0, MLogic.parseFolder(listOf("المرسل")))
        assertEquals(listOf("نأمل التخويل", "شكراً"), MLogic.bodyLines(listOf("رد", "نأمل التخويل", "نأمل التخويل", "شكراً", "الرد على الكل"), listOf("رد", "الرد على الكل")))
    }
}
