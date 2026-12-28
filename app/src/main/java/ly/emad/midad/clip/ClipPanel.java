package ly.emad.midad.clip;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.Panel;
import ly.emad.midad.kb.PanelHost;

/** «الحافظة»: the «آخر نسخ» card (above the pinned ones until pasted), «المثبّتة» (drag ≡ to reorder), the recent screenshots,
 *  then the other copies newest first. Tap = paste; long-press or ⋮ = pin/unpin, move, delete. «أبج» goes back to the letters.
 *  The host measures it EXACTLY as tall as the keys; the list scrolls inside that height and never grows it. */
public final class ClipPanel implements Panel, ClipStore.Listener {

    private static final String MSG_NO_IMAGES = "هذه الخانة لا تقبل الصور";
    private static final String MSG_PERM = "اسمح بالصور لتظهر لقطات الشاشة";

    private final PanelHost host;
    private final Context c;
    private final int[] col;
    private final float d;
    private final Handler h = new Handler(Looper.getMainLooper());

    private final LinearLayout root;
    private final TextView msg;
    private final View back;
    /** The tab on show (3.1.1, Keyboard Pro's tabs): clip | phrases | deco | love. */
    private String tab = "clip";
    private final List<Object[]> tabViews = new ArrayList<>();   // {TextView tab, String id}
    private final List<Object[]> tools = new ArrayList<>();      // {View, String name}
    private final List<Object[]> lines = new ArrayList<>();      // {View, String text} rows of the other tabs
    private View unlockBtn;
    private ImageView lockBtn;
    private long trashArmed;
    private final ScrollView scroll;
    private final LinearLayout list;

    private boolean shown;
    private String openActions;                 // item id whose action chips are open
    private View openWrap;                      // that item's row (card + chips), to scroll the chips into view
    private boolean toTop;                      // the next rebuild starts at the top (after a pin / unpin)
    private List<Screens.Shot> shots = new ArrayList<>();
    private boolean shotsLoaded;
    private String message;
    private ClipRules.View view;

    // test lines: what is on screen now
    private final List<Object[]> rows = new ArrayList<>();      // {View row, Item, Boolean latest}
    private final List<Object[]> handles = new ArrayList<>();   // {View, Integer index}
    private final List<Object[]> menus = new ArrayList<>();     // {View, Integer index}
    private final List<Object[]> acts = new ArrayList<>();      // {View, String name}
    private final List<View> tiles = new ArrayList<>();
    private View permRow;
    private View latestClock;

    // drag
    private LinearLayout pinnedBox;
    private LinearLayout aboveTop;
    private View addPin;
    private View findBtn;
    // 3.1.21 «دمج المنسوخات»: the copies he picked, in his order; the bar below shows how they join
    private final ClipMerge merge = new ClipMerge();
    private boolean merging;
    private LinearLayout mergeBar;
    private final List<Object[]> mergeViews = new ArrayList<>();   // {View, String name}
    private final List<ClipRules.Item> pinnedShown = new ArrayList<>();

    // 3.1.4 his words «نبي نفس تصميم الحافظة بضبط … طبق الاصل»: Keyboard Pro's colours and sizes, measured on his screenshot
    // (his phone, 1080 px wide; dp at 2.8125 px). On a dark theme the same layout takes the theme's own dark colours.
    private int cTab, cRow, cDiv, cBar, cBarLine, cTabText, cUnder, cClock, cText, cIcon;
    static final float TAB_H = 46f, ROW_H = 42f, BAR_H = 38f, TEXT_SP = 16f, TAB_SP = 15f, ICON = 24f, CLOCK = 12f;
    static final float TEXT_LEFT = 62.5f, TEXT_RIGHT = 14f, DOTS_X = 17f, PIN_X = 50.5f;
    static final float[] BAR_X = {24f, 71.5f, 120f, 168f, 216f};   // centres from the left: bin, gear, lock, plus, and 3.1.21 search
    static final float KBD_RIGHT = 29f;                       // the keyboard key's centre from the right

    private void palette() {
        int bg = col[0];
        float lum = (0.299f * ((bg >> 16) & 255) + 0.587f * ((bg >> 8) & 255) + 0.114f * (bg & 255)) / 255f;
        if (lum >= 0.45f) {
            cTab = 0xFFD3D4D8; cRow = 0xFFE9EAEE; cDiv = 0xFF000000; cBar = 0xFFBEC3C7; cBarLine = 0xFF929395;
            cTabText = 0xFF66696B; cUnder = 0xFF676B6E; cClock = 0xFF8A8B8D; cText = 0xFF000000; cIcon = 0xFF000000;
        } else {
            cRow = bg; cTab = mix(bg, 0xFFFFFFFF, 0.08f); cBar = mix(bg, 0xFFFFFFFF, 0.12f); cBarLine = mix(bg, 0xFFFFFFFF, 0.25f);
            cDiv = mix(bg, 0xFFFFFFFF, 0.30f); cText = col[2]; cIcon = col[2]; cTabText = (col[2] & 0xFFFFFF) | 0xB3000000;
            cUnder = col[2]; cClock = (col[2] & 0xFFFFFF) | 0x99000000;
        }
    }

    private static int mix(int a, int b, float t) {
        int r = 0xFF000000;
        for (int sh = 0; sh <= 16; sh += 8) {
            int x = (a >> sh) & 255, y = (b >> sh) & 255;
            r |= Math.round(x + (y - x) * t) << sh;
        }
        return r;
    }

    public ClipPanel(PanelHost host) {
        this.host = host;
        this.c = host.ctx();
        this.col = host.colors();
        this.d = c.getResources().getDisplayMetrics().density;

        palette();
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cRow);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        aboveTop = new LinearLayout(c);
        aboveTop.setOrientation(LinearLayout.VERTICAL);
        root.addView(aboveTop, new LinearLayout.LayoutParams(-1, -2));

        // 3.1.4 his words «نبي الحافظة والجمل المستخدمة»: Keyboard Pro's two tabs, grey bar, a dark line under the open one.
        // (3.1.3 had no tabs; «جمل مزخرفة» / «حب» stay gone, his sentences there stay saved in ClipTabs.)
        LinearLayout tabBar = new LinearLayout(c);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(cTab);
        // 3.1.13 his words «صورة ملتقطة خليهم تبويب خاص ف الحافظة»: a third tab «الصور»
        String[][] T = {{"clip", "الحافظة"}, {"phrases", "الجمل المستخدمة"}, {"pics", "الصور"}};
        final int ulH = Math.max(1, Math.round(1.4f * d));
        for (String[] t : T) {
            // the tab is its label, as wide as its text (at least 69 dp); the dark line under the open one is drawn by the
            // label itself (a separate line view would stretch the first tab over the whole bar)
            TextView tv = new TextView(c) {
                private final android.graphics.Paint ulP = new android.graphics.Paint();
                @Override protected void onDraw(android.graphics.Canvas cv) {
                    super.onDraw(cv);
                    if (isSelected()) {
                        ulP.setColor(cUnder);
                        cv.drawRect(0, getHeight() - ulH, getWidth(), getHeight(), ulP);
                    }
                }
            };
            tv.setText(t[1]);
            tv.setTextSize(TAB_SP);
            tv.setTextColor(cTabText);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setPadding(dp(14), 0, dp(14), 0);
            tv.setMinWidth(dp(69));
            final String id = t[0];
            tv.setContentDescription(t[1]);
            tv.setClickable(true);
            tv.setSoundEffectsEnabled(false);
            tv.setOnClickListener(v -> selectTab(id));
            tabBar.addView(tv, new LinearLayout.LayoutParams(-2, -1));
            tabViews.add(new Object[]{tv, id});
        }
        root.addView(tabBar, new LinearLayout.LayoutParams(-1, dp(TAB_H)));

