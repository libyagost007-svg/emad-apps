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
    /** أجوبة متتالية (لو فيه): الأمر، بعدين جواب السؤال، بعدين التأكيد. */
    static final java.util.ArrayDeque<String> answers = new java.util.ArrayDeque<>();
    static volatile int opened;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        opened++;
        String a = answers.isEmpty() ? answer : answers.poll();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            ArrayList<String> r = new ArrayList<>();
            if (a != null) r.add(a);
            setResult(a == null ? RESULT_CANCELED : RESULT_OK, new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, r));
            finish();
        }, 2500);
    }
}
