package ly.ledger.app;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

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
            if (MainActivity.isForeground()) return;                 // the open app shows the call itself, no double ring
            RingService.start(this, d.get("callId"), d.get("mode"), first(d.get("callerName"), d.get("managerCallName"), d.get("callName")));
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

    static String first(String... v) { for (String s : v) if (s != null && !s.isEmpty()) return s; return ""; }

    @Override public void onNewToken(@NonNull String token) {
        getSharedPreferences("ledger_fcm", MODE_PRIVATE).edit().putString("token", token).apply();
        MainActivity.tokenChanged(token);
    }
}
