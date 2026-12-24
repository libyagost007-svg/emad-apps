package ly.emad.midad.text;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** 3.1.6 (his pictures): emoji and flags in the suggestion bar. A country's name shows its flag («ليبيا» 🇱🇾, «egypt» 🇪🇬);
 *  his emoji words (assets/tools/emoji_kw.txt, our own list: «حب», «ضحك», «صباح الخير» …) and the English emoji names
 *  (assets/tools/emoji.txt) show their emoji. Matching folds hamza and alef forms, ة/ه and ى/ي, drops «ال» in front, takes
 *  two- and three-word phrases, and forgives one wrong, missing, extra or swapped letter in a word of 4 letters or more
 *  (two in a word of 8 or more). Android-free and tested on the JVM; a lookup takes well under a millisecond. */
public final class EmojiSuggest {
    /** Arabic country names (our own list) → ISO code; the flag is built from the code. Several names per country. */
    static final String COUNTRIES =
            "LY:ليبيا|EG:مصر|TN:تونس|DZ:الجزائر,جزائر|MA:المغرب,مغرب|SD:السودان,سودان|SS:جنوب السودان|MR:موريتانيا|"
            + "SA:السعودية,سعودية,المملكة العربية السعودية|AE:الإمارات,امارات,الامارات العربية المتحدة|QA:قطر|KW:الكويت,كويت|"
            + "BH:البحرين,بحرين|OM:عمان,سلطنة عمان|YE:اليمن,يمن|JO:الأردن,اردن|PS:فلسطين|LB:لبنان|SY:سوريا,سورية|IQ:العراق,عراق|"
            + "SO:الصومال,صومال|DJ:جيبوتي|KM:جزر القمر|TR:تركيا|IR:إيران|AF:أفغانستان|PK:باكستان|IN:الهند,هند|BD:بنغلاديش|"
            + "LK:سريلانكا|NP:نيبال|CN:الصين,صين|JP:اليابان,يابان|KR:كوريا الجنوبية,كوريا|KP:كوريا الشمالية|ID:إندونيسيا|"
            + "MY:ماليزيا|SG:سنغافورة|TH:تايلاند|VN:فيتنام|PH:الفلبين,فلبين|AZ:أذربيجان|KZ:كازاخستان|UZ:أوزبكستان|"
            + "GE:جورجيا|AM:أرمينيا|CY:قبرص|GR:اليونان,يونان|IT:إيطاليا|ES:إسبانيا|PT:البرتغال,برتغال|FR:فرنسا|DE:ألمانيا|"
            + "GB:بريطانيا,المملكة المتحدة,انجلترا|IE:أيرلندا|NL:هولندا|BE:بلجيكا|LU:لوكسمبورغ|CH:سويسرا|AT:النمسا,نمسا|"
            + "DK:الدنمارك,دنمارك|SE:السويد,سويد|NO:النرويج,نرويج|FI:فنلندا|IS:آيسلندا|PL:بولندا|CZ:التشيك,تشيك|"
            + "SK:سلوفاكيا|HU:المجر,هنغاريا|RO:رومانيا|BG:بلغاريا|RS:صربيا|HR:كرواتيا|BA:البوسنة|AL:ألبانيا|MK:مقدونيا|"
            + "SI:سلوفينيا|MT:مالطا|UA:أوكرانيا|BY:بيلاروسيا|RU:روسيا|EE:إستونيا|LV:لاتفيا|LT:ليتوانيا|MD:مولدوفا|"
            + "US:أمريكا,امريكا,الولايات المتحدة|CA:كندا|MX:المكسيك,مكسيك|BR:البرازيل,برازيل|AR:الأرجنتين,ارجنتين|"
            + "CL:تشيلي|CO:كولومبيا|PE:بيرو|VE:فنزويلا|UY:الأوروغواي|PY:باراغواي|BO:بوليفيا|EC:الإكوادور|CU:كوبا|"
            + "AU:أستراليا|NZ:نيوزيلندا|ZA:جنوب أفريقيا|NG:نيجيريا|GH:غانا|SN:السنغال,سنغال|ML:مالي|NE:النيجر,نيجر|TD:تشاد|"
            + "CM:الكاميرون,كاميرون|CI:ساحل العاج|ET:إثيوبيا|ER:إريتريا|KE:كينيا|TZ:تنزانيا|UG:أوغندا|RW:رواندا|"
            + "CD:الكونغو الديمقراطية|CG:الكونغو|AO:أنغولا|ZM:زامبيا|ZW:زيمبابوي|MZ:موزمبيق|MG:مدغشقر|GN:غينيا|BF:بوركينا فاسو|"
            + "BJ:بنين|TG:توغو|GA:الغابون|GM:غامبيا|SL:سيراليون|LR:ليبيريا|MU:موريشيوس|VA:الفاتيكان|MC:موناكو";

