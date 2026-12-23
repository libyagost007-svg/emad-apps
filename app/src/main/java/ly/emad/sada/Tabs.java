package ly.emad.sada;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** تبويبات المكتبة: 0 الكل، 1 صدى، 2 كيوب، 3 سامسونج، 4 خط، 5 تطبيقات، 6 مفضلة، 7 المعدلة، 8 وارد، 9 صادر. */
final class Tabs {
    private Tabs() {}

    static final String[] NAMES = {"الكل", "صدى", "كيوب", "سامسونج", "خط", "تطبيقات", "★ مفضلة", "المعدلة", "وارد", "صادر"};
    static final int COUNT = NAMES.length;

    /** هل التسجيل يدخل في التبويب i؟ */
    static boolean inTab(Rec r, int i) {
        boolean ext = r.external;
        String src = r.source == null || r.source.isEmpty() ? "خط" : r.source;
        switch (i) {
            case 1: return !ext;
            case 2: return ext && "كيوب".equals(src);
            case 3: return ext && "سامسونج".equals(src);
            case 4: return !ext && "خط".equals(src);
            case 5: return !ext && !"خط".equals(src);
            case 6: return r.favorite;
            case 7: return r.edited;
            case 8: return r.incoming;
            case 9: return !r.incoming;
            default: return true;
        }
    }

    /** ملف كيوب انفحص ولقيناه رنين بس (ما ردّوش / ما فيهوش كلام). */
    static boolean isRing(Rec r) { return r.external && r.talk == 0; }

    /** يدخل في التبويب ويبان (الرنين مخفي إلا لو طلب يعرض الكل). */
    static boolean shows(Rec r, int i, boolean showRings) {
        return inTab(r, i) && (showRings || !isRing(r));
    }

    static List<Integer> parseOrder(String s) {
        List<Integer> out = new ArrayList<>();
        if (s == null) return out;
        for (String p : s.split(",")) {
            try {
                int v = Integer.parseInt(p.trim());
                if (v >= 0 && v < COUNT && !out.contains(v)) out.add(v);
            } catch (NumberFormatException ignore) {}
        }
        return out;
    }

    static String joinOrder(List<Integer> l) {
        StringBuilder b = new StringBuilder();
        for (int v : l) { if (b.length() > 0) b.append(','); b.append(v); }
        return b.toString();
    }

    /** الترتيب الكامل: المحفوظ أولاً، وبعده أي تبويب ناقص بترتيبه الأصلي. */
    static List<Integer> fullOrder(List<Integer> saved) {
        List<Integer> out = new ArrayList<>();
        for (int v : saved) if (v >= 0 && v < COUNT && !out.contains(v)) out.add(v);
        for (int i = 0; i < COUNT; i++) if (!out.contains(i)) out.add(i);
        return out;
    }

    /** التبويبات اللي تبان بالترتيب، وما تفضاش أبداً (لو خفّى الكل يبان «الكل»). */
    static List<Integer> visible(List<Integer> saved, Set<Integer> hidden) {
        List<Integer> out = new ArrayList<>();
        for (int v : fullOrder(saved)) if (!hidden.contains(v)) out.add(v);
        if (out.isEmpty()) out.add(0);
        return out;
    }

    /** ترتيب جديد للتبويبات الظاهرة (بالسحب في الشاشة): المخفية تقعد في أماكنها. */
    static List<Integer> withVisibleOrder(List<Integer> saved, Set<Integer> hidden, List<Integer> newVisible) {
        List<Integer> full = fullOrder(saved);
        List<Integer> out = new ArrayList<>();
        int k = 0;
        for (int v : full) {
            if (hidden.contains(v) || !newVisible.contains(v)) out.add(v);
            else out.add(newVisible.get(k++));
        }
        return out;
    }
}
