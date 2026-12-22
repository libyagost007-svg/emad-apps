package ly.emad.amr;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * مختبر: يقيّم نص التعرّف على الكلام (من أي محرك) بالنتيجة النهائية:
 * نوع الأمر، القناة، جهة الاتصال الصحيحة من 2500 اسم فيهم أسماء متشابهة، ونص الرسالة.
 * الاستعمال: java ly.emad.amr.Eval cases.tsv transcripts.tsv   (transcripts: engine<TAB>clip<TAB>caseId<TAB>ms<TAB>text)
 */
public class Eval {
    static final String[] KEY = {"عبدالعظيم", "عبودي", "وليد صميدة", "وليد سالم", "خالد الشريف", "خالد", "ماما", "سارة", "الحاج سالم",
            "أحمد الفيتوري", "محمد بكار", "حمودة", "عبدالسلام", "عبدالله", "ابوبكر الفيتوري", "عبد الحميد", "عبدالعزيز", "عبدالعال",
            "وليد الصميدعي", "وليد سعيد", "محمد بكير", "احمد الفيتوري الشغل", "سالم", "صميدة", "Khaled Alsharif", "سمية",
            "مفتاح بوزيد", "فرج العقوري", "خالتي فاطمة", "فاطمة", "مفتاح"};
    static final String[] FIRST = {"محمد", "أحمد", "علي", "عبد الله", "عبدالرحمن", "خالد", "سالم", "عمر", "يوسف", "إبراهيم", "Mohamed", "Ahmed",
            "حمودة", "مصطفى", "طارق", "وائل", "بشير", "بلال", "سارة", "فاطمة", "مريم", "هند", "نور", "Omar", "Ali", "حسين", "فرج", "مفتاح", "عادل",
            "صالح", "عبد الحكيم", "عبد الكريم", "عبدالمنعم", "ناصر", "منصور", "رمضان", "جمال", "فتحي", "نجلاء", "سعاد", "زينب", "اسامة", "انس"};
    static final String[] LAST = {"الشريف", "بكار", "العبيدي", "المسماري", "الفيتوري", "البرعصي", "الحاسي", "العقوري", "المغربي", "بوزيد", "",
            "الشغل", "المصرف", "الورفلي", "الزوي", "الترهوني", "Alsharif", "بن عامر", "المنفي", "الكيلاني", "القماطي"};

    static List<String> contacts() {
        Random r = new Random(11);
        LinkedHashSet<String> s = new LinkedHashSet<>(Arrays.asList(KEY));
        while (s.size() < 2500) {
            String n = FIRST[r.nextInt(FIRST.length)] + " " + LAST[r.nextInt(LAST.length)];
            if (r.nextInt(5) == 0) n += " " + (r.nextInt(90) + 10);
            n = n.trim();
            // ما نضيفوش نسخ من الأسماء المهمة (نحافظوا على إن المقصود واحد بس)
            boolean clash = false;
            for (String k : KEY) if (Cmd.norm(k).equals(Cmd.norm(n))) clash = true;
            if (!clash) s.add(n);
        }
        return new ArrayList<>(s);
    }

    static int asks;
    static final long NOW;
    static { Calendar c = Calendar.getInstance(); c.set(2026, Calendar.DECEMBER, 21, 13, 30, 0); NOW = c.getTimeInMillis(); }

    static String[] expectOf(Map<String, String[]> cases, String id) { return cases.get(id); }

    /** يرجع "" لو صح، وإلا السبب. */
    static boolean heal = !"0".equals(System.getenv("HEAL"));

