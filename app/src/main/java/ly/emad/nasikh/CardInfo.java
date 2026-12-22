package ly.emad.nasikh;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** «كَرت»: يقرا الاسم والشركة والوظيفة والأرقام والإيميل من نص كرت شخصي أو لافتة محل (عربي وإنجليزي). */
public final class CardInfo {
    public String name = "", company = "", job = "", email = "", web = "", address = "";
    public final List<String> phones = new ArrayList<>();

    private static final Pattern EMAIL = Pattern.compile("[a-z0-9._%+\\-]+\\s?@\\s?[a-z0-9.\\-]+\\.[a-z]{2,}", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEB = Pattern.compile("(?:https?://)?(?:www\\.)[a-z0-9.\\-]+\\.[a-z]{2,}(?:/\\S*)?|(?:https?://)[a-z0-9.\\-]+\\.[a-z]{2,}(?:/\\S*)?|\\b[a-z0-9\\-]{2,}\\.(?:com|ly|net|org|info|biz)(?:\\.[a-z]{2})?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PHONE = Pattern.compile("(?:\\+|00)?\\(?[0-9][0-9 ()\\-.]{6,18}[0-9]");
    private static final Pattern COMPANY = Pattern.compile(".*(?:شركه|مكتب|مؤسسه|مصرف|بنك|محل|محلات|مطعم|مركز|مجموعه|معرض|صيدليه|عياده|مستشفي|مصحه|وكاله|مكتبه|مخبز|ورشه|فندق|مقهي|كافيه|سوبر ماركت|ماركت|للتجاره|للاستيراد|للخدمات|للمقاولات|للمحاسبه|للاستشارات|التجاريه|\\bco\\b|\\bco\\.|company|\\bllc\\b|\\bltd\\b|\\binc\\b|group|center|centre|trading|\\best\\b|store|shop|pharmacy|clinic|restaurant|cafe|hotel|bank|office|services|solutions|consult).*", Pattern.CASE_INSENSITIVE);
    private static final Pattern JOB = Pattern.compile(".*(?:مدير|مديره|محاسب|مهندس|مهندسه|دكتور|دكتوره|طبيب|طبيبه|محامي|محاميه|مندوب|مسؤول|مسئول|رئيس|مستشار|مشرف|مصمم|مبرمج|اخصائي|فني|موظف|سكرتير|ممثل|نائب|صاحب|manager|engineer|director|accountant|sales|ceo|cto|cfo|founder|owner|consultant|lawyer|doctor|dr\\.|specialist|officer|representative|supervisor|designer|developer|assistant|head of|executive|partner|coordinator).*", Pattern.CASE_INSENSITIVE);
    private static final Pattern ADDRESS = Pattern.compile(".*(?:شارع|طريق|حي|منطقه|ميدان|بجانب|مقابل|قرب|خلف|عماره|الدور|ص\\s*\\.?\\s*ب|بنغازي|طرابلس|مصراته|البيضاء|الزاويه|سبها|طبرق|درنه|اجدابيا|ليبيا|street|\\bst\\b|road|\\brd\\b|avenue|building|floor|p\\.?\\s*o\\.?\\s*box|benghazi|tripoli|misrata|libya).*", Pattern.CASE_INSENSITIVE);
    private static final Pattern FAX = Pattern.compile(".*(?:فاكس|fax).*", Pattern.CASE_INSENSITIVE);
    private static final Pattern LABEL = Pattern.compile("^(?:(?:tel|phone|mobile|mob|cell|fax|email|e-mail|web|website|هاتف|الهاتف|جوال|الجوال|نقال|موبايل|تلفون|البريد|ايميل|الموقع|واتساب|whatsapp|viber)\\s*[:.\\-]?\\s*)+", Pattern.CASE_INSENSITIVE);

    static String digits(String s) { StringBuilder b = new StringBuilder(); for (char c : s.toCharArray()) if (c >= '0' && c <= '9') b.append(c); return b.toString(); }

    /** رقم مرتب: +218 91 234 5678 لأرقام ليبيا، وغيرها كما هو. */
    public static String phone(String raw) {
        String t = raw.trim(); boolean plus = t.startsWith("+") || t.startsWith("00"); String d = digits(t); if (t.startsWith("00")) d = d.substring(2);
        if (d.startsWith("218") && d.length() == 12) return "+218 " + d.substring(3, 5) + " " + d.substring(5, 8) + " " + d.substring(8);
        if (!plus && d.length() == 10 && d.startsWith("0")) return d.substring(0, 3) + " " + d.substring(3, 6) + " " + d.substring(6);
        if (!plus && d.length() == 9 && d.startsWith("9")) return "+218 " + d.substring(0, 2) + " " + d.substring(2, 5) + " " + d.substring(5);
        return (plus ? "+" : "") + d;
    }

    /** رقم ليبي ناقص (القراية طيّحت أرقام) ما نحطوهش: +218 لازم 9 أرقام بعدها، و09 لازم 10. */
    static boolean valid(String ph) {
        String d = digits(ph);
        if (ph.startsWith("+218")) return d.length() == 12;
        if (d.startsWith("09")) return d.length() == 10;
        if (d.startsWith("0") && d.length() <= 10) return d.length() >= 9;
        if (!ph.startsWith("+") && !d.startsWith("0") && d.length() > 9) return false; // أرقام مقلوبة ولا ملزوقة

        return d.length() >= 7 && d.length() <= 15;
    }

    private static boolean words(String s, int min, int max) { String[] w = s.trim().split("\\s+"); return w.length >= min && w.length <= max; }
    private static boolean lettersOnly(String s) { int l = 0, o = 0; for (char c : s.toCharArray()) { if (Character.isLetter(c)) l++; else if (c != ' ' && c != '.' && c != '\'' && c != '-') o++; } return l >= 4 && o == 0; }
    private static boolean arabic(String s) { return s.matches("(?s).*[\\u0600-\\u06FF].*"); }
    private static String tidy(String s) { return s.replaceAll("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069|•·]", " ").replaceAll("^[\\s,،:;.\\-–—]+|[\\s,،:;\\-–—]+$", "").replaceAll("\\s+", " ").trim(); }

    public static CardInfo read(List<String> raw) {
        CardInfo c = new CardInfo();
        List<String> rest = new ArrayList<>();
        for (String r : raw) {
            String o = tidy(r); if (o.isEmpty()) continue;
            String n = Namer.norm(o); // أرقام هندية → عادية، بدون تشكيل
            String low = n.toLowerCase();
            Matcher e = EMAIL.matcher(low);
            if (e.find()) { if (c.email.isEmpty()) c.email = e.group().replace(" ", ""); low = (low.substring(0, e.start()) + " " + low.substring(e.end())); n = low; }
            Matcher w = WEB.matcher(low);
            if (w.find()) { if (c.web.isEmpty()) c.web = w.group(); low = low.substring(0, w.start()) + " " + low.substring(w.end()); n = low; }
            boolean fax = FAX.matcher(low).matches();
            // رقمين في سطر واحد: «0925556677 - 0914443322»
            low = low.replaceAll("(?<=[0-9])\\s*(?:\\s[\\-–/|,،]\\s|[/|,،]|\\s{2,})\\s*(?=(?:\\+|00)?[0-9])", " ; ");
            Matcher p = PHONE.matcher(low); StringBuilder left = new StringBuilder(); int last = 0; boolean any = false;
            while (p.find()) {
                String d = digits(p.group());
                // تاريخ ولا رقم صندوق بريد، مش رقم هاتف
                if (d.length() < 7 || d.length() > 15 || p.group().matches(".*[0-9]{1,2}[/.][0-9]{1,2}[/.][0-9]{2,4}.*")) continue;
                any = true; left.append(low, last, p.start()).append(' '); last = p.end();
                String ph = phone(p.group()); if (!fax && valid(ph) && !c.phones.contains(ph)) c.phones.add(ph);
            }
            left.append(low.substring(last));
            String t = tidy(LABEL.matcher(tidy(any ? left.toString() : n)).replaceAll(""));
            if (t.isEmpty() || !lettersOnlyLoose(t)) continue;
            // نرجّعوا الكتابة الأصلية (بالهمزات) لو السطر ما تغيرش
            rest.add(!any && t.equals(tidy(LABEL.matcher(tidy(Namer.norm(o).toLowerCase())).replaceAll(""))) ? tidy(LABEL.matcher(o).replaceAll("")) : t);
        }
        List<String> names = new ArrayList<>();
        for (String o : rest) {
            String n = Namer.norm(o);
            // «أحمد علي المصراتي - محاسب قانوني»
            String[] parts = o.split("\\s+[\\-–—|/،,]\\s+|\\s*[|،]\\s*");
            if (parts.length == 2 && JOB.matcher(Namer.norm(parts[1])).matches() && !JOB.matcher(Namer.norm(parts[0])).matches()) {
                if (c.job.isEmpty()) c.job = tidy(parts[1]); names.add(tidy(parts[0])); continue;
            }
            if (parts.length == 2 && JOB.matcher(Namer.norm(parts[0])).matches() && !JOB.matcher(Namer.norm(parts[1])).matches()) {
                if (c.job.isEmpty()) c.job = tidy(parts[0]); names.add(tidy(parts[1])); continue;
            }
            if (n.startsWith("لل")) continue; // وصف تحت اسم المحل: «للأدوية ومستحضرات التجميل»
            if (COMPANY.matcher(n).matches()) { if (c.company.isEmpty()) c.company = o; continue; }
            if (JOB.matcher(n).matches() && words(o, 1, 6)) { if (c.job.isEmpty()) c.job = o; continue; }
            if (ADDRESS.matcher(n).matches()) { if (c.address.isEmpty()) c.address = o; continue; }
            if (lettersOnly(o) && words(o, 2, 4)) names.add(o);
            else if (c.company.isEmpty() && lettersOnly(o) && words(o, 1, 6)) c.company = o; // لافتة: أكبر كلام فيها اسم المحل
        }
        for (String n : names) if (arabic(n)) { c.name = n; break; }
        if (c.name.isEmpty() && !names.isEmpty()) c.name = names.get(0);
        if (c.company.isEmpty()) for (String n : names) if (!n.equals(c.name)) { c.company = n; break; }
        return c;
    }

    private static boolean lettersOnlyLoose(String s) { int l = 0; for (char c : s.toCharArray()) if (Character.isLetter(c)) l++; return l >= 3; }

    /** الاسم اللي ينحفظ في جهات الاتصال: اسم الشخص، ولو لافتة محل بلا شخص: اسم المحل. */
    public String contactName() { return !name.isEmpty() ? name : company; }
}
