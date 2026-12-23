package ly.emad.sada;

import static org.junit.Assert.*;

import android.content.ComponentName;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.telecom.DisconnectCause;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * سبب «مكالمة واتساب انكتبت خط»: واتساب يدخّل مكالمته في نظام الاتصال (مكالمة ذاتية الإدارة)،
 * فأندرويد يبلّغ «مكالمة جارية» زي مكالمة الشريحة. هنا نعملوا نفس الشي بتطبيق وهمي ونتأكدوا إن صدى ما يسجلهاش خط،
 * وإن التسجيل اللي بدا خط يتحول لمكالمة التطبيق لما يجي إشعارها.
 */
@RunWith(AndroidJUnit4.class)
public class VoipLineTest {

    @Test public void selfManagedAppCallIsNotRecordedAsLine() throws Exception {
        Context c = Seed.app();
        TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
        PhoneAccountHandle h = new PhoneAccountHandle(new ComponentName(c, FakeVoipService.class), "voip");
        tm.registerPhoneAccount(PhoneAccount.builder(h, "FakeVoip").setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED).build());
        MicService.start(c);
        SystemClock.sleep(1500);
        Store st = new Store(c);
        int before = st.all().size();
        Diag.clear(c);
        FakeVoipService.last = null;
        Bundle b = new Bundle();
        b.putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, Uri.parse("tel:0912000000"));
        tm.addNewIncomingCall(h, b);
        for (int i = 0; i < 50 && FakeVoipService.last == null; i++) SystemClock.sleep(100);
        assertNotNull("نظام الاتصال ما قبلش المكالمة الوهمية", FakeVoipService.last);
        SystemClock.sleep(1500);
        FakeVoipService.last.setActive();
        SystemClock.sleep(1500);
        Boolean managed = MicService.managedCall(c);
        SystemClock.sleep(3000);
        String d = Diag.read(c);
        boolean seen = d.contains("مكالمة تطبيق مرّت على نظام الاتصال");
        Log.i("SadaTest", "مكالمة تطبيق ذاتية: أندرويد بلّغ مكالمة جارية=" + seen + "، مكالمة شريحة=" + managed);
        assertFalse("مكالمة التطبيق انحسبت مكالمة شريحة", Boolean.TRUE.equals(managed));
        assertFalse("مكالمة التطبيق تسجّلت «خط»", d.contains("بدأت مكالمة خط"));

        // الاحتياط: لو التسجيل بدا «خط» (قبل ما نعرفوا)، إشعار واتساب يحوّله لمكالمة واتساب
        CallEngine e = CallEngine.get(c);
        e.onCallStart("line", "مكالمة", null, "خط", "خط", true);
        SystemClock.sleep(800);
        assertTrue("التسجيل ما بداش", e.isRecording());
        assertTrue("ما تحوّلش لمكالمة واتساب", e.adoptLine("app:com.whatsapp", "واتساب", "أحمد"));
        e.setAppVariant("app:com.whatsapp", CallNotificationService.variantLabel(false, true));
        SystemClock.sleep(2500);
        assertNull("نهاية الخط قفلت تسجيل واتساب", e.onCallEnd("line"));
        Rec r = e.onCallEnd("app:com.whatsapp");
        assertNotNull(r);
        assertEquals("واتساب", r.source);
        assertEquals("أحمد", r.name);
        assertEquals("المكرّر", r.appVar);
        assertEquals("مكالمة واتساب · المكرّر", Kind.typeText(r));
        SystemClock.sleep(4000);
        FakeVoipService.last.setDisconnected(new DisconnectCause(DisconnectCause.REMOTE));
        FakeVoipService.last.destroy();
        tm.unregisterPhoneAccount(h);
        for (Rec x : st.all()) if (x.time >= r.time - 1000) st.delete(x);
        Log.i("SadaTest", "التسجيلات قبل " + before + " بعد " + st.all().size());
    }

    /** مكالمة تطبيق ما تسجلتش (قواعد/مايك مشغول): اسمها ما يقعدش معلّق ويخلّي مكالمات الخط تتخطى. */
    @Test public void appCallThatNeverRecordedDoesNotBlockLineCalls() {
        CallEngine e = CallEngine.get(Seed.app());
        assertFalse(e.isRecording());
        AppCallWatch.begin("com.whatsapp", System.currentTimeMillis());
        assertNull(e.onCallEnd("app:com.whatsapp"));
        assertNull("اسم مكالمة الواتساب قعد معلّق", AppCallWatch.pkg);
    }
}
