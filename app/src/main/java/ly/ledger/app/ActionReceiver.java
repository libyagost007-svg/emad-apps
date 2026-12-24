package ly.ledger.app;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.core.app.RemoteInput;

import org.json.JSONObject;

/** Buttons on notifications: Decline an incoming call, Hang up an ongoing call, Reply to a chat message. */
public class ActionReceiver extends BroadcastReceiver {
    public static final String DECLINE = "ly.ledger.DECLINE", HANG_UP = "ly.ledger.HANG_UP", CHAT_REPLY = "ly.ledger.CHAT_REPLY";
    public static final String APP_HANG_UP = "ly.ledger.APP_HANG_UP";

    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (DECLINE.equals(a)) {
            String id = i.getStringExtra(RingService.EXTRA_ID);
            RingService.stop(c, id);
            PendingResult pr = goAsync();
            new Thread(() -> {
                boolean sent = false;
                for (int i2 = 0; i2 < 3 && !sent; i2++) try { Session.patch(c, "calls/" + id, new JSONObject().put("status", "declined").put("endedAt", System.currentTimeMillis())); sent = true; }
                catch (Exception e) { android.os.SystemClock.sleep(700); }
                if (!sent) {                                    // no sign-in or no network: open the app to send the decline
                    try { c.startActivity(MainActivity.callIntent(c, id, i.getStringExtra(RingService.EXTRA_MODE), i.getStringExtra(RingService.EXTRA_NAME), "reject")); }
                    catch (Exception ignored) { }
                }
                pr.finish();
            }).start();
        } else if (HANG_UP.equals(a)) {
            String id = i.getStringExtra("id");
            c.sendBroadcast(new Intent(APP_HANG_UP).setPackage(c.getPackageName()).putExtra("id", id));   // the app ends it if it is alive
            CallService.endRemote(c, id);
            CallService.stop(c);
        } else if (CHAT_REPLY.equals(a)) {
            Bundle r = RemoteInput.getResultsFromIntent(i);
            CharSequence text = r == null ? null : r.getCharSequence(Notify.KEY_REPLY);
            String acc = i.getStringExtra("accountId");
            if (text == null || text.toString().trim().isEmpty() || acc == null) return;
            PendingResult pr = goAsync();
            new Thread(() -> {
                try {
                    Chat.sendFromNotification(c, acc, text.toString().trim());
                    c.getSystemService(NotificationManager.class).cancel(Notify.id("chat", acc));
                } catch (Exception e) {
                    Notify.simple(c, Notify.CH_CHAT, "لم يتم إرسال الرد", "افتح التطبيق وأرسله من المحادثة");
                    c.getSystemService(NotificationManager.class).cancel(Notify.id("chat", acc));
                }
                pr.finish();
            }).start();
        }
    }
}
