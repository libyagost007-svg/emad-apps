package com.whatsapp;
import android.content.*; import android.graphics.Typeface; import android.text.*; import android.text.style.StyleSpan; import org.json.*;
/** الرسائل المخترعة: أحدثها أول. */
final class Data {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("d", 0); }
    static JSONArray all(Context c) { try { return new JSONArray(p(c).getString("m", "[]")); } catch (JSONException e) { return new JSONArray(); } }
    static CharSequence body(JSONObject o) {
        String s = o.optString("s"); String t = o.optString("t");
        if (s.isEmpty()) return t;
        SpannableStringBuilder b = new SpannableStringBuilder(s + ": ");
        b.setSpan(new StyleSpan(Typeface.BOLD), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return b.append(t);
    }
}
