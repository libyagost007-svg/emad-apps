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
import android.os.SystemClock;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.URLSpan;
import android.text.util.Linkify;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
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
    static final String UNDO_SECS = "undo_secs";
    private LinearLayout head, inputBarView, undoBar, searchBar, navBar;
    // التراجع عن الإرسال
    private Sms.Msg pending; private long pendingStart; private int pendingSecs; private boolean pendingFromInput;
    private Ring undoRing, pendingRing; private TextView undoText, undoLine, pendingSecsText; private View undoIcon;
    private final Runnable undoTick = this::tickUndo;
    private List<Sms.Msg> loaded = new ArrayList<>();
    // البحث داخل المحادثة
    private boolean searching; private EditText searchField; private TextView navCount, navSub; private Icons navUp, navDown;
    private final List<long[]> hits = new ArrayList<>(); // {رقم الرسالة، البداية، النهاية}
    private int hit = -1; private String query = "";
    private final Runnable runSearch = this::doSearch;
    // 1.24: لمسة على أي رقم وقت البحث تنسخه، ومكان عدد النتائج لوطة يأكد ويفتح باقي خيارات الرقم
    private LinearLayout copyBar, navText; private TextView copyMore; private TextView copyValue, copyLabel; private Find.Item copied; private Sms.Msg copiedMsg;
    private final Runnable hideCopied = this::hideCopyBar;
    // فتح المحادثة على رسالة (تذكير أو ملخص)
    private long focusMsg = -1, flashMsg = -1; private String startQuery;
    private long downAt, linkTapAt; private boolean fullLoaded;
    long thread = -1;
    String address;
    private ListView list;
    private EditText input;
    private LinearLayout tools;
    private Icons sendBtn, voiceBtn;
    private long flushedAt;
    // تأثير «الفقاعة»: أي رسالة طلعت مرة، وأي رسائل لسه تنبعت (عشان نعرف وقت تتأكد أو تفشل)
    private Sms.Msg risen; private long riseNext; private String riseKey; private boolean riseStarted;
    private long confirmAfter; // آخر رسالة بعثناها: تاخذ الصح حتى لو الشبكة أكدتها قبل ما تنرسم الدائرة
    private final java.util.Set<Long> sending = new java.util.HashSet<>(), confirmed = new java.util.HashSet<>();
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
        focusMsg = i.getLongExtra("focus", -1);
        startQuery = i.getStringExtra("q");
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

    @Override protected void onDestroy() { super.onDestroy(); ui.removeCallbacks(hideCopied); try { unregisterReceiver(refresh); } catch (Exception ignored) { } }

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
        head = Ui.row(this);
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
        searchBar = buildSearchBar();
        searchBar.setVisibility(View.GONE);
        col.addView(searchBar);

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

        undoBar = buildUndoBar();
        undoBar.setVisibility(View.GONE);
        col.addView(undoBar);
        inputBarView = (LinearLayout) inputBar();
        col.addView(inputBarView);
        navBar = buildNavBar();
        navBar.setVisibility(View.GONE);
        col.addView(navBar);
        root.addView(col);
        setContentView(root);
        updateSimBadge();
    }

    /** شريط الكتابة: صوت، خانة فيها الإيموجي، ثم + والكاميرا والمعرض، ويظهر زر الإرسال عند الكتابة. */
    private View inputBar() {
        LinearLayout bar = Ui.row(this);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 10));
        // زر الصوت ياخذ مكان زر الإرسال لما يخلص العد: لمسة جت متأخرة شوية على «أرسل الآن» ما تفتحش الكتابة بالصوت
        voiceBtn = Ui.iconButton(this, Icons.VOICE, "كتابة بالصوت", v -> { if (SystemClock.uptimeMillis() - flushedAt > 900) voice(); });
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
        tools.addView(Ui.iconButton(this, Icons.PLUS, "خيارات الإرسال", this::plusMenu));
        tools.addView(Ui.iconButton(this, Icons.CAMERA, "الكاميرا", v -> noMms()));
        tools.addView(Ui.iconButton(this, Icons.GALLERY, "المعرض", v -> noMms()));
        bar.addView(tools);


        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) {
                updateSendBtn();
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

    /** زر الإرسال يبان لما فيه نص، أو والرسالة تستنى مهلة التراجع (باش تقدر تبعثها توا). */
    private void updateSendBtn() {
        if (sendBtn == null || input == null) return;
        boolean has = input.getText().toString().trim().length() > 0 || pending != null;
        sendBtn.setVisibility(has ? View.VISIBLE : View.GONE);
        voiceBtn.setVisibility(has ? View.GONE : View.VISIBLE);
        sendBtn.setContentDescription(pending != null && input.getText().toString().trim().isEmpty() ? "أرسل الآن" : "إرسال");
    }

    private void send() {
        String text = input.getText().toString().trim();
        // وقت العد وخانة الكتابة فاضية: نفس الزر يبعث الرسالة المستنية توا من غير ما يستنى باقي المهلة
        if (text.isEmpty()) { if (pending != null) flushPending(); return; }
        Tones.confirmLine(this, address, sub -> sendVia(text, sub, true));
    }

    /** إرسال نص من غير خانة الكتابة (الموقع مثلاً): نفس تأكيد الخط والتراجع. */
    void sendText(String text) { Tones.confirmLine(this, address, sub -> sendVia(text, sub, false)); }

    /** بعد اختيار الخط: الرسالة تستنى مهلة التراجع، وبعدها تطلع ويطلع صوت الإرسال. */
    private void sendVia(String text, int sub, boolean fromInput) {
        if (fromInput) input.setText("");
        int secs = Prefs.get(this).getInt(UNDO_SECS, 5);
        if (secs <= 0 || searching) { riseNext = System.currentTimeMillis() - 2000; doSend(text, sub); return; }
        flushPending();
        Sms.Msg p = new Sms.Msg();
        p.id = -2; p.thread = thread; p.address = address; p.body = text; p.date = System.currentTimeMillis();
        p.type = Sms.QUEUED; p.sub = sub; p.status = -1;
        pending = p; pendingSecs = secs; pendingFromInput = fromInput; pendingStart = SystemClock.uptimeMillis();
        undoLine.setText("عبر " + Sims.name(this, sub));
        undoIcon.setBackground(LineIcon.of(this, sub));
        undoRing.set(1f);
        undoText.setText(waitText(secs));
        undoBar.setVisibility(View.VISIBLE);
        show(loaded, true);
        list.post(() -> list.setSelection(items.size() - 1)); // الشريط صغّر القائمة: نرجع لآخر رسالة
        ui.removeCallbacks(undoTick);
        ui.postDelayed(undoTick, 100);
        updateSendBtn();
    }

    /** نستنى القائمة تستقر (الانتقال لآخر رسالة)، وبعدها نحرّك الفقاعة اللي على الشاشة فعلاً. */
    private void startRise(String key) {
        riseKey = key; riseStarted = false;
        ui.postDelayed(() -> {
            if (!key.equals(riseKey) || riseStarted) return;
            riseStarted = true;
            for (int i = 0; i < list.getChildCount(); i++) {
                Object tag = list.getChildAt(i).getTag();
                if (tag instanceof Object[] && key.equals(((Object[]) tag)[0])) {
                    View bv = (View) ((Object[]) tag)[1];
                    if (bv.getVisibility() == View.INVISIBLE) bv.setVisibility(View.VISIBLE);
                    SendFx.rise(bv, input);
                    return;
                }
            }
            adapter.notifyDataSetChanged(); // ما لقيناهاش على الشاشة: تبان في مكانها من غير حركة
        }, 80);
    }

    private static String waitText(int secs) {
        return "تُرسل خلال " + (secs == 1 ? "ثانية" : secs == 2 ? "ثانيتين" : secs + " ثوانٍ");
    }

    private void tickUndo() {
        if (pending == null) return;
        long el = SystemClock.uptimeMillis() - pendingStart, total = pendingSecs * 1000L;
        if (el >= total) { flushPending(); return; }
        float f = 1f - el / (float) total;
        // الدائرة بس تتحرك؛ النص ثابت، باش قارئ الشاشة ما يتلخبطش بتحديث كل لحظة
        undoRing.set(f);
        if (pendingRing != null) pendingRing.set(f);
        ui.postDelayed(undoTick, 100);
    }

    /** المهلة خلصت (أو قفلت المحادثة): الرسالة تطلع توا. */
    private void flushPending() {
        if (pending == null) return;
        Sms.Msg p = pending;
        pending = null;
        flushedAt = SystemClock.uptimeMillis();
        ui.removeCallbacks(undoTick);
        if (undoBar != null) undoBar.setVisibility(View.GONE);
        doSend(p.body, p.sub);
        updateSendBtn();
    }

    private void undo() {
        if (pending == null) return;
        Sms.Msg p = pending;
        pending = null;
        ui.removeCallbacks(undoTick);
        undoBar.setVisibility(View.GONE);
        show(loaded, false);
        if (pendingFromInput) {
            input.setText(p.body);
            input.setSelection(input.length());
            input.requestFocus();
        }
        updateSendBtn();
        Ui.toast(this, "لم يتم الإرسال");
    }

    private void doSend(String text, int sub) {
        confirmAfter = System.currentTimeMillis() - 3000;
        Tones.playSend(this, sub);
        Receivers.FAST.execute(() -> {
            long t = Sms.send(this, address, text, sub);
            if (thread < 0) thread = t;
            ui.post(() -> load(true));
        });
    }

    @Override protected void onStop() { super.onStop(); flushPending(); }

    @Override public void onBackPressed() {
        if (searching) { exitSearch(); return; }
        super.onBackPressed();
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != LocSend.REQ) return;
        if (LocSend.allowed(this)) LocSend.start(this, this::sendText);
        else Ui.toast(this, "لا يمكن تحديد موقعك بدون إذن الموقع");
    }

    /** شريط «تُرسل بعد 4 ثوانٍ · تراجع» فوق خانة الكتابة. */
    private LinearLayout buildUndoBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackground(Ui.round(0xFF2A2A2E, Ui.dp(this, 20)));
        bar.setElevation(Ui.dp(this, 4));
        bar.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        undoRing = new Ring(this, 0xFF5FD3BD, 0xFF4A4A50);
        bar.addView(undoRing, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        LinearLayout tx = Ui.col(this);
        tx.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        undoText = Ui.text(this, "", 15, 0xFFFFFFFF, false);
        tx.addView(undoText);
        LinearLayout ln = Ui.row(this);
        undoLine = Ui.text(this, "", 12.5f, 0xFFB9B9C0, false);
        ln.addView(undoLine);
        undoIcon = new View(this);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(this, 11), Ui.dp(this, 12));
        ip.setMarginStart(Ui.dp(this, 5));
        ln.addView(undoIcon, ip);
        tx.addView(ln);
        bar.addView(tx, Ui.lpw(1));
        TextView u = Ui.text(this, "تراجع", 16.5f, 0xFF8DB6FF, true);
        u.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        u.setContentDescription("تراجع عن الإرسال");
        Ui.ripple(u, true);
        u.setOnClickListener(v -> undo());
        bar.addView(u);
        LinearLayout wrap = Ui.row(this);
        wrap.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        wrap.addView(bar, Ui.lpw(1));
        return wrap;
    }

    /** دائرة العد التنازلي. */
    static final class Ring extends View {
        private float frac = 1f; private final int color, track;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Ring(Context c, int color, int track) { super(c); this.color = color; this.track = track; }
        void set(float f) { frac = Math.max(0, Math.min(1, f)); invalidate(); }
        @Override protected void onDraw(android.graphics.Canvas cv) {
            float s = Math.min(getWidth(), getHeight()), sw = s * 0.12f;
            android.graphics.RectF r = new android.graphics.RectF(sw / 2 + (getWidth() - s) / 2, sw / 2 + (getHeight() - s) / 2,
                    (getWidth() + s) / 2 - sw / 2, (getHeight() + s) / 2 - sw / 2);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            p.setColor(track);
            cv.drawOval(r, p);
            p.setColor(color);
            cv.drawArc(r, -90, 360 * frac, false, p);
        }
    }

    // ---------------- البحث داخل المحادثة ----------------
    private LinearLayout buildSearchBar() {
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        bar.addView(Ui.iconButton(this, Icons.BACK, "إغلاق البحث", v -> exitSearch()));
        LinearLayout f = Ui.row(this);
        f.setBackground(Ui.round(Ui.dark ? 0xFF1F1F21 : 0xFFF0F0F2, Ui.dp(this, 22)));
        f.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        Icons mag = new Icons(this, Icons.SEARCH, Ui.SUB);
        f.addView(mag, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        searchField = new EditText(this);
        searchField.setBackground(null);
        searchField.setHint("بحث في المحادثة");
        searchField.setHintTextColor(Ui.SUB);
        searchField.setTextColor(Ui.TEXT);
        searchField.setTextSize(16.5f);
        searchField.setSingleLine(true);
        searchField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchField.setPadding(Ui.dp(this, 8), Ui.dp(this, 9), Ui.dp(this, 8), Ui.dp(this, 9));
        searchField.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        searchField.setContentDescription("خانة البحث في المحادثة");
        searchField.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            public void onTextChanged(CharSequence x, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { ui.removeCallbacks(runSearch); ui.postDelayed(runSearch, 220); }
        });
        searchField.setOnEditorActionListener((v, id, ev) -> { ui.removeCallbacks(runSearch); doSearch(); hideKeyboard(); return true; });
        f.addView(searchField, Ui.lpw(1));
        Icons clear = new Icons(this, Icons.CLOSE, Ui.SUB);
        clear.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        clear.setContentDescription("مسح البحث");
        clear.setOnClickListener(v -> searchField.setText(""));
        f.addView(clear, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        bar.addView(f, Ui.lpw(1));
        return bar;
    }

    private LinearLayout buildNavBar() {
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 14));
        LinearLayout tx = Ui.col(this);
        navCount = Ui.text(this, "", 17, Ui.TEXT, true);
        navCount.setContentDescription("عدد النتائج");
        tx.addView(navCount);
        navSub = Ui.text(this, "", 12.5f, Ui.SUB, false);
        tx.addView(navSub);
        navText = tx;
        FrameLayout slot = new FrameLayout(this);
        slot.addView(tx, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER_VERTICAL));
        copyBar = buildCopyBar();
        copyBar.setVisibility(View.GONE);
        slot.addView(copyBar, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER_VERTICAL));
        bar.addView(slot, Ui.lpw(1));
        navUp = navButton(Icons.UP, "النتيجة السابقة", v -> { if (hit > 0) { hit--; afterHitChange(); } });
        navDown = navButton(Icons.DOWN, "النتيجة التالية", v -> { if (hit < hits.size() - 1) { hit++; afterHitChange(); } });
        bar.addView(navUp);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44));
        dp.setMarginStart(Ui.dp(this, 10));
        bar.addView(navDown, dp);
        return bar;
    }

    private Icons navButton(int icon, String desc, View.OnClickListener l) {
        Icons b = new Icons(this, icon, Ui.TOGGLE_ON);
        b.setPadding(Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11), Ui.dp(this, 11));
        b.setBackground(Ui.oval(Ui.dark ? 0xFF1E2A45 : 0xFFE9EFFD));
        b.setContentDescription(desc);
        b.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        b.setOnClickListener(l);
        return b;
    }

    /** «تم نسخ الرقم» مكان «2 من 2»: ما تغطي أي رسالة وما تحرك القائمة. معاها «خيارات» (اتصال، مشاركة…). */
    private LinearLayout buildCopyBar() {
        LinearLayout bar = Ui.row(this);
        bar.addView(new Icons(this, Icons.CHECK, Ui.SENT), new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        LinearLayout tx = Ui.col(this);
        tx.setOnClickListener(v -> copyOptions()); // الرقم نفسه يفتح الخيارات: هدف أكبر، وما تغطيه معاينة النسخ اللي يطلعها النظام في الزاوية
        tx.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 6), 0);
        copyValue = Ui.text(this, "", 17, Ui.TEXT, true);
        copyValue.setSingleLine(true);
        copyValue.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        copyValue.setTextDirection(View.TEXT_DIRECTION_LTR);
        copyValue.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        tx.addView(copyValue, Ui.lp(Ui.MATCH, Ui.WRAP));
        copyLabel = Ui.oneLine(Ui.text(this, "", 12.5f, Ui.SUB, false));
        tx.addView(copyLabel, Ui.lp(Ui.MATCH, Ui.WRAP));
        tx.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bar.addView(tx, Ui.lpw(1));
        TextView more = Ui.text(this, "خيارات", 14.5f, Ui.TOGGLE_ON, true);
        more.setGravity(Gravity.CENTER);
        more.setPadding(Ui.dp(this, 13), 0, Ui.dp(this, 13), 0);
        more.setBackground(Ui.round(Ui.dark ? 0xFF1E2A45 : 0xFFE9EFFD, Ui.dp(this, 20)));
        more.setContentDescription("خيارات الرقم المنسوخ");
        Ui.ripple(more, true);
        more.setOnClickListener(v -> copyOptions());
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.dp(this, 40));
        mp.setMarginEnd(Ui.dp(this, 10));
        bar.addView(more, mp);
        copyMore = more;
        return bar;
    }

    /** وقت البحث: لمسة وحدة تنسخ الرقم. */
    private void copyNow(Find.Item it, Sms.Msg m) {
        copyItem(it, m);
        copied = it; copiedMsg = m;
        copyMore.measure(0, 0);
        // المساحة جنب السهمين. لو الرقم ما يبانش كامل بخط واضح (شاشة ضيقة، خط كبير، رقم طويل) ياخذ مكانهم هالثواني
        int arrows = Ui.dp(this, 44 + 10 + 44), room = navBar.getWidth() - navBar.getPaddingLeft() - navBar.getPaddingRight() - arrows - copyMore.getMeasuredWidth() - Ui.dp(this, 22 + 8 + 6 + 10 + 3);
        String label = "تم نسخ " + it.label();
        boolean tight = !fit(copyLabel, label, 12.5f, 11, room) | !fit(copyValue, it.value, 17, 14, room);
        if (tight) { fit(copyLabel, label, 12.5f, 10, room + arrows); fit(copyValue, it.value, 17, 11, room + arrows); }
        navUp.setVisibility(tight ? View.GONE : View.VISIBLE);
        navDown.setVisibility(tight ? View.GONE : View.VISIBLE);
        navText.setVisibility(View.INVISIBLE);
        copyBar.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideCopied);
        ui.postDelayed(hideCopied, 5000);
        adapter.notifyDataSetChanged();
    }

    /** يصغر الخط لين يبان النص كامل في المساحة. يرجع false لو ما كفاتش حتى بأصغر خط. */
    private static boolean fit(TextView t, String s, float max, float min, int room) {
        float z = max;
        t.setTextSize(z);
        while (t.getPaint().measureText(s) > room && z > min) { z = Math.max(min, z - 0.5f); t.setTextSize(z); }
        t.setText(s);
        return t.getPaint().measureText(s) <= room;
    }

    private void copyOptions() { Find.Item it = copied; Sms.Msg m = copiedMsg; hideCopyBar(); if (it != null) itemSheet(it, m); }

    private void hideCopyBar() {
        ui.removeCallbacks(hideCopied);
        if (copied == null) return;
        copied = null; copiedMsg = null;
        copyBar.setVisibility(View.GONE);
        navText.setVisibility(View.VISIBLE);
        navUp.setVisibility(View.VISIBLE);
        navDown.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    /** رمز التحقق ورقم الكرت ينتسخوا «حساسين» زي أزرارهم، وباقي الأرقام عادي. */
    private void copyItem(Find.Item it, Sms.Msg m) {
        String code = Parse.otp(m.body);
        if (it.type == Find.CARD || code != null && code.equals(it.value.replaceAll("\\D", ""))) Notify.copySecret(this, it.label(), it.value);
        else Notify.copy(this, it.label(), it.value);
    }

    void enterSearch(String q) {
        flushPending();
        searching = true;
        head.setVisibility(View.GONE);
        searchBar.setVisibility(View.VISIBLE);
        inputBarView.setVisibility(View.GONE);
        navBar.setVisibility(View.VISIBLE);
        searchField.setText(q == null ? "" : q);
        searchField.setSelection(searchField.length());
        searchField.requestFocus();
        if (q == null || q.isEmpty()) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(searchField, 0);
        doSearch();
    }

    private void exitSearch() {
        searching = false;
        hideCopyBar();
        hits.clear(); hit = -1; query = "";
        hideKeyboard();
        searchBar.setVisibility(View.GONE);
        navBar.setVisibility(View.GONE);
        head.setVisibility(View.VISIBLE);
        inputBarView.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private void hideKeyboard() {
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(searchField.getWindowToken(), 0);
    }

    private void doSearch() {
        if (!searching) return;
        query = searchField.getText().toString().trim();
        hits.clear();
        if (!query.isEmpty()) {
            for (Object o : items) {
                if (!(o instanceof Sms.Msg)) continue;
                Sms.Msg m = (Sms.Msg) o;
                for (int[] r : ArSearch.find(m.body, query)) hits.add(new long[]{m.id, r[0], r[1]});
            }
        }
        hit = hits.size() - 1; // الأحدث أولاً
        afterHitChange();
    }

    /** رسائل جديدة وصلت والبحث مفتوح: نعيد البحث ونبقى على نفس النتيجة. */
    private void searchAgain() {
        if (query.isEmpty()) return;
        long[] cur = hit >= 0 && hit < hits.size() ? hits.get(hit) : null;
        hits.clear();
        for (Object o : items) {
            if (!(o instanceof Sms.Msg)) continue;
            Sms.Msg m = (Sms.Msg) o;
            for (int[] r : ArSearch.find(m.body, query)) hits.add(new long[]{m.id, r[0], r[1]});
        }
        hit = hits.size() - 1;
        if (cur != null) for (int k = 0; k < hits.size(); k++) if (hits.get(k)[0] == cur[0] && hits.get(k)[1] == cur[1]) hit = k;
        navCount.setText(hits.isEmpty() ? "لا توجد نتائج" : (hit + 1) + " من " + hits.size());
        navUp.setAlpha(hit > 0 ? 1f : 0.35f);
        navDown.setAlpha(hit >= 0 && hit < hits.size() - 1 ? 1f : 0.35f);
        adapter.notifyDataSetChanged();
    }

    private void afterHitChange() {
        hideCopyBar();
        if (hits.isEmpty()) {
            navCount.setText(query.isEmpty() ? "اكتب كلمة" : "لا توجد نتائج");
            navSub.setText(query.isEmpty() ? "تتلوّن في المحادثة نفسها" : "«" + query + "» غير موجودة في المحادثة");
        } else {
            navCount.setText((hit + 1) + " من " + hits.size());
            navSub.setText("نتائج «" + query + "» في المحادثة");
        }
        navUp.setAlpha(hit > 0 ? 1f : 0.35f);
        navDown.setAlpha(hit >= 0 && hit < hits.size() - 1 ? 1f : 0.35f);
        adapter.notifyDataSetChanged();
        if (hit >= 0) scrollToMsg(hits.get(hit)[0]);
    }

    private void scrollToMsg(long id) {
        for (int i = 0; i < items.size(); i++) {
            Object o = items.get(i);
            if (o instanceof Sms.Msg && ((Sms.Msg) o).id == id) {
                final int pos = i;
                list.post(() -> list.setSelectionFromTop(pos, Math.max(0, list.getHeight() / 3)));
                return;
            }
        }
    }

    void load(boolean scroll) {
        if (thread < 0) return;
        if (items.isEmpty()) show(Sms.messages(this, thread, 60), true); // فوري مثل سامسونق
        Receivers.FAST.execute(() -> {
            List<Sms.Msg> m = Sms.messages(this, thread);
            ui.post(() -> { fullLoaded = true; show(m, scroll); });
        });
    }

    private void show(List<Sms.Msg> m, boolean scroll) {
        {
            loaded = m;
            if (pending != null) { m = new ArrayList<>(m); m.add(pending); }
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
            boolean focused = false;
            if (focusMsg >= 0 && fullLoaded) { // فتح المحادثة على رسالة معيّنة (تذكير، ملخص، بحث)
                for (Object o : items) if (o instanceof Sms.Msg && ((Sms.Msg) o).id == focusMsg) focused = true;
                if (focused) {
                    flashMsg = focusMsg;
                    scrollToMsg(focusMsg);
                    ui.postDelayed(() -> { flashMsg = -1; adapter.notifyDataSetChanged(); }, 2500);
                }
                focusMsg = -1;
            }
            if (!focused && !searching && focusMsg < 0 && (scroll || atBottom)) list.setSelection(items.size() - 1);
            if (searching) searchAgain();
            else if (startQuery != null && fullLoaded) {
                String q = startQuery; startQuery = null;
                long want = flashMsg;
                enterSearch(q);
                if (want >= 0) for (int k = 0; k < hits.size(); k++) if (hits.get(k)[0] == want) { hit = k; afterHitChange(); break; }
            }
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
        if (!in && CallReply.isReplyMsg(c, m.id)) {
            TextView tag = Ui.text(c, "رد على مكالمة رفضتها", 12, Ui.dark ? 0xFF8FE3D3 : 0xFF0D7D6B, true);
            tag.setBackground(Ui.round(Ui.dark ? 0xFF16332D : 0xFFE9F7F4, Ui.dp(c, 10)));
            tag.setPadding(Ui.dp(c, 9), Ui.dp(c, 2), Ui.dp(c, 9), Ui.dp(c, 3));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
            tl.gravity = Gravity.END;
            tl.bottomMargin = Ui.dp(c, 4);
            outer.addView(tag, tl);
        }
        LinearLayout row = Ui.row(c);
        row.setGravity((in ? Gravity.START : Gravity.END) | Gravity.BOTTOM);

        TextView b = Ui.text(c, decorate(m, in), 16.5f, in ? Ui.RECV_TEXT : Ui.SENT_TEXT, false);
        b.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_LTR);
        boolean current = searching && hit >= 0 && hits.get(hit)[0] == m.id;
        android.graphics.drawable.GradientDrawable bg = Ui.round(in ? Ui.RECV : Ui.SENT, Ui.dp(c, 20));
        if (current || m.id == flashMsg) bg.setStroke(Ui.dp(c, 2.5f), 0xFFFF9F1C);
        b.setPadding(Ui.dp(c, 15), Ui.dp(c, 9), Ui.dp(c, 15), Ui.dp(c, 10));
        b.setLineSpacing(0, 1.1f);
        b.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.72f));
        b.setTextIsSelectable(false);
        b.setLinkTextColor(in ? Ui.LINK : 0xFFFFFFFF);
        b.setHighlightColor(0x00000000);
        b.setOnTouchListener(this::linkTouch);
        b.setOnLongClickListener(v -> { if (m != pending) msgMenu(v, m); return true; });
        b.setOnClickListener(v -> { if (m.type == Sms.FAILED && SystemClock.uptimeMillis() - linkTapAt > 600) resend(m); });
        View bubbleView = b;
        double[] loc = m == pending ? null : Find.location(m.body);
        if (loc != null) { // موقع: خريطة صغيرة فوق الرابط
            LinearLayout card = Ui.col(c);
            card.setBackground(bg);
            card.setPadding(Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6));
            MapThumb map = new MapThumb(c, 16);
            map.set(loc[0], loc[1], -1, false);
            map.setContentDescription("خريطة الموقع");
            map.setOnClickListener(v -> LocSend.open(this, loc[0], loc[1]));
            map.setOnLongClickListener(v -> { msgMenu(v, m); return true; });
            card.addView(map, new LinearLayout.LayoutParams(Ui.dp(c, 236), Ui.dp(c, 120)));
            b.setPadding(Ui.dp(c, 8), Ui.dp(c, 7), Ui.dp(c, 8), Ui.dp(c, 3));
            b.setMaxWidth(Ui.dp(c, 236));
            card.addView(b, new LinearLayout.LayoutParams(Ui.dp(c, 236), Ui.WRAP));
            if (in) {
                View line = new View(c);
                line.setBackgroundColor(Ui.dark ? 0xFF3A3A3C : 0xFFDCDCE0);
                LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(Ui.MATCH, 1);
                lp0.setMargins(Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 4), 0);
                card.addView(line, lp0);
                TextView open = Ui.text(c, "فتح في الخرائط", 14.5f, Ui.LINK, true);
                open.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 4));
                open.setOnClickListener(v -> LocSend.open(this, loc[0], loc[1]));
                card.addView(open, new LinearLayout.LayoutParams(Ui.dp(c, 236), Ui.WRAP));
            }
            bubbleView = card;
        } else b.setBackground(bg);
        if (m == pending) bubbleView.setAlpha(0.5f);
        if (!in && m.type == Sms.FAILED && loc == null) b.setBackground(Ui.round(Ui.RED, Ui.dp(c, 20)));
        // «الفقاعة»: الرسالة الجديدة تطلع من خانة الكتابة لمكانها، مرة وحدة بس
        String key = m == pending ? "p" + m.date : "i" + m.id;
        if (m == pending && risen != pending) { risen = pending; startRise(key); }
        else if (!in && m != pending && riseNext > 0 && m.date >= riseNext && isLastOut(pos)) { riseNext = 0; startRise(key); }
        if (key.equals(riseKey) && !riseStarted && SendFx.on()) bubbleView.setVisibility(View.INVISIBLE);
        outer.setTag(new Object[]{key, bubbleView});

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
        if (!in && m != pending && (m.type == Sms.OUTBOX || m.type == Sms.QUEUED)) { sending.add(m.id); mark = new SendFx.Spinner(c, Ui.SENT); }
        else if (!in && m.type == Sms.SENT && (sending.remove(m.id) || (confirmAfter > 0 && m.date >= confirmAfter && isLastOut(pos) && !confirmed.contains(m.id)))) {
            confirmAfter = 0; confirmed.add(m.id); mark = new SendFx.Check(c, Ui.SENT, true);
        }
        else if (!in && m.type == Sms.SENT && confirmed.contains(m.id)) mark = new SendFx.Check(c, Ui.SENT, false); // تقعد الصح ظاهرة
        else if (!in && m.type == Sms.FAILED && sending.remove(m.id)) SendFx.shake(bubbleView);
        if (m == pending) { // دائرة العد التنازلي مكان الوقت
            t.setText("");
            pendingSecsText = t;
            pendingRing = new Ring(c, Ui.SENT, Ui.dark ? 0xFF3A3A3C : 0xFFD9D9DE);
            mark = pendingRing;
        }
        if (mark != null) { // أيقونة الخط فوق الوقت، تعرف الرسالة على أي خط
            LinearLayout mc = Ui.col(c);
            mc.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            boolean big = m == pending || mark instanceof SendFx.Spinner || mark instanceof SendFx.Check;
            LinearLayout.LayoutParams mp = big ? new LinearLayout.LayoutParams(Ui.dp(c, 16), Ui.dp(c, 16)) : new LinearLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 13));
            mp.bottomMargin = Ui.dp(c, 2);
            mc.addView(mark, mp);
            mc.addView(t);
            meta = mc;
        }
        if (in) { row.addView(bubbleView); row.addView(meta); }
        else { row.addView(meta); row.addView(bubbleView); }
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
        if (m != pending && (m.type == Sms.FAILED || m.type == Sms.OUTBOX || m.type == Sms.QUEUED)) {
            TextView s = Ui.text(c, m.type == Sms.FAILED ? "لم يتم الإرسال · المس الرسالة لإعادة الإرسال" : "جارٍ الإرسال…", 11.5f, m.type == Sms.FAILED ? Ui.RED : Ui.DATE, false);
            s.setGravity(Gravity.END);
            s.setPadding(0, Ui.dp(c, 2), 0, 0);
            outer.addView(s, Ui.lp(Ui.MATCH, Ui.WRAP));
        }

        // أزرار سريعة تحت الرسائل الواردة: نسخ الرمز، اشحن الكرت
        if (in) {
            LinearLayout chips = Ui.row(c);
            String code = Parse.otp(m.body);
            if (code != null) chips.addView(chip("نسخ الرمز " + code, true, v -> { Notify.copySecret(this, "رمز", code); Ui.toast(this, "تم نسخ " + code); }));
            String card = Parse.cardCode(m.body);
            if (card != null) {
                String ussd = Parse.rechargeUssd(Parse.operator(m.body), card);
                if (ussd != null) chips.addView(chip("اشحن الكرت", true, v -> startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(ussd))))));
                chips.addView(chip("نسخ الكرت", false, v -> { Notify.copySecret(this, "كرت", card); Ui.toast(this, "تم نسخ رقم الكرت"); }));
            }
            if (chips.getChildCount() > 0) {
                chips.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 2));
                outer.addView(chips);
            }
        }
        return outer;
    }

    /** نص الرسالة: الروابط، والأرقام اللي تنضغط (حساب، تلفون، مبلغ)، وتلوين نتائج البحث. */
    /** رسالة موقع: الرابط في سطر لحاله ومن اليسار لليمين، باش ما يتكسرش وسط الكلام العربي. */
    static String shownText(String body) {
        if (Find.location(body) == null) return body;
        java.util.regex.Matcher u = java.util.regex.Pattern.compile("(?i)(?:https?://|www\\.|geo:)\\S+").matcher(body);
        if (!u.find()) return body;
        String before = body.substring(0, u.start()).replaceAll("\\s+$", "");
        return (before.isEmpty() ? "" : before + "\n") + "\u2066" + u.group() + "\u2069" + body.substring(u.end());
    }

    private CharSequence decorate(Sms.Msg m, boolean in) {
        String shown = m == pending ? m.body : shownText(m.body);
        SpannableString sp = new SpannableString(shown);
        if (m == pending) return sp;
        Linkify.addLinks(sp, Linkify.WEB_URLS);
        int color = in ? Ui.LINK : 0xFFFFFFFF;
        URLSpan[] links = sp.getSpans(0, sp.length(), URLSpan.class);
        // رسالة ما انبعتتش: لمستها تعيد الإرسال، فأرقامها القصيرة تقعد نص عادي برا البحث
        for (Find.Item it : !searching && m.type == Sms.FAILED ? Find.items(shown) : Find.all(shown, searching, in)) {
            boolean link = false;
            for (URLSpan l : links) if (it.start < sp.getSpanEnd(l) && it.end > sp.getSpanStart(l)) link = true;
            if (link) continue; // الرابط يقعد رابط
            sp.setSpan(new ClickableSpan() {
                @Override public void onClick(View w) { if (searching) copyNow(it, m); else itemSheet(it, m); }
                @Override public void updateDrawState(TextPaint ds) { ds.setUnderlineText(true); ds.setColor(color); }
            }, it.start, it.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (searching && copied != null && copiedMsg != null && copiedMsg.id == m.id && copied.end <= sp.length()) // الرقم اللي انتسخ يبان مظلل
            sp.setSpan(new BackgroundColorSpan(in ? (Ui.dark ? 0x668AB4F8 : 0x332F5FD0) : 0x55FFFFFF), copied.start, copied.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (searching && !query.isEmpty()) {
            // رقم النتيجة الحالية داخل هذه الرسالة (أول، ثاني…)
            int curK = -1, k0 = 0;
            for (int k = 0; k < hits.size(); k++) {
                if (hits.get(k)[0] != m.id) continue;
                if (k == hit) curK = k0;
                k0++;
            }
            List<int[]> rs = ArSearch.find(shown, query);
            for (int k = 0; k < rs.size(); k++) {
                int[] h = rs.get(k);
                sp.setSpan(new BackgroundColorSpan(k == curK ? 0xFFFF9F1C : 0xFFFFE47A), h[0], h[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sp.setSpan(new ForegroundColorSpan(0xFF111111), h[0], h[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return sp;
    }

    /** لمسة قصيرة على رقم أو رابط تفتحه، والضغط المطوّل يبقى لقائمة الرسالة. */
    private boolean linkTouch(View v, MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) downAt = e.getEventTime();
        else if (e.getAction() == MotionEvent.ACTION_UP && e.getEventTime() - downAt < ViewConfiguration.getLongPressTimeout()) {
            TextView t = (TextView) v;
            Layout l = t.getLayout();
            if (l != null && t.getText() instanceof Spanned) {
                int x = (int) e.getX() - t.getTotalPaddingLeft() + t.getScrollX();
                int y = (int) e.getY() - t.getTotalPaddingTop() + t.getScrollY();
                int line = l.getLineForVertical(y);
                ClickableSpan[] cs = {};
                if (x >= l.getLineLeft(line) && x <= l.getLineRight(line)) {
                    int off = l.getOffsetForHorizontal(line, x);
                    cs = ((Spanned) t.getText()).getSpans(off, off, ClickableSpan.class);
                }
                ClickableSpan c = cs.length > 0 ? cs[0] : searching ? near(t, l, x, y) : null;
                if (c != null) { linkTapAt = SystemClock.uptimeMillis(); c.onClick(t); }
            }
        }
        return false;
    }

    /** الأرقام القصيرة صعب تنلمس بالضبط: أقرب رقم على بعد 10dp من الصبع. */
    private ClickableSpan near(TextView t, Layout l, int x, int y) {
        Spanned s = (Spanned) t.getText();
        android.graphics.Path path = new android.graphics.Path(); android.graphics.RectF r = new android.graphics.RectF();
        float best = Ui.dp(this, 10); ClickableSpan hitSpan = null;
        for (ClickableSpan c : s.getSpans(0, s.length(), ClickableSpan.class)) {
            int a = s.getSpanStart(c), b = s.getSpanEnd(c);
            if (c instanceof URLSpan || l.getLineForOffset(a) != l.getLineForOffset(b)) continue;
            l.getSelectionPath(a, b, path);
            path.computeBounds(r, true);
            float d = Math.max(Math.max(r.left - x, x - r.right), Math.max(r.top - y, y - r.bottom));
            if (d <= best) { best = d; hitSpan = c; }
        }
        return hitSpan;
    }

    /** نافذة الرقم: نسخ ومشاركة، وللتلفون اتصال ورسالة وحفظ. */
    private void itemSheet(Find.Item it, Sms.Msg m) {
        LinearLayout box = Ui.col(this);
        TextView v = Ui.text(this, it.type == Find.AMOUNT ? it.value + " د.ل" : it.value, 23, Ui.TEXT, true);
        v.setTextDirection(it.type == Find.AMOUNT ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        v.setTextIsSelectable(true);
        box.addView(v, Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout row = Ui.row(this);
        TextView copy = Lines.button(this, "نسخ", true);
        copy.setContentDescription("نسخ " + it.label());
        TextView share = Lines.button(this, "مشاركة", false);
        LinearLayout.LayoutParams p1 = Ui.lpw(1);
        p1.setMarginEnd(Ui.dp(this, 8));
        row.addView(copy, p1);
        row.addView(share, Ui.lpw(1));
        LinearLayout.LayoutParams rp = Ui.lp(Ui.MATCH, Ui.WRAP);
        rp.topMargin = Ui.dp(this, 14);
        box.addView(row, rp);
        android.app.AlertDialog[] d = new android.app.AlertDialog[1];
        if (it.type == Find.PHONE) {
            LinearLayout r2 = Ui.row(this);
            String[] acts = {"اتصال", "رسالة", "حفظ"};
            for (int k = 0; k < acts.length; k++) {
                final int idx = k;
                TextView a = Lines.button(this, acts[k], false);
                a.setContentDescription(acts[k] + " " + it.value);
                a.setOnClickListener(x -> {
                    d[0].dismiss();
                    try {
                        if (idx == 0) startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(it.value))));
                        else if (idx == 1) startActivity(new Intent(this, ChatActivity.class).putExtra("address", it.value));
                        else startActivity(new Intent(android.provider.ContactsContract.Intents.SHOW_OR_CREATE_CONTACT, Uri.parse("tel:" + it.value)));
                    } catch (Exception ignored) { }
                });
                LinearLayout.LayoutParams lp = Ui.lpw(1);
                if (k < acts.length - 1) lp.setMarginEnd(Ui.dp(this, 8));
                r2.addView(a, lp);
            }
            LinearLayout.LayoutParams r2p = Ui.lp(Ui.MATCH, Ui.WRAP);
            r2p.topMargin = Ui.dp(this, 8);
            box.addView(r2, r2p);
        }
        if (it.type == Find.AMOUNT) {
            TextView n = Ui.start(Ui.text(this, "ينسخ الرقم بدون «د.ل»", 12.5f, Ui.SUB, false));
            n.setPadding(0, Ui.dp(this, 8), 0, 0);
            box.addView(n);
        }
        copy.setOnClickListener(x -> { d[0].dismiss(); copyItem(it, m); Ui.toast(this, "تم نسخ " + it.label()); });
        share.setOnClickListener(x -> {
            d[0].dismiss();
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, it.value), "مشاركة"));
        });
        d[0] = Ui.dialog(this, it.label(), box, null, null, "إغلاق");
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
        Db.Rem rem = Remind.pending(this, m.id);
        it.add(rem != null ? "إلغاء التذكير (" + Rows.when(this, rem.at) + ")" : "ذكّرني لاحقاً");
        it.add("ترجمة");
        it.add("إعادة توجيه");
        it.add("مشاركة");
        it.add("حذف");
        Ui.popup(anchor, it.toArray(new String[0]), i -> {
            String s = it.get(i);
            if (s.equals("نسخ النص")) { Notify.copy(this, "رسالة", m.body); Ui.toast(this, "تم النسخ"); }
            else if (s.startsWith("نسخ الرمز")) { Notify.copySecret(this, "رمز", code); Ui.toast(this, "تم نسخ " + code); }
            else if (s.equals("تمييز بنجمة") || s.equals("إزالة النجمة")) { Db.get(this).star(m, !starred); Ui.toast(this, starred ? "أُزيلت النجمة" : "أُضيفت للرسائل المميزة"); }
            else if (s.equals("ذكّرني لاحقاً")) Remind.sheet(this, m);
            else if (s.startsWith("إلغاء التذكير") && rem != null) { Receivers.FAST.execute(() -> Remind.cancel(this, rem.id)); Ui.toast(this, "أُلغي التذكير"); }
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
        String[] it = {"رسالة مجدولة", "رد سريع", "إدراج آخر رمز تحقق", "إرسال موقعي"};
        Ui.popup(anchor, it, i -> {
            if (i == 0) scheduleText(input.getText().toString());
            else if (i == 1) {
                List<String> q = Db.get(this).quick();
                Ui.choose(this, "رد سريع", q.toArray(new String[0]), k -> { input.setText(q.get(k)); input.setSelection(input.length()); });
            } else if (i == 2) {
                String code = Prefs.get(this).getString("last_code", null);
                if (code != null) input.append(code); else Ui.toast(this, "لا يوجد رمز");
            } else LocSend.start(this, this::sendText);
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
        simBadge.setContentDescription("خط الإرسال: " + Sims.name(this, sub));
        simBadge.setVisibility(lines.size() > 1 || roam ? View.VISIBLE : View.GONE);
        if (input != null) input.setContentDescription("رسالة عبر " + Sims.name(this, sub));
    }

    private void chooseLine() {
        List<Sims.Line> lines = Sims.lines(this);
        if (lines.isEmpty()) { Ui.toast(this, "لا توجد خطوط"); return; }
        String[] n = new String[lines.size() + 1];
        n[0] = "الافتراضي (" + Sims.name(this, Sims.roamingLine(this)) + ")";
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
                case "بحث في المحادثة": enterSearch(""); break;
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
        int sub = m.isEmpty() ? -1 : m.get(m.size() - 1).sub;
        if (sub < 0) sub = Sims.forAddress(this, address);
        Notify.incoming(this, thread, address, last, System.currentTimeMillis(), Parse.PERSON, sub);
        Ui.toast(this, "المس الفقاعة لفتح المحادثة فوق أي تطبيق");
        finish();
    }
}
