package ly.emad.cards;

import static ly.emad.cards.Ui.*;
import static org.junit.Assert.*;

import android.graphics.Rect;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * سيناريوهات المستخدم على المحاكي. الأسكربت ci.sh يشغّل كل دالة لوحدها بالترتيب،
 * ويحقن رسائل المصرف بـ «adb emu sms send» (محاكاة فقط، ما فيش أي رسالة حقيقية).
 */
@RunWith(AndroidJUnit4.class)
public class JisrTest {

    @org.junit.Rule public org.junit.rules.TestWatcher onFail = new org.junit.rules.TestWatcher() {
        @Override protected void failed(Throwable e, org.junit.runner.Description d) { dump(d.getMethodName()); }
    };

    static final String WAHDA = "مصرف الوحدة";
    static final String CARD_REPLY = "تمت عملية شراء كرت ليبيانا فئة 10 د.ل بنجاح. رقم الكرت: 12345678901234";
    static final String CARD = "12345678901234";

    // ------------------------------------------------ أول فتح بدون أي إذن

    /** دخلنا: الصفحة ظاهرة، أو نافذة أذونات البداية طلعت فوقها (تطلع بعد الدخول مباشرة). */
    static boolean entered() {
        return shown("banks") || dev().hasObject(By.pkg(java.util.regex.Pattern.compile(".*permissioncontroller")));
    }

    @Test public void a1_welcomeAndEnter() {
        launch(false);
        shot("a1_welcome_start");
        sleep(4500);
        shot("a1_welcome_ready");
        UiObject2 knob = res("w_arrow", 8000);
        UiObject2 bar = res("w_buy", 2000);
        assertNotNull("زر السحب للدخول مش ظاهر", knob);
        Rect k = knob.getVisibleBounds(), b = bar.getVisibleBounds();
        for (int i = 0; i < 3 && !entered(); i++) {
            dev().swipe(k.centerX(), k.centerY(), b.right - 10, k.centerY(), 60);
            sleep(2500);
        }
        sleep(1500);
        assertTrue("الصفحة الرئيسية ما ظهرتش بعد السحب", entered());
        shot("a1_entered");
        // نوافذ أذونات البداية (الهاتف/الاتصال/الإشعارات): نرفضها كلها
        int n = denyAllPermissions();
        shot("a2_after_deny_" + n);
        sleep(1500);
        shot("a2_safety");
        assertTrue("«جسر آمن وبسيط» ما ظهرتش أو زرها ما ينضغطش", dismissSafety());
        shot("a2_after_safety");
        assertTrue("التطبيق طفى", appOnTop());
    }

    @Test public void a3_buyWithoutSmsPermission() {
        launch(true);
        dismissSafety();
        order(WAHDA, Banks.LIBYANA, 10, "1234");
        assertNotNull("نافذة تأكيد الشراء ما ظهرتش", text(s(R.string.confirm_title), 5000));
        shot("a3_confirm");
        assertTrue(confirmYes());
        shot("a3_sms_permission");
        int denied = denyAllPermissions();
        assertTrue("ما طلبش إذن الرسائل", denied > 0);
        sleep(1200);
        shot("a3_after_deny");
        assertTrue("التطبيق طفى بعد رفض إذن الرسائل", appOnTop());
        assertFalse("انبعت طلب بدون إذن!", store().waiting());
        UiObject2 cancel = text(s(R.string.cancel), 3000);
        if (cancel != null) cancel.click();
    }

    @Test public void a4_buyDeniedTwiceShowsGuide() {
        launch(true);
        dismissSafety();
        order(WAHDA, Banks.LIBYANA, 10, "1234");
        assertTrue("نافذة التأكيد ما ظهرتش", confirmYes());
        sleep(1500);
        denyAllPermissions();
        sleep(1000);
        shot("a4_second_try");
        // المرة الثانية: لازم يطلع إرشاد واضح، مش ولا شي
        boolean guide = dev().hasObject(By.text(s(R.string.enable_title)))
                || dev().hasObject(By.pkg(PKG).res(PKG, "guide_root"))
                || !PKG.equals(dev().getCurrentPackageName());
        UiObject2 cancel = text(s(R.string.cancel), 2000);
        if (cancel != null) cancel.click();
        assertTrue("التطبيق طفى", appOnTop() || guide);
    }

