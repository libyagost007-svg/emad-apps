package ly.emad.otphost;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.LinearLayout;

/** Test screen: «code» (hint رمز التحقق), «box1»…«box6» (one digit each; a digit moves the focus on, as many apps do), «plain». */
public class CodeActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 80, 40, 40);
        EditText code = field("code", "رمز التحقق", InputType.TYPE_CLASS_NUMBER);
        col.addView(code);
        LinearLayout row = new LinearLayout(this);
        EditText[] boxes = new EditText[6];
        for (int i = 0; i < 6; i++) {
            boxes[i] = field("box" + (i + 1), "", InputType.TYPE_CLASS_NUMBER);
            boxes[i].setFilters(new InputFilter[]{new InputFilter.LengthFilter(1)});
            row.addView(boxes[i], new LinearLayout.LayoutParams(0, -2, 1f));
        }
        // «advance_ms»: the focus moves on this long after a digit (a slow or animating app); 0 = at once, as most apps do
        final int delay = getIntent().getIntExtra("advance_ms", 0);
        for (int i = 0; i < 5; i++) {
            final EditText next = boxes[i + 1];
            boxes[i].addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
                @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
                @Override public void afterTextChanged(Editable s) {
                    if (s.length() != 1) return;
                    if (delay > 0) next.postDelayed(next::requestFocus, delay); else next.requestFocus();
                }
            });
        }
        col.addView(row);
        col.addView(field("plain", "رسالة", InputType.TYPE_CLASS_TEXT));
        // «login»: a user-name field the test autofill service offers «test-user» for (the keyboard's autofill strip check)
        EditText login = field("login", "اسم المستخدم", InputType.TYPE_CLASS_TEXT);
        login.setAutofillHints(android.view.View.AUTOFILL_HINT_USERNAME);
        login.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_YES);
        col.addView(login);
        setContentView(col);
    }

    private EditText field(String desc, String hint, int type) {
        EditText e = new EditText(this);
        e.setContentDescription(desc);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextSize(20);
        return e;
    }
}
