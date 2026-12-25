package ly.emad.madd;

import android.accessibilityservice.AccessibilityService;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.ActivityOptions;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** الستارة: المعلومات فوق، ثم الموسيقى، ثم السطوع والصوت، والأزرار والتطبيقات في الأسفل عند الإبهام. */
final class Shade implements Ctl.Watcher {
    static final Locale AR = Locale.forLanguageTag("ar-LY-u-nu-latn");
    private final Dock dock;
    private final Context c;
    final Ctl ctl;
    private Root root;
    private WindowManager.LayoutParams p;
    private boolean attached, stale = true, wide;
    private float pos, pendingUp = -1, pendingX;
    private ValueAnimator anim;
    boolean open;
    /** قياس السرعة: من أول لمسة إلى أول رسمة، بالميلي ثانية. */
    long downAt, firstFrame;

    // القطع
    private View dim;
    private LinearLayout panel;
    private Crest crest;
    private FrameLayout pager, lower;
    private View pageA, grid, mixer;
    private LinearLayout pageB, noteBox;
    private Txt clock, date, battery, alarm, noteCount, brightPct, volPct;
    private ImageView batteryIcon, sun, speaker, art, playIcon;
    private Txt song, singer;
    private View media, alarmRow, dotA, dotB, clearAll;
    private Line bright, volume;
    private final List<Tile> tiles = new ArrayList<>();
    private final List<Ctl.Item> items = new ArrayList<>();
    private final List<Object[]> mixLines = new ArrayList<>();
    int page;
    private boolean finger, fresh;      // إشعار جديد والإصبع على القائمة: لا نبدلها تحته حتى لا تضيع لمسته
    String touched = "";      // للتجارب: كيف انتهت آخر لمسة
    private float pageShift;
    private boolean mixing;
    private float k = 1;       // معامل التصغير حتى تبقى كلها على الشاشة
    private float unit;
    private int tall;          // ارتفاعها كما قيس عند البناء، نعتمده قبل أن ترسمها الشاشة
    /** آخر قرار عند رفع الإصبع، للتجارب فقط. */
    String why = "";

    Shade(Dock d) { dock = d; c = d.c; ctl = new Ctl(c); }

