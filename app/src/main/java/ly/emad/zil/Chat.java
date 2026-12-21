package ly.emad.zil;

import android.app.Activity;
import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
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
    LinearLayout list, summaryBox;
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
        TextView sub = Ui.text(this, "مقروءة عندك فقط · المرسل ما يعرفش", 12, Ui.med, Ui.MINT);
        sub.setPadding(0, Ui.dp(this, 4), 0, 0);
        t.addView(sub);
        head.addView(t, Ui.weight());
        TextView open = Ui.button(this, "فتح في واتساب", Ui.GREEN, Ui.INK, 0);
        open.setTextSize(13);
        open.setOnClickListener(v -> openWhatsApp());
        head.addView(open);
        root.addView(head);

        sc = new ScrollView(this);
        LinearLayout body = Ui.col(this);
        body.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 16));
        summaryBox = Ui.col(this);
        body.addView(summaryBox);
        list = Ui.col(this);
        body.addView(list);
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bottom = Ui.row(this);
        bottom.setBackgroundColor(Ui.BAR);
        bottom.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 14));
        TextView copyAll = Ui.button(this, "نسخ كل الأرقام", Ui.FIELD, Ui.TEXT, Ui.LINE);
        copyAll.setOnClickListener(v -> {
            if (allHits.isEmpty()) Ui.toast(this, "ما فيش أرقام في المحادثة.");
            else Ui.copy(this, "أرقام", Extract.joinAll(allHits));
        });
        bottom.addView(copyAll, Ui.weight());
        bottom.addView(gap());
        TextView done = Ui.button(this, "تم الرد", Ui.FIELD, Ui.MINT, Ui.LINE);
        done.setOnClickListener(v -> { Db.get(this).markHandled(pkg, conv); Ui.toast(this, "انشالت من «غير مردود عليها»"); });
        bottom.addView(done, Ui.weight());
        bottom.addView(gap());
        TextView sum = Ui.button(this, "ملخص", Ui.GOLD, Ui.INK, 0);
        sum.setOnClickListener(v -> summarize(sum));
        bottom.addView(sum, Ui.weight());
        root.addView(bottom);
        setContentView(root);
    }

    View gap() { View v = new View(this); v.setLayoutParams(Ui.lp(Ui.dp(this, 8), 1)); return v; }

    @Override protected void onResume() {
        super.onResume();
        load();
    }

    @Override protected void onPause() {
        super.onPause();
        if (player != null) { player.release(); player = null; }
    }

    void load() {
        list.removeAllViews();
        allHits.clear();
        showSummary();
        Db db = Db.get(this);
        List<Db.Msg> ms = db.messages(pkg, conv, 400);
        if (ms.isEmpty()) {
            TextView e = Ui.text(this, "ما فيش رسائل محفوظة.", 15, Ui.reg, Ui.MUTED);
            e.setGravity(Gravity.CENTER);
            list.addView(e);
        }
        long lastDay = -1;
        for (Db.Msg m : ms) {
            long day = m.ts / 86_400_000L;
            if (day != lastDay) {
                lastDay = day;
                TextView d = Ui.text(this, Ui.dateTime(m.ts).split(" ")[0], 12, Ui.med, Ui.DIM);
                d.setGravity(Gravity.CENTER);
                d.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
                d.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
                list.addView(d, Ui.lp(-1, -2));
            }
            list.addView(bubble(m));
        }
        sc.post(() -> sc.fullScroll(View.FOCUS_DOWN));
    }

    View bubble(Db.Msg m) {
        LinearLayout b = Ui.col(this);
        b.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 8));
        int fill = m.deleted ? Ui.AMBER_BG : m.me ? 0xFF1B3A2C : Ui.CARD2;
        b.setBackground(Ui.round(this, fill, m.deleted ? 0xFF8A6A2E : 0, 18));
        LinearLayout.LayoutParams p = Ui.margins(this, -2, -2, 0, 4, 0, 4);
        p.gravity = m.me ? Gravity.END : Gravity.START;
        b.setLayoutParams(p);
        b.setMinimumWidth(Ui.dp(this, 140));
        int maxW = getResources().getDisplayMetrics().widthPixels * 82 / 100;

        if (m.deleted) {
            b.addView(Ui.text(this, m.unseen ? "حذفها المرسل قبل ما يوصلنا نصها" : "حذفها المرسل · محفوظة عندك", 11, Ui.bold, Ui.AMBER));
        }
        boolean group = !m.me && m.sender != null && !m.sender.isEmpty() && !m.sender.equals(conv);
        if (group) {
            TextView s = Ui.text(this, Main.display(m.sender), 12, Ui.bold, Main.avatarColor(m.sender));
            s.setPadding(0, Ui.dp(this, m.deleted ? 4 : 0), 0, Ui.dp(this, 4));
            b.addView(s);
        }

        if (Parse.VOICE.equals(m.kind)) {
            b.addView(voiceRow(m));
        } else if (!Parse.TEXT.equals(m.kind)) {
            b.addView(mediaRow(m));
        }
        if (Parse.TEXT.equals(m.kind) && m.text != null && !m.text.isEmpty()) {
            List<Extract.Hit> hits = Extract.find(m.text);
            TextView tv = Ui.text(this, highlight(m.text, hits), 15, Ui.reg, m.deleted ? 0xFFF1E6CE : Ui.TEXT);
            tv.setTextIsSelectable(true);
            tv.setMaxWidth(maxW);
            tv.setPadding(0, Ui.dp(this, 2), 0, 0);
            b.addView(tv);
            for (Extract.Hit h : hits) {
                allHits.add(h);
                b.addView(hitRow(this, h), Ui.margins(this, -1, -2, 0, 8, 0, 0));
            }
        }
        TextView time = Ui.text(this, Ui.clock(m.ts), 11, Ui.reg, Ui.DIM);
        time.setPadding(0, Ui.dp(this, 6), 0, 0);
        LinearLayout.LayoutParams tp = Ui.lp(-2, -2);
        tp.gravity = Gravity.END;
        b.addView(time, tp);
        return b;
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
        LinearLayout r = Ui.row(a);
        r.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6));
        r.setBackground(Ui.round(a, 0xFF0A1E16, Ui.LINE, 12));
        int color = h.kind == Extract.Kind.ACCOUNT ? Ui.GOLD : h.kind == Extract.Kind.IBAN ? Ui.BLUE : Ui.MINT;
        TextView k = Ui.text(a, h.label(), 11, Ui.bold, color);
        k.setMinWidth(Ui.dp(a, 52));
        r.addView(k);
        TextView v = Ui.text(a, "\u200E" + h.value, 15, Ui.bold, Ui.TEXT);
        v.setTextDirection(View.TEXT_DIRECTION_LTR);
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        v.setPadding(Ui.dp(a, 6), 0, Ui.dp(a, 6), 0);
        r.addView(v, Ui.weight());
        TextView copy = Ui.chip(a, "نسخ", color, Ui.INK);
        copy.setContentDescription("نسخ " + h.value);
        copy.setOnClickListener(x -> Ui.copy(a, h.label(), h.value));
        r.addView(copy);
        if (h.isPhone()) {
            TextView call = Ui.chip(a, "اتصال", 0, Ui.MINT);
            call.setOnClickListener(x -> {
                try { a.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + h.value))); }
                catch (RuntimeException e) { Ui.toast(a, "ما فيش تطبيق اتصال"); }
            });
            r.addView(call, Ui.margins(a, -2, -2, 6, 0, 0, 0));
            TextView wa = Ui.chip(a, "واتساب", 0, Ui.MINT);
            wa.setOnClickListener(x -> {
                try { a.startActivity(WhatsAppFinder.chatIntent(h.international().substring(1))); }
                catch (RuntimeException e) { Ui.toast(a, "واتساب مش مثبّت"); }
            });
            r.addView(wa, Ui.margins(a, -2, -2, 6, 0, 0, 0));
        }
        return r;
    }

    View voiceRow(Db.Msg m) {
        LinearLayout box = Ui.col(this);
        LinearLayout r = Ui.row(this);
        Db.Media f = Db.get(this).nearest(pkg.replace(":dual", ""), Parse.VOICE, m.ts);
        TextView play = Ui.text(this, "▶", 16, Ui.bold, Ui.INK);
        play.setGravity(Gravity.CENTER);
        play.setBackground(Ui.round(this, f == null ? Ui.LINE : Ui.GREEN, 0, 20));
        play.setContentDescription("تشغيل");
        r.addView(play, Ui.lp(Ui.dp(this, 40), Ui.dp(this, 40)));
        TextView d = Ui.text(this, "رسالة صوتية " + (m.dur == null ? "" : m.dur), 14, Ui.med, Ui.SOFT);
        d.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        r.addView(d, Ui.weight());
        box.addView(r);
        if (f == null) {
            TextView no = Ui.text(this, Saver.allowed() ? "الملف لسه ما تنزلش في واتساب" : "فعّل «الوصول لكل الملفات» حتى نحفظ الصوتيات", 12, Ui.reg, Ui.DIM);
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
            TextView tr = Ui.chip(this, "حوّل لنص", Ui.GOLD, Ui.INK);
            tr.setOnClickListener(v -> Main.transcribe(this, f.path, tr, this::load));
            LinearLayout.LayoutParams p = Ui.margins(this, -2, -2, 0, 8, 0, 0);
            box.addView(tr, p);
        }
        return box;
    }

    View mediaRow(Db.Msg m) {
        LinearLayout r = Ui.col(this);
        String label = Parse.IMAGE.equals(m.kind) ? "صورة" : Parse.VIDEO.equals(m.kind) ? "فيديو"
                : Parse.DOC.equals(m.kind) ? "مستند" : "ملصق";
        TextView t = Ui.text(this, m.text == null ? label : m.text, 15, Ui.reg, Ui.TEXT);
        r.addView(t);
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
            Ui.toast(this, "ما قدرناش نشغّل الملف");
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
            Ui.toast(this, "حط مفتاح Gemini من الإعدادات حتى نلخّص المحادثات.");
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
        btn.setText("جاري…");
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
            else Ui.toast(this, "واتساب مش مثبّت");
        } catch (RuntimeException e) {
            Ui.toast(this, "ما قدرناش نفتح واتساب");
        }
    }
}
