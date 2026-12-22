package ly.emad.sada;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * اسم ملف يتقرى ويتبحث في الكمبيوتر:
 * «2026-12-22 16.03 - محمد علي - 0912345678 - خط - صادر.ogg»
 */
public final class Names {
    private Names() {}

    /** نوع المكالمة: «خط»، أو «واتساب صوت» / «تيليجرام فيديو». */
    static String type(Rec r) {
        String s = Kind.label(r);
        if ("تيلجرام".equals(s)) s = "تيليجرام";
        if ("خط".equals(s) || "سامسونج".equals(s) || "كيوب".equals(s)) return s;
        return s + (r.video ? " فيديو" : " صوت");
    }

    /** الاسم يستاهل يتكتب؟ (مش الرقم نفسه ولا كلمة عامة زي «مكالمة واتساب») */
    static boolean realName(Rec r) {
        if (r.name == null) return false;
        String n = r.name.trim();
        if (n.isEmpty()) return false;
        if (!Phone.key(n).isEmpty() && Phone.key(n).equals(Phone.key(r.number))) return false;
        if (n.equals("مكالمة") || n.startsWith("مكالمة ")) return false;
        return !CallNotificationService.isGenericName(n);
    }

    static String fileName(Rec r, String ext) {
        List<String> parts = new ArrayList<>();
        parts.add(new SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(new Date(r.time > 0 ? r.time : System.currentTimeMillis())));
        if (realName(r)) parts.add(r.name.replace("(معدّل)", "").replace("(معدل)", "").trim());
        String num = Phone.local(r.number);
        if (!num.isEmpty()) parts.add(num);
        if (!realName(r) && num.isEmpty()) parts.add("بدون رقم");
        parts.add(type(r));
        parts.add(r.incoming ? "وارد" : "صادر");
        if (r.edited) parts.add("معدّل");
        String base = clean(String.join(" - ", parts));
        if (base.length() > 150) base = base.substring(0, 150).trim();
        return base + "." + (ext == null || ext.isEmpty() ? "ogg" : ext);
    }

    /** يشيل الحروف اللي ويندوز يرفضها في أسماء الملفات. */
    static String clean(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch < 32 || "\\/:*?\"<>|".indexOf(ch) >= 0 || ch == '\u202A' || ch == '\u202B' || ch == '\u202C' || ch == '\u202D' || ch == '\u202E' || ch == '\u200E' || ch == '\u200F') b.append(' ');
            else b.append(ch);
        }
        String t = b.toString().replaceAll("\\s+", " ").trim();
        while (t.endsWith(".")) t = t.substring(0, t.length() - 1).trim();
        return t;
    }

    static String ext(String file) {
        if (file == null) return "ogg";
        int i = file.lastIndexOf('.');
        return i < 0 ? "ogg" : file.substring(i + 1).toLowerCase(Locale.ROOT);
    }
}
