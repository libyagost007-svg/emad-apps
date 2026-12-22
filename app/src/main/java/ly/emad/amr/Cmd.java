package ly.emad.amr;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * فهم الأوامر باللهجة الليبية (المنطقة الشرقية) بدون نت.
 * جافا خالصة بدون أندرويد، باش تنختبر على الكمبيوتر.
 */
final class Cmd {

    enum Type { SEND, REPLY, READ, MISSED_CALLS, CALL, CALL_BACK, ALARM, REMIND, TIME, DATE, BATTERY,
        OPEN, TOGGLE, VOLUME, SCREENSHOT, LOCK, HOME, BACK, SETTINGS, UNKNOWN }

    enum Channel { ANY, WHATSAPP, SMS, TELEGRAM, MESSENGER, PHONE, WHATSAPP_CALL }

    enum Toggle { WIFI, BLUETOOTH, TORCH, DATA, SILENT, VIBRATE, SOUND, DND, AIRPLANE, ROTATE, HOTSPOT }

    /** جواب سؤال «نرسل ولا لا؟». */
    enum Answer { YES, NO, EDIT, APPEND, UNCLEAR }

    /** «الأخير»: آخر شخص تكلمنا عليه أو آخر رسالة جت. */
    static final String LAST = "\u0000last";

    Type type = Type.UNKNOWN;
    Channel channel = Channel.ANY;
    String who;          // اسم كما انقال، أو LAST، أو رقم
    /** في المكالمة: كل الكلام بعد الفعل («عبد العظيم») لو أطول من الاسم اللي تطابق («عبد»). */
    String whoFull;
    String text;         // نص الرسالة أو التذكير
    boolean location;    // ابعتله موقعي
    String sim;          // «2» للخط التاني، أو اسم خط (ليبيانا، المدار، تجوال)، أو null = الافتراضي
    Toggle toggle;
    boolean on;
    int volumeDir;       // +1 / -1
    String app;
    long at;             // وقت التنفيذ (ميلي ثانية) للمنبه والتذكير والإرسال المجدول، 0 = الآن
    boolean atIsDelay;   // «بعد …» بدل ساعة محددة
    String raw;

    /** يقرر كم كلمة من هنا تمثل اسم جهة اتصال (0 = ما فيش). */
    interface Names { int match(List<String> norm, int from); }

    static final Names NO_NAMES = (n, f) -> 0;

    // ---------------------------------------------------------------- normalization

