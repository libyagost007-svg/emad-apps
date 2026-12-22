package ly.emad.roam;

import android.app.Activity;
import android.os.Bundle;

/** صفحة تُغلق نفسها فورًا، مثل ما حصل في هاتف سامسونج: تفتح ثم تظهر الشاشة الرئيسية. */
public class FakeDeadActivity extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); finish(); }
}
