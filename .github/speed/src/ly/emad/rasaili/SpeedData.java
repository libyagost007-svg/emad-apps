package ly.emad.rasaili;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;

/** بيانات مخترعة بالكامل للقياس: أسماء عربية ولاتينية، ورسائل عادية ومصارف وشركات. */
final class SpeedData {
    static final String[] F = {"محمد", "أحمد", "علي", "عبدالله", "سالم", "خالد", "إبراهيم", "يوسف", "عمر", "مصطفى", "فاطمة", "مريم", "عائشة", "خديجة", "نجوى", "هدى", "آمال", "إسماعيل", "أسامة", "عبدالسلام", "منى", "سعاد", "رمضان", "فرج", "صالح", "ونيس", "حمزة", "طارق", "وليد", "زياد"};
    static final String[] M = {"محمد", "علي", "سعد", "حسن", "مفتاح", "عبدالقادر", "جمعة", "ميلاد", "الصادق", "منصور", "بشير", "المبروك"};
    static final String[] L = {"الورفلي", "العبيدي", "المغربي", "الفيتوري", "الزوي", "العوامي", "البرغثي", "الترهوني", "القذافي", "المصراتي", "الدرسي", "الشريف", "بوزيد", "التاجوري", "الزنتاني", "العقوري", "الكاديكي", "المسماري", "الفاخري", "شنيب"};
    static final String[] LF = {"Mohamed", "Ahmed", "Ali", "Sara", "Omar", "Khaled", "Mona", "Youssef", "Hana", "Tarek", "Salma", "Nader"};
    static final String[] LL = {"Alsharif", "Ben Ali", "Elmahdi", "Mansour", "Swehli", "Karim", "Haddad", "Zentani", "Fathi", "Garage", "Clinic", "Office"};
    static final String[] W = {"السلام", "عليكم", "كيف", "الحال", "اليوم", "بكرة", "الاجتماع", "الساعة", "تمام", "وصلت", "البيت", "السوق", "الملف", "جاهز", "نكلمك", "شكراً", "إن شاء الله", "الموعد", "المستشفى", "المدرسة", "السيارة", "القهوة", "العشاء", "ok", "meeting", "please", "call", "tomorrow", "الحساب", "الفاتورة", "رحلة", "طرابلس", "بنغازي", "المكتب", "مُهم", "سؤال", "الجواب"};
    static final String[] SVC = {"Wahda Bank", "ATIB", "Libyana", "Almadar", "LTT", "Google", "WhatsApp", "NCB", "Sahara Bank", "Moamalat"};

    final List<String[]> contacts = new ArrayList<>(); // {الاسم، الرقم}
    final List<String> unknown = new ArrayList<>();

    SpeedData(int n) {
        Random r = new Random(7);
        LinkedHashSet<String> nums = new LinkedHashSet<>();
        while (nums.size() < n + 250) nums.add("09" + (1 + r.nextInt(5)) + String.format(java.util.Locale.US, "%07d", 1000000 + r.nextInt(8999999)));
        int i = 0;
        for (String num : nums) {
            if (i++ >= n) { unknown.add(num); continue; }
            String nm = r.nextInt(10) < 7 ? F[r.nextInt(F.length)] + " " + M[r.nextInt(M.length)] + " " + L[r.nextInt(L.length)]
                    : LF[r.nextInt(LF.length)] + " " + LL[r.nextInt(LL.length)];
            contacts.add(new String[]{nm, num});
        }
    }

    static String sentence(Random r, int words) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < words; i++) { if (i > 0) b.append(' '); b.append(W[r.nextInt(W.length)]); }
        return b.toString();
    }

    static String body(Random r, String from) {
        if (from.equals("Wahda Bank") || from.equals("ATIB") || from.equals("NCB") || from.equals("Sahara Bank") || from.equals("Moamalat")) {
            String amt = (10 + r.nextInt(900)) + "." + (100 + r.nextInt(899));
            switch (r.nextInt(3)) {
                case 0: return "تم خصم " + amt + " د.ل من حسابكم لصالح " + F[r.nextInt(F.length)] + " " + L[r.nextInt(L.length)] + ". رصيدكم " + (1000 + r.nextInt(9000)) + ".000 د.ل";
                case 1: return "تم إيداع " + amt + " د.ل في حسابكم. رصيدكم " + (1000 + r.nextInt(9000)) + ".000 د.ل";
                default: return "Your account was debited " + amt + " LYD. Balance " + (1000 + r.nextInt(9000)) + ".500 LYD";
            }
        }
        if (from.equals("Google") || from.equals("WhatsApp")) return "رمز التحقق: " + (100000 + r.nextInt(899999)) + " لا تشاركه مع أحد";
        return sentence(r, 4 + r.nextInt(28));
    }
}
