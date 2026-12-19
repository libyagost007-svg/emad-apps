package ly.emad.miqat;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

/** يبني شكل الساعة على الشاشة الرئيسية. العقارب والأرقام يحركها النظام نفسه دون أي تحديث من التطبيق. */
final class Clock {
    private Clock() { }

    static final int MAX_PX = 720;

    /** العرض والارتفاع الحقيقيان للأداة بوحدة dp (الوضع العمودي). */
    static int[] sizeDp(AppWidgetManager m, int id) {
        int w = 0, h = 0;
        try {
            Bundle o = m.getAppWidgetOptions(id);
            w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        } catch (RuntimeException ignored) { }
        if (w <= 0) w = 180;
        if (h <= 0) h = 180;
        return new int[]{w, h};
    }

    static int analogPx(Context c, Cfg cfg, int wDp, int hDp, float scale) {
        float d = c.getResources().getDisplayMetrics().density;
        int px = Math.round(Math.min(wDp, hDp) * d * cfg.size / 100f * scale);
        return Math.max(96, Math.min(MAX_PX, px));
    }

    static RemoteViews build(Context c, Cfg cfg, int wDp, int hDp, float scale, PendingIntent tap) {
        RemoteViews rv = cfg.f().analog ? analog(c, cfg, wDp, hDp, scale) : digital(c, cfg, wDp, hDp);
        if (tap != null) rv.setOnClickPendingIntent(R.id.root, tap);
        rv.setContentDescription(R.id.root, "ساعة " + cfg.f().name);
        return rv;
    }

