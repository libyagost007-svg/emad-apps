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

    /** «قروب الفرع (3 رسائل)» → «قروب الفرع». */
    static String cleanTitle(CharSequence title) {
        if (title == null) return "";
        String t = title.toString().trim();
        t = t.replaceAll("\\s*[(（]\\s*[\\d٠-٩]+\\s*(رسائل|رسالة|messages?|new messages?)\\s*[)）]\\s*$", "");
        t = t.replaceAll("\\s*[:：]\\s*$", "");
        return t.trim();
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
