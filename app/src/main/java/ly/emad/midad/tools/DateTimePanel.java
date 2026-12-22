package ly.emad.midad.tools;

import android.content.Context;
import android.icu.util.IslamicCalendar;
import android.icu.util.ULocale;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Locale;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Date & time panel: today's Gregorian, Hijri (Umm al-Qura) and time in every format; tap inserts. */
final class DateTimePanel {
    private DateTimePanel() { }

    static final String[] MONTHS = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};
    static final String[] MONTHS_LEVANT = {"كانون الثاني", "شباط", "آذار", "نيسان", "أيار", "حزيران", "تموز", "آب", "أيلول", "تشرين الأول", "تشرين الثاني", "كانون الأول"};
    static final String[] DAYS = {"الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};
    static final String[] HIJRI = {"محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"};

    /** Format labels for the settings page (date_format 0–4, hijri_format 0–1, time_24). */
    static final String[] DATE_FORMAT_NAMES = {"يوم/شهر/سنة", "سنة-شهر-يوم", "اليوم واسم الشهر", "اليوم واسم الشهر (شامي)", "اسم اليوم والتاريخ"};

    static String greg(Context c, int fmt, Calendar cal) {
        int d = cal.get(Calendar.DAY_OF_MONTH), m = cal.get(Calendar.MONTH), y = cal.get(Calendar.YEAR);
        String s;
        switch (fmt) {
            case 1: s = String.format(Locale.ROOT, "%04d-%02d-%02d", y, m + 1, d); break;
            case 2: s = d + " " + MONTHS[m] + " " + y; break;
            case 3: s = d + " " + MONTHS_LEVANT[m] + " " + y; break;
            case 4: s = DAYS[cal.get(Calendar.DAY_OF_WEEK) - 1] + " " + d + " " + MONTHS[m] + " " + y; break;
            default: s = String.format(Locale.ROOT, "%02d/%02d/%04d", d, m + 1, y);
        }
        return digits(c, s);
    }

    static String hijri(Context c, int fmt) {
        IslamicCalendar ic = new IslamicCalendar(ULocale.ROOT);
        ic.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
        ic.setTimeInMillis(System.currentTimeMillis());
        int d = ic.get(IslamicCalendar.DAY_OF_MONTH), m = ic.get(IslamicCalendar.MONTH), y = ic.get(IslamicCalendar.YEAR);
        String s = fmt == 1 ? String.format(Locale.ROOT, "%02d/%02d/%04d هـ", d, m + 1, y) : d + " " + HIJRI[Math.max(0, Math.min(11, m))] + " " + y + " هـ";
        return digits(c, s);
    }

    static String time(Context c, boolean h24, Calendar cal) {
        int hh = cal.get(Calendar.HOUR_OF_DAY), mm = cal.get(Calendar.MINUTE);
        String s;
        if (h24) s = String.format(Locale.ROOT, "%02d:%02d", hh, mm);
        else { int h12 = hh % 12 == 0 ? 12 : hh % 12; s = String.format(Locale.ROOT, "%d:%02d %s", h12, mm, hh < 12 ? "ص" : "م"); }
        return digits(c, s);
    }

    static String digits(Context c, String s) {
        if (!Prefs.b(c, "date_ar_digits", false)) return s;
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) b.append(ch >= '0' && ch <= '9' ? (char) ('٠' + ch - '0') : ch);
        return b.toString();
    }

    static String stamp(Context c, char kind) {
        Calendar cal = Calendar.getInstance();
        switch (kind) {
            case 'h': return hijri(c, Prefs.i(c, "hijri_format", 0));
            case 't': return time(c, Prefs.b(c, "time_24", false), cal);
            default: return greg(c, Prefs.i(c, "date_format", 0), cal);
        }
    }

    static void open(Host h) {
        Context c = h.ctx();
        KTheme t = h.theme();
        Calendar cal = Calendar.getInstance();
        LinearLayout col = Ui.col(c);
        col.setPadding(Ui.px(c, 8), Ui.px(c, 2), Ui.px(c, 8), Ui.px(c, 8));
        int df = Prefs.i(c, "date_format", 0), hf = Prefs.i(c, "hijri_format", 0);
        boolean t24 = Prefs.b(c, "time_24", false);
        section(h, col, "التاريخ", new String[]{greg(c, 0, cal), greg(c, 1, cal), greg(c, 2, cal), greg(c, 3, cal), greg(c, 4, cal)}, df);
        section(h, col, "التاريخ الهجري", new String[]{hijri(c, 0), hijri(c, 1)}, hf);
        section(h, col, "الوقت", new String[]{time(c, false, cal), time(c, true, cal)}, t24 ? 1 : 0);
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        root.setContent(sv);
        h.showPanel(root, "التاريخ والوقت");
    }

    private static void section(Host h, LinearLayout col, String title, String[] values, int chosen) {
        Context c = h.ctx(); KTheme t = h.theme();
        TextView tt = Ui.text(c, t, title, 12.5f, Ui.sub(t), true);
        tt.setPadding(Ui.px(c, 6), Ui.px(c, 10), Ui.px(c, 6), Ui.px(c, 6));
        col.addView(tt);
        Flow f = new Flow(c, Ui.px(c, 6));
        for (int i = 0; i < values.length; i++) {
            String v = values[i];
            TextView ch = Ui.chip(h, v, false, x -> h.commit(v));
            ch.setTextSize(15);
            ch.setMinHeight(Ui.px(c, 38));
            if (i == chosen) ch.setTextColor(t.accent);
            ch.setLayoutParams(new android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, Ui.px(c, 38)));
            f.addView(ch);
        }
        col.addView(f);
    }
}
