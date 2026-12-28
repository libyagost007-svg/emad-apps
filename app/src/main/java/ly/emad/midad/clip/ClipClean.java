package ly.emad.midad.clip;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 3.1.21 «تنظيف المنسوخ»: extra spaces, empty lines and stray signs out of a copied text, only when he presses it; the copy
 *  itself stays as it was. Digits, a phone's + and links never change. Pure Java, unit-tested. */
public final class ClipClean {
    private ClipClean() { }

    public static final int SPACES = 1, LINES = 2, SIGNS = 4, EMOJI = 8, DEFAULT = SPACES | LINES | SIGNS;

    public static final class Result {
        public String text;
        public int spaces, lines, signs, emoji;
    }

    static final int MOST = 200_000;

    private static final Pattern KEEP = Pattern.compile(ClipActs.URL.pattern() + "|(?:" + ClipActs.MAIL.pattern().replace("(?i)", "") + ")", Pattern.CASE_INSENSITIVE);
    // a line that is only a drawn rule: ===== ----- ***** ─────
    private static final Pattern RULE = Pattern.compile("[ \\t]*[=\\-_*~#•·.─━═—–|▬▪◆◇★☆✦✧❖+ ]{3,}[ \\t]*");
    private static final Pattern BULLET = Pattern.compile("^([ \\t]*)[•●○◦▪▫■□►▶➤➢➜✦✧★☆✓✔✗✘❖◆◇♦※▬*>]+\\uFE0F?[ \\t]+");
    private static final Pattern RUNS = Pattern.compile("([*=_~#|•·─━═▬★☆✦✧◆◇])\\1{2,}|[—–\\-]{4,}|\u0640{2,}");
    private static final String W = "\\p{L}\\p{N}\\p{M}";
    private static final Pattern[] PAIRS = {
            Pattern.compile("(?<![" + W + "*+#])\\*(?=\\S)([^*\\n]+?)(?<=\\S)\\*(?![" + W + "*#])"),
            Pattern.compile("(?<![" + W + "_/])_(?=\\S)([^_\\n]+?)(?<=\\S)_(?![" + W + "_])"),
            Pattern.compile("(?<![" + W + "~])~(?=\\S)([^~\\n]+?)(?<=\\S)~(?![" + W + "~])"),
            Pattern.compile("(?<![" + W + "`])```([^`]*)```(?![" + W + "`])"), Pattern.compile("(?<![" + W + "`])`([^`\\n]+)`(?![" + W + "`])")};

    /** True when cleaning with the usual choices changes more than the text's own ends. */
    public static boolean dirty(String text) {
        if (text == null || text.length() > ClipActs.SCAN) return false;
        Result r = clean(text, DEFAULT);
        return !r.text.isEmpty() && !r.text.equals(text.trim());
    }

