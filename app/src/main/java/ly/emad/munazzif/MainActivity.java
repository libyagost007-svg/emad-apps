package ly.emad.munazzif;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** كل الشاشات: الرئيسية، الفحص، المعاينة، القرارات، التأكيد، التطبيق، النتيجة، التراجع، الإعدادات، النسخ. */
public class MainActivity extends Activity {
    // «إدارة»: السحب يمين ويسار يكمّل للتبويبات اللي بعد/قبل
    private ly.emad.idara.Tabs.Swiper idaraSwipe;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (idaraSwipe == null) idaraSwipe = new ly.emad.idara.Tabs.Swiper(this, ly.emad.idara.Tabs.CONTACTS);
        if (idaraSwipe.onTouch(e, getWindow())) return true;
        return super.dispatchTouchEvent(e);
    }

    static final int REQ = 11;
    FrameLayout root;
    Prefs pf;
    final Handler h = new Handler(Looper.getMainLooper());
    final ExecutorService bg = Executors.newSingleThreadExecutor();
    String screen = "home";
    int splitIndex = 0;
    Runnable poll;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        pf = new Prefs(this);
        root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        Ui.screenBg(root);
        // «إدارة»: منظف الأسماء هو تبويب «الأسماء»، بنفس شريط التبويبات الست تحت
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF07090F);
        page.addView(root, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        page.addView(ly.emad.idara.Tabs.bar(this, ly.emad.idara.Tabs.CONTACTS, null),
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(page);
        if (ApplyService.running) showWorking();
        else home();
    }

    @Override protected void onDestroy() { super.onDestroy(); stopPoll(); bg.shutdownNow(); }

    @Override public void onBackPressed() {
        switch (screen) {
            case "home": super.onBackPressed(); break;
            case "working": moveTaskToBack(true); break;
            case "pairs": case "decide": case "confirm": result(); break;
            case "splits": pairsOrBack(); break;
            default: home();
        }
    }

    void pairsOrBack() { if (State.result != null && !State.result.pairs.isEmpty()) pairs(); else result(); }

    boolean perm() {
        return checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    // ---------- هيكل الشاشة: العنوان والبيانات فوق، والأزرار تحت في متناول الإبهام ----------
    final class Scr {
        final LinearLayout all, body, bottom;
        Scr(String id, String title, String sub) {
            screen = id;
            stopPoll();
            all = new LinearLayout(MainActivity.this);
            all.setOrientation(LinearLayout.VERTICAL);
            all.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            int p = Ui.dpi(MainActivity.this, 20);
            all.setPadding(p, Ui.dpi(MainActivity.this, 22), p, Ui.dpi(MainActivity.this, 18));
            TextView t = Ui.text(MainActivity.this, title, 27, Ui.bold, Ui.GOLD_L);
            t.getPaint().setShader(new LinearGradient(0, 0, 0, Ui.dp(MainActivity.this, 30), 0xFFFFF1C9, 0xFFC99A4E, Shader.TileMode.CLAMP));
            t.setTag("title");
            all.addView(t);
            TextView s = Ui.text(MainActivity.this, sub, 13.5f, Ui.reg, Ui.SUB);
            s.setTag("subtitle");
            all.addView(s, Ui.lp(MainActivity.this, 6));
            body = new LinearLayout(MainActivity.this);
            body.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
            bl.topMargin = Ui.dpi(MainActivity.this, 16);
            all.addView(body, bl);
            bottom = new LinearLayout(MainActivity.this);
            bottom.setOrientation(LinearLayout.VERTICAL);
            all.addView(bottom, Ui.lp(MainActivity.this, 8));
            root.removeAllViews();
            root.addView(all, Ui.fill());
        }
        TextView gold(String label, String tag, View.OnClickListener l) {
            TextView b = Ui.goldButton(MainActivity.this, label);
            b.setTag(tag); b.setOnClickListener(l);
            bottom.addView(b, Ui.lp(MainActivity.this, 10));
            return b;
        }
        TextView ghost(String label, String tag, int color, View.OnClickListener l) {
            TextView b = Ui.ghostButton(MainActivity.this, label, color);
            b.setTag(tag); b.setOnClickListener(l);
            bottom.addView(b, Ui.lp(MainActivity.this, 10));
            return b;
        }
        void twoGhosts(String a, String ta, View.OnClickListener la, String b2, String tb, View.OnClickListener lb) {
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            TextView x = Ui.ghostButton(MainActivity.this, a, Ui.SUB); x.setTag(ta); x.setOnClickListener(la);
            TextView y = Ui.ghostButton(MainActivity.this, b2, Ui.SUB); y.setTag(tb); y.setOnClickListener(lb);
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            p2.setMarginStart(Ui.dpi(MainActivity.this, 10));
            row.addView(x, p1); row.addView(y, p2);
            bottom.addView(row, Ui.lp(MainActivity.this, 10));
        }
        void note(String s) {
            TextView t = Ui.text(MainActivity.this, s, 11.5f, Ui.reg, Ui.MUTE);
            t.setGravity(Gravity.CENTER);
            bottom.addView(t, Ui.lp(MainActivity.this, 10));
        }
    }

    static String n(int v) { return NumberFormat.getIntegerInstance(Locale.US).format(v); }

    LinearLayout stats(String[][] items, int color) {
        LinearLayout hero = Ui.card(this, Ui.CARD, 0x55D9B46C);
        hero.setBackground(Ui.round(this, 0xFF1A2232, 0x66D9B46C, 1, 24));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (String[] it : items) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView v = Ui.num(this, it[0], 28, Ui.bold, color);
            v.setGravity(Gravity.CENTER);
            v.setTag("stat_" + it[2]);
            col.addView(v);
            TextView l = Ui.text(this, it[1], 12, Ui.med, Ui.SUB);
            l.setGravity(Gravity.CENTER);
            col.addView(l, Ui.lp(this, 6));
            row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        }
        hero.addView(row, Ui.lp(this, 4));
        return hero;
    }

    TextView line(LinearLayout parent, String s, float sp, int color, int top) {
        TextView t = Ui.text(this, s, sp, sp >= 14 ? Ui.bold : Ui.reg, color);
        parent.addView(t, Ui.lp(this, top));
        return t;
    }

    // ---------- 1. الرئيسية ----------
    void home() {
        Scr s = new Scr("home", "الأسماء", "منظف الأسماء جوّا إدارة · ما يغيّر شي قبل ما توافق");
        Journal.Run run = Journal.load(this);
        boolean resumable = run.start != null && (run.interrupted() || "stopped".equals(run.state));
        if (resumable) {
            LinearLayout w = Ui.card(this, Ui.WARM, 0x66F2B544);
            line(w, "آخر مرة ما كملتش", 15, Ui.TXT, 0);
            line(w, "اترتب " + n(run.done.size()) + " اسم قبل ما يوقف. تقدر تكمّل من نفس المكان، ولا ترجّع كل شي.", 12.5f, Ui.SUB, 8);
            s.body.addView(w);
        }
        LinearLayout hero = stats(new String[][]{{"—", "اسم", "total"}, {"—", "ناقصها صيغة", "pairs"}, {"—", "فيها أكثر من رقم", "splits"}}, Ui.GOLD_L);
        TextView last = Ui.text(this, pf.lastScan() == 0 ? "آخر فحص: ما صارش لين توا" : "آخر فحص: " + when(pf.lastScan()), 11.5f, Ui.reg, Ui.MUTE);
        hero.addView(Ui.line(this));
        hero.addView(last);
        s.body.addView(hero, Ui.lp(this, resumable ? 12 : 0));
        if (!resumable) {
            LinearLayout what = Ui.card(this);
            line(what, "شن يدير", 14, Ui.GOLD, 0);
            String[][] rows = {{"كل رقم ليبي يتخزن بصيغتين في نفس الاسم", "0912345678  ·  +218912345678"},
                    {"الاسم اللي فيه رقمين يتفصل لاسمين", "أحمد  ·  أحمد 2  ·  أحمد 3"},
                    {"قبل أي تغيير ياخذ نسخة كاملة", "ملف vcf، وتراجع بضغطة"}};
            for (int i = 0; i < rows.length; i++) {
                line(what, "•  " + rows[i][0], 13.5f, Ui.TXT, 12).setTypeface(Ui.med);
                TextView sub = i == 0 ? Ui.num(this, rows[i][1], 12, Ui.reg, Ui.SUB) : Ui.text(this, rows[i][1], 12, Ui.reg, Ui.SUB);
                if (i == 0) sub.setGravity(Gravity.END);
                what.addView(sub, Ui.lp(this, 4));
            }
            s.body.addView(what, Ui.lp(this, 12));
            LinearLayout green = Ui.card(this, Ui.GREENCARD, Ui.GREENLINE);
            line(green, "ما يخدمش في الخلفية، وما يطلعش على النت", 13, Ui.TXT, 0).setTypeface(Ui.med);
            line(green, "بطاريته صفر لما يكون مسكّر، ولا يحتاج تصحيح لاسلكي", 12, Ui.SUB, 6);
            s.body.addView(green, Ui.lp(this, 12));
        }
        if (resumable) {
            s.ghost("رجّع كل شي", "btn_undo_interrupted", Ui.GOLD, v -> undoScreen());
            s.gold("كمّل من وين وقف", "btn_resume", v -> resume(run));
        } else {
            if (run.undoable()) s.ghost("تراجع عن آخر مرة", "btn_undo", Ui.GOLD, v -> undoScreen());
            s.twoGhosts("الإعدادات", "btn_settings", v -> settings(), "النسخ الاحتياطية", "btn_backups", v -> backups());
            s.gold("افحص الأسماء", "btn_scan", v -> scan());
            s.note("الفحص يقرا بس، ما يغيّر حتى حاجة");
        }
        if (perm()) bg.execute(() -> {
            List<Model.Contact> book = Book.read(this, pf);
            Plan.Result r = Plan.build(book, pf.settings(), new Plan.Decisions());
            int multi = r.splits.size();
            for (Plan.Change c : r.decide) if (c.why == Plan.Why.OTHER_CONTACT || c.why == Plan.Why.NO_NAME) multi++;
            final int fm = multi;
            h.post(() -> {
                if (!"home".equals(screen)) return;
                setStat("total", n(book.size())); setStat("pairs", n(r.pairs.size())); setStat("splits", n(fm));
            });
        });
    }

    void setStat(String k, String v) { View x = root.findViewWithTag("stat_" + k); if (x instanceof TextView) ((TextView) x).setText(v); }

    static String when(long t) { return new SimpleDateFormat("d/M  HH:mm", Locale.US).format(new Date(t)); }

    // ---------- الإذن ----------
    void scan() {
        if (!perm()) { requestPermissions(new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS}, REQ); return; }
        Scr s = new Scr("scanning", "قاعد نفحص", "نقروا الأسماء بس، ما نغيروا شي");
        ProgressBar pb = new ProgressBar(this);
        s.body.setGravity(Gravity.CENTER);
        s.body.addView(pb);
        long t0 = System.currentTimeMillis();
        bg.execute(() -> {
            List<Model.Contact> book = Book.read(this, pf);
            State.book = book;
            State.deselected.clear();
            State.decisions = new Plan.Decisions();
            State.replan(pf);
            State.scanMs = System.currentTimeMillis() - t0;
            pf.lastScan(System.currentTimeMillis());
            h.post(this::result);
        });
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
        if (code != REQ) return;
        if (perm()) scan(); else denied();
    }

    void denied() {
        Scr s = new Scr("denied", "نحتاجوا إذن الأسماء", "من غيره ما نقدروش نقروا ولا نرتبوا");
        LinearLayout c = Ui.card(this);
        line(c, "شن نديروا بالإذن", 14, Ui.TXT, 0);
        line(c, "نقروا الأرقام باش نوروك شن ناقص، ونكتبوا بس بعد ما توافق على كل تغيير.", 12.5f, Ui.SUB, 8);
        line(c, "التطبيق ما فيه إذن نت، فالأسماء ما تطلعش من جوالك.", 12.5f, Ui.SUB, 6);
        s.body.addView(c);
        s.ghost("رجوع", "btn_back", Ui.SUB, v -> home());
        s.gold("افتح الإعدادات", "btn_open_settings", v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))));
    }

    // ---------- 2. نتيجة الفحص ----------
    void result() {
        Plan.Result r = State.result;
        if (r == null) { home(); return; }
        Scr s = new Scr("result", "نتيجة الفحص", n(r.total) + " اسم · خلص في " + Math.max(1, (State.scanMs + 999) / 1000) + " ثانية");
        int newC = 0; for (Plan.Change c : r.splits) newC += c.newContacts();
        String[][] cats = {{"تكمّل الصيغة", n(r.pairs.size()), "يتزاد لكل رقم صيغته الثانية، و00 تولي +", "cat_pairs"},
                {"تتفصل", n(r.splits.size()), "اسم فيه رقمين ولا أكثر، يطلع منهم " + n(newC) + " اسم جديد", "cat_splits"},
                {"تحتاج قرارك", n(r.decide.size()), "حالات ما نحسموهاش بروحنا", "cat_decide"},
                {"ما تتلمسش", n(r.untouched), "مرتبة، ولا أرقام قصيرة، ولا من واتساب", "cat_none"}};
        for (int i = 0; i < cats.length; i++) {
            LinearLayout c = Ui.card(this);
            c.setOrientation(LinearLayout.HORIZONTAL);
            c.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout txt = new LinearLayout(this); txt.setOrientation(LinearLayout.VERTICAL);
            txt.addView(Ui.text(this, cats[i][0], 15.5f, Ui.bold, Ui.TXT));
            txt.addView(Ui.text(this, cats[i][2], 12, Ui.reg, Ui.SUB), Ui.lp(this, 6));
            c.addView(txt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            TextView v = Ui.num(this, cats[i][1], 26, Ui.bold, i == 2 ? Ui.AMBER : i == 3 ? Ui.MUTE : Ui.GOLD);
            v.setTag(cats[i][3]);
            c.addView(v);
            final int idx = i;
            c.setOnClickListener(x -> { if (idx == 0) pairs(); else if (idx == 1) { splitIndex = 0; splits(); } else if (idx == 2) decide(); });
            s.body.addView(c, Ui.lp(this, i == 0 ? 0 : 10));
        }
        s.ghost("فحص من جديد", "btn_rescan", Ui.SUB, v -> scan());
        boolean any = !r.pairs.isEmpty() || !r.splits.isEmpty() || !r.decide.isEmpty();
        if (any) s.gold("شوف كل تغيير قبل ما يصير", "btn_review", v -> next("result"));
        else s.gold("كل الأسماء مرتبة", "btn_all_good", v -> home());
        s.note(any ? "لين توا ما تغيّر شي" : "ما فيش حتى اسم يحتاج تصليح");
    }

    /** الشاشة اللي بعد: الصيغ ← الفصل ← القرارات ← التأكيد (ونقفزوا الفاضي). */
    void next(String from) {
        Plan.Result r = State.result;
        List<String> order = new ArrayList<>();
        order.add("result");
        if (!r.pairs.isEmpty()) order.add("pairs");
        if (!r.splits.isEmpty()) order.add("splits");
        if (!r.decide.isEmpty()) order.add("decide");
        order.add("confirm");
        int i = order.indexOf(from);
        String to = i >= 0 && i + 1 < order.size() ? order.get(i + 1) : "confirm";
        switch (to) {
            case "pairs": pairs(); break;
            case "splits": splitIndex = 0; splits(); break;
            case "decide": decide(); break;
            default: confirm();
        }
    }

    String nextLabel(String from) {
        Plan.Result r = State.result;
        if ("pairs".equals(from) && !r.splits.isEmpty()) return "التالي: اللي يتفصلوا";
        if (("pairs".equals(from) || "splits".equals(from)) && !r.decide.isEmpty()) return "التالي: اللي تحتاج قرارك";
        return "التالي: المراجعة الأخيرة";
    }

    // ---------- 3. تكمّل الصيغة ----------
    void pairs() {
        Plan.Result r = State.result;
        Scr s = new Scr("pairs", "تكمّل الصيغة", n(r.pairs.size()) + " اسم · تقدر تشيل الصح من اللي ما تبيهوش");
        ListView lv = new ListView(this);
        lv.setTag("list_pairs");
        lv.setDivider(null);
        lv.setDividerHeight(Ui.dpi(this, 10));
        lv.setSelector(android.R.color.transparent);
        lv.setAdapter(new BaseAdapter() {
            public int getCount() { return r.pairs.size(); }
            public Object getItem(int i) { return r.pairs.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup p) { return pairCard(r.pairs.get(i), this); }
        });
        s.body.addView(lv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        s.ghost("شيل الصح من الكل / رجّعه", "btn_toggle_all", Ui.SUB, v -> {
            boolean anyOn = false; for (Plan.Change c : r.pairs) anyOn |= c.selected;
            for (Plan.Change c : r.pairs) { c.selected = !anyOn; if (anyOn) State.deselected.add(c.contact.id); else State.deselected.remove(c.contact.id); }
            ((BaseAdapter) lv.getAdapter()).notifyDataSetChanged();
        });
        s.gold(nextLabel("pairs"), "btn_next", v -> next("pairs"));
        s.note("الصيغة الدولية ديما بعلامة +، عمرها ما تتكتب 00");
    }

    View pairCard(Plan.Change ch, BaseAdapter ad) {
        LinearLayout c = Ui.card(this);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Ui.Check ck = new Ui.Check(this); ck.set(ch.selected);
        top.addView(ck);
        TextView nm = Ui.text(this, ch.contact.name.isEmpty() ? "بدون اسم" : ch.contact.name, 15, Ui.bold, Ui.TXT);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        np.setMarginStart(Ui.dpi(this, 10));
        top.addView(nm, np);
        c.addView(top);
        c.addView(beforeAfter("قبل", String.join("   ", ch.before), Ui.SUB), Ui.lp(this, 10));
        c.addView(beforeAfter("بعد", String.join("   ", ch.afterOriginal), Ui.GOLD_L), Ui.lp(this, 6));
        for (String note : ch.notes) {
            TextView t = Ui.text(this, note, 12, Ui.med, Ui.AMBER);
            t.setTag("note_typo");
            c.addView(t, Ui.lp(this, 8));
        }
        c.setOnClickListener(v -> {
            ch.selected = !ch.selected;
            if (ch.selected) State.deselected.remove(ch.contact.id); else State.deselected.add(ch.contact.id);
            ad.notifyDataSetChanged();
        });
        return c;
    }

    View beforeAfter(String label, String nums, int color) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = Ui.text(this, label, 11.5f, Ui.med, "بعد".equals(label) ? Ui.GOLD : Ui.MUTE);
        row.addView(l, new LinearLayout.LayoutParams(Ui.dpi(this, 34), LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView v = Ui.num(this, nums, 13.5f, "بعد".equals(label) ? Ui.bold : Ui.reg, color);
        v.setGravity(Gravity.END);
        row.addView(v, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    // ---------- 4. الفصل (اسم اسم) ----------
    void splits() {
        Plan.Result r = State.result;
        if (r.splits.isEmpty()) { next("splits"); return; }
        splitIndex = Math.max(0, Math.min(splitIndex, r.splits.size() - 1));
        Plan.Change ch = r.splits.get(splitIndex);
        Scr s = new Scr("splits", "تتفصل", n(r.splits.size()) + " اسم · الرقم الأول يقعد بالاسم الأصلي");
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);
        s.body.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        String nm = ch.contact.name;
        LinearLayout before = Ui.card(this, 0xFF161B26, 0x40D9B46C);
        line(before, "قبل", 11.5f, Ui.MUTE, 0);
        line(before, nm, 16, Ui.TXT, 6);
        line(before, countLine(ch), 12, Ui.GOLD_L, 4);
        TextView nums = Ui.num(this, String.join("   ", ch.before), 12.5f, Ui.reg, Ui.SUB);
        nums.setSingleLine(false); nums.setMaxLines(3);
        nums.setGravity(Gravity.END);
        before.addView(nums, Ui.lp(this, 8));
        for (String note : ch.notes) before.addView(Ui.text(this, note, 11.5f, Ui.med, Ui.AMBER), Ui.lp(this, 6));
        body.addView(before);
        line(body, "بعد · " + n(ch.splits.size() + 1) + " أسماء", 13, Ui.GOLD, 12).setTypeface(Ui.bold);
        body.addView(afterCard(nm, ch.afterOriginal, "الأصلي: الصورة والإيميل والملاحظات والمفضلة", true), Ui.lp(this, 8));
        for (Plan.NewContact nc : ch.splits) {
            boolean foreign = nc.numbers.size() == 1 && nc.numbers.get(0).startsWith("+") && !nc.numbers.get(0).startsWith("+218");
            body.addView(afterCard(nc.name, nc.numbers, foreign ? "جديد: رقم أجنبي بعلامة +" : "جديد: الاسم والرقم بصيغتيه" + (nc.photoFromContact >= 0 ? " والصورة" : ""), false), Ui.lp(this, 8));
        }
        LinearLayout pick = Ui.card(this, Ui.WARM, 0x55D9B46C);
        pick.setOrientation(LinearLayout.HORIZONTAL);
        pick.setGravity(Gravity.CENTER_VERTICAL);
        Ui.Check ck = new Ui.Check(this); ck.set(ch.selected); ck.setTag("check_split");
        pick.addView(ck);
        TextView pl = Ui.text(this, "افصل الاسم هذا", 14, Ui.med, Ui.TXT);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        pp.setMarginStart(Ui.dpi(this, 10));
        pick.addView(pl, pp);
        pick.addView(Ui.num(this, (splitIndex + 1) + " / " + r.splits.size(), 13, Ui.bold, Ui.SUB));
        pick.setOnClickListener(v -> {
            ch.selected = !ch.selected; ck.set(ch.selected);
            if (ch.selected) State.deselected.remove(ch.contact.id); else State.deselected.add(ch.contact.id);
        });
        s.bottom.addView(pick, Ui.lp(this, 4));
        s.twoGhosts("السابق", "btn_prev", v -> { if (splitIndex > 0) { splitIndex--; splits(); } },
                "اللي بعده", "btn_following", v -> { if (splitIndex < r.splits.size() - 1) { splitIndex++; splits(); } });
        s.gold(nextLabel("splits"), "btn_next", v -> next("splits"));
    }

    /** «رقمين، واحد منهم مكتوب بصيغتين» بدل عدد الصفوف. */
    static String countLine(Plan.Change ch) {
        int d = ch.distinct;
        String head = d == 2 ? "رقمين" : d >= 3 && d <= 10 ? d + " أرقام" : d + " رقم";
        StringBuilder b = new StringBuilder(head);
        if (ch.multiForm == 1) b.append("، واحد منهم مكتوب بصيغتين");
        else if (ch.multiForm > 1) b.append("، ").append(ch.multiForm).append(" منهم مكتوبين بصيغتين");
        if (!ch.notes.isEmpty()) b.append("، وفيه رقم ناقص ولا زايد يتصلح");
        return b.toString();
    }

    View afterCard(String name, List<String> nums, String note, boolean original) {
        LinearLayout c = Ui.card(this, original ? Ui.WARM : Ui.CARD, 0x55D9B46C);
        line(c, name, 15, Ui.TXT, 0);
        TextView v = Ui.num(this, String.join("   ", nums), 13.5f, Ui.bold, Ui.GOLD_L);
        v.setGravity(Gravity.END);
        c.addView(v, Ui.lp(this, 6));
        line(c, note, 11.5f, Ui.SUB, 6);
        return c;
    }

    // ---------- 5. تحتاج قرارك ----------
    void decide() {
        Plan.Result r = State.result;
        Scr s = new Scr("decide", "تحتاج قرارك", n(r.decide.size()) + " حالات · الاختيار المبدئي: ما تتلمسش");
        ListView lv = new ListView(this);
        lv.setTag("list_decide");
        lv.setDivider(null);
        lv.setDividerHeight(Ui.dpi(this, 10));
        lv.setSelector(android.R.color.transparent);
        lv.setAdapter(new BaseAdapter() {
            public int getCount() { return r.decide.size(); }
            public Object getItem(int i) { return r.decide.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup p) { return decideCard(r.decide.get(i)); }
        });
        s.body.addView(lv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        s.gold("التالي: المراجعة الأخيرة", "btn_next", v -> confirm());
        s.note("أي حالة ما تختارلهاش، تقعد زي ما هي");
    }

    View decideCard(Plan.Change ch) {
        LinearLayout c = Ui.card(this);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout txt = new LinearLayout(this); txt.setOrientation(LinearLayout.VERTICAL);
        String title;
        String action;
        long id = ch.contact.id;
        switch (ch.why) {
            case SIM: title = "على الشريحة"; action = State.decisions.copySim.contains(id) ? "تنسخ ✓" : "انسخه للجوال"; break;
            case OTHER_CONTACT: title = "الرقم عند اسم ثاني"; action = State.decisions.processAnyway.contains(id) ? "يترتب ✓" : "رتبه عادي"; break;
            case NO_NAME: title = "بدون اسم"; action = State.decisions.names.containsKey(id) ? "«" + State.decisions.names.get(id) + "»" : "سميه"; break;
            default: title = "رقم ناقص ولا غلط"; action = "يقعد زي ما هو";
        }
        TextView t = Ui.text(this, "●  " + title, 14.5f, Ui.bold, Ui.TXT);
        txt.addView(t);
        txt.addView(Ui.text(this, ch.contact.name.isEmpty() ? "بدون اسم" : ch.contact.name, 13, Ui.med, Ui.GOLD_L), Ui.lp(this, 6));
        TextView nums = Ui.num(this, String.join("   ", ch.before), 12.5f, Ui.reg, Ui.GOLD_L);
        nums.setGravity(Gravity.END);
        txt.addView(nums, Ui.lp(this, 4));
        txt.addView(Ui.text(this, ch.whyNote, 12, Ui.reg, Ui.SUB), Ui.lp(this, 4));
        top.addView(txt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView pill = Ui.pill(this, action, ch.why == Plan.Why.BAD_NUMBER ? Ui.MUTE : Ui.GOLD);
        if (ch.why != Plan.Why.BAD_NUMBER) pill.setOnClickListener(v -> act(ch));
        top.addView(pill);
        c.addView(top);
        return c;
    }

    void act(Plan.Change ch) {
        long id = ch.contact.id;
        if (ch.why == Plan.Why.SIM) { if (!State.decisions.copySim.remove(id)) State.decisions.copySim.add(id); }
        else if (ch.why == Plan.Why.OTHER_CONTACT) { if (!State.decisions.processAnyway.remove(id)) State.decisions.processAnyway.add(id); }
        else if (ch.why == Plan.Why.NO_NAME) {
            EditText in = new EditText(this);
            in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            in.setHint("الاسم");
            String old = State.decisions.names.get(id);
            if (old != null) in.setText(old);
            new AlertDialog.Builder(this).setTitle("شن نسميه؟").setView(in)
                    .setPositiveButton("تمام", (d, w) -> {
                        String v = in.getText().toString().trim();
                        if (v.isEmpty()) State.decisions.names.remove(id); else State.decisions.names.put(id, v);
                        State.replan(pf); decide();
                    })
                    .setNegativeButton("رجوع", null).show();
            return;
        }
        State.replan(pf);
        decide();
    }

    // ---------- 6. قبل ما نطبّق ----------
    void confirm() {
        List<Plan.Change> todo = State.chosen();
        int pairs = 0, splits = 0, created = 0;
        for (Plan.Change c : todo) { int nc = c.newContacts(); if (nc > 0) { splits++; created += nc; } else pairs++; }
        int off = State.deselected.size();
        int decided = 0; for (Plan.Change c : State.result.decide) if (c.selected) decided++;
        Scr s = new Scr("confirm", "قبل ما نطبّق", "راجع الأرقام، وبعدها اضغط تحت");
        LinearLayout hero = stats(new String[][]{{n(pairs), "تكمّل صيغة", "c_pairs"}, {n(splits), "تتفصل", "c_splits"}, {n(created), "اسم جديد", "c_new"}}, Ui.GOLD_L);
        hero.addView(Ui.line(this));
        line(hero, "اللي شلت منهم الصح: " + n(off) + " · قراراتك: " + n(decided) + " من " + n(State.result.decide.size()), 12, Ui.SUB, 0);
        line(hero, "التغييرات تمشي لحسابات الأسماء (جوجل وسامسونج) وتتزامن", 12, Ui.SUB, 6);
        s.body.addView(hero);
        LinearLayout g = Ui.card(this, Ui.GREENCARD, Ui.GREENLINE);
        line(g, "نسخة احتياطية كاملة قبل أي تغيير", 14, Ui.TXT, 0);
        line(g, n(State.book.size()) + " اسم بكل بياناتهم في ملف واحد", 12.5f, Ui.SUB, 6);
        line(g, "المكان: مجلد «منظف الأسماء» في Documents", 12, Ui.SUB, 6);
        s.body.addView(g, Ui.lp(this, 12));
        LinearLayout u = Ui.card(this);
        line(u, "تراجع بضغطة", 14, Ui.TXT, 0);
        line(u, "يتسجل كل تغيير بالحرف، وتقدر ترجع آخر مرة كاملة، حتى بعد ما تسكر التطبيق ولا تطفي الجوال", 12.5f, Ui.SUB, 6);
        s.body.addView(u, Ui.lp(this, 12));
        s.ghost("رجوع للمعاينة", "btn_back", Ui.SUB, v -> result());
        TextView go = s.gold(todo.isEmpty() ? "ما فيش شي مختار" : "خذ النسخة وطبّق", "btn_apply", v -> {
            if (!State.chosen().isEmpty()) startWork("apply");
        });
        go.setEnabled(!todo.isEmpty());
        s.note("لو النسخة ما انحفظتش، ما يتغير حتى اسم");
    }

    void startWork(String mode) {
        Intent i = new Intent(this, ApplyService.class).putExtra(ApplyService.MODE, mode);
        State.Progress p = new State.Progress();
        p.phase = "undo".equals(mode) ? "undo" : "resume".equals(mode) ? "apply" : "backup";
        State.progress = p;
        startForegroundService(i);
        showWorking();
    }

    // ---------- 7. أثناء الشغل ----------
    void showWorking() {
        boolean undo = State.progress != null && "undo".equals(State.progress.phase);
        Scr s = new Scr("working", undo ? "قاعد نرجّعوا" : "قاعد نطبّق", "اسم اسم، كل واحد يتحفظ كامل ولا ما يتحفظش");
        LinearLayout hero = Ui.card(this, 0xFF1A2232, 0x66D9B46C);
        TextView backup = Ui.text(this, "نسخة احتياطية: …", 13, Ui.med, Ui.SUB); backup.setTag("w_backup");
        hero.addView(backup);
        TextView count = Ui.num(this, "0 / 0", 15, Ui.bold, Ui.GOLD_L); count.setTag("w_count");
        count.setGravity(Gravity.END);
        hero.addView(count, Ui.lp(this, 10));
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setTag("w_bar");
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.GOLD));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF2A3344));
        bar.setMax(1000);
        hero.addView(bar, Ui.lp(this, 8));
        s.body.addView(hero);
        LinearLayout recent = Ui.card(this);
        line(recent, "آخر اللي اتصلحوا", 13, Ui.GOLD, 0);
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setTag("w_recent");
        recent.addView(list);
        s.body.addView(recent, Ui.lp(this, 12));
        LinearLayout info = Ui.card(this, Ui.WARM, 0x55D9B46C);
        line(info, "لو سكرت التطبيق ولا طفى الجوال توا", 13.5f, Ui.TXT, 0);
        line(info, "يكمّل من نفس الاسم لما تحله، ولا ترجع كل شي", 12, Ui.SUB, 6);
        s.body.addView(info, Ui.lp(this, 12));
        s.ghost("وقّف هنا", "btn_stop", Ui.RED, v -> { ApplyService.stop = true; ((TextView) v).setText("قاعد نوقف بعد الاسم هذا…"); });
        poll = new Runnable() {
            @Override public void run() {
                State.Progress p = State.progress;
                if (p != null) {
                    TextView b = root.findViewWithTag("w_backup");
                    if (b != null) {
                        if ("undo".equals(p.phase)) b.setText("التراجع من سجل آخر مرة");
                        else if ("backup".equals(p.phase)) b.setText("نسخة احتياطية: " + n(p.backupDone) + " / " + n(p.backupTotal));
                        else b.setText("نسخة احتياطية: انحفظت ✓");
                    }
                    TextView c = root.findViewWithTag("w_count");
                    if (c != null) c.setText(n(p.done) + " / " + n(p.total));
                    ProgressBar br = root.findViewWithTag("w_bar");
                    if (br != null) br.setProgress(p.total == 0 ? 0 : (int) (1000L * p.done / p.total));
                    LinearLayout l = root.findViewWithTag("w_recent");
                    if (l != null) {
                        l.removeAllViews();
                        for (String[] r : p.recent()) {
                            LinearLayout row = new LinearLayout(MainActivity.this);
                            row.setOrientation(LinearLayout.HORIZONTAL);
                            TextView a = Ui.text(MainActivity.this, "✓  " + r[0], 13.5f, Ui.med, Ui.TXT);
                            row.addView(a, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                            row.addView(Ui.num(MainActivity.this, r[1], 12, Ui.reg, Ui.SUB));
                            l.addView(row, Ui.lp(MainActivity.this, 10));
                        }
                    }
                    if (p.finished) { done(p); return; }
                }
                h.postDelayed(this, 250);
            }
        };
        h.post(poll);
    }

    void stopPoll() { if (poll != null) h.removeCallbacks(poll); poll = null; }

    // ---------- 8. خلصنا ----------
    void done(State.Progress p) {
        if (p.failed) {
            Scr s = new Scr("failed", "ما بديناش", "ما تغيّر حتى اسم");
            LinearLayout c = Ui.card(this, Ui.WARM, 0x66FF6B6B);
            line(c, "النسخة الاحتياطية ما انحفظتش", 15, Ui.TXT, 0);
            line(c, "شوف لو الذاكرة مليانة، وجرّب مرة ثانية. ما نبدوش التصليح من غير نسخة.", 12.5f, Ui.SUB, 8);
            line(c, p.error, 11.5f, Ui.MUTE, 8);
            s.body.addView(c);
            s.gold("رجوع", "btn_home", v -> home());
            return;
        }
        boolean undo = "undo".equals(p.phase);
        if (undo) {
            Scr s = new Scr("undone", "رجعت الأسماء", "زي ما كانت قبل آخر مرة");
            s.body.addView(stats(new String[][]{{n(p.done - p.skipped - p.errors), "رجع زي ما كان", "u_ok"}, {n(p.skipped), "عدلته بيدك", "u_skip"}, {n(p.errors), "ما رجعش", "u_err"}}, Ui.GREEN));
            if (p.skipped > 0) {
                LinearLayout c = Ui.card(this, Ui.WARM, 0x55D9B46C);
                line(c, "الأسماء اللي عدلتها بيدك ما لمسناهاش", 13.5f, Ui.TXT, 0);
                line(c, "تقدر ترجعهم من ملف النسخة في «النسخ الاحتياطية»", 12, Ui.SUB, 6);
                s.body.addView(c, Ui.lp(this, 12));
            }
            s.gold("تمام", "btn_home", v -> { State.result = null; home(); });
            return;
        }
        State.result = null;
        Scr s = new Scr("done", "خلصنا", "الأسماء مرتبة · " + when(System.currentTimeMillis()));
        LinearLayout hero = stats(new String[][]{{n(p.pairs), "كملت صيغتها", "d_pairs"}, {n(p.splits), "تفصلت", "d_splits"}, {n(p.created), "اسم جديد", "d_new"}}, Ui.GREEN);
        hero.addView(Ui.line(this));
        line(hero, p.errors == 0 ? "ما صار حتى خطأ" : n(p.errors) + " اسم ما اتصلحش، وقعد زي ما كان", 12, Ui.SUB, 0);
        line(hero, "واتساب يحدّث أسماءه بروحه خلال دقايق", 12, Ui.SUB, 6);
        s.body.addView(hero);
        LinearLayout b = Ui.card(this);
        line(b, "النسخة اللي قبل التغيير", 14, Ui.TXT, 0);
        TextView fn = Ui.num(this, p.backupName, 12.5f, Ui.bold, Ui.GREEN);
        fn.setGravity(Gravity.END);
        b.addView(fn, Ui.lp(this, 8));
        s.body.addView(b, Ui.lp(this, 12));
        if (ApplyService.stop) {
            LinearLayout w = Ui.card(this, Ui.WARM, 0x66F2B544);
            line(w, "وقفت في النص", 14, Ui.TXT, 0);
            line(w, "تقدر تكمّل من الرئيسية، ولا ترجّع اللي اترتب", 12, Ui.SUB, 6);
            s.body.addView(w, Ui.lp(this, 12));
        }
        s.ghost("تراجع عن آخر مرة", "btn_undo", Ui.GOLD, v -> undoScreen());
        s.gold("تمام", "btn_home", v -> home());
    }

    // ---------- 9. التراجع ----------
    void undoScreen() {
        Scr s = new Scr("undo", "تراجع عن آخر مرة", "نحسبوا شن يرجع…");
        ProgressBar pb = new ProgressBar(this);
        s.body.setGravity(Gravity.CENTER);
        s.body.addView(pb);
        bg.execute(() -> {
            Journal.Run run = Journal.load(this);
            int ins = 0, created = 0, upd = 0, del = 0;
            List<String> edited = new ArrayList<>();
            for (Journal.Entry e : run.done) {
                for (Journal.Op o : e.undo) switch (o.kind) { case "ins": ins++; break; case "new": created++; break; case "upd": upd++; break; case "del": del++; break; default: }
                if (Book.changedSince(getContentResolver(), e)) edited.add(e.name);
            }
            final int fi = ins, fc = created, fu = upd, fd = del, total = run.changes();
            long at = run.start == null ? 0 : run.start.optLong("at");
            h.post(() -> undoShow(fi, fc, fu, fd, total, edited, at, run.pending.size()));
        });
    }

    void undoShow(int ins, int created, int upd, int del, int total, List<String> edited, long at, int unknown) {
        Scr s = new Scr("undo", "تراجع عن آخر مرة", at == 0 ? "ما فيش شي نرجعوه" : "يرجع الأسماء زي ما كانت قبل " + when(at));
        LinearLayout c = Ui.card(this, 0xFF1A2232, 0x66D9B46C);
        String[][] rows = {{"الصيغ اللي تزادت", n(ins) + " تنشال"}, {"الأسماء الجديدة", n(created) + " تنمسح"}, {"الأرقام اللي انقلت", n(del) + " ترجع لأصحابها"}, {"الأرقام اللي تصلح شكلها", n(upd) + " ترجع زي ما كانت"}};
        for (int i = 0; i < rows.length; i++) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.addView(Ui.text(this, rows[i][0], 13.5f, Ui.med, Ui.TXT), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            r.addView(Ui.text(this, rows[i][1], 13, Ui.bold, Ui.GOLD_L));
            c.addView(r, Ui.lp(this, i == 0 ? 0 : 4));
            if (i < rows.length - 1) c.addView(Ui.line(this));
        }
        s.body.addView(c);
        if (!edited.isEmpty()) {
            LinearLayout w = Ui.card(this, Ui.WARM, 0x55D9B46C);
            line(w, "●  عدلت " + n(edited.size()) + " اسم بيدك بعد التنظيف", 14, Ui.TXT, 0);
            line(w, "«" + String.join("» و«", edited.subList(0, Math.min(3, edited.size()))) + "»" + (edited.size() > 3 ? " وغيرهم" : ""), 12.5f, Ui.GOLD_L, 6);
            line(w, "ما نلمسوهمش باش ما يضيعش تعديلك، وتقدر ترجعهم من ملف النسخة لو تبي", 12, Ui.SUB, 6);
            s.body.addView(w, Ui.lp(this, 12));
        }
        if (unknown > 0) {
            LinearLayout w = Ui.card(this, Ui.WARM, 0x55D9B46C);
            line(w, n(unknown) + " اسم انقطع الجوال وهو يتصلح", 13.5f, Ui.TXT, 0);
            line(w, "ما عندناش سجله الكامل، فما نلمسوهش. النسخة فيها الأصل.", 12, Ui.SUB, 6);
            s.body.addView(w, Ui.lp(this, 12));
        }
        LinearLayout f = Ui.card(this);
        line(f, "وفي فوق هذا: ملف النسخة", 13.5f, Ui.TXT, 0);
        line(f, "من «النسخ الاحتياطية» تفتح الملف في الأسماء وترجع منه أي اسم", 12, Ui.SUB, 6);
        s.body.addView(f, Ui.lp(this, 12));
        s.ghost("رجوع", "btn_back", Ui.SUB, v -> home());
        TextView go = s.gold(total == 0 ? "ما فيش شي نرجعوه" : "رجّع " + n(total) + " تغيير", "btn_do_undo", v -> { if (total > 0) startWork("undo"); });
        go.setEnabled(total > 0);
    }

    // ---------- الاستكمال ----------
    void resume(Journal.Run run) {
        if (!perm()) { scan(); return; }
        Scr s = new Scr("scanning", "نجهزوا الاستكمال", "نقروا الأسماء من جديد ونكملوا من وين وقفنا");
        ProgressBar pb = new ProgressBar(this);
        s.body.setGravity(Gravity.CENTER);
        s.body.addView(pb);
        bg.execute(() -> {
            JSONObject st = run.start;
            pf.fromJson(st.optJSONObject("settings"));
            State.book = Book.read(this, pf);
            State.deselected.clear();
            JSONArray des = st.optJSONArray("deselected");
            if (des != null) for (int i = 0; i < des.length(); i++) State.deselected.add(des.optLong(i));
            State.decisions = new Plan.Decisions();
            JSONObject dec = st.optJSONObject("decisions");
            if (dec != null) {
                JSONArray a = dec.optJSONArray("any"); if (a != null) for (int i = 0; i < a.length(); i++) State.decisions.processAnyway.add(a.optLong(i));
                JSONArray b = dec.optJSONArray("sim"); if (b != null) for (int i = 0; i < b.length(); i++) State.decisions.copySim.add(b.optLong(i));
                JSONObject nm = dec.optJSONObject("names");
                if (nm != null) for (Iterator<String> it = nm.keys(); it.hasNext(); ) { String k = it.next(); State.decisions.names.put(Long.parseLong(k), nm.optString(k)); }
            }
            State.replan(pf);
            // اللي اتصلحوا قبل ما يطلعوش في الخطة (ما عندهم شي ناقص)، ونسخ الشريحة ما تتعاودش
            for (Journal.Entry e : run.done) State.decisions.copySim.remove(e.contactId);
            State.replan(pf);
            h.post(() -> startWork("resume"));
        });
    }

    // ---------- 10. الإعدادات ----------
    void settings() {
        Scr s = new Scr("settings", "الإعدادات", "الاختيارات المبدئية، وتقدر تغيّرها");
        LinearLayout c = Ui.card(this);
        Ui.Toggle land = toggleRow(c, "الأرضي الليبي زي الجوال", "0612223344  ·  +218612223344", pf.landPairs, "t_land", true, false);
        Ui.Toggle fo = toggleRow(c, "الرقم الأجنبي يتحسب في الفصل", "لو الاسم فيه ليبي ومصري، يتفصلوا", pf.foreignCounts, "t_foreign", false, false);
        Ui.Toggle ph = toggleRow(c, "الصورة تنسخ للاسم المفصول", "باش تعرفه وقت يتصل", pf.copyPhoto, "t_photo", false, false);
        toggleRow(c, "الأرقام القصيرة والكودات", "1415 و*123# ما تتلمسش أبداً", false, null, false, true);
        toggleRow(c, "الصيغة الدولية بعلامة +", "00218 و00 الأجنبي يولوا + ديما", true, null, false, true);
        s.body.addView(c);
        line(s.body, "الحسابات اللي يرتبها", 14, Ui.GOLD, 14);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        final boolean[] acc = {pf.google, pf.samsung, pf.device};
        String[] names = {"جوجل", "سامسونج", "الجوال"};
        for (int i = 0; i < 4; i++) {
            TextView chip = Ui.text(this, i < 3 ? names[i] : "الشريحة", 13, Ui.bold, Ui.MUTE);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, Ui.dpi(this, 10), 0, Ui.dpi(this, 10));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) p.setMarginStart(Ui.dpi(this, 8));
            final int k = i;
            if (i < 3) {
                chip.setTag("acc_" + i);
                Runnable paint = () -> { chip.setBackground(acc[k] ? Ui.goldGrad(this, 20) : Ui.round(this, Ui.CARD2, Ui.LINE, 1, 20)); chip.setTextColor(acc[k] ? Ui.INK : Ui.MUTE); };
                paint.run();
                chip.setOnClickListener(v -> { acc[k] = !acc[k]; paint.run(); });
            } else chip.setBackground(Ui.round(this, Ui.CARD2, Ui.LINE, 1, 20));
            chips.addView(chip, p);
        }
        s.body.addView(chips, Ui.lp(this, 10));
        line(s.body, "واتساب وتيليقرام وفايبر: ما نكتبوش في أسماءهم، هم يقروا من أسماءك", 12, Ui.SUB, 10);
        line(s.body, "الشريحة: تشيل رقم واحد للاسم، فتقعد زي ما هي", 12, Ui.SUB, 4);
        s.gold("حفظ", "btn_save", v -> {
            pf.landPairs = land.on; pf.foreignCounts = fo.on; pf.copyPhoto = ph.on;
            pf.google = acc[0]; pf.samsung = acc[1]; pf.device = acc[2];
            pf.save();
            State.result = null;
            home();
        });
    }

    Ui.Toggle toggleRow(LinearLayout parent, String t, String sub, boolean on, String tag, boolean subIsNumber, boolean locked) {
        if (parent.getChildCount() > 0) parent.addView(Ui.line(this));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout txt = new LinearLayout(this); txt.setOrientation(LinearLayout.VERTICAL);
        txt.addView(Ui.text(this, t, 14, Ui.bold, Ui.TXT));
        TextView s = subIsNumber ? Ui.num(this, sub, 12, Ui.reg, Ui.SUB) : Ui.text(this, sub, 12, Ui.reg, Ui.SUB);
        if (subIsNumber) s.setGravity(Gravity.END);
        txt.addView(s, Ui.lp(this, 5));
        row.addView(txt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Ui.Toggle tg = new Ui.Toggle(this, on);
        if (locked) {
            TextView l = Ui.text(this, on ? "ديما" : "مقفول", 12.5f, Ui.bold, on ? Ui.GOLD : Ui.MUTE);
            row.addView(l);
        } else {
            tg.setTag(tag);
            row.addView(tg);
            tg.setOnClickListener(v -> { tg.on = !tg.on; tg.invalidate(); });
            row.setOnClickListener(v -> tg.performClick());
        }
        parent.addView(row);
        return tg;
    }

    // ---------- النسخ الاحتياطية ----------
    void backups() {
        Scr s = new Scr("backups", "النسخ الاحتياطية", "مجلد «منظف الأسماء» في Documents");
        JSONArray a = pf.backups();
        if (a.length() == 0) {
            LinearLayout c = Ui.card(this);
            line(c, "ما فيش نسخ لين توا", 14, Ui.TXT, 0);
            line(c, "أول ما تطبّق، تتاخذ نسخة كاملة من كل الأسماء قبل أي تغيير", 12.5f, Ui.SUB, 6);
            s.body.addView(c);
        }
        for (int i = a.length() - 1; i >= Math.max(0, a.length() - 5); i--) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            LinearLayout c = Ui.card(this);
            c.setOrientation(LinearLayout.HORIZONTAL);
            c.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout txt = new LinearLayout(this); txt.setOrientation(LinearLayout.VERTICAL);
            TextView fn = Ui.num(this, o.optString("name"), 13, Ui.bold, Ui.GREEN);
            fn.setGravity(Gravity.END);
            txt.addView(fn);
            txt.addView(Ui.text(this, n(o.optInt("count")) + " اسم · " + when(o.optLong("at")), 12, Ui.reg, Ui.SUB), Ui.lp(this, 6));
            c.addView(txt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            TextView open = Ui.pill(this, "افتحه في الأسماء", Ui.GOLD);
            String uri = o.optString("uri");
            open.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), "text/x-vcard").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                } catch (RuntimeException e) {
                    new AlertDialog.Builder(this).setMessage("الملف ما انفتحش. لقاه في Documents › منظف الأسماء").setPositiveButton("تمام", null).show();
                }
            });
            c.addView(open);
            s.body.addView(c, Ui.lp(this, 10));
        }
        line(s.body, "فتح الملف في الأسماء يزيد الأسماء اللي فيه، ما يمسحش حتى اسم", 12, Ui.MUTE, 12);
        s.gold("رجوع", "btn_home", v -> home());
    }
}