    /** Words too common in emoji names to suggest by themselves. */
    static final String STOP = "face,with,hand,flag,button,sign,symbol,mark,light,medium,dark,skin,tone,and,the,for,man,woman,"
            + "person,people,two,three,one,old,new,small,large,big,white,black,red,blue,green,yellow,orange,purple,brown,open,"
            + "closed,left,right,up,down,top,over,under,out,off,with,without,keycap,japanese";

    private final Map<String, List<String>> keys = new HashMap<>();
    /** Keys by first letter, for the near-spelling search. */
    private final Map<Character, List<String>> byFirst = new HashMap<>();

    private EmojiSuggest() { }

    /** kw: emoji_kw.txt (may be null); emoji: emoji.txt (may be null; its flags give the English country names). */
    public static EmojiSuggest build(Reader kw, Reader emoji) throws IOException {
        EmojiSuggest s = new EmojiSuggest();
        for (String part : COUNTRIES.split("\\|")) {
            int c = part.indexOf(':');
            String flag = flag(part.substring(0, c));
            for (String name : part.substring(c + 1).split(",")) s.add(name, flag);
        }
        if (kw != null) {
            BufferedReader r = new BufferedReader(kw);
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int bar = line.indexOf('|');
                if (bar < 0) continue;
                String[] em = line.substring(bar + 1).trim().split(" +");
                for (String w : line.substring(0, bar).split(","))
                    for (int i = 0; i < Math.min(2, em.length); i++) if (!em[i].isEmpty()) s.add(w, em[i]);
            }
        }
        if (emoji != null) {
            java.util.Set<String> stop = new java.util.HashSet<>(java.util.Arrays.asList(STOP.split(",")));
            BufferedReader r = new BufferedReader(emoji);
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split("\t", -1);
                if (p.length < 3) continue;
                String ch = p[1], name = p[2].toLowerCase(java.util.Locale.ROOT);
                if (name.startsWith("flag: ")) { s.add(name.substring(6), ch); continue; }
                if (name.contains(":")) continue;      // skin tones and the like: the base emoji is enough
                s.add(name, ch);
                for (String w : name.split("[^a-z]+")) if (w.length() >= 3 && !stop.contains(w)) s.add(w, ch);
            }
        }
        return s;
    }

    static String flag(String code) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < code.length(); i++) b.appendCodePoint(0x1F1E6 + (code.charAt(i) - 'A'));
        return b.toString();
    }

    /** The form keys are stored and looked up in: no harakat, folded letters, lower case, «ال» dropped in front of each word. */
    static String key(String phrase) {
        String f = Norm.fold(Norm.norm(phrase.trim()));
        StringBuilder b = new StringBuilder();
        for (String w : f.split("\\s+")) {
            if (w.isEmpty()) continue;
            if (w.length() > 3 && w.startsWith("ال")) w = w.substring(2);
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        return b.toString();
    }

    private void add(String phrase, String emoji) {
        String k = key(phrase);
        if (k.isEmpty()) return;
        List<String> l = keys.get(k);
        if (l == null) {
            l = new ArrayList<>(2);
            keys.put(k, l);
            byFirst.computeIfAbsent(k.charAt(0), x -> new ArrayList<>()).add(k);
        }
        if (!l.contains(emoji) && l.size() < 4) l.add(emoji);
    }

    public int size() { return keys.size(); }

    private static volatile EmojiSuggest shared;

    /** The one list the bar and the emoji panel's search share (set when the dictionaries load). */
    public static EmojiSuggest shared() { return shared; }

    public static void setShared(EmojiSuggest e) { shared = e; }

    /** 3.1.6: the emoji panel's search: the name or phrase as typed, then names that start with it (from 2 letters), then a
     *  near spelling; each emoji once, at most max. Arabic and English. */
    public List<String> search(CharSequence query, int max) {
        List<String> out = new ArrayList<>();
        if (query == null || max <= 0) return out;
        String k = key(query.toString());
        if (k.isEmpty()) return out;
        LinkedHashSet<String> got = new LinkedHashSet<>();
        List<String> exact = keys.get(k);
        if (exact != null) got.addAll(exact);
        if (k.length() >= 2) {
            List<String> cand = byFirst.get(k.charAt(0));
            if (cand != null) {
                List<String> starts = new ArrayList<>(), inside = new ArrayList<>();
                for (String c : cand) if (!c.equals(k) && c.startsWith(k)) starts.add(c);
                // a word inside a phrase: «خير» finds «صباح الخير»
                if (k.length() >= 3) for (String c : keys.keySet())
                    if (c.indexOf(' ') > 0 && !c.startsWith(k) && c.contains(" " + k)) inside.add(c);
                java.util.Collections.sort(starts, (x, y) -> x.length() != y.length() ? x.length() - y.length() : x.compareTo(y));
                for (String c : starts) { if (got.size() >= max) break; got.addAll(keys.get(c)); }
                for (String c : inside) { if (got.size() >= max) break; got.addAll(keys.get(c)); }
            }
        }
        if (got.isEmpty()) for (String e : find(query.toString().trim(), max)) got.add(e);
        for (String e : got) { if (out.size() >= max) break; out.add(e); }
        return out;
    }

    /** Emoji for the end of before (the word being typed, or the word just finished when before ends in a space): the
     *  three- and two-word phrase first, then the word, then a near spelling of the word. At most max, best first. */
    public List<String> find(CharSequence before, int max) {
        List<String> out = new ArrayList<>();
        if (before == null || max <= 0) return out;
        String b = before.toString();
        int end = b.length();
        while (end > 0 && b.charAt(end - 1) == ' ') end--;
        if (end == 0 || b.length() - end > 1) return out;   // nothing typed, or more than one space after the word
        String[] words = b.substring(0, end).split("\\s+");
        int n = words.length;
        LinkedHashSet<String> got = new LinkedHashSet<>();
        for (int len = Math.min(3, n); len >= 1 && got.size() < max; len--) {
            StringBuilder p = new StringBuilder();
            for (int i = n - len; i < n; i++) { if (p.length() > 0) p.append(' '); p.append(words[i]); }
            List<String> l = keys.get(key(p.toString()));
            if (l != null) got.addAll(l);
        }
        if (got.isEmpty()) {
            String k = key(words[n - 1]);
            if (k.codePointCount(0, k.length()) >= 4) {
                int allow = k.length() >= 8 ? 2 : 1, best = allow + 1;
                List<String> cand = byFirst.get(k.charAt(0));
                List<String> bestKeys = new ArrayList<>();
                if (cand != null) for (String c : cand) {
                    if (c.indexOf(' ') >= 0 || Math.abs(c.length() - k.length()) > allow) continue;
                    int d = distance(k, c, best);
                    if (d < best) { best = d; bestKeys.clear(); bestKeys.add(c); }
                    else if (d == best) bestKeys.add(c);
                }
                if (best <= allow) for (String c : bestKeys) got.addAll(keys.get(c));
            }
        }
        for (String e : got) { if (out.size() >= max) break; out.add(e); }
        return out;
    }

    /** Edit distance with swapped neighbours counted as one (optimal string alignment); stops early past limit. */
    static int distance(String a, String b, int limit) {
        int n = a.length(), m = b.length();
        if (Math.abs(n - m) >= limit) return limit;
        int[] p2 = new int[m + 1], p1 = new int[m + 1], cur = new int[m + 1];
        for (int j = 0; j <= m; j++) p1[j] = j;
        for (int i = 1; i <= n; i++) {
            cur[0] = i;
            int rowMin = cur[0];
            for (int j = 1; j <= m; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int v = Math.min(Math.min(cur[j - 1] + 1, p1[j] + 1), p1[j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) v = Math.min(v, p2[j - 2] + 1);
                cur[j] = v;
                rowMin = Math.min(rowMin, v);
            }
            if (rowMin >= limit) return limit;
            int[] t = p2; p2 = p1; p1 = cur; cur = t;
        }
        return p1[m];
    }
}
