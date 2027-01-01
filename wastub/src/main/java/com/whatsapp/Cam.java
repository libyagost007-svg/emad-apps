package com.whatsapp;
import android.appwidget.*; import android.content.*; import android.widget.RemoteViews;
public class Cam extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { for (int i : ids) m.updateAppWidget(i, new RemoteViews(c.getPackageName(), R.layout.cam)); }
}
