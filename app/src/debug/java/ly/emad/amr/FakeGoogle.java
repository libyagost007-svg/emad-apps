package ly.emad.amr;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;

import java.util.ArrayList;

/** نسخة الاختبار فقط: نافذة كلام تشبه نافذة قوقل، ترد بعد ثانيتين ونص (أطول من مهلة الإلغاء القديمة). */
public class FakeGoogle extends Activity {
    static volatile String answer = "الساعة كم";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            ArrayList<String> r = new ArrayList<>();
            if (answer != null) r.add(answer);
            setResult(answer == null ? RESULT_CANCELED : RESULT_OK, new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, r));
            finish();
        }, 2500);
    }
}