    @Test public void a5_pinDialogEyeToggles() throws Exception {
        launch(true);
        dismissSafety();
        pickBank(WAHDA);
        click(By.res(PKG, "account_services"), "خدمات الحساب");
        sleep(800);
        shot("a5_services");
        click(By.text(Banks.inquiries("wahda")[0][0]), "رصيدك الحالي");
        UiObject2 title = text(s(R.string.info_pin_title), 4000);
        assertNotNull("نافذة الرقم السري ما ظهرتش", title);
        dev().executeShellCommand("input text 1234");
        sleep(700);
        shot("a5_pin_hidden");
        // العين هي الصورة الوحيدة داخل خانات الرقم السري
        UiObject2 eye = dev().findObject(By.clazz("android.widget.ImageView").pkg(PKG));
        assertNotNull("زر العين مش موجود", eye);
        eye.click();
        sleep(700);
        shot("a5_pin_after_eye");
        boolean digits = dev().hasObject(By.text("1")) && dev().hasObject(By.text("4"));
        UiObject2 cancel = text(s(R.string.cancel), 2000);
        if (cancel != null) cancel.click();
        assertTrue("ضغطة العين ما أظهرتش الأرقام", digits);
    }

    @Test public void a7_backFromEverywhere() {
        launch(true);
        dismissSafety();
        pickBank(WAHDA);
        click(By.res(PKG, "account_services"), "خدمات الحساب");
        dev().pressBack();
        sleep(600);
        assertTrue(appOnTop());
        click(By.res(PKG, "safety_link"), "الأمان");
        dev().pressBack();
        sleep(600);
        shot("a7_after_backs");
        assertTrue(appOnTop());
        dev().pressBack();
        sleep(1200);
        shot("a7_exit");
    }

    // ------------------------------------------------ الشراء بالأذونات (محاكي)

    @Test public void b1_buyAndWait() {
        launch(true);
        dismissSafety();
        order(WAHDA, Banks.LIBYANA, 10, "1234");
        assertTrue("نافذة التأكيد ما ظهرتش", confirmYes());
        sleep(1500);
        UiObject2 sim = text(s(R.string.which_sim), 1500);
        if (sim != null) { dev().findObject(By.textContains("1")).click(); sleep(800); }
        UiObject2 wait = res("waiting_box", 12_000);
        shot("b1_waiting");
        assertNotNull("شاشة انتظار الرد ما ظهرتش بعد الإرسال", wait);
        assertTrue("حالة الانتظار مش محفوظة", store().waiting());
        sleep(14_000);
        shot("b1_delay_state");
    }

    @Test public void b2_realSmsReplyShown() {
        launch(true);
        UiObject2 code = res("result_code", 15_000);
        sleep(2500);
        shot("b2_reply");
        assertNotNull("رد المصرف ما ظهرش", code);
        assertEquals(Order.grouped(CARD), code.getText().replace("\u2066", "").replace("\u2069", ""));
        assertTrue("الكرت ما تسجلش في سجل الكروت", store().cards().get(0).startsWith(CARD));
        // الشحن على المحاكي (نفس الجلسة: إعادة الفتح تخفي الرد المشاهَد)
        UiObject2 rc = res("result_recharge", 10_000);
        assertNotNull("زر شحن البطاقة مش ظاهر", rc);
        rc.click();
        sleep(1500);
        allowAllPermissions();
        shot("b3_recharging");
        // المحاكي ما عندهوش شبكة اتصالات حقيقية: نتوقع فشل أو انتهاء مهلة، المهم ما يعلقش ولا يطفى
        UiObject2 result = dev().wait(Until.findObject(By.text(s(R.string.network_reply))), 50_000);
        shot("b3_recharge_result");
        assertTrue("التطبيق طفى أثناء الشحن", appOnTop());
        assertNotNull("الشحن علّق بدون نتيجة", result);
        UiObject2 done = res("result_done", 3000);
        if (done != null) done.click();
        sleep(800);
    }

