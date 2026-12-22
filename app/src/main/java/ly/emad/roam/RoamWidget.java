package ly.emad.roam;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.RemoteViews;

/** ودجت زرّ التبديل على الشاشة الرئيسية: ضغطة تقفل وضغطة تفعّل، ولونه يتبع حالة الخط. */
public class RoamWidget extends AppWidgetProvider {
    static final String ACTION_TAP = "ly.emad.roam.WIDGET_TAP";
    static final String ACTION_REFRESH = "ly.emad.roam.WIDGET_REFRESH";
    static final String EXTRA_ID = "wid";

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) draw(c, m, id);
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle opts) {
        draw(c, m, id);
    }

    @Override public void onDeleted(Context c, int[] ids) {
        for (int id : ids) WidgetCfg.remove(c, id);
    }

    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction();
        if (ACTION_TAP.equals(a)) {
            int id = i.getIntExtra(EXTRA_ID, -1);
            if (id < 0) return;
            WidgetCfg w = WidgetCfg.load(c, id);
            String line = w.line != null ? w.line : Lines.target(c);
            Intent run = new Intent(c, ActionActivity.class)
                    .setAction("ly.emad.roam.RUN")
                    .putExtra("target", line)
                    .putExtra("op", GuardService.TOGGLE)
                    .putExtra("confirm", w.confirm)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            c.startActivity(run);
        } else if (ACTION_REFRESH.equals(a)) {
            refreshAll(c);
        }
    }

    /** تُستدعى بعد أي عملية قفل/تفعيل لإعادة تلوين كل الأزرار. */
    static void refreshAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        ComponentName cn = new ComponentName(c, RoamWidget.class);
        int[] ids = m.getAppWidgetIds(cn);
        if (ids == null) return;
        for (int id : ids) draw(c, m, id);
    }

    static boolean lineOn(Context c, WidgetCfg w) {
        String name = w.line != null ? w.line : Lines.target(c);
        if (name == null) return true;
        Lines.Line l = Lines.find(c, name);
        return l == null || l.on();
    }

    static void draw(Context c, AppWidgetManager m, int id) {
        WidgetCfg w = WidgetCfg.load(c, id);
        boolean on = lineOn(c, w);

        int wpx = 0, hpx = 0;
        try {
            Bundle o = m.getAppWidgetOptions(id);
            float d = c.getResources().getDisplayMetrics().density;
            int wdp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            int hdp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            if (wdp > 0) wpx = Math.round(wdp * d);
            if (hdp > 0) hpx = Math.round(hdp * d);
        } catch (Throwable ignored) { }

        Bitmap bm = WidgetRender.render(c, w, on, wpx, hpx);
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget);
        rv.setImageViewBitmap(R.id.widget_img, bm);
        rv.setContentDescription(R.id.widget_img, (w.line != null ? w.line : "الخط") + " — " + (on ? "اضغط للقفل" : "اضغط للتفعيل"));

        Intent tap = new Intent(c, RoamWidget.class).setAction(ACTION_TAP).putExtra(EXTRA_ID, id);
        tap.setData(android.net.Uri.parse("roam://w/" + id));
        PendingIntent pi = PendingIntent.getBroadcast(c, id, tap,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        rv.setOnClickPendingIntent(R.id.widget_img, pi);
        m.updateAppWidget(id, rv);
    }
}
