package ly.emad.amr;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * تصليح كلام المحرك الداخلي قبل الفهم (جافا خالصة).
 * Whisper يكتب الكلام الليبي بإملاء فصحى أو يلصق/يقسم الكلمات غلط:
 * «التصل بعبد العظيم» ← «اتصل بعبد العظيم»، «افتحوا تساب» ← «افتح واتساب»، «ابعت مسجل سارة» ← «ابعت مسج لسارة»،
 * «حطم نبه» ← «حط منبه»، «دقى على» ← «دق على»، «قول له» ← «قوله».
 * يلمس بس كلمات الأوامر (الأفعال والتطبيقات والقنوات)، وما يغيرش نص الرسالة.
 */
final class Heal {
    private Heal() {}

    static final Set<String> APPS = new HashSet<>(Arrays.asList("واتساب", "الواتساب", "الواتس", "واتس", "تيليجرام", "ماسنجر", "يوتيوب", "اليوتيوب",
            "فيسبوك", "الفيسبوك", "انستقرام", "الانستقرام", "انستا", "الانستا", "انستغرام", "تيك", "توك", "سناب", "الكاميرا", "الاعدادات", "الرسايل", "الرسائل", "المعرض", "الخرائط"));
    static final Set<String> HEAD = new HashSet<>(Arrays.asList("مسج", "رساله", "رسالة", "علي", "ع", "منبه", "الكشاف", "البلوتوث", "الواي", "فاي",
            "الوايفاي", "النت", "البيانات", "صامت", "الصامت", "هزاز", "منبه", "ذكرني", "فكرني", "صحيني", "اقرالي", "قرالي", "الساعه", "البطاريه",
            "الصوت", "علي", "وطي", "نزل", "طلع", "عل", "صوره", "سكرين", "الشاشه"));

    static final Set<String> VOCAB = new HashSet<>();
    static {
        for (Set<String> s : Arrays.asList(Cmd.SEND_V, Cmd.SAY_V, Cmd.REPLY_V, Cmd.CALL_V, Cmd.OFF_V, Cmd.ON_V, Cmd.OPEN_V))
            for (String w : s) VOCAB.add(Cmd.norm(w));
        for (String w : APPS) VOCAB.add(Cmd.norm(w));
        for (String w : HEAD) VOCAB.add(Cmd.norm(w));
    }
    /** الأفعال بس (للبداية وبعد «و»). */
    static final Set<String> VERBS = new HashSet<>();
    static {
        for (Set<String> s : Arrays.asList(Cmd.SEND_V, Cmd.SAY_V, Cmd.REPLY_V, Cmd.CALL_V, Cmd.OFF_V, Cmd.ON_V, Cmd.OPEN_V))
            for (String w : s) VERBS.add(Cmd.norm(w));
        VERBS.addAll(Arrays.asList("ذكرني", "فكرني", "صحيني", "اقرالي", "قرالي", "كم", "قداش"));
    }

    static boolean known(String w, Cmd.Names names) {
        if (VOCAB.contains(w)) return true;
        if (w.startsWith("و") && w.length() >= 3 && VOCAB.contains(w.substring(1))) return true;
        return isName(w, names);
    }

    private static boolean isName(String w, Cmd.Names names) {
        if (names == null || names == Cmd.NO_NAMES || w.length() < 2) return false;
        List<String> one = new ArrayList<>();
        one.add(w);
        if (names.match(one, 0) > 0) return true;
        for (String p : new String[]{"ل", "ب", "لل"}) {
            if (w.startsWith(p) && w.length() > p.length() + 1) {
                one.set(0, (p.equals("لل") ? "ال" : "") + w.substring(p.length()));
                if (names.match(one, 0) > 0) return true;
            }
        }
        return false;
    }

