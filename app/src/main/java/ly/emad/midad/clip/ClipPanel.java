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

    private static final String MSG_NO_IMAGES = "الخانة هذي ما تقبلش صور";
    private static final String MSG_PERM = "اسمح بالصور باش تبان لقطات الشاشة";

    private final PanelHost host;
    private final Context c;
    private final int[] col;
    private final float d;
    private final Handler h = new Handler(Looper.getMainLooper());

    private final LinearLayout root;
    private final TextView msg, back;
    /** The tab on show (3.1.1, Keyboard Pro's tabs): clip | phrases | deco | love. */
    private String tab = "clip";
    private final List<Object[]> tabViews = new ArrayList<>();   // {TextView, String id}
    private final List<Object[]> tools = new ArrayList<>();      // {View, String name}
    private final List<Object[]> lines = new ArrayList<>();      // {View, String text} rows of the other tabs
    private View unlockBtn;
    private TextView lockBtn;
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

    // drag
    private LinearLayout pinnedBox;
    private LinearLayout aboveTop;
    private View addPin;
    private final List<ClipRules.Item> pinnedShown = new ArrayList<>();

    public ClipPanel(PanelHost host) {
        this.host = host;
        this.c = host.ctx();
        this.col = host.colors();
        this.d = c.getResources().getDisplayMetrics().density;

        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(col[0]);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        aboveTop = new LinearLayout(c);
        aboveTop.setOrientation(LinearLayout.VERTICAL);
        aboveTop.setPadding(dp(8), dp(4), dp(8), 0);
        root.addView(aboveTop, new LinearLayout.LayoutParams(-1, -2));

        // tabs on top, like Keyboard Pro: الحافظة / الجمل المستخدمة / جمل مزخرفة / حب
        HorizontalScrollView tabsScroll = new HorizontalScrollView(c);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        tabsScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout tabs = new LinearLayout(c);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(6), dp(6), dp(6), dp(2));
        String[][] T = {{"clip", "الحافظة"}, {"phrases", "الجمل المستخدمة"}, {ClipTabs.DECO, "جمل مزخرفة 🔥"}, {ClipTabs.LOVE, "حب ❤️"}};
        for (String[] t : T) {
            TextView tv = chip(t[1], false);
            tv.setTextSize(13.5f);
            final String id = t[0];
            tv.setOnClickListener(v -> { if (!id.equals(tab)) { tab = id; openActions = null; paintTabs(); rebuild(); } });
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
            tl.setMarginEnd(dp(6));
            tabs.addView(tv, tl);
            tabViews.add(new Object[]{tv, id});
        }
        tabsScroll.addView(tabs, new HorizontalScrollView.LayoutParams(-2, -2));
        root.addView(tabsScroll, new LinearLayout.LayoutParams(-1, -2));
        msg = new TextView(c);
        msg.setTextSize(13);
        msg.setTextColor(col[3]);
        msg.setSingleLine(true);
        msg.setEllipsize(TextUtils.TruncateAt.END);
        msg.setPadding(dp(10), dp(2), dp(10), 0);
        msg.setGravity(Gravity.CENTER);
        msg.setVisibility(View.GONE);
        root.addView(msg, new LinearLayout.LayoutParams(-1, -2));
        back = chip("أبج", true);
        scroll = new ScrollView(c);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(8), 0, dp(8), dp(8));
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> scheduleChanged());

        // bottom bar: «أبج» at the reading start, then ＋ 🔒 ⚙ 🗑 (Keyboard Pro's bar)
        LinearLayout bottom = new LinearLayout(c);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(dp(6), dp(2), dp(6), dp(4));
        back.setTextSize(15);
        back.setPadding(dp(18), dp(6), dp(18), dp(6));
        back.setContentDescription("رجوع للحروف");
        back.setOnClickListener(v -> host.close());
        bottom.addView(back, new LinearLayout.LayoutParams(-2, dp(38)));
        bottom.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView add = tool("＋", "add", "زيد", v -> onAdd());
        addPin = add;
        lockBtn = tool("🔒", "lock", "قفل الحافظة", v -> toggleLock());
        tool("⚙", "settings", "إعدادات الحافظة", v -> openSettings(null));
        tool("🗑", "trash", "امسح المنسوخ", v -> trash());
        for (Object[] t : tools) bottom.addView((View) t[0], new LinearLayout.LayoutParams(dp(46), dp(38)));
        root.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        paintTabs();
    }

    private TextView tool(String icon, String name, String desc, View.OnClickListener l) {
        TextView t = new TextView(c);
        t.setText(icon);
        t.setTextSize(18);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(col[2]);
        t.setContentDescription(desc);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(0x00000000);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000 | (col[3] & 0xFFFFFF)), g, null));
        t.setClickable(true);
        t.setSoundEffectsEnabled(false);
        t.setOnClickListener(l);
        tools.add(new Object[]{t, name});
        return t;
    }

    private void paintTabs() {
        for (Object[] t : tabViews) styleChip((TextView) t[0], t[1].equals(tab));
        if (lockBtn != null) lockBtn.setAlpha(lockOn() ? 1f : 0.45f);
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
        } catch (Throwable t) { flash("ما قدرتش نفتح الإعدادات"); }
    }

    /** 🔒 on / off. Turning it off needs the phone's lock first when it is locked. */
    private void toggleLock() {
        if (!lockOn()) {
            Prefs.put(c, Prefs.CLIP_LOCK, true);
            ClipTabs.unlocked();   // stays open now; locks when he leaves the field
            flash("الحافظة تتقفل لما تطلع من الخانة 🔒");
        } else if (ClipTabs.isOpen()) {
            Prefs.put(c, Prefs.CLIP_LOCK, false);
            flash("القفل طفى");
        } else unlock();
        paintTabs();
        rebuild();
    }

    private void unlock() {
        try {
            c.startActivity(new android.content.Intent().setClassName(c, "ly.emad.midad.app.UnlockActivity")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Throwable t) { flash("ما قدرتش نفتح القفل"); }
    }

    /** 🗑: asks once (a second tap within 3 s), then every copy goes and the pinned stay. */
    private void trash() {
        if (!"clip".equals(tab)) { flash("المسح للحافظة بس، وكل جملة تتمسح من ⋮ متاعها"); return; }
        long now = android.os.SystemClock.uptimeMillis();
        if (now - trashArmed > 3000) { trashArmed = now; flash("اضغط 🗑 مرة ثانية باش يتمسح المنسوخ، والمثبّت يقعد"); return; }
        trashArmed = 0;
        ClipStore.clearUnpinned(c);
        flash("تمسح المنسوخ، والمثبّت قعد ✓");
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
        tab = "clip";
        trashArmed = 0;
        paintTabs();
        ClipStore.addListener(this);
        shotsLoaded = false;
        shots = new ArrayList<>();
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

    private void loadShots() {
        if (!screensOn() || !Screens.allowed(c)) { shotsLoaded = true; return; }
        Screens.recent(c, ClipStore.keep(host.src()), l -> {
            if (!shown) return;
            shots = l;
            shotsLoaded = true;
            rebuild();
        });
    }

    // ------------------------------------------------------------------ building
    private void rebuild() {
        lines.clear();
        unlockBtn = null;
        if (locked() || !"clip".equals(tab)) { rebuildOther(); return; }
        int y0 = scroll.getScrollY();
        openWrap = null;
        String topBefore = view == null || view.latest == null ? null : view.latest.id;
        view = ClipStore.view(c, host.src());
        String topNow = view.latest == null ? null : view.latest.id;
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
        pinnedBox = null;
        pinnedShown.clear();
        int idx = 0;

        aboveTop.removeAllViews();
        boolean latestTop = host.src().b(Prefs.CLIP_LAST_TOP, false);
        if (view.latest != null) {
            // his option «آخر نسخ فوق التبويبات»: the card sits above the panel's top bar (it does not scroll away)
            LinearLayout where = latestTop ? aboveTop : list;
            where.addView(header("آخر نسخ"));
            where.addView(row(view.latest, idx++, true, false));
        }
        aboveTop.setVisibility(aboveTop.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        if (!view.pinned.isEmpty()) {
            // «المثبّتة» (his words: «تثبيت نصوص سوا بادخال مني او المنسوخة»); ＋ under the list adds a new one
            list.addView(header("المثبّتة"));
            pinnedBox = new LinearLayout(c);
            pinnedBox.setOrientation(LinearLayout.VERTICAL);
            pinnedBox.setClipChildren(false);
            for (ClipRules.Item it : view.pinned) {
                pinnedShown.add(it);
                pinnedBox.addView(row(it, idx++, false, true));
            }
            list.addView(pinnedBox, new LinearLayout.LayoutParams(-1, -2));
        }
        boolean wantShots = screensOn();
        boolean permOk = Screens.allowed(c);
        Screens.Shot newest = shots.isEmpty() ? null : shots.get(0);
        // only the latest screenshot, and gone once he used it (his words: «تعرض اخر صورة ملتقطة فقط» and
        // «صورة منسوخة مجرد مانستعملها تختفي من القايمة المنسوخة مؤخرا»)
        if (newest != null && Screens.used(c, newest)) newest = null;
        boolean hasShots = wantShots && permOk && newest != null;
        final Screens.Shot shotShown = newest;
        if (!view.rest.isEmpty() || hasShots || (wantShots && !permOk)) list.addView(header("المنسوخ"));
        if (wantShots && !permOk) list.addView(permissionRow());
        if (hasShots) list.addView(shotStrip(shotShown));
        for (ClipRules.Item it : view.rest) list.addView(row(it, idx++, false, false));

        if (idx == 0 && !hasShots) {
            TextView e = new TextView(c);
            e.setText("الحافظة فاضية\nانسخ أي نص ويطلع هني");
            e.setTextColor(sub());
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

    /** One copied text: [≡] text [📌] [⋮], and its action chips under it when open. */
    private View row(ClipRules.Item it, int index, boolean latest, boolean pinned) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, -2);
        wl.setMargins(0, dp(2), 0, dp(2));
        wrap.setLayoutParams(wl);

        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(dp(42));
        card.setPadding(dp(pinned ? 2 : 8), dp(2), dp(2), dp(2));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(col[1]);
        if (latest) g.setStroke(dp(2), col[3]);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000 | (col[3] & 0xFFFFFF)), g, null));
        card.setElevation(dp(1));

        if (pinned) {
            TextView hd = new TextView(c);
            hd.setText("≡");
            hd.setTextSize(22);
            hd.setTextColor(sub());
            hd.setGravity(Gravity.CENTER);
            hd.setContentDescription("اسحب باش ترتّب");
            card.addView(hd, new LinearLayout.LayoutParams(dp(40), dp(40)));
            hd.setOnTouchListener(new Drag(wrap));
            handles.add(new Object[]{hd, index});
        }

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(c);
        String shown = it.text.length() > 400 ? it.text.substring(0, 400) : it.text;
        t.setText(shown.replace('\n', ' ').trim());
        t.setTextSize(15.5f);
        t.setTextColor(col[2]);
        // one line in the middle of the row, like Keyboard Pro
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setGravity(Gravity.CENTER);
        texts.addView(t, new LinearLayout.LayoutParams(-1, -2));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView pin = new TextView(c);
        pin.setText("📌");
        pin.setTextSize(16);
        pin.setGravity(Gravity.CENTER);
        pin.setAlpha(it.pinned ? 1f : 0.3f);
        pin.setContentDescription(it.pinned ? "فك التثبيت" : "ثبّت");
        pin.setOnClickListener(v -> { openActions = null; toTop = true; ClipStore.pin(c, it.id, !it.pinned); });
        card.addView(pin, new LinearLayout.LayoutParams(dp(36), dp(40)));

        TextView more = new TextView(c);
        more.setText("⋮");
        more.setTextSize(20);
        more.setTextColor(sub());
        more.setGravity(Gravity.CENTER);
        more.setContentDescription("خيارات");
        more.setOnClickListener(v -> toggleActions(it.id));
        card.addView(more, new LinearLayout.LayoutParams(dp(40), dp(40)));
        menus.add(new Object[]{more, index});

        card.setOnClickListener(v -> paste(it));
        card.setOnLongClickListener(v -> { toggleActions(it.id); return true; });
        wrap.addView(card, new LinearLayout.LayoutParams(-1, -2));

        if (it.id.equals(openActions)) { wrap.addView(actions(it, pinned)); openWrap = wrap; }
        rows.add(new Object[]{card, it, latest});
        return wrap;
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
            if (i > 0) addAct(a, "طلّع فوق", "up", false, () -> movePinned(it, -1));
            if (i < view.pinned.size() - 1) addAct(a, "نزّل تحت", "down", false, () -> movePinned(it, 1));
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
            e.setText("🔒\nالحافظة مقفولة");
            e.setTextColor(col[2]);
            e.setTextSize(16);
            e.setGravity(Gravity.CENTER);
            e.setLineSpacing(0, 1.2f);
            e.setPadding(dp(16), dp(18), dp(16), dp(10));
            list.addView(e, new LinearLayout.LayoutParams(-1, -2));
            TextView open = chip("افتح ببصمتك ولا قفل تليفونك", true);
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
            e.setText("phrases".equals(tab) ? "ما فيش اختصارات\nزيدهم بـ＋ من الإعدادات" : "فاضية\nزيد جملك بـ＋");
            e.setTextColor(sub());
            e.setTextSize(15);
            e.setGravity(Gravity.CENTER);
            e.setLineSpacing(0, 1.2f);
            e.setPadding(dp(16), dp(28), dp(16), dp(16));
            list.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }
        scroll.post(() -> scroll.scrollTo(0, 0));
        host.changed();
    }

    /** A sentence of the other tabs: tap = type it; ⋮ = remove (his own tabs). */
    private View line(String text, String key) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(dp(46));
        card.setPadding(dp(8), dp(4), dp(2), dp(4));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(col[1]);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000 | (col[3] & 0xFFFFFF)), g, null));
        TextView t = new TextView(c);
        t.setText(text.replace('\n', ' '));
        t.setTextSize(15.5f);
        t.setTextColor(col[2]);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        card.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (key != null && !key.isEmpty()) {
            TextView k = new TextView(c);
            k.setText(key);
            k.setTextSize(12);
            k.setTextColor(sub());
            k.setPadding(dp(6), 0, dp(10), 0);
            card.addView(k, new LinearLayout.LayoutParams(-2, -2));
        } else if (!"phrases".equals(tab)) {
            TextView del = new TextView(c);
            del.setText("✕");
            del.setTextSize(15);
            del.setTextColor(sub());
            del.setGravity(Gravity.CENTER);
            del.setContentDescription("احذف الجملة");
            del.setOnClickListener(v -> { ClipTabs.remove(c, tab, text); rebuildOther(); });
            card.addView(del, new LinearLayout.LayoutParams(dp(40), dp(40)));
        }
        card.setOnClickListener(v -> {
            try { host.editor().commit(text); } catch (Throwable ignored) { }
            flash("تكتبت ✓");
            host.changed();
        });
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, -2);
        wl.setMargins(0, dp(3), 0, dp(3));
        card.setLayoutParams(wl);
        lines.add(new Object[]{card, text});
        return card;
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
            Bitmap b = Screens.cached(s);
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
        flash("تلصّق ✓");
        host.changed();
    }

    private void sendShot(Screens.Shot s) {
        Screens.file(c, s, f -> {
            if (!shown) return;
            boolean ok = false;
            if (f != null) try { ok = host.editor().commitImage(f, s.mime); } catch (Throwable ignored) { }
            if (!ok) flash(f == null ? "ما قدرناش نقروا الصورة" : MSG_NO_IMAGES);
            else {
                Screens.markUsed(c, s);
                flash("تبعتت الصورة ✓");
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
        } catch (Throwable t) { flash("ما قدرناش نفتحوا الإعدادات"); }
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
    /** Drags a pinned row by its ≡ handle. The views are not re-parented while the finger is down (that would cancel the touch):
     *  the dragged row follows the finger and its neighbours slide out of the way; on release the new order is saved. */
    private final class Drag implements View.OnTouchListener {
        private final View row;
        private float startRaw;
        private int startScroll, from, to;
        private final List<int[]> spans = new ArrayList<>();   // {top, bottom} of each pinned row at the start

        Drag(View row) { this.row = row; }

        @Override public boolean onTouch(View v, MotionEvent e) {
            if (pinnedBox == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    from = to = pinnedBox.indexOfChild(row);
                    if (from < 0) return false;
                    startRaw = e.getRawY();
                    startScroll = scroll.getScrollY();
                    spans.clear();
                    for (int i = 0; i < pinnedBox.getChildCount(); i++) {
                        View ch = pinnedBox.getChildAt(i);
                        spans.add(new int[]{ch.getTop(), ch.getBottom()});
                    }
                    scroll.requestDisallowInterceptTouchEvent(true);
                    row.setElevation(dp(8));
                    row.setScaleX(1.02f);
                    row.setScaleY(1.02f);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    autoScroll(e.getRawY());
                    move(e.getRawY());
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    scroll.requestDisallowInterceptTouchEvent(false);
                    finish(e.getActionMasked() == MotionEvent.ACTION_UP);
                    return true;
                default:
                    return true;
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
            int shift = me[1] - me[0] + dp(6);       // row height + its margins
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
        if (permRow != null) {
            p = center(permRow, vis);
            if (p != null) sb.append("clip_perm ").append(p[0]).append(' ').append(p[1]).append('\n');
        }
        if (message != null) sb.append("clip_msg ").append(clean(message)).append('\n');
        sb.append("clip_tab_on ").append(tab).append('\n');
        if (locked()) sb.append("clip_locked 1\n");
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
        if (s < 60) return "توّا";
        long m = s / 60;
        if (m < 60) return "قبل " + m + " د";
        long hrs = m / 60;
        if (hrs < 24) return "قبل " + hrs + " س";
        long days = hrs / 24;
        return days == 1 ? "قبل يوم" : days == 2 ? "قبل يومين" : "قبل " + days + " أيام";
    }
}
