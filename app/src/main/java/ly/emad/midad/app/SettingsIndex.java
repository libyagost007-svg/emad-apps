package ly.emad.midad.app;

import android.app.Activity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Search index over every option of every registered page (built by running the page builders off-screen),
 *  plus the Settings root rows. Each entry: {title, page title, page id, haystack}. Owner: app. */
final class SettingsIndex {
    private SettingsIndex() { }

    private static List<String[]> entries;

    /** Our own search words per page (English and colloquial), to help matching. */
    static final Map<String, String> KEYWORDS = new HashMap<>();
    static {
        KEYWORDS.put("languages", "language languages layout qwerty azerty iphone digits numbers number row لغه لغات ارقام تخطيط كيبورد");
        KEYWORDS.put("typing", "suggestions autocorrect correction prediction predict spell learn smart typing اقتراح تصحيح توقع املاء");
        KEYWORDS.put("gestures", "gesture swipe glide cursor delete long press سحب ايماءات مؤشر");
        KEYWORDS.put("feedback", "vibration vibrate haptic sound click volume اهتزاز صوت نقره");
        KEYWORDS.put("hw_shortcuts", "hardware keyboard physical external shortcut keys بلوتوث خارجي");
        KEYWORDS.put("bank_apps", "bank banking apps alrajhi samsung gboard بنك بنوك مصرف");
        KEYWORDS.put("dictionary", "dictionary words personal learned قاموس كلمات");
        KEYWORDS.put("backup", "backup restore reset export import file نسخه احتياطيه استعاده");
        KEYWORDS.put("sync", "sync devices google drive مزامنه اجهزه");
        KEYWORDS.put("whats_new", "changelog what's new version جديد اصدار");
        KEYWORDS.put("appearance", "theme look background keys height size toolbar ثيم شكل خلفيه");
        KEYWORDS.put("motion", "animation motion popup preview حركه انيميشن");
        KEYWORDS.put("fonts", "font fonts خط خطوط");
        KEYWORDS.put("emoji_style", "emoji ايموجي");
        KEYWORDS.put("clipboard", "clipboard copy paste حافظه نسخ لصق");
        KEYWORDS.put("shortcuts", "shortcuts text expansion اختصارات");
        KEYWORDS.put("translate", "translate translation ترجمه");
        KEYWORDS.put("ai", "ai gpt gemini chatgpt ذكاء اصطناعي");
        KEYWORDS.put("passwords", "password vault autofill كلمات المرور");
    }

    static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toLowerCase().toCharArray()) {
            if ((ch >= '\u064B' && ch <= '\u065F') || ch == '\u0670' || ch == '\u0640') continue;
            switch (ch) {
                case 'أ': case 'إ': case 'آ': case 'ٱ': ch = 'ا'; break;
                case 'ة': ch = 'ه'; break;
                case 'ى': ch = 'ي'; break;
                case 'ؤ': ch = 'و'; break;
                case 'ئ': ch = 'ي'; break;
                default:
            }
            b.append(ch);
        }
        return b.toString();
    }

    static synchronized List<String[]> entries(Activity a) {
        if (entries != null) return entries;
        List<String[]> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        add(out, seen, "لغة التطبيق", "الإعدادات", "app_language", "app language interface لغه التطبيق");
        add(out, seen, "مظهر التطبيق", "الإعدادات", "app_look", "dark light night day mode ليلي نهاري تلقائي داكن فاتح");
        add(out, seen, "ما الجديد", "سجل التغييرات", "whats_new", KEYWORDS.get("whats_new"));
        add(out, seen, "AI Keyboard", "صحّح وأعد الصياغة وترجم", "ai", KEYWORDS.get("ai"));
        for (Object[] g : AppPages.GROUPS) {
            for (String[] r : (String[][]) g[1]) add(out, seen, r[1], (String) g[0], r[0], r[2] + " " + kw(r[0]));
        }
        for (String id : Pages.ids()) {
            String title = Pages.title(id);
            add(out, seen, title, "الإعدادات", id, kw(id));
            Page p;
            try {
                p = new Page(a, id);
                Pages.build(p);
            } catch (Throwable e) {
                continue;
            }
            for (String[] r : p.index) add(out, seen, r[0], title, id, r[1] + " " + r[2] + " " + title + " " + kw(id));
        }
        entries = out;
        return out;
    }

    static String kw(String id) {
        String k = KEYWORDS.get(id);
        return k == null ? "" : k;
    }

    private static void add(List<String[]> out, Set<String> seen, String title, String pageTitle, String id, String extra) {
        if (title == null || title.trim().isEmpty()) return;
        if (!seen.add(id + "|" + title)) return;
        out.add(new String[]{title, pageTitle, id, norm(title + " " + pageTitle + " " + (extra == null ? "" : extra))});
    }

    static List<String[]> search(Activity a, String q) {
        List<String[]> res = new ArrayList<>();
        String n = norm(q.trim());
        if (n.isEmpty()) return res;
        String[] tokens = n.split("\\s+");
        List<String[]> titleHits = new ArrayList<>(), other = new ArrayList<>();
        for (String[] e : entries(a)) {
            boolean all = true;
            for (String t : tokens) if (!e[3].contains(t)) { all = false; break; }
            if (!all) continue;
            if (norm(e[0]).contains(n)) titleHits.add(e); else other.add(e);
        }
        res.addAll(titleHits);
        res.addAll(other);
        return res.size() > 80 ? res.subList(0, 80) : res;
    }
}
