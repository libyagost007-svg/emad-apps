package ly.ledger.app;

import android.content.Context;

import org.json.JSONObject;

/** Chat messages written from outside the app (the reply box on the notification) and delivery ticks. */
public final class Chat {
    private Chat() {}

    static void sendFromNotification(Context c, String accountId, String text) throws Exception {
        String uid = Session.uid(c);
        JSONObject m = new JSONObject().put("from", uid).put("fromAdmin", Session.admin(c)).put("text", text)
                .put("ts", System.currentTimeMillis()).put("kind", "text").put("deliveredAt", JSONObject.NULL).put("readAt", JSONObject.NULL)
                .put("deleted", false).put("viaNotification", true);
        Session.add(c, "chats/" + accountId + "/messages", m);
        try { // push to the other side through the same notification server the app uses
            JSONObject p = new JSONObject().put("type", "chat").put("accountId", accountId).put("text", text)
                    .put("senderName", Session.name(c)).put("idToken", Session.token(c));
            Session.http("POST", MainActivity.NOTIFY_URL, "application/json", p.toString(), null);
        } catch (Exception ignored) { }
    }

    /** Second tick: the message reached this phone. */
    static void markDelivered(Context c, String accountId, String messageId) {
        if (accountId == null || messageId == null || !Session.has(c)) return;
        try { Session.patch(c, "chats/" + accountId + "/messages/" + messageId, new JSONObject().put("deliveredAt", System.currentTimeMillis())); }
        catch (Exception ignored) { }
    }
}
