package ly.emad.zil;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * يستخرج أرقام الهاتف والحسابات والآيبان من أي نص، حتى لو كانت لاصقة في الحروف
 * («الحساب0123456789012») أو مكتوبة بالأرقام العربية أو بمسافات وشرطات.
 * منطق خالص بدون أندرويد حتى يُختبر مباشرة.
 */
final class Extract {

    enum Kind { PHONE_LY, PHONE_TN, PHONE_INTL, ACCOUNT, IBAN }

    static final class Hit {
        final Kind kind;
        /** الرقم نظيف: أرقام فقط، و+ في أوله للدولي. الآيبان بحروفه الكبيرة بلا مسافات. */
        final String value;
        final int start, end;

        Hit(Kind kind, String value, int start, int end) {
            this.kind = kind; this.value = value; this.start = start; this.end = end;
        }

        boolean isPhone() { return kind == Kind.PHONE_LY || kind == Kind.PHONE_TN || kind == Kind.PHONE_INTL; }

        /** للواتساب والاتصال: بصيغة دولية. */
        String international() {
            switch (kind) {
                case PHONE_LY: return "+218" + value.substring(value.length() - 9);
                case PHONE_TN: return "+216" + value.substring(value.length() - 8);
                default: return value;
            }
        }

        String label() {
            switch (kind) {
                case PHONE_LY: return "هاتف ليبي";
                case PHONE_TN: return "هاتف تونسي";
                case PHONE_INTL: return "هاتف دولي";
                case IBAN: return "IBAN";
                default: return "حساب";
            }
        }

        @Override public String toString() { return kind + ":" + value; }
    }

    private Extract() {}

    /** أقل وأكثر عدد خانات لرقم الحساب، يتغيّر من الإعدادات. */
    static int accountMin = 10, accountMax = 20;

    private static final Pattern IBAN = Pattern.compile("(?i)L\\s?Y\\s?\\d{2}(?:[ \\-]?\\d){19,21}");
    /** مجموعة أرقام، ومجموعات قصيرة مفصولة بمسافة أو شرطة أو نقطة واحدة. */
    private static final Pattern RUN = Pattern.compile("(?:\\+|00)?\\d+(?:[ \\-.]\\d+)*");

