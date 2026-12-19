package ly.emad.miqat;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.widget.RemoteViews;

/**
 * أداة الساعة. لا تحتوي أي مؤقت أو خدمة أو منبّه داخلي: تُرسم مرة عند الإضافة أو تغيير الحجم أو الإعدادات،
 * ثم يحرّك النظام العقارب والأرقام بنفسه.
 */
public class ClockWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) update(c, m, id);
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
        update(c, m, id);
    }

    @Override public void onDeleted(Context c, int[] ids) {
        for (int id : ids) Cfg.delete(c, "w" + id);
    }

    /** يعيد نسبة الحجم التي قُبلت (1 = الحجم الكامل) أو -1 عند الفشل. */
    static float update(Context c, AppWidgetManager m, int id) {
        Cfg cfg = Cfg.forWidget(c, id);
        if (!Cfg.has(c, "w" + id)) {
            cfg.save(c, "w" + id);
            Cfg.delete(c, "pending");
        }
        int[] dp = Clock.sizeDp(m, id);
        float scale = 1f;
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                RemoteViews rv = Clock.build(c, cfg, dp[0], dp[1], scale, Tap.pending(c, cfg, id));
                m.updateAppWidget(id, rv);
                return scale;
            } catch (RuntimeException e) {
                scale *= 0.7f; // صورة أصغر إن رفض النظام الحجم
            }
        }
        return -1f;
    }

    static int[] ids(Context c) {
        try { return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, ClockWidget.class)); }
        catch (RuntimeException e) { return new int[0]; }
    }
}