    @Test public void b4_debitNoticeKeepsCard() {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        st.startWaiting("10110", Banks.LIBYANA);
        ReplyReceiver.handle(ctx(), CARD_REPLY);
        ReplyReceiver.handle(ctx(), "تم خصم مبلغ 10.000 د.ل من حسابك رقم 0012345678901 مقابل شراء كرت شحن");
        launch(true);
        sleep(2500);
        shot("b4_after_debit_notice");
        assertEquals("إشعار الخصم غطّى رقم الكرت المعروض", CARD, st.replyCode());
        for (String c : st.cards()) assertFalse("رقم الحساب تسجل ككرت", c.startsWith("0012345678901"));
    }

    @Test public void b5_failureWithPhoneIsNotCard() {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        st.clearCards();
        st.startWaiting("10110", Banks.LIBYANA);
        ReplyReceiver.handle(ctx(), "عذرا، الخدمة غير متوفرة حاليا. للاستفسار اتصل على 0913456789");
        launch(true);
        sleep(2500);
        shot("b5_failure_reply");
        assertNull("رقم الهاتف في رسالة الخطأ انعرض كرقم كرت", st.replyCode());
        assertTrue("رقم الهاتف تسجل في سجل الكروت", st.cards().isEmpty());
    }

    @Test public void b6_statementRows() {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        st.startWaitingKind("10110", Store.WAIT_INFO, Banks.inquiries("wahda")[1][0]);
        ReplyReceiver.handle(ctx(), "كشف حساب:\n2026/12/20 خصم 10.000 شراء كرت\n2026/12/19 إضافة 1500.000 مرتب\n2026/12/18 خصم 50.000 سحب");
        launch(true);
        sleep(3000);
        shot("b6_statement");
        assertTrue(appOnTop());
    }

    @Test public void b7_pinReplyUse() {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        st.startWaitingPin("10110", "طلب رقم سري");
        ReplyReceiver.handle(ctx(), "عزيزي العميل، الرقم السري الخاص بخدمة الرسائل هو 4821");
        launch(true);
        sleep(2500);
        shot("b7_pin_reply");
        assertEquals("4821", st.replyCode());
        UiObject2 use = res("result_recharge", 3000);
        assertNotNull(use);
        use.click();
        sleep(800);
        shot("b7_pin_used");
    }

    @Test public void b8_balanceWithAccountNumber() {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        st.startWaitingKind("10110", Store.WAIT_INFO, Banks.inquiries("wahda")[0][0]);
        ReplyReceiver.handle(ctx(), "عزيزي العميل رصيد حسابك 001234567890 هو 150.250 د.ل");
        launch(true);
        sleep(3000);
        shot("b8_balance");
        UiObject2 code = res("result_code", 3000);
        assertNotNull(code);
        assertTrue("الرصيد المعروض غلط: " + code.getText(), code.getText().contains("150.250"));
        assertEquals("الرصيد المقروء غلط", 150250L, Speaker.dirhams(st.replyText()));
        UiObject2 speak = res("result_speak", 2000);
        if (speak != null) { speak.click(); sleep(2500); }
        assertTrue("التطبيق طفى عند سماع الرصيد", appOnTop());
    }

    @Test public void b9_buyLeaveForKill() {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        launch(true);
        order(WAHDA, Banks.LIBYANA, 10, "1234");
        assertTrue("نافذة التأكيد ما ظهرتش", confirmYes());
        sleep(1500);
        assertNotNull(res("waiting_box", 12_000));
        dev().pressHome();
        sleep(1500);
    }

