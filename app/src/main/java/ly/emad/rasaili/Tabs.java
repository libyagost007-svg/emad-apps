package ly.emad.rasaili;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * ترتيب تبويبات الشاشة الرئيسية وإخفاؤها. كود خالص (بدون أندرويد) عشان ينختبر.
 * المحفوظ في الضبط: الترتيب كامل (حتى المخفي) سطر لكل تبويب، والمخفية سطر لكل تبويب.
 * «صندوق الوارد» يتحرك لكن ما ينخفاش، ومحادثات أي تبويب مخفي تقعد تظهر فيه.
 */
final class Tabs {
    static final String INBOX = "inbox", PROMO = "promo";
    static final String[] KEYS = {"inbox", "bank", "code", "telecom", "person", "promo"};
    static final String[] NAMES = {"صندوق الوارد", "المصارف", "الأكواد", "الشركات", "الأشخاص", "العروض"};
    /** مفاتيح الضبط. */
    static final String ORDER = "tab_order", HIDDEN = "tab_hidden", OPEN = "tab_open", LAST = "last_tab";

    private Tabs() { }

    static List<String> split(String s) {
        List<String> l = new ArrayList<>();
        if (s == null) return l;
        for (String x : s.split("\n")) {
            String k = x.trim();
            if (!k.isEmpty() && !l.contains(k)) l.add(k);
        }
        return l;
    }

    static String join(List<String> l) { return String.join("\n", l); }

    static String name(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return NAMES[i];
        return key != null && key.startsWith("c:") ? key.substring(2) : String.valueOf(key);
    }

    /** كل التبويبات بالترتيب: المحفوظ أولاً (اللي لسه موجود)، وأي تبويب جديد (فئة جديدة مثلاً) في الآخر بترتيبه الأصلي. */
    static List<String> order(String saved, List<String> customs) {
        List<String> all = new ArrayList<>(Arrays.asList(KEYS));
        for (String c : customs) if (!all.contains("c:" + c)) all.add("c:" + c);
        List<String> out = new ArrayList<>();
        for (String k : split(saved)) if (all.contains(k)) out.add(k);
        for (String k : all) if (!out.contains(k)) out.add(k);
        return out;
    }

    static boolean hidden(String hidden, String key) { return !INBOX.equals(key) && split(hidden).contains(key); }

    /** التبويبات الظاهرة بالترتيب. صندوق الوارد دايماً ظاهر. */
    static List<String> visible(String saved, String hidden, List<String> customs) {
        List<String> out = new ArrayList<>();
        for (String k : order(saved, customs)) if (!hidden(hidden, k)) out.add(k);
        return out;
    }

    /** يخلي التبويب الأول. يرجع الترتيب الجديد للحفظ. */
    static String first(String saved, List<String> customs, String key) {
        List<String> all = order(saved, customs);
        if (all.remove(key)) all.add(0, key);
        return join(all);
    }

    /**
     * يحرّك التبويب خطوة بين الظاهرين: -1 = لليمين (قبل)، +1 = لليسار (بعد) في الواجهة العربية.
     * يتبادل مكانه مع جاره الظاهر، والمخفي يقعد في مكانه.
     */
    static String move(String saved, String hidden, List<String> customs, String key, int delta) {
        List<String> all = order(saved, customs), vis = visible(saved, hidden, customs);
        int i = vis.indexOf(key), j = i + delta;
        if (i < 0 || j < 0 || j >= vis.size()) return join(all);
        String other = vis.get(j);
        int a = all.indexOf(key), b = all.indexOf(other);
        all.set(a, other);
        all.set(b, key);
        return join(all);
    }

    /** إخفاء تبويب أو إظهاره. صندوق الوارد ما ينخفاش. */
    static String setHidden(String hidden, String key, boolean hide) {
        List<String> h = split(hidden);
        h.remove(key);
        if (hide && !INBOX.equals(key)) h.add(key);
        return join(h);
    }

    /** التبويب اللي يفتح عليه التطبيق: أول تبويب ظاهر، أو آخر تبويب فتحته لو لسه ظاهر. */
    static String start(String saved, String hidden, List<String> customs, boolean lastMode, String lastTab) {
        List<String> vis = visible(saved, hidden, customs);
        if (lastMode && lastTab != null && vis.contains(lastTab)) return lastTab;
        return vis.get(0);
    }

    /** نفس الترتيب الأصلي ومافيش حاجة مخفية. */
    static boolean isDefault(String saved, String hidden, List<String> customs) {
        return order(saved, customs).equals(order("", customs)) && visible(saved, hidden, customs).size() == order(saved, customs).size();
    }

    /** التبويب السابق، ومن الأول يلف للأخير. */
    static int prevIndex(int idx, int size) {
        if (size < 2 || idx < 0) return idx;
        return idx == 0 ? size - 1 : idx - 1;
    }

    /** عدد المخفية بالليبي: تبويب واحد مخفي، تبويبين مخفيين، 3 تبويبات مخفية. */
    static String hiddenCount(int n) {
        if (n == 1) return "تبويب واحد مخفي";
        if (n == 2) return "تبويبان مخفيان";
        if (n >= 3 && n <= 10) return n + " تبويبات مخفية";
        return n + " تبويب مخفي";
    }

    /** عدد المحادثات بالليبي: محادثة وحدة، محادثتين، 3 محادثات، 11 محادثة. */
    static String chatCount(int n) {
        if (n <= 0) return "لا توجد محادثات";
        if (n == 1) return "محادثة واحدة";
        if (n == 2) return "محادثتان";
        if (n <= 10) return n + " محادثات";
        return n + " محادثة";
    }

    /** مفتاح التبويب التلقائي لتصنيف المحادثة (نفس تصفية الشاشة الرئيسية). */
    static String keyOf(int category) {
        switch (category) {
            case Parse.BANK: return "bank";
            case Parse.CODE: return "code";
            case Parse.TELECOM: return "telecom";
            case Parse.PERSON: return "person";
            case Parse.PROMO: return PROMO;
            default: return null;
        }
    }

    /** السطر الصغير تحت اسم التبويب في صفحة الترتيب. count أقل من صفر = لسه ما انحسبش. */
    static String sub(String key, boolean hidden, int count) {
        if (INBOX.equals(key)) return "كل المحادثات";
        if (hidden) return "مخفي · محادثاته في صندوق الوارد";
        boolean mine = key.startsWith("c:");
        if (count < 0) return mine ? "فئتك" : "فئة تلقائية";
        return mine ? "فئتك · " + chatCount(count) : chatCount(count);
    }

    /** وصف صغير تحت «ترتيب التبويبات» في الضبط. */
    static String summary(String saved, String hidden, List<String> customs) {
        if (isDefault(saved, hidden, customs)) return "الترتيب الأصلي";
        List<String> vis = visible(saved, hidden, customs);
        int n = order(saved, customs).size() - vis.size();
        return "يبدأ بـ«" + name(vis.get(0)) + "»" + (n > 0 ? " · " + hiddenCount(n) : "");
    }
}