    private static RemoteViews analog(Context c, Cfg cfg, int wDp, int hDp, float scale) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), cfg.seconds ? R.layout.w_analog_s : R.layout.w_analog);
        Dial.Art a = Dial.render(c, cfg, analogPx(c, cfg, wDp, hDp, scale));
        rv.setIcon(R.id.clock, "setDial", Icon.createWithBitmap(a.dial));
        rv.setIcon(R.id.clock, "setHourHand", Icon.createWithBitmap(a.hour));
        rv.setIcon(R.id.clock, "setMinuteHand", Icon.createWithBitmap(a.min));
        if (a.sec != null) rv.setIcon(R.id.clock, "setSecondHand", Icon.createWithBitmap(a.sec));
        return rv;
    }

    // ===================================================================================== الرقمية

    static int layoutOf(int face) {
        switch (face) {
            case Face.D_STANDBY: return R.layout.w_d_standby;
            case Face.D_STACK: return R.layout.w_d_stack;
            case Face.D_THIN: return R.layout.w_d_thin;
            case Face.D_GOLD: return R.layout.w_d_gold;
            case Face.D_MONO: return R.layout.w_d_mono;
            case Face.D_POSTER: return R.layout.w_d_poster;
            case Face.D_DAY: return R.layout.w_d_day;
            case Face.D_LOCK:
            default: return R.layout.w_d_lock;
        }
    }

    private static RemoteViews digital(Context c, Cfg cfg, int wDp, int hDp) {
        int face = cfg.face;
        RemoteViews rv = new RemoteViews(c.getPackageName(), layoutOf(face));
        int a = cfg.alpha * 255 / 100;
        int fg = Dial.withAlpha(cfg.fg, a), soft = Dial.withAlpha(cfg.fg, a * 80 / 100), acc = Dial.withAlpha(cfg.accent, a);

        // الخلفية
        if (cfg.shape == Face.SH_NONE || cfg.bgA == 0) rv.setViewVisibility(R.id.bg, View.GONE);
        else {
            rv.setViewVisibility(R.id.bg, View.VISIBLE);
            rv.setImageViewResource(R.id.bg, cfg.shape == Face.SH_CIRCLE ? R.drawable.sh_oval
                    : cfg.shape == Face.SH_SQUIRCLE ? R.drawable.sh_round_l : R.drawable.sh_round_s);
            rv.setInt(R.id.bg, "setColorFilter", cfg.bg | 0xFF000000);
            rv.setInt(R.id.bg, "setImageAlpha", cfg.bgA * 255 / 100);
        }

        boolean sec = cfg.seconds && face != Face.D_THIN;
        String h12 = sec ? "h:mm:ss" : "h:mm", h24 = sec ? "HH:mm:ss" : "HH:mm";
        if (face == Face.D_MONO) { h12 = cfg.seconds ? "hh:mm:ss" : "hh:mm"; }
        time(rv, R.id.t_time, cfg.hour, h12, h24);

        float base = wDp * cfg.size / 100f;
        float[] lines; // مجموع ارتفاعات الأسطر نسبةً إلى base لضبط الحجم على الارتفاع
        switch (face) {
            case Face.D_STANDBY: lines = new float[]{0.36f, cfg.date ? 0.09f : 0}; break;
            case Face.D_STACK: lines = new float[]{cfg.date ? 0.075f : 0, 0.4f, 0.4f}; break;
            case Face.D_THIN: lines = new float[]{0.32f, cfg.date ? 0.075f : 0}; break;
            case Face.D_GOLD: lines = new float[]{0.04f, 0.27f, cfg.date ? 0.075f : 0, 0.04f}; break;
            case Face.D_MONO: lines = new float[]{0.06f, cfg.seconds ? 0.15f : 0.2f, cfg.date ? 0.065f : 0}; break;
            case Face.D_POSTER: lines = new float[]{0.5f, cfg.date ? 0.075f : 0}; break;
            case Face.D_DAY: lines = new float[]{0.15f, cfg.date ? 0.07f : 0, 0.12f}; break;
            default: lines = new float[]{cfg.date ? 0.075f : 0, 0.3f}; break;
        }
        float sum = 0;
        for (float l : lines) sum += l * 1.18f;
        float avail = hDp * cfg.size / 100f * 0.86f;
        if (sum * base > avail) base = avail / sum;
        // العرض المتاح: لا يُقص الوقت أبدًا مهما كبر الحجم أو ظهرت الثواني
        float wAvail = Math.max(30f, wDp * cfg.size / 100f - 14f);
        // عرض الوقت بوحدة em: أرقام + نقطتان
        float colon = face == Face.D_MONO ? digit(face) : 0.32f; // في الخط أحادي العرض النقطتان بعرض رقم
        float units = sec ? 6 * digit(face) + 2 * colon : 4 * digit(face) + colon;
        if (face == Face.D_THIN && cfg.seconds) units += 2 * digit(face) * 0.34f;
        float timeCap = wAvail / units;
        dateCap = wAvail / (fmtLen(face) * 0.52f);

        rv.setTextColor(R.id.t_time, face == Face.D_STANDBY || face == Face.D_GOLD || face == Face.D_MONO ? acc : fg);
        rv.setViewVisibility(R.id.t_date, cfg.date ? View.VISIBLE : View.GONE);
        rv.setTextColor(R.id.t_date, soft);

        switch (face) {
            case Face.D_STANDBY:
                size(rv, R.id.t_time, Math.min(base * 0.36f, timeCap));
                date(rv, "EEEE d MMMM", base * 0.08f);
                rv.setTextColor(R.id.t_date, Dial.withAlpha(cfg.accent, a * 75 / 100));
                break;
            case Face.D_STACK:
                time(rv, R.id.t_hour, cfg.hour, "hh", "HH");
                rv.setCharSequence(R.id.t_min, "setFormat12Hour", "mm");
                rv.setCharSequence(R.id.t_min, "setFormat24Hour", "mm");
                float hm = Math.min(base * 0.4f, wAvail / (2 * 0.64f));
                size(rv, R.id.t_hour, hm);
                size(rv, R.id.t_min, hm);
                rv.setTextColor(R.id.t_hour, fg);
                rv.setTextColor(R.id.t_min, acc);
                date(rv, "EEE، d MMMM", base * 0.07f);
                rv.setViewVisibility(R.id.t_time, View.GONE);
                break;
            case Face.D_THIN:
                float tt = Math.min(base * 0.32f, timeCap);
                size(rv, R.id.t_time, tt);
                rv.setViewVisibility(R.id.t_sec, cfg.seconds ? View.VISIBLE : View.GONE);
                rv.setCharSequence(R.id.t_sec, "setFormat12Hour", "ss");
                rv.setCharSequence(R.id.t_sec, "setFormat24Hour", "ss");
                size(rv, R.id.t_sec, tt * 0.32f);
                rv.setTextColor(R.id.t_sec, acc);
                date(rv, "EEEE، d MMMM", base * 0.07f);
                break;
            case Face.D_GOLD:
                size(rv, R.id.t_time, Math.min(base * 0.27f, timeCap));
                date(rv, "EEEE  •  d MMMM", base * 0.07f);
                rv.setTextColor(R.id.t_date, fg);
                rv.setInt(R.id.l1, "setColorFilter", acc);
                rv.setInt(R.id.l2, "setColorFilter", acc);
                break;
            case Face.D_MONO:
                size(rv, R.id.t_time, Math.min(base * 0.2f, timeCap));
                size(rv, R.id.t_label, base * 0.055f);
                rv.setTextColor(R.id.t_label, Dial.withAlpha(cfg.accent, a * 60 / 100));
                date(rv, "yyyy-MM-dd  EEE", base * 0.06f);
                break;
            case Face.D_POSTER:
                size(rv, R.id.t_time, Math.min(base * 0.38f, timeCap));
                date(rv, "EEEE d MMMM", base * 0.065f);
                rv.setTextColor(R.id.t_date, acc);
                break;
            case Face.D_DAY:
                rv.setCharSequence(R.id.t_day, "setFormat12Hour", "EEEE");
                rv.setCharSequence(R.id.t_day, "setFormat24Hour", "EEEE");
                size(rv, R.id.t_day, Math.min(base * 0.15f, wAvail / 5.2f));
                rv.setTextColor(R.id.t_day, acc);
                date(rv, "d MMMM yyyy", base * 0.07f);
                size(rv, R.id.t_time, Math.min(base * 0.12f, timeCap));
                break;
            case Face.D_LOCK:
            default:
                size(rv, R.id.t_time, Math.min(base * 0.3f, timeCap));
                date(rv, "EEEE، d MMMM", base * 0.072f);
                break;
        }
        return rv;
    }

    /** أطول تاريخ متوقع بعدد الأحرف لكل واجهة. */
    private static float fmtLen(int face) {
        switch (face) {
            case Face.D_MONO: return 16f;
            case Face.D_GOLD: return 25f;
            case Face.D_STACK: return 16f;
            case Face.D_DAY: return 18f;
            default: return 22f;
        }
    }

    /** متوسط عرض الرقم في كل خط بوحدة em. */
    private static float digit(int face) {
        switch (face) {
            case Face.D_POSTER: return 0.47f;
            case Face.D_THIN: return 0.52f;
            case Face.D_GOLD: return 0.55f;
            case Face.D_MONO: return 0.62f;
            case Face.D_STANDBY: return 0.64f;
            case Face.D_DAY: return 0.55f;
            default: return 0.6f;
        }
    }

    private static void time(RemoteViews rv, int id, int hour, String f12, String f24) {
        String a = hour == Cfg.H_24 ? f24 : f12, b = hour == Cfg.H_12 ? f12 : f24;
        rv.setCharSequence(id, "setFormat12Hour", a);
        rv.setCharSequence(id, "setFormat24Hour", b);
    }

    private static float dateCap = 999f;

    private static void date(RemoteViews rv, String fmt, float sizeDp) {
        rv.setCharSequence(R.id.t_date, "setFormat12Hour", fmt);
        rv.setCharSequence(R.id.t_date, "setFormat24Hour", fmt);
        size(rv, R.id.t_date, Math.min(sizeDp, dateCap));
    }

    private static void size(RemoteViews rv, int id, float dp) {
        rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, Math.max(6f, dp));
    }
}
