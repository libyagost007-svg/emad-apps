package ly.emad.amr;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** مطابقة الاسم المنطوق بأسماء جهات الاتصال، حتى لو محفوظة بالإنجليزي (خالد = Khaled). */
final class Match {
    private Match() {}

    /** هيكل الحروف الساكنة: «خالد» و«Khaled» الاثنين = kld. */
    static String skeleton(String s) {
        if (s == null) return "";
        String n = Cmd.norm(s);
        StringBuilder b = new StringBuilder();
        String lat = n.toLowerCase(Locale.ROOT)
                .replace("kh", "k").replace("sh", "s").replace("th", "t").replace("dh", "d").replace("gh", "g")
                .replace("ch", "s").replace("ph", "f").replace("ck", "k").replace("q", "k").replace("c", "k")
                .replace("x", "ks").replace("v", "f").replace("p", "b");
        for (int i = 0; i < lat.length(); i++) {
            char ch = lat.charAt(i);
            char o;
            switch (ch) {
                case 'ب': o = 'b'; break;
                case 'ت': case 'ث': case 'ط': o = 't'; break;
                case 'ج': o = 'j'; break;
                case 'ح': case 'ه': o = 'h'; break;
                case 'خ': case 'ق': case 'ك': o = 'k'; break;
                case 'د': case 'ذ': case 'ض': o = 'd'; break;
                case 'ر': o = 'r'; break;
                case 'ز': case 'ظ': o = 'z'; break;
                case 'س': case 'ش': case 'ص': o = 's'; break;
                case 'غ': o = 'g'; break;
                case 'ف': o = 'f'; break;
                case 'ل': o = 'l'; break;
                case 'م': o = 'm'; break;
                case 'ن': o = 'n'; break;
                default:
                    if (ch >= 'a' && ch <= 'z' && "aeiouwy".indexOf(ch) < 0) o = ch;
                    else if (ch == ' ') o = ' ';
                    else o = 0;
            }
            if (o == 0) continue;
            // «ه» في آخر الكلمة تاء مربوطة: ما تنحسبش
            if (ch == 'ه' && (i + 1 == lat.length() || lat.charAt(i + 1) == ' ')) continue;
            if (b.length() > 0 && b.charAt(b.length() - 1) == o && o != ' ') continue;
            b.append(o);
        }
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    private static String noAl(String w) { return w.startsWith("ال") && w.length() > 3 ? w.substring(2) : w; }

    /** درجة التطابق 0..100. */
    static int score(String spoken, String contact) {
        String q = Cmd.norm(spoken), c = Cmd.norm(contact);
        if (q.isEmpty() || c.isEmpty()) return 0;
        if (q.equals(c)) return 100;
        // «عبد العظيم» = «عبدالعظيم»، «ابو بكر» = «ابوبكر»
        String qn = q.replace(" ", ""), cn = c.replace(" ", "");
        if (qn.equals(cn)) return 96;
        if (cn.startsWith(qn) && Cmd.words(q).size() > 1 && c.replace(" ", "").length() > qn.length()) {
            // «عبد العظيم» من «عبدالعظيم بكار»: الكلمات المنطوقة كلها = أول الاسم
            String firstJoined = "";
            for (String w : Cmd.words(c)) { firstJoined += w; if (firstJoined.equals(qn)) return 86; if (firstJoined.length() > qn.length()) break; }
        }
        List<String> cw = Cmd.words(c), qw = Cmd.words(q);
        if (c.startsWith(q + " ")) return 85;
        if (c.contains(" " + q + " ") || c.endsWith(" " + q)) return 70;
        if (noAl(q).equals(noAl(c))) return 95;
        String qs = skeleton(q), cs = skeleton(c);
        if (!qs.isEmpty() && qs.equals(cs)) return 90;
        if (qs.replace(" ", "").length() >= 3 && qs.replace(" ", "").equals(cs.replace(" ", ""))) return 88;
        List<String> cskel = new ArrayList<>();
        for (String w : cw) cskel.add(skeleton(w));
        String q0 = skeleton(qw.get(0));
        if (qw.size() == 1 && !cskel.isEmpty() && q0.length() >= 2 && q0.equals(cskel.get(0))) return 80;
        if (qw.size() == 1 && !cskel.isEmpty() && q0.length() == 1 && qw.get(0).length() >= 3 && q0.equals(cskel.get(0))) return 65;
        if (qw.size() > 1 && qw.size() <= cskel.size()) {
            boolean all = true;
            for (int i = 0; i < qw.size(); i++) if (!skeleton(qw.get(i)).equals(cskel.get(i))) { all = false; break; }
            if (all) return 85;
        }
        // كلام المحرك الداخلي: «خالد شريف» = «خالد الشريف»، «وليد سالمن» ≈ «وليد سالم» (كلمة وحدة بحرف زايد/ناقص)
        if (qw.size() > 1 && qw.size() <= cw.size()) {
            int exact = 0, near = 0;
            for (int i = 0; i < qw.size(); i++) {
                String a = skeleton(noAl(qw.get(i))), b = skeleton(noAl(cw.get(i)));
                if (a.equals(b) && !a.isEmpty()) exact++;
                else if (Math.min(a.length(), b.length()) >= 3 && Math.max(a.length(), b.length()) >= 4 && a.charAt(0) == b.charAt(0) && lev(a, b) <= 1) near++;
            }
            if (exact == qw.size()) return 84;
            if (exact == qw.size() - 1 && near == 1 && exact >= 1) return 78;
        }
        for (String w : cw) if (noAl(w).equals(noAl(q))) return 65;
        if (qw.size() == 1) for (String s : cskel) if (q0.length() >= 3 && s.equals(q0)) return 60;
        if (q.length() >= 4 && c.length() >= 4 && lev(q, c) <= 1) return 55;
        if (q.length() >= 4 && !cw.isEmpty() && lev(q, cw.get(0)) <= 1) return 50;
        return 0;
    }

    static int lev(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }

    /** يحدد كم كلمة من الجملة تمثل اسم من القائمة (أطول تطابق قوي). */
    static int words(List<String> norm, int from, List<String> contactNames) {
        int best = 0;
        for (int k = Math.min(3, norm.size() - from); k >= 1; k--) {
            String q = String.join(" ", norm.subList(from, from + k));
            for (String c : contactNames) {
                int sc = score(q, c);
                if (sc >= (k == 1 ? 60 : 78)) return k;
            }
        }
        return best;
    }
}
