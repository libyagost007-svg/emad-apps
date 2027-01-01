package com.whatsapp;
import android.content.*; import android.widget.*; import org.json.*;
public class Rows extends RemoteViewsService {
    @Override public RemoteViewsFactory onGetViewFactory(Intent i) {
        final Context c = getApplicationContext();
        return new RemoteViewsFactory() {
            JSONArray a = new JSONArray();
            public void onCreate() { }
            public void onDataSetChanged() { a = Data.all(c); }
            public void onDestroy() { }
            public int getCount() { return Data.shown(c, a.length()); }
            public RemoteViews getViewAt(int i) { return i < a.length() ? Unread.row(c, a.optJSONObject(i)) : null; }
            public RemoteViews getLoadingView() { return null; }
            public int getViewTypeCount() { return 1; }
            public long getItemId(int i) { return i; }
            public boolean hasStableIds() { return true; }
        };
    }
}