        msg = new TextView(c);
        msg.setTextSize(13);
        msg.setTextColor(col[3]);
        msg.setSingleLine(true);
        msg.setEllipsize(TextUtils.TruncateAt.END);
        msg.setPadding(dp(10), dp(2), dp(10), 0);
        msg.setGravity(Gravity.CENTER);
        msg.setVisibility(View.GONE);
        root.addView(msg, new LinearLayout.LayoutParams(-1, -2));
        scroll = new ScrollView(c);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, 0);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        // 3.1.5: the list sits in a frame that turns the page between the tabs by a sideways swipe
        pager = new SwipeFrame(c);
        pager.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        root.addView(pager, new LinearLayout.LayoutParams(-1, 0, 1f));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> scheduleChanged());

        // bottom bar, as in his screenshot: bin, gear, lock, plus from the left; the keyboard key (back to the letters) on the right
        FrameLayout bottom = new FrameLayout(c);
        bottom.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bottom.setBackgroundColor(cBar);
        View line = new View(c);
        line.setBackgroundColor(cBarLine);
        bottom.addView(line, new FrameLayout.LayoutParams(-1, 1, Gravity.TOP));
        tool(ClipIcons.TRASH, "trash", "احذف المنسوخ", v -> trash());
        tool(ClipIcons.GEAR, "settings", "إعدادات الحافظة", v -> openSettings(null));
        lockBtn = tool(ClipIcons.LOCK, "lock", "قفل الحافظة", v -> toggleLock());
        addPin = tool(ClipIcons.ADD, "add", "أضف", v -> onAdd());
        // 3.1.21 «بحث في الحافظة», with its switch in the settings («خليها خيار تفعيل والغاء»)
        findBtn = tool(ClipIcons.SEARCH, "search", "البحث في الحافظة", v -> host.clipSearch());
        for (int i = 0; i < tools.size(); i++) {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(48), -1, Gravity.LEFT | Gravity.CENTER_VERTICAL);
            lp.leftMargin = dp(BAR_X[i] - 24f);
            bottom.addView((View) tools.get(i)[0], lp);
        }
        back = iconButton(ClipIcons.KEYBOARD, cIcon, 0, "العودة إلى الحروف", v -> host.close());
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(48), -1, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        bl.rightMargin = dp(KBD_RIGHT - 24f);
        bottom.addView(back, bl);
        mergeBar = new LinearLayout(c);
        mergeBar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        mergeBar.setGravity(Gravity.CENTER_VERTICAL);
        mergeBar.setBackgroundColor(cBar);
        mergeBar.setClickable(true);
        mergeBar.setVisibility(View.GONE);
        bottom.addView(mergeBar, new FrameLayout.LayoutParams(-1, -1));
        root.addView(bottom, new LinearLayout.LayoutParams(-1, dp(BAR_H)));
        paintTabs();
    }

    private ImageView tool(String icon, String name, String desc, View.OnClickListener l) {
        ImageView t = iconButton(icon, cIcon, 0, desc, l);
        tools.add(new Object[]{t, name});
        return t;
    }

    /** A 24 dp icon in the middle of its touch area, with a round ripple. */
    private ImageView iconButton(String icon, int color, float rot, String desc, View.OnClickListener l) {
        ImageView t = new ImageView(c);
        t.setImageDrawable(ClipIcons.of(icon, dp(ICON), color, rot));
        t.setScaleType(ImageView.ScaleType.CENTER);
        t.setContentDescription(desc);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000 | (cIcon & 0xFFFFFF)), null, null));
        t.setClickable(true);
        t.setSoundEffectsEnabled(false);
        if (l != null) t.setOnClickListener(l);
        return t;
    }

    private void selectTab(String id) {
        if (id.equals(tab)) return;
        tab = id;
        try { Prefs.get(c).edit().putString(Prefs.CLIP_LAST_TAB, id).apply(); } catch (Throwable ignored) { }
        openActions = null;
        paintTabs();
        rebuild();
    }

    // ------------------------------------------------------------------ 3.1.5 swipe between the tabs
    private SwipeFrame pager;
    private String lastSwipe = "", swipeDbg = "";

    /** Holds the list and turns the page between «الحافظة» and «الجمل المستخدمة» by a sideways swipe. The page follows the
     *  finger, then lands on the next tab or springs back. It leaves alone: a vertical scroll (the list claims it first),
     *  a pinned row being held and slid (it asks its parents not to take the touch), a slanted move (TabSwipe.starts) and
     *  a picture strip that scrolls sideways itself. A tap on a row or a tab works as before: nothing moves under a tap. */
    private final class SwipeFrame extends FrameLayout {
        private final float slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        private final float flingMin = android.view.ViewConfiguration.get(c).getScaledMinimumFlingVelocity() * 4f;
        private float downX, downY;
        private boolean swiping, blocked;
        private String target, pendingTo;
        private android.view.VelocityTracker vt;

        SwipeFrame(Context cx) { super(cx); }

        private boolean onSideScroller(float x, float y) {
            // a picture strip (HorizontalScrollView) that can scroll keeps its own sideways drag
            return findSide(scroll, x, y);
        }

        private boolean findSide(View v, float x, float y) {
            if (v.getVisibility() != VISIBLE) return false;
            int[] loc = new int[2], me = new int[2];
            v.getLocationOnScreen(loc);
            getLocationOnScreen(me);
            float sx = x + me[0], sy = y + me[1];
            if (sx < loc[0] || sx >= loc[0] + v.getWidth() || sy < loc[1] || sy >= loc[1] + v.getHeight()) return false;
            if (v instanceof HorizontalScrollView && (v.canScrollHorizontally(1) || v.canScrollHorizontally(-1))) return true;
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) if (findSide(g.getChildAt(i), x, y)) return true;
            }
            return false;
        }

        private void down(MotionEvent e) {
            downX = e.getX();
            downY = e.getY();
            swiping = false;
            target = null;
            // a page still sliding ends at once where it was going (the tab changes even if its end call is cut short),
            // so a quick next swipe is never refused and the page is never left halfway
            scroll.animate().cancel();
            if (pendingTo != null) { String to = pendingTo; pendingTo = null; if (!to.equals(tab)) selectTab(to); }
            scroll.setTranslationX(0);
            boolean side = onSideScroller(downX, downY);
            blocked = side;
            swipeDbg = "down " + Math.round(downX) + (side ? " side" : "");
            if (vt != null) vt.recycle();
            vt = android.view.VelocityTracker.obtain();
            vt.addMovement(e);
        }

        private boolean tryStart(MotionEvent e) {
            if (blocked || swiping) return swiping;
            float dx = e.getX() - downX, dy = e.getY() - downY;
            if (!TabSwipe.starts(dx, dy, slop)) return false;
            swiping = true;
            swipeDbg = "drag";
            downX = e.getX();          // count from here, so the page does not jump by the slop
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down(e); return false;
                case MotionEvent.ACTION_MOVE:
                    if (vt != null) vt.addMovement(e);
                    return tryStart(e);
                case MotionEvent.ACTION_POINTER_DOWN: blocked = true; return false;   // a second finger: no page turn
                default: return false;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down(e); return true;   // a touch below the rows: still a page turn
                case MotionEvent.ACTION_MOVE: {
                    if (vt != null) vt.addMovement(e);
                    if (!tryStart(e)) return true;
                    float dx = e.getX() - downX;
                    target = TabSwipe.target(tab, dx);
                    scroll.setTranslationX(TabSwipe.follow(dx, target != null, getWidth()));
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (!swiping) { recycle(); return true; }
                    swiping = false;
                    float dx = e.getX() - downX, vx = 0;
                    if (vt != null) { vt.addMovement(e); vt.computeCurrentVelocity(1000); vx = vt.getXVelocity(); }
                    recycle();
                    String to = TabSwipe.target(tab, dx);
                    boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                    if (up && TabSwipe.turns(dx, vx, getWidth(), flingMin, slop, to != null)) turn(to, dx > 0 ? 1 : -1);
                    else { lastSwipe = to == null && Math.abs(dx) > slop ? "edge" : "back"; springBack(); }
                    return true;
                }
                default: return true;
            }
        }

        private void recycle() { if (vt != null) { vt.recycle(); vt = null; } }

        private void springBack() {
            scroll.animate().translationX(0).setDuration(180)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).withEndAction(ClipPanel.this::scheduleChanged);
            settledLater(180);
        }

        /** The test files are written again once the page has settled, even when the animation's end call does not come
         *  (a write during the slide, from the list's scroll listener, left the old position in them: the b2 run of 08:38). */
        private void settledLater(int ms) {
            h.removeCallbacks(changedTask);
            h.postDelayed(changedTask, ms + 150);
        }

        /** The page leaves the way the finger went, the new tab's page comes in from the other side. With animations off
         *  in the phone's settings (reduce motion) the tab simply changes. */
        private void turn(String to, int dir) {
            lastSwipe = "switch " + to;
            float w = getWidth();
            if (!android.animation.ValueAnimator.areAnimatorsEnabled() || w <= 0) {
                scroll.setTranslationX(0);
                selectTab(to);
                settledLater(0);
                return;
            }
            pendingTo = to;
            scroll.animate().translationX(dir * w).setDuration(140)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(() -> {
                        pendingTo = null;
                        selectTab(to);
                        scroll.setTranslationX(-dir * w);
                        scroll.animate().translationX(0).setDuration(180)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                                .withEndAction(ClipPanel.this::scheduleChanged);
                        settledLater(180);
                    });
        }
    }

    private void paintTabs() {
        for (Object[] t : tabViews) { View v = (View) t[0]; v.setSelected(t[1].equals(tab)); v.invalidate(); }
        // the lock: black like his screenshot when off, the accent blue when on
        if (lockBtn != null) lockBtn.setImageDrawable(ClipIcons.of(ClipIcons.LOCK, dp(ICON), lockOn() ? col[3] : cIcon, 0));
    }

    private boolean lockOn() { return Prefs.b(c, Prefs.CLIP_LOCK, false); }

    /** ＋: a new pin on «الحافظة», a new sentence on the other tabs — typed in the settings (a keyboard can't type into its own field). */
    private void onAdd() {
        if ("clip".equals(tab)) newPin();
        else openSettings(tab);
    }

    private void openSettings(String newIn) {
        try {
            android.content.Intent i = new android.content.Intent().setClassName(c, "ly.emad.midad.app.MainActivity")
                    .putExtra("page", "phrases".equals(newIn) ? "phrases" : "clipboard")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            if (newIn != null && !"phrases".equals(newIn)) i.putExtra("tab_new", newIn);
            c.startActivity(i);
        } catch (Throwable t) { flash("تعذّر فتح الإعدادات"); }
    }

    /** 🔒 on / off. Turning it off needs the phone's lock first when it is locked. */
    private void toggleLock() {
        if (!lockOn()) {
            Prefs.put(c, Prefs.CLIP_LOCK, true);
            ClipTabs.unlocked();   // stays open now; locks when he leaves the field
            flash("تُقفل الحافظة عند الخروج من الخانة 🔒");
        } else if (ClipTabs.isOpen()) {
            Prefs.put(c, Prefs.CLIP_LOCK, false);
            flash("أُوقف القفل");
        } else unlock();
        paintTabs();
        rebuild();
    }

    private void unlock() {
        try {
            c.startActivity(new android.content.Intent().setClassName(c, "ly.emad.midad.app.UnlockActivity")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Throwable t) { flash("تعذّر فتح القفل"); }
    }

    /** 🗑: asks once (a second tap within 3 s), then every copy goes and the pinned stay. */
    private void trash() {
        if (!"clip".equals(tab)) { flash("الحذف للحافظة فقط، وتُحذف كل جملة من ⋮ الخاصة بها"); return; }
        long now = android.os.SystemClock.uptimeMillis();
        if (now - trashArmed > 3000) { trashArmed = now; flash("اضغط 🗑 مرة أخرى لحذف المنسوخ، ويبقى المثبّت"); return; }
        trashArmed = 0;
        ClipStore.clearUnpinned(c);
        flash("حُذف المنسوخ، وبقي المثبّت ✓");
    }

    // ------------------------------------------------------------------ Panel
    @Override public View view() { return root; }

    @Override public String id() { return "clipboard"; }

    @Override public void onShow() {
        shown = true;
        openActions = null;
        message = null;
        msg.setText("");
        msg.setVisibility(View.GONE);
        // 3.1.13: it opens on the tab he used last
        String last = host.src().s(Prefs.CLIP_LAST_TAB, "clip");
        tab = TabSwipe.indexOf(last) >= 0 ? last : "clip";
        trashArmed = 0;
        lastSwipe = "";
        endMerge();
        scroll.animate().cancel();
        scroll.setTranslationX(0);
        paintTabs();
        ClipStore.addListener(this);
        shotsLoaded = false;
        shots = new ArrayList<>();
        shelf = new Pics.Shelf();
        rebuild();
        scroll.scrollTo(0, 0);
        loadShots();
    }

    @Override public void onHide() {
        shown = false;
        ClipStore.removeListener(this);
        h.removeCallbacksAndMessages(null);
    }

    @Override public void onClipChanged() {
        if (shown) rebuild();
    }

    private boolean screensOn() { return host.src().b(Prefs.CLIP_SCREENS, true); }

    /** 3.1.13: the pictures for «الصور» (screenshots when allowed, and copied pictures), sorted by his keep time; what has
     *  expired is removed here, when the panel opens (nothing runs for it while the keyboard is away). */
    private void loadShots() {
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        Screens.Got<List<Screens.Shot>> then = l -> {
            if (!shown) return;
            shots = l == null ? new ArrayList<>() : l;
            // null when screenshots can't be read: copied pictures only, and pins of screenshots are kept
            final List<Screens.Shot> got = l;
            new Thread(() -> {
                Pics.Shelf sh = Pics.prune(app, got);
                h.post(() -> { if (!shown) return; shelf = sh; shotsLoaded = true; if ("pics".equals(tab)) rebuild(); host.changed(); });
            }, "midad-shelf").start();
        };
        if (!screensOn() || !Screens.allowed(c)) then.got(null);
        else Screens.forShelf(c, Pics.keepMs(c), Pics.set(c, "pic_pins"), then);
    }

    private Pics.Shelf shelf = new Pics.Shelf();

    // ------------------------------------------------------------------ building
    private void rebuild() {
        lines.clear();
        findBtn.setVisibility("clip".equals(tab) && !locked() && host.src().b(Prefs.CLIP_SEARCH, true) ? View.VISIBLE : View.GONE);
        if (locked()) endMerge();
        paintMerge();
        unlockBtn = null;
        if (!locked() && "pics".equals(tab)) { rebuildPics(); return; }
        if (locked() || !"clip".equals(tab)) { rebuildOther(); return; }
        int y0 = scroll.getScrollY();
        openWrap = null;
        String topBefore = view == null || view.latest == null ? null : view.latest.id;
        view = ClipStore.view(c, host.src());
        String topNow = view.latest == null ? null : view.latest.id;
        if (merging) {
            // a copy that was deleted or ran out of time meanwhile leaves the choice
            java.util.Set<String> there = new java.util.HashSet<>();
            for (ClipRules.Item it : view.all()) there.add(it.id);
            merge.keepOnly(there);
            if (there.size() < 2) endMerge();
            paintMerge();
        }
        // a new copy (a new «آخر نسخ») or a pin change: back to the top, where those show
        if (toTop || (topNow != null && !topNow.equals(topBefore))) y0 = 0;
        toTop = false;
        final int y = y0;
        list.removeAllViews();
        rows.clear();
        handles.clear();
        menus.clear();
        acts.clear();
        tiles.clear();
        permRow = null;
        latestClock = null;
        pinnedBox = null;
        pinnedShown.clear();
        int idx = 0;

        aboveTop.removeAllViews();
        boolean latestTop = host.src().b(Prefs.CLIP_LAST_TOP, false);
        if (view.latest != null) {
            // his option «آخر نسخ فوق التبويبات»: the card sits above the panel's top bar (it does not scroll away)
            LinearLayout where = latestTop ? aboveTop : list;
            // 3.1.4 his words «حول كلمة المثبتة والمنسوخ واخر نسخ»: no headings; the newest copy is the first row, with its
            // empty pin and the small clock, as in Keyboard Pro
            where.addView(row(view.latest, idx++, true, false));
        }
        aboveTop.setVisibility(aboveTop.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        if (!view.pinned.isEmpty()) {
            // the pinned ones (his words: «تثبيت نصوص سوا بادخال مني او المنسوخة»), filled pins, in his order
            pinnedBox = new LinearLayout(c);
            pinnedBox.setOrientation(LinearLayout.VERTICAL);
            pinnedBox.setClipChildren(false);
            for (ClipRules.Item it : view.pinned) {
                pinnedShown.add(it);
                pinnedBox.addView(row(it, idx++, false, true));
            }
            list.addView(pinnedBox, new LinearLayout.LayoutParams(-1, -2));
        }
        // 3.1.13: pictures moved to their own tab «الصور»
        boolean hasShots = false;
        for (ClipRules.Item it : view.rest) list.addView(row(it, idx++, false, false));

        if (idx == 0 && !hasShots) {
            TextView e = new TextView(c);
            e.setText("لا يوجد منسوخ حتى الآن");
            e.setTextColor(cTabText);
            e.setTextSize(15);
            e.setGravity(Gravity.CENTER);
            e.setLineSpacing(0, 1.2f);
            e.setPadding(dp(16), dp(28), dp(16), dp(16));
            list.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }
        host.restyle(root);
        View ow = openWrap;
        scroll.post(() -> {
            scroll.scrollTo(0, y);
            // ⋮ on the last items opens its chips below the visible part: bring the whole row into view
            if (ow != null && ow.getParent() != null) {
                int top = 0;
                for (View v = ow; v != list; ) {
                    top += v.getTop();
                    android.view.ViewParent vp = v.getParent();
                    if (!(vp instanceof View)) return;
                    v = (View) vp;
                }
                int bottom = top + ow.getHeight(), h = scroll.getHeight();
                if (bottom > y + h) scroll.scrollTo(0, Math.min(top, bottom - h));
                else if (top < y) scroll.scrollTo(0, top);
                host.changed();
            }
        });
        host.changed();
    }

    private TextView header(String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(11.5f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(col[3]);
        t.setPadding(dp(6), dp(4), dp(6), dp(2));
        return t;
    }

    /** One copied text, as a Keyboard Pro row: ⋮ and the pin on the left, the text in the middle on one line, a black line
     *  under it; the newest copy has an empty pin and a small clock top right. Its action chips open under it. A pinned row is
     *  moved by holding it and sliding up or down (Keyboard Pro has no ≡ handle). */
    private View row(ClipRules.Item it, int index, boolean latest, boolean pinned) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        wrap.setBackgroundColor(cRow);

        FrameLayout card = new FrameLayout(c);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000 | (cIcon & 0xFFFFFF)), null, null));

        TextView t = new TextView(c);
        String shown = it.text.length() > 400 ? it.text.substring(0, 400) : it.text;
        t.setText(shown.replace('\n', ' ').trim());
        t.setTextSize(TEXT_SP);
        t.setTextColor(cText);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, -1);
        tl.leftMargin = dp(TEXT_LEFT);
        tl.rightMargin = dp(TEXT_RIGHT);
        card.addView(t, tl);

        if (merging) {
            // picking: the number of its turn stands where the dots and the pin are, and a tap anywhere on the row picks it
            int n = merge.place(it.id);
            TextView b = new TextView(c);
            b.setText(n > 0 ? String.valueOf(n) : "");
            b.setTextSize(14);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setTextColor(0xFFFFFFFF);
            b.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            if (n > 0) g.setColor(col[3]); else g.setStroke(Math.max(1, dp(1.6f)), (cIcon & 0xFFFFFF) | 0x88000000);
            b.setBackground(g);
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.LEFT | Gravity.CENTER_VERTICAL);
            bl.leftMargin = dp(18);
            card.addView(b, bl);
            card.setContentDescription((n > 0 ? "رقم " + n + " في الدمج: " : "اختر للدمج: ") + t.getText());
            card.setOnClickListener(v -> { merge.toggle(it.id); rebuild(); });
            wrap.addView(card, new LinearLayout.LayoutParams(-1, dp(ROW_H)));
            View dv = new View(c);
            dv.setBackgroundColor(cDiv);
            wrap.addView(dv, new LinearLayout.LayoutParams(-1, 1));
            rows.add(new Object[]{card, it, latest});
            return wrap;
        }

        ImageView more = iconButton(ClipIcons.DOTS, cIcon, 0, "خيارات", v -> toggleActions(it.id));
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(dp(DOTS_X * 2), -1, Gravity.LEFT);
        card.addView(more, ml);
        menus.add(new Object[]{more, index});

        ImageView pin = iconButton(it.pinned ? ClipIcons.PIN : ClipIcons.PIN_EMPTY, cIcon, it.pinned ? 0 : 45,
                it.pinned ? "فك التثبيت" : "ثبّت", v -> { openActions = null; toTop = true; ClipStore.pin(c, it.id, !it.pinned); });
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(dp((PIN_X - DOTS_X * 2) * 2), -1, Gravity.LEFT);
        pl.leftMargin = dp(DOTS_X * 2);
        card.addView(pin, pl);

        if (latest) {
            ImageView clock = new ImageView(c);
            clock.setImageDrawable(ClipIcons.of(ClipIcons.CLOCK, dp(CLOCK), cClock, 0));
            clock.setScaleType(ImageView.ScaleType.FIT_CENTER);
            clock.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(dp(CLOCK), dp(CLOCK), Gravity.RIGHT | Gravity.TOP);
            cl.rightMargin = dp(1.8f);
            cl.topMargin = dp(3.6f);
            card.addView(clock, cl);
            latestClock = clock;
        }

        card.setOnClickListener(v -> paste(it));
        if (pinned) {
            card.setOnTouchListener(new Drag(wrap, card));
            handles.add(new Object[]{card, index});
        } else card.setOnLongClickListener(v -> { toggleActions(it.id); return true; });
        wrap.addView(card, new LinearLayout.LayoutParams(-1, dp(ROW_H)));
        View div = new View(c);
        div.setBackgroundColor(cDiv);
        wrap.addView(div, new LinearLayout.LayoutParams(-1, 1));

        if (it.id.equals(openActions)) { wrap.addView(use(it)); wrap.addView(actions(it, pinned)); openWrap = wrap; }
        rows.add(new Object[]{card, it, latest});
        return wrap;
    }

    /** 3.1.21: what can be done with this copy («اتصال», «واتساب», its country code, «فتح الرابط», «تنظيف», «دمج»), over as many
     *  lines as they need; the clipboard's own row looks as before until ⋮ (or a long press) opens them. */
    private View use(ClipRules.Item it) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(4), dp(6), dp(4), 0);
        List<String[]> l = new ArrayList<>(host.clipChips(it.id, it.text, () -> { if (shown && it.id.equals(openActions)) rebuild(); }));
        if (view.all().size() > 1) l.add(new String[]{"merge", "دمج مع غيره"});
        int room = (root.getWidth() > 0 ? root.getWidth() : c.getResources().getDisplayMetrics().widthPixels) - dp(8), used = 0;
        LinearLayout line = null;
        for (String[] a : l) {
            TextView t = chip(a[1], false);
            t.setTextColor(col[3]);
            t.setOnClickListener(v -> { if ("merge".equals(a[0])) startMerge(it.id); else host.clipAct(it.id, it.text, a[0]); });
            t.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            int w = t.getMeasuredWidth() + dp(6);
            if (line == null || used + w > room) {
                line = new LinearLayout(c);
                line.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
                if (used > 0) p.topMargin = dp(6);
                box.addView(line, p);
                used = 0;
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(dp(6));
            line.addView(t, lp);
            used += w;
            acts.add(new Object[]{t, a[0]});
        }
        return box;
    }

    // ------------------------------------------------------------------ 3.1.21 merging
    private void startMerge(String first) {
        openActions = null;
        merging = true;
        merge.clear();
        merge.toggle(first);
        rebuild();
    }

    private void endMerge() {
        merging = false;
        merge.clear();
        if (mergeBar != null) mergeBar.setVisibility(View.GONE);
    }

    private String sep() { return Prefs.s(c, Prefs.CLIP_SEP, "line"); }

    private void paintMerge() {
        mergeViews.clear();
        boolean on = merging && "clip".equals(tab);
        mergeBar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) return;
        mergeBar.removeAllViews();
        int n = merge.count();
        TextView go = mergeChip(n < 2 ? "ألصق" : "ألصق " + n, n > 1);
        go.setAlpha(n > 1 ? 1f : 0.5f);
        go.setOnClickListener(v -> pasteMerged());
        mergeBar.addView(go, mergeLp(1.5f));
        mergeViews.add(new Object[]{go, "paste"});
        for (String[] s : ClipMerge.SEPS) {
            boolean is = s[0].equals(sep());
            TextView t = mergeChip((is ? "✓ " : "") + s[1], false);
            if (is) t.setTextColor(col[3]);
            t.setContentDescription("بين النصوص: " + s[1]);
            t.setOnClickListener(v -> { try { Prefs.get(c).edit().putString(Prefs.CLIP_SEP, s[0]).apply(); } catch (Throwable ignored) { } paintMerge(); host.changed(); });
            mergeBar.addView(t, mergeLp(1.15f));
            mergeViews.add(new Object[]{t, s[0]});
        }
        TextView no = mergeChip("إلغاء", false);
        no.setOnClickListener(v -> { endMerge(); rebuild(); });
        mergeBar.addView(no, mergeLp(1f));
        mergeViews.add(new Object[]{no, "cancel"});
        host.restyle(mergeBar);
    }

    private TextView mergeChip(String s, boolean on) {
        TextView t = chip(s, on);
        t.setPadding(0, 0, 0, 0);
        t.setSingleLine(true);
        return t;
    }

    private LinearLayout.LayoutParams mergeLp(float w) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(BAR_H - 6), w);
        p.setMargins(dp(2.5f), 0, dp(2.5f), 0);
        return p;
    }

    private void pasteMerged() {
        if (merge.count() < 2) { flash("اختر نصين أو أكثر"); return; }
        List<String> texts = new ArrayList<>();
        java.util.Map<String, ClipRules.Item> by = new java.util.HashMap<>();
        for (ClipRules.Item it : view.all()) by.put(it.id, it);
        for (String id : merge.ids()) if (by.containsKey(id)) texts.add(by.get(id).text);
        String all = ClipMerge.join(texts, sep(), host.oneLine());
        // in pieces: one very long text at once is more than Android passes to an app
        try { for (int i = 0; i < all.length(); ) {
            int e = Math.min(all.length(), i + 50_000);
            if (e < all.length() && Character.isHighSurrogate(all.charAt(e - 1))) e--;
            host.editor().commit(all.substring(i, e));
            i = e;
        } } catch (Throwable ignored) { }
        int n = texts.size();
        for (String id : merge.ids()) ClipStore.onPasted(c, id);
        endMerge();
        rebuild();
        flash(n == 2 ? "أُلصق النصّان معًا ✓" : "أُلصقت معًا: " + n + " ✓");
    }

    private View actions(ClipRules.Item it, boolean inPinnedList) {
        LinearLayout a = new LinearLayout(c);
        a.setOrientation(LinearLayout.HORIZONTAL);
        a.setPadding(dp(4), dp(6), dp(4), dp(2));
        a.setGravity(Gravity.CENTER_VERTICAL);
        if (it.pinned) addAct(a, "فك التثبيت", "unpin", false, () -> { openActions = null; toTop = true; ClipStore.pin(c, it.id, false); });
        else addAct(a, "ثبّت", "pin", true, () -> { openActions = null; toTop = true; ClipStore.pin(c, it.id, true); });
        if (inPinnedList) {
            int i = pinnedShown.indexOf(it);
            if (i > 0) addAct(a, "انقل للأعلى", "up", false, () -> movePinned(it, -1));
            if (i < view.pinned.size() - 1) addAct(a, "انقل للأسفل", "down", false, () -> movePinned(it, 1));
        }
        addAct(a, "احذف", "delete", false, () -> { openActions = null; ClipStore.delete(c, it.id); });
        return a;
    }

    private void addAct(LinearLayout a, String label, String name, boolean accent, Runnable r) {
        TextView t = chip(label, accent);
        t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(dp(6));
        a.addView(t, lp);
        acts.add(new Object[]{t, name});
    }

    private void styleChip(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        g.setColor(on ? col[3] : col[1]);
        if (!on) g.setStroke(Math.max(1, dp(1)), sub() & 0x55FFFFFF);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null));
        t.setTextColor(on ? 0xFFFFFFFF : col[2]);
    }

    private boolean locked() { return ClipTabs.locked(c); }

    /** The other tabs, or the lock sheet. */
    private void rebuildOther() {
        list.removeAllViews();
        rows.clear(); handles.clear(); menus.clear(); acts.clear(); tiles.clear();
        permRow = null; pinnedBox = null; pinnedShown.clear();
        aboveTop.removeAllViews();
        aboveTop.setVisibility(View.GONE);
        if (locked()) {
            TextView e = new TextView(c);
            e.setText("🔒\nالحافظة مقفلة");
            e.setTextColor(col[2]);
            e.setTextSize(16);
            e.setGravity(Gravity.CENTER);
            e.setLineSpacing(0, 1.2f);
            e.setPadding(dp(16), dp(18), dp(16), dp(10));
            list.addView(e, new LinearLayout.LayoutParams(-1, -2));
            TextView open = chip("افتح ببصمتك أو بقفل هاتفك", true);
            open.setTextSize(14.5f);
            open.setOnClickListener(v -> unlock());
            LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-2, -2);
            ol.gravity = Gravity.CENTER_HORIZONTAL;
            list.addView(open, ol);
            unlockBtn = open;
            scroll.post(() -> scroll.scrollTo(0, 0));
            host.changed();
            return;
        }
        List<String[]> l = new ArrayList<>();       // {text shown, text typed}
        if ("phrases".equals(tab)) {
            try {
                org.json.JSONArray a = new org.json.JSONArray(host.src().s(Prefs.PHRASES, "[{\"k\":\"الس\",\"v\":\"السلام عليكم ورحمة الله وبركاته\"}]"));
                for (int i = 0; i < a.length(); i++) {
                    org.json.JSONObject o = a.optJSONObject(i);
                    if (o == null) continue;
                    String v = o.optString("v", "").trim();
                    if (!v.isEmpty()) l.add(new String[]{v, v, o.optString("k", "")});
                }
            } catch (Exception ignored) { }
        } else for (String t : ClipTabs.list(c, tab)) l.add(new String[]{t, t, null});
        for (String[] it : l) list.addView(line(it[0], it[2]));
        host.restyle(root);
        if (l.isEmpty()) {
            TextView e = new TextView(c);
            e.setText("أضف جملك من الإعدادات\n＋ بالأسفل يفتح صفحة «الاختصارات»");
            e.setTextColor(cTabText);
            e.setTextSize(15);
            e.setGravity(Gravity.CENTER);
            e.setLineSpacing(0, 1.2f);
            e.setPadding(dp(16), dp(28), dp(16), dp(16));
            list.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }
        scroll.post(() -> scroll.scrollTo(0, 0));
        host.changed();
    }

    /** A sentence of «الجمل المستخدمة», as a Keyboard Pro row: the sentence in the middle; its shortcut (if any) small on the
     *  left. Tap = type it. */
    private View line(String text, String key) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(cRow);
        FrameLayout card = new FrameLayout(c);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000 | (cIcon & 0xFFFFFF)), null, null));
        TextView t = new TextView(c);
        t.setText(text.replace('\n', ' '));
        t.setTextSize(TEXT_SP);
        t.setTextColor(cText);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, -1);
        tl.leftMargin = dp(TEXT_LEFT);
        tl.rightMargin = dp(TEXT_RIGHT);
        card.addView(t, tl);
        if (key != null && !key.isEmpty()) {
            TextView k = new TextView(c);
            k.setText(key);
            k.setTextSize(12);
            k.setTextColor(cTabText);
            k.setSingleLine(true);
            k.setGravity(Gravity.CENTER);
            card.addView(k, new FrameLayout.LayoutParams(dp(TEXT_LEFT), -1, Gravity.LEFT));
        }
        card.setOnClickListener(v -> {
            try { host.editor().commit(text); } catch (Throwable ignored) { }
            flash("كُتبت ✓");
            host.changed();
        });
        wrap.addView(card, new LinearLayout.LayoutParams(-1, dp(ROW_H)));
        View div = new View(c);
        div.setBackgroundColor(cDiv);
        wrap.addView(div, new LinearLayout.LayoutParams(-1, 1));
        wrap.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        lines.add(new Object[]{card, text});
        return wrap;
    }

    private TextView chip(String label, boolean accent) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(accent ? 0xFFFFFFFF : col[2]);
        t.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        g.setColor(accent ? col[3] : col[1]);
        if (!accent) g.setStroke(Math.max(1, dp(1)), sub() & 0x55FFFFFF);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null));
        t.setClickable(true);
        t.setSoundEffectsEnabled(false);
        return t;
    }

    private View permissionRow() {
        TextView t = new TextView(c);
        t.setText("🖼  " + MSG_PERM);
        t.setTextSize(14);
        t.setTextColor(col[2]);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(48));
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(col[1]);
        g.setStroke(dp(1), col[3]);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null));
        t.setOnClickListener(v -> Screens.openPermission(c));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(3), 0, dp(3));
        t.setLayoutParams(lp);
        permRow = t;
        return t;
    }

    // ------------------------------------------------------------------ 3.1.13 «الصور»
    private final List<Object[]> picPins = new ArrayList<>(), keepOpts = new ArrayList<>();
    private final List<Pics.Pic> picsShown = new ArrayList<>();

    private void rebuildPics() {
        list.removeAllViews();
        rows.clear(); handles.clear(); menus.clear(); acts.clear(); tiles.clear();
        picPins.clear(); keepOpts.clear(); picsShown.clear();
        permRow = null; pinnedBox = null; pinnedShown.clear(); view = null;
        aboveTop.removeAllViews();
        aboveTop.setVisibility(View.GONE);
        LinearLayout page = new LinearLayout(c);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(10), dp(8), dp(10), dp(10));
        // how long a picture stays: his choice, here and in the settings
        LinearLayout keepRow = new LinearLayout(c);
        keepRow.setOrientation(LinearLayout.HORIZONTAL);
        keepRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView kl = new TextView(c);
        kl.setText("تبقى الصور:");
        kl.setTextSize(13.5f);
        kl.setTextColor(cTabText);
        kl.setPadding(0, 0, 0, 0);
        keepRow.addView(kl, new LinearLayout.LayoutParams(-2, -2));
        String keep = PicShelf.keepOf(host.src().s(Prefs.PIC_KEEP, PicShelf.DEFAULT_KEEP));
        for (String[] k : PicShelf.KEEPS) {
            TextView o = chip(k[1], k[0].equals(keep));
            o.setPadding(dp(12), dp(5), dp(12), dp(5));
            final String v = k[0];
            o.setContentDescription("تبقى الصور " + k[1]);
            o.setOnClickListener(x -> {
                try { Prefs.get(c).edit().putString(Prefs.PIC_KEEP, v).apply(); } catch (Throwable ignored) { }
                loadShots();
                rebuild();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginStart(dp(6));
            keepRow.addView(o, lp);
            keepOpts.add(new Object[]{o, v});
        }
        page.addView(keepRow, new LinearLayout.LayoutParams(-1, -2));
        if (screensOn() && !Screens.allowed(c)) {
            View pr = permissionRow();
            ((LinearLayout.LayoutParams) pr.getLayoutParams()).topMargin = dp(8);
            page.addView(pr);
        }
        List<Pics.Pic> l = shelf.pics;
        if (l.isEmpty()) {
            TextView e = new TextView(c);
            String kn = "ساعة";
            for (String[] k : PicShelf.KEEPS) if (k[0].equals(keep)) kn = k[1];
            e.setText(shotsLoaded ? "لا توجد صور\nتظهر هنا لقطات الشاشة والصور التي تنسخها، وتبقى " + kn + " ما لم تثبّتها" : "");
            e.setTextColor(cTabText);
            e.setTextSize(15);
            e.setGravity(Gravity.CENTER);
            e.setLineSpacing(0, 1.25f);
            e.setPadding(dp(16), dp(26), dp(16), dp(16));
            page.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }
        int cols = 3, gap = dp(8);
        int panelW = root.getWidth() > 0 ? root.getWidth() : c.getResources().getDisplayMetrics().widthPixels;
        int tw = Math.max(dp(60), (panelW - dp(20) - gap * (cols - 1)) / cols), th = Math.round(tw * 1.45f);
        LinearLayout line = null;
        for (int i = 0; i < l.size(); i++) {
            if (i % cols == 0) {
                line = new LinearLayout(c);
                line.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
                ll.topMargin = dp(8);
                page.addView(line, ll);
            }
            line.addView(picTile(l.get(i), tw, th), tileLp(tw, i % cols == cols - 1 ? 0 : gap));
        }
        list.addView(page, new LinearLayout.LayoutParams(-1, -2));
        host.restyle(root);
        scroll.post(() -> scroll.scrollTo(0, 0));
        host.changed();
    }

    private LinearLayout.LayoutParams tileLp(int tw, int endGap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tw, -2);
        lp.setMarginEnd(endGap);
        return lp;
    }

    private View picTile(Pics.Pic p, int tw, int th) {
        LinearLayout cell = new LinearLayout(c);
        cell.setOrientation(LinearLayout.VERTICAL);
        FrameLayout box = new FrameLayout(c);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setClipToOutline(true);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(col[1]);
        g.setStroke(Math.max(1, dp(0.8f)), sub() & 0x33FFFFFF);
        iv.setBackground(g);
        iv.setContentDescription(p.isShot() ? "لقطة شاشة" : "صورة منسوخة");
        // the tile's own size (its pixels), never the bar's small chip picture blown up
        Pics.tileThumb(c, p, tw, bm -> { if (bm != null) iv.setImageBitmap(bm); });
        iv.setOnClickListener(v -> sendPic(p));
        box.addView(iv, new FrameLayout.LayoutParams(-1, th));
        boolean pin = Pics.pinned(c, p.id);
        ImageView pb = iconButton(pin ? ClipIcons.PIN : ClipIcons.PIN_EMPTY, pin ? col[3] : 0xFF000000, pin ? 0 : 45,
                pin ? "ألغِ تثبيت الصورة" : "ثبّت الصورة", v -> { Pics.togglePin(c, p.id); loadShots(); });
        GradientDrawable pg = new GradientDrawable();
        pg.setShape(GradientDrawable.OVAL);
        pg.setColor(0xE6FFFFFF);
        pb.setBackground(pg);
        int ps = dp(34);
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(ps, ps, Gravity.TOP | Gravity.START);
        pl.setMargins(dp(5), dp(5), dp(5), dp(5));
        box.addView(pb, pl);
        cell.addView(box, new LinearLayout.LayoutParams(-1, th));
        TextView t = new TextView(c);
        Long left = shelf.left.get(p.id);
        t.setText(pin ? "مثبّتة" : left == null ? "" : PicShelf.leftText(left));
        t.setTextSize(11.5f);
        t.setTextColor(pin ? col[3] : cTabText);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(3), 0, 0);
        cell.addView(t, new LinearLayout.LayoutParams(-1, -2));
        tiles.add(iv);
        picsShown.add(p);
        picPins.add(new Object[]{pb, p.id, pin, t});
        return cell;
    }

    private void sendPic(Pics.Pic p) {
        Pics.file(c, p, f -> {
            if (!shown) return;
            boolean ok = false;
            if (f != null) try { ok = host.editor().commitImage(f, p.mime); } catch (Throwable ignored) { }
            if (!ok) flash(f == null ? "تعذّرت قراءة الصورة" : MSG_NO_IMAGES);
            else {
                Pics.markUsed(c, p);
                flash("أُرسلت الصورة ✓");
                loadShots();
            }
        });
    }

    private View shotStrip(Screens.Shot only) {
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.setOnScrollChangeListener((v, x, y, ox, oy) -> scheduleChanged());
        LinearLayout strip = new LinearLayout(c);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        int th = dp(84), tw = dp(56);
        for (Screens.Shot s : java.util.Collections.singletonList(only)) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(10));
            g.setColor(col[1]);
            iv.setBackground(g);
            iv.setContentDescription("لقطة شاشة");
            Bitmap b = Screens.cached(s, tw * 2);
            if (b != null) iv.setImageBitmap(b);
            else Screens.thumb(c, s, tw * 2, bm -> { if (bm != null) iv.setImageBitmap(bm); });
            iv.setOnClickListener(v -> sendShot(s));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tw, th);
            lp.setMarginEnd(dp(6));
            strip.addView(iv, lp);
            tiles.add(iv);
        }
        hs.addView(strip, new HorizontalScrollView.LayoutParams(-2, th));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(3), 0, dp(5));
        hs.setLayoutParams(lp);
        return hs;
    }

    // ------------------------------------------------------------------ actions
    private void paste(ClipRules.Item it) {
        try { host.editor().commit(it.text); } catch (Throwable ignored) { }
        ClipStore.onPasted(c, it.id);
        flash("أُلصق ✓");
        host.changed();
    }

    private void sendShot(Screens.Shot s) {
        Screens.file(c, s, f -> {
            if (!shown) return;
            boolean ok = false;
            if (f != null) try { ok = host.editor().commitImage(f, s.mime); } catch (Throwable ignored) { }
            if (!ok) flash(f == null ? "تعذّرت قراءة الصورة" : MSG_NO_IMAGES);
            else {
                Screens.markUsed(c, s);
                flash("أُرسلت الصورة ✓");
                rebuild();
            }
        });
    }

    /** «+ نص جديد»: the keyboard can't type into a field of its own, so the settings open on «الحافظة» with the field ready. */
    private void newPin() {
        try {
            android.content.Intent i = new android.content.Intent().setClassName(c, "ly.emad.midad.app.MainActivity")
                    .putExtra("page", "clipboard").putExtra("pin_new", true)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            c.startActivity(i);
        } catch (Throwable t) { flash("تعذّر فتح الإعدادات"); }
    }

    private void toggleActions(String id) {
        openActions = id.equals(openActions) ? null : id;
        rebuild();
    }

    private void movePinned(ClipRules.Item it, int dir) {
        List<String> ids = new ArrayList<>();
        for (ClipRules.Item x : view.pinned) ids.add(x.id);
        int i = ids.indexOf(it.id), j = i + dir;
        if (i < 0 || j < 0 || j >= ids.size()) return;
        ids.remove(i);
        ids.add(j, it.id);
        ClipStore.orderPinned(c, ids);
    }

    private final Runnable clearMsg = () -> { message = null; ClipPanel.this.msg.setText(""); ClipPanel.this.msg.setVisibility(View.GONE); ClipPanel.this.host.changed(); };

    private void flash(String s) {
        message = s;
        msg.setText(s);
        msg.setVisibility(View.VISIBLE);
        h.removeCallbacks(clearMsg);
        h.postDelayed(clearMsg, 2500);
        host.changed();
    }

    private final Runnable changedTask = () -> { if (shown) ClipPanel.this.host.changed(); };

    private void scheduleChanged() {
        h.removeCallbacks(changedTask);
        h.postDelayed(changedTask, 120);
    }

    // ------------------------------------------------------------------ drag to reorder (pinned)
    /** Moves a pinned row: hold it (the long-press time), then slide it up or down; a tap still pastes, ⋮ still opens its
     *  chips. The views are not re-parented while the finger is down (that would cancel the touch): the dragged row follows the
     *  finger and its neighbours slide out of the way; on release the new order is saved. */
    private final class Drag implements View.OnTouchListener {
        private final View row, card;
        private float startRaw, downX, downY;
        private int startScroll, from = -1, to = -1;
        private boolean dragging, gone;
        private final List<int[]> spans = new ArrayList<>();   // {top, bottom} of each pinned row at the start
        private final Runnable begin = this::begin;

        Drag(View row, View card) { this.row = row; this.card = card; }

        private void begin() {
            if (pinnedBox == null || gone) return;
            from = to = pinnedBox.indexOfChild(row);
            if (from < 0) return;
            dragging = true;
            startScroll = scroll.getScrollY();
            spans.clear();
            for (int i = 0; i < pinnedBox.getChildCount(); i++) {
                View ch = pinnedBox.getChildAt(i);
                spans.add(new int[]{ch.getTop(), ch.getBottom()});
            }
            scroll.requestDisallowInterceptTouchEvent(true);
            card.setPressed(false);
            card.cancelLongPress();
            row.setElevation(dp(8));
            row.setScaleX(1.02f);
            row.setScaleY(1.02f);
            card.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        }

        @Override public boolean onTouch(View v, MotionEvent e) {
            if (pinnedBox == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = false;
                    gone = false;
                    startRaw = e.getRawY();
                    downX = e.getRawX();
                    downY = e.getRawY();
                    h.postDelayed(begin, android.view.ViewConfiguration.getLongPressTimeout());
                    return false;            // the card still gets its tap and its ripple
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) {
                        float slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
                        if (Math.abs(e.getRawX() - downX) > slop || Math.abs(e.getRawY() - downY) > slop) {
                            gone = true;      // a scroll, not a hold
                            h.removeCallbacks(begin);
                        }
                        return false;
                    }
                    autoScroll(e.getRawY());
                    move(e.getRawY());
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(begin);
                    if (!dragging) return false;
                    dragging = false;
                    scroll.requestDisallowInterceptTouchEvent(false);
                    card.setPressed(false);
                    finish(e.getActionMasked() == MotionEvent.ACTION_UP);
                    return true;             // no tap after a move
                default:
                    return dragging;
            }
        }

        private void autoScroll(float raw) {
            int[] loc = new int[2];
            scroll.getLocationOnScreen(loc);
            int edge = dp(28), step = dp(10);
            if (raw < loc[1] + edge) scroll.scrollBy(0, -step);
            else if (raw > loc[1] + scroll.getHeight() - edge) scroll.scrollBy(0, step);
        }

        private void move(float raw) {
            if (from < 0 || from >= spans.size()) return;
            int n = spans.size();
            float dy = raw - startRaw + (scroll.getScrollY() - startScroll);
            int[] me = spans.get(from);
            float minDy = spans.get(0)[0] - me[0], maxDy = spans.get(n - 1)[1] - me[1];
            dy = Math.max(minDy, Math.min(maxDy, dy));
            row.setTranslationY(dy);
            float center = (me[0] + me[1]) / 2f + dy;
            float[] centers = new float[n];
            for (int i = 0; i < n; i++) centers[i] = (spans.get(i)[0] + spans.get(i)[1]) / 2f;
            to = ClipRules.dragTarget(centers, from, center);
            int shift = me[1] - me[0];               // the row's height (its line under it included)
            for (int i = 0; i < n; i++) {
                if (i == from) continue;
                View ch = pinnedBox.getChildAt(i);
                float want = 0;
                if (from < to && i > from && i <= to) want = -shift;
                if (to < from && i >= to && i < from) want = shift;
                if (ch.getTranslationY() != want) ch.animate().translationY(want).setDuration(120).start();
            }
        }

        private void finish(boolean save) {
            row.setElevation(0);
            row.setScaleX(1f);
            row.setScaleY(1f);
            for (int i = 0; i < pinnedBox.getChildCount(); i++) {
                View ch = pinnedBox.getChildAt(i);
                ch.animate().cancel();
                ch.setTranslationY(0);
            }
            if (save && to != from && from >= 0 && to >= 0 && from < view.pinned.size() && to < view.pinned.size()) {
                List<String> ids = new ArrayList<>();
                for (ClipRules.Item x : view.pinned) ids.add(x.id);
                String id = ids.remove(from);
                ids.add(to, id);
                ClipStore.orderPinned(c, ids);
            }
            from = to = -1;
        }
    }

    // ------------------------------------------------------------------ test lines (SPEC: clip / clip_img; plus controls)
    /** state.tsv lines while the clipboard is open. Only what is visible inside the panel is listed (centres in screen pixels):
     *  {@code clip <i> <cx> <cy> <pinned 0|1> <latest 0|1> <text>}, {@code clip_img <i> <cx> <cy>}, and for the controls
     *  {@code clip_back}, {@code clip_handle <i>}, {@code clip_menu <i>}, {@code clip_act <pin|unpin|up|down|delete>},
     *  {@code clip_perm}, {@code clip_msg <text>}, {@code clip_count <latest> <pinned> <rest> <images>}. */
    public void stateLines(StringBuilder sb) {
        Rect vis = new Rect();
        int[] loc = new int[2];
        scroll.getLocationOnScreen(loc);
        vis.set(loc[0], loc[1], loc[0] + scroll.getWidth(), loc[1] + scroll.getHeight());
        if (view != null)
            sb.append("clip_count ").append(view.latest == null ? 0 : 1).append(' ').append(view.pinned.size()).append(' ')
                    .append(view.rest.size()).append(' ').append(tiles.size()).append('\n');
        sb.append("clip_shots_found ").append(shots.size()).append('\n');
        sb.append("clip_top ").append(aboveTop.getChildCount() > 0 ? 1 : 0).append('\n');
        int[] ck = center(latestClock, null);
        if (ck != null) sb.append("clip_clock ").append(ck[0]).append(' ').append(ck[1]).append('\n');
        sb.append("clip_heads 0\n");   // 3.1.4: no «آخر نسخ» / «المثبّتة» / «المنسوخ» headings
        int[] ad = center(addPin, null);
        if (ad != null) sb.append("clip_add ").append(ad[0]).append(' ').append(ad[1]).append('\n');
        int[] p = center(back, null);
        if (p != null) sb.append("clip_back ").append(p[0]).append(' ').append(p[1]).append('\n');
        for (Object[] r : rows) {
            ClipRules.Item it = (ClipRules.Item) r[1];
            boolean onTop = false;
            for (android.view.ViewParent vp = ((View) r[0]).getParent(); vp != null; vp = vp.getParent()) if (vp == aboveTop) { onTop = true; break; }
            p = center((View) r[0], onTop ? null : vis);
            if (p == null) continue;
            sb.append("clip ").append(indexOf(it)).append(' ').append(p[0]).append(' ').append(p[1]).append(' ')
                    .append(it.pinned ? 1 : 0).append(' ').append((Boolean) r[2] ? 1 : 0).append(' ')
                    .append(clean(it.text)).append('\n');
        }
        Rect hvis = new Rect(vis);
        for (int i = 0; i < tiles.size(); i++) {
            p = center(tiles.get(i), hvis);
            if (p != null) sb.append("clip_img ").append(i).append(' ').append(p[0]).append(' ').append(p[1]).append('\n');
        }
        for (Object[] r : handles) {
            p = center((View) r[0], vis);
            if (p != null) sb.append("clip_handle ").append(r[1]).append(' ').append(p[0]).append(' ').append(p[1]).append('\n');
        }
        for (Object[] r : menus) {
            p = center((View) r[0], vis);
            if (p != null) sb.append("clip_menu ").append(r[1]).append(' ').append(p[0]).append(' ').append(p[1]).append('\n');
        }
        for (Object[] r : acts) {
            p = center((View) r[0], vis);
            if (p != null) sb.append("clip_act ").append(r[1]).append(' ').append(p[0]).append(' ').append(p[1]).append('\n');
        }
        if ("pics".equals(tab)) {
            sb.append("pic_count ").append(picsShown.size()).append(' ').append(shotsLoaded ? 1 : 0).append('\n');
            sb.append("pic_keep ").append(PicShelf.keepOf(host.src().s(Prefs.PIC_KEEP, PicShelf.DEFAULT_KEEP))).append('\n');
            for (int i = 0; i < picPins.size(); i++) {
                Object[] r = picPins.get(i);
                int[] tp = center(tiles.get(i), vis), pp = center((View) r[0], vis);
                if (tp == null) continue;
                Rect tr = new Rect();
                tiles.get(i).getGlobalVisibleRect(tr);
                sb.append("pic_tile ").append(i).append(' ').append(tp[0]).append(' ').append(tp[1]).append(' ')
                        .append((Boolean) r[2] ? 1 : 0).append(' ').append(r[1]).append(' ').append(tr.left).append(' ').append(tr.right)
                        .append(' ').append(clean(((TextView) r[3]).getText().toString())).append('\n');
                if (pp != null) sb.append("pic_pin ").append(i).append(' ').append(pp[0]).append(' ').append(pp[1]).append('\n');
                android.graphics.drawable.Drawable dr = tiles.get(i) instanceof ImageView ? ((ImageView) tiles.get(i)).getDrawable() : null;
                sb.append("pic_px ").append(i).append(' ').append(dr == null ? 0 : dr.getIntrinsicWidth()).append(' ')
                        .append(tiles.get(i).getWidth()).append('\n');
            }
            for (Object[] o : keepOpts) {
                int[] kp = center((View) o[0], null);
                if (kp != null) sb.append("pic_keep_opt ").append(o[1]).append(' ').append(kp[0]).append(' ').append(kp[1]).append('\n');
            }
        }
        if (permRow != null) {
            p = center(permRow, vis);
            if (p != null) sb.append("clip_perm ").append(p[0]).append(' ').append(p[1]).append('\n');
        }
        if (message != null) sb.append("clip_msg ").append(clean(message)).append('\n');
        sb.append("clip_tab_on ").append(tab).append('\n');
        if (!lastSwipe.isEmpty()) sb.append("clip_swipe ").append(lastSwipe).append('\n');
        if (!swipeDbg.isEmpty()) sb.append("clip_swipe_dbg ").append(swipeDbg).append('\n');
        sb.append("clip_page_x ").append(Math.round(scroll.getTranslationX())).append('\n');
        if (locked()) sb.append("clip_locked 1\n");
        if (merging) {
            sb.append("merge ").append(merge.count()).append('\n');
            for (Object[] m : mergeViews) {
                p = center((View) m[0], null);
                if (p != null) sb.append("merge_btn ").append(m[1]).append(' ').append(p[0]).append(' ').append(p[1]).append('\n');
            }
        }
        for (Object[] t : tabViews) {
            p = center((View) t[0], null);
            if (p != null) sb.append("clip_tab ").append(t[1]).append(' ').append(p[0]).append(' ').append(p[1]).append('\n');
        }
        for (Object[] t : tools) {
            p = center((View) t[0], null);
            if (p != null) sb.append("clip_tool ").append(t[1]).append(' ').append(p[0]).append(' ').append(p[1]).append('\n');
        }
        for (int i = 0; i < lines.size(); i++) {
            p = center((View) lines.get(i)[0], vis);
            if (p != null) sb.append("clip_line ").append(i).append(' ').append(p[0]).append(' ').append(p[1]).append(' ')
                    .append(clean((String) lines.get(i)[1])).append('\n');
        }
        p = center(unlockBtn, null);
        if (p != null) sb.append("clip_unlock ").append(p[0]).append(' ').append(p[1]).append('\n');
    }

    private int indexOf(ClipRules.Item it) {
        for (Object[] r : rows) if (r[1] == it) return rows.indexOf(r);
        return -1;
    }

    /** Screen centre of v, or null when it is not laid out or (with clip) its centre is outside clip. */
    private static int[] center(View v, Rect clip) {
        if (v == null || v.getWidth() <= 0 || !v.isShown()) return null;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        int cx = loc[0] + v.getWidth() / 2, cy = loc[1] + v.getHeight() / 2;
        if (clip != null && !clip.contains(cx, cy)) return null;
        return new int[]{cx, cy};
    }

    static String clean(String s) {
        if (s == null) return "";
        String t = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
        return t.length() > 200 ? t.substring(0, 200) : t;
    }

    // ------------------------------------------------------------------ helpers
    private int dp(float v) { return Math.round(v * d); }

    private int sub() { return (col[2] & 0x00FFFFFF) | 0x99000000; }

    static String ago(long t) {
        long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
        if (s < 60) return "الآن";
        long m = s / 60;
        if (m < 60) return "منذ " + m + " د";
        long hrs = m / 60;
        if (hrs < 24) return "منذ " + hrs + " س";
        long days = hrs / 24;
        return days == 1 ? "منذ يوم" : days == 2 ? "منذ يومين" : "منذ " + days + " أيام";
    }
}