    static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u064B' && c <= '\u065F' || c == '\u0670' || c == '\u0640') continue; // تشكيل وتطويل
            switch (c) {
                case 'أ': case 'إ': case 'آ': case 'ٱ': c = 'ا'; break;
                case 'ى': c = 'ي'; break;
                case 'ة': c = 'ه'; break;
                case 'ؤ': c = 'و'; break;
                case 'ئ': c = 'ي'; break;
                case ':':
                    if (!(i > 0 && i + 1 < s.length() && Character.isDigit(s.charAt(i - 1)) && Character.isDigit(s.charAt(i + 1)))) c = ' ';
                    break;
                case '،': case ',': case '.': case '؟': case '?': case '!': case '؛': case '"': case '«': case '»':
                    c = ' '; break;
                default:
                    if (c >= '٠' && c <= '٩') c = (char) ('0' + (c - '٠'));
                    else if (c >= '۰' && c <= '۹') c = (char) ('0' + (c - '۰'));
            }
            b.append(Character.toLowerCase(c));
        }
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        for (String w : s.trim().split("\\s+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    private static Set<String> set(String... a) { return new HashSet<>(Arrays.asList(a)); }

    // ---------------------------------------------------------------- vocab (بعد التطبيع)

    static final Set<String> SEND_V = set("ابعت", "ابعث", "بعت", "بعث", "ارسل", "راسل", "اكتب", "سند", "سيند", "خبر", "بلغ",
            "ابعتي", "ابعثي", "بعتله", "ابعتله", "ابعتلها", "ابعتلهم", "ابعثله", "ابعثلها", "ارسله", "ارسلها", "ارسلله", "ارسللها",
            "اكتبله", "اكتبلها", "راسله", "راسلها", "خبره", "خبرها", "بلغه", "بلغها", "سندله", "حوّل");
    static final Set<String> SAY_V = set("قول", "قوله", "قولها", "قولهم", "قله", "قلها", "قولي", "قللو", "قولو");
    static final Set<String> REPLY_V = set("رد", "رده", "ردي", "جاوب", "جاوبه", "جاوبها", "ردله", "ردلها", "رودله");
    static final Set<String> CALL_V = set("دق", "رن", "اتصل", "كلم", "اتصلي", "دقي", "رني", "دقله", "دقلها", "رنله", "رنلها",
            "كلمه", "كلمها", "اطلب", "اطلبه", "اطلبها",
            // «عيّط لـ…» بالليبي = اتصل، و«دقلي/كلملي/رنلي على…» = اتصلي أنا بـ…
            "عيط", "عيطله", "عيطلها", "عيطلي", "دقلي", "رنلي", "كلملي", "اتصللي", "اطلبلي", "اتصلي");
    static final Set<String> OFF_V = set("طفي", "اطفي", "طفيه", "سكر", "سكره", "قفل", "قفله", "بطل", "بطله", "وقف", "وقفه",
            "الغي", "شيل", "اقفل", "طفّي");
    static final Set<String> ON_V = set("شغل", "شغله", "ولع", "ولعه", "حل", "فعل", "فعله", "افتح", "شعل", "دير", "حط", "رجع");
    static final Set<String> OPEN_V = set("افتح", "حل", "طلع", "طلعلي", "خش", "ادخل", "شغل", "افتحلي", "حللي", "ورني", "وريني");
    static final Set<String> TO_PRON = set("عليه", "عليها", "عليهم", "له", "لها", "لهم", "ليه", "ليها", "معاه", "معاها", "بيه", "بيها");
    static final Set<String> FILLER = set("يا", "لو", "سمحت", "بالله", "توا", "هلبا", "الحين", "عاد", "خويا", "ياخي",
            "تكفي", "معليش", "باهي", "هيا", "يلا", "يالله", "من", "فضلك", "بليز", "الله", "يخليك", "يرحم", "والديك",
            // تردد في أول الكلام
            "امم", "اممم", "ام", "اه", "اهه", "يعني", "طيب", "اوكي", "شوف", "اسمع", "خوي", "يا خوي", "حبيبي");

    // ---------------------------------------------------------------- entry

    static List<Cmd> parse(String spoken, Names names, long nowMs) {
        List<Cmd> out = new ArrayList<>();
        if (spoken == null) return out;
        // «دير اتصال بخالد» = «اتصل بخالد»
        spoken = phrases(spoken);
        // أوامر مركّبة: «… وبعدين …»
        String[] parts = spoken.split("\\s+(?:و\\s*بعدين|وبعدها|و\\s*بعدها|وبعد\\s+كذا|وبعد\\s+هكي|ثم|و\\s*من\\s+بعد|وكمان|و\\s*زيد|وكذلك|وبرضو)\\s+");
        for (String p : parts) {
            if (p.trim().isEmpty()) continue;
            for (String q : splitOnAndVerb(p.trim(), names, nowMs)) out.addAll(parseSimpleAll(restart(q, names, nowMs), names, nowMs));
        }
        // «افتح واتساب وابعت لـ…»: الفتح جزء من الإرسال
        for (int i = 0; i + 1 < out.size(); i++) {
            Cmd a = out.get(i), b = out.get(i + 1);
            if (a.type != Type.OPEN || a.app == null) continue;
            Channel ch = channelIn(norm(a.app));
            if (ch == Channel.ANY) continue;
            if (b.type == Type.SEND || b.type == Type.REPLY) { if (b.channel == Channel.ANY) b.channel = ch; out.remove(i); i--; }
            else if (b.type == Type.CALL && ch == Channel.WHATSAPP) { b.channel = Channel.WHATSAPP_CALL; out.remove(i); i--; }
        }
        return out;
    }

    /** عبارات بمعنى فعل واحد: «دير اتصال بخالد» = «اتصل بخالد». */
    static String phrases(String s) {
        if (s == null) return null;
        return s.replaceAll("(^|\\s)(و?)(دير|ديرلي|اعمل|اعمللي|سوي|سويلي|اعملي)\\s+(اتصال|مكالمة|مكالمه)\\s+", "$1$2اتصل ");
    }

    /** نشيلوا المجاملات من آخر الكلام: «… لو سمحت»، «… الله يرضى عليك»، «… توا». */
    static String tail(String s) {
        String t = s.trim(), prev;
        do {
            prev = t;
            t = t.replaceAll("\\s+(الله يرضى عليك|الله يرضي عليك|الله يخليك|لو سمحت|من فضلك|يا خوي|يا خويا|توا|الحين|بسرعة|بسرعه|يعطيك العافية|يعطيك العافيه)$", "").trim();
        } while (!t.equals(prev) && !t.isEmpty());
        return t.isEmpty() ? s : t;
    }

    static final java.util.regex.Pattern RESTART = java.util.regex.Pattern.compile("^(.+?)\\s+(?:لا\\s+لا\\s+لا|لا\\s+لا\\s+قصدي|لا\\s+لا|لا\\s+قصدي|لا\\s+نقصد|لا\\s+استني)\\s+(.+)$");

    /**
     * تصليح وسط الكلام: «اتصل بأحمد لا لا قصدي بسارة» = «اتصل بسارة»، «ابعت لخالد … لا لا اتصل بيه» = الأمر الجديد.
     * «قوله لا لا ما نجيش» تبقى رسالة (اللي بعد «لا لا» مش اسم ولا أمر).
     */
    static String restart(String p, Names names, long nowMs) {
        java.util.regex.Matcher m = RESTART.matcher(p);
        if (!m.find()) return p;
        String left = m.group(1).trim(), right = tail(m.group(2).trim());
        Cmd rc = parseOne(right, names, nowMs);
        if (rc.type != Type.UNKNOWN && rc.type != Type.TIME && rc.type != Type.DATE) {
            if (LAST.equals(rc.who)) {
                // «ابعتله» بعد التصليح: هو نفسه اللي قبل
                Cmd lc = parseOne(left, names, nowMs);
                if (lc.who != null && !LAST.equals(lc.who) && (rc.type == Type.SEND || rc.type == Type.CALL)) {
                    List<String> rw = words(right);
                    String v = norm(rw.get(0));
                    String base = rc.type == Type.CALL ? "اتصل ب" : "ابعت ل";
                    if (!(v.endsWith("له") || v.endsWith("لها") || v.endsWith("ه") || v.endsWith("ها"))) return right;
                    rw.set(0, base + lc.who.replace(" ", " "));
                    String r2 = String.join(" ", rw);
                    if (rc.type == Type.SEND && !norm(r2).contains(" قوله") && !norm(r2).contains(" قولها")) return r2;
                    return r2;
                }
            }
            return right;
        }
        // اللي بعد «لا لا» اسم: نفس الأمر لشخص ثاني
        List<String> rw = words(right);
        List<String> rn = new ArrayList<>();
        for (String w : rw) rn.add(norm(w));
        int i = 0;
        while (i < rn.size() && (rn.get(i).equals("علي") || rn.get(i).equals("ع") || rn.get(i).equals("ل") || rn.get(i).equals("ب"))) i++;
        int k = nameAtPrefixed(rn, i, names);
        if (k <= 0 || i + k < rn.size() || rn.get(i).length() < 3) return p; // مش اسم بس: كلام رسالة
        String nm = takeName(rw, rn, i, k);
        Cmd lc = parseOne(left, names, nowMs);
        if (lc.who == null || LAST.equals(lc.who) || !(lc.type == Type.CALL || lc.type == Type.SEND)) return p;
        String oldWho = lc.whoFull != null && left.contains(lc.whoFull) ? lc.whoFull : lc.who;
        int at = left.lastIndexOf(oldWho);
        if (at < 0) return p;
        return left.substring(0, at) + nm + left.substring(at + oldWho.length());
    }

    /** أفعال الأوامر اللي ممكن تجي بعد «و»: «افتح واتساب وابعت…»، «طفي الواي فاي وشغل البلوتوث». */
    private static boolean commandVerb(String w) {
        return SEND_V.contains(w) || SAY_V.contains(w) || CALL_V.contains(w) || REPLY_V.contains(w) || OPEN_V.contains(w)
                || ON_V.contains(w) || OFF_V.contains(w) || w.startsWith("ابعت") || w.startsWith("ابعث") || w.startsWith("ارسل")
                || w.matches("(ذكرني|فكرني|صحيني|نوضني|فيقني|قومني|اتصل|دق|رن|كلم|قرالي|اقرالي|عيط|حطلي|ديرلي|اضبط|ظبط|منبه)");
    }

    /** يقسم «… و<فعل> …» لأمرين، بس لو اللي قبل «و» أمر كامل مش رسالة (الرسالة ممكن فيها «و»). */
    private static List<String> splitOnAndVerb(String p, Names names, long nowMs) {
        List<String> out = new ArrayList<>();
        List<String> ow = words(p);
        int start = 0;
        for (int j = 1; j < ow.size(); j++) {
            String nj = norm(ow.get(j));
            boolean withWa = nj.startsWith("و") && nj.length() >= 3 && commandVerb(nj.substring(1));
            // بدون «و»: «افتح واتساب اتصل بخالد» — المحرك ساعات يبلع الواو (وفعل داخل الرسالة ما يقسمش)
            boolean bare = !withWa && j - start >= 2 && commandVerb(nj) && !SAY_V.contains(nj);
            if (!withWa && !bare) continue;
            String left = join(ow, start, j);
            Cmd lc = parseOne(left, names, nowMs);
            if (lc.type == Type.UNKNOWN) continue;
            if (lc.type == Type.SEND || lc.type == Type.REPLY || lc.type == Type.REMIND) {
                // الرسالة ممكن فيها «و»: نقطعوها بس لو اللي بعد «و» أمر كامل لجهة اتصال/تطبيق معروف
                // «ابعت لخالد قوله نجي بعد شوية واتصل بأحمد» = مهمتين؛ «قوله نجي ونتصل بيك» = رسالة وحدة
                if (!withWa || j - start < 3 || !strongNext(ow, j, names, nowMs)) continue;
            }
            if (bare && !(lc.type == Type.OPEN || lc.type == Type.TOGGLE)) continue;
            out.add(left);
            if (withWa) ow.set(j, ow.get(j).substring(ow.get(j).indexOf('و') + 1));
            start = j;
        }
        out.add(join(ow, start, ow.size()));
        return out;
    }

    /** اللي بعد «و» في نص رسالة: هل هو مهمة جديدة أكيدة (مش جزء من الكلام)؟ */
    private static boolean strongNext(List<String> ow, int j, Names names, long nowMs) {
        String verb = norm(ow.get(j)).substring(1);
        if (SAY_V.contains(verb)) {
            // «… وقول لخالد نستناك»: مهمة جديدة لو بعدها «ل»+اسم معروف؛ «… وقوله» تبقى من الرسالة
            if (!(verb.equals("قول") || verb.equals("قل") || verb.equals("خبر") || verb.equals("بلغ")) || j + 1 >= ow.size()) return false;
            List<String> nx = new ArrayList<>();
            for (String w : ow.subList(j + 1, ow.size())) nx.add(norm(w));
            int i0 = 0;
            while (i0 < nx.size() && (nx.get(i0).equals("ل") || nx.get(i0).equals("لـ"))) i0++;
            if (i0 >= nx.size() || !(nx.get(i0).startsWith("ل") || i0 > 0)) return false;
            return nameAtPrefixed(nx, i0, names) > 0;
        }
        List<String> rest = new ArrayList<>(ow.subList(j, ow.size()));
        rest.set(0, rest.get(0).substring(rest.get(0).indexOf('و') + 1));
        // نقطعوا قبل المهمة اللي بعدها (لو فيه) باش ما نحكموش على كلام طويل
        Cmd rc = parseOne(String.join(" ", rest), names, nowMs);
        switch (rc.type) {
            case CALL: case SEND: {
                if (rc.who == null) return false;
                if (LAST.equals(rc.who)) return false;
                List<String> w = words(norm(rc.who));
                if (w.isEmpty()) return false;
                if (names.match(w, 0) > 0) return true;
                // «بأحمد» / «لأحمد» ملصوقة
                String f = w.get(0);
                if (f.length() > 2 && (f.startsWith("ب") || f.startsWith("ل"))) { w.set(0, f.substring(1)); return names.match(w, 0) > 0; }
                return false;
            }
            case OPEN: return rc.app != null && Heal.APPS.contains(norm(rc.app).split(" ")[0]);
            case TOGGLE: case ALARM: case VOLUME: case SCREENSHOT: case LOCK: return verb.length() >= 2;
            case REMIND: return verb.matches("(ذكرني|فكرني)");
            default: return false;
        }
    }

    /** يفهم «طفي الواي فاي والبلوتوث» كأمرين. */
    private static List<Cmd> parseSimpleAll(String p, Names names, long nowMs) {
        Cmd c = parseOne(p, names, nowMs);
        List<Cmd> out = new ArrayList<>();
        out.add(c);
        if (c.type == Type.TOGGLE) {
            String n = norm(p);
            for (Toggle t : Toggle.values()) {
                if (t == c.toggle) continue;
                if (findToggle(n, t) && !(t == Toggle.SOUND)) {
                    Cmd d = new Cmd();
                    d.raw = p; d.type = Type.TOGGLE; d.toggle = t; d.on = c.on;
                    if (t == Toggle.SILENT || t == Toggle.VIBRATE || t == Toggle.DND) d.on = !(startsWithAny(n, OFF_V) && !n.startsWith("حط")) || n.startsWith("حط");
                    out.add(d);
                }
            }
        }
        return out;
    }

    static Cmd parse1(String spoken) { return parseOne(spoken, NO_NAMES, System.currentTimeMillis()); }

    static Cmd parseOne(String spoken, Names names, long nowMs) {
        Cmd c = new Cmd();
        c.raw = spoken;
        List<String> orig = words(spoken.replaceAll("[،,.؟?!؛\"«»]|(?<![0-9٠-٩]):|:(?![0-9٠-٩])", " "));
        List<String> nw = new ArrayList<>();
        for (String w : orig) nw.add(norm(w));
        // حذف المجاملات من البداية
        while (!nw.isEmpty() && (FILLER.contains(nw.get(0)) || nw.get(0).isEmpty() || nw.get(0).matches("ا*م{2,}|ا+ه+|ا+"))) { nw.remove(0); orig.remove(0); }
        if (nw.isEmpty()) return c;
        String n = String.join(" ", nw);

        // --- وقت في البداية: «الساعة تمانية ابعت لخالد …» / «بكرة الصبح صحيني …»
        if (When.findStart(nw, 0) == 0) {
            int te = When.end(nw, 0);
            if (te > 0 && te < nw.size()) {
                Cmd inner = parseOne(join(orig, te, orig.size()), names, nowMs);
                if (inner.type != Type.UNKNOWN && inner.at == 0) {
                    Calendar t = When.parse(nw.subList(0, te), nowMs, inner.type == Type.ALARM);
                    if (t != null) { inner.at = t.getTimeInMillis(); inner.atIsDelay = When.lastWasDelay; }
                    inner.raw = spoken;
                    return inner;
                }
            }
        }

        // --- إعدادات «أمر» نفسه (مش إعدادات الجوال)
        if (n.matches(".*(اعدادات امر|ضبط امر|اعداداتك|اعدادات التطبيق هذا|الاعدادات حقتك|الاعدادات حقك|الاعدادات متاعك|اعداداتي في امر|افتح امر).*")) {
            c.type = Type.SETTINGS; return c;
        }

        // --- أسئلة بسيطة
        if (n.matches(".*(الساعه كم|كم الساعه|الوقت كم|قداش الساعه|شن الوقت|الساعه قداش).*")) { c.type = Type.TIME; return c; }
        if (n.matches(".*(التاريخ|اليوم شن|اليوم كم|شن اليوم|اي يوم|الهجري).*")) { c.type = Type.DATE; return c; }
        if (n.matches(".*(الشحن كم|كم الشحن|كم باقي في البطاريه|البطاريه كم|كم البطاريه|شحني كم|نسبه الشحن|قداش الشحن).*")) { c.type = Type.BATTERY; return c; }
        if (n.matches(".*(منو اتصل|منو دق|منو رن|شكون اتصل|مكالمات فايته|المكالمات الفايته|(^| )حد اتصل|(^| )حد دق).*") && !n.matches(".*(رجع|اخر واحد|اخر رقم).*")) { c.type = Type.MISSED_CALLS; return c; }
        if (n.matches(".*(سكرين|سكرين شوت|صور الشاشه|صورلي الشاشه|خذ لقطه|لقطه شاشه|اخذ سكرين).*")) { c.type = Type.SCREENSHOT; return c; }
        if (n.matches("^(اقفل|قفل|سكر|طفي) (الشاشه|الجوال|التلفون|الموبايل|الهاتف)$")) { c.type = Type.LOCK; return c; }
        if (n.matches("^(رجعني|روح|ارجع|رجع)( ل| لل| علي)? ?(الرئيسيه|الشاشه الرئيسيه|الهوم|البدايه)$")) { c.type = Type.HOME; return c; }
        if (n.matches("^(ارجع|رجع) ?(لورا|ورا)?$")) { c.type = Type.BACK; return c; }

        // --- رجّع الاتصال
        if (n.matches(".*(رجع الاتصال|رجعله|رجعلها|رجع عليه|رجع عليها|دق علي اخر واحد|دق علي اخر رقم|اتصل باخر واحد|رجع اخر مكالمه|رجع المكالمه).*")) {
            c.type = Type.CALL_BACK; c.sim = simOf(n); return c;
        }

        // --- القراءة
        if (n.matches(".*(شن جاني|شنو جاني|شن جالي|شن جا|فيه رسايل|فيه رساله|في رسايل|فيه حد بعت|حد بعتلي|منو بعتلي|منو بعثلي|منو راسلني|شن فاتني|طمني|شوفلي شن صاير|شن الجديد|شن صاير).*")
                || n.startsWith("قرالي") || n.startsWith("اقرالي") || n.startsWith("اقرا") || n.startsWith("قرا ")
                || n.matches("^شن (قال|رد|بعت|كتب) .*") || n.matches(".*(اخر رساله|اخر مسج|اخر حاجه جت).*")) {
            c.type = Type.READ;
            int i = indexAfterAny(nw, "قال", "رد", "بعت", "كتب", "رسايل", "رسائل", "مسجات", "من");
            if (i > 0 && i < nw.size()) {
                int k = nameAt(nw, i, names);
                if (k > 0) c.who = join(orig, i, i + k);
            }
            c.channel = channelIn(n);
            return c;
        }

        // --- المنبه
        if (n.matches("^(صحيني|صحّيني|نوضني|فيقني|قومني|حط منبه|ديرلي منبه|منبه|حطلي منبه|اضبط منبه|ظبط منبه).*")) {
            c.type = Type.ALARM;
            boolean wake = n.matches("^(صحيني|صحّيني|نوضني|فيقني|قومني).*");
            Calendar t = When.parse(nw, nowMs, wake);
            if (t != null) { c.at = t.getTimeInMillis(); c.atIsDelay = When.lastWasDelay; }
            return c;
        }

        // --- التذكير
        if (n.matches("^(ذكرني|فكرني|ذكّرني|نبهني|ذكرني ب|ذكرني انه|ديرلي تذكير|حطلي تذكير|تذكير).*")) {
            c.type = Type.REMIND;
            Calendar t = When.parse(nw, nowMs, false);
            if (t != null) { c.at = t.getTimeInMillis(); c.atIsDelay = When.lastWasDelay; }
            int from = 1;
            if (nw.size() > 1 && (nw.get(1).equals("ب") || nw.get(1).equals("بان") || nw.get(1).equals("انه") || nw.get(1).equals("اني") || nw.get(1).equals("ان"))) from = 2;
            if (nw.get(0).startsWith("ديرلي") || nw.get(0).startsWith("حطلي")) from = 2;
            c.text = stripTime(orig, nw, from);
            if (c.text != null && c.text.startsWith("ب") && c.text.length() > 3 && !c.text.startsWith("بعد")) {
                // «ذكرني بالدوا» → «الدوا»
                String t2 = c.text.substring(1);
                if (t2.startsWith("ال")) c.text = t2;
            }
            return c;
        }

        // --- الصوت
        if (n.matches(".*(علي|ارفع|زيد|كبر) (الصوت|صوت).*")) { c.type = Type.VOLUME; c.volumeDir = 1; return c; }
        if (n.matches(".*(وطي|نزل|نقص|صغر|طيح) (الصوت|صوت).*")) { c.type = Type.VOLUME; c.volumeDir = -1; return c; }

        // --- عدم الإزعاج بأسلوب غير مباشر
        if (n.matches(".*(ما نبيش حد يزعجني|ما تخليش حد يزعجني|ما نبي حد يزعجني|عدم الازعاج|لا تزعجني).*")) {
            c.type = Type.TOGGLE; c.toggle = Toggle.DND;
            c.on = !n.matches("^(طفي|سكر|بطل|الغي|وقف|شيل).*");
            return c;
        }
        if (n.matches("^(حط|دير|خلي|خليه|رجعه|حطه)( الجوال| التلفون)? ?(علي )?(الصامت|صامت)$") || n.matches("^(صامت|سكت الجوال|سكته)$")) {
            c.type = Type.TOGGLE; c.toggle = Toggle.SILENT; c.on = true; return c;
        }
        if (n.matches("^(حط|دير|خلي|خليه|حطه)( الجوال| التلفون)? ?(علي )?(الهزاز|هزاز|فيبريشن)$") || n.equals("هزاز")) {
            c.type = Type.TOGGLE; c.toggle = Toggle.VIBRATE; c.on = true; return c;
        }
        if (n.matches("^(رجع|شغل|حل|افتح|طلع) (الصوت|صوت الجوال|الرنه|الرنين)$") || n.matches(".*(طفي|الغي|بطل|شيل) (الصامت|الهزاز).*")) {
            c.type = Type.TOGGLE; c.toggle = Toggle.SOUND; c.on = true; return c;
        }

        // --- التشغيل والإطفاء
        Toggle tg = toggleIn(n);
        if (tg != null && (startsWithAny(n, OFF_V) || startsWithAny(n, ON_V))) {
            c.type = Type.TOGGLE; c.toggle = tg;
            c.on = !startsWithAny(n, OFF_V);
            return c;
        }

        String w0 = nw.get(0);

        // --- الاتصال
        if (CALL_V.contains(w0) || (w0.equals("سوي") && nw.size() > 1 && nw.get(1).startsWith("مكالمه"))) {
            c.type = Type.CALL;
            c.channel = n.matches(".*(واتس|واتساب|الواتس|الواتساب|ع الواتس).*") ? Channel.WHATSAPP_CALL : Channel.PHONE;
            c.sim = simOf(n);
            int i = 1;
            if (w0.endsWith("له") || w0.endsWith("لها") || w0.equals("كلمه") || w0.equals("كلمها") || w0.equals("اطلبه") || w0.equals("اطلبها")) {
                c.who = LAST;
            }
            while (i < nw.size() && (nw.get(i).equals("علي") || nw.get(i).equals("ع") || nw.get(i).equals("ب") || nw.get(i).equals("ل") || nw.get(i).equals("مع") || nw.get(i).equals("لـ"))) i++;
            if (c.who == null) {
                if (i < nw.size() && TO_PRON.contains(nw.get(i))) c.who = LAST;
                else {
                    String num = numberIn(nw, i);
                    if (num != null) c.who = num;
                    else {
                        // في المكالمة كل اللي بعد الفعل هو الاسم (ما فيش رسالة)، فما نقصّوش «عبد العظيم» لـ«عبد»
                        int end = i;
                        while (end < nw.size() && end - i < 4 && !nw.get(end).matches("(واتس|واتساب|وتساب|الواتس|الواتساب|بالواتس|ع|علي|بالخط|بخط|الخط|التاني|الثاني|بالتاني|ليبيانا|بليبيانا|المدار|بالمدار|تجوال|بالتجوال|مكالمه|فيديو|صوتيه|توا|الحين|لو|سمحت|من)")) end++;
                        int k = nameAtPrefixed(nw, i, names);
                        String prefix = lastPrefix;
                        if (k > 0) c.who = takeName(orig, nw, i, k);
                        if (end > i && end - i > Math.max(k, 0)) {
                            lastPrefix = prefix;
                            String first = takeName(orig, nw, i, 1); // يشيل حرف الجر الملتصق لو انعرف
                            c.whoFull = (first + (end - i > 1 ? " " + join(orig, i + 1, end) : "")).trim();
                            if (c.who == null) c.who = c.whoFull;
                        }
                    }
                }
            }
            return c;
        }

        // --- الرد
        if (REPLY_V.contains(w0)) {
            c.type = Type.REPLY;
            c.channel = channelIn(n);
            int i = 1;
            c.who = LAST;
            if (w0.endsWith("له") || w0.endsWith("لها") || w0.endsWith("ه") && !w0.equals("رده")) c.who = LAST;
            if (i < nw.size() && TO_PRON.contains(nw.get(i))) { i++; }
            else if (i < nw.size() && (nw.get(i).equals("علي") || nw.get(i).equals("ع"))) {
                i++;
                if (i < nw.size() && TO_PRON.contains(nw.get(i))) i++;
                else {
                    int k = nameAtPrefixed(nw, i, names);
                    if (k > 0) { c.who = takeName(orig, nw, i, k); i += k; }
                }
            } else if (i < nw.size() && nw.get(i).startsWith("علي") && nw.get(i).length() > 4) {
                String nm = nw.get(i).substring(3);
                List<String> tmp = new ArrayList<>(nw); tmp.set(i, nm);
                int k = names.match(tmp, i);
                if (k > 0) { c.who = cleanName(orig.get(i).substring(3) + (k > 1 ? " " + join(orig, i + 1, i + k) : "")); i += k; }
            }
            i = skipChannel(nw, i, c);
            i = skipConnectors(nw, i);
            if (i < nw.size() && (nw.get(i).equals("ب") || nw.get(i).equals("بكلمه"))) i++;
            c.text = textFrom(orig, nw, i);
            if (c.text != null && c.text.startsWith("ب") && !c.text.startsWith("باهي") && !c.text.startsWith("بعد") && !c.text.startsWith("بكره")) {
                // «رد عليه بباهي» → «باهي»
                String t = c.text.substring(1).trim();
                if (!t.isEmpty() && isKnownShortReply(norm(t))) c.text = t;
            }
            if (c.text != null && norm(c.text).matches("(باي حاجه|اي حاجه|رد كويس|رد حلو|بادب|بلطف)")) c.text = null; // يحتاج ذكاء اصطناعي
            return c;
        }

        // --- الإرسال والقول
        boolean say = SAY_V.contains(w0) || w0.startsWith("قول") && w0.length() <= 6;
        boolean send = SEND_V.contains(w0) || w0.startsWith("ابعت") || w0.startsWith("ابعث") || w0.startsWith("ارسل") || w0.startsWith("راسل");
        if (say || send) {
            c.type = Type.SEND;
            c.channel = channelIn(n);
            c.sim = simOf(n);
            int i = 1;
            if (w0.equals("قوله") || w0.equals("قولها") || w0.equals("قولهم") || w0.equals("قله") || w0.equals("قلها")
                    || w0.endsWith("له") || w0.endsWith("لها") || w0.endsWith("لهم") || w0.equals("خبره") || w0.equals("خبرها")
                    || w0.equals("بلغه") || w0.equals("بلغها") || w0.equals("راسله") || w0.equals("راسلها")) {
                c.who = LAST;
                // «ابعتله لمحمد بكار …»: الاسم مذكور بعد الفعل → هو المقصود مش «الأخير»
                if (!SAY_V.contains(w0) && i < nw.size() && nw.get(i).startsWith("ل") && nw.get(i).length() > 2) {
                    int k0 = nameAtPrefixed(nw, i, names);
                    if (k0 > 0) c.who = null;
                }
            }
            i = skipChannel(nw, i, c);
            if (c.who == null) {
                if (i < nw.size() && TO_PRON.contains(nw.get(i))) { c.who = LAST; i++; }
                else {
                    while (i < nw.size() && (nw.get(i).equals("ل") || nw.get(i).equals("لـ") || nw.get(i).equals("الي") || nw.get(i).equals("علي") || nw.get(i).equals("ع"))) i++;
                    String num = numberIn(nw, i);
                    if (num != null) { c.who = num; i += numberWords(nw, i); }
                    else {
                        int k = nameAtPrefixed(nw, i, names);
                        if (k > 0) { c.who = takeName(orig, nw, i, k); i += k; }
                    }
                }
            }
            i = skipChannel(nw, i, c);
            i = skipChannel(nw, i, c);
            // المحتوى
            String rest = i < nw.size() ? String.join(" ", nw.subList(i, nw.size())) : "";
            if (rest.matches("^(موقعي|اللوكيشن|لوكيشن|الموقع|موقعي الحالي|وين انا|مكاني|وين انا توا)( .*)?$")) {
                c.location = true;
                return c;
            }
            i = skipConnectors(nw, i);
            c.text = textFrom(orig, nw, i);
            // الوقت داخل الرسالة جزء من الكلام («نتلاقوا الساعة تمانية»).
            // الإرسال المجدول يكون بالوقت في أول الأمر: «الساعة تمانية ابعت لخالد …».
            if (c.text != null) c.text = tidyMessage(c.text);
            return c;
        }

        // --- فتح التطبيقات
        if (OPEN_V.contains(w0) || n.startsWith("خش علي") || n.startsWith("ادخل علي") || n.startsWith("ادخل ل")) {
            int i = 1;
            while (i < nw.size() && (nw.get(i).equals("علي") || nw.get(i).equals("ع") || nw.get(i).equals("لي") || nw.get(i).equals("ل") || nw.get(i).equals("تطبيق") || nw.get(i).equals("برنامج"))) i++;
            if (i < nw.size()) {
                c.type = Type.OPEN;
                c.app = join(orig, i, orig.size());
            }
            return c;
        }
        return c;
    }

    // ---------------------------------------------------------------- confirm answers

    static Answer answer(String spoken) {
        String n = norm(spoken);
        if (n.isEmpty()) return Answer.UNCLEAR;
        if (n.matches("^(بدل|بدّل|غير|عدل|خليها|خليه|اكتب بدالها|لا خليها|لا بدل)( .*)?") && words(n).size() > 1) return Answer.EDIT;
        if (n.matches("^(زيد|زيد عليها|زيدلها|ضيف|ضيفلها)( .*)?") && words(n).size() > 1) return Answer.APPEND;
        if (n.matches("^(لا|لاء|خلاص|بلاش|الغي|الغيه|الغيها|استني|لا لا|مش هكي|لا تبعت|ما تبعتش|ما تبعثش|ما ترسلش|امسحها|كنسل|وقف|لا خلاص|بطل)( .*)?$")) return Answer.NO;
        if (n.matches("^(ارسل|ارسلها|ارسله|ابعت|ابعتها|ابعث|ابعثها|باهي|تم|هيا|ايه|اي|اكيد|نعم|اوكي|اوك|ماشي|يلا|يالله|دير|سيبها|ايوه|ايوا|اه|سند|صح|تمام|خلاص ابعت|بعت|ابعتلي|اتصل|اتصل بيه|دق|دق عليه|كلمه|هو|هو هو|ايوه هو|نفذ|نفذهم|نفذها|نفذ كلهم|نفذهم كلهم|كلهم|دير كلهم)( .*)?$")) return Answer.YES;
        return Answer.UNCLEAR;
    }

    /** النص بعد «بدّل الكلام لـ …» أو «زيد عليها …». */
    static String answerText(String spoken) {
        List<String> o = words(spoken.replaceAll("[،,.؟?!؛:]", " "));
        List<String> n = new ArrayList<>();
        for (String w : o) n.add(norm(w));
        int i = 1;
        while (i < n.size() && set("الكلام", "الرساله", "النص", "عليها", "عليه", "لها", "ل", "الي", "بدالها", "لـ", "ب", "انها", "انه", "تكون", "كلمه").contains(n.get(i))) i++;
        if (i < n.size() && n.get(i).startsWith("ل") && n.get(i).length() > 2 && set("لكلام").contains(n.get(i))) i++;
        String t = i < o.size() ? String.join(" ", o.subList(i, o.size())) : "";
        return tidyMessage(t);
    }

    // ---------------------------------------------------------------- helpers

    static boolean isKnownShortReply(String n) {
        return n.matches("(باهي|تم|ماشي|اوكي|ان شاء الله|انشاء الله|انشالله|حاضر|ايه|لا|مافيش مشكله|ما فيش مشكله).*");
    }

    private static boolean startsWithAny(String n, Set<String> verbs) {
        String w = n.split(" ")[0];
        return verbs.contains(w);
    }

    private static int indexAfterAny(List<String> nw, String... keys) {
        for (int i = 0; i < nw.size(); i++) for (String k : keys) if (nw.get(i).equals(k)) return i + 1;
        return -1;
    }

    static String join(List<String> w, int a, int b) {
        a = Math.max(0, a); b = Math.min(w.size(), b);
        if (a >= b) return "";
        return String.join(" ", w.subList(a, b));
    }

    /** «لخالد» → «خالد». */
    static String cleanName(String s) {
        s = s.trim();
        if (s.startsWith("لـ")) s = s.substring(2);
        else if (s.length() > 2 && (s.startsWith("ل") && !s.startsWith("لي") && !s.startsWith("ليلى") && !s.startsWith("لطف") && !s.startsWith("لؤي") && !s.startsWith("لبنى") && !s.startsWith("لمي") && !s.startsWith("لينا") && !s.startsWith("لمى")))
            s = s.substring(1);
        if (s.startsWith("لل")) s = s.substring(1);
        return s.trim();
    }

    /** الاسم بدون حرف الجر مطابق، والكلمة بالحرف مطابقة بس بالتقريب («بعبد» ≈ «عبد»). */
    private static boolean exactName(Names names, List<String> stripped, int i, List<String> raw) {
        if (names == NO_NAMES) return false;
        int a = names.match(stripped, i), b = names.match(raw, i);
        return a > 0 && a >= b && raw.get(i).length() > stripped.get(i).length()
                && (raw.get(i).startsWith("ب") || raw.get(i).startsWith("ل")) && Match.skeleton(raw.get(i)).equals(Match.skeleton(stripped.get(i)));
    }

    /** آخر حرف جر انشال من أول الاسم («ل»، «لل»، «ب»…) في آخر نداء لـ nameAtPrefixed. */
    static String lastPrefix = "";

    /** الاسم كما انقال، بعد شيل حرف الجر الملتصق. */
    static String takeName(List<String> orig, List<String> nw, int i, int k) {
        String first = orig.get(i);
        String p = lastPrefix;
        if (!p.isEmpty() && norm(first).startsWith(p)) {
            String stripped = first;
            int removed = 0;
            while (removed < p.length() && !stripped.isEmpty()) {
                char ch = stripped.charAt(0);
                stripped = stripped.substring(1);
                if (!(ch >= '\u064B' && ch <= '\u065F' || ch == '\u0640')) removed++;
            }
            if (p.equals("لل")) stripped = "ال" + stripped;
            first = stripped;
        }
        String rest = k > 1 ? " " + join(orig, i + 1, i + k) : "";
        return (first + rest).trim();
    }

    /** الاسم عند الموضع i، مع حرف «ل» الملتصق أو «لـ». يعيد عدد الكلمات. */
    static int nameAtPrefixed(List<String> nw, int i, Names names) {
        lastPrefix = "";
        if (i >= nw.size()) return 0;
        String w = nw.get(i);
        String[] prefixes = {"لـ", "لل", "ل", "ب", "ع", "علي"};
        // «بعبد العظيم» / «لخالد»: حرف الجر الملتصق أول (لو بدونه فيه اسم مطابق)
        for (String p : prefixes) {
            if (w.startsWith(p) && w.length() > p.length() + 1) {
                List<String> tmp = new ArrayList<>(nw);
                String rest = w.substring(p.length());
                if (p.equals("لل")) rest = "ال" + rest;
                tmp.set(i, rest);
                int ka = names == NO_NAMES ? 0 : names.match(tmp, i), kb = names == NO_NAMES ? 0 : names.match(nw, i);
                // «لعبد العظيم»: بدون الحرف = اسم من كلمتين، وبالحرف «لعبد» تشبه كلمة وحدة بالتقريب (العبيدي) → الأطول يغلب
                // «ع» الملتصقة نادرة وأسماء كثيرة تبدا بـ«ع» (عبودي، علي، عمر): ما نشيلوهاش لو الكلمة نفسها اسم
                if (p.equals("ع") && kb > 0) continue;
                if (ka > 0 && (kb == 0 || ka > kb) || exactName(names, tmp, i, nw)) {
                    lastPrefix = p;
                    return names.match(tmp, i);
                }
            }
        }
        int k = names.match(nw, i);
        if (k > 0) return k;
        for (String p : prefixes) {
            if (w.startsWith(p) && w.length() > p.length() + 1) {
                List<String> tmp = new ArrayList<>(nw);
                String rest = w.substring(p.length());
                if (p.equals("لل")) rest = "ال" + rest;
                tmp.set(i, rest);
                k = names.match(tmp, i);
                if (k > 0) { lastPrefix = p; return k; }
            }
        }
        if (names == NO_NAMES && w.length() > 2) {
            if (w.startsWith("لل")) lastPrefix = "لل";
            else if (w.startsWith("ل") && !w.startsWith("لي")) lastPrefix = "ل";
        }
        // بدون قائمة أسماء: كلمة وحدة، وكلمتين لو التانية لقب عائلة/«التاني»/«اللي في الشغل»
        if (names != NO_NAMES && names.match(nw, i) == 0) {
            // ما لقيناش في جهات الاتصال: نخمّن كلمة وحدة
        }
        if (isStop(w)) return 0;
        int n = 1;
        if (i + 1 < nw.size() && set("التاني", "الثاني", "الكبير", "الصغير", "الاول").contains(nw.get(i + 1))) n = 2;
        else if (i + 1 < nw.size() && (w.equals("ابو") || w.equals("بو") || w.equals("ام") || w.equals("عبد") || w.equals("الحاج") || w.equals("الشيخ") || w.equals("خالي") || w.equals("عمي") || w.equals("استاذ") || w.equals("الاستاذ") || w.equals("دكتور") || w.equals("الدكتور") || w.equals("ابن") || w.equals("بنت"))) n = 2;
        return n;
    }

    private static int nameAt(List<String> nw, int i, Names names) { return nameAtPrefixed(nw, i, names); }

    private static boolean isStop(String w) {
        return set("علي", "ع", "ان", "اني", "انه", "انها", "في", "من", "مسج", "رساله", "واتس", "واتساب", "الواتس", "الواتساب",
                "بالواتس", "بالخط", "الخط", "موقعي", "عليه", "عليها", "له", "لها").contains(w);
    }

    static Channel channelIn(String n) {
        if (n.matches(".*(ع الواتس|علي الواتس|بالواتس|ع واتس|علي واتس|في الواتس|واتساب|الواتساب|الواتس|واتس|وتس).*")) return Channel.WHATSAPP;
        if (n.matches(".*(تيليجرام|تلغرام|تليجرام|التليجرام|تلجرام).*")) return Channel.TELEGRAM;
        if (n.matches(".*(ماسنجر|المسنجر|مسنجر|الماسنجر).*")) return Channel.MESSENGER;
        if (n.matches(".*(مسج عادي|رساله عاديه|رساله نصيه|مسج|مسجه|sms|اس ام اس|رساله قصيره|برساله عاديه).*")) return Channel.SMS;
        return Channel.ANY;
    }

    private static int skipChannel(List<String> nw, int i, Cmd c) {
        if (i >= nw.size()) return i;
        String w = nw.get(i);
        String two = i + 1 < nw.size() ? w + " " + nw.get(i + 1) : w;
        String three = i + 2 < nw.size() ? two + " " + nw.get(i + 2) : two;
        if (three.matches("(برساله|رساله|مسج) (عاديه|عادي|نصيه) ?.*") && three.split(" ").length >= 2) return i + 2;
        if (two.matches("(ع|علي|في|عل) (الواتس|واتس|الواتساب|واتساب|التليجرام|تيليجرام|الماسنجر|ماسنجر|وتس|الوتس)")) return i + 2;
        if (two.matches("(ع|علي|في) (الخط|خط) .*")) return i; // الخط يتعامل معاه simOf
        if (w.matches("(بالواتس|بالواتساب|واتس|واتساب|وتساب|الواتس|الواتساب|بالتليجرام|تيليجرام|ماسنجر|بالماسنجر|مسج|بمسج|sms|برساله)")) return i + 1;
        if (w.matches("(رساله|رسالة|مسجه|مسيج|ميسج|رسايل)")) return i + 1; // «ابعت رسالة لوليد» = إرسال عادي
        if (w.matches("(بالخط|بخط)") && i + 1 < nw.size()) return i + 2;
        if (two.matches("(من) (الخط|خط) .*") && i + 2 < nw.size()) return i + 3;
        return i;
    }

    private static int skipConnectors(List<String> nw, int i) {
        while (i < nw.size() && set("ان", "بان", "انه", "انها", "انهم", "يقوله", "وقوله", "يقولها", "وقولها", "وقول", "قوله", "قولها", "كلمه", "الكلام", "هذا", "قال", "يقول", "ب", "بكلام").contains(nw.get(i))) i++;
        return i;
    }

    private static String textFrom(List<String> orig, List<String> nw, int i) {
        if (i >= orig.size()) return null;
        String t = join(orig, i, orig.size()).trim();
        // «إني نتأخر» → «نتأخر» (الرسالة بلسانك)
        String n0 = nw.get(i);
        if ((n0.equals("اني") || n0.equals("انني")) && i + 1 < orig.size()) t = join(orig, i + 1, orig.size());
        // ما فيه كلام بعد الاسم
        if (t.isEmpty()) return null;
        return t;
    }

    static String tidyMessage(String t) {
        if (t == null) return null;
        t = t.trim();
        if (t.isEmpty()) return null;
        String n = norm(t);
        // عبارات شائعة تتكمّل لصيغة كاملة
        if (n.equals("صباح الخير")) return "صباح الخير";
        if (n.equals("مبروك")) return "مبروك، ربي يتمم عليك بالخير";
        if (n.equals("عيد مبارك") || n.equals("عيدك مبارك")) return "عيدك مبارك، وكل عام وانت بخير";
        if (n.equals("الله يرحمه") || n.equals("الله يرحمها")) return t + "، البقاء لله";
        return t;
    }

    static boolean findToggle(String n, Toggle t) {
        switch (t) {
            case WIFI: return n.matches(".*(واي فاي|الواي فاي|الوايفاي|وايفاي|wifi|الوي فاي|الويفي|ويفي).*") || n.matches("(.* )?(ال)?(وا?ي ?[فث]ا?[يةهتاء]*|وايفات|الوايفات|وي ?[فث]ي)( .*)?");
            case BLUETOOTH: return n.matches(".*(بلوتوث|البلوتوث|البلوتوت|بلوتوت|bluetooth).*");
            case TORCH: return n.matches(".*(الكشاف|كشاف|الفلاش|فلاش|الضو|الضي|البيله|الاناره|الفلاج|الكشافه).*");
            case DATA: return n.matches(".*(النت|الداتا|البيانات|بيانات الجوال|الانترنت|نت الخط).*") && !n.matches(".*(واي فاي|وايفاي).*");
            case DND: return n.matches(".*(عدم الازعاج).*");
            case AIRPLANE: return n.matches(".*(وضع الطيران|الطيران|الطياره|وضع الطياره).*");
            case ROTATE: return n.matches(".*(التدوير|تدوير الشاشه|الدوران).*");
            case HOTSPOT: return n.matches(".*(الهوت سبوت|هوت سبوت|نقطه الاتصال|الشبكه المحموله|الراوتر).*");
            case SILENT: return n.matches(".*(الصامت).*");
            case VIBRATE: return n.matches(".*(الهزاز).*");
            default: return false;
        }
    }

    static Toggle toggleIn(String n) {
        for (Toggle t : new Toggle[]{Toggle.WIFI, Toggle.BLUETOOTH, Toggle.TORCH, Toggle.AIRPLANE, Toggle.HOTSPOT, Toggle.ROTATE, Toggle.DND, Toggle.DATA}) {
            if (findToggle(n, t)) return t;
        }
        return null;
    }

    /** الخط المطلوب، أو null للافتراضي (خط التجوال). */
    static String simOf(String n) {
        if (n.matches(".*(الخط التاني|الخط الثاني|بالتاني|بالثاني|الشريحه التانيه|الشريحه الثانيه|الخط الاخر|بالخط الاخر).*")) return "2";
        if (n.matches(".*(تجوال|التجوال|الرومنج|رومنج).*")) return "تجوال";
        if (n.matches(".*(ليبيانا|بليبيانا).*")) return "ليبيانا";
        if (n.matches(".*(المدار|بالمدار|مدار).*")) return "المدار";
        if (n.matches(".*(الخط الاول|بالاول|الشريحه الاولي).*")) return "1";
        return null;
    }

    /** رقم هاتف مكتوب أرقام. */
    static String numberIn(List<String> nw, int i) {
        StringBuilder d = new StringBuilder();
        int j = i;
        while (j < nw.size() && nw.get(j).matches("\\+?[0-9-]+")) { d.append(nw.get(j).replace("-", "")); j++; }
        String s = d.toString();
        return s.replace("+", "").length() >= 6 ? s : null;
    }

    private static int numberWords(List<String> nw, int i) {
        int j = i;
        while (j < nw.size() && nw.get(j).matches("\\+?[0-9-]+")) j++;
        return j - i;
    }

    private static String stripTime(List<String> orig, List<String> nw, int from) {
        int ti = When.findStart(nw, from);
        String t;
        if (ti < 0) t = join(orig, from, orig.size());
        else if (ti == from) {
            int end = When.end(nw, ti);
            t = join(orig, end, orig.size());
        } else t = join(orig, from, ti) + (When.end(nw, ti) < orig.size() ? " " + join(orig, When.end(nw, ti), orig.size()) : "");
        t = t.trim();
        String n = norm(t);
        if (n.startsWith("ب ")) t = t.substring(2);
        if (n.startsWith("ان ") || n.startsWith("اني ")) t = t.substring(t.indexOf(' ') + 1);
        return t.isEmpty() ? null : t;
    }

    // ---------------------------------------------------------------- وصف للعرض والقراءة

    String describe() {
        switch (type) {
            case SEND: {
                String to = who == null ? "؟" : who.equals(LAST) ? "آخر واحد" : who;
                String via = channel == Channel.WHATSAPP ? " على واتساب" : channel == Channel.SMS ? " برسالة نصية"
                        : channel == Channel.TELEGRAM ? " على تيليجرام" : channel == Channel.MESSENGER ? " على ماسنجر" : "";
                String what = location ? "موقعك" : (text == null ? "…" : text);
                return "نبعت لـ" + to + via + ": " + what;
            }
            case REPLY: return "نرد على " + (who == null || who.equals(LAST) ? "آخر رسالة" : who) + ": " + (text == null ? "…" : text);
            case CALL: return "نتصل بـ" + (who == null ? "؟" : who.equals(LAST) ? "آخر واحد" : who) + (channel == Channel.WHATSAPP_CALL ? " على واتساب" : "");
            case CALL_BACK: return "نرجّع آخر مكالمة";
            case READ: return who != null ? "نقرالك رسايل " + who : "نقرالك الرسايل الجديدة";
            case MISSED_CALLS: return "نقولك منو اتصل";
            case ALARM: return "منبه";
            case REMIND: return "تذكير" + (text != null ? ": " + text : "");
            case TIME: return "الساعة";
            case DATE: return "التاريخ";
            case BATTERY: return "الشحن";
            case OPEN: return "نفتح " + app;
            case TOGGLE: return (on ? "نشغّل " : "نطفّي ") + toggleName(toggle);
            case VOLUME: return volumeDir > 0 ? "نعلّي الصوت" : "نوطّي الصوت";
            case SCREENSHOT: return "لقطة شاشة";
            case LOCK: return "نقفل الشاشة";
            case HOME: return "الشاشة الرئيسية";
            case BACK: return "رجوع";
            case SETTINGS: return "إعدادات أمر";
            default: return "ما فهمتش الأمر";
        }
    }

    static String toggleName(Toggle t) {
        if (t == null) return "";
        switch (t) {
            case WIFI: return "الواي فاي";
            case BLUETOOTH: return "البلوتوث";
            case TORCH: return "الكشاف";
            case DATA: return "النت";
            case SILENT: return "الصامت";
            case VIBRATE: return "الهزاز";
            case SOUND: return "الصوت";
            case DND: return "عدم الإزعاج";
            case AIRPLANE: return "وضع الطيران";
            case ROTATE: return "التدوير";
            case HOTSPOT: return "نقطة الاتصال";
            default: return "";
        }
    }

    /** هل الأمر يحتاج تأكيد قبل التنفيذ (فيه إرسال لحد)؟ */
    boolean sends() { return type == Type.SEND || type == Type.REPLY; }

    /** ناقصه حاجة لازم نسأل عليها؟ «who» أو «text» أو «at» أو null. */
    String missing() {
        switch (type) {
            case SEND: if (who == null) return "who"; if (!location && text == null) return "text"; return null;
            case REPLY: if (text == null) return "text"; return null;
            case CALL: if (who == null) return "who"; return null;
            case ALARM: if (at == 0) return "at"; return null;
            case REMIND: if (at == 0) return "at"; if (text == null) return "text"; return null;
            case OPEN: if (app == null || app.isEmpty()) return "app"; return null;
            default: return null;
        }
    }

    @Override public String toString() {
        return String.format(Locale.ROOT, "%s ch=%s who=%s text=%s loc=%s sim=%s tg=%s on=%s app=%s at=%d", type, channel, who == null ? null : who.equals(LAST) ? "LAST" : who,
                text, location, sim, toggle, on, app, at);
    }
}
