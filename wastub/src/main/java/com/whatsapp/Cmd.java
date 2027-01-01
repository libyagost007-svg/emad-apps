package com.whatsapp;
import android.appwidget.*; import android.content.*; import org.json.*;
/**
 * أوامر الاختبار: fill n، add g s t h، del t (المرسل حذفها)، read t (قُرئت)، clear، set k v (items/out/dead/plain/cap/cut)، reset.
 * how: all (افتراضي)، data (ينبّه بالبيانات وحدها)، none (لا يخبر أحدًا). النتيجة: عدد الرسائل|الضغطات|الأدوات.
 */
public class Cmd extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try {
            SharedPreferences p = Data.p(c); String op = String.valueOf(i.getStringExtra("op")); JSONArray a = Data.all(c); SharedPreferences.Editor e = p.edit();
            if (op.equals("reset")) { a = new JSONArray(); e.clear().putInt("clicks", p.getInt("clicks", 0)); }
            if (op.equals("fill")) { a = new JSONArray(); int n = Integer.parseInt(i.getStringExtra("n"));
                for (int k = 0; k < n; k++) a.put(new JSONObject().put("g", k % 3 == 2 ? "غرفة الاختبار الثانية" : "غرفة الاختبار الأولى").put("s", "~ مرسل " + k % 17).put("t", "رسالة مخترعة رقم " + k)
                    .put("h", k < 600 ? (11 - k / 60) + ":" + String.format(java.util.Locale.ENGLISH, "%02d", 59 - k % 60) + (i.hasExtra("am") ? " ص" : " م") : k < 700 ? "أمس" : "20/12/2026")); }
            if (op.equals("add")) { JSONArray b = new JSONArray(); String t = i.getStringExtra("t"); int rep = i.getIntExtra("rep", 1); StringBuilder s = new StringBuilder(); for (int k = 0; k < rep; k++) s.append(t);
                b.put(new JSONObject().put("g", i.getStringExtra("g")).put("s", i.hasExtra("s") ? i.getStringExtra("s") : "").put("t", s.toString()).put("h", i.getStringExtra("h"))); for (int k = 0; k < a.length(); k++) b.put(a.get(k)); a = b; }
            if (op.equals("del")) for (int k = 0; k < a.length(); k++) if (a.getJSONObject(k).getString("t").equals(i.getStringExtra("t"))) a.getJSONObject(k).put("t", "تم حذف هذه الرسالة");
            if (op.equals("read")) { JSONArray b = new JSONArray(); for (int k = 0; k < a.length(); k++) if (!a.getJSONObject(k).getString("t").equals(i.getStringExtra("t"))) b.put(a.get(k)); a = b; }
            if (op.equals("clear")) a = new JSONArray();
            if (op.equals("set")) { String k = i.getStringExtra("k"), v = i.getStringExtra("v"); if (k.equals("cap") || k.equals("cut")) e.putInt(k, Integer.parseInt(v)); else e.putBoolean(k, v.equals("1")); }
            e.putString("m", a.toString()).commit();
            AppWidgetManager m = AppWidgetManager.getInstance(c); int[] ids = m.getAppWidgetIds(new ComponentName(c, Unread.class));
            String how = String.valueOf(i.getStringExtra("how"));
            if (!how.equals("none") && ids.length > 0) Unread.all(c, m, ids, !how.equals("data"), true);
            setResult(1, a.length() + "|" + p.getInt("clicks", 0) + "|" + ids.length, null);
        } catch (Exception e) { setResult(2, e.toString(), null); }
    }
}
