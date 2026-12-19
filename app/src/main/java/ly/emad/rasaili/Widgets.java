package ly.emad.rasaili;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.List;

/** ويدجت آخر رمز تحقق، وويدجت المحادثات المفضلة. */
public final class Widgets {
    private Widgets() { }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (int id : m.getAppWidgetIds(new ComponentName(c, CodeWidget.class))) CodeWidget.draw(c, m, id);
        for (int id : m.getAppWidgetIds(new ComponentName(c, FavWidget.class))) FavWidget.draw(c, m, id);
    }

    public static class CodeWidget extends AppWidgetProvider {
        @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int id : ids) draw(c, m, id); }

        static void draw(Context c, AppWidgetManager m, int id) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_code);
            String code = Prefs.get(c).getString("last_code", null);
            long at = Prefs.get(c).getLong("last_code_at", 0);
            v.setTextViewText(R.id.w_code, code == null ? "— — —" : code);
            v.setTextViewText(R.id.w_from, code == null ? "لا يوجد رمز بعد" :
                    Prefs.get(c).getString("last_code_from", "") + " · " + DateUtils.getRelativeTimeSpanString(at));
            Intent i = new Intent(c, Receivers.Action.class).setAction("copy_last");
            v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getBroadcast(c, 4401, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            m.updateAppWidget(id, v);
        }
    }

    public static class FavWidget extends AppWidgetProvider {
        @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int id : ids) draw(c, m, id); }

        static final int[] ROWS = {R.id.w_f1, R.id.w_f2, R.id.w_f3, R.id.w_f4};
        static final int[] NAMES = {R.id.w_n1, R.id.w_n2, R.id.w_n3, R.id.w_n4};
        static final int[] SNIPS = {R.id.w_s1, R.id.w_s2, R.id.w_s3, R.id.w_s4};

        static void draw(Context c, AppWidgetManager m, int id) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_fav);
            List<Sms.Thread> favs = new ArrayList<>();
            try {
                for (Sms.Thread t : Sms.threads(c)) if (t.flags.favorite && !t.flags.hidden) favs.add(t);
            } catch (Exception ignored) { }
            v.setViewVisibility(R.id.w_empty, favs.isEmpty() ? View.VISIBLE : View.GONE);
            for (int k = 0; k < ROWS.length; k++) {
                if (k < favs.size()) {
                    Sms.Thread t = favs.get(k);
                    v.setViewVisibility(ROWS[k], View.VISIBLE);
                    v.setTextViewText(NAMES[k], t.name);
                    v.setTextViewText(SNIPS[k], t.flags.locked ? "محادثة مقفلة" : t.snippet);
                    Intent i = new Intent(c, ChatActivity.class).putExtra("thread", t.id).putExtra("address", t.address)
                            .setData(Uri.parse("rasaili://fav/" + t.id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    v.setOnClickPendingIntent(ROWS[k], PendingIntent.getActivity(c, (int) t.id, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
                } else v.setViewVisibility(ROWS[k], View.GONE);
            }
            v.setOnClickPendingIntent(R.id.w_title, PendingIntent.getActivity(c, 4402, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
            m.updateAppWidget(id, v);
        }
    }
}
