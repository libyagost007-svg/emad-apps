package ly.emad.rasaili;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** البحث: نص عادي، أو بحث ذكي بالمبلغ والتاريخ مثل «خصم فوق 100 ديسمبر». */
public class SearchActivity extends Activity {
    private final List<Sms.Msg> results = new ArrayList<>();
    private TextView summary;
    private EditText q;
    private long onlyThread = -1;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int gen;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this, Ui.BG);
        onlyThread = getIntent().getLongExtra("thread", -1);
        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(Ui.BG);
        LinearLayout col = Ui.col(this);
        LinearLayout head = Ui.row(this);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        head.addView(Ui.iconButton(this, Icons.BACK, "رجوع", v -> finish()));
        q = new EditText(this);
        q.setHint(onlyThread >= 0 ? "بحث في المحادثة" : "بحث — جرّب: خصم فوق 100 ديسمبر");
        q.setHintTextColor(Ui.SUB);
        q.setTextColor(Ui.TEXT);
        q.setTextSize(16);
        q.setSingleLine(true);
        q.setBackground(Ui.round(Ui.dark ? 0xFF1F1F21 : 0xFFF3F3F3, Ui.dp(this, 22)));
        q.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        head.addView(q, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
        col.addView(head);
        summary = Ui.text(this, "", 14, Ui.SUB, false);
        summary.setPadding(Ui.dp(this, 22), Ui.dp(this, 4), Ui.dp(this, 22), Ui.dp(this, 8));
        col.addView(summary);
        if (onlyThread < 0) col.addView(examples());
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            Sms.Msg m = results.get(pos);
            // النص العادي: المحادثة تفتح على الرسالة والكلمة ملوّنة داخلها
            SearchQuery sq = SearchQuery.parse(q.getText().toString());
            Intent ci = new Intent(this, ChatActivity.class).putExtra("thread", m.thread).putExtra("address", m.address).putExtra("focus", m.id);
            if (!sq.isSmart() && !sq.text.trim().isEmpty() && ArSearch.contains(m.body, sq.text)) ci.putExtra("q", sq.text.trim());
            Lock.openLocked(this, m.address, () -> startActivity(ci));
        });
        col.addView(list, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        root.addView(col);
        setContentView(root);
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { ui.removeCallbacksAndMessages(null); ui.postDelayed(() -> run(e.toString()), 250); }
        });
        q.requestFocus();
    }

    private View examples() {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));
        for (String s : new String[]{"خصم هذا الشهر", "إيداع", "فوق 500", "رمز", "ليبيانا"}) {
            TextView t = Ui.text(this, s, 13.5f, Ui.CHIP_TEXT, false);
            t.setBackground(Ui.round(Ui.CHIP, Ui.dp(this, 16)));
            t.setPadding(Ui.dp(this, 13), Ui.dp(this, 6), Ui.dp(this, 13), Ui.dp(this, 6));
            LinearLayout.LayoutParams p = Ui.lp(Ui.WRAP, Ui.WRAP);
            p.setMarginEnd(Ui.dp(this, 8));
            t.setOnClickListener(v -> {
                String month = new String[]{"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"}[java.util.Calendar.getInstance().get(java.util.Calendar.MONTH)];
                q.setText(s.equals("خصم هذا الشهر") ? "خصم " + month : s);
                q.setSelection(q.length());
            });
            r.addView(t, p);
        }
        hs.addView(r);
        return hs;
    }

    private void run(String text) {
        int my = ++gen;
        if (text.trim().isEmpty()) { results.clear(); adapter.notifyDataSetChanged(); summary.setText(""); return; }
        SearchQuery sq = SearchQuery.parse(text);
        java.util.Map<String, Db.Flags> flags = Db.get(this).allFlags();
        Receivers.BG.execute(() -> {
            List<Sms.Msg> found = new ArrayList<>();
            double sum = 0;
            for (Sms.Msg m : onlyThread >= 0 ? Sms.messages(this, onlyThread) : Sms.all(this, false)) {
                Db.Flags f = flags.get(Db.key(m.address));
                if (f != null && (f.hidden || f.locked) && onlyThread < 0) continue;
                if (sq.matches(m.body, Contacts.display(this, m.address), m.date)) {
                    found.add(m);
                    if (sq.isSmart()) { double a = Parse.amount(m.body); if (!Double.isNaN(a)) sum += a; }
                }
            }
            final double total = sum;
            ui.post(() -> {
                if (my != gen) return;
                results.clear(); results.addAll(found);
                adapter.notifyDataSetChanged();
                summary.setText(found.isEmpty() ? "لا توجد نتائج"
                        : sq.isSmart() ? found.size() + " رسالة · المجموع " + Ui.money(total) + " د.ل" : found.size() + " نتيجة");
            });
        });
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return results.size(); }
        @Override public Object getItem(int i) { return results.get(i); }
        @Override public long getItemId(int i) { return results.get(i).id; }
        @Override public View getView(int i, View v, ViewGroup p) {
            if (v == null) v = Rows.threadRow(SearchActivity.this);
            Sms.Msg m = results.get(i);
            Sms.Thread t = new Sms.Thread();
            t.address = m.address; t.name = Contacts.display(SearchActivity.this, m.address); t.known = Contacts.name(SearchActivity.this, m.address) != null;
            t.snippet = m.body; t.date = m.date; t.flags = new Db.Flags(); t.lastType = m.type;
            Rows.bind(SearchActivity.this, v, t);
            ((Rows.Holder) v.getTag()).date.setText(Rows.when(SearchActivity.this, m.date) + (android.text.format.DateUtils.isToday(m.date) ? "" : " " + Rows.time(m.date)));
            return v;
        }
    };
}
