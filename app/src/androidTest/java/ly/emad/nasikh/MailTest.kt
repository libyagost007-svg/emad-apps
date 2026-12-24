package ly.emad.nasikh

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import java.io.File
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * البريد كيف أوتلوك، على أوتلوك تجريبي مبني على شكل فيديوهات عماد (الأسماء أمثلة):
 * الوارد، النزول لتحت، قراءة رسالة، الرد على الكل، رسالة جديدة بالدليل (إلى/نسخة/مخفية)،
 * شيل مستلم، التجاهل، المجلدات، البحث، الشاشة طفت، الدليل من نموذج الإذن، الخدمة طافية، أوتلوك تغيّر.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MailTest : Base() {
    override val tag = "mail"

    private fun openMail() {
        service(true); fresh(); tap("البريد")
        until(25000, "الوارد ما طلعش") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }
        Thread.sleep(600)
    }

    @Test fun m01_inboxFromOutlook() {
        openMail(); shot("inbox")
        need("رسالة من Amal Example: تخويل الحركات")
        assertEquals("الوارد", Mail.folder)
        assertTrue("مش مقروءة", Mail.rows.first { it.subject == "تخويل الحركات" }.unread)
        assertFalse(Mail.rows.first { it.subject == "موضوع تجريبي رقم 5" }.unread)
    }

    @Test fun m02_scrollLoadsOlder() {
        openMail(); val n0 = Mail.rows.size
        repeat(6) { dev.swipe(dev.displayWidth / 2, dev.displayHeight * 3 / 4, dev.displayWidth / 2, dev.displayHeight / 4, 15); Thread.sleep(700) }
        until(15000, "ما زادش رسايل أقدم") { Mail.rows.size > n0 }; shot("older")
        assertEquals("ما فيش تكرار", Mail.rows.size, Mail.rows.map { it.key }.toSet().size)
    }

    @Test fun m03_readAndReplyAll() {
        openMail()
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة ما انفتحتش") { Mail.scr == Mail.S.READ && Mail.lines.isNotEmpty() }
        Thread.sleep(500); shot("read")
        assertTrue(has("نأمل تخويل الحركات قبل نهاية الدوام."))
        assertFalse("انقرت", Mail.rows.first { it.subject == "تخويل الحركات" }.unread)
        tap("رد على الكل"); until(15000, "الرد ما انفتحش") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        Thread.sleep(500); shot("reply_all")
        assertTrue(Mail.to.toString(), Mail.to.contains("Amal Example"))
        assertTrue(Mail.cc.toString(), Mail.cc.containsAll(listOf("Amina Example", "Amran Example")))
        type("اكتب رسالتك", "تم التخويل، وشكراً.")
        tap("أرسل الآن"); until(20000, "ما انبعتتش") { FakeCompose.sent == 1 }
        val g = FakeCompose.sentGot!!
        assertEquals(listOf("amal.example@alwaha.test"), g.to)
        assertEquals(listOf("amina.example@alwaha.test", "amran.example@alwaha.test"), g.cc)
        assertTrue(g.text, g.text.startsWith("تم التخويل، وشكراً.") && g.text.contains("نأمل تخويل"))
        assertTrue(g.subject.startsWith("رد: تخويل الحركات"))
        until(10000, "ما رجعش للرسالة") { Mail.scr == Mail.S.READ }; shot("after_send")
    }

    @Test fun m04_newMailDirectoryToCcBcc() {
        openMail()
        tap("رسالة جديدة"); until(15000, "رسالة جديدة") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        type("مستلم إلى", "am"); until(10000, "الاقتراحات") { Mail.sugg.isNotEmpty() }; Thread.sleep(400); shot("sugg")
        assertTrue("لين 5 كيف أوتلوك", Mail.sugg.size <= 5); assertTrue(Mail.dir)
        tap("البحث في الدليل"); until(10000, "الدليل") { Mail.sugg.size > 5 }; shot("directory")
        tap("اختر Amira Example"); until(8000, "ما تزادش") { Mail.to.contains("Amira Example") }
        tap("نسخة ومخفية"); Thread.sleep(400)
        type("مستلم نسخة", "haz"); until(10000, "نسخة") { Mail.sugg.any { it.name == "Hazem Example" } }; tap("اختر Hazem Example"); until(8000, "نسخة") { Mail.cc.contains("Hazem Example") }; Thread.sleep(600)
        type("مستلم مخفية", "hamd"); until(10000, "مخفية") { Mail.sugg.any { it.name == "Hamdi Example" } }; tap("اختر Hamdi Example"); until(8000, "مخفية") { Mail.bcc.contains("Hamdi Example") }
        type("الموضوع", "تجربة مِرسال"); type("اكتب رسالتك", "نص تجريبي من مِرسال"); shot("filled")
        tap("أرسل الآن"); until(20000, "ما انبعتتش") { FakeCompose.sent == 1 }
        val g = FakeCompose.sentGot!!
        assertEquals(listOf("amira.example@alwaha.test"), g.to); assertEquals(listOf("hazem.example@alwaha.test"), g.cc); assertEquals(listOf("hamdi.example@alwaha.test"), g.bcc)
        assertEquals("تجربة مِرسال", g.subject); assertTrue(g.text.startsWith("نص تجريبي من مِرسال"))
        assertTrue("حفظ اللي شافهم", M.learned.any { it.email == "amira.example@alwaha.test" })
    }

    @Test fun m05_removeRecipientAndDiscard() {
        openMail()
        tap("رسالة جديدة"); until(15000, "رسالة جديدة") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        type("مستلم إلى", "amal"); until(10000, "الاقتراحات") { Mail.sugg.isNotEmpty() }; tap("اختر Amal Example"); until(8000, "إلى") { Mail.to.contains("Amal Example") }
        type("مستلم إلى", "amer"); until(10000, "الاقتراحات") { Mail.sugg.any { it.name == "Amer Example" } }; tap("اختر Amer Example"); until(8000, "إلى") { Mail.to.contains("Amer Example") }
        tap("Amal Example  ✕"); until(10000, "ما تشالش") { !Mail.to.contains("Amal Example") && Mail.busy == null }; shot("removed")
        assertTrue(Mail.to.contains("Amer Example"))
        dev.pressBack(); obj("تجاهل الرسالة؟"); shot("ask_discard")
        tap("نعم، تجاهلها"); until(15000, "ما تجاهلهاش") { FakeCompose.discarded == 1 && Mail.scr == Mail.S.INBOX }
        assertEquals("ما قعدتش مسودة", 0, FakeCompose.drafts); assertEquals(0, FakeCompose.sent)
    }

    @Test fun m06_folders() {
        openMail()
        tap("افتح المجلدات"); until(10000, "المجلدات") { Mail.showFolders && Mail.folders.isNotEmpty() }; Thread.sleep(400); shot("folders")
        assertTrue(Mail.folders.toString(), Mail.folders.map { it.first }.containsAll(listOf("الوارد", "المرسل", "المسودات", "العناصر المحذوفة")))
        assertEquals(3, Mail.folders.first { it.first == "الوارد" }.second)
        tap("مجلد المرسل"); until(10000, "المرسل") { Mail.folder == "المرسل" && Mail.rows.any { it.subject == "رد مرسل رقم 1" } && Mail.busy == null }; shot("sent")
        assertFalse(Mail.rows.any { it.subject == "تخويل الحركات" })
    }

    @Test fun m07_search() {
        openMail()
        tap("ابحث في البريد"); type("ابحث عن اسم أو موضوع", "تخويل"); tap("ابحث")
        until(15000, "البحث") { Mail.rows.size == 1 && Mail.busy == null }; shot("search")
        assertEquals("تخويل الحركات", Mail.rows[0].subject)
        dev.pressBack(); until(15000, "رجوع من البحث") { Mail.scr == Mail.S.INBOX && Mail.rows.size >= 5 && Mail.busy == null }
    }

    @Test fun m08_screenOffClosesEverything() {
        openMail()
        dev.sleep(); until(15000, "ما سكّرش لما الشاشة طفت") { !Mail.on && !Overlay.shown }
        dev.wakeUp(); sh("wm dismiss-keyguard"); Thread.sleep(1500)
    }

    @Test fun m09_directoryFromPermitForm() {
        service(true); fresh(); addDept("شؤون الموظفين", "hr@alwaha.test", "إذن خروج")
        tap("إذن خروج"); Thread.sleep(700)
        tapA11y("ابحث في دليل العمل"); until(20000, "الدليل ما انفتحش") { Mail.on && Mail.kind == Mail.Kind.PICK && Mail.busy == null }
        type("مستلم إلى", "hama"); until(10000, "الاقتراحات") { Mail.sugg.any { it.name == "Hamam Example" } }; shot("pick")
        tap("اختر Hamam Example"); until(8000, "ما تزادش") { Mail.picked.any { it.email == "hamam.example@alwaha.test" } }
        tap("أضفهم (1)"); until(15000, "ما رجعش للنموذج") { !Mail.on && !Overlay.shown }
        obj("Hamam Example  ✕"); shot("form_with_pick")
        assertEquals("الرسالة الفاضية في أوتلوك تتجاهلت", 1, FakeCompose.discarded)
    }

    @Test fun m10_outlookChangedFallsBack() {
        service(true); fresh(); Outlook.inboxActivity = "ly.emad.nasikh.FakeCompose"
        tap("البريد")
        // ما قدرش يقرا: الغطاء ينشال وحده ونرجعوا لشاشة البريد في مِرسال والسبب فوق
        until(25000, "الغطاء ما انشالش لما ما قدرش يقرا") { !Mail.on && !Overlay.shown && Mail.lastProblem != null }
        need("تعذّر تشغيل البريد مع أوتلوك لديك"); shot("problem")
        assertTrue(Mail.lastProblem!!.contains("تعذّرت قراءة"))
        assertNotNull("شكل الشاشة تحت الغطاء انحفظ للفحص", Probe.under)
        // الضغطة الجاية على «البريد» ما تفتحش الغطاء مرة ثانية؛ تقعد في شاشة مِرسال
        tap("البريد"); Thread.sleep(1500); assertFalse(Mail.on); assertFalse(Overlay.shown)
    }

    /** المخرج من كل مرحلة: الرئيسية، التطبيقات الأخيرة، الرجوع، و✕، حتى وأوتلوك لسه يفتح. */
    private fun gone(what: String) = until(4000, "الغطاء قعد بعد $what") { !Overlay.shown && !Mail.on }
    private fun startSlow() { service(true); fresh(); FakeData.slowMs = 20000; tap("البريد"); until(8000, "الغطاء ما بانش") { Overlay.shown && Mail.busy != null }; Thread.sleep(1500) }

    @Test fun m13_homeWhileLoading() { startSlow(); shot("loading"); dev.pressHome(); gone("الرئيسية وقت التحميل"); shot("home") }
    @Test fun m14_recentsWhileLoading() { startSlow(); dev.pressRecentApps(); gone("التطبيقات الأخيرة وقت التحميل"); dev.pressHome() }
    @Test fun m15_backWhileLoading() { startSlow(); dev.pressBack(); gone("الرجوع وقت التحميل") }
    @Test fun m16_closeWhileLoading() { startSlow(); tap("أغلق البريد"); gone("✕ وقت التحميل") }
    @Test fun m17_outlookNeverAnswers() {
        service(true); fresh(); FakeData.slowMs = 60000; Mail.MAX_WAIT = 6000
        try { tap("البريد"); until(30000, "الحد الأقصى ما سكّرش الغطاء") { !Overlay.shown && !Mail.on && Mail.lastProblem != null } } finally { Mail.MAX_WAIT = 45000 }
    }
    @Test fun m18_homeFromInboxAndCompose() {
        openMail(); dev.pressHome(); gone("الرئيسية من الوارد")
        openMail(); tap("رسالة جديدة"); until(15000, "رسالة جديدة") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        dev.pressRecentApps(); gone("التطبيقات الأخيرة من الرسالة الجديدة"); dev.pressHome()
        openMail(); tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة") { Mail.scr == Mail.S.READ }
        tap("أغلق البريد"); gone("✕ من القراية")
    }
    /** أوتلوك اللي أسطره كيف Compose (وصف واحد مدموج لكل سطر). */
    @Test fun m19_mergedRows() {
        service(true); fresh(); FakeData.merged = true; tap("البريد")
        until(25000, "الأسطر المدموجة ما انقراتش") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }; shot("merged")
        val r = Mail.rows.first { it.subject == "تخويل الحركات" }; assertEquals("Amal Example", r.sender); assertTrue(r.unread)
        tap("أغلق البريد"); gone("✕")
    }
    /** الفحص: يسجّل الشكل بلا أي اسم ولا موضوع. */
    @Test fun m20_probeHidesText() {
        service(true); fresh(); ins.runOnMainSync { MTabs.cur = 1; Nav.home() }; Thread.sleep(800)
        ins.runOnMainSync { Mail.lastProblem = "تجربة" }; Thread.sleep(500)
        tap("افحص أوتلوك"); until(40000, "الفحص ما كملش") { Probe.report != null && !Probe.running }; Thread.sleep(800); shot("probe")
        val t = Probe.report!!
        assertTrue("فيه نوافذ", t.contains("W app أوتلوك")); assertTrue("فيه أزرار أوتلوك", t.contains("account_button"))
        for (bad in listOf("Amal", "Example", "تخويل", "alwaha", "موضوع تجريبي")) assertFalse("الفحص فيه نص: $bad", t.contains(bad))
        ins.runOnMainSync { Mail.lastProblem = null }
    }

    /** أوتلوك اللي أسطره بلا نص (كيف تلفون عماد): ما نغطوش؛ نخلّوه في أوتلوك نفسه ونقولوله ليش، والمرة الجاية «البريد» ما يجربش. */
    @Test fun m21_textlessRowsStayInOutlook() {
        service(true); fresh(); FakeData.blank = true; val o0 = FakeInbox.opened
        tap("البريد")
        until(20000, "ما رجعش لأوتلوك نفسه") { !Mail.on && !Overlay.shown && Mail.hidden(c) }
        assertTrue("أوتلوك (التجريبي) قدّامه", FakeInbox.opened > o0); assertTrue(Mail.lastProblem!!.contains("لا يتيح نص"))
        Thread.sleep(800); shot("textless")
        fresh(); FakeData.blank = true; tap("البريد"); Thread.sleep(1500); assertFalse("المرة الجاية ما يفتحش الغطاء", Mail.on || Overlay.shown)
        need("أوتلوك على هاتفك لا يتيح نص الرسائل"); shot("textless_home")
        ins.runOnMainSync { Mail.setHidden(c, false) }
    }
    /** تجربة (ما تطيحش): أسطر عادية معلّمة «حساسة». نسجلوا شن يشوف مِرسال، باش نقارنوه بملف التلفون. */
    @Test fun m22_sensitiveRowsExperiment() {
        service(true); fresh(); FakeData.sensitive = true
        ins.runOnMainSync { Bridge.launchInbox(c) }; Thread.sleep(4000)
        val s = SendService.me!!; var t = ""
        ins.runOnMainSync { t = Probe.capture(s, "تجربة: أسطر معلّمة حساسة") + "أسطر قرأها مِرسال: ${Bridge.readRows().size} · بلا نص: ${Bridge.textlessRows()}\n" }
        File(out, "sensitive_rows.txt").writeText(t); shot("sensitive")
    }
    /** الفحص الجديد: أوتلوك قدّام في كل قسم، شكل الأسطر، الدرج، البحث، رسالة مقروءة من قبل، والكتابة؛ وبلا نصوص. */
    @Test fun m23_probeV3() {
        service(true); fresh(); FakeData.stateSep = "، "; ins.runOnMainSync { MTabs.cur = 1; Nav.home(); Mail.lastProblem = "تجربة" }; Thread.sleep(800)
        val unread0 = FakeData.msgs.count { it.unread }
        tap("افحص أوتلوك"); until(90000, "الفحص ما كملش") { Probe.report != null && !Probe.running }; Thread.sleep(800)
        val t = Probe.report!!; File(out, "probe_v3.txt").writeText(t)
        assertTrue("الوارد انسجل وأوتلوك قدّام", t.substringAfter("== الوارد، دون غطاء").substringBefore("==").contains("W app أوتلوك"))
        assertTrue("شكل الأسطر", t.contains("شكل السطر 1: ")); assertTrue("مِرسال قرا الأسطر", Regex("الأسطر=(\\d+)").find(t)!!.groupValues[1].toInt() >= 5)
        assertTrue("الدرج", t.contains("== درج المجلدات")); assertTrue("البحث", t.contains("== شاشة البحث"))
        assertTrue("رسالة مقروءة من قبل", t.contains("== رسالة مفتوحة (مقروءة من قبل)"))
        assertTrue("اقتراحات «إلى» وأوتلوك قدّام", t.substringAfter("== اقتراحات «إلى» بعد حرفين").substringBefore("اقتراحات قرأها").contains("W app أوتلوك"))
        assertEquals("الفحص ما بدّلش حالة ولا رسالة", unread0, FakeData.msgs.count { it.unread })
        for (bad in listOf("Amal", "Example", "تخويل", "alwaha", "موضوع تجريبي", "فاصلة")) assertFalse("الفحص فيه نص: $bad", t.contains(bad))
        ins.runOnMainSync { Mail.lastProblem = null }
    }

    /** أوتلوك 5.2649 على تلفون عماد: نص السطر كامل في «الحالة» بس. مِرسال يعرض الوارد ويفتح الرسالة ويقراها. */
    @Test fun m24_stateRowsArabicComma() {
        service(true); fresh(); FakeData.stateSep = "، "; tap("البريد")
        until(25000, "أسطر «الحالة» ما انقراتش") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }; shot("state_inbox")
        val r = Mail.rows.first { it.subject == "تخويل الحركات" }; assertEquals("Amal Example", r.sender); assertTrue(r.unread); assertTrue(r.time.isNotEmpty())
        // سطر في معاينته فواصل: المرسل والموضوع في مكانهم
        val k = FakeData.msgs.first { it.id == 1 }; val r1 = Mail.rows.first { it.subject == k.subject }; assertEquals(k.from.name, r1.sender); assertTrue(r1.preview.contains("فيه فاصلة"))
        assertFalse("ما فيش مشكلة", Mail.lastProblem != null || Mail.hidden(c))
        // من اليمين لليسار: العنوان والاسم اللاتيني على اليمين، والعنوان تحت شريط الحالة
        // العنوان على اليمين وما يدخلش تحت شريط الحالة. (حدود نافذة الغطاء على المحاكي تجي من فوق الشاشة دايمًا،
        // وعلى تلفون عماد في فحص 1.3 كانت تبدا تحت الشريط [0,96]؛ 1.4.1 ما يبدّلش إعدادها)
        val title = dev.findObject(androidx.test.uiautomator.By.text("الوارد")).visibleBounds
        assertTrue("العنوان على اليمين: $title", title.right > dev.displayWidth * 0.6); assertTrue("العنوان تحت شريط الحالة: $title", title.top >= 60)
        val name = dev.findObject(androidx.test.uiautomator.By.text("Amal Example")).visibleBounds
        assertTrue("الاسم اللاتيني على اليمين: $name", name.right > dev.displayWidth * 0.6)
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة ما انفتحتش") { Mail.scr == Mail.S.READ && Mail.lines.isNotEmpty() }
        Thread.sleep(500); shot("state_read"); assertTrue(has("نأمل تخويل الحركات قبل نهاية الدوام."))
        // المرسل والمستلمين في البطاقة فوق، مش سطور في نص الرسالة
        assertEquals("amal.example@alwaha.test", Mail.head.from); assertTrue(Mail.head.to.isNotEmpty())
        assertTrue("الرأس مش في النص", Mail.lines.none { it.contains("@") || it.startsWith("إلى") || it.startsWith("نسخة") })
        // أزرار مِرسال بس: أوتلوك التجريبي جزء من نفس التطبيق في نسخة الاختبار وفيه أزرار نصها «رد»، وأزرار مِرسال لها وصف وأزراره لا
        val reply = dev.findObject(androidx.test.uiautomator.By.desc("رد")).visibleBounds; val all = dev.findObject(androidx.test.uiautomator.By.desc("رد على الكل")).visibleBounds
        assertTrue("«رد» قبل «رد على الكل» من اليمين", reply.left > all.left)
        tap("أغلق البريد"); gone("✕")
    }
    @Test fun m25_stateRowsNewline() {
        service(true); fresh(); FakeData.stateSep = "\n"; tap("البريد")
        until(25000, "أسطر «الحالة» ما انقراتش") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }
        val r = Mail.rows.first { it.subject == "موضوع تجريبي رقم 5" }; assertEquals(FakeData.msgs.first { it.id == 4 }.from.name, r.sender); assertFalse(r.unread)
        tap("أغلق البريد"); gone("✕")
    }
    /** أوتلوك ما يعطيش نص الرسالة المفتوحة: نقولوها بوضوح ونفتحوها في أوتلوك بضغطة. */
    @Test fun m26_bodyHiddenOpensInOutlook() {
        service(true); fresh(); FakeData.stateSep = "، "; FakeData.blankBody = true; tap("البريد")
        until(25000, "الوارد") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة ما انفتحتش") { Mail.scr == Mail.S.READ && Mail.busy == null }
        Thread.sleep(500); shot("body_hidden"); assertFalse("نص الرسالة المرسوم ما ينقراش", has("نأمل تخويل الحركات قبل نهاية الدوام."))
        tapA11y("افتح الرسالة في أوتلوك ›".takeIf { has(it) } ?: "الصور والتنسيق الكامل والمرفقات في أوتلوك ›")
        until(10000, "الغطاء ما انشالش") { !Mail.on && !Overlay.shown }
    }

    /** أنماط أوتلوك 5.2649 من فيديو عماد مع 1.4.1: كلمات الحالة ما تجيش موضوع، والمقتطف بلا «هناك تفاعل»، والمستلمين والتفاعلات مش في النص. */
    @Test fun m27_outlook526Patterns() {
        service(true); fresh(); FakeData.stateSep = "، "; FakeData.o526 = true; tap("البريد")
        until(25000, "الوارد") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }; shot("o526_inbox")
        val bad = listOf("رسالة غير مقروءة", "يحتوي على مرفق", "هناك تفاعل")
        for (r in Mail.rows) for (b in bad) { assertFalse("«$b» في الموضوع: ${r.subject}", r.subject.contains(b)); assertFalse("«$b» في المقتطف: ${r.preview}", r.preview.contains(b)) }
        val first = Mail.rows.first { it.subject == "تخويل الحركات" }; assertTrue("غير مقروءة", first.unread); assertTrue("مرفق", first.attach)
        assertTrue("المقتطف بعد التفاعل", first.preview.startsWith("السادة مدراء الفروع"))
        assertEquals("عدد غير المقروءة", 3, Mail.rows.count { it.unread })
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة ما انفتحتش") { Mail.scr == Mail.S.READ && Mail.lines.isNotEmpty() }
        Thread.sleep(500); shot("o526_read")
        assertEquals("أول النص هو نص الرسالة", "السادة مدراء الفروع،", Mail.lines.first())
        assertTrue("المستلم في البطاقة", Mail.head.to.isNotEmpty())
        assertTrue("التفاعلات مش في النص", Mail.lines.none { it.contains("تفاعل") || it.trim() == "1" })
        tap("أغلق البريد"); gone("✕")
    }
    /** الرد في أوتلوك 5.2649 يفتح شاشة كتابة بلا «إلى» ولا موضوع: مِرسال يتعرّف عليها، وما يفتحش «المزيد». */
    @Test fun m28_replyAllCollapsedCompose() {
        service(true); fresh(); FakeData.stateSep = "، "; FakeData.collapsedReply = true; tap("البريد")
        until(25000, "الوارد") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة") { Mail.scr == Mail.S.READ && Mail.busy == null }
        Thread.sleep(1700) // التطبيق يتجاهل ضغطة في ثانية ونص من آخر لمسة لو الشاشة تبدّلت بينهم (Nav.calm)
        dev.findObject(androidx.test.uiautomator.By.desc("رد على الكل")).click(); until(15000, "الرد على الكل ما انفتحش: ${Mail.problem}") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        Thread.sleep(500); shot("reply_collapsed")
        assertEquals("ما يفتحش «المزيد»", 0, FakeCompose.moreOpened); assertNull(Mail.problem)
        assertTrue("المستلمين من ملخص أوتلوك", Mail.to.isNotEmpty())
        // ما يبانش إنك تقدر تشيل مستلم وأوتلوك يبعتله
        assertTrue(Mail.fixedRecips); assertFalse("ما فيش ✕ على المستلمين", has("Amal Example  ✕", 1500))
        val n0 = Mail.to.size; ins.runOnMainSync { Mail.remove(Bridge.F.TO, Mail.to.first()) }; Thread.sleep(800)
        assertEquals("الحذف ما يمشيش من غير خانة في أوتلوك", n0, Mail.to.size); assertTrue(Mail.problem!!.contains("يحددهم أوتلوك"))
        ins.runOnMainSync { Mail.end(c, null, quiet = true) }; until(10000, "الغطاء") { !Mail.on && !Overlay.shown }
    }
    @Test fun m29_replyCollapsedCompose() {
        service(true); fresh(); FakeData.stateSep = "، "; FakeData.collapsedReply = true; tap("البريد")
        until(25000, "الوارد") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة") { Mail.scr == Mail.S.READ && Mail.busy == null }
        Thread.sleep(1700) // التطبيق يتجاهل ضغطة في ثانية ونص من آخر لمسة لو الشاشة تبدّلت بينهم (Nav.calm)
        dev.findObject(androidx.test.uiautomator.By.desc("رد")).click()
        // على المحاكي ضغطة UiAutomator على هذا الزر ساعات ما توصلش (مرتين في الجولات)؛ المقصود هنا مسار الرد في أوتلوك نفسه
        Thread.sleep(2000); if (Mail.busy == null && Mail.scr == Mail.S.READ) { File(out, "m29_tap_missed.txt").writeText("tap missed, called Mail.compose directly\n"); ins.runOnMainSync { Mail.compose(c, Mail.Kind.REPLY) } }
        until(15000, "الرد ما انفتحش: ${Mail.problem}") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        assertEquals("ما يفتحش «المزيد»", 0, FakeCompose.moreOpened); assertNull(Mail.problem)
        ins.runOnMainSync { Mail.end(c, null, quiet = true) }; until(10000, "الغطاء") { !Mail.on && !Overlay.shown }
    }

    @Test fun m11_serviceOffShowsSetup() {
        service(false); fresh(); tap("البريد"); Thread.sleep(800); shot("setup")
        assertTrue(has("فعّل مِرسال في إمكانية الوصول")); assertFalse(Mail.on)
        service(true)
    }

    /** رسالة جديدة: «امسح مستندًا» يفتح ماسح ناسخ والرسالة تستنى في أوتلوك، وبعد المراجعة نرجعوا لنفس الرسالة ونرفقوا من زر الإرفاق في أوتلوك ومنتقي النظام. */
    @Test fun m12_scanAndAttachFromMail() {
        openMail()
        tap("رسالة جديدة"); until(15000, "رسالة جديدة") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        type("مستلم إلى", "amal"); until(10000, "الاقتراحات") { Mail.sugg.isNotEmpty() }; tap("اختر Amal Example"); until(8000, "إلى") { Mail.picked.isNotEmpty() }
        type("الموضوع", "كشف المقاصة")
        CamTest.slow = 1; CamTest.photo = photo("p1.jpg"); ins.runOnMainSync { Prefs.askEach = true } // نفس ناسخ 2.4: يوقف بعد الصورة ويسأل
        val old = Store.docs.map { it.id }.toSet(); Thread.sleep(1700); tap("امسح مستندًا")
        until(15000, "الغطاء ما تخبّاش والبريد لازم يقعد") { Mail.on && !Overlay.shown && Mail.scanning }
        until(40000, "ما التقطش") { newDoc(old)?.pages?.isNotEmpty() == true }
        val d = newDoc(old)!!; until(300000, "المعالجة") { d.pages.all { it.done } }; Thread.sleep(1200); CamTest.photo = null
        need("انلقطت الصفحة 1", 20000); shot("ask"); tap("إنهاء وحفظ"); obj("أرفقه في رسالة جديدة", 20000); Thread.sleep(800); shot("attach_doc")
        assertEquals("الرسالة ما تنجاهلش", 0, FakeCompose.discarded)
        Thread.sleep(1700); tap("أرفقه في رسالة جديدة")
        waitAttach("m12")
        assertTrue("الغطاء رجع على نفس الرسالة", Overlay.shown && Mail.scr == Mail.S.COMPOSE); Thread.sleep(600); shot("attached")
        assertTrue("الموضوع قعد", Mail.subject == "كشف المقاصة" && Mail.picked.isNotEmpty())
        Thread.sleep(1700); tap("أرسل الآن")
        until(30000, "ما ضغطش إرسال") { FakeCompose.sent == 1 }
        val g = FakeCompose.sentGot!!
        assertEquals(listOf("amal.example@alwaha.test"), g.to); assertEquals("كشف المقاصة", g.subject); assertEquals(1, g.files.size); assertTrue(String(g.file!!.copyOf(5)) == "%PDF-")
    }

    private fun pdf(name: String): File = File(Attach.dir(c), name).also { it.writeBytes("%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n".toByteArray()) }
    /** شكل النوافذ (نوع وتطبيق وأسماء الأزرار) لو الإرفاق ما كملش، باش نعرفوا وين وقف المنتقي. */
    private fun dump(name: String) {
        val ua = ins.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES); val sb = StringBuilder("problem=${Mail.problem}\n")
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, d: Int) { if (n == null || d > 30) return
            sb.append("  ".repeat(d)).append(n.className?.toString()?.substringAfterLast('.')).append(" id=").append(n.viewIdResourceName?.substringAfter(":id/")).append(" t=").append(n.text).append(" d=").append(n.contentDescription).append(if (n.isClickable) " [c]" else "").append(if (n.isVisibleToUser) "" else " [hidden]").append('\n')
            for (i in 0 until n.childCount) walk(n.getChild(i), d + 1) }
        runCatching { ua.windows.forEach { w -> sb.append("W type=${w.type} active=${w.isActive} pkg=${w.root?.packageName}\n"); walk(w.root, 1) } }
        File(out, name).writeText(sb.toString())
    }
    private fun waitAttach(tag: String, n: Int = 1) {
        try { until(90000, "الملف ما انرفقش في أوتلوك: ${Mail.problem}") { FakeCompose.attached.size == n && Attach.items.size >= n && Mail.busy == null } }
        catch (e: AssertionError) { dump("${tag}_attach_windows.txt"); throw e }
        assertNull(Mail.problem)
    }

    /** الرد في أوتلوك 5.2649 (بلا خانة موضوع): الموضوع يقعد زي ما حطّه أوتلوك، والملف ينرفق في نفس الرد، و✕ يشيله من أوتلوك فعلًا. */
    @Test fun m30_replyAttachRemoveKeepsSubject() {
        service(true); fresh(); FakeData.stateSep = "، "; FakeData.collapsedReply = true; tap("البريد")
        until(25000, "الوارد") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة") { Mail.scr == Mail.S.READ && Mail.busy == null }
        Thread.sleep(1700); ins.runOnMainSync { Mail.compose(c, Mail.Kind.REPLY_ALL) }
        until(15000, "الرد على الكل ما انفتحش: ${Mail.problem}") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        assertTrue("ما فيش خانة موضوع في أوتلوك", Mail.subjectFixed); assertEquals("ما نخترعوش موضوع", "", Mail.subject)
        need("يبقى موضوع أوتلوك كما هو"); assertTrue(has("امسح مستندًا") && has("ملف أو صورة"))
        val to0 = Mail.to.toList()
        val f = pdf("مستند اختبار 1000.pdf")
        ins.runOnMainSync { Attach.pendingPages = 2; Mail.resume(c, f) }
        waitAttach("m30")
        assertTrue(String(FakeCompose.attached[0].bytes.copyOf(5)) == "%PDF-"); assertEquals(f.name, FakeCompose.attached[0].name)
        assertEquals("المستلمين ما تغيّروش", to0, Mail.to.toList()); assertTrue(Overlay.shown && Mail.scr == Mail.S.COMPOSE)
        Thread.sleep(600); shot("reply_attached"); need("صفحتان")
        assertTrue("✕ لأن أوتلوك فيه زر يشيل المرفق", Attach.items[0].removable)
        Thread.sleep(1700); tap("أزل المرفق ${f.name}")
        until(15000, "المرفق ما انشالش من أوتلوك: ${Mail.problem}") { FakeCompose.attached.isEmpty() && Attach.items.isEmpty() && Mail.busy == null }
        assertTrue("الملف يقعد في مِرسال للإرفاق اليدوي", f.exists())
        Thread.sleep(1700); tap("أرسل الآن"); until(30000, "ما ضغطش إرسال") { FakeCompose.sent == 1 }
        assertEquals("موضوع أوتلوك زي ما هو", FakeCompose.last!!.subject, FakeCompose.sentGot!!.subject); assertTrue(FakeCompose.sentGot!!.files.isEmpty())
        ins.runOnMainSync { Mail.end(c, null, quiet = true) }; until(10000, "الغطاء") { !Mail.on && !Overlay.shown }
    }

    /** أوتلوك بلا زر إرفاق نعرفوه: مِرسال يقول، والرد ومستلموه يقعدوا، والملف محفوظ. */
    @Test fun m31_noAttachButtonSaysSo() {
        service(true); fresh(); FakeData.stateSep = "، "; FakeData.collapsedReply = true; FakeCompose.attachButton = false; tap("البريد")
        until(25000, "الوارد") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة") { Mail.scr == Mail.S.READ && Mail.busy == null }
        Thread.sleep(1700); ins.runOnMainSync { Mail.compose(c, Mail.Kind.REPLY) }
        until(15000, "الرد ما انفتحش: ${Mail.problem}") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        val to0 = Mail.to.toList(); val f = pdf("مستند اختبار 1001.pdf")
        ins.runOnMainSync { Mail.resume(c, f) }
        until(20000, "ما قالش إنه ما لقاش زر الإرفاق") { Mail.busy == null && Mail.problem?.contains("لم يجد مِرسال زر الإرفاق") == true }
        Thread.sleep(500); shot("no_attach_button")
        assertTrue(Mail.on && Overlay.shown && Mail.scr == Mail.S.COMPOSE); assertEquals(to0, Mail.to.toList()); assertTrue(Attach.items.isEmpty()); assertTrue(f.exists())
        assertEquals(0, FakeCompose.sent)
        // «ملف أو صورة» نفس الشي
        ins.runOnMainSync { Mail.fromPhone(c) }; until(8000, "ملف الهاتف") { Mail.busy == null && Mail.problem?.contains("زر الإرفاق") == true }; assertTrue(Overlay.shown)
        ins.runOnMainSync { Mail.end(c, null, quiet = true) }; until(10000, "الغطاء") { !Mail.on && !Overlay.shown }
    }

    /** لغيت المسح: ترجع لنفس الرد في أوتلوك بلا مرفق. */
    @Test fun m32_scanCancelReturnsToReply() {
        service(true); fresh(); FakeData.stateSep = "، "; FakeData.collapsedReply = true; tap("البريد")
        until(25000, "الوارد") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة") { Mail.scr == Mail.S.READ && Mail.busy == null }
        Thread.sleep(1700); ins.runOnMainSync { Mail.compose(c, Mail.Kind.REPLY) }
        until(15000, "الرد ما انفتحش: ${Mail.problem}") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        val to0 = Mail.to.toList()
        Thread.sleep(1700); tap("امسح مستندًا")
        until(15000, "الماسح ما انفتحش") { Mail.scanning && !Overlay.shown && Nav.stack.last() is Scr.Cam }
        Thread.sleep(1500); dev.pressBack()
        until(20000, "ما رجعش للرد: ${Mail.problem}") { !Mail.scanning && Overlay.shown && Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        assertEquals(to0, Mail.to.toList()); assertTrue(Attach.items.isEmpty()); assertNull(Mail.problem); assertFalse(ScanAttach.active)
        until(8000, "مِرسال ما يشوفش رسالة أوتلوك بعد الرجعة") { Bridge.isCompose() }
        ins.runOnMainSync { Mail.end(c, null, quiet = true) }; until(10000, "الغطاء") { !Mail.on && !Overlay.shown }
    }

    /** «ملف أو صورة»: منتقي ملفات الهاتف، والملف المختار يتّرفق في نفس الرد في أوتلوك. */
    @Test fun m33_phoneFileAttachesToReply() {
        service(true); fresh(); FakeData.stateSep = "، "; FakeData.collapsedReply = true; tap("البريد")
        until(25000, "الوارد") { Mail.on && Mail.rows.size >= 5 && Mail.busy == null }
        tap("رسالة من Amal Example: تخويل الحركات"); until(15000, "الرسالة") { Mail.scr == Mail.S.READ && Mail.busy == null }
        Thread.sleep(1700); ins.runOnMainSync { Mail.compose(c, Mail.Kind.REPLY) }
        until(15000, "الرد ما انفتحش: ${Mail.problem}") { Mail.scr == Mail.S.COMPOSE && Mail.busy == null }
        val f = pdf("ملف من الهاتف.pdf")
        Thread.sleep(1700); tap("ملف أو صورة")
        until(15000, "المنتقي ما انفتحش") { Mail.scanning && !Overlay.shown }
        Thread.sleep(2500); shot("phone_picker")
        // نختاروا الملف من «مِرسال» في منتقي النظام (زي ما تختاره انت)
        try {
            var item = find(androidx.test.uiautomator.By.text(f.name), 4000)
            if (item == null) { (find(androidx.test.uiautomator.By.desc("Show roots"), 4000) ?: find(androidx.test.uiautomator.By.descContains("roots"), 2000))?.click(); Thread.sleep(1200); find(androidx.test.uiautomator.By.text("مِرسال"), 5000)!!.click(); Thread.sleep(1500); item = find(androidx.test.uiautomator.By.text(f.name), 8000) }
            item!!.click()
        } catch (e: Throwable) { dump("m33_picker_windows.txt"); throw e }
        waitAttach("m33")
        assertTrue("الملف المختار وصل لأوتلوك", FakeCompose.attached[0].name.endsWith(f.name) && String(FakeCompose.attached[0].bytes.copyOf(5)) == "%PDF-")
        assertTrue(Overlay.shown && Mail.scr == Mail.S.COMPOSE && Bridge.isCompose()); Thread.sleep(500); shot("phone_attached")
        ins.runOnMainSync { Mail.end(c, null, quiet = true) }; until(10000, "الغطاء") { !Mail.on && !Overlay.shown }
    }
}
