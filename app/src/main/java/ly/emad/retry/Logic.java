package ly.emad.retry;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** منطق خالص بلا أندرويد، ليسهل اختباره. */
final class Logic {
    private Logic() {}

    /** توحيد النص العربي: حذف التشكيل والتطويل وتوحيد الألف والياء والهاء والمسافات. */
    static String norm(CharSequence s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '\u064B' && c <= '\u065F') || c == '\u0670' || c == '\u0640'
                    || (c >= '\u200B' && c <= '\u200F') || (c >= '\u202A' && c <= '\u202E')) continue;
            if (c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ') c = 'ا';
            else if (c == 'ى') c = 'ي';
            else if (c == 'ة') c = 'ه';
            b.append(Character.toLowerCase(c));
        }
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    /** الأرقام فقط، ولو كُتبت بالأرقام العربية. */
    static String digits(CharSequence s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; s != null && i < s.length(); i++) {
            int d = Character.digit(s.charAt(i), 10);
            if (d >= 0) b.append(d);
        }
        return b.toString();
    }

    static boolean running(String state) {
        return "idle".equals(state) || "starting".equals(state) || "waiting".equals(state) || "checking".equals(state)
                || "paused".equals(state) || "ready".equals(state);
    }

    static boolean has(CharSequence text, String key) {
        String k = norm(key);
        return !k.isEmpty() && norm(text).contains(k);
    }

    /** عبارات مفصولة بفواصل (، أو ,). */
    static String[] keys(String csv) {
        if (csv == null) return new String[0];
        return csv.split("[,،]");
    }

    /** يحتوي أي عبارة من قائمة مفصولة بفواصل. */
    static boolean hasAny(CharSequence text, String csv) {
        for (String k : keys(csv)) if (has(text, k)) return true;
        return false;
    }

    /** زر يطابق أي عبارة من القائمة. */
    static boolean isButtonAny(CharSequence text, String csv) {
        for (String k : keys(csv)) if (isButton(text, k)) return true;
        return false;
    }

    /** مثل has لكن من بداية كلمة: «سيتم قبول الطلب» لا تعني «تم قبول الطلب». */
    static boolean hasWord(CharSequence text, String key) {
        String t = norm(text), k = norm(key);
        if (k.isEmpty()) return false;
        for (int i = t.indexOf(k); i >= 0; i = t.indexOf(k, i + 1))
            if (i == 0 || !Character.isLetter(t.charAt(i - 1))) return true;
        return false;
    }

    /** زر لا فقرة: النص يساوي المطلوب أو يزيد عليه قليلًا. */
    static boolean isButton(CharSequence text, String key) {
        return has(text, key) && norm(text).length() <= norm(key).length() + 8;
    }

    static final int UNKNOWN = 0, CHECKOUT = 1, ACCEPTED = 2, FAILED = 3, CONFIRMED = 4;
    /** نصوص بريستو عند نجاح الطلب. */
    private static final String[] CONFIRM = {"تم قبول الطلب", "جاري التحضير", "جارٍ التحضير"};
    private static final String[] CHECKOUT_WORDS = {"طريقة الدفع", "ملخص الطلب"};
    private static final String[] FAIL_WORDS = {"فشل", "خطأ", "تعذر", "تم رفض", "تم إلغاء", "لا يوجد اتصال"};

    /** ما الشاشة الظاهرة بعد اختفاء رسالة الانشغال؟ كلمات القبول مفصولة بفواصل. */
    static int screen(CharSequence text, String accept) {
        for (String w : CONFIRM) if (hasWord(text, w)) return CONFIRMED;
        for (String w : FAIL_WORDS) if (has(text, w)) return FAILED;
        if (has(text, "اختر كوبون خصم")) return CHECKOUT; // لا تظهر إلا قبل إرسال الطلب
        boolean page = false, ok = false;
        for (String w : CHECKOUT_WORDS) page |= has(text, w);
        for (String w : accept.split("[,،]")) ok |= hasWord(text, w);
        // صفحة طلب مقبول قد تعرض طريقة الدفع أيضًا، فلا نجزم عند اجتماع العلامتين
        return page && ok ? UNKNOWN : page ? CHECKOUT : ok ? ACCEPTED : UNKNOWN;
    }

    /** رقم المهمة الجذرية للتطبيق من ناتج «am stack list»، أو -1. */
    static int rootTask(String out, String pkg) {
        Pattern head = Pattern.compile("(?:RootTask|Stack) id=(\\d+)");
        Pattern task = Pattern.compile("taskId=(\\d+): " + Pattern.quote(pkg) + "/");
        int root = -1;
        for (String line : out.split("\n")) {
            Matcher m = head.matcher(line);
            if (m.find()) root = Integer.parseInt(m.group(1));
            m = task.matcher(line);
            if (m.find()) return root >= 0 ? root : Integer.parseInt(m.group(1));
        }
        return -1;
    }
}
