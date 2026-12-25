package ly.emad.sada;

import static org.junit.Assert.*;

import android.content.Intent;
import android.os.SystemClock;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** التفريغ ما يبداش بروحه: لا لما تفتح تسجيل، لا بعد تنزيل النموذج، ولا بعد المكالمة (إلا لو شغّلته بيدك). */
@RunWith(AndroidJUnit4.class)
public class NoAutoTranscribeTest {
    @Before public void engineAvailable() {
        // محرك متاح (جيميناي بمفتاح تجريبي على عنوان مقفول): لو صدى يبي يفرّغ بروحه، يقدر
        GeminiAsr.BASE = "http://127.0.0.1:9/v1beta/models/";
        Store st = new Store(Seed.app());
        st.setGeminiKey("AIzaTEST-not-a-real-key");
        st.setGeminiOn(true);
        assertTrue("المحرك لازم يكون متاح حتى الاختبار يعني شي", Transcripts.available(Seed.app()));
    }

    @After public void down() {
        GeminiAsr.BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
        new Store(Seed.app()).setGeminiKey("");
    }

    @Test public void openingARecordingDoesNotTranscribe() throws Exception {
        Store st = new Store(Seed.app());
        Rec r = Seed.rec(st, Seed.tone(8_000, 24000), "بدون تفريغ تلقائي", null, "خط", false, System.currentTimeMillis());
        Intent it = new Intent(Seed.app(), PlayerActivity.class).putExtra("file", r.file);
        try (ActivityScenario<PlayerActivity> s = ActivityScenario.launch(it)) {
            SystemClock.sleep(5000);
            assertFalse("التفريغ بدا بروحه لما فتحت التسجيل", Transcripts.isPending(r));
            assertFalse("انحفظ نص بدون ما تضغط", Transcripts.has(Seed.app(), r));
            s.onActivity(a -> {
                android.widget.TextView b = a.findViewById(R.id.txAction);
                assertEquals(android.view.View.VISIBLE, b.getVisibility());
                assertEquals("فرّغ", b.getText().toString());
            });
        }
        st.delete(r);
    }

    @Test public void modelDownloadDoesNotQueueOldRecordings() throws Exception {
        Store st = new Store(Seed.app());
        Rec a = Seed.rec(st, Seed.tone(5_000, 24000), "قديم أول", null, "خط", false, System.currentTimeMillis() - 86_400_000L);
        Rec b = Seed.rec(st, Seed.tone(5_000, 24000), "قديم ثاني", null, "واتساب", false, System.currentTimeMillis() - 3_600_000L);
        int before = Transcripts.pendingCount();
        try (ActivityScenario<SettingsActivity> s = ActivityScenario.launch(SettingsActivity.class)) {
            s.onActivity(SettingsActivity::afterModelReady);
            SystemClock.sleep(3000);
        }
        assertEquals("تنزيل النموذج حط تسجيلات في الطابور", before, Transcripts.pendingCount());
        assertFalse(Transcripts.isPending(a));
        assertFalse(Transcripts.isPending(b));
        st.delete(a); st.delete(b);
    }

    @Test public void afterCallSettingIsOffAndOldSettingDoesNotTurnItOn() {
        android.content.SharedPreferences sp = Seed.app().getSharedPreferences("sada", android.content.Context.MODE_PRIVATE);
        sp.edit().remove("autoTx3").putBoolean("autoTx", true).putBoolean("autoTx2", true).commit();
        assertFalse("التحديث شغّل التفريغ بعد المكالمة", new Store(Seed.app()).autoTranscribe());
        sp.edit().remove("autoTx").remove("autoTx2").commit();
    }
}
