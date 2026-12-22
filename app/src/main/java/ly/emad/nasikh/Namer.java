package ly.emad.nasikh;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** يستخرج اسم الملف من موضوع المستند بعد قراءة نصّه. */
public final class Namer {
    private Namer() {}

    private static final Pattern SUBJECT = Pattern.compile("^[^\\p{L}\\p{N}]{0,3}(?:ال)?(?:موضوع|موضوغ|موصوع)\\s*[:/;؛.\\-/]*\\s*(.*)$");
    private static final Pattern SUBJECT_IN = Pattern.compile("(?:^|\\s)الموضوع\\s*[:/؛]\\s*(.+)$");
    private static final Pattern ABOUT = Pattern.compile("^[^\\p{L}\\p{N}]{0,3}((?:بشان|بخصوص)\\s+.+)$");
    private static final Pattern SUBJECT_EN = Pattern.compile("^[^\\p{L}\\p{N}]{0,3}(?:subject|re)\\s*[:\\-]\\s*(.+)$", Pattern.CASE_INSENSITIVE);
    private static final String[] TYPES = {
        "كشف حساب", "فاتوره", "ايصال", "عقد", "شهاده", "قرار", "محضر", "تقرير", "تعميم", "منشور", "مذكره", "بطاقه", "رخصه", "جواز سفر",
        "توكيل", "افاده", "اقرار", "تعهد", "كشف", "استماره", "نموذج", "السيره الذاتيه", "سيره ذاتيه", "اذن", "امر", "تكليف", "اخطار", "انذار",
        "عرض سعر", "عرض اسعار", "قائمه", "جدول", "وصفه", "خطاب", "طلب", "اشعار", "سند", "ميزانيه", "خطه", "اتفاقيه", "تفويض",
        "invoice", "receipt", "contract", "certificate", "report", "statement", "curriculum vitae", "resume", "passport", "agreement", "quotation", "purchase order", "memo"};
    private static final Pattern SKIP = Pattern.compile("^[^\\p{L}\\p{N}]*(?:بسم الله|دوله ليبيا|ليبيا|التاريخ|الموافق|السيد|السيده|الساده|الاخ|السلام عليكم|بعد التحيه|تحيه|الرقم|رقم|الاشاري|الرقم الاشاري|ص\\s*\\.?\\s*ب|هاتف|page|date|tel|صفحه).*", Pattern.CASE_INSENSITIVE);

    static String norm(String s) {
        String t = s.replaceAll("[\\u064B-\\u0652\\u0640\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]", "")
                .replaceAll("[أإآٱ]", "ا").replace('ة', 'ه').replace('ى', 'ي').replace('ئ', 'ي').replace('ؤ', 'و').toLowerCase().trim();
        // الأرقام الهندية (١٢٣ و۱۲۳) نفس الأرقام العادية في البحث
        StringBuilder b = new StringBuilder(t.length()); for (int i = 0; i < t.length(); i++) { char c = t.charAt(i); b.append(c >= '\u0660' && c <= '\u0669' ? (char) ('0' + c - '\u0660') : c >= '\u06F0' && c <= '\u06F9' ? (char) ('0' + c - '\u06F0') : c); }
        return b.toString();
    }

    static String clean(String s) {
        String t = s.replaceAll("[\\u0640\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]", "").replaceAll("[\\\\/:*?\"<>|\\r\\n\\t_«»\\[\\]{}~^=+•©®]+", " ").replaceAll("\\s+", " ").trim();
        t = t.replaceAll("^[\\s.,،؛;:\\-–—'`|!]+|[\\s.,،؛;:\\-–—'`|!]+$", "");
        if (t.length() > 60) { int k = t.lastIndexOf(' ', 60); t = t.substring(0, k > 20 ? k : 60).trim(); }
        return t;
    }

    /** لو السطر فيه عربي: نشيل الكلمات اللاتينية والأرقام القصيرة الشاردة (مربعات الاختيار تنقرا 2 أو 0). */
    static String arabicOnly(String s) {
        if (!s.matches("(?s).*[\\u0600-\\u06FF].*")) return s;
        return s.replaceAll("[A-Za-z][A-Za-z.&'-]*", " ").replaceAll("(?<![\\p{N}/.-])\\p{N}{1,2}(?![\\p{N}/.-])", " ").replaceAll("(?<=[\\u0600-\\u06FF])\\p{N}{1,2}\\b", " ").replaceAll("\\s+", " ").trim();
    }

    static int letters(String s) { int n = 0; for (int i = 0; i < s.length(); i++) if (Character.isLetter(s.charAt(i))) n++; return n; }
    static boolean good(String s) { int l = letters(s); return l >= 4 && l * 10 >= s.replace(" ", "").length() * 6; }

