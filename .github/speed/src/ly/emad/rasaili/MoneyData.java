package ly.emad.rasaili;

import java.util.Random;

/** رسائل مصارف وشركات مخترعة بالكامل، بكل الأشكال اللي يحسبها الملخص: لصالح، إيداع، راتب، مكررة، حساباتي، رموز. */
final class MoneyData {
    static final String[] SVC = {"Wahda Bank", "ATIB", "NCB", "Sahara Bank", "AlWaha", "16666", "Libyana", "Almadar", "LTT", "Google", "Moamalat", "151"};
    static final String[] PAYEE = {"محطة وقود الهواري", "سوق المدينة", "شركة ليبيانا للهاتف المحمول", "مطعم البحر", "صيدلية الشفاء", "متجر النور", "أسامة سالم الورفلي", "Khaled Haddad", "سالم المخترع التجريبي", "حساب 0012345521", "شركة الأمل ش.م.ل"};
    /** حساباتي للتجارب (مخترعة): اسم ورقم حساب. */
    static final String OWN = "سالم المخترع التجريبي\n0012345521";

    static String ar(String s) { StringBuilder b = new StringBuilder(); for (char ch : s.toCharArray()) b.append(ch >= '0' && ch <= '9' ? (char) ('٠' + (ch - '0')) : ch == ',' ? '٬' : ch == '.' ? '٫' : ch); return b.toString(); }

    static String amt(Random r) {
        int k = r.nextInt(100);
        String s = k < 70 ? (5 + r.nextInt(300)) + "." + (100 + r.nextInt(899)) : k < 90 ? (300 + r.nextInt(690)) + ".000" : (1 + r.nextInt(9)) + "," + (100 + r.nextInt(899)) + ".500";
        return r.nextInt(12) == 0 ? ar(s) : s;
    }

    static String body(Random r, String from) {
        int k = r.nextInt(100); String a = amt(r), bal = (1 + r.nextInt(20)) + "," + (100 + r.nextInt(899)) + ".000";
        switch (from) {
            case "Google": return "رمز التحقق: " + (100000 + r.nextInt(899999)) + " لا تشاركه مع أحد";
            case "151": return "عرض خاص: اشترك الآن واربح جائزة مع باقات الإنترنت";
            case "Libyana": case "Almadar": case "LTT":
                if (k < 35) return "عزيزي المشترك، تم تعبئة 10.000 دينار بتاريخ 19-12-2026 رصيدك الأساسي هو " + (1 + r.nextInt(80)) + "." + (100 + r.nextInt(899)) + " دينار";
                if (k < 55) return "متبقي في باقتك " + (1 + r.nextInt(9)) + "." + r.nextInt(9) + " جيجا من 10 جيجا، تنتهي بتاريخ " + (1 + r.nextInt(28)) + "/" + (1 + r.nextInt(12)) + "/2027";
                if (k < 65) return "لديك " + (1 + r.nextInt(200)) + " دقيقة متبقية من 300 دقيقة. الباقة صالحة حتى 2027-0" + (1 + r.nextInt(9)) + "-22";
                if (k < 70) return "متبقي " + (1 + r.nextInt(90)) + " رسالة من 100 رسالة";
                if (k < 80) return "عزيزي المشترك، باقتك تنتهي بعد " + (1 + r.nextInt(9)) + " أيام";
                if (k < 90) return "لديك مكالمة فائتة من الرقم 09" + (10000000 + r.nextInt(89999999));
                return "شكراً لتقييمك، في إطار سعينا لتحسين خدماتنا، نرجو منك تقييم تجربتك";
            default: // مصارف
                if (k < 42) return "تم خصم " + a + " د.ل من حسابكم لصالح " + PAYEE[r.nextInt(PAYEE.length)] + ". رصيدكم " + bal + " د.ل";
                if (k < 50) return "خصم بقيمة " + a + " د.ل لصالح " + SpeedData.F[r.nextInt(SpeedData.F.length)] + " " + SpeedData.L[r.nextInt(SpeedData.L.length)] + " بتاريخ 2026-12-20 الرصيد المتاح " + bal + " د.ل";
                if (k < 60) return "تم خصم " + a + " د.ل من حسابكم. رصيدكم " + bal + " د.ل";
                if (k < 72) return "تم إيداع " + a + " د.ل في حسابكم. رصيدكم الحالي " + bal + " د.ل";
                if (k < 76) return "تحويل وارد بقيمة " + a + " د.ل من سالم المخترع التجريبي إلى حسابكم";
                if (k < 82) return "رمز التحقق لعملية شراء بقيمة 600.000 د.ل لصالح متجر النور هو " + (100000 + r.nextInt(899999));
                if (k < 90) return "Your account was debited " + a + " LYD. Balance " + bal + " LYD";
                if (k < 95) return "يسعدنا دعوتكم لزيارة جناحنا في المعرض";
                return "عزيزنا العميل\nتم تحديث بيانات بطاقتكم\u200F بنجاح، للاستفسار اتصل على 1515";
        }
    }

    static String salary(Random r) { return "تم إيداع راتبك بقيمة " + (2 + r.nextInt(3)) + "," + (100 + r.nextInt(899)) + ".000 د.ل. رصيدكم " + (5 + r.nextInt(5)) + ",000.000 د.ل"; }
}
