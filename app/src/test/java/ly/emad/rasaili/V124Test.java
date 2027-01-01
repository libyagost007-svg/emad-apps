package ly.emad.rasaili;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** 1.24: كل رقم في الرسالة ينتسخ وقت البحث. كل الأرقام هنا مخترعة. */
public class V124Test {
    private static String show(List<Find.Item> l) {
        StringBuilder b = new StringBuilder();
        for (Find.Item i : l) b.append(b.length() > 0 ? " | " : "").append(i.value).append('/').append(i.type);
        return b.toString();
    }
    private static void find(String text, String want) { assertEquals(text, want, show(Find.all(text, true, true))); }
    private static void chat(String text, String want) { assertEquals(text, want, show(Find.all(text, false, true))); }

    @Test public void shortNumbers() {
        find("السلام عليكم، قيد 7654321", "7654321/5");
        find("7654321", "7654321/5");
        find("صالة 5 دور 12 والرقم 804", "5/5 | 12/5 | 804/5");
        find("قيد7654321الواحة", "7654321/5"); // لازق في الحروف
        chat("السلام عليكم، قيد 7654321", "7654321/5");
        chat("صالة 5 دور 12 والرقم 804", "");
    }

    @Test public void knownKindsStay() {
        String t = "حوّل على حسابي 0123456789012 في الواحة، ولو فيه حاجة كلمني على 0925112349، والمبلغ 1,240.500 د.ل";
        find(t, "0123456789012/1 | 0925112349/2 | 1240.500/3");
        chat(t, "0123456789012/1 | 0925112349/2 | 1240.500/3");
        find("الآيبان LY38 0210 0100 0000 0012 3456 7", "LY38021001000000001234567/4");
        find("كلمني +218 92-5112349 أو ٠٩١٦٥٩٥١٧٤", "0925112349/2 | 0916595174/2");
        find("خصم 500 دينار و 3250.000LYD", "500/3 | 3250.000/3");
    }

    @Test public void dateTime() {
        find("الجرد من 1/1/2026حتى اليوم", "1/1/2026/6");
        find("يوم 19-12-2026 الساعة 02:19:37 أو 9:30", "19-12-2026/6 | 02:19:37/7 | 9:30/7");
        find("2026-12-19", "2026-12-19/6");
        find("الدوام 10:30-12:45", "10:30/7 | 12:45/7");
        find("كشف سنة 2025", "2025/5");
        chat("يوم 19-12-2026 الساعة 02:19 كشف سنة 2025", "");
    }

    @Test public void separators() {
        find("القيمة 120.5 والمجموع 1,250.500 و 12,500", "120.5/5 | 1250.500/5 | 12500/5");
        find("الأرقام 12,34,567", "12/5 | 34/5 | 567/5");
        find("كتاب رقم 118/2026", "118/2026/5");
        find("فاتورة 2026-118", "2026-118/5");
        find("1-7654321\n2-7654322", "1/5 | 7654321/5 | 2/5 | 7654322/5");
        find("1.7654321", "1/5 | 7654321/5");
        find("7654321-7654322", "7654321/5 | 7654322/5");
        find("7654321،7654322", "7654321/5 | 7654322/5");
        find("7654321 7654322", "7654321/5 | 7654322/5");
        find("7654321.", "7654321/5");
        find("رقم:7654321", "7654321/5");
        find("1234 5678 9012", "123456789012/1");
        find("نسبة 10% وفوق", "10/5");
    }

    @Test public void arabicDigits() {
        find("قيد ٧٦٥٤٣٢١ يوم ١٩/١٢/٢٠٢٦", "7654321/5 | 19/12/2026/6");
        find("المجموع ١٬٢٥٠٫٥٠٠", "1250.500/5");
        find("قيد ۷۶۵۴۳۲۱", "7654321/5");
        List<Find.Item> l = Find.all("قيد ٧٦٥٤٣٢١ تم", true, true);
        assertEquals(4, l.get(0).start); assertEquals(11, l.get(0).end);
        l = Find.all("\u200Fقيد \u200E7654321", true, true); // علامات الاتجاه ما تزحزحش المكان
        assertEquals(6, l.get(0).start); assertEquals(13, l.get(0).end);
    }

    @Test public void codesCardsLinks() {
        find("رمز التحقق 482913", "482913/5");
        chat("رمز التحقق 482913", ""); // تحتها زر «نسخ الرمز»
        assertEquals("482913/5", show(Find.all("رمز التحقق 482913", false, false))); // رسالة مبعوتة: ما تحتها أزرار
        find("رقم الكرت: 1234 5678 9012 3456", "1234567890123456/8");
        find("رقم الكرت: 1234-5678-9012-3456", "1234567890123456/8");
        chat("رقم الكرت: 1234 5678 9012 3456", "");
        find("اطلب *121*1*1# أو *100#", "*121*1*1#/10 | *100#/10");
        find("الحساب ****4321", "4321/5");
        chat("الحساب ****4321", "");
        find("https://maps.google.com/?q=32.11712,20.06893&x=12345678901 وقيد 7654321", "7654321/5");
        find("ali1985@example.com", "");
        find("مرجع FT26365AB12", "FT26365AB12/9");
        find("No7654321 و iPhone15", "7654321/5 | 15/5");
        find("2000mg", "2000/5");
        find("رقم 1️⃣ فقط", "");
    }

    @Test public void nothingBreaks() {
        find("", ""); find(null, ""); find("كلام من غير أرقام", "");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 6000; i++) b.append(i % 7).append(i % 3 == 0 ? "." : i % 3 == 1 ? "," : ":");
        long t = System.nanoTime(); Find.all(b.toString(), true, true); Find.all(b.toString().replaceAll("\\D", ""), true, true);
        assertTrue("slow: " + (System.nanoTime() - t) / 1e6, System.nanoTime() - t < 3e9);
        for (Find.Item i : Find.all("أ1ب22ج333 4,5 6:7 8/9 *1# x1y2z3a4", true, true)) assertTrue(i.end > i.start);
        // ما فيش رقم داخل في رقم
        List<Find.Item> l = Find.all("0123456789012-01 و +218925112349 و 1,2 و 12:61 و 1-2-3", true, true);
        for (int i = 1; i < l.size(); i++) assertTrue(l.get(i).start >= l.get(i - 1).end);
    }
}
