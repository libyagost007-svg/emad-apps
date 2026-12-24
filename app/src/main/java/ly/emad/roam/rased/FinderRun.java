package ly.emad.roam.rased;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * تشغيلة الكاشف لخط شركة جديدة (في الخلفية، بلا أندرويد):
 * 1) ملف أكوادنا على النت، 2) موقع الشركة (من الملف ولا من ويكي داتا)، 3) صفحات الموقع ونلقطوا الأكواد.
 * قراية بس: ما يطلب ولا كود من الشريحة.
 */
final class FinderRun {
    private FinderRun() { }

    interface Step { void step(String what); }

    static final class Result {
        String site, siteFrom = "", error, codesFile;
        boolean fromFile, fileOk, siteOk;
        int pages;
        final List<Finder.Found> found = new ArrayList<>();
    }

    static final int MAX_PAGES = 7;

    static Result run(String mccmnc, String carrier, String mcc, String cachedFile, Step cb) {
        Result r = new Result();
        Map<String, Finder.Found> all = new LinkedHashMap<>();

        // 1) ملف أكوادنا (نزيدوا عليه دول من غير نسخة جديدة)
        cb.step("file");
        String file = Net.get(Net.CODES_URL);
        if (file != null && file.trim().startsWith("{")) { r.codesFile = file; r.fileOk = true; }
        else file = cachedFile;
        if (file != null && !file.isEmpty()) {
            for (Finder.Found f : Finder.fromCodesFile(file, mccmnc)) { all.put(f.code, f); r.fromFile = true; }
            String s = Finder.siteFromCodesFile(file, mccmnc);
            if (s != null) { r.site = s; r.siteFrom = "file"; }
        }

        // 2) موقع الشركة الرسمي من ويكي داتا لو الملف ما فيهوش
        if (r.site == null) {
            cb.step("site");
            String country = Finder.countryEn(mcc);
            List<String> qs = new ArrayList<>();
            if (carrier != null && !carrier.isEmpty()) {
                if (!country.isEmpty()) qs.add(carrier + " " + country);
                qs.add(carrier);
            }
            for (String q : qs) {
                String sj = Net.get(Net.wikidataSearch(q));
                List<String> ids = Finder.wikidataIds(sj);
                if (ids.isEmpty()) continue;
                if (ids.size() > 6) ids = ids.subList(0, 6);
                String ej = Net.get(Net.wikidataEntities(ids));
                String site = Finder.pickSite(ej, carrier, mcc);
                if (site != null) { r.site = site; r.siteFrom = "wikidata"; break; }
            }
        }

        // 3) صفحات الموقع: الرئيسية، وبعدين الروابط اللي فيها أكواد ولا خدمات ولا رصيد
        if (r.site != null) {
            cb.step("pages");
            List<String> queue = new ArrayList<>();
            queue.add(r.site);
            List<String> seen = new ArrayList<>();
            while (!queue.isEmpty() && seen.size() < MAX_PAGES) {
                String url = queue.remove(0);
                if (seen.contains(url)) continue;
                seen.add(url);
                cb.step("page " + seen.size());
                String html = Net.get(url);
                if (html == null) continue;
                r.pages++;
                r.siteOk = true;
                for (Finder.Found f : Finder.extract(Finder.text(html), url)) {
                    Finder.Found old = all.get(f.code);
                    if (old == null) all.put(f.code, f);
                    else if (old.label.length() < 3) old.label = f.label;
                }
                if (seen.size() == 1) {
                    for (String l : Finder.links(html, url, MAX_PAGES)) if (!queue.contains(l) && !seen.contains(l)) queue.add(l);
                }
            }
        }

        r.found.addAll(all.values());
        // الاستعلام أول، وبعدين المش واضح، والفلوس آخر حاجة
        r.found.sort((a, b) -> rank(a) - rank(b));
        if (r.found.isEmpty()) {
            r.error = r.site == null
                    ? "لم يُعثر على موقع " + (carrier == null || carrier.isEmpty() ? "الشركة" : carrier) + " ولا على أكوادها في ملف التطبيق"
                    : r.siteOk ? "تمت قراءة موقع الشركة ولم توجد فيه أكواد" : "تعذّر فتح موقع الشركة";
        }
        return r;
    }

    private static int rank(Finder.Found f) {
        return Finder.INQ.equals(f.kind) ? 0 : Finder.UNKNOWN.equals(f.kind) ? 1 : 2;
    }
}