    /** كلمة قريبة من فعل أمر («التصل»، «دقى»، «إبعط») ← الفعل؛ null لو ما فيش. */
    static String verbLike(String w) {
        if (VERBS.contains(w)) return w;
        List<String> tries = new ArrayList<>();
        tries.add(w);
        if (w.startsWith("ال") && w.length() >= 4) { tries.add("ا" + w.substring(2)); tries.add(w.substring(2)); } // «التصل» ← «اتصل»
        String t = w.replaceAll("[اىهي]+$", "");                                                                 // «دقى»، «كلما» ← «دق»، «كلم»
        if (!t.equals(w) && t.length() >= 2) tries.add(t);
        if (w.endsWith("وا") && w.length() >= 5) tries.add(w.substring(0, w.length() - 2));                       // «افتحوا» ← «افتح»
        if (w.startsWith("و") && w.length() >= 4) tries.add("ا" + w.substring(1));                                // «وبعت» ← «ابعت» (بعد الواو)
        if (w.startsWith("ا") && w.length() >= 3) tries.add(w.substring(1));                                      // «ارن» ← «رن»
        for (String x : tries) if (VERBS.contains(x)) return x;
        // نفس الحروف الساكنة («ابعط»، «ابعات») مع نفس الطول تقريباً
        String sk = Match.skeleton(w);
        if (sk.replace(" ", "").length() >= 2) {
            for (String v : VERBS) {
                if (Math.abs(v.length() - w.length()) <= 1 && Match.skeleton(v).equals(sk) && v.length() >= 3) return v;
            }
        }
        return null;
    }

    static String fix(String spoken, Cmd.Names names) {
        if (spoken == null) return null;
        spoken = Cmd.phrases(spoken);
        List<String> w = new ArrayList<>(Cmd.words(spoken.replaceAll("[،,.؟?!؛\"«»…]", " ")));
        if (w.isEmpty()) return spoken;
        // «اممم»، «يعني»، «اه» في البداية (تردد)
        while (!w.isEmpty() && Cmd.norm(w.get(0)).matches("(ا+م+|ام+|اه+|يعني|اوه+|ايه+ه|طيب|خلي)")) w.remove(0);
        if (w.isEmpty()) return spoken;
        int body = Integer.MAX_VALUE; // من وين يبدا نص الرسالة (ما نصلحوش كلام الرسالة)
        for (int i = 0; i < w.size(); i++) {
            String n = Cmd.norm(w.get(i));
            boolean head = i == 0 || (n.startsWith("و") && n.length() >= 4 && i > 0) || (i > 0 && Cmd.norm(w.get(i - 1)).equals("و"));
            if (i >= body && !(head && VERBS.contains(n.startsWith("و") ? n.substring(1) : n))) continue;
            if (i >= body) body = Integer.MAX_VALUE;
            if (names != null && head) body = bodyStart(w, i, names);
            // 1) أول كلمة أو أول أمر بعد «و»: فعل
            if (head && !VERBS.contains(n) && !(n.startsWith("و") && VERBS.contains(n.substring(1)))) {
                String core = n.startsWith("و") && i > 0 ? n.substring(1) : n;
                String v = verbLike(core);
                if (v == null && n.startsWith("و") && i > 0) v = verbLike(n); // «وبعت» ← «ابعت»
                if (v != null) { w.set(i, (n.startsWith("و") && i > 0 ? "و" : "") + v); continue; }
            }
            // 3) كلمة قريبة من اسم تطبيق في أول الأمر: «تساب»/«تسابا» ← «واتساب»
            if (i <= 3 && !known(n, names) && n.length() >= 3) {
                String app = APPS_SK(n.replaceAll("[اىهي]+$", ""));
                if (app == null) app = APPS_SK(n);
                if (app != null) { w.set(i, app); continue; }
                if (i >= 1 && i <= 2) {
                    String sk = Match.skeleton(n);
                    for (String hw : HEAD) if (sk.length() >= 3 && Match.skeleton(hw).equals(sk) && Math.abs(hw.length() - n.length()) <= 1) { w.set(i, hw); break; }
                }
            }
            if (i + 1 >= w.size() || i > 6) continue;
            // 2) كلمتين (أو ثلاثة) ملصوقين/مقسومين غلط: نعيدوا التقسيم لو الطرفين كلمات أوامر أو أسماء
            String a = n, b = Cmd.norm(w.get(i + 1));
            // الكلمة الأولى سليمة: ما نلمسوش (ما نخربوش «قوله السلام» ولا الأسماء)
            if (known(a, names) || i > 3) continue;
            String wa = "";
            if (a.startsWith("و") && i > 0) { wa = "و"; a = a.substring(1); }
            String[] best = resplit(a + b, names);
            if (best != null) { w.set(i, wa + best[0]); w.set(i + 1, best[1]); continue; }
            if (i + 2 < w.size()) {
                String c = Cmd.norm(w.get(i + 2));
                if (!(known(b, names) && known(c, names))) {
                    String[] b3 = resplit(a + b + c, names);
                    if (b3 != null) { w.set(i, wa + b3[0]); w.set(i + 1, b3[1]); w.remove(i + 2); }
                }
            }
        }
        // «لعد العظيم»/«عب السلام» ← «عبد …»، «بابوا بكر» ← «بابو بكر»
        for (int i = 0; i + 1 < w.size(); i++) {
            String n = Cmd.norm(w.get(i)), next = Cmd.norm(w.get(i + 1));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(ل|ب|لل)?(عب|عد|ابد|عبد)$").matcher(n);
            if (m.matches() && next.startsWith("ال") && !known(n, names)) { w.set(i, (m.group(1) == null ? "" : m.group(1)) + "عبد"); continue; }
            m = java.util.regex.Pattern.compile("^(ل|ب)?(ابوا|ابو|بو)$").matcher(n);
            if (m.matches() && !n.endsWith("ابو")) w.set(i, (m.group(1) == null ? "" : m.group(1)) + "ابو");
        }
        // القناة بعد «على/ع»: «الواتات»، «الواوس» ← «الواتس»
        for (int i = 1; i < w.size(); i++) {
            String prev = Cmd.norm(w.get(i - 1)), n = Cmd.norm(w.get(i));
            if ((prev.equals("علي") || prev.equals("ع")) && n.startsWith("الوا") && !APPS.contains(n) && Match.lev(n, "الواتس") <= 2) w.set(i, "الواتس");
        }
        String out = String.join(" ", w);
        // «قول له» / «قل لها» ← «قوله» / «قولها»
        out = out.replaceAll("(^|\\s)(قول|قل) (له|لو)(\\s|$)", "$1قوله$4").replaceAll("(^|\\s)(قول|قل) (لها)(\\s|$)", "$1قولها$4");
        return out;
    }

