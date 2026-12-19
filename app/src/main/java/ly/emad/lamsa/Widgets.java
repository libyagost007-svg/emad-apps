package ly.emad.lamsa;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** الأساس المشترك بين أداة الواي فاي وأداة البلوتوث. */
abstract class Widgets extends AppWidgetProvider {
    abstract int kind();

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) update(c, m, kind(), id);
        WatchService.ensure(c);
    }

    @Override public void onDeleted(Context c, int[] ids) {
        for (int id : ids) Cfg.delete(c, id);
    }

    @Override public void onEnabled(Context c) { WatchService.ensure(c); }

    static Class<?> cls(int kind) { return kind == Cfg.WIFI ? WifiWidget.class : BtWidget.class; }

    static int kindOf(Context c, int id) {
        try {
            android.appwidget.AppWidgetProviderInfo i = AppWidgetManager.getInstance(c).getAppWidgetInfo(id);
            if (i != null && i.provider.getClassName().endsWith("BtWidget")) return Cfg.BT;
        } catch (RuntimeException ignored) { }
        return Cfg.WIFI;
    }

    static void update(Context c, AppWidgetManager m, int kind, int id) {
        Cfg f = Cfg.load(c, kind, id);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setImageViewBitmap(R.id.img, Icons.render(c, kind, Radio.isOn(c, kind), f));
        v.setContentDescription(R.id.img, (kind == Cfg.WIFI ? "واي فاي" : "بلوتوث"));
        Intent i = new Intent(c, ToggleActivity.class)
                .putExtra(ToggleActivity.KIND, kind)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, kind * 100000 + id, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.img, pi);
        v.setOnClickPendingIntent(R.id.root, pi);
        try { m.updateAppWidget(id, v); } catch (RuntimeException ignored) { }
    }

    static int[] ids(Context c, int kind) {
        try { return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, cls(kind))); }
        catch (RuntimeException e) { return new int[0]; }
    }

    static void refresh(Context c, int kind) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (int id : ids(c, kind)) update(c, m, kind, id);
    }

    static void refreshAll(Context c) { refresh(c, Cfg.WIFI); refresh(c, Cfg.BT); }

    static boolean any(Context c) { return ids(c, Cfg.WIFI).length + ids(c, Cfg.BT).length > 0; }
}