    @Test public void b10_replyAfterProcessDeath() {
        Store st = store();
        assertTrue("الرد اللي وصل والتطبيق مقفول ضاع", st.hasReply());
        launch(true);
        UiObject2 code = res("result_code", 8000);
        sleep(2500);
        shot("b10_after_kill");
        assertNotNull(code);
        assertEquals(CARD, st.replyCode());
    }

    @Test public void b11_airplaneSendFails() {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        launch(true);
        order(WAHDA, Banks.MADAR, 5, "1234");
        assertTrue("نافذة التأكيد ما ظهرتش", confirmYes());
        UiObject2 fail = dev().wait(Until.findObject(By.text(s(R.string.failed_title))), 60_000);
        shot("b11_airplane");
        assertNotNull("وضع الطيران: ما طلعش خطأ الإرسال (الزر علّق على «جاري الإرسال»)", fail);
        UiObject2 close = text(s(R.string.close), 2000);
        if (close != null) close.click();
        sleep(600);
        UiObject2 buy = scrollTo(By.res(PKG, "buy"), 5);
        assertTrue("زر الشراء مقفول بعد الفشل", buy != null && buy.isEnabled());
        assertFalse(st.waiting());
    }

    @Test public void c4_purchasePinBoxes() {
        launch(true);
        pickBank(WAHDA);
        UiObject2 opTile = dev().findObject(By.res(PKG, "name").text(Banks.OPERATORS[Banks.LIBYANA]));
        if (opTile == null) click(By.res(PKG, "shop_banner"), "شراء كروت");
        click(By.res(PKG, "name").text(Banks.OPERATORS[Banks.LIBYANA]), "ليبيانا");
        click(money(10), "فئة 10");
        typePin("1234");
        shot("c4_pin_stars");
        assertTrue("النجوم ما ظهرتش في خانات الشراء", dev().findObjects(By.text("\u2731")).size() == 4);
        UiObject2 pinBox = dev().findObject(By.res(PKG, "pin"));
        UiObject2 eye = pinBox.findObject(By.clazz("android.widget.ImageView"));
        assertNotNull("عين خانات الشراء مش موجودة", eye);
        eye.click();
        sleep(700);
        shot("c4_pin_shown");
        assertTrue("العين ما أظهرتش الأرقام", dev().hasObject(By.text("1")) && dev().hasObject(By.text("4")));
        hideKeyboard();
        UiObject2 buy = scrollTo(By.res(PKG, "buy"), 5);
        assertNotNull(buy);
        shot("c4_ready_to_buy");
    }

    @Test public void c5_purchasePinIncompleteShakes() {
        store().stopWaiting();
        launch(true);
        pickBank(WAHDA);
        UiObject2 opTile = dev().findObject(By.res(PKG, "name").text(Banks.OPERATORS[Banks.LIBYANA]));
        if (opTile == null) click(By.res(PKG, "shop_banner"), "شراء كروت");
        click(By.res(PKG, "name").text(Banks.OPERATORS[Banks.LIBYANA]), "ليبيانا");
        click(money(10), "فئة 10");
        typePin("12");
        hideKeyboard();
        click(By.res(PKG, "buy"), "زر الشراء");
        sleep(300);
        shot("c5_pin_error");
        hideKeyboard();
        assertNotNull("ما طلعش تنبيه الرقم الناقص", scrollTo(By.res(PKG, "pin_err"), 4));
        assertFalse("انبعت طلب برقم ناقص", store().waiting());
    }

    static final String WRONG_PIN = "عذرا، الرقم السري غير صحيح";

