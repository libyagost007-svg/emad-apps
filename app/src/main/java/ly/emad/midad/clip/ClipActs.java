package ly.emad.midad.clip;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 3.1.21 «أزرار المنسوخ»: the phone numbers and the links inside a copied text. Pure Java, unit-tested.
 *  Strict on numbers: a bank account, an IBAN, a card, an amount or a code must never look like a phone. A run of digits counts
 *  only when the whole of it is one or more phone numbers, and not when the word before it says account, IBAN or card. */
public final class ClipActs {
    private ClipActs() { }

    public static final class Phone {
        /** As it is dialled and shown: digits, with + in front when it has its country code. */
        public final String dial;
        /** Country code + number, digits only; without a code in the copy, the likeliest country's. */
        public final String full;
        /** True when the copied number itself had its country code. */
        public final boolean hadCode;
        /** With a code: the number inside its country («0912345678»), or null when that country's plan doesn't know it. */
        public final String local;
        /** False for a landline. */
        public final boolean chat;
        /** Digits that may be a phone but nothing says so (eight digits alone): only its code is offered, no call and no chat. */
        public final boolean weak;
        /** Without a code: the countries it can belong to, the likeliest first. */
        public final List<PhoneBook.Place> places;
        Phone(String dial, String full, boolean hadCode, String local, boolean chat, boolean weak, List<PhoneBook.Place> places) {
            this.dial = dial; this.full = full; this.hadCode = hadCode; this.local = local; this.chat = chat; this.weak = weak;
            this.places = places == null ? new ArrayList<>() : places;
            this.code = !this.places.isEmpty() ? this.places.get(0).code : full == null ? "" : PhoneBook.codeOf(full);
        }
        /** One country only among the likely ones: a chat can be opened without asking which. */
        public boolean sure() { return hadCode || sureLy() || places.size() == 1; }
        boolean sureLy() { return !places.isEmpty() && "LY".equals(places.get(0).region) && dial.startsWith("0"); }
        /** The country's code, digits only. */
        public final String code;
        String key() { return full != null ? full : dial; }
    }

    public static final class Link {
        /** What opens, always http or https. */
        public final String url;
        /** The site itself, in plain ASCII letters. */
        public final String host;
        /** The address tries to look like another site: a name before @, or letters that aren't plain ASCII. */
        public final boolean odd;
        Link(String url, String host, boolean odd) { this.url = url; this.host = host; this.odd = odd; }
    }

    public static final class Found {
        public final List<Phone> phones = new ArrayList<>();
        public final List<Link> links = new ArrayList<>();
        /** Cleaning would change it ({@link ClipClean#dirty}). */
        public boolean dirty;
        public boolean empty() { return phones.isEmpty() && links.isEmpty(); }
    }

    static final int SCAN = 20_000, MOST = 20;

    // the character classes stop at spaces, quotes and Arabic letters and marks (a word glued to the address isn't part of it)
    private static final String END = "\\s<>\"'«»“”،؛؟\\u0600-\\u06FF\\u200b-\\u200f\\u202a-\\u202e\\u2066-\\u2069";
    static final Pattern URL = Pattern.compile("(?i)(?<![a-z0-9])https?://[^" + END + "]+");
    private static final Pattern BARE = Pattern.compile("(?i)(?<![a-z0-9_@.\\-/:])(?:[a-z0-9](?:[a-z0-9\\-]{0,61}[a-z0-9])?\\.){1,6}"
            + "(?:com|net|org|info|biz|edu|gov|ly|io|me|app|dev|ai|co|tv|tn|eg|jo|ma|dz|sa|ae|qa|tr|uk|de|fr|it|be|ru|us|gg|link|site|online|store|shop|xyz)"
            + "(?::\\d{2,5})?(?:[/?#][^" + END + "]*)?(?![a-z0-9_@\\-])");
    static final Pattern MAIL = Pattern.compile("(?i)(?<![a-z0-9._%+\\-])[a-z0-9._%+\\-]{1,64}@[a-z0-9.\\-]{1,200}\\.[a-z]{2,24}");
    private static final Pattern IBAN = Pattern.compile("(?i)(?<![a-z0-9])[a-z]{2}[ -]?\\d{2}(?:[ -]?[a-z0-9]{4}){2,7}(?:[ -]?[a-z0-9]{1,4})?(?![a-z0-9])");
    private static final Pattern RUN = Pattern.compile("\\+?[(]?\\d[\\d \\t\\u00a0\\-().]*");
    private static final Pattern MONEY = Pattern.compile("(?i)^[ .]*(دينار|د\\.? ?ل|دولار|جنيه|ريال|يورو|درهم|ليرة|الف|ألف|مليون|%|lyd|usd|eur|egp|tnd|\\$|€|£)");
    private static final String[] ACCOUNT = {"حساب", "الايبان", "الآيبان", "ايبان", "آيبان", "بطاقه", "بطاقة", "الوطني", "مرجع", "اشعار", "إشعار", "فاتورة",
            "صك", "رمز", "كود", "مبلغ", "المبلغ", "قيمة", "القيمة", "رصيد", "iban", "account", "acc", "a/c", "card", "code", "otp", "amount", "ref", "invoice", "balance"};
    private static final String[] PHONE = {"هاتف", "هاتفي", "تليفون", "موبايل", "نقال", "محمول", "جوال", "واتس", "اتصل", "phone", "tel", "mobile", "whatsapp", "cell", "call"};

