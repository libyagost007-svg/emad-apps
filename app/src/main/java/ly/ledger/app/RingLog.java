package ly.ledger.app;

import android.content.Context;

import com.google.firebase.messaging.RemoteMessage;

import org.json.JSONObject;

/** Remembers how the last call push arrived (how late, with which priority, and whether it rang), for the readiness page. No names, no numbers. */
final class RingLog {
    private RingLog() {}

    static void push(Context c, RemoteMessage m, long lateMs, String result) {
        try {
            c.getSharedPreferences("ledger_ring", Context.MODE_PRIVATE).edit().putString("last", new JSONObject()
                    .put("at", System.currentTimeMillis()).put("late", Math.round(lateMs / 1000.0)).put("result", result)
                    .put("high", m.getPriority() == RemoteMessage.PRIORITY_HIGH).put("sentHigh", m.getOriginalPriority() == RemoteMessage.PRIORITY_HIGH).toString()).apply();
        } catch (Exception ignored) { }
    }

    static Object last(Context c) {
        try { String s = c.getSharedPreferences("ledger_ring", Context.MODE_PRIVATE).getString("last", null); return s == null ? JSONObject.NULL : new JSONObject(s); }
        catch (Exception e) { return JSONObject.NULL; }
    }
}