    /** تغير شيء فيها: نبنيها من جديد بعد قليل، قبل أن تُطلب. */
    void stale() { stale = true; dock.soon(); }
    boolean ready() { return !stale || attached; }
    boolean shown() { return attached && (open || pos > 0); }
    float pos() { return pos; }
    View view() { return root; }
    Tile tile(String id) { for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(id)) return tiles.get(i); return null; }
    int panelHeight() { return panel == null ? 0 : panel.getHeight(); }

    // ---------------------------------------------------------------- البناء

    private int d(float v) { return Math.round(v * unit * k); }
    private float sp(float v) { return v * unit * k * Math.min(1.18f, Math.max(.9f, c.getResources().getConfiguration().fontScale)); }
    private Txt t(CharSequence s, float size, android.graphics.Typeface f, int color) { Txt x = Ui.text(c, s, size, f, color); x.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(size)); return x; }

    void build() {
        if (!stale && root != null) return;
        if (attached) drop();
        Ui.init(c);
        unit = c.getResources().getDisplayMetrics().density;
        Point s = screen();
        wide = s.x > s.y * 1.1f;
        k = 1;
        for (int i = 0; i < 6; i++) {
            make(s);
            // حتى مع بطاقة الموسيقى والمنبه يجب أن تكفي الشاشة
            media.setVisibility(View.VISIBLE); alarmRow.setVisibility(View.VISIBLE);
            root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            panel.measure(View.MeasureSpec.makeMeasureSpec(panel.getLayoutParams().width > 0 ? panel.getLayoutParams().width : s.x, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            float room = s.y - statusBar() - 6 * unit, need = panel.getMeasuredHeight();
            tall = panel.getMeasuredHeight();
            if (need <= room || k < .55f) break;
            k = Math.max(.5f, k * Math.min(.94f, room / need));
        }
        media.setVisibility(View.GONE); alarmRow.setVisibility(View.GONE);
        stale = false;
    }

    /** الارتفاع الحقيقي، أو المقيس ما دامت الشاشة لم ترسمها بعد. */
    private int high() { return Math.max(1, panel.getHeight() > 0 ? panel.getHeight() : tall); }

    private Point screen() { Point s = new Point(); dock.wm.getDefaultDisplay().getRealSize(s); return s; }
    private int statusBar() { int id = android.content.res.Resources.getSystem().getIdentifier("status_bar_height", "dimen", "android"); return wide || id == 0 ? 0 : android.content.res.Resources.getSystem().getDimensionPixelSize(id); }

    /** فراغ أسفل الستارة: شريط النظام يبقى فوقها في الوضع الخفيف. */
    private int bottomPad(Point s) {
        boolean g = Dock.gestures(c);
        if (dock.isFull) return Math.round((g ? 20 : 12) * unit);
        if (g) return Math.round(26 * unit);
        int id = android.content.res.Resources.getSystem().getIdentifier("navigation_bar_height", "dimen", "android");
        return (wide ? 0 : id == 0 ? Math.round(48 * unit) : android.content.res.Resources.getSystem().getDimensionPixelSize(id)) + Math.round(10 * unit);
    }

    private void make(Point s) {
        tiles.clear(); items.clear(); mixLines.clear(); mixing = false; page = 0;
        root = new Root(c);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        dim = new View(c); dim.setBackgroundColor(0xA0020D10); dim.setAlpha(0);
        root.addView(dim, Ui.MATCH, Ui.MATCH);
        panel = Ui.col(c);
        panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        panel.setClickable(true);
        crest = new Crest(c);
        panel.addView(crest, Ui.lp(Ui.MATCH, d(34)));
        LinearLayout body = Ui.col(c);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Crest.TOP, 0xFC0A272D, 0xFC071B20});
        body.setBackground(bg);
        body.setPadding(d(18), d(4), d(18), bottomPad(s));
        pager = new FrameLayout(c);
        pageA = wide ? controlsWide() : controls();
        pager.addView(pageA, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        pageB = notesPage();
        pager.addView(pageB, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        pageB.setVisibility(View.INVISIBLE);
        body.addView(pager, Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout dots = Ui.row(c); dots.setGravity(Gravity.CENTER);
        dotA = new View(c); dotB = new View(c);
        dots.addView(dotA); dots.addView(dotB);
        body.addView(dots, Ui.top(Ui.lp(Ui.MATCH, d(8)), d(8)));
        dots();
        panel.addView(body, Ui.lp(Ui.MATCH, Ui.WRAP));
        int w = Math.min(s.x, Math.round((wide ? 840 : 500) * unit));
        root.addView(panel, new FrameLayout.LayoutParams(w >= s.x ? Ui.MATCH : w, Ui.WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        panel.addOnLayoutChangeListener((v, l, tt, r, b, a1, a2, a3, a4) -> { if (b - tt != a4 - a2) put(pos); });
    }

    private LinearLayout controls() {
        LinearLayout l = Ui.col(c);
        l.addView(info());
        l.addView(media(), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), d(10)));
        l.addView(lines(), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), d(6)));
        l.addView(lower(), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), d(8)));
        return l;
    }

    /** بالعرض: المعلومات والأشرطة في عمود، والأزرار في عمود. */
    private LinearLayout controlsWide() {
        LinearLayout l = Ui.row(c); l.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout a = Ui.col(c);
        a.addView(info());
        a.addView(media(), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), d(8)));
        a.addView(lines(), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), d(4)));
        l.addView(a, Ui.lp(0, Ui.WRAP, 1));
        LinearLayout.LayoutParams q = Ui.lp(0, Ui.WRAP, 1.05f); q.setMarginStart(d(22));
        l.addView(lower(), q);
        return l;
    }

    private View info() {
        LinearLayout r = Ui.row(c); r.setGravity(Gravity.BOTTOM);
        LinearLayout a = Ui.col(c);
        clock = t("", 45, Ui.bold, Ui.PEARL).one();
        clock.setFontFeatureSettings("tnum");
        date = t("", 14.5f, Ui.reg, Ui.MUTED).one();
        a.addView(clock); a.addView(date);
        r.addView(a, Ui.lp(0, Ui.WRAP, 1));
        LinearLayout b = Ui.col(c); b.setGravity(Gravity.END);
        LinearLayout x = Ui.row(c);
        batteryIcon = pic(R.drawable.i_bat, Ui.PEARL, 21);
        battery = t("", 15, Ui.med, Ui.PEARL).one();
        x.addView(batteryIcon); x.addView(gapW(5)); x.addView(battery);
        LinearLayout y = Ui.row(c);
        y.addView(pic(R.drawable.i_alarm, Ui.MUTED, 19)); y.addView(gapW(5));
        alarm = t("", 14, Ui.reg, Ui.MUTED).one();
        y.addView(alarm);
        alarmRow = y;
        b.addView(x, Ui.lp(Ui.WRAP, Ui.WRAP)); b.addView(y, Ui.top(Ui.lp(Ui.WRAP, Ui.WRAP), d(4)));
        r.addView(b, Ui.lp(Ui.WRAP, Ui.WRAP));
        return r;
    }

    private View gapW(float w) { View v = new View(c); v.setLayoutParams(Ui.lp(d(w), 1)); return v; }
    private ImageView pic(int res, int color, float size) {
        ImageView v = Ui.icon(c, res, color);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(Ui.lp(d(size), d(size)));
        return v;
    }
    /** أيقونة تضغط، ومساحتها أكبر من رسمها. */
    private ImageView tap(int res, float icon, float w, float h, String name, Runnable r) {
        ImageView v = Ui.icon(c, res, Ui.PEARL);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int a = Math.max(0, (d(w) - d(icon)) / 2), b = Math.max(0, (d(h) - d(icon)) / 2);
        v.setPadding(a, b, a, b);
        v.setLayoutParams(Ui.lp(d(w), d(h)));
        v.setContentDescription(name);
        v.setOnClickListener(q -> r.run());
        return v;
    }

    private View media() {
        LinearLayout r = Ui.row(c);
        r.setBackground(Ui.round(c, Ui.FAINT, 20 * k));
        r.setPaddingRelative(d(9), d(8), d(4), d(8));
        art = new ImageView(c); art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        art.setBackground(Ui.round(c, Ui.TEAL, 13 * k));
        r.addView(art, Ui.lp(d(46), d(46)));
        LinearLayout n = Ui.col(c);
        song = t("", 15, Ui.bold, Ui.PEARL).one();
        singer = t("", 13.5f, Ui.reg, Ui.MUTED).one();
        n.addView(song, Ui.lp(Ui.MATCH, Ui.WRAP)); n.addView(singer, Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout.LayoutParams q = Ui.lp(0, Ui.WRAP, 1); q.setMarginStart(d(11));
        r.addView(n, q);
        // أزرار التشغيل باتجاهها المعروف عالميًا: السابق يسار والتالي يمين
        LinearLayout b = Ui.row(c); b.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        b.addView(tap(R.drawable.i_prev, 21, 42, 46, "المقطع السابق", () -> play(-1)));
        playIcon = tap(R.drawable.i_play, 25, 44, 46, "تشغيل وإيقاف", () -> play(0));
        b.addView(playIcon);
        b.addView(tap(R.drawable.i_next, 21, 42, 46, "المقطع التالي", () -> play(1)));
        r.addView(b);
        media = r;
        return r;
    }

    private View lines() {
        LinearLayout l = Ui.col(c);
        bright = new Line(c, "السطوع", (v, end) -> { brightPct.setText(pct(v)); bright(v, end); });
        brightPct = t("", 13.5f, Ui.reg, Ui.MUTED).one().center();
        sun = tap(R.drawable.i_sun, 23, 44, 46, "السطوع التلقائي", () -> {
            if (!ctl.auto(!ctl.auto())) need(Ctl.Do.NEED_WRITE); else { Ui.buzz(c, false); Ui.toast(c, ctl.auto() ? "السطوع التلقائي مشغّل" : "السطوع التلقائي متوقف"); changed(); } });
        l.addView(lineRow(sun, bright, brightPct));
        volume = new Line(c, "الصوت", (v, end) -> { volPct.setText(pct(v)); vol(mainStream(), v, end); });
        volPct = t("", 13.5f, Ui.reg, Ui.MUTED).one().center();
        speaker = tap(R.drawable.i_vol, 23, 44, 46, "كل الأصوات", this::mix);
        l.addView(lineRow(speaker, volume, volPct));
        return l;
    }

    private LinearLayout lineRow(View icon, Line line, Txt pct) {
        LinearLayout r = Ui.row(c);
        r.addView(icon);
        r.addView(line, Ui.lp(0, d(46), 1));
        r.addView(pct, Ui.lp(d(44), Ui.WRAP));
        return r;
    }

    private View lower() {
        lower = new FrameLayout(c);
        LinearLayout g = Ui.col(c);
        float size = 53 * unit * k;
        LinearLayout row = null;
        List<String> ids = P.tiles(c);
        for (int i = 0; i < ids.size(); i++) {
            Ctl.Item it = Ctl.of(ids.get(i));
            if (row == null || row.getChildCount() == 5) { row = Ui.row(c); row.setGravity(Gravity.TOP); g.addView(row, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), g.getChildCount() == 0 ? 0 : d(9))); }
            Tile t = new Tile(c, size, sp(12.5f), Ctl.arrow(it));
            t.setOnClickListener(v -> press(it));
            t.setOnLongClickListener(v -> { if (it.action == null) return false; openPage(it); return true; });
            tiles.add(t); items.add(it);
            row.addView(t, Ui.lp(0, Ui.WRAP, 1));
        }
        pad(row);
        View hair = new View(c); hair.setBackgroundColor(0x18FFFFFF);
        g.addView(hair, Ui.top(Ui.lp(Ui.MATCH, Math.max(1, Math.round(unit))), d(10)));
        LinearLayout ap = Ui.row(c); ap.setGravity(Gravity.TOP);
        for (String pkg : Apps.picked(c)) {
            Tile t = new Tile(c, 50 * unit * k, sp(12), false);
            t.app(Apps.name(c, pkg), Apps.icon(c, pkg));
            t.setOnClickListener(v -> openApp(pkg));
            ap.addView(t, Ui.lp(0, Ui.WRAP, 1));
        }
        if (ap.getChildCount() < P.MAX_APPS) {
            Tile t = new Tile(c, 50 * unit * k, sp(12), false);
            t.set("إضافة", R.drawable.i_plus, false);
            t.setContentDescription("إضافة تطبيق");
            t.setOnClickListener(v -> { if (free()) { close(); Ctl.go(c, new Intent(c, MainActivity.class).putExtra("page", "apps")); } });
            ap.addView(t, Ui.lp(0, Ui.WRAP, 1));
        }
        pad(ap);
        g.addView(ap, Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), d(10)));
        grid = g;
        lower.addView(g, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        LinearLayout m = Ui.col(c); m.setGravity(Gravity.BOTTOM);
        Object[][] st = {{AudioManager.STREAM_RING, "الرنين", R.drawable.i_ring}, {AudioManager.STREAM_NOTIFICATION, "الإشعارات", R.drawable.i_note}, {AudioManager.STREAM_ALARM, "المنبه", R.drawable.i_alarm}, {AudioManager.STREAM_VOICE_CALL, "المكالمة", R.drawable.i_call}};
        for (Object[] s : st) {
            int stream = (Integer) s[0];
            Txt pc = t("", 13.5f, Ui.reg, Ui.MUTED).one().center();
            Line ln = new Line(c, "صوت " + s[1], (v, end) -> { pc.setText(pct(v)); vol(stream, v, end); });
            LinearLayout r = lineRow(tap((Integer) s[2], 22, 40, 46, (String) s[1], () -> { }), ln, pc);
            Txt nm = t((String) s[1], 14, Ui.med, Ui.PEARL).one();
            r.addView(nm, 1, Ui.lp(d(66), Ui.WRAP));
            m.addView(r);
            mixLines.add(new Object[]{stream, ln, pc});
        }
        mixer = m;
        m.setVisibility(View.INVISIBLE);
        lower.addView(m, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        return lower;
    }

    private void pad(LinearLayout row) { if (row != null) while (row.getChildCount() < 5) row.addView(new View(c), Ui.lp(0, 1, 1)); }

    private LinearLayout notesPage() {
        LinearLayout l = Ui.col(c);
        LinearLayout h = Ui.row(c);
        h.addView(t("الإشعارات", 21, Ui.bold, Ui.PEARL), Ui.lp(0, Ui.WRAP, 1));
        noteCount = t("", 14, Ui.reg, Ui.MUTED); h.addView(noteCount);
        l.addView(h);
        noteBox = Ui.col(c);
        l.addView(noteBox, Ui.top(Ui.lp(Ui.MATCH, 0, 1), d(10)));
        Txt b = t("مسح الكل", 16, Ui.bold, Ui.INK).center();
        b.setBackground(Ui.press(c, Ui.PEARL, 24));
        b.setOnClickListener(v -> { Notes.clearAll(c); Ui.buzz(c, false); });
        clearAll = b;
        l.addView(b, Ui.top(Ui.lp(Ui.MATCH, d(48)), d(8)));
        return l;
    }

    private void dots() {
        if (dotA == null) return;
        int s = d(6);
        LinearLayout.LayoutParams a = Ui.lp(page == 0 ? s * 3 : s, s), b = Ui.lp(page == 1 ? s * 3 : s, s);
        a.setMarginEnd(s);
        dotA.setLayoutParams(a); dotB.setLayoutParams(b);
        dotA.setBackground(Ui.round(c, page == 0 ? Ui.PEARL : 0x40FFFFFF, 3)); dotB.setBackground(Ui.round(c, page == 1 ? Ui.PEARL : 0x40FFFFFF, 3));
    }

    // ---------------------------------------------------------------- الفتح والإغلاق

    /** أول لمسة: نضع النافذة خارج الشاشة حتى تكون جاهزة عند أول حركة. */
    void prepare() {
        if (attached) return;
        downAt = SystemClock.uptimeMillis(); firstFrame = 0;
        build();
        p = new WindowManager.LayoutParams(Ui.MATCH, Ui.MATCH, dock.type(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE     // لا نجعلها «لا تُلمس»: أندرويد يبهت نوافذ التطبيقات التي لا تُلمس
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
        p.setTitle("madd-shade");
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        p.setFitInsetsTypes(0);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        page = 0; pageShift = 0; mixing = false; finger = fresh = false; show(pageA, true); show(pageB, false); show(grid, true); show(mixer, false); dots();
        pageA.setTranslationX(0);
        pos = 0; pendingUp = -1;
        panel.setTranslationY(9999);
        try { dock.wm.addView(root, p); attached = true; } catch (RuntimeException e) { attached = false; }
    }

    private void show(View v, boolean s) { if (v == null) return; v.animate().cancel(); v.setAlpha(1); v.setVisibility(s ? View.VISIBLE : View.INVISIBLE); }

    /** تحولت اللمسة إلى سحبة. */
    void grab() {
        if (!attached) return;
        if (dock.immersive) { WindowInsetsController w = root.getWindowInsetsController(); if (w != null) { w.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); w.hide(WindowInsets.Type.systemBars()); } }
        fillInfo(); fillTiles(); fillLines(); sessions(true);
        dock.h.postDelayed(late, 240);
    }

    /** متابعة التغييرات تبدأ بعد أن تظهر، حتى لا تؤخر أول رسمة. */
    private final Runnable late = this::follow;
    private void follow() {
        if (!attached) return;
        ctl.watch(this);
        Notes.watcher = () -> dock.h.post(this::news);
        if (page == 1) news();
        changed();
    }

    /** تُبنى وتُملأ وهي بعيدة عن الشاشة، حتى تخرج أول سحبة سريعة مثل غيرها. */
    void warm() { if (attached) return; build(); fillInfo(); fillTiles(); fillLines(); }

    void pull(float up, float rawX) {
        if (!attached) return;
        stopAnim();
        pendingX = rawX;
        if (panel.getHeight() == 0) pendingUp = up;        // نعيد حسابها حين تُرسم
        float q = up / high();
        if (q > 1) q = 1 + Math.min(.03f, (q - 1) * .12f);
        bend(rawX, .45f + Math.min(.55f, q));
        put(Math.max(0, q));
    }

    private void bend(float rawX, float lift) { int[] a = new int[2]; panel.getLocationOnScreen(a); crest.at(rawX - a[0], lift); }

    private void put(float q) {
        if (panel == null) return;
        if (panel.getHeight() > 0 && pendingUp >= 0) { q = Math.max(0, Math.min(1, pendingUp / panel.getHeight())); pendingUp = -1; bend(pendingX, .6f); }
        pos = q;
        panel.setTranslationY(q <= 0 ? high() + 50 : Math.max(0, (1 - q) * high()));
        dim.setAlpha(Math.max(0, Math.min(1, q)));
    }

    /** @param speed سرعة الإصبع عند الرفع إلى أعلى، @param mean سرعة السحبة كلها. تُفتح ما لم يرجع الإصبع إلى أسفل. */
    void release(float speed, float mean) {
        float fast = 420 * unit;
        boolean to = speed > fast || speed > -fast && (pos > .3f || mean > 200 * unit);
        why = "v=" + Math.round(speed / unit) + " mean=" + Math.round(mean / unit) + " pos=" + pos + " h=" + panel.getHeight() + "/" + tall + " open=" + to;
        settle(to, Math.max(speed, to ? mean : speed));
    }

    void settle(boolean to, float speed) {
        if (!attached) return;
        stopAnim();
        if (!to && pos <= 0 && !open) { drop(); return; }
        open = to;
        if (to) { flags(true); Ui.buzz(c, false); }
        float from = pos, end = to ? 1 : 0;
        int hh = high();
        long ms = (long) Math.max(110, Math.min(330, Math.abs(end - from) * 380));
        if (Math.abs(speed) > 100) ms = Math.max(90, Math.min(ms, (long) (Math.abs(end - from) * hh / Math.abs(speed) * 2600)));
        anim = ValueAnimator.ofFloat(from, end);
        anim.setDuration(ms);
        anim.setInterpolator(new DecelerateInterpolator(1.7f));
        anim.addUpdateListener(a -> { put((Float) a.getAnimatedValue()); if (crest != null) crest.at(-1, .45f + (1 - a.getAnimatedFraction()) * .3f); });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean off;
            @Override public void onAnimationCancel(Animator a) { off = true; }
            @Override public void onAnimationEnd(Animator a) { if (off) return; anim = null; if (open) put(1); else drop(); }
        });
        anim.start();
    }

    private void stopAnim() { if (anim != null) { ValueAnimator a = anim; anim = null; a.cancel(); } }

    /** عند الفتح تستقبل اللمس وزر الرجوع. */
    private void flags(boolean on) {
        int f = p.flags;
        if (on) f &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE; else f |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        if (on) f |= WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
        if (f == p.flags) return;
        p.flags = f;
        try { dock.wm.updateViewLayout(root, p); } catch (RuntimeException ignored) { }
    }

    /** يفتحها من غير سحب (زر «تجربة» في التطبيق). */
    void openNow() { if (attached && open) return; prepare(); if (!attached) return; grab(); root.post(() -> { if (attached) settle(true, 0); }); }

    void close() { settle(false, 0); }

    /** يزيلها فورًا. */
    void drop() {
        stopAnim();
        open = false; pos = 0; pendingUp = -1;
        dock.h.removeCallbacks(late);
        ctl.unwatch();
        Notes.watcher = null;
        sessions(false);
        if (!attached) return;
        attached = false;
        try { dock.wm.removeViewImmediate(root); } catch (RuntimeException ignored) { }
    }

    // ---------------------------------------------------------------- تعبئة المعلومات

    @Override public void changed() { if (attached) { if (dock.strip != null && root != null) fillInfo(); fillTiles(); fillLines(); } }

    private void fillInfo() {
        Date now = new Date();
        clock.setText(new SimpleDateFormat(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm", AR).format(now));
        date.setText(new SimpleDateFormat("EEEE d MMMM", AR).format(now));
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int v = Math.round(100f * b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)));
            boolean ch = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            battery.setText(Ui.num(v) + "%" + (ch ? "، يشحن" : ""));
            batteryIcon.setImageResource(ch ? R.drawable.i_saver : R.drawable.i_bat);
            int col = v <= 15 && !ch ? Ui.CORAL : Ui.PEARL;
            battery.setTextColor(col); batteryIcon.setImageTintList(android.content.res.ColorStateList.valueOf(col));
        }
        AlarmManager.AlarmClockInfo a = null;
        try { a = c.getSystemService(AlarmManager.class).getNextAlarmClock(); } catch (RuntimeException ignored) { }
        boolean soon = a != null && a.getTriggerTime() - now.getTime() < 24 * 3600_000L && a.getTriggerTime() > now.getTime();
        alarmRow.setVisibility(soon ? View.VISIBLE : View.GONE);
        if (soon) alarm.setText(DateFormat.is24HourFormat(c) ? new SimpleDateFormat("HH:mm", AR).format(new Date(a.getTriggerTime())) : new SimpleDateFormat("h:mm", AR).format(new Date(a.getTriggerTime())) + half(a.getTriggerTime()));
    }

    private static String half(long at) { java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(at); return k.get(java.util.Calendar.AM_PM) == java.util.Calendar.AM ? " صباحًا" : " مساءً"; }

    private void fillTiles() { for (int i = 0; i < tiles.size(); i++) { Ctl.Item it = items.get(i); tiles.get(i).set(ctl.name(it), ctl.icon(it), ctl.on(it)); tiles.get(i).setAlpha(ctl.has(it) && (!it.full || dock.isFull) ? 1 : .4f); } }

    private static String pct(float v) { return Ui.num(Math.round(v * 100)) + "%"; }

    private void fillLines() {
        if (!bright.busy()) { bright.set(ctl.bright()); brightPct.setText(ctl.auto() ? "تلقائي" : pct(bright.part())); }
        sun.setImageTintList(android.content.res.ColorStateList.valueOf(ctl.auto() ? Ui.AQUA : Ui.PEARL));
        int s = mainStream();
        if (!volume.busy()) { volume.set((float) ctl.vol(s) / ctl.max(s)); volPct.setText(pct(volume.part())); }
        speaker.setImageResource(s == AudioManager.STREAM_VOICE_CALL ? R.drawable.i_call : ctl.vol(s) == 0 ? R.drawable.i_volx : R.drawable.i_vol);
        speaker.setImageTintList(android.content.res.ColorStateList.valueOf(mixing ? Ui.AQUA : Ui.PEARL));
        for (Object[] m : mixLines) { Line l = (Line) m[1]; int st = (Integer) m[0]; if (!l.busy()) { l.set((float) ctl.vol(st) / ctl.max(st)); ((Txt) m[2]).setText(pct(l.part())); } }
    }

    private int mainStream() { int m = c.getSystemService(AudioManager.class).getMode(); return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC; }

    private long lastBright;
    private void bright(float v, boolean end) {
        long n = SystemClock.uptimeMillis();
        if (!end && n - lastBright < 24) return;
        lastBright = n;
        if (!ctl.bright(v) && end) need(Ctl.Do.NEED_WRITE);
    }

    private void vol(int stream, float v, boolean end) {
        int to = Math.round(v * ctl.max(stream));
        if (to != ctl.vol(stream)) { if (!ctl.vol(stream, to)) { if (end) need(Ctl.Do.NEED_DND); return; } }
        if (end) dock.h.postDelayed(() -> { if (attached) fillLines(); }, 120);
    }

    void mix() {
        mixing = !mixing;
        Ui.buzz(c, false);
        View in = mixing ? mixer : grid, out = mixing ? grid : mixer;
        in.setVisibility(View.VISIBLE); in.setAlpha(0); in.animate().alpha(1).setDuration(150).start();
        out.animate().alpha(0).setDuration(110).withEndAction(() -> { if (out == (mixing ? grid : mixer)) out.setVisibility(View.INVISIBLE); }).start();
        fillLines();
    }
    boolean mixing() { return mixing; }

    // ---------------------------------------------------------------- الموسيقى

    private MediaController player;
    private final MediaController.Callback onPlayer = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { fillMedia(); }
        @Override public void onMetadataChanged(MediaMetadata m) { fillMedia(); }
        @Override public void onSessionDestroyed() { sessions(attached); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener onSessions = l -> { if (attached) pick(l); };
    private boolean listening;

    private void sessions(boolean on) {
        MediaSessionManager m = c.getSystemService(MediaSessionManager.class);
        if (listening) { try { m.removeOnActiveSessionsChangedListener(onSessions); } catch (RuntimeException ignored) { } listening = false; }
        if (player != null) { try { player.unregisterCallback(onPlayer); } catch (RuntimeException ignored) { } player = null; }
        if (!on) return;
        if (Notes.allowed(c)) try {
            m.addOnActiveSessionsChangedListener(onSessions, Notes.id(c), dock.h);
            listening = true;
            pick(m.getActiveSessions(Notes.id(c)));
            return;
        } catch (RuntimeException ignored) { }
        fillMedia();
    }

    private void pick(List<MediaController> l) {
        MediaController best = null;
        int rank = 0;
        if (l != null) for (MediaController k : l) {
            PlaybackState s = k.getPlaybackState();
            int r = s == null || k.getMetadata() == null ? 0 : s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING ? 3 : s.getState() == PlaybackState.STATE_PAUSED ? 2 : 0;
            if (r > rank) { rank = r; best = k; }
        }
        if (player != null) try { player.unregisterCallback(onPlayer); } catch (RuntimeException ignored) { }
        player = best;
        if (player != null) player.registerCallback(onPlayer, dock.h);
        fillMedia();
    }

    private void fillMedia() {
        if (media == null) return;
        MediaMetadata m = player == null ? null : player.getMetadata();
        boolean on;
        if (m != null) {
            CharSequence a = m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE), b = m.getText(MediaMetadata.METADATA_KEY_ARTIST);
            if (empty(a)) a = m.getText(MediaMetadata.METADATA_KEY_TITLE);
            if (empty(b)) b = m.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
            song.setText(empty(a) ? Apps.name(c, player.getPackageName()) : a);
            singer.setText(empty(b) ? Apps.name(c, player.getPackageName()) : b);
            Bitmap i = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (i == null) i = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (i == null) i = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            if (i != null) { art.setImageTintList(null); art.setPadding(0, 0, 0, 0); art.setImageBitmap(i); } else blank();
            PlaybackState s = player.getPlaybackState();
            on = s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
            media.setVisibility(View.VISIBLE);
        } else {
            on = ctl.music();
            media.setVisibility(on ? View.VISIBLE : View.GONE);
            song.setText("وسائط تعمل الآن"); singer.setText(""); blank();
        }
        singer.setVisibility(empty(singer.getText()) ? View.GONE : View.VISIBLE);
        playIcon.setImageResource(on ? R.drawable.i_pause : R.drawable.i_play);
    }
    private static boolean empty(CharSequence s) { return s == null || s.length() == 0; }
    private void blank() { int q = d(12); art.setPadding(q, q, q, q); art.setImageResource(R.drawable.i_note); art.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.AQUA)); }

    private void play(int way) {
        Ui.buzz(c, false);
        try {
            if (player != null) {
                MediaController.TransportControls t = player.getTransportControls();
                PlaybackState s = player.getPlaybackState();
                if (way > 0) t.skipToNext(); else if (way < 0) t.skipToPrevious(); else if (s != null && s.getState() == PlaybackState.STATE_PLAYING) t.pause(); else t.play();
                return;
            }
        } catch (RuntimeException ignored) { }
        ctl.key(way > 0 ? KeyEvent.KEYCODE_MEDIA_NEXT : way < 0 ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
    }

    // ---------------------------------------------------------------- الإشعارات

    /** تبدلت الإشعارات. */
    void news() { if (finger) fresh = true; else notes(); }

    private void notes() {
        if (!attached || noteBox == null) return;
        noteBox.removeAllViews();
        clearAll.setVisibility(View.GONE);
        noteCount.setText("");
        if (!Notes.allowed(c)) { say("لعرض الإشعارات واسم المقطع الذي تسمعه", "السماح بقراءة الإشعارات", () -> { close(); Ctl.go(c, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }); return; }
        if (dock.locked) { say("الإشعارات مخفية حتى تفتح القفل", null, null); return; }
        List<Notes.Note> l = Notes.list(c);
        if (l.isEmpty()) { say("لا توجد إشعارات", null, null); return; }
        noteCount.setText(Ui.num(l.size()));
        int room = Math.max(1, (pageA.getHeight() - d(48 + 8 + 40)) / d(64));
        int show = l.size() <= room ? l.size() : Math.max(1, room - 1);
        for (int i = 0; i < show; i++) noteBox.addView(note(l.get(i)), Ui.top(Ui.lp(Ui.MATCH, d(57)), i == 0 ? 0 : d(7)));
        if (show < l.size()) noteBox.addView(t("و" + Ui.num(l.size() - show) + " غيرها في ستارة الهاتف", 13.5f, Ui.reg, Ui.MUTED).center(), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), d(10)));
        for (Notes.Note n : l) if (n.n.isClearable()) { clearAll.setVisibility(View.VISIBLE); break; }
    }

    private void say(String s, String button, Runnable r) {
        LinearLayout b = Ui.col(c); b.setGravity(Gravity.CENTER);
        b.addView(t(s, 15.5f, Ui.reg, Ui.MUTED).center(), Ui.lp(Ui.MATCH, Ui.WRAP));
        if (button != null) { Txt x = t(button, 15, Ui.bold, Ui.INK).center(); x.setBackground(Ui.press(c, Ui.PEARL, 22)); x.setPadding(d(20), d(12), d(20), d(12)); x.setOnClickListener(v -> r.run()); b.addView(x, Ui.top(Ui.lp(Ui.WRAP, Ui.WRAP), d(14))); }
        noteBox.addView(b, Ui.lp(Ui.MATCH, Ui.MATCH));
    }

    private View note(Notes.Note n) {
        LinearLayout r = Ui.row(c);
        r.setBackground(Ui.press(c, Ui.FAINT, 18));
        r.setPaddingRelative(d(9), 0, d(2), 0);
        ImageView i = new ImageView(c); i.setImageDrawable(Apps.icon(c, n.n.getPackageName()));
        r.addView(i, Ui.lp(d(36), d(36)));
        LinearLayout x = Ui.col(c);
        String app = Apps.name(c, n.n.getPackageName());
        x.addView(t(n.title.isEmpty() ? app : n.title, 14.5f, Ui.bold, Ui.PEARL).one(), Ui.lp(Ui.MATCH, Ui.WRAP));
        x.addView(t(n.text.isEmpty() ? app : n.text, 13.5f, Ui.reg, Ui.MUTED).one(), Ui.top(Ui.lp(Ui.MATCH, Ui.WRAP), d(1)));
        LinearLayout.LayoutParams q = Ui.lp(0, Ui.WRAP, 1); q.setMarginStart(d(10));
        r.addView(x, q);
        if (n.n.isClearable()) r.addView(tap(R.drawable.i_x, 16, 42, 57, "إزالة الإشعار", () -> Notes.clear(n)));
        r.setContentDescription(app + "، " + n.title + "، " + n.text);
        r.setOnClickListener(v -> {
            PendingIntent k = n.n.getNotification().contentIntent;
            if (k == null) return;
            close();
            try {
                if (android.os.Build.VERSION.SDK_INT >= 34) { ActivityOptions o = ActivityOptions.makeBasic(); o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED); k.send(c, 0, null, null, null, null, o.toBundle()); }
                else k.send();
                if ((n.n.getNotification().flags & android.app.Notification.FLAG_AUTO_CANCEL) != 0) Notes.clear(n);
            } catch (PendingIntent.CanceledException | RuntimeException ignored) { }
        });
        return r;
    }

    // ---------------------------------------------------------------- الضغط على الأزرار

    /** على شاشة القفل لا نفتح صفحات ولا تطبيقات. */
    private boolean free() { if (!dock.locked) return true; Ui.toast(c, "افتح قفل الهاتف أولًا"); return false; }

    private void press(Ctl.Item it) {
        Ui.buzz(c, false);
        if (it.full && dock.isFull) {
            int what = it.id.equals("shot") ? AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT : AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN;
            drop();
            dock.h.postDelayed(() -> ((AccessibilityService) c).performGlobalAction(what), it.id.equals("shot") ? 350 : 30);   // حتى لا تظهر الستارة في اللقطة
            return;
        }
        if (!ctl.has(it)) { Ui.toast(c, "غير متوفر في هذا الهاتف"); return; }
        if (dock.isFull && Hand.IDS.contains(it.id)) { hand(it); return; }
        if (Hand.IDS.contains(it.id) && !dock.locked) Ui.toast(c, "يعمل بضغطة واحدة في الوضع الكامل");
        Ctl.Do r = ctl.press(it);
        if (r == Ctl.Do.DONE) changed();
        else if (r == Ctl.Do.PAGE) openPage(it);
        else if (r == Ctl.Do.REFUSED) { if (it.action != null) openPage(it); else Ui.toast(c, "الكشاف مشغول بتطبيق آخر"); }
        else need(r);
    }

    private long asked;
    /** ما لا يبدله تطبيق: تضغطه خدمة الوضع الكامل في لوحة النظام، والستارة باقية في مكانها. */
    private void hand(Ctl.Item it) {
        if (!free()) return;
        Hand a = ((FullService) c).hand;
        if (a.busy()) return;
        if (!((FullService) c).sees()) { Ui.toast(c, "ليعمل بضغطة بعد التحديث، أعد تشغيل الهاتف مرة واحدة"); openPage(it); return; }
        boolean to = !ctl.real(it.id);
        if (it.id.equals("plane") && to && ctl.calling() && SystemClock.uptimeMillis() - asked > 5000) { asked = SystemClock.uptimeMillis(); Ui.toast(c, "وضع الطيران يقطع المكالمة. اضغط مرة أخرى للتأكيد"); return; }
        asked = 0;
        Tile t = tile(it.id);
        if (t != null) t.waiting(true);
        a.run(it, to, () -> ctl.real(it.id), this::close, (ok, left) -> {
            Tile n = tile(it.id);
            if (n != null) n.waiting(false);
            if (attached) changed();
            if (!ok) Ui.toast(c, left == 2 ? "أكمل من هنا. وليعمل بضغطة، أضف زر «" + it.name + "» إلى لوحة الهاتف السريعة" : left == 1 ? "«" + it.name + "»: أكمل من هنا" : "لم يتبدل «" + it.name + "»");
        });
    }

    private void openPage(Ctl.Item it) { if (!free()) return; close(); Ctl.page(c, it); }
    private void openApp(String pkg) { if (!free()) return; Intent i = Apps.launch(c, pkg); close(); if (i != null) Ctl.go(c, i.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); }

    /** ينقصه إذن: نقول ما هو ونفتح صفحته. */
    private void need(Ctl.Do what) {
        if (!free()) return;
        close();
        if (what == Ctl.Do.NEED_WRITE) { Ui.toast(c, "اسمح لمَدّ بتعديل إعدادات النظام للتحكم في السطوع والدوران"); if (!Ctl.go(c, new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Ctl.me(c)))) Ctl.go(c, new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)); }
        else if (what == Ctl.Do.NEED_DND) { Ui.toast(c, "اسمح لمَدّ بالتحكم في «عدم الإزعاج»"); Ctl.go(c, new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); }
        else if (what == Ctl.Do.NEED_FULL) { Ui.toast(c, "يعمل هذا الزر في الوضع الكامل فقط"); Ctl.go(c, new Intent(c, MainActivity.class)); }
    }

    // ---------------------------------------------------------------- اللمس داخل الستارة

    void turnPage(int to) {
        int was = page; page = to; dots();
        float w = Math.max(1, pager.getWidth());
        View in = to == 0 ? pageA : pageB, out = to == 0 ? pageB : pageA;
        if (to == 1) notes();
        in.setVisibility(View.VISIBLE);
        float dir = to == 1 ? 1 : -1;      // الصفحة التالية على اليسار، فتأتي مع سحبة لليمين
        if (was == to) { in.animate().translationX(0).setDuration(160).start(); out.animate().translationX(-dir * w).setDuration(160).withEndAction(() -> { if (page == to) out.setVisibility(View.INVISIBLE); }).start(); return; }
        if (in.getTranslationX() == 0) in.setTranslationX(-dir * w);
        in.animate().translationX(0).setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
        out.animate().translationX(dir * w).setDuration(200).setInterpolator(new DecelerateInterpolator()).withEndAction(() -> { if (page == to) out.setVisibility(View.INVISIBLE); }).start();
        Ui.buzz(c, false);
    }

    private void slide(float dx) {
        float w = Math.max(1, pager.getWidth());
        boolean ok = page == 0 ? dx > 0 : dx < 0;
        if (!ok) dx *= .18f;
        pageShift = dx;
        (page == 0 ? pageA : pageB).setTranslationX(dx);
        View o = page == 0 ? pageB : pageA;
        if (ok) { if (o.getVisibility() != View.VISIBLE) { if (page == 0) notes(); o.setVisibility(View.VISIBLE); } o.setTranslationX(dx + (page == 0 ? -w : w)); }
    }

    private final class Root extends FrameLayout {
        private float x0, y0, p0, yDown;
        private int axis;      // 1 رأسي، 2 أفقي
        private boolean outside;
        private VelocityTracker v;
        private final int slop = Ui.dp(c, 9);

        Root(Context c) { super(c); setWillNotDraw(true); setFocusableInTouchMode(true); }

        @Override protected void dispatchDraw(android.graphics.Canvas k) { super.dispatchDraw(k); if (firstFrame == 0 && pos > 0) firstFrame = SystemClock.uptimeMillis() - downAt; }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); requestFocus(); }

        @Override public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) { if (mixing) mix(); else if (page == 1) turnPage(0); else close(); } return true; }
            return super.dispatchKeyEvent(e);
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                x0 = e.getRawX(); y0 = yDown = e.getRawY(); p0 = pos; axis = 0;
                outside = e.getY() < panel.getY() + d(6) || e.getX() < panel.getX() || e.getX() > panel.getX() + panel.getWidth();
                if (v != null) v.recycle();
                v = VelocityTracker.obtain();
            }
            if (v != null) { MotionEvent m = MotionEvent.obtain(e); m.offsetLocation(e.getRawX() - e.getX(), e.getRawY() - e.getY()); v.addMovement(m); m.recycle(); }
            int k = e.getActionMasked();
            if (k == MotionEvent.ACTION_DOWN) finger = true;
            boolean r = super.dispatchTouchEvent(e);
            if (k == MotionEvent.ACTION_UP || k == MotionEvent.ACTION_CANCEL) { finger = false; if (fresh) { fresh = false; post(() -> { if (attached && page == 1) notes(); }); } }
            return r;
        }

        private boolean decide(MotionEvent e) {
            if (axis != 0) return true;
            boolean held = bright.busy() || volume.busy();
            for (Object[] m : mixLines) held |= ((Line) m[1]).busy();
            float dx = Math.abs(e.getRawX() - x0), dy = Math.abs(e.getRawY() - y0);
            if (Math.max(dx, dy) < slop) return false;
            if (held && dx > dy) return false;       // السحب الأفقي على شريط للشريط وحده، ولو جاء دفعة واحدة
            axis = dy >= dx ? 1 : 2;
            if (axis == 1) { stopAnim(); p0 = pos; }
            // نحذف مسافة التمييز وحدها، فلا يضيع ما قطعه الإصبع إن وصلت حركته دفعة واحدة
            if (axis == 1) y0 += Math.copySign(slop, e.getRawY() - y0); else x0 += Math.copySign(slop, e.getRawX() - x0);
            return true;
        }

        private void follow(MotionEvent e) {
            if (axis == 1) { float q = p0 - (e.getRawY() - y0) / Math.max(1, panel.getHeight()); if (q > 1) q = 1; bend(e.getRawX(), .6f); put(Math.max(0, q)); }
            else if (axis == 2 && !outside) slide(e.getRawX() - x0);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1) return decide(e);
            if (e.getActionMasked() == MotionEvent.ACTION_UP && axis == 0 && decide(e)) { onTouchEvent(e); return true; }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: return true;
                case MotionEvent.ACTION_MOVE:
                    if (!decide(e)) return true;
                    follow(e);
                    return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    // هاتف مشغول قد يسلمنا السحبة كلها دفعة واحدة مع رفع الإصبع
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && decide(e)) follow(e);
                    float vx = 0, vy = 0;
                    if (v != null) { v.computeCurrentVelocity(1000); vx = v.getXVelocity(); vy = v.getYVelocity(); v.recycle(); v = null; }
                    if (axis == 1) { float fast = 420 * unit, mean = (e.getRawY() - yDown) * 1000 / Math.max(1, e.getEventTime() - e.getDownTime()); settle(vy < -fast || vy < fast && mean < 200 * unit && pos > .62f, -vy); }
                    else if (axis == 2 && !outside) {
                        boolean go = Math.abs(pageShift) > pager.getWidth() * .3f || Math.abs(vx) > 500 * unit && Math.signum(vx) == Math.signum(pageShift);
                        boolean ok = page == 0 ? pageShift > 0 : pageShift < 0;
                        if (go && ok) turnPage(1 - page); else turnPage(page);
                        pageShift = 0;
                    } else if (axis == 0 && outside && e.getActionMasked() == MotionEvent.ACTION_UP) close();
                    touched = "axis=" + axis + " end=" + e.getActionMasked() + " outside=" + outside + " vx=" + Math.round(vx) + " dx=" + Math.round(e.getRawX() - x0) + " page=" + page;
                    axis = 0;
                    return true;
            }
            return true;
        }
    }
}