    /** يحوّل ٠-٩ و۰-۹ إلى 0-9 ويشيل علامات الاتجاه الخفية، مع الحفاظ على الطول نفسه. */
    static String normalize(CharSequence in) {
        StringBuilder out = new StringBuilder(in.length());
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            if (c >= '٠' && c <= '٩') out.append((char) ('0' + (c - '٠')));
            else if (c >= '۰' && c <= '۹') out.append((char) ('0' + (c - '۰')));
            else if (c == '＋') out.append('+');
            else if (c == '\u00A0' || c == '\u202F' || c == '\u2009') out.append(' ');
            else if (c >= '\u2010' && c <= '\u2015') out.append('-');
            else if (Character.getType(c) == Character.FORMAT) out.append('\u0001');
            else out.append(c);
        }
        return out.toString();
    }

    static List<Hit> find(CharSequence text) {
        List<Hit> hits = new ArrayList<>();
        if (text == null || text.length() == 0) return hits;
        String s = normalize(text);
        boolean[] used = new boolean[s.length()];

        Matcher m = IBAN.matcher(s);
        while (m.find()) {
            String v = m.group().replaceAll("[^0-9A-Za-z]", "").toUpperCase();
            hits.add(new Hit(Kind.IBAN, v, m.start(), m.end()));
            for (int i = m.start(); i < m.end(); i++) used[i] = true;
        }

        // علامات الاتجاه الخفية تفصل الأرقام أحيانًا: نتجاهلها داخل الرقم
        String flat = s.replace('\u0001', ' ');
        m = RUN.matcher(flat);
        while (m.find()) {
            if (used[m.start()]) continue;
            splitRun(flat, m.start(), m.end(), hits);
        }
        hits.sort((a, b) -> Integer.compare(a.start, b.start));
        return hits;
    }

    /** يقسم مجموعة مكتوبة بفواصل: المجموعات الطويلة (8+) رقم مستقل، والقصيرة تتجمّع. */
    private static void splitRun(String s, int from, int to, List<Hit> out) {
        List<int[]> groups = new ArrayList<>();
        int i = from;
        while (i < to) {
            int st = i;
            if (s.charAt(i) == '+') i++;
            while (i < to && Character.isDigit(s.charAt(i))) i++;
            if (i > st) groups.add(new int[]{st, i});
            while (i < to && !Character.isDigit(s.charAt(i)) && s.charAt(i) != '+') i++;
        }
        int gs = -1, ge = -1;
        StringBuilder acc = new StringBuilder();
        for (int[] g : groups) {
            String digits = s.substring(g[0], g[1]);
            boolean longGroup = digits.replace("+", "").length() >= 8;
            if (longGroup) {
                flush(acc, gs, ge, out);
                acc.setLength(0); gs = -1;
                emit(digits, g[0], g[1], out);
            } else {
                if (gs < 0) gs = g[0];
                acc.append(digits);
                ge = g[1];
                // مجموعة صغيرة اكتمل بها رقم هاتف: نغلقه حتى لا يلتصق بما بعده
                Kind k = classify(acc.toString());
                if (k == Kind.PHONE_LY || k == Kind.PHONE_TN) {
                    flush(acc, gs, ge, out);
                    acc.setLength(0); gs = -1;
                }
            }
        }
        flush(acc, gs, ge, out);
    }

    private static void flush(StringBuilder acc, int gs, int ge, List<Hit> out) {
        if (acc.length() > 0 && gs >= 0) emit(acc.toString(), gs, ge, out);
    }

    private static void emit(String raw, int start, int end, List<Hit> out) {
        Kind k = classify(raw);
        if (k == null) return;
        String digits = raw.replaceAll("\\D", "");
        String v;
        boolean intl = raw.startsWith("+") || (raw.startsWith("00") && k != Kind.ACCOUNT);
        if (k != Kind.ACCOUNT && (intl || k == Kind.PHONE_INTL))
            v = "+" + (digits.startsWith("00") ? digits.substring(2) : digits);
        else v = digits;
        out.add(new Hit(k, v, start, end));
    }

    /** نوع الرقم، أو null لو مش رقم يهمنا (سنة، مبلغ صغير، وقت…). */
    static Kind classify(String raw) {
        boolean plus = raw.startsWith("+");
        String d = raw.replaceAll("\\D", "");
        boolean dz = d.startsWith("00");
        String intl = plus ? d : dz ? d.substring(2) : null;

        if (intl != null) {
            if (intl.matches("2189[1-6]\\d{7}")) return Kind.PHONE_LY;
            if (intl.matches("216[2-9]\\d{7}")) return Kind.PHONE_TN;
            if (intl.length() >= 8 && intl.length() <= 15) return Kind.PHONE_INTL;
        }
        if (d.matches("09[1-6]\\d{7}") || d.matches("9[1-6]\\d{7}")) return Kind.PHONE_LY;
        if (d.matches("2189[1-6]\\d{7}")) return Kind.PHONE_LY;
        if (d.matches("216[2-9]\\d{7}")) return Kind.PHONE_TN;
        if (d.length() >= accountMin && d.length() <= accountMax) return Kind.ACCOUNT;
        return null;
    }

    /** كل الأرقام في النص، كل واحد في سطر، بدون تكرار. */
    static String joinAll(List<Hit> hits) {
        StringBuilder b = new StringBuilder();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (Hit h : hits) if (seen.add(h.value)) b.append(b.length() == 0 ? "" : "\n").append(h.value);
        return b.toString();
    }
}
