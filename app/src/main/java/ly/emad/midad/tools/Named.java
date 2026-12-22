package ly.emad.midad.tools;

import android.content.Context;

import java.util.List;

/** Text for a dhikr or short surah typed by its name («آية الكرسي», «المعوذات», «سورة الإخلاص», «دعاء السفر»…). */
final class Named {
    private Named() { }

    private static final String[] STARTS = {"ايه ", "سوره ", "سيد ", "المعوذات", "خواتيم ", "دعاء ", "ذكر ", "الذكر ", "اذكار "};

    static String find(Context c, String phrase) {
        if (phrase == null) return null;
        String q = QuranPanel.plain(phrase.trim()).replace("ة", "ه");
        boolean maybe = false;
        for (String s : STARTS) if (q.startsWith(s) || q.equals(s.trim())) { maybe = true; break; }
        if (!maybe || q.length() < 5) return null;
        if (q.equals("ايه الكرسي")) return verses(c, 2, 255, 255);
        if (q.equals("خواتيم سوره البقره") || q.equals("خواتيم البقره")) return verses(c, 2, 285, 286);
        if (q.equals("المعوذات")) {
            String a = verses(c, 112, 1, 99), b = verses(c, 113, 1, 99), d = verses(c, 114, 1, 99);
            return a == null ? null : a + "\n" + b + "\n" + d;
        }
        if (q.startsWith("سوره ")) {
            if (!QuranPanel.load(c)) return null;
            String name = q.substring(5).trim();
            for (int s = 1; s <= 114; s++) {
                String n = QuranPanel.NAMES[s] == null ? "" : QuranPanel.plain(QuranPanel.NAMES[s]).replace("ة", "ه");
                if (n.equals(name) || ("ال" + n).equals(name) || n.equals("ال" + name)) return verses(c, s, 1, 30);
            }
            return null;
        }
        if (!AthkarPanel.load(c)) return null;
        if (q.equals("سيد الاستغفار")) {
            for (AthkarPanel.Item it : AthkarPanel.allItems()) if (it.text != null && QuranPanel.plain(it.text).contains("انت ربي لا اله الا انت خلقتني")) return it.text;
            return null;
        }
        List<AthkarPanel.Item> all = AthkarPanel.allItems();
        for (int i = 0; i < all.size(); i++) {
            AthkarPanel.Item it = all.get(i);
            if (it.text != null) continue;
            String t = QuranPanel.plain(it.title).replace("ة", "ه");
            if (t.equals(q) && i + 1 < all.size() && all.get(i + 1).text != null) return all.get(i + 1).text;
        }
        return null;
    }

    /** Verses from..to of a surah as one «﴿…﴾» text; null when the surah is longer than to allows. */
    private static String verses(Context c, int sura, int from, int to) {
        if (!QuranPanel.load(c)) return null;
        StringBuilder b = new StringBuilder("﴿");
        int n = 0;
        for (int i = QuranPanel.firstIndex(sura); i >= 0 && i < QuranPanel.count() && QuranPanel.suraOf(i) == sura; i++) {
            int a = QuranPanel.ayaOf(i);
            if (a < from) continue;
            if (a > to) { if (from == 1 && to >= 30) return null; break; }
            if (n++ > 0) b.append(' ');
            b.append(QuranPanel.textOf(i)).append(' ').append(arabicNum(a));
        }
        return n == 0 ? null : b.append("﴾").toString();
    }

    static String arabicNum(int n) {
        StringBuilder b = new StringBuilder();
        for (char ch : String.valueOf(n).toCharArray()) b.append((char) ('٠' + ch - '0'));
        return b.toString();
    }
}
