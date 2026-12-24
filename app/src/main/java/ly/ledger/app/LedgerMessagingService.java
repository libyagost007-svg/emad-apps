package ly.ledger.app;

import android.content.Intent;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import org.json.JSONObject;

import java.util.Map;

/** Pushes from the notification server: calls ring like WhatsApp, chats show with a reply box, the rest as normal notifications. */
public class LedgerMessagingService extends FirebaseMessagingService {

    @Override public void onMessageReceived(@NonNull RemoteMessage m) {
        try { handle(m); } catch (Throwable t) { LedgerApplication.saveCrash(this, t); }
    }

    void handle(RemoteMessage m) {
        Map<String, String> d = m.getData();
        String type = d.get("type");
        String title = m.getNotification() != null && m.getNotification().getTitle() != null ? m.getNotification().getTitle() : d.get("title");
        String body = m.getNotification() != null && m.getNotification().getBody() != null ? m.getNotification().getBody() : d.get("body");
        if ("call".equals(type)) {
            incoming(m, d.get("callId"), d.get("mode"), first(d.get("callerName"), d.get("managerCallName"), d.get("callName")));
            return;
        }
        if ("call_end".equals(type) || "call_cancel".equals(type)) { RingService.stop(this, d.get("callId")); return; }
        if ("chat".equals(type)) {
            String acc = d.get("accountId");
            new Thread(() -> Chat.markDelivered(this, acc, d.get("messageId"))).start();
            if (MainActivity.isChatOpen(acc)) return;
            Notify.chat(this, acc, first(d.get("senderName"), title, "رسالة"), first(d.get("text"), body, ""));
            return;
        }
        if (MainActivity.isForeground() && "tx".equals(type) && body == null) return;
        Notify.simple(this, "tx".equals(type) ? Notify.CH_TX : Notify.CH_GENERAL, first(title, "دفتر الحسابات"), first(body, "لديك إشعار جديد"));
    }

    /**
     * A push can arrive late (no network, phone asleep). The clock alone does not decide, since the phone's clock may be wrong:
     * a push that looks late is checked against the call itself before anything rings.
     */
    private void incoming(RemoteMessage m, String id, String mode, String name) {
        if (id == null || id.isEmpty()) return;
        long late = m.getSentTime() > 0 ? System.currentTimeMillis() - m.getSentTime() : 0;
        String result = "ring";
        if (late > 10_000 || late < -10_000) {
            JSONObject call = null; boolean known = false;
            if (Session.has(this)) try { call = Session.get(this, "calls/" + id, 4000); known = true; } catch (Exception ignored) { }
            String st = call == null ? "missing" : call.optString("status");
            boolean ringing = "ringing".equals(st) || "preparing".equals(st);
            boolean old = late > 60_000 && (call == null || Math.abs(System.currentTimeMillis() - call.optLong("created", 0)) > 60_000);
            if (known ? !ringing || old : old) {
                boolean answered = "active".equals(st) || "declined".equals(st) || (call != null && call.has("answeredAt"));
                if (!answered) Notify.missed(this, id, name);
                RingLog.push(this, m, late, "late"); return;
            }
        }
        if (MainActivity.isForeground()) { MainActivity.offerCall(this, id, mode, name); result = "open"; }
        else result = RingService.start(this, id, mode, name);
        RingLog.push(this, m, late, result);
        if ("fallback".equals(result)) RingService.watchFallback(this, id, name);
    }

    /**
     * When the server adds a ready-made notification to the push, Firebase shows that notification itself while the app is closed
     * and never calls onMessageReceived. Calls must always reach our ringing, so that part is taken off first.
     */
    @Override public void handleIntent(Intent i) {
        try {
            android.os.Bundle x = i == null ? null : i.getExtras();
            if (x != null && ("call".equals(x.getString("type")) || "call_end".equals(x.getString("type")) || "call_cancel".equals(x.getString("type"))))
                for (String k : new java.util.ArrayList<>(x.keySet())) if (k.startsWith("gcm.n.") || k.startsWith("gcm.notification.")) i.removeExtra(k);
        } catch (Throwable ignored) { }
        super.handleIntent(i);
    }

    static String first(String... v) { for (String s : v) if (s != null && !s.isEmpty()) return s; return ""; }

    @Override public void onNewToken(@NonNull String token) {
        getSharedPreferences("ledger_fcm", MODE_PRIVATE).edit().putString("token", token).apply();
        MainActivity.tokenChanged(token);
        // The app is closed: register the new address ourselves, otherwise calls stop until he opens the app.
        if (Session.has(this)) new Thread(() -> { try { Session.registerPushToken(this, token); } catch (Exception ignored) { } }).start();
    }
}
