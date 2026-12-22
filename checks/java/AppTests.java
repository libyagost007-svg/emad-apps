package ly.emad.cards;

import java.util.List;

/** اختبارات منطق جسر (بدون أندرويد): تصنيف الردود، كشف الحركات، الرقم السري، رمز المركزي. */
public class AppTests {
    static int fails;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : " :: " + detail));
        if (!cond) fails++;
    }

    static final String STATEMENT = "اخر ثلاث حركات:\n1) خصم : 85.5\nمشتريات موبي كاش اون لاين\nالتاريخ : 2026-12-10\nالرصيد : 41.25\n\n"
            + "2) خصم : 85.5\nمشتريات موبي كاش اون لاين\nالتاريخ : 2026-12-10\nالرصيد : 126.75\n\n"
            + "3) خصم : 10\nشراء كرت ليبيانا رقمي\nالتاريخ : 2026-12-10\nالرصيد : 212.25";
    static final String CARD = "تم شراء كرت ليبيانا فئة 10 د.ل بنجاح. رقم الكرت: 12345678901234";
    static final String BALANCE_WITH_ACCOUNT = "رصيد حسابك رقم 0011234567890 هو 41.25 د.ل";
    static final String FAIL = "عذرا رصيدك غير كاف لإتمام العملية";
    static final String DEDUCTION = "تم خصم 10.000 د.ل من حسابك مقابل شراء كرت ليبيانا";

    static void kind(String name, String text, int latest, boolean cardReq, boolean infoReq, int want) {
        int got = ReplyReceiver.kindOf(text, latest, cardReq, infoReq);
        check("reply type: " + name, got == want, "got " + got + " want " + want);
    }

    public static void main(String[] a) {
        int C = Store.WAIT_CARD, I = Store.WAIT_INFO, P = Store.WAIT_PIN;
        // تصنيف الردود (الحالة اللي بلّغ عنها: كرت ثم استعلام، ووصل رد الكرت بعد الكشف)
        kind("card reply after a later inquiry is a card", CARD, I, true, false, C);
        kind("statement reply stays an inquiry", STATEMENT, I, true, true, I);
        kind("statement after a later card request is an inquiry", STATEMENT, C, false, true, I);
        kind("balance with account number is not a card", BALANCE_WITH_ACCOUNT, I, true, true, I);
        kind("balance after a later card request is an inquiry", BALANCE_WITH_ACCOUNT, C, true, true, I);
        kind("card failure stays with the card request", FAIL, C, true, true, C);
        kind("deduction notice with no inquiry stays with the card", DEDUCTION, C, true, false, C);
        kind("plain card reply", CARD, C, true, false, C);
        kind("card reply while a PIN request is latest", CARD, P, true, false, C);
        kind("no card pending: card-looking text keeps latest type", CARD, I, false, true, I);

        // كشف آخر 3 حركات (صيغة رسالة مصرف الوحدة، بأرقام وهمية)
        List<TxList.Tx> t = TxList.parse(STATEMENT);
        check("statement: 3 transactions", t != null && t.size() == 3, "got " + (t == null ? null : t.size()));
        if (t != null && t.size() == 3) {
            check("statement: amounts", "85.5".equals(t.get(0).amount) && "85.5".equals(t.get(1).amount) && "10".equals(t.get(2).amount), t.get(0).amount + "," + t.get(1).amount + "," + t.get(2).amount);
            check("statement: balances", "41.25".equals(t.get(0).bal) && "126.75".equals(t.get(1).bal) && "212.25".equals(t.get(2).bal), t.get(0).bal + "," + t.get(1).bal + "," + t.get(2).bal);
            check("statement: dates", "2026-12-10".equals(t.get(0).date) && "2026-12-10".equals(t.get(2).date), t.get(0).date);
            check("statement: all debits", t.get(0).debit && t.get(1).debit && t.get(2).debit, "");
            check("statement: description", "شراء كرت ليبيانا رقمي".equals(t.get(2).desc), String.valueOf(t.get(2).desc));
        }
        check("balance reply is not a statement", TxList.parse(BALANCE_WITH_ACCOUNT) == null || TxList.parse(BALANCE_WITH_ACCOUNT).size() < 2, "");

        // رقم الكرت
        check("card code found", "12345678901234".equals(Order.cardCode(CARD)), String.valueOf(Order.cardCode(CARD)));
        check("no card code in statement", Order.cardCode(STATEMENT) == null, String.valueOf(Order.cardCode(STATEMENT)));
        check("card words: card reply", Order.mentionsCard(CARD), "");
        check("card words: balance reply has none", !Order.mentionsCard(BALANCE_WITH_ACCOUNT), "");
        check("failure detected", Order.failure(FAIL), "");
        check("success is not failure", !Order.failure(CARD), "");

        // 8.41: أرقام الهواتف ورقم الحساب مش كروت
        String failPhone = "عذرا، الخدمة غير متوفرة حاليا. للاستفسار اتصل على 0913456789";
        check("phone in failure is not a card", Order.cardCode(failPhone) == null, String.valueOf(Order.cardCode(failPhone)));
        check("intl phone is not a card", Order.cardCode("للاستفسار 00218913456789") == null, "");
        String debit = "تم خصم 10 دينار من حسابك رقم 0012345678901 مقابل شراء كرت ليبيانا";
        check("account number in debit notice is not a card", Order.cardCode(debit) == null, String.valueOf(Order.cardCode(debit)));
        check("account number in balance is not a card", Order.cardCode(BALANCE_WITH_ACCOUNT) == null, String.valueOf(Order.cardCode(BALANCE_WITH_ACCOUNT)));
        check("card still found next to a phone", "12345678901234".equals(Order.cardCode("رقم الكرت 12345678901234 للاستفسار 0913456789")), "");
        check("CBL code skips sender number", "48213".equals(FxOtp.otpFrom("من 19564: رمز التحقق 48213")), String.valueOf(FxOtp.otpFrom("من 19564: رمز التحقق 48213")));

        // 8.42: رد «الرقم السري غلط» يهز الخانات
        check("wrong PIN: Arabic", Order.wrongPin("عذرا، الرقم السري غير صحيح"), "");
        check("wrong PIN: error in PIN", Order.wrongPin("خطأ في الرقم السري، حاول مرة أخرى"), "");
        check("wrong PIN: English", Order.wrongPin("Invalid PIN. Please try again"), "");
        check("not wrong PIN: low balance", !Order.wrongPin(FAIL), "");
        check("not wrong PIN: card reply", !Order.wrongPin(CARD), "");
        check("not wrong PIN: PIN reply", !Order.wrongPin("الرقم السري الخاص بخدمة الرسائل هو 4821"), "");

        // الرقم السري: 4 أرقام بالضبط (نفس شرط الخانات الأربع)
        check("PIN 1234 valid", Order.validPin("1234"), "");
        check("PIN 123 incomplete", !Order.validPin("123"), "");
        check("PIN 12345 too long", !Order.validPin("12345"), "");
        check("PIN with letter rejected", !Order.validPin("12a4"), "");

        // رمز منصة المركزي (5 أرقام)
        check("CBL code in Arabic message", "48213".equals(FxOtp.otpFrom("رمز التحقق الخاص بك هو 48213")), String.valueOf(FxOtp.otpFrom("رمز التحقق الخاص بك هو 48213")));
        check("CBL code in English message", "90817".equals(FxOtp.otpFrom("Your code: 90817. Valid 5 min")), String.valueOf(FxOtp.otpFrom("Your code: 90817. Valid 5 min")));
        check("CBL code not taken from a longer number", "48213".equals(FxOtp.otpFrom("رمز التأكيد 48213 للهاتف 0912345678")), String.valueOf(FxOtp.otpFrom("رمز التأكيد 48213 للهاتف 0912345678")));
        check("no code in a message without numbers", FxOtp.otpFrom("مرحبا بك في المنصة") == null, "");

        // اكتشاف واجهة النظام (القاعدة على محور الواجهة لا الموديل)
        dev("Samsung Galaxy A54", "samsung", "samsung", new String[0][], DevFam.Family.SAMSUNG);
        dev("Redmi MIUI", "Xiaomi", "Redmi", new String[][]{{"ro.miui.ui.version.name", "V14"}}, DevFam.Family.XIAOMI);
        dev("Poco HyperOS", "Xiaomi", "POCO", new String[][]{{"ro.mi.os.version.name", "OS2.0"}}, DevFam.Family.XIAOMI);
        dev("Redmi by brand only", "Xiaomi", "Redmi", new String[0][], DevFam.Family.XIAOMI);
        dev("Oppo ColorOS", "OPPO", "OPPO", new String[][]{{"ro.build.version.oplusrom", "15"}}, DevFam.Family.OPPO);
        dev("realme", "realme", "realme", new String[0][], DevFam.Family.OPPO);
        dev("OnePlus", "OnePlus", "OnePlus", new String[0][], DevFam.Family.OPPO);
        dev("vivo Funtouch", "vivo", "vivo", new String[][]{{"ro.vivo.os.name", "Funtouch"}}, DevFam.Family.VIVO);
        dev("iQOO", "vivo", "iQOO", new String[0][], DevFam.Family.VIVO);
        dev("Tecno HiOS", "TECNO", "TECNO", new String[0][], DevFam.Family.TRANSSION);
        dev("Infinix", "INFINIX", "Infinix", new String[0][], DevFam.Family.TRANSSION);
        dev("itel", "itel", "itel", new String[0][], DevFam.Family.TRANSSION);
        dev("Huawei EMUI", "HUAWEI", "HUAWEI", new String[][]{{"ro.build.version.emui", "EmotionUI_12"}}, DevFam.Family.HUAWEI);
        dev("Honor MagicOS", "HONOR", "HONOR", new String[0][], DevFam.Family.HUAWEI);
        dev("Pixel stock", "Google", "google", new String[0][], DevFam.Family.STOCK);
        dev("Motorola stock", "motorola", "motorola", new String[0][], DevFam.Family.STOCK);
        dev("Nokia stock", "HMD Global", "Nokia", new String[0][], DevFam.Family.STOCK);
        // سامسونج يسبق أي شيء آخر؛ وخاصية شاومي تغلب حتى لو الماركة غير معروفة
        dev("unknown brand with MIUI prop", "Foo", "Bar", new String[][]{{"ro.miui.ui.version.name", "V13"}}, DevFam.Family.XIAOMI);

        System.exit(fails == 0 ? 0 : 1);
    }

    static void dev(String name, String manufacturer, String brand, String[][] props, DevFam.Family want) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (String[] kv : props) m.put(kv[0], kv[1]);
        DevFam.Family got = DevFam.familyOf(manufacturer, brand, k -> m.get(k));
        check("device family: " + name, got == want, "got " + got + " want " + want);
    }
}
