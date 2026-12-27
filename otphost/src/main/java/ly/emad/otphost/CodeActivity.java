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
        if (getIntent().getBooleanExtra("chat", false)) { chat(); return; }
        if (getIntent().getBooleanExtra("mail", false)) { mail(); return; }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 80, 40, 40);
        EditText code = field("code", "رمز التحقق", InputType.TYPE_CLASS_NUMBER);
        col.addView(code);
        LinearLayout row = new LinearLayout(this);
        EditText[] boxes = new EditText[6];
        for (int i = 0; i < 6; i++) {
            // «box_hint» (3.1.11): boxes whose hint says they are for a code, as many code screens draw them
            String bh = getIntent().getStringExtra("box_hint");
            boxes[i] = field("box" + (i + 1), bh == null ? "" : bh, InputType.TYPE_CLASS_NUMBER);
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
        // 3.1.9 (the keyboard's picture pill): «pic» takes pictures (its text counts them), «pass» is a password field, and
        // «copy_pic» copies a picture to the clipboard as an app's «copy image» does (content Uri, read grant)
        final EditText pic = field("pic", "صورة", InputType.TYPE_CLASS_TEXT);
        final int[] got = {0};
        pic.setOnReceiveContentListener(new String[]{"image/*"}, (v, payload) -> {
            android.content.ClipData d = payload.getClip();
            boolean any = false;
            for (int i = 0; i < d.getItemCount(); i++) if (d.getItemAt(i).getUri() != null) any = true;
            if (!any) return payload;
            got[0]++;
            pic.setText("got" + got[0]);
            return null;
        });
        col.addView(pic);
        col.addView(field("pass", "كلمة المرور", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
        android.widget.Button cp = new android.widget.Button(this);
        cp.setText("انسخ صورة");
        cp.setContentDescription("copy_pic");
        cp.setOnClickListener(v -> {
            android.net.Uri u = android.net.Uri.parse("content://ly.emad.otphost.pic/p" + System.currentTimeMillis() + ".png");
            getSystemService(android.content.ClipboardManager.class)
                    .setPrimaryClip(android.content.ClipData.newUri(getContentResolver(), "صورة", u));
        });
        col.addView(cp);
        // 3.1.10: «copy_secret» copies a made-up code marked secret, as رسائلي's «نسخ الرمز» does
        android.widget.Button cs = new android.widget.Button(this);
        cs.setText("انسخ رمزًا");
        cs.setContentDescription("copy_secret");
        cs.setOnClickListener(v -> {
            android.content.ClipData clip = android.content.ClipData.newPlainText("رمز", "735190");
            android.os.PersistableBundle ex = new android.os.PersistableBundle();
            ex.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(ex);
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(clip);
        });
        col.addView(cs);
        setContentView(col);
    }

    /** 3.1.15 (the next word from his sentences): «chat» with a send button that empties it, as message apps do (Enter sends too);
     *  «card» a plain text field that asks for a card number; «quiet» a field in private mode; «pass» a password. */
    private void chat() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 80, 40, 40);
        LinearLayout row = new LinearLayout(this);
        final EditText chat = field("chat", "اكتب رسالة", InputType.TYPE_CLASS_TEXT);
        chat.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        final int[] sent = {0};
        final android.widget.TextView log = new android.widget.TextView(this);
        log.setContentDescription("sent");
        log.setText("0");
        final Runnable send = () -> { if (chat.length() > 0) { chat.setText(""); log.setText(String.valueOf(++sent[0])); } };
        chat.setOnEditorActionListener((v, id, ev) -> { send.run(); return true; });
        row.addView(chat, new LinearLayout.LayoutParams(0, -2, 1f));
        android.widget.Button go = new android.widget.Button(this);
        go.setText("إرسال");
        go.setContentDescription("send");
        go.setOnClickListener(v -> send.run());
        row.addView(go);
        col.addView(row);
        col.addView(log);
        col.addView(field("card", "رقم البطاقة", InputType.TYPE_CLASS_TEXT));
        EditText quiet = field("quiet", "خاص", InputType.TYPE_CLASS_TEXT);
        quiet.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        col.addView(quiet);
        col.addView(field("pass", "كلمة المرور", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
        setContentView(col);
    }

    /** 3.1.16 (no spelling is offered here): «mail» an e-mail field, «pass» a password. */
    private void mail() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 80, 40, 40);
        col.addView(field("mail", "البريد", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS));
        col.addView(field("pass", "كلمة المرور", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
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
