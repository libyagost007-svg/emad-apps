package ly.emad.darb;

import android.content.Context;
import android.net.*;
import android.os.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

/** The one connection to the service. Open only while the app is on the screen or a ride needs it; closed otherwise. */
final class Link {
    interface Eye { void up(boolean u); void wire(String m); }
    private static Link one;
    static Link get(Context c) { if (one == null) one = new Link(c.getApplicationContext()); return one; }

    final Context c; private final Handler h = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).build();
    Eye eye; boolean seen, work, up; private String url = "", tok = ""; private WebSocket ws; private int gen, tries; private long last;

    private Link(Context c) {
        this.c = c; android.content.SharedPreferences p = c.getSharedPreferences("darb", 0); url = p.getString("url", ""); tok = p.getString("tok", "");
        c.getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) { h.post(() -> { if (!up && want()) { tries = 0; open(); } }); }
            @Override public void onLost(Network n) { h.post(() -> { if (up) beat(true); }); }
        });
    }

    boolean want() { return (seen || work) && !url.isEmpty(); }

    void set(String u, String t) { url = u; tok = t; c.getSharedPreferences("darb", 0).edit().putString("url", u).putString("tok", t).apply(); tries = 0; if (want()) open(); else close(); }

    /** the screen came or went, or the work started or ended */
    void state(boolean seen, boolean work) { this.seen = seen; this.work = work; if (!want()) close(); else if (ws == null) { tries = 0; open(); } else if (seen) beat(true); }

    private void close() { gen++; h.removeCallbacksAndMessages(null); WebSocket w = ws; ws = null; if (w != null) w.close(1000, null); down(); }
    private void down() { if (up) { up = false; if (eye != null) eye.up(false); } }

    private void open() {
        WebSocket old = ws; final int g = ++gen; h.removeCallbacksAndMessages(null); if (old != null) old.cancel(); down(); Request.Builder r;
        try { r = new Request.Builder().url(url); } catch (IllegalArgumentException x) { ws = null; return; }
        if (!tok.isEmpty()) r.header("X-Darb-Token", tok);
        ws = http.newWebSocket(r.build(), new WebSocketListener() {
            @Override public void onOpen(WebSocket w, Response r) { h.post(() -> { if (g != gen) return; up = true; tries = 0; last = SystemClock.elapsedRealtime(); if (eye != null) eye.up(true); h.postDelayed(Link.this::tick, 50_000); }); }
            @Override public void onMessage(WebSocket w, String m) { h.post(() -> { if (g == gen) got(m); }); }
            @Override public void onClosing(WebSocket w, int code, String why) { w.close(1000, null); h.post(() -> { if (g == gen) again(); }); }
            @Override public void onFailure(WebSocket w, Throwable t, Response r) { h.post(() -> { if (g == gen) again(); }); }
        });
    }

    private void again() { ws = null; gen++; h.removeCallbacksAndMessages(null); down(); if (!want()) return; long[] w = {800, 2000, 5000, 12_000, 30_000, 60_000}; h.postDelayed(this::open, w[Math.min(tries++, seen ? 3 : 5)]); }
    private void tick() { beat(false); h.postDelayed(this::tick, 50_000); }

    /** a short word to the server; no answer in 12 seconds means the connection is dead even if the phone does not say so */
    void beat(boolean now) { if (!up) return; long t = SystemClock.elapsedRealtime(); if (!now && t - last < 40_000) return; ws.send("ping"); final int g = gen; h.postDelayed(() -> { if (g == gen && last < t) open(); }, 12_000); }

    boolean send(String s) { return up && ws != null && ws.send(s); }

    private void got(String m) {
        last = SystemClock.elapsedRealtime(); if (m.equals("pong")) return; if (eye != null) eye.wire(m);
        try {
            if (m.startsWith("{\"ev\":\"note\"")) { JSONObject n = new JSONObject(m).getJSONObject("n"); String k = n.optString("kind"); if (k.equals("call")) { Call.ring(c, n.optString("call"), n.optString("title"), n.optString("side")); return; } if (k.equals("callend")) { if (Call.id.equals(n.optString("call"))) Call.quiet(c); return; } if (seen) return; Notes.show(c, n.optString("kind"), n.optString("title"), n.optString("text"), n.optString("side")); }
            if (eye == null && m.startsWith("{\"ev\":\"view\"")) alone(new JSONObject(m).getJSONObject("v")); if (eye == null && m.startsWith("{\"ev\":\"out\"")) Work.mode(c, 0);
        } catch (JSONException ignored) { }
    }

    /** the screen is gone but the ride goes on: keep the right mode without it */
    private void alone(JSONObject v) { JSONObject t = v.optJSONObject("trip"), d = v.optJSONObject("d"); boolean on = d != null && d.optBoolean("online"), mine = t != null && "d".equals(t.optString("me")); int w = on ? mine ? 2 : 1 : t != null && !mine ? "open".equals(t.optString("st")) ? 4 : 3 : 0; Work.mode(c, w); if (Where.mode != 0) Where.set(c, !on ? 0 : !mine ? 1 : t.optBoolean("inter") ? 3 : 2); }
}
