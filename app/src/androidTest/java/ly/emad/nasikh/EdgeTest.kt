package ly.emad.nasikh

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** «شن يصير لو…»: كل حالة لها اختبار. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EdgeTest : Base() {
    override val tag = "edge"

    private fun readyExit(acc: String = "") {
        fresh(); ins.runOnMainSync { M.account = acc; M.depts.add(Dept(M.newId(), "شؤون الموظفين", listOf("hr@alwaha.test"), emptyList(), M.tpls.first { it.name == "إذن خروج" }.id)); M.save() }
        tap("إذن خروج"); Thread.sleep(700); type("صاحب الإذن", "أنا"); tap("ظرف عائلي")
        tap("وقت من"); find(By.res("android:id/button1"))!!.click(); Thread.sleep(400); tap("وقت إلى"); find(By.res("android:id/button1"))!!.click(); Thread.sleep(400)
    }

    /** أوتلوك مش منزّل: ما يتبعتش شي، ويقوله ينزّله. */
    @Test fun e01_outlookMissing() {
        service(true); readyExit(); Outlook.pkg = "com.microsoft.office.outlook.notthere"
        tap("راجع وابعت"); tap("ابعت الآن"); Thread.sleep(800); shot("no_outlook")
        assertTrue(has("أوتلوك مش منزّل")); assertTrue(has("نزّله من المتجر")); assertEquals(0, M.log.size); assertEquals(0, FakeCompose.opened)
        tap("بعدين")
    }

    /** خدمة «الإرسال من ورا» مقفولة: أوتلوك يفتح معبّي، وانت تبعت، ومِرسال يسألك لما ترجع. */
    @Test fun e02_manualWhenServiceOff() {
        service(false); readyExit(); tap("راجع وابعت"); assertTrue(has("وانت تضغط «إرسال»")); tap("ابعت الآن")
        until(20000, "أوتلوك ما انفتحش") { FakeCompose.last != null }; Thread.sleep(1500)
        assertEquals("ما يضغطش وحده", 0, FakeCompose.sent); shot("manual_open")
        obj("إرسال").click() // انت تضغط «إرسال» بإيدك
        obj("بعتت «", 15000); shot("ask"); tap("إيه، بعتتها")
        until(5000, "تسجّلت") { M.log[0].status == Sent.MANUAL }
        service(true)
    }

    /** أوتلوك تغيّر شكله وما لقيناش زر «إرسال»: الرسالة تقعد مفتوحة، ونسألوه. */
    @Test fun e03_noSendButton() {
        service(true); readyExit(); AutoSend.limitMs = 5000; FakeCompose.button = false
        tap("راجع وابعت"); tap("ابعت الآن")
        until(20000, "أوتلوك") { FakeCompose.last != null }
        until(20000, "ما وقفش") { M.log.firstOrNull()?.status == Sent.UNSURE && AutoSend.job == null }
        assertEquals(0, FakeCompose.sent); Thread.sleep(500); shot("stuck")
        dev.pressBack(); obj("بعتت «", 15000); shot("ask_unsure"); assertTrue(has("ما شفتش الرسالة طلعت"))
        tap("لا، ما بعتتهاش"); until(5000, "ما اتبعتش") { M.log[0].status == Sent.NOT }
    }

    /** أوتلوك فاتح بحساب ثاني (الشخصي): ما يضغطش «إرسال». */
    @Test fun e04_wrongAccount() {
        service(true); readyExit("emad@alwaha.test"); FakeCompose.from = "emad.personal@gmail.com"
        tap("راجع وابعت"); tap("ابعت الآن")
        until(20000, "أوتلوك") { FakeCompose.last != null }
        until(20000, "ما وقفش") { M.log.firstOrNull()?.status == Sent.WRONG }
        assertEquals("ما ضغطش", 0, FakeCompose.sent); dev.pressBack(); obj("ما ضغطتش «إرسال»", 15000); shot("wrong_account"); tap("فهمت")
    }

    /** نفس الحساب ظاهر: يضغط عادي. */
    @Test fun e05_rightAccount() {
        service(true); readyExit("emad@alwaha.test"); FakeCompose.from = "emad@alwaha.test"
        tap("راجع وابعت"); tap("ابعت الآن")
        until(30000, "ما ضغطش") { FakeCompose.sent == 1 }; until(10000, "اتبعت") { M.log[0].status == Sent.SENT }
    }

    /** خانة فاضية ولا بلا مستلم: الزر مقفول ويقول السبب. */
    @Test fun e06_missingFieldsAndRecipients() {
        service(true); fresh(); tap("إذن خروج"); Thread.sleep(700); shot("blocked")
        assertTrue(has("عبّي:")); tap("راجع وابعت"); Thread.sleep(500); assertFalse("ما تفتحش", has("نبعته من إيميلك", 1500))
        type("صاحب الإذن", "أنا"); tap("ظرف عائلي"); tap("وقت من"); find(By.res("android:id/button1"))!!.click(); Thread.sleep(300); tap("وقت إلى"); find(By.res("android:id/button1"))!!.click(); Thread.sleep(500)
        assertTrue("بلا مستلم", has("زيد مستلم واحد على الأقل")); shot("no_recipient")
    }

    /** إيميل مكتوب غلط ما يتزادش، وإدارة بنفس الاسم ما تنحفظش. */
    @Test fun e07_badMailAndDuplicateDept() {
        fresh(); tap("الإدارات والقوالب"); tap("إدارة جديدة"); type("اسم الإدارة", "الخزينة")
        type("اكتب اسم ولا إيميل", "audit@alwaha"); Thread.sleep(600); assertFalse(has("زيد audit@alwaha", 1200)); shot("bad_mail")
        type("اكتب اسم ولا إيميل", "audit@alwaha.test"); tap("زيد audit@alwaha.test"); tap("احفظ الإدارة"); Thread.sleep(700)
        tap("إدارة جديدة"); type("اسم الإدارة", "الخزينة"); Thread.sleep(400); assertTrue(has("فيه إدارة بنفس الاسم")); shot("dup"); dev.pressBack(); Thread.sleep(400)
        assertEquals(1, M.depts.size)
    }

    /** نحذف قالب محدد لإدارة: الإدارة تقعد بلا قالب، والتطبيق ما يطيحش. */
    @Test fun e08_deleteAssignedTemplate() {
        fresh(); ins.runOnMainSync { M.depts.add(Dept(M.newId(), "شؤون الموظفين", listOf("hr@alwaha.test"), emptyList(), M.tpls.first { it.name == "إذن تأخير" }.id)); M.save() }
        tap("الإدارات والقوالب"); assertTrue(has("القالب: إذن تأخير ▾"))
        dev.findObject(By.text("إذن تأخير"))!!.click(); Thread.sleep(600); tap("احذفه"); obj("نحذفوا قالب إذن تأخير؟"); shot("del_tpl"); tap("إيه، احذفه"); Thread.sleep(700)
        assertNull(M.depts[0].tplId); assertTrue(has("القالب: اختار")); shot("dept_no_tpl")
        dev.pressBack(); Thread.sleep(500); assertFalse("القالب طار من الرئيسية", dev.hasObject(By.desc("إذن تأخير")))
    }

    /** ضغطتين ورا بعض على «ابعت الآن»: رسالة وحدة بس. */
    @Test fun e09_doubleTap() {
        service(true); readyExit(); tap("راجع وابعت")
        val b = obj("ابعت الآن"); b.click(); runCatching { b.click() }
        until(30000, "ما ضغطش") { FakeCompose.sent >= 1 }; Thread.sleep(2500)
        assertEquals(1, FakeCompose.opened); assertEquals(1, M.log.size)
    }

    /** التطبيق تسكّر وهو يستنى: لما يفتح يسأله على الرسالة. */
    @Test fun e10_reopenAsksAboutPending() {
        fresh(); ins.runOnMainSync { M.add(Entry(M.newId(), System.currentTimeMillis() - 60000, "إذن خروج", "شؤون الموظفين", "إذن خروج · تجربة", "نص", listOf("hr@alwaha.test"), emptyList(), "", "exit")) }
        fresh(true); obj("بعتت «إذن خروج · تجربة»؟", 15000); shot("reopen_ask"); tap("بعدين")
        assertEquals(Sent.UNSURE, M.log[0].status)
    }

    /** ملف كبير على أوتلوك: ما يتبعتش، ويقوله يقلل. */
    @Test fun e11_bigAttachment() {
        service(true); fresh(); ins.runOnMainSync { M.depts.add(Dept(M.newId(), "شؤون الموظفين", listOf("hr@alwaha.test"), emptyList(), null)); M.save() }
        MSend.maxMb = 0; CamTest.slow = 1; CamTest.photo = photo("p2.jpg")
        val old = Store.docs.map { it.id }.toSet(); tap("مسح مستند وإرسال"); until(40000, "التقاط") { newDoc(old)?.pages?.isNotEmpty() == true }
        val d = newDoc(old)!!; until(300000, "معالجة") { d.pages.all { it.done } }; CamTest.photo = null
        tap("إنهاء"); obj("لمن نبعته؟", 20000); tap("مستلم شؤون الموظفين"); tap("ابعت من أوتلوك"); tap("ابعت الآن"); Thread.sleep(2500); shot("too_big")
        assertEquals(0, FakeCompose.opened); assertEquals(0, M.log.size)
    }

    /** بلا جهات التلفون (رفض الإذن): البحث يقعد يلقى من الإدارات. يتشغّل قبل ما نسمحوا بجهات الاتصال. */
    @Test fun p0_noContactsPermission() {
        fresh(); ins.runOnMainSync { M.depts.add(Dept(M.newId(), "شؤون الموظفين", listOf("hr@alwaha.test"), emptyList(), null)); M.save() }
        tap("إذن خروج"); Thread.sleep(600); assertTrue(has("اسمح بجهات التلفون")); type("اكتب اسم ولا إيميل", "شؤ"); Thread.sleep(600); shot("no_contacts")
        assertTrue(dev.hasObject(By.desc("اختار شؤون الموظفين"))); assertFalse(has("Mohamed Salem", 1000))
    }
}