    static String judge(String[] e, String text, Who who) {
        String type = e[2];
        if (heal && !type.equals("ANS")) text = Heal.fix(text, who.index::words);
        if (type.equals("ANS")) {
            Cmd.Answer a = heal ? Heal.answer(text) : Cmd.answer(text);
            return a.name().equals(e[4]) ? "" : "جواب " + a;
        }
        List<Cmd> l = Cmd.parse(text, who.index::words, NOW);
        if (l.isEmpty()) return "ما فهمش";
        if (type.equals("MULTI")) {
            String[] want = e[4].split(";");
            StringBuilder got = new StringBuilder();
            for (Cmd c : l) got.append(c.type).append(c.who != null ? ":" + c.who : "").append(" ");
            if (l.size() != want.length) return want.length + " مهام بدل " + l.size() + " [" + got.toString().trim() + "]";
            for (int i = 0; i < want.length; i++) {
                String[] w = want[i].split(":", 2);
                Cmd c = l.get(i);
                if (!c.type.name().equals(w[0])) return "المهمة " + (i + 1) + " نوعها " + c.type + " [" + got.toString().trim() + "]";
                if (w.length > 1 && (w[0].equals("CALL") || w[0].equals("SEND"))) {
                    Who.Hit h = who.find(c.who);
                    if (c.whoFull != null) { Who.Hit full = who.find(c.whoFull); if (full != null && (h == null || full.score >= h.score)) h = full; }
                    if (h == null || !Cmd.norm(h.name).equals(Cmd.norm(w[1]))) return "المهمة " + (i + 1) + " لـ" + h + " بدل " + w[1];
                }
            }
            return "";
        }
        Cmd c = l.get(0);
        if (!c.type.name().equals(type)) return "النوع " + c.type;
        if (!e[3].equals("-") && !c.channel.name().equals(e[3])) return "القناة " + c.channel;
        if (type.equals("CALL") || type.equals("SEND")) {
            // نفس منطق Runner.prepare: الاسم الكامل بعد الفعل لو أحسن
            Who.Hit h = who.find(c.who);
            if (c.whoFull != null) {
                Who.Hit full = who.find(c.whoFull);
                if (full != null && (h == null || full.score >= h.score)) h = full;
            }
            String spoken = c.who;
            if (h == null) return "ما لقاش جهة اتصال لـ«" + spoken + "»";
            if (!Cmd.norm(h.name).equals(Cmd.norm(e[4]))) return "جهة اتصال غلط " + h + " بدل " + e[4];
            if (type.equals("CALL") && h.score < 90) asks++;
            if (type.equals("SEND") && !e[5].equals("-")) {
                String got = Cmd.norm(c.text == null ? "" : c.text), want = Cmd.norm(e[5]);
                int d = Match.lev(got, want);
                if (d > Math.max(2, want.length() / 4)) return "نص الرسالة «" + c.text + "»";
            }
        }
        if (type.equals("OPEN")) {
            if (c.app == null || !Cmd.norm(c.app).replace(" ", "").contains(Cmd.norm(e[4]).replace(" ", ""))) return "التطبيق «" + c.app + "»";
        }
        if (type.equals("TOGGLE")) {
            if (c.toggle == null || !c.toggle.name().equals(e[4])) return "المفتاح " + c.toggle;
            if (c.on != e[5].equals("on")) return "تشغيل/إطفاء غلط";
        }
        return "";
    }

    public static void main(String[] a) throws Exception {
        Map<String, String[]> cases = new LinkedHashMap<>();
        for (String line : Files.readAllLines(Paths.get(a[0]), StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] p = line.split("\t");
            cases.put(p[0], p);
        }
        List<String> names = contacts();
        long t0 = System.currentTimeMillis();
        Who who = new Who(names);
        System.out.println("جهات اتصال: " + names.size() + " · بناء الفهرس " + (System.currentTimeMillis() - t0) + "ms");
        if (a.length < 2) {
            // الحقيقة المكتوبة: نتأكد إن الفهم نفسه سليم
            int ok = 0;
            for (String[] e : cases.values()) {
                String r = judge(e, e[1], who);
                if (r.isEmpty()) ok++; else System.out.println("FAIL " + e[0] + " «" + e[1] + "» → " + r);
            }
            System.out.println("ORACLE " + ok + "/" + cases.size());
            System.exit(ok == cases.size() ? 0 : 1);
        }
        Map<String, int[]> per = new TreeMap<>();
        Map<String, long[]> time = new TreeMap<>();
        StringBuilder fails = new StringBuilder();
        for (String line : Files.readAllLines(Paths.get(a[1]), StandardCharsets.UTF_8)) {
            String[] p = line.split("\t", -1);
            if (p.length < 5) continue;
            String eng = p[0], clip = p[1], id = p[2];
            String[] e = cases.get(id);
            if (e == null) continue;
            String r = judge(e, p[4], who);
            int[] s = per.computeIfAbsent(eng, k -> new int[2]);
            s[1]++; if (r.isEmpty()) s[0]++;
            long[] t = time.computeIfAbsent(eng, k -> new long[2]);
            t[0] += Long.parseLong(p[3].isEmpty() ? "0" : p[3]); t[1]++;
            if (!r.isEmpty()) fails.append(eng).append(" ").append(clip).append(" «").append(p[4]).append("» → ").append(r).append('\n');
        }
        System.out.println("==== النتيجة النهائية (الأمر الصحيح للشخص الصحيح) ====");
        for (Map.Entry<String, int[]> x : per.entrySet()) {
            long[] t = time.get(x.getKey());
            System.out.printf("SCORE %-28s %3d/%3d  (%.1f%%)  avg %dms%n", x.getKey(), x.getValue()[0], x.getValue()[1],
                    100.0 * x.getValue()[0] / x.getValue()[1], t[1] == 0 ? 0 : t[0] / t[1]);
        }
        System.out.println("==== الأخطاء ====");
        System.out.print(fails);
    }
}
