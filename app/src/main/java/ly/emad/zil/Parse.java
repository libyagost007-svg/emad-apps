package ly.emad.zil;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** قراءة نصوص إشعارات واتساب: المحذوف، الصوتي، الصور، عناوين المحادثات. منطق خالص. */
final class Parse {

    static final String TEXT = "text", VOICE = "voice", IMAGE = "image", VIDEO = "video",
            DOC = "doc", STICKER = "sticker", CALL = "call";

    private Parse() {}

    private static final String[] DELETED = {
            "تم حذف هذه الرسالة", "حذفت هذه الرسالة", "حُذفت هذه الرسالة", "تم حذف الرسالة",
            "this message was deleted", "you deleted this message", "message deleted"};

    private static final String[] SUMMARY = {
            "جارٍ التحقق من وجود رسائل جديدة", "جار التحقق من وجود رسائل جديدة",
            "checking for new messages", "رسائل جديدة", "new messages", "whatsapp web is currently active",
            "واتساب ويب نشط"};

    /** يشيل التشكيل وعلامات الاتجاه حتى تنجح المقارنة. */
    static String plain(CharSequence in) {
        if (in == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            if (c >= '\u064B' && c <= '\u065F') continue;
            if (c == '\u0670' || Character.getType(c) == Character.FORMAT) continue;
            b.append(c);
        }
        return b.toString().trim().toLowerCase();
    }

    static boolean isDeleted(CharSequence text) {
        String t = plain(text);
        for (String d : DELETED) if (t.equals(plain(d)) || t.startsWith(plain(d))) return true;
        // واتساب يضيف رمز 🚫 أحيانًا قبل النص
        if (t.startsWith("🚫")) return isDeleted(t.substring(2));
        return false;
    }

    /** إشعار ملخص مثل «5 رسائل من 3 محادثات» أو «جارٍ التحقق…»: لا يُحفظ كرسالة. */
    static boolean isSummary(CharSequence text) {
        String t = plain(text);
        if (t.isEmpty()) return true;
        if (t.matches("\\d+ (رسائل|رسالة|messages?) (من|from) \\d+ .*")) return true;
        if (t.matches("\\d+ (رسائل جديدة|رسالة جديدة|new messages?)")) return true;
        for (String s : SUMMARY) if (t.equals(plain(s))) return true;
        return false;
    }

    static String kindOf(CharSequence text) {
        String t = plain(text);
        if (t.contains("🎤") || t.startsWith("رسالة صوتية") || t.startsWith("رسالة صوتيه")
                || t.startsWith("voice message") || t.startsWith("🎙")) return VOICE;
        if (t.startsWith("📷") || t.equals("صورة") || t.startsWith("صورة ") || t.equals("photo")
                || t.startsWith("photo ")) return IMAGE;
        if (t.startsWith("🎥") || t.startsWith("📹") || t.equals("فيديو") || t.startsWith("فيديو ")
                || t.equals("video")) return VIDEO;
        if (t.startsWith("📄") || t.startsWith("📎") || t.startsWith("مستند") || t.startsWith("document")) return DOC;
        if (t.startsWith("ملصق") || t.equals("sticker") || t.startsWith("🏷")) return STICKER;
        return TEXT;
    }

    private static final Pattern DUR = Pattern.compile("\\(?(\\d{1,2}:\\d{2})\\)?");

    /** مدة الرسالة الصوتية مثل 0:38، أو فارغ. */
    static String duration(CharSequence text) {
        Matcher m = DUR.matcher(Extract.normalize(text == null ? "" : text));
        return m.find() ? m.group(1) : "";
    }

    /** يزيل علامات الاتجاه الخفية فقط (لا يمس وصلات الرموز التعبيرية). */
    static String noMarks(CharSequence in) {
        if (in == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            if (c == '\u200E' || c == '\u200F' || c == '\u061C' || c == '\uFEFF'
                    || (c >= '\u202A' && c <= '\u202E') || (c >= '\u2066' && c <= '\u2069')) continue;
            b.append(c);
        }
        return b.toString().trim();
    }

    private static final Pattern COUNT = Pattern.compile("\\s*[(（]\\s*(?:(?:[\\d٠-٩]+\\+?\\s*(?:رسائل|رسالة|رسالةً|new messages?|messages?)"
            + "|رسالتان|رسالتين|رسالة واحدة|رسالة)(?:\\s+(?:جديدة|جديدتان|جديدتين|غير مقروءة))?)\\s*[)）]\\s*$");

    /** «غرفة الفرع (3 رسائل)» → «غرفة الفرع»، حتى لا تتوزع رسائل الغرفة على محادثات كثيرة. */
    static String cleanTitle(CharSequence title) {
        String t = noMarks(title);
        t = COUNT.matcher(t).replaceAll("");
        t = t.replaceAll("\\s*[:：]\\s*$", "");
        return t.trim();
    }

