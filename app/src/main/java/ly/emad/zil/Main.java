package ly.emad.zil;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** الشاشة الرئيسية: المحادثات، الوسائط، الإحصائيات، والرسالة المباشرة. */
public class Main extends Activity {

    static final String CHANGED = "ly.emad.zil.CHANGED";
    static final int TAB_CHATS = 0, TAB_MEDIA = 1, TAB_STATS = 2, TAB_DIRECT = 3;

    final ExecutorService bg = Executors.newSingleThreadExecutor();
    final Handler ui = new Handler(Looper.getMainLooper());

    int tab = TAB_CHATS;
    String filter = "all"; // all | unreplied | deleted | numbers
    String search = "";
    String mediaKind = Parse.IMAGE;

    FrameLayout content;
    FrameLayout page, peek;
    Pager pager;
    View line;
    int shownTab = -1;
    boolean pendingShow;
    static final String NO_SWIPE = "noswipe";
    TextView subtitle;
    LinearLayout nav;
    MediaPlayer player;

    private final BroadcastReceiver changed = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (tab == TAB_CHATS || tab == TAB_MEDIA) refreshSoon();
        }
    };
    private final Runnable refresh = this::show;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Prefs.apply(this);
        Ui.statusBars(this);
        if (b != null) tab = b.getInt("tab", TAB_CHATS);
        if (getIntent() != null) tab = getIntent().getIntExtra("tab", tab);

        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout head = Ui.row(this);
        head.setBackgroundColor(Ui.BAR);
        head.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 12));
        LinearLayout titles = Ui.col(this);
        subtitle = Ui.text(this, "", 13, Ui.med, Ui.GOLD);
        titles.addView(subtitle);
        TextView title = Ui.text(this, "ظِل", 28, Ui.bold, Ui.TEXT);
        title.setPadding(0, Ui.dp(this, 4), 0, 0);
        titles.addView(title);
        head.addView(titles, Ui.weight());
        TextView gear = Ui.button(this, "الإعدادات", Ui.FIELD, Ui.GOLD, Ui.LINE);
        gear.setOnClickListener(v -> startActivity(new Intent(this, Settings.class)));
        head.addView(gear);
        root.addView(head);

        // الصفحات: الحالية، وجنبها صفحة التبويب الجاي تبان وأنت تسحب
        pager = new Pager(this);
        content = pager;
        peek = new FrameLayout(this);
        peek.setVisibility(View.INVISIBLE);
        page = new FrameLayout(this);
        pager.addView(peek, new FrameLayout.LayoutParams(-1, -1));
        pager.addView(page, new FrameLayout.LayoutParams(-1, -1));
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        nav = Ui.row(this);
        nav.setBackgroundColor(Ui.BAR);
        nav.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 10));
        String[] names = {"المحادثات", "الوسائط", "الإحصائيات", "رسالة مباشرة"};
        for (int i = 0; i < names.length; i++) {
            final int t = i;
            TextView n = Ui.text(this, names[i], 13, Ui.bold, Ui.MUTED);
            n.setGravity(Gravity.CENTER);
            n.setMinHeight(Ui.dp(this, 48));
            n.setClickable(true);
            n.setContentDescription(names[i]);
            Ui.bg(n, Ui.BAR, 0, 14);
            n.setOnClickListener(v -> { pager.reset(); tab = t; show(); });
            nav.addView(n, Ui.weight());
        }
        // خط ذهبي فوق التبويب المختار، يمشي مع الصبع وأنت تسحب
        FrameLayout navWrap = new FrameLayout(this);
        navWrap.addView(nav, new FrameLayout.LayoutParams(-1, -2));
        line = new View(this);
        line.setBackground(Ui.round(this, Ui.GOLD, 0, 2));
        navWrap.addView(line, new FrameLayout.LayoutParams(0, Ui.dp(this, 3), Gravity.TOP | Gravity.LEFT));
        nav.addOnLayoutChangeListener((v, l, tp, r, bt, ol, ot, or, ob) -> { if (r - l != or - ol) v.post(() -> placeIndicator(pager.dx == 0 ? tab : pager.pos)); });
        root.addView(navWrap);
        setContentView(root);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.hasExtra("tab")) { tab = i.getIntExtra("tab", tab); show(); }
    }

    @Override protected void onResume() {
        super.onResume();
        Prefs.apply(this);
        registerReceiver(changed, new IntentFilter(CHANGED), RECEIVER_NOT_EXPORTED);
        Saver.scanSoon(this, 0);
        // الإذن مفعّل لكن النظام فصل القارئ (بعد تحديث أو إيقاف): نطلب ربطه من جديد
        if (Prefs.listenerOn(this) && !Listener.connected) Prefs.rebind(this);
        WaWidget.get(this).fresh(false);
        show();
    }

    @Override protected void onPause() {
        super.onPause();
        try { unregisterReceiver(changed); } catch (RuntimeException ignored) { }
        stopPlayer();
    }

    void refreshSoon() {
        ui.removeCallbacks(refresh);
        ui.postDelayed(refresh, 400);
    }

    void show() {
        // وأنت تسحب ما نعيدوش بناء الصفحة من تحت صبعك: نأجلوها لين توقف
        if (pager.busy()) { pendingShow = true; return; }
        pendingShow = false;
        pager.reset();
        boolean listener = Prefs.listenerOn(this);
        subtitle.setText(listener ? "القراءة المخفية مفعّلة" : "القراءة المخفية متوقفة: فعّل الإذن");
        subtitle.setTextColor(listener ? Ui.GOLD : Ui.RED);
        placeIndicator(tab);
        if (shownTab == TAB_MEDIA && tab != TAB_MEDIA) stopPlayer(); // طلعت من الوسائط: الصوتية توقف
        shownTab = tab;
        page.removeAllViews();
        page.addView(build(tab));
    }

    View build(int k) {
        switch (k) {
            case TAB_MEDIA: return mediaTab();
            case TAB_STATS: return statsTab();
            case TAB_DIRECT: return directTab();
            default: return chatsTab();
        }
    }

    // ———————————————— المحادثات ————————————————

    View chatsTab() {
        LinearLayout box = Ui.col(this);
        LinearLayout top = Ui.col(this);
        top.setBackgroundColor(Ui.BAR);
        top.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 12));

        // بطاقة واحدة فقط: الأهم أولًا
        String why = WaWidget.get(this).problem();
        if (Prefs.listenerOn(this) && why != null) top.addView(widgetBanner(why));
        else if (!Prefs.listenerOn(this) || !Saver.allowed()) top.addView(setupBanner());

        EditText q = new EditText(this);
        q.setHint("ابحث باسم أو كلمة أو رقم");
        q.setText(search);
        q.setSingleLine(true);
        q.setTextColor(Ui.TEXT);
        q.setHintTextColor(Ui.DIM);
        q.setTypeface(Ui.reg);
        q.setTextSize(15);
        q.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        q.setMinHeight(Ui.dp(this, 46));
        q.setBackground(Ui.round(this, Ui.FIELD, Ui.LINE, 14));
        q.setContentDescription("بحث");
        top.addView(q, Ui.margins(this, -1, -2, 0, 10, 0, 10));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = Ui.row(this);
        Db db = Db.get(this);
        int unreplied = db.unrepliedCount();
        String[][] fs = {{"all", "الكل"}, {"unreplied", "غير مردود عليها · " + unreplied},
                {"deleted", "المحذوفة"}, {"numbers", "أرقام جديدة · " + db.numbers().size()}};
        for (String[] f : fs) {
            boolean on = f[0].equals(filter);
            TextView c = Ui.chip(this, f[1], on ? Ui.GREEN : 0, on ? Ui.INK : Ui.SOFT);
            c.setOnClickListener(v -> { filter = f[0]; show(); });
            chips.addView(c, Ui.margins(this, -2, -2, 0, 0, 8, 0));
        }
        hs.addView(chips);
        top.addView(hs);
        box.addView(top);

        ScrollView sc = new ScrollView(this);
        LinearLayout list = Ui.col(this);
        list.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 16));
        sc.addView(list);
        box.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        fillChats(list);
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                search = s.toString();
                list.removeAllViews();
                fillChats(list);
            }
        });
        return box;
    }

    View setupBanner() {
        LinearLayout b = Ui.col(this);
        b.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        b.setBackground(Ui.round(this, Ui.AMBER_BG, 0xFF8A6A2E, 16));
        b.addView(Ui.text(this, "بقيت خطوة واحدة", 14, Ui.bold, Ui.AMBER));
        String need = !Prefs.listenerOn(this) ? "فعّل «الوصول إلى الإشعارات» لعرض رسائل واتساب هنا."
                : "فعّل «الوصول إلى كل الملفات» لحفظ الصور والصوتيات قبل حذفها.";
        TextView t = Ui.text(this, need, 13, Ui.reg, 0xFFF1E6CE);
        t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
        b.addView(t);
        TextView go = Ui.button(this, "افتح الإعدادات", Ui.GOLD, Ui.INK, 0);
        go.setOnClickListener(v -> startActivity(new Intent(this, Settings.class)));
        b.addView(go, Ui.lp(-2, -2));
        LinearLayout.LayoutParams p = Ui.margins(this, -1, -2, 0, 10, 0, 0);
        b.setLayoutParams(p);
        return b;
    }

    /** أداة واتساب مفعّلة ولا تعطي شيئًا: يُقال هنا بوضوح، لا يُكتشف بعد أيام. */
    View widgetBanner(String why) {
        LinearLayout b = Ui.col(this);
        b.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        b.setBackground(Ui.round(this, Ui.AMBER_BG, 0xFF8A6A2E, 16));
        b.addView(Ui.text(this, "لا تصل رسائل الغرف المكتومة", 14, Ui.bold, Ui.AMBER));
        TextView t = Ui.text(this, why, 13, Ui.reg, 0xFFF1E6CE);
        t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
        b.addView(t);
        TextView go = Ui.button(this, "عرض السبب", Ui.GOLD, Ui.INK, 0);
        go.setOnClickListener(v -> Prefs.openGroups(this));
        b.addView(go, Ui.lp(-2, -2));
        b.setLayoutParams(Ui.margins(this, -1, -2, 0, 10, 0, 0));
        return b;
    }

    void fillChats(LinearLayout list) {
        Db db = Db.get(this);
        if ("numbers".equals(filter)) {
            List<Db.Num> nums = db.numbers();
            if (nums.isEmpty()) list.addView(empty("يظهر هنا كل رقم غير محفوظ لديك يراسلك على واتساب، مع دولته ووقت أول رسالة."));
            for (Db.Num n : nums) list.addView(numberRow(n));
            return;
        }
        List<Db.Conv> cs = db.convs(filter, search);
        if (cs.isEmpty()) {
            list.addView(empty(search.isEmpty()
                    ? (Prefs.listenerOn(this) ? "ستظهر رسائل واتساب هنا عند وصولها." : "فعّل الوصول إلى الإشعارات من الإعدادات.")
                    : "لا توجد نتائج."));
        }
        for (Db.Conv c : cs) list.addView(convRow(c));
    }

    View empty(String s) {
        TextView t = Ui.text(this, s, 15, Ui.reg, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setPadding(Ui.dp(this, 24), Ui.dp(this, 48), Ui.dp(this, 24), Ui.dp(this, 48));
        return t;
    }

    static int avatarColor(String name) {
        int[] cs = {0xFFD9B66E, 0xFF1FA855, 0xFF5FB3A1, 0xFFC98F5A, 0xFF8DA2D6, 0xFF9DBAAD, 0xFFB98BD1};
        return cs[Math.abs(name.hashCode()) % cs.length];
    }

    View avatar(String name, int sizeDp) {
        String s = name.trim().isEmpty() ? "؟" : name.trim().substring(0, name.trim().offsetByCodePoints(0, 1));
        if (Parse.isPhoneTitle(name)) s = "+";
        TextView a = Ui.text(this, s, sizeDp * 0.38f, Ui.bold, Ui.INK);
        a.setGravity(Gravity.CENTER);
        a.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        a.setBackground(Ui.round(this, avatarColor(name), 0, sizeDp / 2f));
        a.setLayoutParams(Ui.lp(Ui.dp(this, sizeDp), Ui.dp(this, sizeDp)));
        return a;
    }

    static String preview(String kind, String text, String dur) {
        if (Parse.VOICE.equals(kind)) return "رسالة صوتية" + (dur == null || dur.isEmpty() ? "" : " " + dur);
        return text == null ? "" : text.replace('\n', ' ');
    }

    View convRow(Db.Conv c) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 8), Ui.dp(this, 11), Ui.dp(this, 8), Ui.dp(this, 11));
        r.setClickable(true);
        Ui.bg(r, c.unreplied() ? Ui.CARD : Ui.BG, 0, 14);
        r.addView(avatar(c.conv, 48));

        LinearLayout mid = Ui.col(this);
        mid.setPaddingRelative(Ui.dp(this, 12), 0, 0, 0);
        LinearLayout l1 = Ui.row(this);
        TextView name = Ui.text(this, display(c.conv), 16, Ui.bold, Ui.TEXT);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l1.addView(name, Ui.weight());
        if (c.pkg != null && c.pkg.startsWith(Listener.WB)) l1.addView(Ui.tag(this, "أعمال", Ui.LINE2, Ui.MINT), Ui.margins(this, -2, -2, 6, 0, 6, 0));
        if (c.pkg != null && c.pkg.endsWith(":dual")) l1.addView(Ui.tag(this, "المزدوج", Ui.LINE2, Ui.BLUE), Ui.margins(this, -2, -2, 6, 0, 6, 0));
        l1.addView(Ui.text(this, Ui.when(c.lastTs), 12, Ui.med, c.unreplied() ? Ui.GREEN : Ui.DIM));
        mid.addView(l1);

        LinearLayout l2 = Ui.row(this);
        String who = c.group && c.lastSender != null && !c.lastSender.isEmpty() && !c.lastSender.equals(c.conv) ? c.lastSender + ": " : "";
        TextView pv = Ui.text(this, who + preview(Parse.kindOf(c.lastText), c.lastText, null), 14, Ui.reg, Ui.MUTED);
        pv.setSingleLine(true);
        pv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l2.addView(pv, Ui.weight());
        if (c.unreplied() && c.count > 0) {
            TextView n = Ui.text(this, String.valueOf(c.count), 12, Ui.bold, Ui.INK);
            n.setGravity(Gravity.CENTER);
            n.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            n.setMinWidth(Ui.dp(this, 22));
            n.setPadding(Ui.dp(this, 6), Ui.dp(this, 3), Ui.dp(this, 6), Ui.dp(this, 3));
            n.setBackground(Ui.round(this, Ui.GREEN, 0, 11));
            l2.addView(n, Ui.margins(this, -2, -2, 8, 0, 0, 0));
        }
        mid.addView(l2, Ui.margins(this, -1, -2, 0, 5, 0, 0));

        LinearLayout tags = Ui.row(this);
        if (c.deleted > 0) tags.addView(Ui.tag(this, c.deleted == 1 ? "رسالة محذوفة محفوظة" : c.deleted + " رسائل محذوفة محفوظة", Ui.AMBER_BG, Ui.AMBER), Ui.margins(this, -2, -2, 0, 0, 6, 0));
        if (Parse.isPhoneTitle(c.conv)) {
            String reg = Phones.region(Parse.phoneFromTitle(c.conv));
            tags.addView(Ui.tag(this, "رقم غير محفوظ" + (reg.isEmpty() ? "" : " · " + Phones.country(reg)), Ui.LINE2, Ui.BLUE), Ui.margins(this, -2, -2, 0, 0, 6, 0));
        }
        if (c.unreplied() && System.currentTimeMillis() - c.lastInTs > 3_600_000L) {
            tags.addView(Ui.tag(this, "لم ترد منذ " + Ui.minutes(System.currentTimeMillis() - c.lastInTs), Ui.RED_BG, Ui.RED), Ui.margins(this, -2, -2, 0, 0, 6, 0));
        }
        if (tags.getChildCount() > 0) mid.addView(tags, Ui.margins(this, -1, -2, 0, 6, 0, 0));

        r.addView(mid, Ui.weight());
        r.setOnClickListener(v -> openChat(c.pkg, c.conv));
        r.setContentDescription(c.conv);
        LinearLayout.LayoutParams p = Ui.margins(this, -1, -2, 0, 0, 0, 2);
        r.setLayoutParams(p);
        return r;
    }

    /** الأرقام تنعرض من اليسار لليمين حتى ما تتقلبش. */
    static String display(String s) {
        return Parse.isPhoneTitle(s) ? "\u200E" + s : s;
    }

    View numberRow(Db.Num n) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
        r.setClickable(true);
        Ui.bg(r, Ui.CARD, Ui.LINE2, 14);
        TextView f = Ui.text(this, Phones.flag(n.region), 26, Ui.reg, Ui.TEXT);
        r.addView(f);
        LinearLayout mid = Ui.col(this);
        mid.setPaddingRelative(Ui.dp(this, 12), 0, 0, 0);
        mid.addView(Ui.text(this, "\u200E" + n.number, 16, Ui.bold, Ui.TEXT));
        TextView s = Ui.text(this, (n.region == null || n.region.isEmpty() ? "دولة غير معروفة" : Phones.country(n.region))
                + " · أول رسالة " + Ui.dateTime(n.firstTs), 13, Ui.reg, Ui.MUTED);
        s.setPadding(0, Ui.dp(this, 4), 0, 0);
        mid.addView(s);
        r.addView(mid, Ui.weight());
        TextView cp = Ui.button(this, "نسخ", Ui.GOLD, Ui.INK, 0);
        cp.setOnClickListener(v -> Ui.copy(this, "رقم", n.number));
        r.addView(cp);
        String pkg = findPkgFor(n.conv);
        r.setOnClickListener(v -> openChat(pkg, n.conv));
        r.setLayoutParams(Ui.margins(this, -1, -2, 0, 0, 0, 8));
        return r;
    }

    String findPkgFor(String conv) {
        for (Db.Conv c : Db.get(this).convs("all", null)) if (c.conv.equals(conv)) return c.pkg;
        return Listener.WA;
    }

    void openChat(String pkg, String conv) {
        startActivity(new Intent(this, Chat.class).putExtra("pkg", pkg).putExtra("conv", conv));
    }

    // ———————————————— الوسائط ————————————————

    View mediaTab() {
        LinearLayout box = Ui.col(this);
        LinearLayout top = Ui.col(this);
        top.setBackgroundColor(Ui.BAR);
        top.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 12));
        TextView pick = Ui.button(this, "استخراج النص من صورة في المعرض", Ui.GOLD, Ui.INK, 0);
        pick.setOnClickListener(v -> startActivity(new Intent(this, OcrScreen.class).putExtra("pick", true)));
        top.addView(pick, Ui.lp(-1, -2));
        LinearLayout chips = Ui.row(this);
        chips.setTag(NO_SWIPE);
        String[][] ks = {{Parse.IMAGE, "الصور"}, {Parse.VOICE, "الصوتيات"}, {Parse.VIDEO, "الفيديو"}, {Parse.DOC, "المستندات"}};
        for (String[] k : ks) {
            boolean on = k[0].equals(mediaKind);
            TextView c = Ui.chip(this, k[1], on ? Ui.GREEN : 0, on ? Ui.INK : Ui.SOFT);
            c.setOnClickListener(v -> { mediaKind = k[0]; show(); });
            chips.addView(c, Ui.margins(this, -2, -2, 0, 10, 8, 0));
        }
        top.addView(chips);
        box.addView(top);

        ScrollView sc = new ScrollView(this);
        LinearLayout list = Ui.col(this);
        list.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 16));
        sc.addView(list);
        box.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        if (!Saver.allowed()) {
            list.addView(empty("فعّل «الوصول إلى كل الملفات» من الإعدادات لحفظ نسخة من كل صورة ورسالة صوتية تصلك، فتبقى لديك حتى لو حذفها المرسل."));
            return box;
        }
        List<Db.Media> ms = Db.get(this).media(mediaKind, 300);
        if (ms.isEmpty()) list.addView(empty("لا توجد ملفات محفوظة بعد. تُحفظ تلقائيًا عند تنزيلها في واتساب."));
        for (Db.Media m : ms) list.addView(mediaRow(m));
        return box;
    }

    View mediaRow(Db.Media m) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        r.setClickable(true);
        Ui.bg(r, Ui.CARD, Ui.LINE2, 14);
        File f = new File(m.path);
        if (Parse.IMAGE.equals(m.kind)) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(Ui.round(this, Ui.FIELD, 0, 10));
            iv.setClipToOutline(true);
            r.addView(iv, Ui.lp(Ui.dp(this, 60), Ui.dp(this, 60)));
            bg.execute(() -> {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 8;
                Bitmap bm = BitmapFactory.decodeFile(m.path, o);
                ui.post(() -> iv.setImageBitmap(bm));
            });
        } else {
            String icon = Parse.VOICE.equals(m.kind) ? "▶" : Parse.VIDEO.equals(m.kind) ? "▶" : "≡";
            TextView ic = Ui.text(this, icon, 20, Ui.bold, Ui.INK);
            ic.setGravity(Gravity.CENTER);
            ic.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            ic.setBackground(Ui.round(this, Parse.VOICE.equals(m.kind) ? Ui.GREEN : Ui.GOLD, 0, 22));
            r.addView(ic, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));
        }
        LinearLayout mid = Ui.col(this);
        mid.setPaddingRelative(Ui.dp(this, 12), 0, 0, 0);
        mid.addView(Ui.text(this, Ui.dateTime(m.ts), 14, Ui.bold, Ui.TEXT));
        String sub = (m.pkg != null && m.pkg.startsWith(Listener.WB) ? "واتساب أعمال · " : "واتساب · ") + kb(m.size);
        if (Parse.DOC.equals(m.kind)) sub = f.getName() + " · " + kb(m.size);
        TextView s = Ui.text(this, sub, 12, Ui.reg, Ui.MUTED);
        s.setPadding(0, Ui.dp(this, 4), 0, 0);
        mid.addView(s);
        if (m.transcript != null && !m.transcript.isEmpty()) {
            TextView t = Ui.text(this, m.transcript, 14, Ui.reg, Ui.SOFT);
            t.setTextIsSelectable(true);
            t.setPadding(0, Ui.dp(this, 6), 0, 0);
            mid.addView(t);
        }
        r.addView(mid, Ui.weight());

        if (Parse.IMAGE.equals(m.kind)) {
            r.setOnClickListener(v -> startActivity(new Intent(this, OcrScreen.class).putExtra("path", m.path)));
        } else if (Parse.VOICE.equals(m.kind)) {
            r.setOnClickListener(v -> play(m.path));
            if (m.transcript == null || m.transcript.isEmpty()) {
                TextView tr = Ui.button(this, "تحويل إلى نص", Ui.GOLD, Ui.INK, 0);
                tr.setOnClickListener(v -> transcribe(this, m.path, tr, this::show));
                r.addView(tr);
            }
        } else {
            r.setOnClickListener(v -> Files.open(this, f));
        }
        r.setLayoutParams(Ui.margins(this, -1, -2, 0, 0, 0, 8));
        return r;
    }

    static String kb(long b) {
        if (b < 1024 * 1024) return Math.max(1, b / 1024) + " ك.ب";
        return String.format(java.util.Locale.ENGLISH, "%.1f م.ب", b / 1048576.0);
    }

    void play(String path) {
        stopPlayer();
        try {
            player = new MediaPlayer();
            player.setDataSource(path);
            player.setOnCompletionListener(mp -> stopPlayer());
            player.prepare();
            player.start();
            Ui.toast(this, "جارٍ التشغيل… اضغط مرة أخرى للإيقاف");
        } catch (Exception e) {
            Ui.toast(this, "تعذّر تشغيل الملف");
            stopPlayer();
        }
    }

    void stopPlayer() {
        if (player != null) {
            try { player.release(); } catch (RuntimeException ignored) { }
            player = null;
        }
    }

    /** تحويل صوتية لنص عبر Gemini، والنتيجة تنحفظ مع الملف. */
    static void transcribe(Activity a, String path, TextView btn, Runnable done) {
        if (!Ai.ready(a)) {
            Ui.toast(a, "أضف مفتاح Gemini من الإعدادات لتحويل الصوتيات إلى نص.");
            a.startActivity(new Intent(a, Settings.class));
            return;
        }
        btn.setEnabled(false);
        btn.setText("جارٍ التحويل…");
        new Thread(() -> {
            String out, err = null;
            try {
                byte[] data = java.nio.file.Files.readAllBytes(new File(path).toPath());
                out = Ai.withFile(a, Ai.VOICE_PROMPT, data, Ai.mimeOf(path));
                Db.get(a).setTranscript(path, out);
            } catch (Exception e) {
                out = null;
                err = e instanceof Ai.AiException ? e.getMessage() : "تعذّرت قراءة الملف.";
            }
            final String error = err;
            a.runOnUiThread(() -> {
                if (error != null) {
                    Ui.toast(a, error);
                    btn.setEnabled(true);
                    btn.setText("تحويل إلى نص");
                } else done.run();
            });
        }).start();
    }

    // ———————————————— الإحصائيات ————————————————

    static long todayStart() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    View statsTab() {
        ScrollView sc = new ScrollView(this);
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 20));
        sc.addView(l);
        Db db = Db.get(this);
        long today = todayStart();

        LinearLayout kpis = Ui.row(this);
        kpis.addView(kpi(String.valueOf(db.count("me=0 AND ts>=?", String.valueOf(today))), "رسائل وصلت اليوم"), Ui.weight());
        kpis.addView(space(8));
        kpis.addView(kpi(String.valueOf(db.unrepliedCount()), "محادثات تنتظر ردك"), Ui.weight());
        kpis.addView(space(8));
        kpis.addView(kpi(String.valueOf(db.count("deleted=1 AND ts>=?", String.valueOf(today - 6 * 86_400_000L))), "محذوفة هذا الأسبوع"), Ui.weight());
        l.addView(kpis);

        // الوقت في واتساب
        LinearLayout usage = card("وقتك في واتساب");
        if (!Usage.allowed(this)) {
            TextView t = Ui.text(this, "فعّل «الوصول إلى بيانات الاستخدام» لحساب وقتك اليومي في واتساب.", 14, Ui.reg, Ui.SOFT);
            usage.addView(t);
            TextView go = Ui.button(this, "تفعيل", Ui.GOLD, Ui.INK, 0);
            go.setOnClickListener(v -> Prefs.openUsage(this));
            usage.addView(go, Ui.margins(this, -2, -2, 0, 10, 0, 0));
        } else {
            long[] wk = Usage.week(this, today);
            TextView big = Ui.text(this, Ui.minutes(Math.max(0, wk[6])), 30, Ui.bold, Ui.GOLD_HI);
            usage.addView(big);
            long sum = 0; for (long x : wk) sum += Math.max(0, x);
            TextView s = Ui.text(this, "اليوم · المعدّل اليومي هذا الأسبوع " + Ui.minutes(sum / 7), 13, Ui.reg, Ui.MUTED);
            s.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
            usage.addView(s);
            float[] v = new float[7];
            for (int i = 0; i < 7; i++) v[i] = Math.max(0, wk[i]) / 60000f;
            usage.addView(new Bars(this, v, dayLabels(today), Ui.GOLD, "د"), Ui.lp(-1, Ui.dp(this, 150)));
        }
        l.addView(usage);

        LinearLayout perDay = card("الرسائل الواردة في آخر 7 أيام");
        int[] pd = db.perDay(today);
        float[] fv = new float[7];
        for (int i = 0; i < 7; i++) fv[i] = pd[i];
        perDay.addView(new Bars(this, fv, dayLabels(today), Ui.GREEN, ""), Ui.lp(-1, Ui.dp(this, 150)));
        l.addView(perDay);

        LinearLayout tops = card("الأكثر مراسلةً لك هذا الأسبوع");
        List<String[]> top = db.top(today - 6 * 86_400_000L, 5);
        if (top.isEmpty()) tops.addView(Ui.text(this, "لا توجد بيانات بعد.", 14, Ui.reg, Ui.MUTED));
        int max = top.isEmpty() ? 1 : Integer.parseInt(top.get(0)[1]);
        for (String[] t : top) tops.addView(topRow(t[0], Integer.parseInt(t[1]), max));
        l.addView(tops);

        LinearLayout hours = card("أوقات الذروة (آخر 30 يوم)");
        int[] ph = db.perHour(today - 29 * 86_400_000L);
        float[] hv = new float[24];
        String[] hl = new String[24];
        int peak = 0;
        for (int i = 0; i < 24; i++) { hv[i] = ph[i]; hl[i] = i % 6 == 0 ? String.valueOf(i) : ""; if (ph[i] > ph[peak]) peak = i; }
        if (ph[peak] > 0) {
            TextView p = Ui.text(this, "أكثر ساعة تصلك فيها الرسائل: " + peak + ":00 – " + (peak + 1) + ":00", 14, Ui.med, Ui.SOFT);
            p.setPadding(0, 0, 0, Ui.dp(this, 8));
            hours.addView(p);
        }
        hours.addView(new Bars(this, hv, hl, Ui.MINT, ""), Ui.lp(-1, Ui.dp(this, 130)));
        l.addView(hours);
        return sc;
    }

    static String[] dayLabels(long today) {
        String[] names = {"أحد", "اثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة", "سبت"};
        String[] out = new String[7];
        Calendar c = Calendar.getInstance();
        for (int i = 0; i < 7; i++) {
            c.setTimeInMillis(today - (6 - i) * 86_400_000L);
            out[i] = i == 6 ? "اليوم" : names[c.get(Calendar.DAY_OF_WEEK) - 1];
        }
        return out;
    }

    View space(int dp) { View v = new View(this); v.setLayoutParams(Ui.lp(Ui.dp(this, dp), 1)); return v; }

    View kpi(String big, String label) {
        LinearLayout k = Ui.col(this);
        k.setPadding(Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14));
        k.setBackground(Ui.round(this, Ui.CARD, Ui.LINE2, 16));
        k.addView(Ui.text(this, big, 26, Ui.bold, Ui.GOLD_HI));
        TextView t = Ui.text(this, label, 12, Ui.med, Ui.MUTED);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        k.addView(t);
        return k;
    }

    LinearLayout card(String title) {
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        c.setBackground(Ui.round(this, Ui.CARD, Ui.LINE2, 18));
        TextView t = Ui.text(this, title, 15, Ui.bold, Ui.GOLD);
        t.setPadding(0, 0, 0, Ui.dp(this, 10));
        c.addView(t);
        c.setLayoutParams(Ui.margins(this, -1, -2, 0, 12, 0, 0));
        return c;
    }

    View topRow(String name, int n, int max) {
        LinearLayout r = Ui.col(this);
        r.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        LinearLayout l1 = Ui.row(this);
        TextView nm = Ui.text(this, display(name), 14, Ui.med, Ui.TEXT);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l1.addView(nm, Ui.weight());
        l1.addView(Ui.text(this, String.valueOf(n), 14, Ui.bold, Ui.GOLD));
        r.addView(l1);
        View bar = new View(this);
        bar.setBackground(Ui.round(this, Ui.GREEN, 0, 3));
        LinearLayout track = Ui.row(this);
        track.setBackground(Ui.round(this, Ui.LINE2, 0, 3));
        track.addView(bar, new LinearLayout.LayoutParams(0, Ui.dp(this, 6), Math.max(0.02f, n / (float) max)));
        View rest = new View(this);
        track.addView(rest, new LinearLayout.LayoutParams(0, Ui.dp(this, 6), Math.max(0f, 1f - n / (float) max)));
        r.addView(track, Ui.margins(this, -1, Ui.dp(this, 6), 0, 6, 0, 0));
        return r;
    }

    // ———————————————— الرسالة المباشرة ————————————————

    View directTab() {
        ScrollView sc = new ScrollView(this);
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 20));
        sc.addView(l);
        l.addView(Ui.text(this, "راسل أي رقم دون حفظه", 20, Ui.bold, Ui.TEXT));
        TextView hint = Ui.text(this, "اضغط على الخانة ليُلصق الرقم المنسوخ تلقائيًا. الرقم الليبي لا يحتاج إلى ‎+218.", 14, Ui.reg, Ui.MUTED);
        hint.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 14));
        l.addView(hint);

        EditText num = new EditText(this);
        num.setHint("09XXXXXXXX أو +216…");
        num.setInputType(InputType.TYPE_CLASS_PHONE);
        num.setTextColor(Ui.TEXT);
        num.setHintTextColor(Ui.DIM);
        num.setTypeface(Ui.bold);
        num.setTextSize(22);
        num.setTextDirection(View.TEXT_DIRECTION_LTR);
        num.setGravity(Gravity.CENTER);
        num.setMinHeight(Ui.dp(this, 60));
        num.setBackground(Ui.round(this, Ui.FIELD, Ui.GOLD, 16));
        num.setContentDescription("رقم الهاتف");
        l.addView(num, Ui.lp(-1, -2));

        TextView found = Ui.text(this, "", 14, Ui.med, Ui.MINT);
        found.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        found.setTextDirection(View.TEXT_DIRECTION_RTL);
        l.addView(found);

        Runnable update = () -> {
            String d = Phones.forWhatsApp(num.getText().toString());
            if (d == null) { found.setText(""); return; }
            String reg = Phones.region("+" + d);
            found.setText(Phones.flag(reg) + "  " + (reg.isEmpty() ? "" : Phones.country(reg) + " · ") + "\u200E+" + d);
        };
        num.setOnFocusChangeListener((v, has) -> { if (has) pasteInto(num); });
        num.setOnClickListener(v -> { if (num.getText().length() == 0) pasteInto(num); });
        num.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { update.run(); }
        });

        LinearLayout btns = Ui.col(this);
        List<WhatsAppFinder.Copy> copies = WhatsAppFinder.find(this);
        if (copies.isEmpty()) btns.addView(empty("واتساب غير مثبّت على الهاتف."));
        for (WhatsAppFinder.Copy cp : copies) {
            String label = cp.isClone() ? "النسخة المزدوجة (" + cp.label + ")"
                    : Listener.WB.equals(cp.packageName) ? "واتساب أعمال" : cp.label;
            TextView b = Ui.button(this, label, cp.isClone() ? 0 : Listener.WB.equals(cp.packageName) ? Ui.GOLD : Ui.GREEN,
                    cp.isClone() ? Ui.TEXT : Ui.INK, cp.isClone() ? Ui.LINE : 0);
            b.setMinHeight(Ui.dp(this, 54));
            b.setTextSize(16);
            b.setOnClickListener(v -> {
                String d = Phones.forWhatsApp(num.getText().toString());
                if (d == null) { Ui.toast(this, "اكتب رقمًا صحيحًا أولًا."); return; }
                try {
                    if (cp.isClone()) {
                        Ui.copy(this, "رقم", "+" + d);
                        WhatsAppFinder.openClone(this, cp);
                        Ui.toast(this, "الرقم منسوخ. في النسخة المزدوجة اضغط «دردشة جديدة» والصقه في البحث.");
                    } else {
                        startActivity(WhatsAppFinder.chatIntent(d).setPackage(cp.packageName));
                    }
                } catch (RuntimeException e) {
                    Ui.toast(this, "تعذّر فتح " + label);
                }
            });
            btns.addView(b, Ui.margins(this, -1, -2, 0, 10, 0, 0));
        }
        l.addView(btns);
        return sc;
    }

    void pasteInto(EditText num) {
        if (num.getText().length() > 0) return;
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) return;
        CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (t == null) return;
        for (Extract.Hit h : Extract.find(t)) {
            if (h.isPhone()) { num.setText(h.value); num.setSelection(num.length()); return; }
        }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        bg.shutdownNow();
    }

    // ———————————————— السحب بين التبويبات ————————————————

    /** الخط الذهبي على مكان عشري بين التبويبات (0..3)، ولون الأسماء يتدرج معاه. */
    void placeIndicator(float pos) {
        int n = nav.getChildCount();
        int inner = nav.getWidth() - nav.getPaddingLeft() - nav.getPaddingRight();
        if (inner > 0) {
            float cw = inner / (float) n, lw = cw * .5f;
            boolean rtl = nav.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            ViewGroup.LayoutParams lp = line.getLayoutParams();
            if (lp.width != Math.round(lw)) { lp.width = Math.round(lw); line.setLayoutParams(lp); }
            float cellLeft = rtl ? inner - (pos + 1) * cw : pos * cw;
            line.setTranslationX(nav.getPaddingLeft() + cellLeft + (cw - lw) / 2f);
        }
        for (int i = 0; i < n; i++) {
            float w = Math.max(0f, 1f - Math.abs(pos - i));
            TextView t = (TextView) nav.getChildAt(i);
            t.setTextColor(blend(Ui.MUTED, Ui.GOLD, w));
            t.setSelected(w > .5f);
        }
    }

    static int blend(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) + ((((b >> 16) & 255) - ((a >> 16) & 255)) * t));
        int g = (int) (((a >> 8) & 255) + ((((b >> 8) & 255) - ((a >> 8) & 255)) * t));
        int bl = (int) ((a & 255) + (((b & 255) - (a & 255)) * t));
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** يمنع السحب بين التبويبات لو الصبع نزل على صف يتحرك بالعرض أو على صف الفلاتر. */
    static boolean grabsHorizontal(View v, int rx, int ry) {
        if (v.getVisibility() != View.VISIBLE) return false;
        int[] o = new int[2];
        v.getLocationOnScreen(o);
        if (rx < o[0] || ry < o[1] || rx >= o[0] + v.getWidth() || ry >= o[1] + v.getHeight()) return false;
        if (NO_SWIPE.equals(v.getTag()) || v instanceof HorizontalScrollView || v instanceof android.widget.SeekBar
                || (!(v instanceof ScrollView) && !(v instanceof TextView) && (v.canScrollHorizontally(1) || v.canScrollHorizontally(-1)))) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (grabsHorizontal(g.getChildAt(i), rx, ry)) return true;
        }
        return false;
    }

    void hideKeyboard() {
        View f = getCurrentFocus();
        android.view.inputmethod.InputMethodManager im = getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (im != null) im.hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
        if (f != null) f.clearFocus();
    }

    /**
     * حاوية الصفحات: الصفحة الحالية تمشي مع الصبع والتبويب الجاي يدخل من الجنب.
     * في العربي: السحب لليمين يجيب التبويب اللي بعده. عند الطرفين تتهز شوية وترجع.
     */
    final class Pager extends FrameLayout {
        private float sx, sy;
        float dx, pos;
        private boolean dragging, blocked;
        private int peekTab = -1;
        private android.view.VelocityTracker vt;
        private android.animation.ValueAnimator anim;
        private final int slop;

        Pager(Context c) {
            super(c);
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        }

        boolean busy() { return dragging || anim != null; }
        boolean peekShown() { return peek.getVisibility() == View.VISIBLE; }
        float pageX() { return page.getTranslationX(); }
        int last() { return nav.getChildCount() - 1; }

        void reset() {
            if (anim != null) { android.animation.ValueAnimator a = anim; anim = null; a.cancel(); }
            dragging = false;
            dx = 0;
            page.setTranslationX(0);
            peek.setVisibility(View.INVISIBLE);
            peek.setTranslationX(0);
            peek.removeAllViews();
            peekTab = -1;
        }

        private int dirNext() { return getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? 1 : -1; }
        private int targetFor(float d) { return tab + (Math.signum(d) == dirNext() ? 1 : -1); }

        private void setDx(float d) {
            dx = d;
            page.setTranslationX(d);
            int t = d == 0 ? tab : targetFor(d);
            boolean edge = t < 0 || t > last();
            if (d != 0 && !edge) {
                if (peekTab != t) { peek.removeAllViews(); peek.addView(build(t)); peekTab = t; }
                peek.setTranslationX(d - Math.signum(d) * getWidth());
                peek.setVisibility(View.VISIBLE);
            } else peek.setVisibility(View.INVISIBLE);
            float frac = getWidth() == 0 ? 0 : Math.min(1f, Math.abs(d) / getWidth());
            pos = edge || d == 0 ? tab : tab + (t - tab) * frac;
            placeIndicator(pos);
        }

        private boolean startIfHorizontal(android.view.MotionEvent e) {
            if (blocked) return false;
            float ddx = e.getX() - sx, ddy = e.getY() - sy;
            if (Math.abs(ddx) > slop * 2 && Math.abs(ddx) > Math.abs(ddy) * 1.7f) {
                dragging = true;
                sx = e.getX() - Math.signum(ddx) * slop;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                hideKeyboard();
                return true;
            }
            return false;
        }

        private void down(android.view.MotionEvent e) {
            sx = e.getX(); sy = e.getY(); dragging = false;
            if (anim != null) anim.end();
            blocked = grabsHorizontal(page, (int) e.getRawX(), (int) e.getRawY());
            if (vt != null) vt.recycle();
            vt = android.view.VelocityTracker.obtain();
            vt.addMovement(e);
        }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN: down(e); return false;
                case android.view.MotionEvent.ACTION_MOVE: if (vt != null) vt.addMovement(e); return startIfHorizontal(e);
                default: return false;
            }
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN: down(e); return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (vt != null) vt.addMovement(e);
                    if (!dragging && !startIfHorizontal(e)) return true;
                    float d = e.getX() - sx;
                    int t = targetFor(d);
                    setDx(t < 0 || t > last() ? d * 0.25f : d);
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    float vx = 0;
                    if (vt != null) { vt.addMovement(e); vt.computeCurrentVelocity(1000); vx = vt.getXVelocity(); vt.recycle(); vt = null; }
                    if (!dragging) return true;
                    dragging = false;
                    settle(e.getX() - sx, vx);
                    return true;
            }
            return true;
        }

        private void settle(float d, float vx) {
            int w = getWidth();
            int t = targetFor(d);
            boolean edge = t < 0 || t > last();
            boolean far = Math.abs(d) > w * 0.33f || (Math.abs(vx) > Ui.dp(getContext(), 400) && Math.signum(vx) == Math.signum(d));
            if (edge) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            if (!edge && far) animateTo(Math.signum(d) * w, () -> { tab = t; show(); });
            else animateTo(0, () -> { reset(); placeIndicator(tab); if (pendingShow) show(); });
        }

        private void animateTo(float to, Runnable end) {
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(dx, to);
            a.setDuration(Math.max(120, (long) (260 * Math.abs(to - dx) / Math.max(1, getWidth()))));
            a.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
            a.addUpdateListener(x -> { if (anim == x) setDx((float) x.getAnimatedValue()); });
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator x) {
                    if (anim != x) return; // انلغت (ضغطة على تبويب)
                    anim = null;
                    end.run();
                }
            });
            anim = a;
            a.start();
        }
    }
}
