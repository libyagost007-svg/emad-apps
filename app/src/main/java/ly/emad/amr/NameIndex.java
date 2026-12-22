package ly.emad.amr;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * فهرس أسماء جهات الاتصال: كل التطبيع والهياكل محسوبة مرة وحدة، فمطابقة الكلام مع آلاف الأسماء
 * تاخذ أجزاء من الملي ثانية بدل ثواني (عند عماد 2509 جهة اتصال).
 */
final class NameIndex {
    final List<String> names;
    private final Set<String> fullNorm = new HashSet<>(), fullNoAl = new HashSet<>(), fullSkel = new HashSet<>();
    /** بادئات بالكلمات: «خالد»، «خالد الشريف» من «خالد الشريف المحامي». */
    private final Set<String> prefixNorm = new HashSet<>(), prefixSkel = new HashSet<>();
    /** بدون مسافات: «عبدالعظيم» و«عبد العظيم» نفس الشي. */
    private final Set<String> noSpace = new HashSet<>(), noSpaceSkel = new HashSet<>();
    private final Map<String, List<String>> byNoSpace = new HashMap<>(), byNoSpaceSkel = new HashMap<>();
    private final Set<String> anyWordNoAl = new HashSet<>(), anyWordSkel = new HashSet<>(), firstWordSkel = new HashSet<>();
    /** للبحث: الهيكل الكامل → الأسماء. */
    private final Map<String, List<String>> bySkelPrefix = new HashMap<>(), byWord = new HashMap<>();

    NameIndex(List<String> names) {
        this.names = names;
        for (String n : names) add(n);
    }

    static String noAl(String w) { return w.startsWith("ال") && w.length() > 3 ? w.substring(2) : w; }

    private void add(String name) {
        String n = Cmd.norm(name);
        if (n.isEmpty()) return;
        List<String> w = Cmd.words(n);
        fullNorm.add(n);
        StringBuilder na = new StringBuilder();
        for (String x : w) na.append(na.length() > 0 ? " " : "").append(noAl(x));
        fullNoAl.add(na.toString());
        fullSkel.add(Match.skeleton(n));
        StringBuilder joined = new StringBuilder();
        for (String x : w) {
            joined.append(x);
            noSpace.add(joined.toString());
            noSpaceSkel.add(Match.skeleton(joined.toString()));
            byNoSpace.computeIfAbsent(joined.toString(), k -> new ArrayList<>()).add(name);
        }
        StringBuilder pn = new StringBuilder(), ps = new StringBuilder();
        for (int i = 0; i < w.size(); i++) {
            String sk = Match.skeleton(w.get(i));
            pn.append(i > 0 ? " " : "").append(w.get(i));
            ps.append(i > 0 ? " " : "").append(sk);
            prefixNorm.add(pn.toString());
            prefixSkel.add(ps.toString());
            bySkelPrefix.computeIfAbsent(ps.toString(), k -> new ArrayList<>()).add(name);
            anyWordNoAl.add(noAl(w.get(i)));
            anyWordSkel.add(sk);
            byWord.computeIfAbsent(noAl(w.get(i)), k -> new ArrayList<>()).add(name);
            byWord.computeIfAbsent("#" + sk, k -> new ArrayList<>()).add(name);
            if (i == w.size() - 1) byNoSpaceSkel.computeIfAbsent(ps.toString().replace(" ", ""), k -> new ArrayList<>()).add(name);
            if (i == 0) firstWordSkel.add(sk);
        }
    }