    public static Result clean(String text, int what) {
        Result r = new Result();
        String t = text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n').replace('\u2028', '\n').replace('\u2029', '\n');
        // links and e-mail addresses are set aside, each as one private-use letter, and put back as they were
        List<String> kept = new ArrayList<>();
        StringBuffer sb = new StringBuffer();
        Matcher m = KEEP.matcher(t);
        while (m.find() && kept.size() < 6000) { m.appendReplacement(sb, String.valueOf((char) (0xE000 + kept.size()))); kept.add(m.group()); }
        m.appendTail(sb);
        t = sb.toString();

        if ((what & SIGNS) != 0) t = signs(t, r);
        if ((what & EMOJI) != 0) t = emoji(t, r);
        if ((what & SPACES) != 0) t = spaces(t, r);
        if ((what & LINES) != 0) {
            StringBuilder b = new StringBuilder(t.length());
            for (String l : t.split("\n", -1)) {
                if (blank(l)) { r.lines++; continue; }
                if (b.length() > 0) b.append('\n');
                b.append(l);
            }
            t = b.toString();
        }
        t = strip(t);
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            int k = c - 0xE000;
            if (k >= 0 && k < kept.size()) b.append(kept.get(k)); else b.append(c);
        }
        r.text = b.toString();
        return r;
    }

    private static String signs(String t, Result r) {
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            boolean unseen = c == '\u200b' || c == '\ufeff' || c == '\u00ad' || c == '\u2060' || c == '\ufffc' || c == '\ufffd' || c == '\u200e' || c == '\u200f'
                    || c >= '\u202a' && c <= '\u202e' || c >= '\u2066' && c <= '\u2069' || c < 0x20 && c != '\n' && c != '\t';
            if (unseen) r.signs++; else b.append(c);
        }
        String[] lines = b.toString().split("\n", -1);
        StringBuilder out = new StringBuilder(b.length());
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            if (i > 0) out.append('\n');
            if (!blank(l) && RULE.matcher(l).matches()) { r.signs++; continue; }
            Matcher m = BULLET.matcher(l);
            if (m.find()) { l = m.group(1) + l.substring(m.end()); r.signs++; }
            out.append(l);
        }
        String s = out.toString();
        for (Pattern p : PAIRS) {
            Matcher m = p.matcher(s);
            StringBuffer sb = new StringBuffer();
            boolean any = false;
            while (m.find()) { any = true; r.signs++; m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1))); }
            if (any) { m.appendTail(sb); s = sb.toString(); }
        }
        Matcher m = RUNS.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            r.signs++;
            boolean mid = m.start() > 0 && m.end() < s.length() && !space(s.charAt(m.start() - 1)) && !space(s.charAt(m.end()));
            // between two words or two numbers a space takes its place, so they never run together; a stretched «ــ» just closes
            boolean nums = mid && fixed(s.charAt(m.start() - 1)) && fixed(s.charAt(m.end()));
            m.appendReplacement(sb, nums || mid && m.group().charAt(0) != '\u0640' ? " " : "");
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String spaces(String t, Result r) {
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '\n') { while (b.length() > 0 && b.charAt(b.length() - 1) == ' ') { b.setLength(b.length() - 1); r.spaces++; } b.append(c); continue; }
            if (!space(c)) { b.append(c); continue; }
            if (b.length() == 0 || b.charAt(b.length() - 1) == '\n' || b.charAt(b.length() - 1) == ' ') { r.spaces++; continue; }
            b.append(' ');
        }
        return b.toString();
    }

    private static String emoji(String t, Result r) {
        StringBuilder b = new StringBuilder(t.length());
        boolean was = false;
        for (int i = 0; i < t.length(); ) {
            int c = t.codePointAt(i);
            i += Character.charCount(c);
            boolean e = c >= 0x1F000 && c <= 0x1FAFF || c >= 0x2600 && c <= 0x27BF || c >= 0x2B00 && c <= 0x2BFF || c >= 0x231A && c <= 0x23FF
                    || c >= 0xE0020 && c <= 0xE007F;
            boolean tail = c == 0xFE0F || c == 0x20E3 || c == 0x200D;
            if (e) { if (!was) r.emoji++; was = true; continue; }
            if (tail) continue;
            // two numbers with only a face between them don't run together
            if (was && (Character.isDigit(c) || fixed((char) c)) && b.length() > 0 && fixed(b.charAt(b.length() - 1))) b.append(' ');
            was = false;
            b.appendCodePoint(c);
        }
        return b.toString();
    }

    /** A digit, or the letter that stands for a link set aside: two of them never end up side by side. */
    private static boolean fixed(char c) { return Character.isDigit(c) || c >= 0xE000 && c <= 0xF8FF; }

    static boolean space(char c) { return c == ' ' || c == '\t' || Character.getType(c) == Character.SPACE_SEPARATOR; }

    private static boolean blank(String s) {
        for (int i = 0; i < s.length(); i++) if (!space(s.charAt(i)) && !Character.isWhitespace(s.charAt(i))) return false;
        return true;
    }

    private static String strip(String s) {
        int a = 0, e = s.length();
        while (a < e && (space(s.charAt(a)) || s.charAt(a) == '\n')) a++;
        while (e > a && (space(s.charAt(e - 1)) || s.charAt(e - 1) == '\n')) e--;
        return s.substring(a, e);
    }

    /** What was taken out, for the line above the cleaned text. */
    public static String told(Result r) {
        List<String> l = new ArrayList<>();
        if (r.spaces > 0) l.add("مسافات: " + r.spaces);
        if (r.lines > 0) l.add("أسطر فارغة: " + r.lines);
        if (r.signs > 0) l.add("رموز: " + r.signs);
        if (r.emoji > 0) l.add("وجوه: " + r.emoji);
        return l.isEmpty() ? "النص نظيف، لا شيء للحذف" : "حُذف منه · " + String.join(" · ", l);
    }
}
