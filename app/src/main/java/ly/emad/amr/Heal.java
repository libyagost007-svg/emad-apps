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
    /** أفعال يكتبها المحرك غلط كثير (ط/ت، ل/ر، فعل ملصوق بـ«م» من «امم»). */
    static final java.util.Map<String, String> ALIAS = new java.util.HashMap<>();
    static {
        String[][] a = {{"تفي", "طفي"}, {"تف", "طفي"}, {"طف", "طفي"}, {"طفى", "طفي"}, {"تفى", "طفي"}, {"شعر", "شعل"}, {"شعيل", "شعل"}, {"شعي", "شعل"},
                {"شاعل", "شعل"}, {"قفر", "قفل"}, {"صكر", "سكر"}, {"سكره", "سكر"}, {"حلق", "حل"}, {"ابعف", "ابعت"}, {"امعت", "ابعت"}, {"معت", "ابعت"},
                {"ابعد", "ابعت"}, {"عيت", "عيط"}, {"اعت", "عيط"}, {"اعط", "عيط"}, {"اعطل", "عيطلي"}, {"والع", "ولع"}, {"ولاع", "ولع"}, {"بتل", "بطل"}, {"دطلي", "دقلي"}, {"دقى", "دق"}, {"اندقى", "دق"},
                {"اطوبلي", "اطلبلي"}, {"اطوب", "اطلب"}, {"طبعني", "طلعلي"}, {"طبعا", "طلع"}};
        for (String[] x : a) ALIAS.put(x[0], x[1]);
    }

    static String verbLike(String w) {
        if (VERBS.contains(w)) return w;
        if (ALIAS.containsKey(w)) return ALIAS.get(w);
        // «مشعل»، «مقول»، «مقفلك» (الميم من «امم»، والكاف زايدة)
        if (w.startsWith("م") && w.length() >= 4) {
            String r = w.substring(1).replaceAll("ك$", "");
            if (VERBS.contains(r)) return r;
            if (ALIAS.containsKey(r)) return ALIAS.get(r);
        }
        List<String> tries = new ArrayList<>();
        tries.add(w);
        if (w.startsWith("ال") && w.length() >= 4) { tries.add("ا" + w.substring(2)); tries.add(w.substring(2)); } // «التصل» ← «اتصل»
        String t = w.replaceAll("[اىهي]+$", "");                                                                 // «دقى»، «كلما» ← «دق»، «كلم»
        if (!t.equals(w) && t.length() >= 2) tries.add(t);
        if (w.endsWith("وا") && w.length() >= 5) tries.add(w.substring(0, w.length() - 2));                       // «افتحوا» ← «افتح»
        if (w.startsWith("و") && w.length() >= 4) tries.add("ا" + w.substring(1));                                // «وبعت» ← «ابعت» (بعد الواو)
        if (w.startsWith("ا") && w.length() >= 3) tries.add(w.substring(1));                                      // «ارن» ← «رن»
        for (String x : tries) if (VERBS.contains(x)) return x;
        // تحويلتين مع بعض: «التصله» ← «اتصله» ← «اتصل»
        for (String x : new ArrayList<>(tries)) {
            String y = x.replaceAll("[اىهي]+$", "");
            if (y.length() >= 2 && VERBS.contains(y)) return y;
            if (ALIAS.containsKey(y)) return ALIAS.get(y);
        }
        // نفس الحروف الساكنة («ابعط»، «ابعات») مع نفس الطول تقريباً
        String sk = Match.skeleton(w);
        if (sk.replace(" ", "").length() >= 2) {
            for (String v : VERBS) {
                if (Math.abs(v.length() - w.length()) <= 1 && Match.skeleton(v).equals(sk) && v.length() >= 3) return v;
            }
        }
        return null;
    }

    /** كلمات التردد والمجاملة في أول الكلام، زي ما يكتبها المحرك (ساعات غلط). */
    static final String LEAD = "(ا+م+ي?|ام+ي?|اما|امام|امنا|قمم|او|ههو|ارى|اهو|اه+|اهن|اهي|اوه+|ايه+ه?|اعي|يعني|طيب|تيب|طيبه|خلي|شوف|شوفي|اسم[عحن]?ي?|اسمعت?|اسن[اع]|اسمعني|اصنع|"
            + "ياخوط|يخويت|ياخويت|خويت|"
            + "باه[اقبيو]?|بها|باها|باهي|ب?اهي|يخوي[ت]?|ياخوي|يأخوي|ياخويا|خوي|حبيبي|اوكي|اوك|يلا|يالله|هيا|بالله|من فضلك|تكرم|الله يخليك)";

    static final String[] GLUE = {"اممم", "امم", "ام", "اهه", "اه", "اهو", "طيب", "باهي", "شوف", "اسمع"};

    static void stripLead(List<String> w) {
        for (int guard = 0; guard < 6 && !w.isEmpty(); guard++) {
            String a = Cmd.norm(w.get(0));
            String b = w.size() > 1 ? Cmd.norm(w.get(1)) : "";
            // كلمتين: «يا خوي»، «لو سمحت»، «من فضلك»
            if (w.size() > 1 && ((a.equals("يا") && (b.matches("(خوي|اخوي|خويا|اخي|حبيبي|راجل)") || b.startsWith("خو"))) || (a.equals("لو") && b.matches("(سمحت|سمحتي)"))
                    || (a.equals("من") && b.equals("فضلك")) || (a.equals("الله") && b.matches("(يخليك|يرضي|يرضى)")))) {
                w.remove(0); w.remove(0);
                if (!w.isEmpty() && Cmd.norm(w.get(0)).matches("(عليك|عليه)")) w.remove(0);
                continue;
            }
            if (VERBS.contains(a)) break;
            if (a.matches(LEAD) && w.size() > 1) { w.remove(0); continue; }
            // ملصوقة بالفعل: «امشغل» ← «شغل»، «اهتصلي» ← «اتصلي»، «اسمعت صلي» ← «اتصلي»
            boolean done = false;
            for (String g : GLUE) {
                if (!a.startsWith(g) || a.length() <= g.length() + 1) continue;
                String r = a.substring(g.length());
                String v = verbLike(r);
                if (v == null) v = verbLike("ا" + r);
                if (v == null && !b.isEmpty()) {
                    String v2 = verbLike(r + b);
                    if (v2 == null) v2 = verbLike("ا" + r + b);
                    if (v2 != null) { w.set(0, v2); w.remove(1); done = true; break; }
                }
                if (v != null) { w.set(0, v); done = true; break; }
            }
            if (done) break;
            break;
        }
        // «طيب ودقلي على …»: أول فعل بدون الواو
        if (!w.isEmpty()) {
            String a = Cmd.norm(w.get(0));
            if (a.startsWith("و") && a.length() >= 4 && !VERBS.contains(a)) {
                String v = verbLike(a.substring(1));
                if (v != null || VERBS.contains(a.substring(1))) w.set(0, v != null ? v : a.substring(1));
            }
        }
    }

    static String fix(String spoken, Cmd.Names names) {
        if (spoken == null) return null;
        spoken = Cmd.phrases(spoken);
        List<String> w = new ArrayList<>(Cmd.words(spoken.replaceAll("[،,.؟?!؛\"«»…]", " ")));
        if (w.isEmpty()) return spoken;
        // «اممم»، «يعني»، «طيب»، «يا خوي»، «اسمع»… في البداية (تردد ومجاملات)، حتى لو المحرك كتبها غلط أو لصقها بالفعل
        stripLead(w);
        if (w.isEmpty()) return spoken;
        // «اعتلعبودي» ← «عيط لعبودي»: الفعل والاسم ملصوقين في أول كلمة
        if (names != null && !w.isEmpty()) {
            String f = Cmd.norm(w.get(0));
            if (f.length() >= 6 && !VERBS.contains(f) && !isName(f, names)) {
                for (int k = 2; k < f.length() - 2; k++) {
                    if (f.charAt(k) != 'ل' && f.charAt(k) != 'ب') continue;
                    String pre = f.substring(0, k), cand = f.substring(k + 1);
                    String v = verbLike(pre);
                    if (v == null) v = verbLike(f.substring(0, k + 1)); // «اتصل» نفسها تخلص بلام
                    if (v == null || cand.length() < 3) continue;
                    List<String> nw = new ArrayList<>();
                    nw.add(cand);
                    for (int j = 1; j < Math.min(w.size(), 3); j++) nw.add(Cmd.norm(w.get(j)));
                    if (names.match(nw, 0) > 0) { w.set(0, v); w.add(1, f.charAt(k) + cand); break; }
                }
            }
        }
        int body = Integer.MAX_VALUE; // من وين يبدا نص الرسالة (ما نصلحوش كلام الرسالة)
        for (int i = 0; i < w.size(); i++) {
            String n = Cmd.norm(w.get(i));
            boolean head = i == 0 || (n.startsWith("و") && n.length() >= 4 && i > 0) || (i > 0 && Cmd.norm(w.get(i - 1)).equals("و"));
            // «والتلخالد الشريف» ← «وابعت لخالد الشريف» (الفعل والاسم ملصوقين)
            if (i > 0 && names != null && n.startsWith("و") && n.length() >= 7) {
                String[] gl = gluedSend(n, w, i, names);
                if (gl != null) { w.set(i, gl[0]); w.add(i + 1, gl[1]); n = Cmd.norm(w.get(i)); head = true; }
            }
            if (i >= body && !(head && (VERBS.contains(n.startsWith("و") ? n.substring(1) : n) || verbThenName(w, i, names)))) continue;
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
        // اسم انقسم: «لما ما» ← «لماما»، «عبد العظيم» يبقى (الاتنين صحيحين)
        if (names != null) for (int i = 1; i + 1 < w.size() && i <= 4; i++) {
            String a = Cmd.norm(w.get(i)), b = Cmd.norm(w.get(i + 1));
            String j = a + b, js = j.startsWith("لل") ? "ال" + j.substring(2) : (j.startsWith("ل") || j.startsWith("ب")) ? j.substring(1) : j;
            // بس لما الثانية قطعة قصيرة («ما») والأولى حرف جر + بداية اسم
            if (b.length() > 2 || a.length() < 3 || !(a.startsWith("ل") || a.startsWith("ب")) || isName(a, names) || b.equals("لا")) continue;
            List<String> one = new ArrayList<>();
            one.add(js);
            if (js.length() >= 4 && names.match(one, 0) > 0) { w.set(i, w.get(i) + w.get(i + 1)); w.remove(i + 1); break; }
        }
        String out = String.join(" ", w);
        // «قول له» / «قل لها» ← «قوله» / «قولها»
        out = out.replaceAll("(^|\\s)(قول|قل) (له|لو)(\\s|$)", "$1قوله$4").replaceAll("(^|\\s)(قول|قل) (لها)(\\s|$)", "$1قولها$4");
        return out;
    }

    static final Set<String> SEND_GARBLE = new HashSet<>(Arrays.asList("الت", "الط", "اط", "الد", "ابت", "ابعت", "بعت", "ابع", "ات", "الب", "ابعث", "بعث", "امعت", "معت"));

    /** «والتلخالد» + «الشريف» → {«وابعت»، «لخالد»} لو بعد اللام اسم جهة اتصال. */
    private static String[] gluedSend(String n, List<String> w, int i, Cmd.Names names) {
        if (VERBS.contains(n.substring(1)) || verbLike(n.substring(1)) != null) return null; // «واطلبلي» فعل كامل
        for (int k = 3; k < n.length() - 2; k++) {
            if (n.charAt(k) != 'ل') continue;
            String verb = n.substring(1, k), cand = n.substring(k + 1);
            if (!SEND_GARBLE.contains(verb) || cand.length() < 3) continue;
            List<String> nw = new ArrayList<>();
            nw.add(cand);
            for (int j = i + 1; j < Math.min(w.size(), i + 3); j++) nw.add(Cmd.norm(w.get(j)));
            if (names.match(nw, 0) > 0) return new String[]{"وابعت", "ل" + w.get(i).substring(w.get(i).length() - cand.length())};
        }
        return null;
    }

    /** داخل نص رسالة: «… والتصل بعبد العظيم» = «واتصل» لو بعدها اسم جهة اتصال (مش كلمة من الرسالة زي «وصلت»). */
    private static boolean verbThenName(List<String> w, int i, Cmd.Names names) {
        String n = Cmd.norm(w.get(i));
        if (!n.startsWith("و") || n.length() < 4 || names == null || i + 1 >= w.size()) return false;
        String v = verbLike(n.substring(1));
        if (v == null) return false;
        List<String> nw = new ArrayList<>();
        for (String x : w) nw.add(Cmd.norm(x));
        int j = i + 1;
        while (j < nw.size() && (nw.get(j).equals("علي") || nw.get(j).equals("ع"))) j++;
        return j < nw.size() && Cmd.nameAtPrefixed(nw, j, names) > 0;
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
        // «لا ما تبعتش» يسمعها المحرك «لماذا تبعت» / «لما تبعت»
        if (f.matches("(لماذا|لماذ|لما|لاما|لمادا)") && w.size() >= 1) return Cmd.Answer.NO;
        // لا
        if (n.contains("خلاص") || n.contains("خلص") || n.matches("^(لا+|لأ|لاء|ل)( .*)?$") || (f.startsWith("ل") && f.length() <= 4 && !f.equals("لو"))
                || n.matches(".*(ما تبعت|ماتبعت|بلاش|الغي|كنسل|تبعش|تبعتش|ترسلش|ما ترسل).*"))
            return n.matches(".*(ابعت|ارسل).*") && !n.matches(".*(ما تبعت|ماتبعت|لا تبعت).*") ? Cmd.Answer.UNCLEAR : Cmd.Answer.NO;
        // إيه: «ارسل» بأي إملاء، «ايوه/ايه»، «باهي» ناقصة، «ابعتها/باته»
        String sk = Match.skeleton(f);
        // «أفسل»/«أسل» = «ارسل» (حرف واحد غلط، ونفس النهاية)
        boolean rsl = sk.length() == 3 && sk.endsWith("sl") && Match.lev(sk, "rsl") <= 1;
        // «أيها الرسل» = «ايوه ارسل»
        boolean anyRsl = false;
        for (String x : w) { String xs = Match.skeleton(NameIndex.noAl(x)); if (xs.equals("rsl") || xs.equals("rslh")) anyRsl = true; }
        if (anyRsl && !n.matches(".*(ما|لا) .*")) return Cmd.Answer.YES;
        if (sk.equals("rsl") || sk.equals("rsln") || rsl || f.matches("ايو.*|اي+ه*|ايوا|ايوه|اه|ايها|اوه") || (f.startsWith("ب") && f.length() <= 4 && !f.startsWith("بط"))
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
