package ly.emad.rasaili;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** رسالة جديدة، الإرسال الجماعي (لكل شخص على حدة)، وفتح روابط sms: من التطبيقات الأخرى. */
public class ComposeActivity extends Activity {
    private final List<String> recipients = new ArrayList<>();
    private LinearLayout chips;
    private AutoCompleteTextView to;
    private EditText body;
    private boolean bulk;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this, Ui.BG);
        Intent i = getIntent();
        bulk = i.getBooleanExtra("bulk", false);
        String preBody = i.getStringExtra("body");
        if (preBody == null) preBody = i.getStringExtra("sms_body");
        if (preBody == null) preBody = i.getStringExtra(Intent.EXTRA_TEXT);
        Uri d = i.getData();
        if (d != null) {
            String ssp = d.getSchemeSpecificPart();
            int q = ssp.indexOf('?');
            if (q >= 0) {
                String query = ssp.substring(q + 1);
                ssp = ssp.substring(0, q);
                for (String kv : query.split("&")) if (kv.startsWith("body=")) preBody = Uri.decode(kv.substring(5));
            }
            for (String n : Uri.decode(ssp).split("[,;]")) if (!n.trim().isEmpty()) recipients.add(n.trim());
        }
        // رابط برقم واحد بدون نص: افتح المحادثة مباشرة مثل سامسونق
        if (recipients.size() == 1 && !bulk) {
            Intent c = new Intent(this, ChatActivity.class).putExtra("address", recipients.get(0));
            startActivity(c);
            if (preBody == null) { finish(); return; }
        }
        build(preBody);
    }

    private void build(String preBody) {
        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(Ui.BG);
        LinearLayout col = Ui.col(this);

        LinearLayout head = Ui.row(this);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        head.addView(Ui.iconButton(this, Icons.BACK, "رجوع", v -> finish()));
        head.addView(Ui.text(this, bulk ? "إرسال جماعي" : "رسالة جديدة", 20, Ui.TEXT, true), Ui.lpw(1));
        col.addView(head);
        if (bulk) {
            TextView note = Ui.text(this, "تُرسل لكل شخص رسالة مستقلة، وليس مجموعة.", 13, Ui.SUB, false);
            note.setPadding(Ui.dp(this, 22), 0, Ui.dp(this, 22), Ui.dp(this, 6));
            col.addView(note);
        }

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = Ui.row(this);
        chips.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        hs.addView(chips);
        col.addView(hs);

        LinearLayout toRow = Ui.row(this);
        toRow.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 14), 0);
        toRow.addView(Ui.text(this, "إلى", 15, Ui.SUB, false));
        to = new AutoCompleteTextView(this);
        to.setBackground(null);
        to.setHint("الاسم أو الرقم");
        to.setHintTextColor(Ui.SUB);
        to.setTextColor(Ui.TEXT);
        to.setTextSize(16);
        to.setThreshold(1);
        to.setSingleLine(true);
        to.setImeOptions(EditorInfo.IME_ACTION_DONE);
        to.setInputType(InputType.TYPE_CLASS_TEXT);
        to.setMinHeight(Ui.dp(this, 52));
        to.setPadding(Ui.dp(this, 12), 0, 0, 0);
        Receivers.BG.execute(() -> {
            List<Contacts.Entry> all = Contacts.all(this);
            runOnUiThread(() -> to.setAdapter(new ArrayAdapter<Contacts.Entry>(this, android.R.layout.simple_dropdown_item_1line, all)));
        });
        to.setOnItemClickListener((p, v, pos, id) -> {
            Contacts.Entry e = (Contacts.Entry) p.getItemAtPosition(pos);
            add(e.number);
        });
        to.setOnEditorActionListener((v, a, e) -> {
            if (a == EditorInfo.IME_ACTION_DONE || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) { add(to.getText().toString()); return true; }
            return false;
        });
        toRow.addView(to, Ui.lpw(1));
        toRow.addView(Ui.iconButton(this, Icons.PLUS, "إضافة", v -> add(to.getText().toString())));
        col.addView(toRow);
        View div = new View(this);
        div.setBackgroundColor(Ui.DIVIDER);
        col.addView(div, Ui.lp(Ui.MATCH, 1));
        col.addView(new View(this), new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));

        LinearLayout bar = Ui.row(this);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 10));
        LinearLayout field = Ui.row(this);
        field.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        field.setBackground(Ui.round(Ui.dark ? 0xFF1F1F21 : 0xFFF3F3F3, Ui.dp(this, 22)));
        field.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        body = new EditText(this);
        body.setBackground(null);
        body.setHint("رسالة عبر خط التجوال");
        body.setHintTextColor(Ui.SUB);
        body.setTextColor(Ui.TEXT);
        body.setTextSize(16);
        body.setMaxLines(6);
        body.setMinHeight(Ui.dp(this, 44));
        body.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        if (preBody != null) body.setText(preBody);
        field.addView(body, Ui.lpw(1));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, Ui.WRAP, 1f);
        fp.setMarginEnd(Ui.dp(this, 6));
        bar.addView(field, fp);
        Icons clock = Ui.iconButton(this, Icons.CLOCK, "جدولة", v -> {
            if (recipients.isEmpty() && to.length() > 0) add(to.getText().toString());
            if (recipients.isEmpty()) { Ui.toast(this, "أضف مستلماً"); return; }
            Schedule.ask(this, String.join(",", recipients), body.getText().toString(), this::finish);
        });
        bar.addView(clock);
        Icons send = new Icons(this, Icons.SEND, 0xFFFFFFFF);
        send.setContentDescription("إرسال");
        int p = Ui.dp(this, 10);
        send.setPadding(p, p, p, p);
        send.setBackground(Ui.oval(Ui.SENT));
        send.setOnClickListener(v -> send());
        bar.addView(send, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));
        col.addView(bar);

        root.addView(col);
        setContentView(root);
        for (String r : new ArrayList<>(recipients)) { recipients.remove(r); add(r); }
        to.requestFocus();
    }

    private void add(String raw) {
        String n = raw == null ? "" : raw.trim();
        int sp = n.lastIndexOf("  ");
        if (sp > 0) n = n.substring(sp).trim(); // نص الاقتراح «الاسم  الرقم»
        if (n.isEmpty() || recipients.contains(n)) { to.setText(""); return; }
        if (!bulk && !recipients.isEmpty()) { Ui.toast(this, "للإرسال لأكثر من شخص استخدم «إرسال جماعي»"); bulk = true; }
        recipients.add(n);
        final String num = n;
        TextView chip = Ui.text(this, Contacts.display(this, n) + "  ✕", 14, Ui.CHIP_TEXT, false);
        chip.setBackground(Ui.round(Ui.CHIP, Ui.dp(this, 16)));
        chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        chip.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = Ui.lp(Ui.WRAP, Ui.WRAP);
        lp.setMargins(0, Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 4));
        chip.setOnClickListener(v -> { recipients.remove(num); chips.removeView(chip); });
        chips.addView(chip, lp);
        to.setText("");
    }

    private void send() {
        if (to.length() > 0) add(to.getText().toString());
        String text = body.getText().toString().trim();
        if (recipients.isEmpty()) { Ui.toast(this, "أضف مستلماً"); return; }
        if (text.isEmpty()) { Ui.toast(this, "اكتب الرسالة"); return; }
        List<String> rs = new ArrayList<>(recipients);
        Receivers.BG.execute(() -> {
            long last = -1;
            for (String r : rs) last = Sms.send(this, r, text, Sims.forAddress(this, r));
            final long t = last;
            runOnUiThread(() -> {
                if (rs.size() == 1) startActivity(new Intent(this, ChatActivity.class).putExtra("thread", t).putExtra("address", rs.get(0)));
                else Ui.toast(this, "أُرسلت إلى " + rs.size() + " أشخاص، كل واحد على حدة");
                finish();
            });
        });
    }
}
