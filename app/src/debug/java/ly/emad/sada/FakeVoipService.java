package ly.emad.sada;

import android.net.Uri;
import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.ConnectionService;
import android.telecom.DisconnectCause;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;

/** للاختبار بس: تطبيق اتصال «ذاتي الإدارة» زي واتساب لما يدخّل مكالمته في نظام الاتصال. */
public class FakeVoipService extends ConnectionService {
    static volatile Connection last;

    @Override
    public Connection onCreateIncomingConnection(PhoneAccountHandle h, ConnectionRequest req) {
        Connection c = new Connection() {
            @Override public void onAnswer() { setActive(); }
            @Override public void onDisconnect() { setDisconnected(new DisconnectCause(DisconnectCause.LOCAL)); destroy(); }
        };
        c.setConnectionProperties(Connection.PROPERTY_SELF_MANAGED);
        c.setAudioModeIsVoip(true);
        c.setAddress(Uri.parse("tel:0912000000"), TelecomManager.PRESENTATION_ALLOWED);
        c.setRinging();
        last = c;
        return c;
    }

    @Override
    public void onCreateIncomingConnectionFailed(PhoneAccountHandle h, ConnectionRequest req) {
        android.util.Log.w("SadaTest", "المكالمة الوهمية ما انقبلتش من نظام الاتصال");
    }
}
