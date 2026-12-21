package ly.emad.amr;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** فهم الوقت الليبي: «بعد ربع ساعة»، «الساعة سبعة إلا ربع»، «بكرة العشية»، «بعد المغرب». */
final class When {
    private When() {}

    static boolean lastWasDelay;

    static final Map<String, Integer> NUM = new HashMap<>();
    static {
        String[][] t = {
                {"1", "واحد", "واحده", "وحده", "وحدا", "حده"},
                {"2", "اتنين", "اثنين", "ثنين", "زوز", "اثنان", "اتنان"},
                {"3", "تلاته", "ثلاثه", "تلات", "ثلاث", "تلاتت"},
                {"4", "اربعه", "اربع", "ربعه"},
                {"5", "خمسه", "خمس"},
                {"6", "سته", "ست", "سته"},
                {"7", "سبعه", "سبع"},
                {"8", "تمانيه", "ثمانيه", "تمنيه", "ثمنيه", "تمان", "ثمان", "تمنه"},
                {"9", "تسعه", "تسع"},
                {"10", "عشره", "عشر"},
                {"11", "حداش", "احداش", "حدعش", "احدعش", "حداشر"},
                {"12", "طناش", "اطناش", "اثناعش", "اتناعش", "اتنعش", "طناشر"},
                {"15", "خمستاش", "خمسطاش", "خمسطعش"},
                {"20", "عشرين"},
                {"25", "خمسه وعشرين"},
                {"30", "تلاتين", "ثلاثين"},
                {"40", "اربعين", "ربعين"},
                {"45", "خمسه واربعين"},
                {"50", "خمسين"},
        };
        for (String[] r : t) for (int i = 1; i < r.length; i++) NUM.put(r[i], Integer.parseInt(r[0]));
    }

    static Integer num(String w) {
        if (w == null) return null;
        if (w.matches("[0-9]{1,3}")) return Integer.parseInt(w);
        Integer v = NUM.get(w);
        if (v != null) return v;
        if (w.startsWith("و") && NUM.containsKey(w.substring(1))) return NUM.get(w.substring(1));
        return null;
    }

    private static boolean isUnit(String w) {
        return w.matches("(ساعه|الساعه|ساعتين|ساعات|سوايع|دقيقه|دقيقتين|دقايق|دقائق|دقيقة|نص|ربع|ثلث|شويه|شوي|يوم|يومين|ايام|اسبوع|جمعه|بكره|بشويه)");
    }

    private static boolean isPeriod(String w) {
        return w.matches("(الصبح|صباحا|الصباح|الفجر|بدري|الظهر|الضهر|العصر|العشيه|عشيه|المغرب|العشا|العشاء|الليله|بالليل|الليل|نص|بالصبح|بالعشيه|الصبحيه)");
    }

    private static boolean isDay(String w) {
        return w.matches("(بكره|غدوه|باكر|بكرا|اليوم|السبت|الاحد|الاتنين|الاثنين|الثلاثاء|التلات|الثلاث|الاربعاء|الاربع|الخميس|الجمعه)");
    }

    /** أول كلمة يبدا منها وصف الوقت، أو -1. */
    static int findStart(List<String> nw, int from) {
        for (int i = Math.max(0, from); i < nw.size(); i++) {
            String w = nw.get(i), nx = i + 1 < nw.size() ? nw.get(i + 1) : "";
            if (w.equals("بعد") && (isUnit(nx) || num(nx) != null || isPeriod(nx) || nx.equals("صلاه") || nx.equals("بكره") || nx.equals("الصلاه"))) return i;
            if ((w.equals("الساعه") || w.equals("ساعه")) && (num(nx) != null || nx.matches("[0-9]{1,2}:[0-9]{2}"))) return i;
            if ((w.equals("علي") || w.equals("ع") || w.equals("عند")) && (num(nx) != null || nx.matches("[0-9]{1,2}:[0-9]{2}") || nx.equals("الساعه") || isPeriod(nx))) return i;
            if (isDay(w) && i > from) return i;
            if (isDay(w) && i == from) return i;
            if (isPeriod(w) && !w.equals("نص") && !w.equals("بدري")) return i;
            if (w.equals("نص") && nx.equals("الليل")) return i;
            if (w.matches("[0-9]{1,2}:[0-9]{2}")) return i;
            if (w.equals("كل") && (isUnit(nx) || isDay(nx))) return -1;
        }
        return -1;
    }

