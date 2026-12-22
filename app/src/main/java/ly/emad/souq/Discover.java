package ly.emad.souq;

import android.content.Context;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * يدوّر بروحه على قنوات تيليجرام وصفحات فيسبوك اللي تنشر سعر الدولار في ليبيا،
 * ويحكم على كل قناة من آخر منشوراتها، ويقترحها. ما يضيف حتى وحدة من غير موافقة.
 */
final class Discover {
    private Discover() { }

    interface Progress { void step(String what); }

    static final String[] QUERIES = {
            "سعر الدولار بنغازي صكوك site:t.me",
            "أسعار الدولار السوق الموازي ليبيا site:t.me",
            "سعر الدولار اليوم ليبيا كاش صك t.me",
            "أسعار العملات بنغازي سوق الصرافة site:facebook.com",
            "سعر الدولار في ليبيا اليوم صفحة فيسبوك",
    };

    static List<String> engines(String q) {
        String e = Sources.enc(q);
        List<String> l = new ArrayList<>();
        l.add("https://html.duckduckgo.com/html/?q=" + e);
        l.add("https://www.bing.com/search?q=" + e + "&setlang=ar&cc=LY");
        return l;
    }

    static final class Result { int searched, found, engineOk; }

    static Result run(Context c, Progress pr) {
        Result res = new Result();
        long now = System.currentTimeMillis();
        Set<String> have = new HashSet<>();
        for (Store.Source s : Store.sources(c)) have.add(s.id);
        Set<String> tg = new LinkedHashSet<>(), fb = new LinkedHashSet<>();

        // 1) البحث في النت
        for (String q : QUERIES) {
            for (String url : engines(q)) {
                try {
                    if (pr != null) pr.step("يدوّر: " + q.replace(" site:t.me", "").replace(" site:facebook.com", ""));
                    String html = Net.get(url);
                    res.engineOk++;
                    tg.addAll(Html.telegramHandles(html));
                    fb.addAll(Html.facebookPages(html));
                    break; // المحرك الأول نجح، ما نحتاجش الثاني لنفس السؤال
                } catch (Exception e) {
                    Log.w(Refresh.TAG, "search " + url + ": " + e);
                }
            }
        }
        // 2) القنوات اللي تنقل منها قنواتك (منشورات محولة وروابط)
        for (Store.Source s : Store.sources(c)) {
            if (!s.id.startsWith("tg:")) continue;
            try {
                String html = Net.get("https://t.me/s/" + s.id.substring(3));
                for (Html.Post p : Html.telegramPosts(html)) if (p.forwardedFrom != null) tg.add(p.forwardedFrom);
                tg.addAll(Html.telegramHandles(html));
            } catch (Exception ignored) { }
        }

        Double consensus = Store.nowParallel(c).get(Parser.USD);
        List<Store.Candidate> old = Store.candidates(c);
        Set<String> known = new HashSet<>();
        for (Store.Candidate k : old) known.add(k.id());
        List<Store.Candidate> out = new ArrayList<>(old);

        // 3) نحكم على كل قناة تيليجرام من آخر منشوراتها
        int n = 0;
        for (String h : tg) {
            if (have.contains("tg:" + h) || known.contains("tg:" + h)) continue;
            if (++n > 25) break;
            res.searched++;
            if (pr != null) pr.step("يراجع قناة " + h);
            Store.Candidate k = new Store.Candidate();
            k.handle = h; k.platform = "tg"; k.found = now;
            try {
                String html = Net.get("https://t.me/s/" + h);
                List<Html.Post> posts = Html.telegramPosts(html);
                String t = Html.telegramTitle(html);
                k.title = t != null && !t.isEmpty() ? t : h;
                Agg.Score s = Agg.score(posts, consensus, now);
                k.score = s.total; k.rejected = s.rejected; k.desc = Agg.describe(s);
            } catch (Exception e) {
                k.title = h; k.rejected = true; k.desc = "مرفوضة: ما تنقراش";
            }
            out.add(k);
            if (!k.rejected) res.found++;
        }
        // 4) صفحات فيسبوك: نقدر نلقاها لكن ما نقدرش نقرا منشوراتها بدون حساب
        int f = 0;
        for (String p : fb) {
            if (have.contains("fb:" + p) || known.contains("fb:" + p)) continue;
            if (++f > 8) break;
            Store.Candidate k = new Store.Candidate();
            k.handle = p; k.platform = "fb"; k.title = p.replace('.', ' ').replace('-', ' '); k.found = now;
            k.score = -1; k.rejected = false;
            k.desc = "تتابعها وتشغّل إشعاراتها، و«سوق» يلقط منها";
            out.add(k);
            res.found++;
        }
        // الأحسن فوق، والمرفوضة تحت
        out.sort((a, b) -> {
            if (a.rejected != b.rejected) return a.rejected ? 1 : -1;
            return Integer.compare(b.score, a.score);
        });
        while (out.size() > 40) out.remove(out.size() - 1);
        Store.saveCandidates(c, out);
        Store.putLong(c, "last_discover", now);
        return res;
    }

    /** يضيف مصدر مقترح بعد موافقة عماد. */
    static void accept(Context c, Store.Candidate k) {
        if ("tg".equals(k.platform)) {
            String city = Parser.cityOf(k.title);
            Store.addSource(c, new Store.Source("tg:" + k.handle, Store.T_TG, k.title, "قناة تيليجرام · @" + k.handle, true, city));
        }
        List<Store.Candidate> l = Store.candidates(c);
        l.removeIf(x -> x.id().equals(k.id()));
        Store.saveCandidates(c, l);
    }

}