    private static final Pattern ORG = Pattern.compile(".*(?:شركه|مصرف|بنك|وزاره|مؤسسه|جامعه|مستشفي|مدرسه|اداره|مكتب|هيئه|جهاز|مركز|بلديه|نقابه|جمعيه|محكمه|نيابه|company|bank|ministry|university|hospital|corporation|ltd|inc).*", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE = Pattern.compile("(?<![\\p{N}])(\\p{N}{1,2})\\s*[/\\-.]\\s*(\\p{N}{1,2})\\s*[/\\-.]\\s*(\\p{N}{4})(?![\\p{N}])|(?<![\\p{N}])(\\p{N}{4})\\s*[/\\-.]\\s*(\\p{N}{1,2})\\s*[/\\-.]\\s*(\\p{N}{1,2})(?![\\p{N}])");

    /** تاريخ الورقة كما هو مكتوب فيها (يوم-شهر-سنة)، أو null. */
    static String dateIn(List<String> raw) {
        for (String l : raw) {
            Matcher m = DATE.matcher(norm(l)); if (!m.find()) continue;
            int d, mo, y;
            if (m.group(1) != null) { d = Integer.parseInt(m.group(1)); mo = Integer.parseInt(m.group(2)); y = Integer.parseInt(m.group(3)); }
            else { y = Integer.parseInt(m.group(4)); mo = Integer.parseInt(m.group(5)); d = Integer.parseInt(m.group(6)); }
            if (d >= 1 && d <= 31 && mo >= 1 && mo <= 12 && y >= 1950 && y <= 2100) return String.format(java.util.Locale.US, "%02d-%02d-%d", d, mo, y);
        }
        return null;
    }

    /** اسم الجهة: سطر من أول الورقة فيه شركة أو مصرف أو وزارة… */
    static String orgIn(List<String> raw) {
        for (int i = 0; i < Math.min(raw.size(), 6); i++) {
            String c = clean(arabicOnly(raw.get(i))); if (c.isEmpty()) c = clean(raw.get(i));
            String n = norm(c); int w = c.split(" ").length;
            if (good(c) && w >= 2 && w <= 6 && ORG.matcher(n).matches() && !SKIP.matcher(n).matches()) return c;
        }
        return null;
    }

    /** عناوين مقترحة يختار منها المستخدم: الموضوع، الموضوع مع الجهة، الموضوع مع تاريخ الورقة، وبالتاريخ بس.
     *  today: تاريخ المسح (يوم-شهر-سنة) للاقتراح الأخير. */
    public static List<String> suggestions(List<String> raw, List<Integer> height, String today) {
        List<String> out = new ArrayList<>();
        String s = suggest(raw, height), org = orgIn(raw), date = dateIn(raw);
        if (s != null) {
            out.add(s);
            if (org != null && !norm(s).contains(norm(org)) && (s + " - " + org).length() <= 70) out.add(s + " - " + org);
            if (date != null) out.add(s + " " + date);
        } else {
            // ما فيش موضوع واضح: أكبر سطرين في أعلى الورقة
            List<Integer> idx = new ArrayList<>();
            for (int i = 0; i < Math.min(raw.size(), 10); i++) { String c = clean(raw.get(i)); int w = c.split(" ").length; if (good(c) && w >= 2 && w <= 9 && !SKIP.matcher(norm(c)).matches()) idx.add(i); }
            idx.sort((a, b) -> Integer.compare(b < height.size() ? height.get(b) : 0, a < height.size() ? height.get(a) : 0));
            for (int k = 0; k < Math.min(2, idx.size()); k++) out.add(clean(raw.get(idx.get(k))));
            if (org != null && !out.contains(org)) out.add(org);
        }
        out.add("مستند " + (date != null && s == null ? date : today));
        List<String> uniq = new ArrayList<>(); for (String t : out) { String c = clean(t); if (!c.isEmpty() && !uniq.contains(c)) uniq.add(c); }
        return uniq.size() > 4 ? uniq.subList(0, 4) : uniq;
    }

    /** @return الاسم المقترح، أو null إن لم يوجد موضوع واضح. */
    public static String suggest(List<String> raw, List<Integer> height) {
        List<String> ls = new ArrayList<>(); List<Integer> hs = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) { String t = raw.get(i).trim(); if (t.length() > 1) { ls.add(t); hs.add(i < height.size() ? height.get(i) : 0); } }
        for (int i = 0; i < ls.size(); i++) {
            String o = ls.get(i).replaceAll("[\\u064B-\\u0652\\u0640\\u200E\\u200F\\u202A-\\u202E]", "").trim(), n = norm(o);
            // التطبيع لا يغيّر الطول بعد حذف التشكيل، فمواضع المطابقة صالحة على الأصل
            for (Pattern p : new Pattern[]{SUBJECT, SUBJECT_IN, ABOUT, SUBJECT_EN}) {
                Matcher m = p.matcher(n); boolean hit = p == SUBJECT_IN ? m.find() : m.matches(); if (!hit) continue;
                String v = n.length() == o.length() ? clean(o.substring(m.start(1))) : clean(m.group(1));
                if (good(v)) return v;
                if (p == SUBJECT && i + 1 < ls.size() && good(clean(ls.get(i + 1)))) return clean(ls.get(i + 1));
            }
        }
        int top = Math.max(6, ls.size() / 2);
        for (int i = 0; i < Math.min(ls.size(), top); i++) {
            String n = norm(ls.get(i)).replaceAll("^[^\\p{L}\\p{N}]+", ""); if (n.split("\\s+").length > 8) continue;
            // السطر قد يبدأ بكلام لاتيني (اسم الجهة) قبل نوع المستند: نشيله ونفحص من جديد
            String ar = arabicOnly(ls.get(i)), na = norm(ar).replaceAll("^[^\\p{L}\\p{N}]+", "");
            for (String t : TYPES) if ((na.equals(t) || na.startsWith(t + " ") || na.startsWith("ال" + t)) && good(clean(ar))) return clean(ar);
            for (String t : TYPES) if ((n.equals(t) || n.startsWith(t + " ") || n.startsWith("ال" + t)) && good(clean(ls.get(i)))) return clean(ls.get(i));
        }
        int best = -1; double bs = 0, avg = 0; for (int h : hs) avg += h; avg /= Math.max(1, hs.size());
        for (int i = 0; i < Math.min(ls.size(), top); i++) {
            String c = clean(ls.get(i)); int w = c.split(" ").length; if (!good(c) || SKIP.matcher(norm(c)).matches() || w > 9 || w < 2) continue;
            double s = hs.get(i) / Math.max(1, avg) - i * .03; if (s > bs) { bs = s; best = i; }
        }
        return best >= 0 ? clean(ls.get(best)) : null;
    }
}
