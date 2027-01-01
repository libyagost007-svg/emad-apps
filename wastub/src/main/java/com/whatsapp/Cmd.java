package com.whatsapp;
import android.appwidget.*; import android.content.*; import org.json.*;
/** أوامر الاختبار: fill n, add g s t h, clear g, items on/off. ترجع في نتيجة البث: عدد الرسائل|عدد الضغطات. */
public class Cmd extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try {
            SharedPreferences p = Data.p(c); String op = String.valueOf(i.getStringExtra("op")); JSONArray a = Data.all(c);
            if (op.equals("fill")) { a = new JSONArray(); int n = Integer.parseInt(i.getStringExtra("n"));
                for (int k = 0; k < n; k++) a.put(new JSONObject().put("g", k % 3 == 2 ? "غرفة الاختبار الثانية" : "غرفة الاختبار الأولى").put("s", "~ مرسل " + k % 17).put("t", "رسالة مخترعة رقم " + k).put("h", (k / 60 % 12 + 1) + ":" + String.format(java.util.Locale.ENGLISH, "%02d", 59 - k % 60) + " م")); }
            if (op.equals("add")) { JSONArray b = new JSONArray(); String t = i.getStringExtra("t"); int rep = i.getIntExtra("rep", 1); StringBuilder s = new StringBuilder(); for (int k = 0; k < rep; k++) s.append(t);
                b.put(new JSONObject().put("g", i.getStringExtra("g")).put("s", i.hasExtra("s") ? i.getStringExtra("s") : "").put("t", s.toString()).put("h", i.getStringExtra("h"))); for (int k = 0; k < a.length(); k++) b.put(a.get(k)); a = b; }
            if (op.equals("clear")) a = new JSONArray();
            SharedPreferences.Editor e = p.edit().putString("m", a.toString());
            if (op.equals("items")) e.putBoolean("items", "1".equals(i.getStringExtra("n")));
            e.commit();
            AppWidgetManager m = AppWidgetManager.getInstance(c); int[] ids = m.getAppWidgetIds(new ComponentName(c, Unread.class));
            for (int id : ids) Unread.draw(c, m, id);
            if (!p.getBoolean("items", false)) m.notifyAppWidgetViewDataChanged(ids, R.id.list);
            setResult(1, a.length() + "|" + p.getInt("clicks", 0) + "|" + ids.length, null);
        } catch (Exception e) { setResult(2, e.toString(), null); }
    }
}