    /** نفس قواعد Match.words (≥60 لكلمة وحدة، ≥78 لأكثر) لكن بالفهرس. */
    int words(List<String> norm, int from) {
        for (int k = Math.min(3, norm.size() - from); k >= 1; k--) {
            List<String> qw = norm.subList(from, from + k);
            String q = String.join(" ", qw);
            if (fullNorm.contains(q) || prefixNorm.contains(q)) return k;
            String qn = q.replace(" ", "");
            // الكلمات الأولى (بدون الأخيرة) اسم كامل بالضبط: الكلمة الزايدة لازم تطابق بالضبط، مش تقريباً
            // («حمودة كلمني» = حمودة + رسالة، مش «حمودة الكيلاني»)
            if (k > 1 && exactBase(norm, from, k)) {
                StringBuilder na0 = new StringBuilder();
                for (String x : qw) na0.append(na0.length() > 0 ? " " : "").append(noAl(x));
                if (fullNorm.contains(q) || prefixNorm.contains(q) || fullNoAl.contains(na0.toString()) || noSpace.contains(qn)) return k;
                // نفس الحروف بالضبط (الشريف = Alsharif) مقبول، التقريب لا
                StringBuilder sk0 = new StringBuilder();
                for (String x : qw) sk0.append(sk0.length() > 0 ? " " : "").append(Match.skeleton(x));
                String qs0 = Match.skeleton(q);
                boolean longLast = Match.skeleton(qw.get(k - 1)).length() >= 3;
                if (longLast && ((!qs0.isEmpty() && fullSkel.contains(qs0)) || (prefixSkel.contains(sk0.toString()) && !sk0.toString().contains("  ")))) return k;
                continue;
            }
            if (k > 1 && noSpace.contains(qn)) return k;
            if (k > 1 && qn.length() >= 6 && noSpaceSkel.contains(Match.skeleton(qn)) && Match.skeleton(qn).length() >= 4) return k;
            StringBuilder na = new StringBuilder(), sk = new StringBuilder();
            for (String x : qw) { na.append(na.length() > 0 ? " " : "").append(noAl(x)); sk.append(sk.length() > 0 ? " " : "").append(Match.skeleton(x)); }
            if (fullNoAl.contains(na.toString())) return k;
            String qs = Match.skeleton(q);
            if (!qs.isEmpty() && fullSkel.contains(qs)) return k;
            if (k > 1) {
                if (prefixSkel.contains(sk.toString()) && !sk.toString().contains("  ")) return k;
                if (nearPrefix(qw)) return k;
                continue;
            }
            String w = qw.get(0), s = sk.toString();
            if (s.length() >= 2 && firstWordSkel.contains(s)) return 1;
            if (s.length() == 1 && w.length() >= 3 && firstWordSkel.contains(s)) return 1;
            if (anyWordNoAl.contains(noAl(w)) && w.length() >= 2) return 1;
            if (s.length() >= 3 && anyWordSkel.contains(s)) return 1;
        }
        return 0;
    }

    /** أول j كلمات (j أقل من k) اسم كامل بالضبط (بحرف الجر ولا بدونه)؟ */
    private boolean exactBase(List<String> norm, int from, int k) {
        for (int j = 1; j < k; j++) {
            List<String> sub = norm.subList(from, from + j);
            if (exactFull(sub) || exactFullStripped(sub)) return true;
        }
        return false;
    }

    /** «لماما» / «بخالد»: بعد شيل حرف الجر اسم كامل بالضبط. */
    private boolean exactFullStripped(List<String> qw) {
        String f = qw.get(0);
        if (f.length() < 4 || !(f.startsWith("ل") || f.startsWith("ب"))) return false;
        List<String> t = new ArrayList<>(qw);
        t.set(0, f.startsWith("لل") ? "ال" + f.substring(2) : f.substring(1));
        return exactFull(t);
    }

    private boolean exactFull(List<String> qw) {
        String q = String.join(" ", qw);
        if (fullNorm.contains(q)) return true;
        StringBuilder na = new StringBuilder();
        for (String x : qw) na.append(na.length() > 0 ? " " : "").append(noAl(x));
        return fullNoAl.contains(na.toString()) || (qw.size() > 1 && noSpace.contains(q.replace(" ", "")));
    }

    /** «وليد سالمن» ≈ «وليد سالم»، «خالد شريف» ≈ «خالد الشريف»: نفس Match.score (76/84) بالفهرس. */
    private boolean nearPrefix(List<String> qw) {
        String firstSk = Match.skeleton(qw.get(0));
        List<String> cand = bySkelPrefix.get(firstSk);
        if (cand == null || cand.size() > 600) return false;
        String q = String.join(" ", qw);
        for (String c : cand) {
            if (Cmd.words(Cmd.norm(c)).size() < qw.size()) continue;
            if (Match.score(q, c) >= 78) return true;
        }
        return false;
    }

    /** المرشحين لاسم منطوق (باش ما نحسبوش الدرجة على كل الأسماء). */
    List<String> candidates(String spoken) {
        Set<String> out = new HashSet<>();
        String n = Cmd.norm(spoken);
        List<String> w = Cmd.words(n);
        if (w.isEmpty()) return new ArrayList<>();
        StringBuilder ps = new StringBuilder();
        for (int i = 0; i < w.size(); i++) {
            ps.append(i > 0 ? " " : "").append(Match.skeleton(w.get(i)));
            List<String> l = bySkelPrefix.get(ps.toString());
            if (l != null) out.addAll(l);
        }
        List<String> ns = byNoSpace.get(n.replace(" ", ""));
        if (ns != null) out.addAll(ns);
        // «عبد العظيمي» (المحرك الداخلي يزيد حرف علة) ← «عبدالعظيم»
        StringBuilder qs = new StringBuilder();
        for (String x : w) qs.append(Match.skeleton(x));
        List<String> nss = byNoSpaceSkel.get(qs.toString().replace(" ", ""));
        if (nss != null && nss.size() < 400) out.addAll(nss);
        for (String x : w) {
            List<String> a = byWord.get(noAl(x));
            if (a != null) out.addAll(a);
            List<String> b = byWord.get("#" + Match.skeleton(x));
            if (b != null && b.size() < 400) out.addAll(b);
        }
        return new ArrayList<>(out);
    }
}