    /** بعد «ابعت لخالد» / «قول لماما»: الرسالة تبدا بعد الاسم. */
    private static int bodyStart(List<String> w, int h, Cmd.Names names) {
        String v = Cmd.norm(w.get(h));
        if (v.startsWith("و")) v = v.substring(1);
        boolean send = v.startsWith("ابعت") || v.startsWith("ابعث") || v.startsWith("ارسل") || v.startsWith("راسل") || v.startsWith("قول") || v.equals("قل") || v.startsWith("خبر") || v.startsWith("بلغ");
        if (!send) return Integer.MAX_VALUE;
        List<String> nw = new ArrayList<>();
        for (String x : w) nw.add(Cmd.norm(x));
        for (int j = h + 1; j <= Math.min(h + 4, nw.size() - 1); j++) {
            int k = Cmd.nameAtPrefixed(nw, j, names);
            if (k > 0) return j + k;
        }
        return Integer.MAX_VALUE;
    }

    /** نقسموا الكلمة الملصوقة لكلمتين معروفتين (فعل/تطبيق/قناة + اسم أو كلمة أوامر). */
    private static String[] resplit(String joined, Cmd.Names names) {
        for (int k = 2; k <= joined.length() - 2; k++) {
            String l = joined.substring(0, k), r = joined.substring(k);
            String lv = VOCAB.contains(l) ? l : verbLike(l);
            if (lv == null) continue;
            String rr = r;
            if (!known(rr, names)) {
                // «تسابا» ← «واتساب»، «واتسابة» ← «واتساب»
                String strip = rr.replaceAll("[اىهي]+$", "");
                if (known(strip, names)) rr = strip;
                else if (APPS_SK(rr) != null) rr = APPS_SK(rr);
                else continue;
            }
            return new String[]{lv, rr};
        }
        return null;
    }

