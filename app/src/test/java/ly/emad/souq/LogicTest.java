package ly.emad.souq;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** اختبارات المنطق: قراية الأسعار من نصوص حقيقية الشكل، الوسط، التنبيهات، ودرجة الثقة. */
public class LogicTest {
    private static final double E = 1e-9;

    // ───────── القراية ─────────

    @Test public void eanLibyaTable() {
        String t = "السوق الموازي\nالدولار | الدولار | 11.59\nاليورو | اليورو | 12.39\nالاسترليني | الإسترليني | 14.55\n"
                + "الليرة التركية | الليرة التركية | 0.22\nالدينار التونسي | الدينار التونسي | 3.44\nالجنيه المصري | الجنيه المصري | 0.20\n"
                + "آخر تحديث: الاثنين 21 ديسمبر 2026 - 15:47";
        Map<String, Double> v = Parser.parse(t);
        assertEquals(11.59, v.get(Parser.USD), E);
        assertEquals(12.39, v.get(Parser.EUR), E);
        assertEquals(14.55, v.get(Parser.GBP), E);
        assertEquals(0.22, v.get(Parser.TRY), E);
        assertEquals(3.44, v.get(Parser.TND), E);
        assertEquals(0.20, v.get(Parser.EGP), E);
        assertNull(v.get(Parser.CHQ));
    }

    @Test public void wasatParallelArticle() {
        String t = "أسعار صرف العملات الأجنبية أمام الدينار في السوق الموازية (الأحد 20 ديسمبر 2026)\n"
                + "تراجع سعر صرف الدولار في السوق الموازية إلى 11.55 دينار، بعدما كان 11.61 دينار أمس، "
                + "فيما ارتفع اليورو إلى 12.53 دينار، واستقر الجنيه الإسترليني عند 14.55 دينار.";
        Map<String, Double> v = Parser.parse(t);
        assertEquals(11.55, v.get(Parser.USD), E);
        assertEquals(12.53, v.get(Parser.EUR), E);
        assertEquals(14.55, v.get(Parser.GBP), E);
    }

    @Test public void wasatOfficialArticleFarNumber() {
        String t = "استهل الدولار تعاملاته الأسبوعية في السوق الرسمية على استقرار أمام العملة الليبية عند 6.55 دينار. "
                + "كما استقر الجنيه الإسترليني عند 8.36 دينار، بينما تراجع سعر صرف اليورو إلى 6.98 دينار";
        Map<String, Double> v = Parser.parse(t, true);
        assertEquals(6.55, v.get(Parser.USD), E);
        assertEquals(8.36, v.get(Parser.GBP), E);
        assertEquals(6.98, v.get(Parser.EUR), E);
    }

    @Test public void cblTable() {
        String t = "| التاريخ | العملة | الوحدة | المتوسط | بيع | شراء |\n"
                + "| التاريخ: 2026-11-03 | العملة: الدولار الكندي | الوحدة: دولار واحد | المتوسط: 4.6101 د.ل | بيع: 4.62 د.ل | شراء: 4.60 د.ل |\n"
                + "| التاريخ: 2026-11-03 | العملة: الدولار الأمريكي | الوحدة: دولار واحد | المتوسط: 6.4173 د.ل | بيع: 6.4334 د.ل | شراء: 6.4013 د.ل |\n"
                + "| التاريخ: 2026-11-03 | العملة: اليورو | الوحدة: يورو واحد | المتوسط: 7.1836 د.ل | بيع: 7.2015 د.ل | شراء: 7.1656 د.ل |\n"
                + "| التاريخ: 2026-11-03 | العملة: الجنيه الاسترليني | الوحدة: جنيه واحد | المتوسط: 8.6089 د.ل | بيع: 8.6304 د.ل | شراء: 8.5873 د.ل |\n"
                + "| التاريخ: 2026-11-03 | العملة: الدينار التونسي | الوحدة: دينار واحد | المتوسط: 2.1368 د.ل | بيع: 2.1421 د.ل | شراء: 2.1314 د.ل |";
        Map<String, Double> v = Parser.parse(t, true);
        assertEquals(6.4173, v.get(Parser.USD), E);
        assertEquals(7.1836, v.get(Parser.EUR), E);
        assertEquals(8.6089, v.get(Parser.GBP), E);
        assertEquals(2.1368, v.get(Parser.TND), E);
    }

    @Test public void telegramCashAndCheque() {
        String t = "💵 أسعار سوق بنغازي اليوم 21/12\nالدولار كاش: ١١٫٥٩\nالصك: 11.88\nاليورو 12.40";
        Map<String, Double> v = Parser.parse(t);
        assertEquals(11.59, v.get(Parser.USD), E);
        assertEquals(11.88, v.get(Parser.CHQ), E);
        assertEquals(12.40, v.get(Parser.EUR), E);
    }