    /** آخر كلمة من وصف الوقت (حصرية). */
    static int end(List<String> nw, int start) {
        int i = start;
        while (i < nw.size()) {
            String w = nw.get(i);
            if (w.equals("بعد") || w.equals("الساعه") || w.equals("ساعه") || w.equals("علي") || w.equals("ع") || w.equals("عند") || w.equals("الا")
                    || w.equals("و") || w.equals("ونص") || w.equals("وربع") || w.equals("وثلث") || w.equals("صلاه") || w.equals("الصلاه")
                    || isUnit(w) || isPeriod(w) || isDay(w) || num(w) != null || w.matches("[0-9]{1,2}:[0-9]{2}")
                    || w.equals("الليل") || w.equals("في") || w.equals("دقايق") || w.equals("بالضبط") || w.equals("تقريبا")) {
                i++;
            } else break;
        }
        return i;
    }

    /** يحسب الوقت من الكلمات، أو null لو ما فيش وقت. */
    static Calendar parse(List<String> nw, long nowMs, boolean alarm) {
        lastWasDelay = false;
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMs);
        int start = findStart(nw, 0);
        if (start < 0) return null;
        int stop = end(nw, start);
        List<String> w = nw.subList(start, stop);

        // --- «بعد …» مدة
        if (!w.isEmpty() && w.get(0).equals("بعد") && w.size() > 1 && !(isPeriod(w.get(1)) && !w.get(1).equals("نص")) && !w.get(1).equals("صلاه") && !w.get(1).equals("الصلاه")
                && !w.get(1).equals("بكره") && !isDay(w.get(1))) {
            int mins = 0;
            for (int i = 1; i < w.size(); i++) {
                String a = w.get(i), b = i + 1 < w.size() ? w.get(i + 1) : "";
                Integer n = num(a);
                if (a.equals("ساعه") || a.equals("الساعه")) mins += 60;
                else if (a.equals("ساعتين")) mins += 120;
                else if (a.equals("نص") || a.equals("ونص")) mins += (b.equals("ساعه") ? 30 : (mins >= 60 || i > 1 ? 30 : 30)) - (b.equals("ساعه") ? 0 : 0);
                else if (a.equals("ربع") || a.equals("وربع")) mins += 15;
                else if (a.equals("ثلث") || a.equals("وثلث")) mins += 20;
                else if (a.equals("شويه") || a.equals("شوي") || a.equals("بشويه")) mins += 10;
                else if (a.equals("دقيقه") || a.equals("دقيقة")) mins += (i > 1 && num(w.get(i - 1)) != null) ? 0 : 1;
                else if (a.equals("دقيقتين")) mins += 2;
                else if (a.equals("يوم")) mins += (i > 1 && num(w.get(i - 1)) != null) ? 0 : 1440;
                else if (a.equals("يومين")) mins += 2880;
                else if (a.equals("اسبوع") || a.equals("جمعه")) mins += 7 * 1440;
                else if (n != null) {
                    if (b.startsWith("ساع") || b.equals("سوايع")) { mins += n * 60; i++; }
                    else if (b.startsWith("دقي") || b.startsWith("دقا")) { mins += n; i++; }
                    else if (b.startsWith("يوم") || b.equals("ايام")) { mins += n * 1440; i++; }
                    else mins += n; // «بعد عشرة» = دقايق
                }
                // «ساعه» بعد «نص» تنحسب مع النص فقط
                if ((a.equals("نص") || a.equals("ربع") || a.equals("ثلث")) && b.equals("ساعه")) i++;
            }
            if (mins <= 0) return null;
            Calendar c = (Calendar) now.clone();
            c.add(Calendar.MINUTE, mins);
            c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
            lastWasDelay = true;
            return c;
        }

