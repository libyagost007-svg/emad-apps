package ly.emad.nasikh

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** الرحلة كاملة كيف عماد يستعمله: إدارة، إذن خروج يطلع من «أوتلوك» من ورا، مسح وإرسال، المرسل، قالب جديد. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FlowTest : Base() {
    override val tag = "flow"

    @Test fun a_exitPermitSentInBackground() {
        service(true); fresh(); shot("home")
        assertTrue("القوالب الثلاثة", has("إذن خروج") && has("إذن تأخير") && has("إجازة"))
        addDept("شؤون الموظفين", "hr@alwaha.test", "إذن خروج")
        assertEquals(1, M.depts.size); assertEquals(listOf("hr@alwaha.test"), M.depts[0].to); assertEquals(M.tpls.first { it.name == "إذن خروج" }.id, M.depts[0].tplId)
        tap("إذن خروج"); Thread.sleep(800); shot("form_empty")
        assertTrue("الإدارة اختارها وحدها", has("إلى شؤون الموظفين"))
        type("صاحب الإذن", "أنا"); tap("ظرف عائلي")
        tap("وقت من"); find(By.res("android:id/button1"))!!.click(); Thread.sleep(500)
        tap("وقت إلى"); find(By.res("android:id/button1"))!!.click(); Thread.sleep(500)
        dev.swipe(dev.displayWidth / 2, dev.displayHeight * 2 / 3, dev.displayWidth / 2, dev.displayHeight / 4, 20); Thread.sleep(500); shot("form_full")
        tap("راجع وأرسل"); Thread.sleep(800); shot("confirm")
        assertTrue(has("إرساله من بريدك"))
        tap("أرسل الآن")
        until(30000, "الإيميل ما وصلش أوتلوك") { FakeCompose.last != null }
        until(30000, "مِرسال ما ضغطش إرسال") { FakeCompose.sent == 1 }
        val g = FakeCompose.last!!
        assertEquals(listOf("hr@alwaha.test"), g.to)
        assertTrue(g.subject, g.subject.startsWith("إذن خروج · ") && !g.subject.contains("["))
        assertTrue(g.text, g.text.contains("ظرف عائلي") && g.text.contains("أنا") && g.text.contains("عماد سالم بكار الحاسي") && !g.text.contains("["))
        until(15000, "ما تسجلتش اتبعت") { M.log.firstOrNull()?.status == Sent.SENT }
        obj("مِرسال", 15000); Thread.sleep(1200); shot("back_home")
        assertEquals(1, FakeCompose.opened)
    }

    @Test fun b_typeAheadFromPhoneContactsAndHistory() {
        fresh(true); service(true)
        tap("إذن تأخير"); Thread.sleep(700)
        type("اكتب اسمًا أو بريدًا", "ش"); Thread.sleep(500); assertTrue("حرف واحد", has("اكتب حرفين")); shot("one_letter")
        type("اكتب اسمًا أو بريدًا", "شؤ"); Thread.sleep(700); shot("two_letters")
        assertTrue(has("جهة تبدأ بـ «شؤ»") || has("جهات تبدأ بـ «شؤ»"))
        tap("اختر شؤون الموظفين"); Thread.sleep(400)
        // من جهات الهاتف (حطيناها قبل الاختبار)
        type("اكتب اسمًا أو بريدًا", "Sal"); Thread.sleep(700); shot("contacts_latin"); tap("اختر Mohamed Salem")
        type("اكتب اسمًا أو بريدًا", "خز"); Thread.sleep(700); shot("contacts_ar"); assertTrue(has("treasury@alwaha.test"))
        tap("نسخة"); tap("اختر الخزينة"); Thread.sleep(500); shot("recips")
        ins.runOnMainSync {}
        assertTrue(has("Mohamed Salem")); assertTrue(has("الخزينة"))
        dev.pressBack(); Thread.sleep(600)
    }

    @Test fun c_scanAndSendToMostUsed() {
        fresh(true); service(true)
        CamTest.slow = 1; CamTest.photo = photo("p1.jpg")
        val old = Store.docs.map { it.id }.toSet(); tap("مسح مستند وإرسال")
        until(40000, "ما التقطش") { newDoc(old)?.pages?.isNotEmpty() == true }
        val d = newDoc(old)!!; until(300000, "المعالجة") { d.pages.all { it.done } }; Thread.sleep(1500); shot("cam")
        CamTest.photo = null
        tap("إنهاء"); Thread.sleep(1500); obj("إلى من نرسله؟", 20000); shot("send_doc")
        assertTrue("الأكثر إرسال فوق", has("الأكثر إرسال"))
        tap("مستلم شؤون الموظفين"); Thread.sleep(400); shot("picked")
        type("الموضوع", "طلب إجازة سنوية")
        tap("أرسل من أوتلوك"); Thread.sleep(800); need("المرفق"); shot("confirm_doc")
        tap("أرسل الآن")
        until(60000, "المرفق ما وصلش") { FakeCompose.last != null }
        until(30000, "ما ضغطش إرسال") { FakeCompose.sent == 1 }
        val g = FakeCompose.last!!
        assertEquals("application/pdf", g.type); assertNotNull("الملف", g.file)
        assertTrue("PDF سليم", g.file!!.size > 10_000 && String(g.file!!.copyOf(5)) == "%PDF-")
        assertEquals(listOf("hr@alwaha.test"), g.to); assertEquals("طلب إجازة سنوية", g.subject)
        until(15000, "أُرسلت") { M.log.firstOrNull()?.status == Sent.SENT && M.log[0].attach.endsWith(".pdf") }
        obj("مِرسال", 15000); Thread.sleep(800); shot("home_after_scan")
    }

    @Test fun d_sentListSearch() {
        fresh(true)
        tap("الكل ›"); Thread.sleep(900); shot("log")
        assertTrue(has("إذن خروج ·")); assertTrue(has("طلب إجازة سنوية"))
        type("ابحث بالموضوع أو الإدارة أو المستلم…", "اجازه"); Thread.sleep(700); shot("log_search")
        assertTrue(has("طلب إجازة سنوية")); assertFalse("الفلتر", dev.hasObject(By.textStartsWith("إذن خروج ·")))
        type("ابحث بالموضوع أو الإدارة أو المستلم…", ""); Thread.sleep(400)
        dev.findObject(By.textStartsWith("إذن خروج ·"))!!.click(); Thread.sleep(800); shot("log_detail"); assertTrue(has("أعد إرسالها"))
        dev.pressBack(); Thread.sleep(500)
    }

    @Test fun e_designTemplateAndAssign() {
        fresh(true)
        tap("الإدارات والقوالب"); Thread.sleep(600); shot("depts")
        tap("قالب جديد"); type("اسم القالب", "تقرير يومي"); type("الموضوع", "تقرير يومي · "); tap("التاريخ")
        type("النص", "مرفق التقرير اليومي لـ"); tap("+ خانة جديدة"); type("مثلًا: رقم الموظف", "اسم الفرع"); tap("أضفها"); Thread.sleep(400); shot("tpl_edit")
        tap("احفظ القالب"); Thread.sleep(800)
        val t = M.tpls.first { it.name == "تقرير يومي" }
        assertTrue(t.subject, t.subject.contains("[التاريخ]")); assertTrue(t.body, t.body.contains("[اسم الفرع]"))
        addDeptHere("إدارة الفروع", "branches@alwaha.test", "تقرير يومي")
        assertEquals(t.id, M.depts.first { it.name == "إدارة الفروع" }.tplId)
        dev.pressBack(); Thread.sleep(700); shot("home_new_tile"); assertTrue(has("تقرير يومي"))
        tap("تقرير يومي"); Thread.sleep(700); assertTrue(has("إلى إدارة الفروع")); type("اسم الفرع", "بنغازي الرئيسي"); Thread.sleep(400); shot("tpl_form")
        assertTrue(has("مرفق التقرير اليومي لـبنغازي الرئيسي"))
        dev.pressBack(); Thread.sleep(500)
    }

    private fun addDeptHere(name: String, mail: String, tpl: String) {
        tap("إدارة جديدة"); type("اسم الإدارة", name); type("اكتب اسمًا أو بريدًا", mail); tap("أضف $mail"); tap(tpl); tap("احفظ الإدارة"); Thread.sleep(700); shot("depts_after")
    }
}
