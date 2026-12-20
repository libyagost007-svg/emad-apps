package ly.emad.rasad;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * يقرأ السجل ويقول أين المشكلة على الأرجح.
 * القرار مبني على أرقام السجل فقط، ويقول «بيانات غير كافية» إذا كانت قليلة.
 */
final class Diagnosis {
    static final int MIN_EVENTS = 3;

    enum Kind { NOT_ENOUGH, ONE_LINE, SCREEN_OFF, WEAK_SIGNAL, SUDDEN_DROP, MIXED, NONE }

    Kind kind = Kind.NONE;
    String title = "";
    String advice = "";
    int total;
    long avgMs, longestMs;
    int screenOffPct, fixedByAirplane;
    Map<String, Integer> perLine = new LinkedHashMap<>();

    static Diagnosis of(List<Outage> all, long now, long windowMs) {
        Diagnosis d = new Diagnosis();
        long from = now - windowMs;
        long sum = 0;
        int off = 0, weak = 0, strong = 0, withDbm = 0;
        for (Outage o : all) {
            if (o.start < from || Outage.FIX_OFF.equals(o.fix)) continue;
            d.total++;
            long dur = o.duration(now);
            sum += dur;
            d.longestMs = Math.max(d.longestMs, dur);
            if (o.screenOff) off++;
            if (Outage.FIX_AIRPLANE.equals(o.fix)) d.fixedByAirplane++;
            Integer c = d.perLine.get(o.line);
            d.perLine.put(o.line, c == null ? 1 : c + 1);
            if (o.dbm != Outage.NO_DBM) {
                withDbm++;
                if (o.dbm <= -113) weak++;
                else if (o.dbm >= -105) strong++;
            }
        }
        if (d.total == 0) {
            d.kind = Kind.NONE;
            d.title = "لا انقطاعات مسجّلة";
            d.advice = "رَصَد يراقب. أي انقطاع سيظهر هنا مع وقته ومدته.";
            return d;
        }
        d.avgMs = sum / d.total;
        d.screenOffPct = Math.round(100f * off / d.total);
        if (d.total < MIN_EVENTS) {
            d.kind = Kind.NOT_ENOUGH;
            d.title = "البيانات غير كافية بعد";
            d.advice = "سُجّل " + d.total + " انقطاع. نحتاج " + MIN_EVENTS + " على الأقل لنحدد السبب.";
            return d;
        }
        String topLine = null;
        int topCount = 0;
        for (Map.Entry<String, Integer> e : d.perLine.entrySet())
            if (e.getValue() > topCount) { topCount = e.getValue(); topLine = e.getKey(); }

        if (d.perLine.size() >= 2 && topCount * 100 >= d.total * 75) {
            d.kind = Kind.ONE_LINE;
            d.title = "المشكلة في خط «" + topLine + "» تحديدًا";
            d.advice = "الخط الآخر ثابت. جرّب: إطفاء الجوال، ترك هذا الخط وحده في المنفذ الأول وضبطه، ثم إرجاع الخط الثاني. "
                    + "لو كان eSIM ثانيًا، هذه مشكلة معروفة في S25 مع الخط الثاني.";
        } else if (d.screenOffPct >= 75) {
            d.kind = Kind.SCREEN_OFF;
            d.title = "أغلب الانقطاعات والشاشة مطفأة";
            d.advice = "يشير إلى توفير طاقة المودم في وضع السكون. ثبّت الخطوط على 4G (LTE)، وأخرج رَصَد من تحسين البطارية.";
        } else if (withDbm >= MIN_EVENTS && weak * 100 >= withDbm * 60) {
            d.kind = Kind.WEAK_SIGNAL;
            d.title = "الإشارة كانت ضعيفة قبل الانقطاع";
            d.advice = "تغطية ضعيفة في المكان أو ضعف في الهوائي. قارن بجوال آخر على نفس الشبكة في نفس المكان.";
        } else if (withDbm >= MIN_EVENTS && strong * 100 >= withDbm * 60) {
            d.kind = Kind.SUDDEN_DROP;
            d.title = "الإشارة كانت قوية ثم سقطت فجأة";
            d.advice = "ليس ضعف تغطية: الأرجح خلل في سوفتوير المودم أو قفز بين 5G و4G. ثبّت الخطوط على LTE وراقب.";
        } else {
            d.kind = Kind.MIXED;
            d.title = "أسباب مختلطة";
            d.advice = "لا يوجد نمط غالب حتى الآن. اترك رَصَد يعمل أيامًا أكثر ليظهر النمط.";
        }
        return d;
    }

    /** مدة مقروءة: «٤٥ ث» أو «٣ د ١٠ ث» أو «١ س ٥ د». */
    static String dur(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s < 60) return ar(s) + " ث";
        long m = s / 60; s %= 60;
        if (m < 60) return s == 0 ? ar(m) + " د" : ar(m) + " د " + ar(s) + " ث";
        long h = m / 60; m %= 60;
        return m == 0 ? ar(h) + " س" : ar(h) + " س " + ar(m) + " د";
    }

    /** أرقام عربية مشرقية. */
    static String ar(long n) {
        String s = String.valueOf(n);
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) b.append(c >= '0' && c <= '9' ? (char) ('٠' + (c - '0')) : c);
        return b.toString();
    }
}