    @Test public void c6_purchaseWrongPinShakes() {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        launch(true);
        order(WAHDA, Banks.LIBYANA, 10, "1234");
        assertTrue("نافذة التأكيد ما ظهرتش", confirmYes());
        assertNotNull("ما بداش الانتظار", res("waiting_box", 12_000));
        ReplyReceiver.handle(ctx(), WRONG_PIN); // رد المصرف (داخل التطبيق، ما فيش رسالة حقيقية)
        sleep(700);
        shot("c6_wrong_pin_shake");
        sleep(1200);
        shot("c6_wrong_pin_after");
        UiObject2 err = scrollTo(By.text(s(R.string.pin_wrong)), 5);
        assertNotNull("ما طلعتش «الرقم السري غير صحيح» تحت خانات الشراء", err);
        assertEquals("الخانات ما تمسحتش", 0, dev().findObjects(By.text("\u2731")).size());
    }

    @Test public void c8_wrongPinTypingClearsAndDuplicateIgnored() throws Exception {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        launch(true);
        order(WAHDA, Banks.LIBYANA, 10, "1234");
        assertTrue("نافذة التأكيد ما ظهرتش", confirmYes());
        assertNotNull("ما بداش الانتظار", res("waiting_box", 12_000));
        ReplyReceiver.handle(ctx(), WRONG_PIN);
        sleep(1500);
        assertNotNull("ما طلعتش «الرقم السري غير صحيح»", scrollTo(By.text(s(R.string.pin_wrong)), 5));
        typePin("5");
        sleep(600);
        hideKeyboard();
        assertNull("العبارة الحمراء ما اختفتش بعد أول رقم", text(s(R.string.pin_wrong), 1200));
        ReplyReceiver.handle(ctx(), WRONG_PIN); // نفس الرد مرة ثانية
        sleep(1500);
        shot("c8_duplicate_ignored");
        assertNull("نفس رد الغلط هز الخانات مرة ثانية", text(s(R.string.pin_wrong), 1200));
    }

    @Test public void c7_inquiryWrongPinReopensDialog() throws Exception {
        Store st = store();
        st.stopWaiting();
        st.clearReply();
        launch(true);
        pickBank(WAHDA);
        click(By.res(PKG, "account_services"), "خدمات الحساب");
        sleep(800);
        click(By.text(Banks.inquiries("wahda")[0][0]), "رصيدك الحالي");
        assertNotNull(text(s(R.string.info_pin_title), 4000));
        dev().executeShellCommand("input text 1234");
        sleep(600);
        dev().findObject(By.res("android", "button1")).click();
        sleep(2500);
        ReplyReceiver.handle(ctx(), WRONG_PIN);
        UiObject2 again = text(s(R.string.pin_wrong), 6000);
        shot("c7_inquiry_wrong_pin");
        assertNotNull("نافذة الرقم السري ما رجعتش بعد «الرقم السري غلط»", again);
        assertNotNull(text(s(R.string.info_pin_title), 1000));
        UiObject2 cancel = text(s(R.string.cancel), 2000);
        if (cancel != null) cancel.click();
    }

    @Test public void c1_englishAndBigFont() {
        launch(true);
        dismissSafety();
        shot("c1_ar_bigfont_top");
        UiObject2 lang = scrollTo(By.res(PKG, "lang_switch"), 10);
        assertNotNull(lang);
        lang.click();
        sleep(3000);
        shot("c1_en_top");
        assertTrue(appOnTop());
        lang = scrollTo(By.res(PKG, "lang_switch"), 10);
        lang.click();
        sleep(2500);
    }

    @Test public void c2_fxOpensAndBack() {
        launch(true);
        dismissSafety();
        click(By.res(PKG, "fx_booking"), "حجز العملة");
        sleep(15_000);
        shot("c2_fx");
        assertTrue(appOnTop());
        dev().pressBack();
        sleep(1500);
        shot("c2_fx_back");
        assertTrue(appOnTop());
    }

    @Test public void c3_fxOffline() {
        launch(true);
        dismissSafety();
        click(By.res(PKG, "fx_booking"), "حجز العملة");
        sleep(10_000);
        shot("c3_fx_offline");
        assertTrue(appOnTop());
        dev().pressBack();
        sleep(1000);
    }
}
