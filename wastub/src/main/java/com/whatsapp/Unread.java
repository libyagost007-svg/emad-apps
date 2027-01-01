package com.whatsapp;
import android.app.PendingIntent; import android.appwidget.*; import android.content.*; import android.net.Uri; import android.os.Bundle; import android.view.View; import android.widget.RemoteViews; import org.json.*;
/** مثل واتساب: المقاس الصغير عدد بلا قائمة، والخروج من الحساب يخفي القائمة. */
public class Unread extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { all(c, m, ids, true, true); }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { all(c, m, new int[]{id}, true, true); }
    static void all(Context c, AppWidgetManager m, int[] ids, boolean draw, boolean data) {
        if (Data.p(c).getBoolean("dead", false)) return;
        if (draw) for (int i : ids) draw(c, m, i);
        if (data && !Data.p(c).getBoolean("items", false)) m.notifyAppWidgetViewDataChanged(ids, R.id.list);
    }
    static RemoteViews row(Context c, JSONObject o) {
        RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.row);
        r.setTextViewText(R.id.name, o.optString("g")); r.setTextViewText(R.id.time, o.optString("h"));
        CharSequence b = Data.body(c, o);
        if (b.length() == 0) { r.setViewVisibility(R.id.text, View.GONE); r.setViewVisibility(R.id.icon, View.VISIBLE); } else r.setTextViewText(R.id.text, b);
        r.setOnClickFillInIntent(R.id.row, new Intent().putExtra("i", 1));
        return r;
    }
    static void draw(Context c, AppWidgetManager m, int id) {
        Bundle o = m.getAppWidgetOptions(id);
        boolean small = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) < 180 || o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) < 110;
        JSONArray a = Data.all(c);
        if (small || Data.p(c).getBoolean("out", false)) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.cam);
            v.setTextViewText(R.id.only, small ? String.valueOf(a.length()) : "سجّل الدخول");
            m.updateAppWidget(id, v); return;
        }
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.unread);
        v.setTextViewText(R.id.head, a.length() == 0 ? "لا توجد رسائل غير مقروءة" : a.length() + " رسالة غير مقروءة");
        if (Data.p(c).getBoolean("items", false)) {
            RemoteViews.RemoteCollectionItems.Builder b = new RemoteViews.RemoteCollectionItems.Builder();
            for (int i = 0; i < Data.shown(c, a.length()) && i < 100; i++) b.addItem(i, row(c, a.optJSONObject(i)));
            v.setRemoteAdapter(R.id.list, b.setViewTypeCount(1).build());
        } else {
            Intent s = new Intent(c, Rows.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            s.setData(Uri.parse(s.toUri(Intent.URI_INTENT_SCHEME)));
            v.setRemoteAdapter(R.id.list, s);
        }
        PendingIntent open = PendingIntent.getBroadcast(c, 0, new Intent(c, Clicked.class), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        v.setPendingIntentTemplate(R.id.list, open); v.setOnClickPendingIntent(R.id.head, open);
        m.updateAppWidget(id, v);
    }
}