    private static String APPS_SK(String w) {
        String sk = Match.skeleton(w);
        if (sk.length() < 3) return null;
        for (String a : APPS) if (Match.skeleton(a).equals(sk) || Match.skeleton(a).equals("l" + sk) || ("l" + Match.skeleton(a)).equals(sk)) return a;
        return null;
    }

    /**
     * جواب «نرسل ولا لا؟» من المحرك الداخلي: كلمة قصيرة بتسجيل قصير غالباً تطلع ناقصة
     * («ل.» = «لا»، «بح/با/به» = «باهي»، «أيوهي باته» = «ايوه ابعتها»). الغلط في «إيه» أخطر من الغلط في «لا»،
     * فـ«إيه» تحتاج علامة واضحة، والشك يرجع سؤال من جديد.
     */
    static Cmd.Answer answer(String spoken) {
        Cmd.Answer a = Cmd.answer(spoken);
        if (a != Cmd.Answer.UNCLEAR) return a;
        String n = Cmd.norm(spoken == null ? "" : spoken.replaceAll("[،,.؟?!؛\"«»…]", " ")).trim();
        if (n.isEmpty()) return Cmd.Answer.UNCLEAR;
        List<String> w = Cmd.words(n);
        String f = w.get(0);
        // لا
        if (n.contains("خلاص") || n.contains("خلص") || n.matches("^(لا+|لأ|لاء|ل)( .*)?$") || (f.startsWith("ل") && f.length() <= 4 && !f.equals("لو"))
                || n.matches(".*(ما تبعت|ماتبعت|بلاش|الغي|كنسل|تبعش|تبعتش|ترسلش|ما ترسل).*"))
            return n.matches(".*(ابعت|ارسل).*") && !n.matches(".*(ما تبعت|ماتبعت|لا تبعت).*") ? Cmd.Answer.UNCLEAR : Cmd.Answer.NO;
        // إيه: «ارسل» بأي إملاء، «ايوه/ايه»، «باهي» ناقصة، «ابعتها/باته»
        String sk = Match.skeleton(f);
        // «أفسل»/«أسل» = «ارسل» (حرف واحد غلط، ونفس النهاية)
        boolean rsl = sk.length() == 3 && sk.endsWith("sl") && Match.lev(sk, "rsl") <= 1;
        if (sk.equals("rsl") || sk.equals("rsln") || rsl || f.matches("ايو.*|اي+ه*|ايوا|ايوه|اه") || (f.startsWith("ب") && f.length() <= 4 && !f.startsWith("بط"))
                || sk.equals("bt") || sk.equals("btt") || sk.equals("btth") || n.matches(".*(ابعت|ابعث|بعت|ارسل).*"))
            return Cmd.Answer.YES;
        return Cmd.Answer.UNCLEAR;
    }

    static final Set<String> TITLES = new HashSet<>(Arrays.asList("الحاج", "الحاجه", "حاج", "حاجه", "الدكتور", "دكتور", "الدكتوره", "دكتوره", "د",
            "الاستاذ", "استاذ", "الاستاذه", "استاذه", "المهندس", "مهندس", "م", "الشيخ", "شيخ", "عمي", "خالي", "عمتي", "خالتي", "السيد", "سيد", "ابو", "ام"));

    /** «الحاج سالم بوزيد» → «سالم بوزيد» (الألقاب اللي في أول الاسم). «ابو» و«ام» يبقوا لو ما بعدهمش اسم. */
    static String bareTitle(String norm) {
        List<String> w = new ArrayList<>(Arrays.asList(norm.trim().split(" ")));
        while (w.size() > 1 && TITLES.contains(w.get(0)) && !w.get(0).equals("ابو") && !w.get(0).equals("ام")) w.remove(0);
        return String.join(" ", w);
    }
}
