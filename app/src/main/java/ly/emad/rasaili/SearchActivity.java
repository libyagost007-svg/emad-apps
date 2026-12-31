package ly.emad.rasaili;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** البحث: نص عادي، أو بحث ذكي بالمبلغ والتاريخ مثل «خصم فوق 100 ديسمبر». */
public class SearchActivity extends Activity {
    private final List<SearchEngine.Row> results = new ArrayList<>();
    private TextView summary;
    private EditText q;
    private long onlyThread = -1;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int gen;
    private SearchEngine engine;
    private ContentObserver watch, names;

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
            Sms.Msg m = results.get(pos).m;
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
            public void afterTextChanged(Editable e) { run(e.toString()); }
        });
        q.requestFocus();
        engine = new SearchEngine(source(), r -> ui.post(() -> show(r)));
        engine.start(); // القراءة تبدأ مع فتح الشاشة، قبل أول حرف
        watch = new ContentObserver(ui) { @Override public void onChange(boolean self) { engine.changed(); } };
        names = new ContentObserver(ui) { @Override public void onChange(boolean self) { Contacts.clear(); engine.changed(); } };
        try { getContentResolver().registerContentObserver(Sms.ALL, true, watch); } catch (Exception ignored) { }
        try { if (Contacts.can(this)) getContentResolver().registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, names); } catch (Exception ignored) { }
    }

    /** رجع من محادثة فتحها من النتائج: ممكن أخفاها أو حذف منها. */
    @Override protected void onRestart() { super.onRestart(); engine.refresh(); }

    @Override protected void onDestroy() {
        super.onDestroy();
        engine.close();
        getContentResolver().unregisterContentObserver(watch);
        getContentResolver().unregisterContentObserver(names);
        ui.removeCallbacksAndMessages(null);
    }

    private SearchEngine.Source source() {
        Context c = getApplicationContext();
        long only = onlyThread;
        return new SearchEngine.Source() {
            private Cursor cur;
            private long lastId;
            private Map<String, Db.Flags> flags = new HashMap<>();
            @Override public void open() {
                Contacts.preload(c);
                flags = Db.get(c).allFlags();
                cur = Sms.scan(c, only);
                lastId = Long.MAX_VALUE;
            }
            @Override public List<Sms.Msg> next() {
                List<Sms.Msg> l = new ArrayList<>();
                try {
                    while (cur != null && l.size() < 1000 && cur.moveToNext()) {
                        Sms.Msg m = Sms.row(cur);
                        if (m == null || m.id >= lastId) continue; // مسودة، أو صف انزاح لأن رسالة وصلت وسط القراءة
                        lastId = m.id;
                        l.add(m);
                    }
                } catch (Exception e) { engine.changed(); } // المخزن انقطع وسط القراءة: نعيدها مع الحرف التالي
                return l;
            }
            @Override public void close() { try { if (cur != null) cur.close(); } catch (Exception ignored) { } cur = null; }
            @Override public SearchEngine.Who who(String address) {
                SearchEngine.Who w = new SearchEngine.Who();
                String n = Contacts.name(c, address);
                w.known = n != null;
                w.name = n != null ? n : address;
                Db.Flags f = flags.get(Db.key(address));
                w.skip = only < 0 && f != null && (f.hidden || f.locked);
                return w;
            }
        };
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
        boolean empty = text.trim().isEmpty();
        gen = engine.query(empty ? null : text);
        if (empty) { results.clear(); adapter.notifyDataSetChanged(); summary.setText(""); }
    }

    private void show(SearchEngine.Result r) {
        if (r.gen != gen) return; // نتيجة حرف قديم
        results.clear(); results.addAll(r.rows);
        adapter.notifyDataSetChanged();
        summary.setText(r.rows.isEmpty() ? "لا توجد نتائج"
                : r.smart ? r.rows.size() + " رسالة · المجموع " + Ui.money(r.sum) + " د.ل" : r.rows.size() + " نتيجة");
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return results.size(); }
        @Override public Object getItem(int i) { return results.get(i); }
        @Override public long getItemId(int i) { return results.get(i).m.id; }
        @Override public View getView(int i, View v, ViewGroup p) {
            if (v == null) v = Rows.threadRow(SearchActivity.this);
            SearchEngine.Row row = results.get(i);
            Sms.Msg m = row.m;
            Sms.Thread t = new Sms.Thread();
            t.address = m.address; t.name = row.who.name; t.known = row.who.known;
            t.snippet = m.body; t.date = m.date; t.flags = new Db.Flags(); t.lastType = m.type;
            Rows.bind(SearchActivity.this, v, t);
            ((Rows.Holder) v.getTag()).date.setText(Rows.when(SearchActivity.this, m.date) + (android.text.format.DateUtils.isToday(m.date) ? "" : " " + Rows.time(m.date)));
            return v;
        }
    };
}
