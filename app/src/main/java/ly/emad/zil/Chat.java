package ly.emad.zil;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** داخل المحادثة: الرسائل مقروءة عندك فقط، الأرقام كأزرار نسخ، الصوتيات لنص، والملخص. */
public class Chat extends Activity {
    String pkg, conv;
    LinearLayout list, summaryBox, info;
    TextView turnOn;
    int limit = 400;
    String stamp = "";
    final Handler ui = new Handler(Looper.getMainLooper());
    /** رسالة جديدة والمحادثة مفتوحة: تظهر في مكانها دون خروج ودخول. */
    private final BroadcastReceiver changed = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { ui.removeCallbacks(refresh); ui.postDelayed(refresh, 300); }
    };
    private final Runnable refresh = () -> { if (!Db.get(this).stamp(pkg, conv).equals(stamp)) load(); };
    ScrollView sc;
    MediaPlayer player;
    final List<Extract.Hit> allHits = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Prefs.apply(this);
        Ui.statusBars(this);
        pkg = getIntent().getStringExtra("pkg");
        conv = getIntent().getStringExtra("conv");
        if (pkg == null || conv == null) { finish(); return; }

        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout head = Ui.row(this);
        head.setBackgroundColor(Ui.BAR);
        head.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        TextView back = Ui.text(this, "›", 30, Ui.bold, Ui.GOLD);
        back.setGravity(Gravity.CENTER);
        back.setMinWidth(Ui.dp(this, 44)); back.setMinHeight(Ui.dp(this, 44));
        back.setContentDescription("رجوع");
        back.setClickable(true);
        back.setOnClickListener(v -> finish());
        head.addView(back);
        LinearLayout t = Ui.col(this);
        t.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 8), 0);
        TextView name = Ui.text(this, Main.display(conv), 17, Ui.bold, Ui.TEXT);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(name);
        TextView sub = Ui.text(this, "مقروءة لديك فقط · لا يُبلَّغ المرسل", 12, Ui.med, Ui.MINT);
        sub.setPadding(0, Ui.dp(this, 4), 0, 0);
        t.addView(sub);
        head.addView(t, Ui.weight());
        root.addView(head);

        // المعلومة ثابتة فوق، والأزرار كلها تحت عند الإبهام
        info = Ui.col(this);
        info.setBackgroundColor(Ui.BAR);
        root.addView(info, Ui.lp(-1, -2));

        sc = new ScrollView(this);
        LinearLayout body = Ui.col(this);
        body.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 16));
        summaryBox = Ui.col(this);
        body.addView(summaryBox);
        list = Ui.col(this);
        body.addView(list);
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout foot = Ui.col(this);
        foot.setBackgroundColor(Ui.BAR);
        foot.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 14));
        turnOn = Ui.button(this, "تفعيل رسائل الغرف المكتومة", Ui.GOLD, Ui.INK, 0);
        turnOn.setOnClickListener(v -> Prefs.openGroups(this));
        turnOn.setVisibility(View.GONE);
        foot.addView(turnOn, Ui.margins(this, -1, -2, 0, 0, 0, 8));
        LinearLayout bottom = Ui.row(this);
        TextView copyAll = Ui.button(this, "نسخ كل الأرقام", Ui.FIELD, Ui.TEXT, Ui.LINE);
        copyAll.setOnClickListener(v -> {
            if (allHits.isEmpty()) Ui.toast(this, "لا توجد أرقام في المحادثة.");
            else Ui.copy(this, "أرقام", Extract.joinAll(allHits));
        });
        bottom.addView(copyAll, Ui.weight());
        bottom.addView(gap());
        TextView done = Ui.button(this, "تم الرد", Ui.FIELD, Ui.MINT, Ui.LINE);
        done.setOnClickListener(v -> { Db.get(this).markHandled(pkg, conv); Ui.toast(this, "أُزيلت من «غير مردود عليها»"); });
        bottom.addView(done, Ui.weight());
        bottom.addView(gap());
        TextView sum = Ui.button(this, "ملخص", Ui.GOLD, Ui.INK, 0);
        sum.setOnClickListener(v -> summarize(sum));
        bottom.addView(sum, Ui.weight());
        foot.addView(bottom);
        TextView open = Ui.button(this, "فتح في واتساب", Ui.GREEN, Ui.INK, 0);
        open.setOnClickListener(v -> openWhatsApp());
        foot.addView(open, Ui.margins(this, -1, -2, 0, 8, 0, 0));
        root.addView(foot);
        setContentView(root);
    }

    View gap() { View v = new View(this); v.setLayoutParams(Ui.lp(Ui.dp(this, 8), 1)); return v; }

    @Override protected void onResume() {
        super.onResume();
        registerReceiver(changed, new IntentFilter(Main.CHANGED), RECEIVER_NOT_EXPORTED);
        WaWidget.get(this).fresh(false);
        load();
    }

    @Override protected void onPause() {
        super.onPause();
        try { unregisterReceiver(changed); } catch (RuntimeException ignored) { }
        ui.removeCallbacks(refresh);
        if (player != null) { player.release(); player = null; }
    }

    void load() {
        // من يقرأ رسالة قديمة لا تقفز به الشاشة إلى الأسفل
        final boolean first = stamp.isEmpty();
        final int y = sc.getScrollY();
        final boolean atEnd = first || sc.getChildAt(0).getHeight() - sc.getHeight() - y < Ui.dp(this, 80);
        stamp = Db.get(this).stamp(pkg, conv);
        list.removeAllViews();
        allHits.clear();
        showSummary();
        Db db = Db.get(this);
        List<Db.Msg> ms = db.messages(pkg, conv, limit);
        if (ms.isEmpty()) {
            TextView e = Ui.text(this, "لا توجد رسائل محفوظة.", 15, Ui.reg, Ui.MUTED);
            e.setGravity(Gravity.CENTER);
            list.addView(e);
        }
        showInfo(ms);
        if (ms.size() >= limit) {
            TextView older = Ui.chip(this, "عرض رسائل أقدم", 0, Ui.GOLD);
            older.setOnClickListener(v -> {
                int below = sc.getChildAt(0).getHeight() - sc.getScrollY();
                limit += 400; load();
                sc.post(() -> sc.scrollTo(0, Math.max(0, sc.getChildAt(0).getHeight() - below))); // يبقى حيث كان يقرأ
            });
            LinearLayout.LayoutParams p = Ui.margins(this, -2, -2, 0, 0, 0, 8);
            p.gravity = Gravity.CENTER_HORIZONTAL;
            list.addView(older, p);
        }
        String lastDay = "";
        for (Db.Msg m : ms) {
            String day = m.w == RowTime.NONE ? "وقت غير معروف" : Ui.dateTime(m.ts).split(" ")[0]; // يوم الهاتف، لا يوم غرينتش
            if (!day.equals(lastDay)) {
                lastDay = day;
                TextView d = Ui.text(this, day, 12, Ui.med, Ui.DIM);
                d.setGravity(Gravity.CENTER);
                d.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
                d.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
                list.addView(d, Ui.lp(-1, -2));
            }
            list.addView(bubble(m));
        }
        sc.post(() -> { if (atEnd) sc.fullScroll(View.FOCUS_DOWN); else sc.scrollTo(0, y); });
    }

    /** آخر ما وصل من الغرفة إشارات فقط: هذا شكل الغرفة المكتومة في واتساب. */
    static boolean mutedLikely(boolean group, List<Db.Msg> ms) {
        if (!group || ms.isEmpty()) return false;
        int n = 0;
        for (int i = ms.size() - 1; i >= 0 && n < 3; i--) {
            if (ms.get(i).me) continue;
            if (!ms.get(i).mention) return false;
            n++;
        }
        return n > 0;
    }

    void showInfo(List<Db.Msg> ms) {
        info.removeAllViews();
        boolean muted = mutedLikely(Db.get(this).isGroup(pkg, conv), ms), on = WaWidget.on(this);
        String why = WaWidget.get(this).problem();
        turnOn.setText(on ? "عرض السبب" : "تفعيل رسائل الغرف المكتومة");
        turnOn.setVisibility(muted && (!on || why != null) && !pkg.endsWith(":dual") ? View.VISIBLE : View.GONE);
        if (!muted) return;
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        c.setBackground(Ui.round(this, Ui.AMBER_BG, 0xFF8A6A2E, 16));
        c.addView(Ui.text(this, "لا تصل كل رسائل هذه الغرفة", 14, Ui.bold, Ui.AMBER));
        TextView t = Ui.text(this, pkg.endsWith(":dual") ? MUTED + " ولا يتيح أندرويد أداة النسخة المزدوجة لتطبيق آخر." : !on ? MUTED : why != null ? why : WAITING, 13, Ui.reg, 0xFFF1E6CE);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        c.addView(t);
        info.addView(c, Ui.margins(this, -1, -2, 12, 0, 12, 12));
    }
    static final String MUTED = "يبدو أن الغرفة مكتومة في واتساب، فلا يصل إشعارها إلا عند الإشارة إليك، ولذلك تظهر هنا رسائل الإشارة وحدها.";

    static final String WAITING = "قراءة الغرف المكتومة مفعّلة، وتظهر هنا رسائل الغرفة غير المقروءة في واتساب. ما قرأته في واتساب قبل أن يراه ظِل لا يصل.";

    View bubble(Db.Msg m) {
        LinearLayout b = Ui.col(this);
        b.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 8));
        int fill = m.deleted ? Ui.AMBER_BG : m.me ? 0xFF1B3A2C : Ui.CARD2;
        b.setBackground(Ui.round(this, fill, m.deleted ? 0xFF8A6A2E : 0, 18));
        List<Extract.Hit> hits = Parse.TEXT.equals(m.kind) && m.text != null ? Extract.find(m.text) : new ArrayList<>();
        int maxW = getResources().getDisplayMetrics().widthPixels * 82 / 100;
        // العرض يتبع النص نفسه. كل ابن بعرض «الأب» داخل أب يتبع أبناءه كان يُقاس عريضًا ثم يُضيَّق بارتفاعه القديم، فتُقص أسطره
        boolean wide = !hits.isEmpty() || Parse.VOICE.equals(m.kind);
        LinearLayout.LayoutParams p = Ui.margins(this, wide ? maxW : -2, -2, 0, 4, 0, 4);
        p.gravity = m.me ? Gravity.END : Gravity.START;
        b.setLayoutParams(p);
        b.setMinimumWidth(Ui.dp(this, 140));
        int in = maxW - b.getPaddingLeft() - b.getPaddingRight();

        if (m.deleted) {
            add(b, Ui.text(this, m.unseen ? "حذفها المرسل قبل وصول نصها" : "حذفها المرسل · محفوظة لديك", 11, Ui.bold, Ui.AMBER), in);
        }
        if (m.mention) {
            TextView t = Ui.text(this, "أشار إليك", 11, Ui.bold, Ui.GOLD);
            t.setPadding(0, 0, 0, Ui.dp(this, 4));
            add(b, t, in);
        }
        boolean group = !m.me && m.sender != null && !m.sender.isEmpty() && !m.sender.equals(conv);
        if (group) {
            TextView s = Ui.text(this, Main.display(m.sender), 12, Ui.bold, Main.avatarColor(m.sender));
            s.setPadding(0, Ui.dp(this, m.deleted ? 4 : 0), 0, Ui.dp(this, 4));
            add(b, s, in);
        }

        if (Parse.VOICE.equals(m.kind)) {
            b.addView(voiceRow(m));
        } else if (!Parse.TEXT.equals(m.kind)) {
            add(b, mediaRow(m, in), in);
        }
        if (Parse.TEXT.equals(m.kind) && m.text != null && !m.text.isEmpty()) {
            TextView tv = Ui.text(this, highlight(m.text, hits), 15, Ui.reg, m.deleted ? 0xFFF1E6CE : Ui.TEXT);
            tv.setTextIsSelectable(true);
            tv.setPadding(0, Ui.dp(this, 2), 0, 0);
            add(b, tv, in);
            for (Extract.Hit h : hits) {
                allHits.add(h);
                b.addView(hitRow(this, h), Ui.margins(this, -1, -2, 0, 8, 0, 0));
            }
        }
        if (m.text != null && (m.w == 0 ? m.text.length() >= LIMIT : m.text.length() > 40 && Parse.cut(m.text))) {
            TextView t = Ui.text(this, "نص طويل · بقيته في واتساب", 11, Ui.bold, Ui.AMBER);
            t.setPadding(0, Ui.dp(this, 6), 0, 0);
            add(b, t, in);
        }
        TextView time = Ui.text(this, m.w >= RowTime.DAY ? "بلا ساعة" : Ui.clock(m.ts), 11, Ui.reg, Ui.DIM);
        time.setPadding(0, Ui.dp(this, 6), 0, 0);
        LinearLayout.LayoutParams tp = Ui.lp(-2, -2);
        tp.gravity = Gravity.END;
        b.addView(time, tp);
        return b;
    }

    /** أندرويد يقص نص الإشعار عند هذا الطول. */
    static final int LIMIT = 1024;

    private static void add(LinearLayout b, View v, int maxW) {
        if (v instanceof TextView) ((TextView) v).setMaxWidth(maxW);
        b.addView(v, Ui.lp(-2, -2));
    }

    static CharSequence highlight(String text, List<Extract.Hit> hits) {
        SpannableString s = new SpannableString(text);
        for (Extract.Hit h : hits) {
            if (h.end > text.length()) continue;
            s.setSpan(new ForegroundColorSpan(Ui.GOLD_HI), h.start, h.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new BackgroundColorSpan(0x22D9B66E), h.start, h.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    /** صف رقم مستخرج: نوعه، الرقم نظيف، نسخ، واتصال وواتساب للهاتف. */
    static View hitRow(Activity a, Extract.Hit h) {
        // الرقم كاملًا في سطر وحده، والأزرار تحته: في سطر واحد كان الرقم يُختصر إلى «09…0»
        LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        box.setBackground(Ui.round(a, 0xFF0A1E16, Ui.LINE, 12));
        LinearLayout top = Ui.row(a), r = Ui.row(a);
        box.addView(top, Ui.lp(-1, -2));
        box.addView(r, Ui.margins(a, -1, -2, 0, 8, 0, 0));
        int color = h.kind == Extract.Kind.ACCOUNT ? Ui.GOLD : h.kind == Extract.Kind.IBAN ? Ui.BLUE : Ui.MINT;
        TextView k = Ui.text(a, h.label(), 11, Ui.bold, color);
        k.setMinWidth(Ui.dp(a, 52));
        top.addView(k);
        TextView v = Ui.text(a, "\u200E" + h.value, 15, Ui.bold, Ui.TEXT);
        v.setTextDirection(View.TEXT_DIRECTION_LTR);
        v.setPadding(Ui.dp(a, 6), 0, Ui.dp(a, 6), 0);
        top.addView(v, Ui.weight());
        TextView copy = Ui.chip(a, "نسخ", color, Ui.INK);
        copy.setContentDescription("نسخ " + h.value);
        copy.setOnClickListener(x -> Ui.copy(a, h.label(), h.value));
        r.addView(copy);
        if (h.isPhone()) {
            TextView call = Ui.chip(a, "اتصال", 0, Ui.MINT);
            call.setOnClickListener(x -> {
                try { a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + h.value))); }
                catch (RuntimeException e) { Ui.toast(a, "لا يوجد تطبيق اتصال"); }
            });
            r.addView(call, Ui.margins(a, -2, -2, 6, 0, 0, 0));
            TextView wa = Ui.chip(a, "واتساب", 0, Ui.MINT);
            wa.setOnClickListener(x -> {
                try { a.startActivity(WhatsAppFinder.chatIntent(h.international().substring(1))); }
                catch (RuntimeException e) { Ui.toast(a, "واتساب غير مثبّت"); }
            });
            r.addView(wa, Ui.margins(a, -2, -2, 6, 0, 0, 0));
        }
        return box;
    }

    View voiceRow(Db.Msg m) {
        LinearLayout box = Ui.col(this);
        LinearLayout r = Ui.row(this);
        Db.Media f = Db.get(this).nearest(pkg.replace(":dual", ""), Parse.VOICE, m.ts);
        TextView play = Ui.text(this, "▶", 16, Ui.bold, Ui.INK);
        play.setGravity(Gravity.CENTER);
        play.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        play.setBackground(Ui.round(this, f == null ? Ui.LINE : Ui.GREEN, 0, 20));
        play.setContentDescription("تشغيل");
        r.addView(play, Ui.lp(Ui.dp(this, 40), Ui.dp(this, 40)));
        TextView d = Ui.text(this, "رسالة صوتية " + (m.dur == null ? "" : m.dur), 14, Ui.med, Ui.SOFT);
        d.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        r.addView(d, Ui.weight());
        box.addView(r);
        if (f == null) {
            TextView no = Ui.text(this, Saver.allowed() ? "لم يُنزَّل الملف في واتساب بعد" : "فعّل «الوصول إلى كل الملفات» لحفظ الصوتيات", 12, Ui.reg, Ui.DIM);
            no.setPadding(0, Ui.dp(this, 6), 0, 0);
            box.addView(no);
            return box;
        }
        play.setOnClickListener(v -> play(f.path));
        if (f.transcript != null && !f.transcript.isEmpty()) {
            LinearLayout t = Ui.col(this);
            t.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            t.setBackground(Ui.round(this, 0xFF0A1E16, 0, 10));
            t.addView(Ui.text(this, "النص", 11, Ui.bold, Ui.GOLD));
            List<Extract.Hit> hits = Extract.find(f.transcript);
            TextView tx = Ui.text(this, highlight(f.transcript, hits), 14, Ui.reg, Ui.SOFT);
            tx.setTextIsSelectable(true);
            tx.setPadding(0, Ui.dp(this, 4), 0, 0);
            t.addView(tx);
            box.addView(t, Ui.margins(this, -1, -2, 0, 8, 0, 0));
            for (Extract.Hit h : hits) { allHits.add(h); box.addView(hitRow(this, h), Ui.margins(this, -1, -2, 0, 6, 0, 0)); }
        } else {
            TextView tr = Ui.chip(this, "تحويل إلى نص", Ui.GOLD, Ui.INK);
            tr.setOnClickListener(v -> Main.transcribe(this, f.path, tr, this::load));
            LinearLayout.LayoutParams p = Ui.margins(this, -2, -2, 0, 8, 0, 0);
            box.addView(tr, p);
        }
        return box;
    }

    View mediaRow(Db.Msg m, int maxW) {
        LinearLayout r = Ui.col(this);
        String label = Parse.IMAGE.equals(m.kind) ? "صورة" : Parse.VIDEO.equals(m.kind) ? "فيديو"
                : Parse.DOC.equals(m.kind) ? "مستند" : "ملصق";
        TextView t = Ui.text(this, m.text == null ? label : m.text, 15, Ui.reg, Ui.TEXT);
        add(r, t, maxW);
        if (Parse.STICKER.equals(m.kind)) return r;
        Db.Media f = Db.get(this).nearest(pkg.replace(":dual", ""), m.kind, m.ts);
        if (f == null) return r;
        LinearLayout btns = Ui.row(this);
        TextView open = Ui.chip(this, "عرض", 0, Ui.SOFT);
        open.setOnClickListener(v -> Files.open(this, new File(f.path)));
        btns.addView(open);
        if (Parse.IMAGE.equals(m.kind)) {
            TextView ocr = Ui.chip(this, "استخراج النص", Ui.GOLD, Ui.INK);
            ocr.setOnClickListener(v -> startActivity(new Intent(this, OcrScreen.class).putExtra("path", f.path)));
            btns.addView(ocr, Ui.margins(this, -2, -2, 8, 0, 0, 0));
        }
        r.addView(btns, Ui.margins(this, -2, -2, 0, 8, 0, 0));
        return r;
    }

    void play(String path) {
        if (player != null) { player.release(); player = null; return; }
        try {
            player = new MediaPlayer();
            player.setDataSource(path);
            player.setOnCompletionListener(mp -> { mp.release(); player = null; });
            player.prepare();
            player.start();
        } catch (Exception e) {
            Ui.toast(this, "تعذّر تشغيل الملف");
            if (player != null) { player.release(); player = null; }
        }
    }

    void showSummary() {
        summaryBox.removeAllViews();
        String[] s = Db.get(this).summary(pkg, conv);
        if (s == null) return;
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        c.setBackground(Ui.round(this, 0xFF14110A, 0xFF4A3B1C, 18));
        LinearLayout h = Ui.row(this);
        h.addView(Ui.text(this, "الملخص", 14, Ui.bold, Ui.GOLD_HI), Ui.weight());
        h.addView(Ui.text(this, Ui.dateTime(Long.parseLong(s[1])), 11, Ui.reg, 0xFFB49A62));
        c.addView(h);
        TextView t = Ui.text(this, s[0], 14, Ui.reg, 0xFFE8DFC9);
        t.setTextIsSelectable(true);
        t.setPadding(0, Ui.dp(this, 8), 0, 0);
        c.addView(t);
        summaryBox.addView(c, Ui.margins(this, -1, -2, 0, 0, 0, 10));
    }

    void summarize(TextView btn) {
        if (!Ai.ready(this)) {
            Ui.toast(this, "أضف مفتاح Gemini من الإعدادات لتلخيص المحادثات.");
            startActivity(new Intent(this, Settings.class));
            return;
        }
        List<Db.Msg> ms = Db.get(this).messages(pkg, conv, 300);
        if (ms.isEmpty()) return;
        StringBuilder sb = new StringBuilder(Ai.SUMMARY_PROMPT);
        for (Db.Msg m : ms) {
            String who = m.me ? "أنا" : (m.sender == null || m.sender.isEmpty() ? conv : m.sender);
            String txt = Parse.VOICE.equals(m.kind) ? "[رسالة صوتية]" : m.text;
            Db.Media f = Parse.VOICE.equals(m.kind) ? Db.get(this).nearest(pkg.replace(":dual", ""), Parse.VOICE, m.ts) : null;
            if (f != null && f.transcript != null) txt = "[صوتية] " + f.transcript;
            sb.append(Ui.dateTime(m.ts)).append(" - ").append(who).append(": ")
                    .append(m.deleted ? "(محذوفة) " : "").append(txt).append('\n');
        }
        btn.setEnabled(false);
        btn.setText("جارٍ…");
        new Thread(() -> {
            String out = null, err = null;
            try { out = Ai.text(this, sb.toString()); }
            catch (Ai.AiException e) { err = e.getMessage(); }
            final String o = out, er = err;
            runOnUiThread(() -> {
                btn.setEnabled(true);
                btn.setText("ملخص");
                if (er != null) { Ui.toast(this, er); return; }
                Db.get(this).saveSummary(pkg, conv, o);
                showSummary();
                sc.post(() -> sc.smoothScrollTo(0, 0));
            });
        }).start();
    }

    void openWhatsApp() {
        String p = pkg.replace(":dual", "");
        try {
            if (Parse.isPhoneTitle(conv)) {
                startActivity(WhatsAppFinder.chatIntent(Parse.phoneFromTitle(conv).substring(1)).setPackage(p));
                return;
            }
            Intent i = getPackageManager().getLaunchIntentForPackage(p);
            if (i != null) startActivity(i);
            else Ui.toast(this, "واتساب غير مثبّت");
        } catch (RuntimeException e) {
            Ui.toast(this, "تعذّر فتح واتساب");
        }
    }
}