    /** مفتاح المقارنة: نفس النص بلا علامات اتجاه ولا فراغ زائد. */
    static String key(CharSequence text) { return noMarks(text).replaceAll("\\s+", " "); }

    /** الحروف والأرقام وحدها: الإشعار والأداة قد يختلفان في رمز أو نجمة تنسيق. */
    static String letters(CharSequence text) {
        StringBuilder b = new StringBuilder();
        String t = plain(text);
        for (int i = 0; i < t.length(); i++) if (Character.isLetterOrDigit(t.charAt(i))) b.append(t.charAt(i));
        return b.toString();
    }

    /** نص مختصر: تقصه الأداة بنقاط في آخره. */
    static boolean cut(CharSequence text) { String t = noMarks(text); return t.endsWith("…") || t.endsWith("..."); }

    /** نفس الرسالة من طريقين: من الإشعار ومن الأداة. */
    static boolean sameText(String a, String b) {
        if (key(a).equals(key(b))) return true;
        String x = letters(a), y = letters(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        if (x.equals(y)) return true;
        // أحدهما مقصوص: في الأداة بنقاط، وفي الإشعار عند 1024 حرفًا
        if (x.length() >= 15 && (cut(a) || a.length() >= 1000) && y.startsWith(x)) return true;
        if (y.length() >= 15 && (cut(b) || b.length() >= 1000) && x.startsWith(y)) return true;
        // الصوتية: «🎤 رسالة صوتية (0:38)» هنا و«0:38» هناك
        boolean va = VOICE.equals(kindOf(a)) || noMarks(a).matches("\\(?\\d{1,2}:\\d{2}\\)?"), vb = VOICE.equals(kindOf(b)) || noMarks(b).matches("\\(?\\d{1,2}:\\d{2}\\)?");
        return va && vb && (duration(a).equals(duration(b)) || duration(a).isEmpty() || duration(b).isEmpty());
    }

    /** هل النص الجديد أكمل من المحفوظ؟ */
    static boolean fuller(String now, String saved) {
        return (cut(saved) || saved.length() >= 1000) && letters(now).length() > letters(saved).length();
    }

    /** نفس المرسل قد يأتي «~ أحمد» مرة و«أحمد» مرة. */
    static String senderKey(CharSequence s) { return key(s).replaceAll("^~\\s*", "").toLowerCase(); }

    private static final String[] MENTION = {"ذكرك", "ذكرتك", "تم ذكرك", "أشار إليك", "أشارت إليك", "تمت الإشارة إليك",
            "رد عليك", "ردت عليك", "mentioned you", "you were mentioned", "replied to you"};

    /** الغرفة المكتومة: واتساب يضع «📣 ذكرك» مكان اسم المرسل، والاسم الحقيقي في أول النص. */
    static boolean isMentionLabel(CharSequence sender) {
        String t = plain(sender);
        boolean horn = t.startsWith("📣") || t.startsWith("📢");
        t = t.replaceAll("^[^\\p{L}\\p{N}]+", "");
        for (String m : MENTION) if (t.equals(plain(m)) || (horn && t.contains(plain(m)))) return true;
        return false;
    }

    /** «أحمد: النص» → {أحمد، النص}. أو null لو لم يبدأ النص باسم. */
    static String[] splitNamed(String text) {
        if (text == null) return null;
        int i = text.indexOf(':');
        if (i < 1 || i > 60 || i + 1 >= text.length()) return null;
        String who = noMarks(text.substring(0, i)), body = text.substring(i + 1).trim();
        if (who.isEmpty() || who.indexOf('\n') >= 0 || body.isEmpty() || body.startsWith("//")) return null;
        // «الساعة 4:30» ليست اسمًا، أما رقم هاتف غير محفوظ فنعم
        if (!isPhoneTitle(who) && who.matches(".*[\\d٠-٩]$") && body.matches("(?s)^[\\d٠-٩].*")) return null;
        return new String[]{who, body};
    }

    /** عنوان المحادثة رقم هاتف (رقم غير محفوظ في جهات الاتصال). */
    static boolean isPhoneTitle(CharSequence title) {
        String t = Extract.normalize(title == null ? "" : title).replace("\u0001", "").trim();
        if (!t.matches("\\+?[\\d\\s\\-()]{7,}")) return false;
        int n = t.replaceAll("\\D", "").length();
        return n >= 8 && n <= 15;
    }

    /** الرقم من عنوان المحادثة بصيغة دولية +XXXXXXXX. */
    static String phoneFromTitle(CharSequence title) {
        String d = Extract.normalize(title).replaceAll("\\D", "");
        if (d.startsWith("00")) d = d.substring(2);
        return "+" + d;
    }
}
