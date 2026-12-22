package ly.emad.cards;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** قراءة الرصيد بصوت الجوال (بدون إنترنت): صوت رجالي إن وُجد، بنبرة أعمق وسرعة أهدأ. */
final class Speaker {
    private TextToSpeech tts;
    private boolean ready;
    private String pending;

    Speaker(Context c) {
        tts = new TextToSpeech(c.getApplicationContext(), st -> {
            if (st != TextToSpeech.SUCCESS) return;
            Locale loc = Lang.en ? Locale.US : new Locale("ar");
            tts.setLanguage(loc);
            try {
                Voice best = null;
                for (Voice v : tts.getVoices()) {
                    if (!v.getLocale().getLanguage().equals(loc.getLanguage()) || v.isNetworkConnectionRequired()) continue;
                    String n = v.getName().toLowerCase(Locale.ROOT);
                    boolean male = (n.contains("male") && !n.contains("female")) || v.getFeatures().contains("male");
                    if (best == null || male) best = v;
                    if (male) break;
                }
                if (best != null) tts.setVoice(best);
            } catch (RuntimeException ignored) {}
            tts.setPitch(0.85f);
            tts.setSpeechRate(0.9f);
            ready = true;
            if (pending != null) { say(pending); pending = null; }
        });
    }

    void say(String s) {
        if (!ready) { pending = s; return; }
        tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "balance");
    }

    /** يوقف القراءة فورًا، ويلغي أي قراءة معلّقة ما بدأت بعد (لو المحرك لسه يجهز). */
    void stop() {
        pending = null;
        if (tts != null && ready) tts.stop();
    }

    void release() { if (tts != null) { tts.stop(); tts.shutdown(); } }

    /** أول مبلغ في رد المصرف (بعد كلمة الرصيد إن وُجدت)، بالآلاف كدرهم. يرجع -1 إن ما فيش. */
    static long dirhams(String text) {
        int[] at = amountAt(text);
        if (at == null) return -1;
        String t = ascii(text).substring(at[0], at[1]);
        Matcher m = AMOUNT.matcher(t);
        if (!m.find()) return -1;
        long dn = Long.parseLong(m.group(1).replace(",", ""));
        String frac = m.group(2) == null ? "" : m.group(2);
        while (frac.length() < 3) frac += "0";
        return dn * 1000 + Long.parseLong(frac);
    }

    private static final Pattern AMOUNT = Pattern.compile("(\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.(\\d{1,3}))?");

    private static String ascii(String text) {
        String t = text.replace('٫', '.').replace('٬', ',');
        StringBuilder b = new StringBuilder();
        for (char ch : t.toCharArray()) b.append(ch >= '٠' && ch <= '٩' ? (char) ('0' + ch - '٠') : ch);
        return b.toString();
    }

    /**
     * مكان المبلغ في النص [بداية، نهاية]: بعد كلمة الرصيد، ويتجاهل رقم الحساب (بعد «حساب/رقم»)
     * والأرقام الطويلة (9 خانات فأكثر بلا كسر)؛ ويفضّل الرقم اللي فيه كسر عشري.
     */
    static int[] amountAt(String text) {
        if (text == null) return null;
        String t = ascii(text), low = t.toLowerCase(Locale.ROOT);
        int k = t.indexOf("رصيد");
        if (k < 0) k = low.indexOf("balance");
        if (k < 0) k = 0;
        Matcher m = AMOUNT.matcher(t);
        int[] first = null;
        while (m.find()) {
            if (m.start() < k) continue;
            String whole = m.group(1).replace(",", "");
            String near = low.substring(Math.max(0, m.start() - 12), m.start());
            boolean account = near.contains("حساب") || near.contains("رقم") || near.contains("account") || near.contains("no.");
            if (account || (whole.length() >= 9 && m.group(2) == null) || whole.length() > 12) continue;
            int[] here = {m.start(), m.end()};
            if (m.group(2) != null) return here;
            if (first == null) first = here;
        }
        return first;
    }

    static String sentence(long dirhams, String bankName) {
        long dn = dirhams / 1000, dr = dirhams % 1000;
        if (Lang.en) {
            String s = "Your current balance at " + bankName + " is ";
            if (dn > 0) s += dn + (dn == 1 ? " dinar" : " dinars");
            if (dn > 0 && dr > 0) s += " and ";
            if (dr > 0) s += dr + (dr == 1 ? " dirham" : " dirhams");
            if (dn == 0 && dr == 0) s += "zero dinars";
            return s + ".";
        }
        String s = "رصيدك الحالي في " + bankName + ": ";
        if (dn > 0) s += amount(dn, "دينار", "ديناران", "دنانير", "دينارًا");
        if (dn > 0 && dr > 0) s += "، و";
        if (dr > 0) s += amount(dr, "درهم", "درهمان", "دراهم", "درهمًا");
        if (dn == 0 && dr == 0) s += "صفر دينار";
        return s + ".";
    }

    private static String amount(long n, String one, String two, String few, String many) {
        if (n == 1) return one + " واحد";
        if (n == 2) return two;
        long r = n % 100;
        String unit = r >= 3 && r <= 10 ? few : (r >= 11 && r <= 99) ? many : one;
        return words(n) + " " + unit;
    }

    private static final String[] ONES = {"", "واحد", "اثنان", "ثلاثة", "أربعة", "خمسة", "ستة", "سبعة", "ثمانية", "تسعة", "عشرة",
            "أحد عشر", "اثنا عشر", "ثلاثة عشر", "أربعة عشر", "خمسة عشر", "ستة عشر", "سبعة عشر", "ثمانية عشر", "تسعة عشر"};
    private static final String[] TENS = {"", "", "عشرون", "ثلاثون", "أربعون", "خمسون", "ستون", "سبعون", "ثمانون", "تسعون"};
    private static final String[] HUND = {"", "مئة", "مئتان", "ثلاثمئة", "أربعمئة", "خمسمئة", "ستمئة", "سبعمئة", "ثمانمئة", "تسعمئة"};

    private static String below100(long n) {
        if (n < 20) return ONES[(int) n];
        int u = (int) (n % 10), t = (int) (n / 10);
        return u == 0 ? TENS[t] : ONES[u] + " و" + TENS[t];
    }

    private static String below1000(long n) {
        int h = (int) (n / 100); long r = n % 100;
        if (h == 0) return below100(r);
        return r == 0 ? HUND[h] : HUND[h] + " و" + below100(r);
    }

    static String words(long n) {
        if (n == 0) return "صفر";
        StringBuilder s = new StringBuilder();
        long mil = n / 1_000_000, th = (n / 1000) % 1000, rest = n % 1000;
        if (mil >= 1000) return String.valueOf(n); // مبلغ خارج المعقول: نقرأه أرقامًا بدل ما يطفى التطبيق
        if (mil > 0) s.append(mil == 1 ? "مليون" : mil == 2 ? "مليونان" : mil <= 10 ? below100(mil) + " ملايين" : below1000(mil) + " مليون");
        if (th > 0) { if (s.length() > 0) s.append(" و"); s.append(th == 1 ? "ألف" : th == 2 ? "ألفان" : th <= 10 ? below100(th) + " آلاف" : below1000(th) + " ألف"); }
        if (rest > 0) { if (s.length() > 0) s.append(" و"); s.append(below1000(rest)); }
        return s.toString();
    }
}