    @Test public void chequesByBank() {
        String t = "أسعار الصكوك اليوم في بنغازي:\nصك الجمهورية 11.87\nصك الوحدة 11.88\nصك التنمية 11.89\n"
                + "صك التجاري الوطني 11.87\nصك التجارة والتنمية 11.86\nالدولار كاش 11.59";
        Map<String, Double> v = Parser.parse(t);
        assertEquals(11.87, v.get(Parser.JUM), E);
        assertEquals(11.88, v.get(Parser.WAH), E);
        assertEquals(11.89, v.get(Parser.TAN), E);
        assertEquals(11.87, v.get(Parser.NCB), E);
        assertEquals(11.86, v.get(Parser.TAD), E);
        assertEquals(11.59, v.get(Parser.USD), E);
    }

    @Test public void banksIgnoredWithoutCheque() {
        Map<String, Double> v = Parser.parse("مصرف الوحدة يعلن عن 11.5 مليون دينار أرباح");
        assertNull(v.get(Parser.WAH));
    }

    @Test public void datesAndTimesAreNotPrices() {
        Map<String, Double> v = Parser.parse("الدولار يوم 17 ديسمبر الساعة 15:47 وصل 11.62");
        assertEquals(11.62, v.get(Parser.USD), E);
        assertNull(Parser.parse("الدولار الخميس 17 ديسمبر").get(Parser.USD));
    }

    @Test public void integerWithDinarAndCommaDecimal() {
        assertEquals(12.0, Parser.parse("وصل الدولار إلى 12 دينار").get(Parser.USD), E);
        assertEquals(11.61, Parser.parse("الدولار 11,61").get(Parser.USD), E);
    }

    @Test public void egyptPer100() {
        assertEquals(0.20, Parser.parse("الجنيه المصري لكل 100 جنيه 20.00 دينار").get(Parser.EGP), E);
    }

    @Test public void outOfRangeRejected() {
        assertNull(Parser.parse("الدولار 1500.25").get(Parser.USD));
        assertNull(Parser.parse("الدولار 1.25").get(Parser.USD));
    }

    @Test public void foreignDetection() {
        String iraq = "سعر الدولار اليوم في بغداد 1500 والبصرة 1498 اربيل";
        assertTrue(Parser.foreignHits(iraq) > Parser.libyaHits(iraq));
        String ly = "سعر الدولار في بنغازي اليوم 11.59 دينار";
        assertTrue(Parser.libyaHits(ly) > 0);
        assertEquals(0, Parser.foreignHits(ly));
        assertEquals(0, Parser.foreignHits("الجنيه المصري 0.20"));
    }

    // ───────── صفحات الويب ─────────

    @Test public void telegramPage() {
        String html = "<html><meta property=\"og:title\" content=\"صرافة بنغازي\">"
                + "<div class=\"tgme_channel_info_header_title\"><span dir=\"auto\">صرافة بنغازي</span></div>"
                + "<div class=\"tgme_widget_message_wrap js-widget_message_wrap\"><div class=\"tgme_widget_message\">"
                + "<a class=\"tgme_widget_message_forwarded_from_name\" href=\"https://t.me/libya_fx\">x</a>"
                + "<div class=\"tgme_widget_message_text js-message_text\" dir=\"auto\">الدولار كاش 11.59<br/>صك 11.88</div>"
                + "<a class=\"tgme_widget_message_date\"><time datetime=\"2026-12-21T13:47:00+00:00\" class=\"time\">15:47</time></a></div></div>"
                + "<div class=\"tgme_widget_message_wrap js-widget_message_wrap\"><div class=\"tgme_widget_message\">"
                + "<div class=\"tgme_widget_message_text js-message_text\" dir=\"auto\">صباح الخير &amp; الدولار 11.61</div>"
                + "<time datetime=\"2026-12-22T07:00:00+00:00\" class=\"time\">09:00</time></div></div></html>";
        List<Html.Post> p = Html.telegramPosts(html);
        assertEquals(2, p.size());
        assertEquals("libya_fx", p.get(0).forwardedFrom);
        assertEquals(11.88, Parser.parse(p.get(0).text).get(Parser.CHQ), E);
        assertTrue(p.get(1).text.contains("& الدولار"));
        assertEquals(Html.parseTime("2026-12-22T07:00:00Z"), p.get(1).time);
        assertEquals("صرافة بنغازي", Html.telegramTitle(html));
    }