    /** Which country he chose last time for a number of this shape, or null. */
    public interface Picked { String region(String shape); }

    private static final Map<String, Found> cache = new LinkedHashMap<String, Found>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Found> e) { return size() > 60; }
    };

    /** {@link #find} remembered per copy, so no text is read twice; null = not read yet. */
    public static Found ready(String id) { synchronized (cache) { return cache.get(id); } }

    public static void forgetAll() { synchronized (cache) { cache.clear(); } }

    private static java.util.concurrent.ExecutorService reader;
    private static final java.util.Set<String> asked = new java.util.HashSet<>();

    /** Reads the copy away from the main thread, once; done runs there when it is {@link #ready}. */
    public static void read(String id, String text, Picked picked, Runnable done) {
        synchronized (cache) {
            if (cache.containsKey(id) || !asked.add(id)) return;
            if (reader == null) {
                java.util.concurrent.ThreadPoolExecutor x = new java.util.concurrent.ThreadPoolExecutor(1, 1, 5, java.util.concurrent.TimeUnit.SECONDS,
                        new java.util.concurrent.LinkedBlockingQueue<>(), r -> { Thread t = new Thread(r, "midad-acts"); t.setPriority(Thread.MIN_PRIORITY + 1); return t; });
                x.allowCoreThreadTimeOut(true);   // no thread stays when nothing is copied
                reader = x;
            }
        }
        reader.execute(() -> {
            Found f;
            try { f = find(text, picked); f.dirty = ClipClean.dirty(text); } catch (Throwable t) { f = new Found(); }
            synchronized (cache) { cache.put(id, f); asked.remove(id); }
            done.run();
        });
    }

    public static Found find(String text) { return find(text, null); }

    static Found find(String text, Picked picked) {
        Found out = new Found();
        if (text == null) return out;
        String s = plain(text.length() > SCAN ? text.substring(0, SCAN) : text);
        StringBuilder b = new StringBuilder(s);
        Map<String, Link> links = new LinkedHashMap<>();
        blank(b, URL, m -> add(links, m));
        blank(b, MAIL, null);
        blank(b, BARE, m -> add(links, m));
        out.links.addAll(links.values());
        blank(b, IBAN, null);
        Map<String, Phone> phones = new LinkedHashMap<>();
        Matcher m = RUN.matcher(b);
        int last = 0;
        while (m.find() && phones.size() < MOST) {
            int st = m.start(), en = m.end();
            String before = b.substring(Math.max(last, st - 60), st);
            last = en;
            char p = st > 0 ? b.charAt(st - 1) : ' ', n = en < b.length() ? b.charAt(en) : ' ';
            if (joins(p) || joins(n) || p == '/' && !longRun(b, st - 2, -1) || n == '/' && !longRun(b, en + 1, 1) || n == '#' || n == '*' || n == ',' && en + 1 < b.length() && Character.isDigit(b.charAt(en + 1))) continue;
            int label = label(before);
            if (label >= 0 && MONEY.matcher(b.substring(en, Math.min(b.length(), en + 12))).find()) label = -1;
            List<Phone> got = phones(m.group(), label, picked);
            if (got != null) for (Phone x : got) phones.putIfAbsent(x.key(), x);
        }
        out.phones.addAll(phones.values());
        return out;
    }

    private interface Take { void take(String s); }

    private static void blank(StringBuilder b, Pattern p, Take t) {
        Matcher m = p.matcher(b.toString());
        while (m.find()) {
            if (t != null) t.take(m.group());
            for (int i = m.start(); i < m.end(); i++) b.setCharAt(i, '\n');
        }
    }

    /** A letter, a mark or a sign glued to the digits: part of a reference, a dial code or an amount, not a phone. */
    private static boolean joins(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_' || c == '*' || c == '#' || c == '$' || c == '€' || c == '£' || c == '%'
                || c == '+' || c == '=' || c == '٫' || c == '٬';
    }

    /** «0915550123/0925550199» is two numbers; «12/0915550123» is a reference. */
    private static boolean longRun(StringBuilder b, int i, int step) {
        int n = 0;
        while (i >= 0 && i < b.length() && (Character.isDigit(b.charAt(i)) || b.charAt(i) == ' ' || b.charAt(i) == '-' || b.charAt(i) == '+')) {
            if (Character.isDigit(b.charAt(i))) n++;
            i += step;
        }
        return n >= 8;
    }

    /** Arabic digits as 0-9, direction marks out. */
    static String plain(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + c - '٠'));
            else if (c >= '۰' && c <= '۹') b.append((char) ('0' + c - '۰'));
            else if (c == '\u200e' || c == '\u200f' || c >= '\u202a' && c <= '\u202e' || c >= '\u2066' && c <= '\u2069' || c == '\ufeff') continue;
            else b.append(c == '\uff0b' ? '+' : c);
        }
        return b.toString();
    }

    /** What the words before the digits call them: 1 a phone, -1 an account, a card, a code or an amount, 0 nothing. The nearer
     *  word wins («رقم الحساب» after «الهاتف»). */
    static int label(String before) {
        String s = before.toLowerCase(java.util.Locale.ROOT);
        int a = -1, p = -1;
        for (String w : ACCOUNT) a = Math.max(a, at(s, w));
        for (String w : PHONE) p = Math.max(p, at(s, w));
        return a < 0 && p < 0 ? 0 : p > a ? 1 : -1;
    }

    /** Where the word last stands in s, whole for a Latin word («ref» isn't in «prefer»), or -1. */
    private static int at(String s, String w) {
        boolean latin = w.charAt(0) < 0x80;
        for (int i = s.lastIndexOf(w); i >= 0; i = i == 0 ? -1 : s.lastIndexOf(w, i - 1)) {
            if (!latin) return i;
            char b = i > 0 ? s.charAt(i - 1) : ' ', e = i + w.length() < s.length() ? s.charAt(i + w.length()) : ' ';
            if (!Character.isLetter(b) && !Character.isLetter(e)) return i;
        }
        return -1;
    }

    /** The whole run as phone numbers, or null when any part of it is something else. */
    private static List<Phone> phones(String run, int label, Picked picked) {
        List<String> g = new ArrayList<>();
        StringBuilder one = new StringBuilder();
        boolean plus = run.startsWith("+");
        for (int i = 0; i <= run.length(); i++) {
            char c = i < run.length() ? run.charAt(i) : ' ';
            if (c >= '0' && c <= '9') one.append(c);
            else if (one.length() > 0) { g.add(one.toString()); one.setLength(0); }
        }
        if (g.isEmpty() || g.size() > 40) return null;
        List<Phone> out = new ArrayList<>();
        return split(g, 0, plus, label, picked, out) ? out : null;
    }

    private static boolean split(List<String> g, int i, boolean plus, int label, Picked picked, List<Phone> out) {
        if (i == g.size()) return true;
        StringBuilder s = new StringBuilder();
        List<Integer> ends = new ArrayList<>();
        List<String> tries = new ArrayList<>();
        for (int j = i; j < g.size() && s.length() <= 17; j++) { s.append(g.get(j)); tries.add(s.toString()); ends.add(j + 1); }
        for (int k = tries.size() - 1; k >= 0; k--) {
            Phone p = classify(tries.get(k), i == 0 && plus, label, sizes(g, i, ends.get(k)), picked);
            // «may be a phone» counts only when it is the whole run: 4-4-4-4 is a card, not two numbers
            if (p == null || p.weak && (i > 0 || ends.get(k) < g.size())) continue;
            out.add(p);
            if (split(g, ends.get(k), false, label, picked, out)) return true;
            out.remove(out.size() - 1);
        }
        return false;
    }

    private static String sizes(List<String> g, int from, int to) {
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to; i++) b.append(i > from ? "-" : "").append(g.get(i).length());
        return b.toString();
    }

    /** One number written in one or more groups (sizes «3-3-4»), or null when it isn't a phone. */
    static Phone classify(String d, boolean plus, int label, String sizes, Picked picked) {
        // a + in front is a phone whatever the words say; nothing else is one after «حساب», «بطاقة», «رمز» or «المبلغ»
        if (!plus && label < 0 || d.length() < 7 || d.length() > 17) return null;
        // Libya first, without the big tables: nearly every number he copies
        if (!plus && d.matches("09[1-6]\\d{7}")) return new Phone(d, "218" + d.substring(1), false, null, true, false, ly(d));
        String full = plus ? d : d.startsWith("00") ? d.substring(2) : label > 0 && d.length() >= 10 || d.matches("2180?9[1-6]\\d{7}") ? d : null;
        if (full != null) {
            if (full.matches("2180?9[1-6]\\d{7}")) {
                String own = full.substring(full.length() - 9);
                return new Phone("+218" + own, "218" + own, true, "0" + own, true, false, null);
            }
            if (!full.startsWith("0") && full.length() <= 15) {
                PhoneBook.Whole w = PhoneBook.whole(full);
                // «00…» can also begin an account number: only a mobile of the countries near him, or a word that says phone
                boolean ok = w != null && (plus || w.valid && (d.startsWith("00") ? w.mobile && (label > 0 || PhoneBook.NEAR.contains(w.region)) : w.mobile));
                if (ok) { full = PhoneBook.tidy(full); return new Phone("+" + full, full, true, w.local, w.mobile || !w.valid, false, null); }
            }
            if (plus) return null;
        }
        if (d.length() > 12 || date(d)) return null;
        boolean own0 = d.startsWith("0") && !d.startsWith("00"), written = sizes.matches("2-3-3|3-3-3|3-3-4|3-3-2|2-2-2-2|2-2-2-2-2|3-4-4|2-4-4|4-3-3|4-3-4|3-7|4-6|4-7");
        // near him with its 0: its shape alone says it. Any country: only when a word says it is a phone
        List<PhoneBook.Place> at = PhoneBook.places(d, label <= 0, label > 0, picked == null ? null : picked.region(PhoneBook.shape(d)));
        if (at.isEmpty()) return null;
        // without a 0 and without such a word it may be any number: offered softly, and ten digits only when written as a phone
        boolean strong = label > 0 || own0 && d.length() >= 10;
        if (!strong && !(d.length() <= 9 || written)) return null;
        PhoneBook.Place first = at.get(0);
        return new Phone(d, first.full, false, null, strong, !strong, at);
    }

    private static List<PhoneBook.Place> ly(String d) {
        List<PhoneBook.Place> l = new ArrayList<>();
        l.add(new PhoneBook.Place("LY", "ليبيا", "218", "218" + d.substring(1)));
        return l;
    }

    /** «20261228» or «28122026»: a day, not a phone. */
    private static boolean date(String d) {
        return d.matches("(19|20)\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])") || d.matches("(0[1-9]|[12]\\d|3[01])(0[1-9]|1[0-2])(19|20)\\d{2}");
    }

    // ------------------------------------------------------------------ links
    private static void add(Map<String, Link> into, String raw) {
        if (into.size() >= MOST) return;
        Link l = link(raw);
        if (l != null) into.putIfAbsent(l.url, l);
    }

    /** The address with the sentence's own marks off its end, or null when it isn't a web address. */
    static Link link(String raw) {
        String u = raw;
        while (!u.isEmpty()) {
            char c = u.charAt(u.length() - 1);
            if (".,;:!?…'\"*_~|".indexOf(c) >= 0 || c == ')' && count(u, ')') > count(u, '(') || c == ']' && count(u, ']') > count(u, '[') || c == '}' && count(u, '}') > count(u, '{'))
                u = u.substring(0, u.length() - 1);
            else break;
        }
        String low = u.toLowerCase(java.util.Locale.ROOT);
        String rest;
        if (low.startsWith("https://")) { rest = u.substring(8); u = "https://" + rest; }
        else if (low.startsWith("http://")) { rest = u.substring(7); u = "http://" + rest; }
        else { rest = u; u = "https://" + u; }
        int e = 0;
        while (e < rest.length() && "/\\?#".indexOf(rest.charAt(e)) < 0) e++;
        String host = rest.substring(0, e);
        boolean odd = false;
        int at = host.lastIndexOf('@');
        if (at >= 0) { odd = true; host = host.substring(at + 1); }
        int colon = host.lastIndexOf(':');
        if (colon >= 0 && host.indexOf(']') < colon) {
            if (!host.substring(colon + 1).matches("\\d{0,5}")) return null;
            host = host.substring(0, colon);
        }
        for (int i = 0; i < host.length(); i++) if (host.charAt(i) > 0x7f) odd = true;
        try { host = java.net.IDN.toASCII(host, java.net.IDN.ALLOW_UNASSIGNED).toLowerCase(java.util.Locale.ROOT); } catch (Exception x) { return null; }
        if (host.contains("xn--")) odd = true;
        if (host.length() < 4 || host.indexOf('.') <= 0 || host.endsWith(".") || !host.matches("[a-z0-9.\\-]+") || host.contains("..")) return null;
        return new Link(u, host, odd);
    }

    private static int count(String s, char c) { int n = 0; for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++; return n; }
}