        // --- يوم + ساعة + فترة
        int dayOffset = -1;
        int weekday = -1;
        Integer hour = null; int minute = 0;
        String period = null;
        for (int i = 0; i < w.size(); i++) {
            String a = w.get(i), b = i + 1 < w.size() ? w.get(i + 1) : "";
            switch (a) {
                case "اليوم": dayOffset = 0; continue;
                case "بكره": case "غدوه": case "باكر": case "بكرا":
                    dayOffset = (i > 0 && w.get(i - 1).equals("بعد")) ? 2 : 1; continue;
                case "السبت": weekday = Calendar.SATURDAY; continue;
                case "الاحد": weekday = Calendar.SUNDAY; continue;
                case "الاتنين": case "الاثنين": weekday = Calendar.MONDAY; continue;
                case "الثلاثاء": case "التلات": case "الثلاث": weekday = Calendar.TUESDAY; continue;
                case "الاربعاء": case "الاربع": weekday = Calendar.WEDNESDAY; continue;
                case "الخميس": weekday = Calendar.THURSDAY; continue;
                case "الجمعه": if (i > 0 && w.get(i - 1).matches("بعد|اسبوع")) continue; weekday = Calendar.FRIDAY; continue;
                default: break;
            }
            if (isPeriod(a)) {
                if (a.equals("نص") && b.equals("الليل")) { period = "نص الليل"; i++; continue; }
                if (a.equals("نص")) { if (hour != null) minute = 30; continue; }
                if (a.equals("بدري")) { if (period == null) period = "بدري"; else period = period + " بدري"; continue; }
                period = a.replace("بال", "ال");
                continue;
            }
            if (a.equals("ونص")) { minute = 30; continue; }
            if (a.equals("وربع")) { minute = 15; continue; }
            if (a.equals("وثلث")) { minute = 20; continue; }
            if (a.equals("الا") && b.equals("ربع")) { minute = -15; i++; continue; }
            if (a.equals("الا") && b.equals("ثلث")) { minute = -20; i++; continue; }
            if (a.equals("الا") && b.equals("خمسه")) { minute = -5; i++; continue; }
            if (a.equals("الا") && b.equals("عشره")) { minute = -10; i++; continue; }
            if (a.equals("و") && (b.equals("نص") || b.equals("ربع") || b.equals("ثلث"))) {
                minute = b.equals("نص") ? 30 : b.equals("ربع") ? 15 : 20; i++; continue;
            }
            if (a.matches("[0-9]{1,2}:[0-9]{2}")) {
                String[] p = a.split(":");
                hour = Integer.parseInt(p[0]); minute = Integer.parseInt(p[1]); continue;
            }
            Integer n = num(a);
            if (n != null) {
                if (hour == null && n >= 0 && n <= 24) hour = n;
                else if (hour != null && n < 60 && (i > 0 && (w.get(i - 1).equals("و") || a.startsWith("و")))) {
                    minute = n;
                    if (b.startsWith("دقي") || b.startsWith("دقا")) i++;
                }
            }
        }
        if (hour == null && period == null && dayOffset < 0 && weekday < 0) return null;

        if (hour == null) {
            if (period == null) { hour = alarm ? 7 : 9; }
            else switch (period) {
                case "الفجر": hour = 5; break;
                case "بدري": case "الصبح بدري": hour = 6; break;
                case "الصبح": case "صباحا": case "الصباح": case "الصبحيه": hour = alarm ? 7 : 8; break;
                case "الظهر": case "الضهر": hour = 13; break;
                case "العصر": hour = 16; break;
                case "العشيه": case "عشيه": hour = 17; break;
                case "المغرب": hour = 18; break;
                case "العشا": case "العشاء": hour = 20; break;
                case "الليله": case "الليل": hour = 21; break;
                case "نص الليل": hour = 0; break;
                default: hour = 9;
            }
            if (minute < 0) minute = 0;
        } else if (period != null) {
            boolean pm = period.matches("(الظهر|الضهر|العصر|العشيه|عشيه|المغرب|العشا|العشاء|الليله|الليل)");
            if (pm && hour < 12) {
                if (period.matches("(الظهر|الضهر)") && hour >= 11) { /* 11 و12 الظهر */ if (hour == 11) hour = 11; }
                else if (!(period.matches("(الليله|الليل)") && hour <= 3)) hour += 12;
            }
            if (period.matches("(الصبح|صباحا|الصباح|الفجر|بدري|الصبحيه).*") && hour == 12) hour = 0;
        }

        int h = hour, m = minute;
        if (m < 0) { h -= 1; m += 60; if (h < 0) h += 24; }

        Calendar c = (Calendar) now.clone();
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        c.set(Calendar.HOUR_OF_DAY, h % 24);
        c.set(Calendar.MINUTE, m);
        if (weekday > 0) {
            int diff = (weekday - c.get(Calendar.DAY_OF_WEEK) + 7) % 7;
            if (diff == 0 && !c.after(now)) diff = 7;
            c.add(Calendar.DAY_OF_YEAR, diff);
            return c;
        }
        if (dayOffset > 0) {
            c.add(Calendar.DAY_OF_YEAR, dayOffset);
            if (period == null && hour <= 12 && h < 7 && !alarm && h != 0) c.add(Calendar.HOUR_OF_DAY, 12);
            return c;
        }
        // «صحيني الساعة ستة» = الصبح.
        if (alarm && period == null && hour >= 1 && hour <= 11) {
            if (!c.after(now)) c.add(Calendar.DAY_OF_YEAR, 1);
            return c;
        }
        // بدون يوم: أقرب وقت جاي. ساعة بدون فترة (1–12) ممكن صبح أو عشية.
        if (period == null && hour >= 1 && hour <= 12) {
            Calendar am = (Calendar) c.clone(), pm = (Calendar) c.clone();
            am.set(Calendar.HOUR_OF_DAY, h % 12);
            pm.set(Calendar.HOUR_OF_DAY, (h % 12) + 12);
            if (!am.after(now)) am.add(Calendar.DAY_OF_YEAR, 1);
            if (!pm.after(now)) pm.add(Calendar.DAY_OF_YEAR, 1);
            return am.before(pm) ? am : pm;
        }
        if (!c.after(now)) c.add(Calendar.DAY_OF_YEAR, 1);
        return c;
    }
}