    @Test public void searchLinks() {
        String ddg = "<a class=\"result__a\" href=\"//duckduckgo.com/l/?uddg=https%3A%2F%2Ft.me%2Fs%2Fbenghazi_fx&amp;rut=abc\">x</a>"
                + "<a href=\"https://t.me/joinchat/xyz\">j</a><a href=\"https://t.me/libya_rates/123\">p</a>"
                + "<a href=\"https://www.facebook.com/BenghaziExchange/\">f</a><a href=\"https://www.facebook.com/sharer.php?u=1\">s</a>"
                + "<a href=\"https://m.facebook.com/groups/123\">g</a>";
        String bing = "<h2><a href=\"https://www.bing.com/ck/a?!&amp;&amp;p=1&amp;u=a1" + java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("https://t.me/s/souq_ly".getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "&amp;ntb=1\">b</a></h2>";
        assertEquals(Arrays.asList("benghazi_fx", "libya_rates"), Html.telegramHandles(ddg));
        assertEquals(Arrays.asList("souq_ly"), Html.telegramHandles(bing));
        assertEquals(Arrays.asList("BenghaziExchange"), Html.facebookPages(ddg));
    }

    @Test public void wasatLatestLink() {
        String html = "<a href=\"/news/489013\">أسعار صرف العملات الأجنبية أمام الدينار في السوق الموازية (السبت 19 ديسمبر 2026)</a>"
                + "<a href=\"https://alwasat.ly/news/489091\">أسعار صرف العملات الأجنبية أمام الدينار في السوق الرسمية (الأحد 20 ديسمبر 2026)</a>"
                + "<a href=\"/news/489128\">أسعار صرف العملات الأجنبية أمام الدينار في السوق الموازية (الأحد 20 ديسمبر 2026)</a>"
                + "<a href=\"/news/489200\">خبر آخر عن الموازية</a>";
        assertEquals("https://alwasat.ly/news/489128", Html.wasatLatest(html, "الموازية"));
        assertEquals("https://alwasat.ly/news/489091", Html.wasatLatest(html, "الرسمية"));
    }

    @Test public void stripHtml() {
        assertEquals("الدولار 11.59\nاليورو 12.39", Html.text("<script>x=1</script><p>الدولار <b>11.59</b></p><p>اليورو&nbsp;12.39</p>"));
    }

    // ───────── الحسابات ─────────

    static Agg.Reading r(String src, long t, Object... kv) {
        Map<String, Double> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Double) kv[i + 1]);
        return new Agg.Reading(src, t, m);
    }

    @Test public void medianAndCombine() {
        assertEquals(2.0, Agg.median(Arrays.asList(3.0, 1.0, 2.0)), E);
        assertEquals(2.5, Agg.median(Arrays.asList(4.0, 1.0, 2.0, 3.0)), E);
        long now = 1_000_000_000L;
        List<Agg.Reading> rs = new ArrayList<>();
        rs.add(r("ean", now - Agg.HOUR, Parser.USD, 11.59));
        rs.add(r("wasat", now - 20 * Agg.HOUR, Parser.USD, 11.55));
        rs.add(r("tg", now - 2 * Agg.HOUR, Parser.USD, 11.60, Parser.JUM, 11.87, Parser.WAH, 11.88, Parser.TAN, 11.89, Parser.NCB, 11.87));
        rs.add(r("old", now - 3 * Agg.DAY, Parser.USD, 10.0));
        Map<String, Double> m = Agg.combine(rs, now, Agg.FRESH_PARALLEL);
        assertEquals(11.59, m.get(Parser.USD), E);
        assertEquals(11.875, m.get(Parser.CHQ), E);
    }

    @Test public void outlierFlagged() {
        long now = 1_000_000_000L;
        List<Agg.Reading> rs = Arrays.asList(r("a", now, Parser.USD, 11.59), r("b", now, Parser.USD, 11.60), r("c", now, Parser.USD, 12.10));
        Map<String, Double> m = Agg.combine(rs, now, Agg.FRESH_PARALLEL);
        assertEquals(Arrays.asList("c"), Agg.outliers(rs, m, Parser.USD, now, Agg.FRESH_PARALLEL));
    }

    @Test public void gap() {
        assertEquals(76.95, Agg.round(Agg.gapPercent(11.59, 6.55), 2), E);
        assertNull(Agg.gapPercent(11.59, null));
    }

    @Test public void alertFiresOnceAndRearms() {
        Agg.Rule up = new Agg.Rule("up", Parser.USD, true, 12.00, true);
        assertFalse(Agg.check(up, 11.59));
        assertTrue(Agg.check(up, 12.05));
        assertFalse(Agg.check(up, 12.10));
        assertFalse(Agg.check(up, 11.99)); // داخل الهامش
        assertFalse(Agg.check(up, 12.01));
        assertFalse(Agg.check(up, 11.90)); // رجع تحت: يتجهز
        assertTrue(Agg.check(up, 12.02));
        Agg.Rule down = new Agg.Rule("down", Parser.USD, false, 11.00, true);
        assertFalse(Agg.check(down, 11.59));
        assertTrue(Agg.check(down, 10.95));
        Agg.Rule off = new Agg.Rule("off", Parser.USD, true, 12.00, false);
        assertFalse(Agg.check(off, 13.0));
    }

    static Html.Post post(String text, long t) { return new Html.Post(text, t, null); }

    @Test public void scoreLibyanChannel() {
        long now = Html.parseTime("2026-12-22T12:00:00Z");
        List<Html.Post> ps = new ArrayList<>();
        for (int i = 0; i < 12; i++)
            ps.add(post("أسعار بنغازي: الدولار كاش " + (11.55 + i * 0.005) + " دينار، صك 11.88", now - i * 6 * Agg.HOUR));
        Agg.Score s = Agg.score(ps, 11.59, now);
        assertFalse(s.reason, s.rejected);
        assertTrue("score " + s.total, s.total >= 85);
        assertTrue(s.cheque && s.benghazi);
        assertTrue(Agg.describe(s).contains("كاش وصك"));
    }

    @Test public void scoreRejectsIraqiChannel() {
        long now = Html.parseTime("2026-12-22T12:00:00Z");
        List<Html.Post> ps = Arrays.asList(
                post("سعر الدولار اليوم بغداد 168,600 البصرة 168,500", now),
                post("سعر الدولار اليوم اربيل 167,850 النجف 168,000", now - Agg.HOUR));
        Agg.Score s = Agg.score(ps, 11.59, now);
        assertTrue(s.rejected);
    }

    @Test public void scoreRejectsFarPrice() {
        long now = Html.parseTime("2026-12-22T12:00:00Z");
        List<Html.Post> ps = Arrays.asList(post("الدولار في ليبيا 14.90 دينار", now), post("الدولار في ليبيا 14.95 دينار", now - Agg.DAY));
        assertTrue(Agg.score(ps, 11.59, now).rejected);
    }
    @Test public void arabicDates() {
        long a = Parser.date("آخر تحديث: الاثنين 21 ديسمبر 2026 - 15:47", 12);
        assertEquals(java.time.ZonedDateTime.of(2026, 12, 21, 15, 47, 0, 0, java.time.ZoneId.of("Africa/Tripoli")).toInstant().toEpochMilli(), a);
        long b = Parser.date("أسعار صرف العملات الأجنبية أمام الدينار في السوق الموازية (الأحد 20 ديسمبر 2026)", 15);
        assertEquals(java.time.ZonedDateTime.of(2026, 12, 20, 15, 0, 0, 0, java.time.ZoneId.of("Africa/Tripoli")).toInstant().toEpochMilli(), b);
        long c = Parser.date("التاريخ: 2026-11-03 | العملة", 10);
        assertEquals(java.time.ZonedDateTime.of(2026, 11, 3, 10, 0, 0, 0, java.time.ZoneId.of("Africa/Tripoli")).toInstant().toEpochMilli(), c);
        assertEquals(0, Parser.date("بدون تاريخ 15:47", 12));
    }
    @Test public void citiesInOnePost() {
        Map<String, Double> v = Parser.parseCities("أسعار اليوم:\nبنغازي: الدولار كاش 11.62 صك 11.91\nطرابلس سوق المشير: الدولار 11.59 والصكوك 11.88\nاليورو 12.40");
        assertEquals(11.62, v.get("bgz.usd"), E);
        assertEquals(11.91, v.get("bgz.chq"), E);
        assertEquals(11.59, v.get("tip.usd"), E);
        assertEquals(11.88, v.get("tip.chq"), E);
        Map<String, Double> one = Parser.parseCities("سعر الدولار في سوق المشير 11.59 دينار");
        assertEquals(11.59, one.get("tip.usd"), E);
        assertNull(one.get("usd"));
        Map<String, Double> none = Parser.parseCities("دولار 💵= 11.59 دينار 🔺 صُكـوك 💸= 11.73 دينار");
        assertEquals(11.59, none.get("usd"), E);
        assertEquals(11.73, none.get("chq"), E);
    }

    @Test public void cityOfName() {
        assertEquals(Parser.TIP, Parser.cityOf("اسعار الدولار و العملات الاجنبية في ليبيا سوق المشير"));
        assertEquals(Parser.BGZ, Parser.cityOf("قروب صرافة بنغازي"));
        assertNull(Parser.cityOf("سعر الدولار في ليبيا"));
        assertNull(Parser.cityOf("بنغازي وطرابلس"));
    }

    @Test public void lydollarPostFormat() {
        String t = "🟢 (اليوم الاثنين)2026/12/21{اخر تحديث} ⏰ 💵 الدولار=11.05دينار 🔻 🔥 💰 حوالةدولار تركيا= 11.15 دينار 💎 الذهب الجديد عيار18=1240دينار 🔻 🔥 🪙 فضة نادر تركية=14.70دينار 💳 الصك=11.20دينار 🌐 - @lydollar";
        java.util.Map<String, Double> m = Parser.parseCities(t);
        assertEquals(11.05, m.get(Parser.USD), 1e-9);
        assertEquals(11.20, m.get(Parser.CHQ), 1e-9);
    }

    @Test public void buyAndSell() {
        java.util.Map<String, Double> m = Parser.parse("سعر الدولار اليوم في بنغازي: شراء 11.00 بيع 11.10 دينار");
        assertEquals(11.00, m.get(Parser.BUY), 1e-9);
        assertEquals(11.10, m.get(Parser.SELL), 1e-9);
        assertEquals(null, Parser.parse("اليورو شراء 12.10 بيع 12.20").get(Parser.BUY)); // مش دولار
    }

    @Test public void telegramDoesNotMixOldPosts() {
        long now = 1_800_000_000_000L, h = Agg.HOUR;
        java.util.List<Html.Post> posts = new java.util.ArrayList<>();
        posts.add(new Html.Post("الدولار=11.40دينار اليورو=12.30دينار", now - 9 * h, null)); // قديم: الدولار متاعه ما يدخلش
        posts.add(new Html.Post("الدولار=11.13دينار اليورو=11.92دينار", now - 3 * h, null));
        posts.add(new Html.Post("تفاصيل الخبر في الرابط", now - 2 * h, null));
        posts.add(new Html.Post("الدولار=11.05دينار الصك=11.20دينار", now - h, null));
        Agg.Reading r = Sources.fromPosts("tg:x", posts, now);
        assertEquals(11.05, r.values.get(Parser.USD), 1e-9);
        assertEquals(11.20, r.values.get(Parser.CHQ), 1e-9);
        assertEquals(11.92, r.values.get(Parser.EUR), 1e-9);  // من منشور قبل ساعتين من الأخير
        assertEquals(now - h, r.time);
        posts.add(0, new Html.Post("💰 دينار.ليبي=4.70جنيه.مصري 💰 دينار.ليبي=0.29 دينار.تونسي", now - 8 * h, null));
        posts.add(0, new Html.Post("الدولار=10.00دينار دينار.ليبي=9.00جنيه.مصري", now - 40 * h, null)); // فات 36 ساعة
        Agg.Reading r2 = Sources.fromPosts("tg:x", posts, now);
        assertEquals(11.05, r2.values.get(Parser.USD), 1e-9);
        assertEquals(1 / 4.70, r2.values.get(Parser.EGP), 1e-9); // الجنيه من منشوره هو، حتى لو قبل بثماني ساعات
        assertEquals(1 / 0.29, r2.values.get(Parser.TND), 1e-9);
        posts.remove(posts.size() - 1); posts.remove(posts.size() - 1); posts.remove(posts.size() - 1);
        Agg.Reading r3 = Sources.fromPosts("tg:x", posts, now); // آخر دولار في منشور قبل 9 ساعات
        assertEquals(11.40, r3.values.get(Parser.USD), 1e-9);
        assertEquals(now - 9 * h, r3.time);
    }

    @Test public void dinarPerCurrencyIsInverted() {
        String t = "🟢 (اليوم الثلاثاء)2026/12/22{اخر تحديث}\n⏰ 12:25\n💵 الدولار=11.44دينار 🔻 🔥\n💰 دينار.ليبي=0.29 دينار.تونسي\n💰 دينار.ليبي=4.70جنيه.مصري\n💎 أونصة الذهب عالمياً=3,645.22$ 🔻 ⚡️";
        java.util.Map<String, Double> m = Parser.parseCities(t);
        assertEquals(11.44, m.get(Parser.USD), 1e-9);
        assertEquals(1 / 4.70, m.get(Parser.EGP), 1e-9);   // 100 دينار = 470 جنيه
        assertEquals(1 / 0.29, m.get(Parser.TND), 1e-9);   // مش 4.70
        assertEquals(null, m.get(Parser.EUR));
    }
}
