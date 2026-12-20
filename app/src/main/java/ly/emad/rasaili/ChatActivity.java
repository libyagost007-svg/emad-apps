package ly.emad.rasaili;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** داخل المحادثة: فقاعات رمادية للوارد، خضراء فيروزية للمرسل، وشريط الكتابة نفسه. */
public class ChatActivity extends Activity {
    private static final int REQ_VOICE = 5;
    long thread = -1;
    String address;
    private ListView list;
    private EditText input;
    private LinearLayout tools;
    private Icons sendBtn, voiceBtn;
    private TextView sticky, nameView, simBadge;
    private int lineCount = -1;
    private final java.util.Map<Integer, LineIcon> iconCache = new java.util.HashMap<>();
    private final java.util.Map<Integer, String> lineNames = new java.util.HashMap<>();
    private final List<Object> items = new ArrayList<>(); // String = فاصل يوم، Sms.Msg = رسالة
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable hideSticky = () -> sticky.animate().alpha(0f).setDuration(250).start();
    private final BroadcastReceiver refresh = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { load(false); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this, Ui.BG);
        readIntent(getIntent());
        if (address == null) { finish(); return; }
        if (Db.get(this).flags(address).locked && !Lock.unlocked.contains(Db.key(address))) {
            View blank = new View(this);
            blank.setBackgroundColor(Ui.BG);
            setContentView(blank);
            Lock.auth(this, "فتح المحادثة المقفلة", () -> { Lock.unlocked.add(Db.key(address)); start(); }, this::finish);
        } else start();
    }

    private void readIntent(Intent i) {
        thread = i.getLongExtra("thread", -1);
        address = i.getStringExtra("address");
        if (address == null && thread >= 0) {
            List<Sms.Msg> m = Sms.messages(this, thread);
            if (!m.isEmpty()) address = m.get(0).address;
        }
        if (address != null && thread < 0) thread = Sms.threadId(this, address);
    }

    private void start() {
        build();
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(refresh, new IntentFilter(MainActivity.REFRESH), Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(refresh, new IntentFilter(MainActivity.REFRESH));
        load(true);
    }

    @Override protected void onDestroy() { super.onDestroy(); try { unregisterReceiver(refresh); } catch (Exception ignored) { } }

    @Override protected void onResume() {
        super.onResume();
        iconCache.clear();
        lineCount = -1;
        if (simBadge != null) { updateSimBadge(); adapter.notifyDataSetChanged(); }
        if (thread >= 0) {
            Notify.cancel(this, thread);
            Tones.cancelDelivery(this, thread);
            Receivers.FAST.execute(() -> Sms.markRead(this, thread));
        }
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(Ui.BG);
        LinearLayout col = Ui.col(this);

        // الرأس: رجوع، الصورة، الاسم، شارة الخط، سهم، ثم ⋮ على اليسار
        LinearLayout head = Ui.row(this);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        head.addView(Ui.iconButton(this, Icons.BACK, "رجوع", v -> finish()));
        Rows.Avatar av = new Rows.Avatar(this);
        String name = Contacts.display(this, address);
        av.set(name, address, Contacts.name(this, address) != null);
        LinearLayout.LayoutParams ap = Ui.lp(Ui.dp(this, 32), Ui.dp(this, 32));
        ap.setMarginEnd(Ui.dp(this, 10));
        head.addView(av, ap);
        nameView = Ui.oneLine(Ui.text(this, name, 20, Ui.TEXT, true));
        nameView.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
        nameView.setOnClickListener(v -> contactMenu(v));
        head.addView(nameView, new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP, 0f));
        simBadge = Ui.text(this, "", 9.5f, 0xFFFFFFFF, true);
        simBadge.setGravity(Gravity.CENTER);
        simBadge.setContentDescription("الخط");
        simBadge.setOnClickListener(v -> chooseLine());
        LinearLayout.LayoutParams sp = Ui.lp(Ui.dp(this, 17), Ui.dp(this, 19));
        sp.setMarginStart(Ui.dp(this, 7));
        head.addView(simBadge, sp);
        Icons down = new Icons(this, Icons.DOWN, Ui.ICON);
        down.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        down.setOnClickListener(v -> contactMenu(v));
        head.addView(down, Ui.lp(Ui.dp(this, 30), Ui.dp(this, 30)));
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        head.addView(Ui.iconButton(this, Icons.MORE, "المزيد", this::chatMenu));
        col.addView(head);

        FrameLayout mid = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(null);
        list.setStackFromBottom(true);
        list.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        list.setClipToPadding(false);
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) {
                if (s != SCROLL_STATE_IDLE) { ui.removeCallbacks(hideSticky); sticky.setAlpha(1f); }
                else ui.postDelayed(hideSticky, 1200);
            }
            @Override public void onScroll(AbsListView v, int first, int count, int total) {
                for (int i = first; i < Math.min(items.size(), first + count); i++) {
                    Object o = items.get(i);
                    if (o instanceof Sms.Msg) { sticky.setText(Rows.latinDigits(new java.text.SimpleDateFormat("d MMMM yyyy", new java.util.Locale("ar")).format(((Sms.Msg) o).date))); break; }
                }
            }
        });
        mid.addView(list);
        sticky = Ui.text(this, "", 12.5f, 0xFFFFFFFF, false);
        sticky.setBackground(Ui.round(Ui.STICKY_BG, Ui.dp(this, 13)));
        sticky.setPadding(Ui.dp(this, 12), Ui.dp(this, 3), Ui.dp(this, 12), Ui.dp(this, 4));
        sticky.setAlpha(0f);
        FrameLayout.LayoutParams stp = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        stp.topMargin = Ui.dp(this, 6);
        mid.addView(sticky, stp);
        col.addView(mid, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));

        col.addView(inputBar());
        root.addView(col);
        setContentView(root);
        updateSimBadge();
    }

    /** شريط الكتابة: صوت، خانة فيها الإيموجي، ثم + والكاميرا والمعرض، ويظهر زر الإرسال عند الكتابة. */
    private View inputBar() {
        LinearLayout bar = Ui.row(this);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 10));
        voiceBtn = Ui.iconButton(this, Icons.VOICE, "كتابة بالصوت", v -> voice());
        bar.addView(voiceBtn);
        sendBtn = new Icons(this, Icons.SEND, 0xFFFFFFFF);
        sendBtn.setContentDescription("إرسال");
        int sp0 = Ui.dp(this, 10);
        sendBtn.setPadding(sp0, sp0, sp0, sp0);
        sendBtn.setBackground(Ui.oval(Ui.SENT));
        sendBtn.setVisibility(View.GONE);
        sendBtn.setOnClickListener(v -> send());
        sendBtn.setOnLongClickListener(v -> { scheduleText(input.getText().toString()); return true; });
        LinearLayout.LayoutParams sbp = Ui.lp(Ui.dp(this, 42), Ui.dp(this, 42));
        sbp.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        bar.addView(sendBtn, sbp);

        LinearLayout field = Ui.row(this);
        field.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        field.setBackground(Ui.round(Ui.dark ? 0xFF1F1F21 : 0xFFF3F3F3, Ui.dp(this, 22)));
        field.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 6), 0);
        input = new EditText(this);
        input.setBackground(null);
        input.setHint("");
        input.setMinWidth(Ui.dp(this, 120));
        input.setHintTextColor(Ui.SUB);
        input.setTextColor(Ui.TEXT);
        input.setTextSize(16);
        input.setMaxLines(5);
        input.setMinHeight(Ui.dp(this, 44));
        input.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        input.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        field.addView(input, Ui.lpw(1));
        Icons emoji = new Icons(this, Icons.EMOJI, Ui.ICON);
        emoji.setContentDescription("رموز تعبيرية");
        emoji.setPadding(Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9));
        emoji.setOnClickListener(v -> { input.requestFocus(); ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(input, 0); });
        field.addView(emoji, Ui.lp(Ui.dp(this, 40), Ui.dp(this, 40)));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, Ui.WRAP, 1f);
        fp.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 4), 0);
        bar.addView(field, fp);

        tools = Ui.row(this);
        tools.addView(Ui.iconButton(this, Icons.PLUS, "المزيد", this::plusMenu));
        tools.addView(Ui.iconButton(this, Icons.CAMERA, "الكاميرا", v -> noMms()));
        tools.addView(Ui.iconButton(this, Icons.GALLERY, "المعرض", v -> noMms()));
        bar.addView(tools);


        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) {
                boolean has = e.toString().trim().length() > 0;
                sendBtn.setVisibility(has ? View.VISIBLE : View.GONE);
                voiceBtn.setVisibility(has ? View.GONE : View.VISIBLE);
            }
        });
        return bar;
    }

    private void noMms() { Ui.toast(this, "إرسال الصور (MMS) غير مدعوم في هذا الإصدار"); }

    private void voice() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-LY");
            startActivityForResult(i, REQ_VOICE);
        } catch (Exception e) { Ui.toast(this, "الكتابة بالصوت غير متاحة"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d);
        if (req == REQ_VOICE && res == RESULT_OK && d != null) {
            ArrayList<String> r = d.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) { input.append((input.length() > 0 ? " " : "") + r.get(0)); input.setSelection(input.length()); }
        }
    }

    private void send() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        Tones.confirmLine(this, address, sub -> sendVia(text, sub));
    }

    private void sendVia(String text, int sub) {
        input.setText("");
        Tones.playSend(this, sub);
        Receivers.FAST.execute(() -> {
            long t = Sms.send(this, address, text, sub);
            if (thread < 0) thread = t;
            ui.post(() -> load(true));
        });
    }

    void load(boolean scroll) {
        if (thread < 0) return;
        if (items.isEmpty()) show(Sms.messages(this, thread, 60), true); // فوري مثل سامسونق
        Receivers.FAST.execute(() -> {
            List<Sms.Msg> m = Sms.messages(this, thread);
            ui.post(() -> show(m, scroll));
        });
    }

    private void show(List<Sms.Msg> m, boolean scroll) {
        {
            List<Object> out = new ArrayList<>();
            Calendar prev = null;
            for (Sms.Msg x : m) {
                Calendar d = Calendar.getInstance(); d.setTimeInMillis(x.date);
                if (prev == null || prev.get(Calendar.YEAR) != d.get(Calendar.YEAR) || prev.get(Calendar.DAY_OF_YEAR) != d.get(Calendar.DAY_OF_YEAR))
                    out.add(Rows.day(x.date));
                prev = d;
                out.add(x);
            }
            boolean atBottom = list.getLastVisiblePosition() >= items.size() - 2;
            items.clear(); items.addAll(out);
            adapter.notifyDataSetChanged();
            if (scroll || atBottom) list.setSelection(items.size() - 1);
        }
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 3; }
        @Override public int getItemViewType(int i) {
            Object o = items.get(i);
            return o instanceof String ? 0 : ((Sms.Msg) o).incoming() ? 1 : 2;
        }
        @Override public boolean isEnabled(int i) { return false; }
        @Override public View getView(int i, View v, ViewGroup p) {
            Object o = items.get(i);
            if (o instanceof String) {
                TextView t = v instanceof TextView ? (TextView) v : Ui.text(ChatActivity.this, "", 12.5f, Ui.SUB, false);
                t.setGravity(Gravity.CENTER);
                t.setPadding(0, Ui.dp(ChatActivity.this, 16), 0, Ui.dp(ChatActivity.this, 10));
                t.setText((String) o);
                return t;
            }
            return bubble((Sms.Msg) o, i);
        }
    };

    /** فقاعة رسالة: الوارد على اليمين (رمادي) والوقت بجانبه، والمرسل على اليسار (فيروزي). */
    private View bubble(Sms.Msg m, int pos) {
        Context c = this;
        boolean in = m.incoming();
        LinearLayout outer = Ui.col(c);
        outer.setPadding(Ui.dp(c, 12), Ui.dp(c, 3), Ui.dp(c, 12), Ui.dp(c, 3));
        LinearLayout row = Ui.row(c);
        row.setGravity((in ? Gravity.START : Gravity.END) | Gravity.BOTTOM);

        TextView b = Ui.text(c, m.body, 16.5f, in ? Ui.RECV_TEXT : Ui.SENT_TEXT, false);
        b.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
        b.setBackground(Ui.round(in ? Ui.RECV : Ui.SENT, Ui.dp(c, 20)));
        b.setPadding(Ui.dp(c, 15), Ui.dp(c, 9), Ui.dp(c, 15), Ui.dp(c, 10));
        b.setLineSpacing(0, 1.1f);
        b.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.72f));
        b.setTextIsSelectable(false);
        b.setLinkTextColor(in ? Ui.LINK : 0xFFFFFFFF);
        Linkify.addLinks(b, Linkify.PHONE_NUMBERS | Linkify.WEB_URLS);
        b.setOnLongClickListener(v -> { msgMenu(v, m); return true; });
        b.setOnClickListener(v -> { if (m.type == Sms.FAILED) resend(m); });

        // الوقت يظهر مع آخر رسالة في المجموعة
        boolean showTime = true;
        if (pos + 1 < items.size() && items.get(pos + 1) instanceof Sms.Msg) {
            Sms.Msg n = (Sms.Msg) items.get(pos + 1);
            showTime = n.incoming() != in || n.date - m.date > 60_000;
        }
        TextView t = Ui.text(c, showTime ? Rows.time(m.date) : "", 11.5f, Ui.DATE, false);
        t.setPadding(Ui.dp(c, 7), 0, Ui.dp(c, 7), Ui.dp(c, 2));
        View meta = t;
        View mark = showTime ? lineMark(m.sub) : null;
        if (mark != null) { // أيقونة الخط فوق الوقت، تعرف الرسالة على أي خط
            LinearLayout mc = Ui.col(c);
            mc.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 13));
            mp.bottomMargin = Ui.dp(c, 2);
            mc.addView(mark, mp);
            mc.addView(t);
            meta = mc;
        }
        if (in) { row.addView(b); row.addView(meta); }
        else { row.addView(meta); row.addView(b); }
        outer.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP));

        if (!in && m.type == Sms.SENT && isLastOut(pos)) {
            String st = m.status == 0 ? "تم التسليم" : m.status == 32 ? "أُرسلت" : m.status >= 64 ? "لم تُسلَّم" : null;
            if (st != null) {
                TextView s = Ui.text(c, st, 11.5f, m.status >= 64 ? Ui.RED : Ui.DATE, false);
                s.setGravity(Gravity.END);
                s.setPadding(0, Ui.dp(c, 2), Ui.dp(c, 4), 0);
                outer.addView(s, Ui.lp(Ui.MATCH, Ui.WRAP));
            }
        }
        if (m.type == Sms.FAILED || m.type == Sms.OUTBOX || m.type == Sms.QUEUED) {
            TextView s = Ui.text(c, m.type == Sms.FAILED ? "لم تُرسل · المس الرسالة لإعادة الإرسال" : "جارٍ الإرسال…", 11.5f, m.type == Sms.FAILED ? Ui.RED : Ui.DATE, false);
            s.setGravity(Gravity.END);
            s.setPadding(0, Ui.dp(c, 2), 0, 0);
            outer.addView(s, Ui.lp(Ui.MATCH, Ui.WRAP));
        }

        // أزرار سريعة تحت الرسائل الواردة: نسخ الرمز، اشحن الكرت
        if (in) {
            LinearLayout chips = Ui.row(c);
            String code = Parse.otp(m.body);
            if (code != null) chips.addView(chip("نسخ الرمز " + code, true, v -> { Notify.copy(this, "رمز", code); Ui.toast(this, "تم نسخ " + code); }));
            String card = Parse.cardCode(m.body);
            if (card != null) {
                String ussd = Parse.rechargeUssd(Parse.operator(m.body), card);
                if (ussd != null) chips.addView(chip("اشحن الكرت", true, v -> startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(ussd))))));
                chips.addView(chip("نسخ الكرت", false, v -> { Notify.copy(this, "كرت", card); Ui.toast(this, "تم نسخ رقم الكرت"); }));
            }
            if (chips.getChildCount() > 0) {
                chips.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 2));
                outer.addView(chips);
            }
        }
        return outer;
    }

    /** أيقونة الخط الصغيرة جنب وقت الرسالة (لما يكون في الجوال أكثر من خط). */
    private View lineMark(int sub) {
        if (lineCount < 0) {
            List<Sims.Line> ls = Sims.lines(this);
            lineCount = ls.size();
            lineNames.clear();
            for (Sims.Line l : ls) lineNames.put(l.id, l.name);
        }
        if (lineCount < 2 || sub < 0 || !lineNames.containsKey(sub)) return null;
        LineIcon proto = iconCache.get(sub);
        if (proto == null) { proto = LineIcon.of(this, sub); iconCache.put(sub, proto); }
        View v = new View(this);
        v.setBackground(proto.copy());
        v.setContentDescription("على خط " + lineNames.get(sub));
        return v;
    }

    /** آخر رسالة مرسلة في المحادثة (حالة التسليم تظهر تحتها فقط، مثل سامسونق). */
    private boolean isLastOut(int pos) {
        for (int k = pos + 1; k < items.size(); k++)
            if (items.get(k) instanceof Sms.Msg && !((Sms.Msg) items.get(k)).incoming()) return false;
        return true;
    }

    private TextView chip(String s, boolean accent, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 13, accent ? (Ui.dark ? 0xFF7FD3B6 : 0xFF11604F) : Ui.CHIP_TEXT, false);
        t.setBackground(Ui.round(accent ? (Ui.dark ? 0xFF143D35 : 0xFFE4F4F0) : Ui.CHIP, Ui.dp(this, 16)));
        t.setPadding(Ui.dp(this, 13), Ui.dp(this, 6), Ui.dp(this, 13), Ui.dp(this, 6));
        LinearLayout.LayoutParams p = Ui.lp(Ui.WRAP, Ui.WRAP);
        p.setMarginEnd(Ui.dp(this, 8));
        t.setLayoutParams(p);
        t.setOnClickListener(l);
        return t;
    }

    private void resend(Sms.Msg m) {
        Receivers.FAST.execute(() -> {
            try { getContentResolver().delete(Uri.withAppendedPath(Sms.ALL, "" + m.id), null, null); } catch (Exception ignored) { }
            Sms.send(this, address, m.body, Sims.forAddress(this, address));
            ui.post(() -> load(true));
        });
    }

    private void msgMenu(View anchor, Sms.Msg m) {
        String code = Parse.otp(m.body);
        List<String> it = new ArrayList<>();
        it.add("نسخ النص");
        if (code != null) it.add("نسخ الرمز " + code);
        boolean starred = Db.get(this).isStarred(m.id);
        it.add(starred ? "إزالة النجمة" : "تمييز بنجمة");
        it.add("ترجمة");
        it.add("إعادة توجيه");
        it.add("مشاركة");
        it.add("حذف");
        Ui.popup(anchor, it.toArray(new String[0]), i -> {
            String s = it.get(i);
            if (s.equals("نسخ النص")) { Notify.copy(this, "رسالة", m.body); Ui.toast(this, "تم النسخ"); }
            else if (s.startsWith("نسخ الرمز")) { Notify.copy(this, "رمز", code); Ui.toast(this, "تم نسخ " + code); }
            else if (s.equals("تمييز بنجمة") || s.equals("إزالة النجمة")) { Db.get(this).star(m, !starred); Ui.toast(this, starred ? "أُزيلت النجمة" : "أُضيفت للرسائل المميزة"); }
            else if (s.equals("ترجمة")) translate(m.body);
            else if (s.equals("إعادة توجيه")) startActivity(new Intent(this, ComposeActivity.class).putExtra("body", m.body));
            else if (s.equals("مشاركة")) startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, m.body), "مشاركة"));
            else if (s.equals("حذف")) Receivers.FAST.execute(() -> { Sms.delete(this, m); ui.post(() -> load(false)); });
        });
    }

    void translate(String text) {
        Intent i = new Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, text)
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true).setPackage("com.google.android.apps.translate");
        try { startActivity(i); return; } catch (Exception ignored) { }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://translate.google.com/?sl=auto&tl=ar&text=" + Uri.encode(text))));
        } catch (Exception e) { Ui.toast(this, "لا يوجد تطبيق ترجمة"); }
    }

    private void plusMenu(View anchor) {
        String[] it = {"رسالة مجدولة", "رد سريع", "إدراج آخر رمز تحقق"};
        Ui.popup(anchor, it, i -> {
            if (i == 0) scheduleText(input.getText().toString());
            else if (i == 1) {
                List<String> q = Db.get(this).quick();
                Ui.choose(this, "رد سريع", q.toArray(new String[0]), k -> { input.setText(q.get(k)); input.setSelection(input.length()); });
            } else {
                String code = Prefs.get(this).getString("last_code", null);
                if (code != null) input.append(code); else Ui.toast(this, "لا يوجد رمز");
            }
        });
    }

    void scheduleText(String text) {
        Schedule.ask(this, address, text, () -> { input.setText(""); Ui.toast(this, "تمت الجدولة"); });
    }

    private void updateSimBadge() {
        int sub = Sims.forAddress(this, address);
        boolean roam = Sims.isRoamLine(this, sub);
        List<Sims.Line> lines = Sims.lines(this);
        int idx = 0;
        for (int k = 0; k < lines.size(); k++) if (lines.get(k).id == sub) idx = k;
        simBadge.setText("");
        simBadge.setBackground(LineIcon.of(this, sub));
        simBadge.setContentDescription("خط الإرسال: " + Sims.name(this, sub) + (roam ? " (خط التجوال)" : ""));
        simBadge.setVisibility(lines.size() > 1 || roam ? View.VISIBLE : View.GONE);
        if (input != null) input.setContentDescription(roam ? "رسالة عبر خط التجوال" : "رسالة عبر " + Sims.name(this, sub));
    }

    private void chooseLine() {
        List<Sims.Line> lines = Sims.lines(this);
        if (lines.isEmpty()) { Ui.toast(this, "لا توجد خطوط"); return; }
        String[] n = new String[lines.size() + 1];
        n[0] = "الافتراضي (خط التجوال)";
        for (int i = 0; i < lines.size(); i++) n[i + 1] = lines.get(i).name;
        Ui.choose(this, "خط هذه المحادثة", n, i -> {
            Db.get(this).setFlag(address, "sub", i == 0 ? -1 : lines.get(i - 1).id);
            updateSimBadge();
        });
    }

    private void contactMenu(View anchor) {
        boolean known = Contacts.name(this, address) != null;
        Ui.popup(anchor, new String[]{"اتصال", "نسخ الرقم", known ? "عرض جهة الاتصال" : "إضافة لجهات الاتصال"}, i -> {
            if (i == 0) startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(address))));
            else if (i == 1) { Notify.copy(this, "رقم", address); Ui.toast(this, "تم نسخ الرقم"); }
            else {
                Intent add = new Intent(android.provider.ContactsContract.Intents.SHOW_OR_CREATE_CONTACT, Uri.parse("tel:" + address));
                try { startActivity(add); } catch (Exception ignored) { }
            }
        });
    }

    private void chatMenu(View anchor) {
        Db.Flags f = Db.get(this).flags(address);
        List<String> it = new ArrayList<>();
        it.add("بحث في المحادثة");
        it.add("جدولة رسالة");
        it.add("خط هذه المحادثة");
        it.add(f.locked ? "إلغاء القفل بالبصمة" : "قفل بالبصمة");
        it.add(f.favorite ? "إزالة من المفضلة" : "إضافة للمفضلة");
        it.add("إخفاء المحادثة");
        if (Build.VERSION.SDK_INT >= 30) it.add("فتح كفقاعة عائمة");
        it.add("حظر الرقم");
        it.add("حذف المحادثة");
        Ui.popup(anchor, it.toArray(new String[0]), i -> {
            String s = it.get(i);
            Db db = Db.get(this);
            switch (s) {
                case "بحث في المحادثة": startActivity(new Intent(this, SearchActivity.class).putExtra("thread", thread)); break;
                case "جدولة رسالة": scheduleText(input.getText().toString()); break;
                case "خط هذه المحادثة": chooseLine(); break;
                case "إضافة للمفضلة": case "إزالة من المفضلة": db.setFlag(address, "favorite", !f.favorite); Widgets.updateAll(this); Ui.toast(this, "تم"); break;
                case "إخفاء المحادثة": Lock.pin(this, () -> { db.setFlag(address, "hidden", true); finish(); }); break;
                case "فتح كفقاعة عائمة": bubbleNow(); break;
                case "حظر الرقم": blockNumber(); break;
                case "حذف المحادثة":
                    Ui.dialog(this, "حذف المحادثة؟", null, "حذف", () -> Receivers.FAST.execute(() -> { Sms.deleteThread(this, thread); ui.post(this::finish); }), "إلغاء");
                    break;
                default:
                    Lock.auth(this, f.locked ? "إلغاء القفل" : "قفل المحادثة", () -> { db.setFlag(address, "locked", !f.locked); Ui.toast(this, f.locked ? "أُلغي القفل" : "المحادثة مقفلة"); }, null);
            }
        });
    }

    private void blockNumber() {
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, address);
            getContentResolver().insert(android.provider.BlockedNumberContract.BlockedNumbers.CONTENT_URI, v);
            Ui.toast(this, "تم حظر الرقم");
        } catch (Exception e) { Ui.toast(this, "الحظر يحتاج أن يكون رسائلي التطبيق الافتراضي"); }
    }

    private void bubbleNow() {
        Prefs.set(this, Prefs.BUBBLES, true);
        List<Sms.Msg> m = Sms.messages(this, thread);
        String last = m.isEmpty() ? "" : m.get(m.size() - 1).body;
        Notify.incoming(this, thread, address, last, System.currentTimeMillis(), Parse.PERSON);
        Ui.toast(this, "المس الفقاعة لفتح المحادثة فوق أي تطبيق");
        finish();
    }
}
