package ly.emad.directchat;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** قائمة الدول والبحث فيها بالحرف أو بكود الدولة. */
final class Countries {

    static final class Country {
        final String region;
        final String name;
        final String code;
        private final String key;   // دون «الـ» التعريف
        private final String full;  // كما يُكتب الاسم
        private final String english;

        Country(String region) {
            this.region = region;
            this.name = PhoneResolver.countryName(region);
            this.code = String.valueOf(PhoneResolver.callingCode(region));
            this.key = simplify(name, true);
            this.full = simplify(name, false);
            this.english = new Locale("", region).getDisplayCountry(Locale.ENGLISH)
                    .toLowerCase(Locale.ENGLISH);
        }

        @Override
        public String toString() {
            return PhoneResolver.flag(region) + "   " + name + "   \u200E+" + code;
        }
    }

    /** تظهر أول القائمة قبل الكتابة. */
    private static final List<String> FIRST = Arrays.asList("LY", "TN", "EG", "DZ", "TR");

    private static List<Country> all;

    private Countries() {}

    static List<Country> all() {
        if (all == null) {
            List<Country> list = new ArrayList<>();
            for (String r : PhoneResolver.regions()) list.add(new Country(r));
            Collator ar = Collator.getInstance(new Locale("ar"));
            list.sort((a, b) -> {
                int x = FIRST.indexOf(a.region);
                int y = FIRST.indexOf(b.region);
                if (x >= 0 || y >= 0) {
                    return Integer.compare(x < 0 ? 99 : x, y < 0 ? 99 : y);
                }
                return ar.compare(a.name, b.name);
            });
            all = list;
        }
        return all;
    }

    /** ما يبدأ بالمكتوب أولًا، ثم ما تبدأ إحدى كلماته به. */
    static List<Country> search(CharSequence typed) {
        String raw = PhoneResolver.normalize(typed).trim();
        if (raw.isEmpty()) return new ArrayList<>(all());

        List<Country> starts = new ArrayList<>();
        List<Country> words = new ArrayList<>();
        String digits = raw.replaceAll("\\D", "");
        if (!digits.isEmpty()) {
            if (digits.startsWith("00")) digits = digits.substring(2);
            for (Country c : all()) {
                if (c.code.equals(digits)) starts.add(c);
                else if (c.code.startsWith(digits)) words.add(c);
            }
        } else {
            String q = simplify(raw, false);
            String bare = simplify(raw, true);
            for (Country c : all()) {
                if (c.full.startsWith(q) || c.key.startsWith(bare) || c.english.startsWith(q)) starts.add(c);
                else if (c.key.contains(" " + bare) || c.english.contains(" " + q)) words.add(c);
            }
        }
        starts.addAll(words);
        return starts;
    }

    /** يوحّد الهمزات والتاء المربوطة، ويحذف «الـ» عند الطلب. */
    private static String simplify(String s, boolean dropArticle) {
        String t = s.trim().toLowerCase(Locale.ENGLISH)
                .replaceAll("[\u064B-\u0652\u0640]", "")
                .replaceAll("[أإآٱ]", "ا").replace('ة', 'ه').replace('ى', 'ي');
        StringBuilder out = new StringBuilder();
        for (String w : t.split("\\s+")) {
            if (out.length() > 0) out.append(' ');
            out.append(dropArticle && w.startsWith("ال") && w.length() > 4 ? w.substring(2) : w);
        }
        return out.toString();
    }
}
