package com.whatsapp;
import android.content.*; import android.graphics.Typeface; import android.text.*; import android.text.style.StyleSpan; import org.json.*;
/** الرسائل المخترعة: أحدثها أول. الشكل مثل أداة واتساب: الغرفة، الوقت، ثم «~ المرسل: » بخط عريض والنص. */
final class Data {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("d", 0); }
    static JSONArray all(Context c) { try { return new JSONArray(p(c).getString("m", "[]")); } catch (JSONException e) { return new JSONArray(); } }
    /** كم صف تعطيه القائمة، ولو كان العدد فوق أكبر. */
    static int shown(Context c, int n) { return Math.min(n, p(c).getInt("cap", 100000)); }
    static CharSequence body(Context c, JSONObject o) {
        String s = o.optString("s"); String t = o.optString("t"); int cut = p(c).getInt("cut", 0);
        if (cut > 0 && t.length() > cut) t = t.substring(0, cut) + "…";
        if (s.isEmpty()) return t;
        SpannableStringBuilder b = new SpannableStringBuilder(s + ": ");
        if (!p(c).getBoolean("plain", false)) b.setSpan(new StyleSpan(Typeface.BOLD), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return b.append(t);
    }
}
