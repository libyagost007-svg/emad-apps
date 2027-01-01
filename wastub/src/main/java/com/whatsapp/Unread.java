package com.whatsapp;
import android.app.PendingIntent; import android.appwidget.*; import android.content.*; import android.net.Uri; import android.widget.RemoteViews; import org.json.*;
public class Unread extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int i : ids) draw(c, m, i); }
    static RemoteViews row(Context c, JSONObject o) {
        RemoteViews r = new RemoteViews(c.getPackageName(), R.layout.row);
        r.setTextViewText(R.id.name, o.optString("g")); r.setTextViewText(R.id.time, o.optString("h")); r.setTextViewText(R.id.text, Data.body(o));
        r.setOnClickFillInIntent(R.id.row, new Intent().putExtra("i", 1));
        return r;
    }
    static void draw(Context c, AppWidgetManager m, int id) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.unread);
        JSONArray a = Data.all(c);
        v.setTextViewText(R.id.head, a.length() + " رسالة غير مقروءة");
        if (Data.p(c).getBoolean("items", false)) {
            RemoteViews.RemoteCollectionItems.Builder b = new RemoteViews.RemoteCollectionItems.Builder();
            for (int i = 0; i < a.length() && i < 100; i++) b.addItem(i, row(c, a.optJSONObject(i)));
            v.setRemoteAdapter(R.id.list, b.setViewTypeCount(1).build());
        } else {
            Intent s = new Intent(c, Rows.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            s.setData(Uri.parse(s.toUri(Intent.URI_INTENT_SCHEME)));
            v.setRemoteAdapter(R.id.list, s);
        }
        v.setPendingIntentTemplate(R.id.list, PendingIntent.getBroadcast(c, 0, new Intent(c, Clicked.class), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        m.updateAppWidget(id, v);
    }
}
