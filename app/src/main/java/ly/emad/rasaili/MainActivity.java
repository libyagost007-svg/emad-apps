package ly.emad.rasaili;

import android.Manifest;
import android.app.Activity;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.provider.Telephony;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** قائمة المحادثات: نفس شاشة رسائل سامسونق (عنوان كبير يطوى، تبويبات، صفوف، زر محادثة جديدة). */
public class MainActivity extends Activity {
    static final String REFRESH = "ly.emad.rasaili.REFRESH";
    private static final int REQ_ROLE = 1, REQ_PERMS = 2;

    private ListView list;
    private SwipeFrame swipe;
    private final List<String> tabOrder = new ArrayList<>();
    private final List<List<View>> tabViews = new ArrayList<>();
    private final View[] indicators = new View[2];
    private float dragX;
    private android.animation.ValueAnimator settleAnim;
    private LinearLayout header, overlay, headerTabs, overlayTabs, extras;
    private View titleBlock;
    private TextView bigTitle, smallTitle, pill;
    private Icons up;
    private final List<Sms.Thread> all = new ArrayList<>();
    private final List<Sms.Thread> shown = new ArrayList<>();
    private String tab = "inbox";
    private boolean unreadOnly;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver refresh = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { load(); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this, Ui.BG);
        Notify.channels(this);
        Receivers.BG.execute(() -> Tones.upgradeTones(getApplicationContext())); // نغمات النسخ القديمة تتحول لنسخ داخل التطبيق
        Receivers.BG.execute(() -> { try { Lines.scheduleAll(getApplicationContext()); Remind.rescheduleAll(getApplicationContext()); } catch (Exception ignored) { } });
        Services.Maint.schedule(this);
        tab = startTab();
        build();
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(refresh, new IntentFilter(REFRESH), Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(refresh, new IntentFilter(REFRESH));
        setup();
    }

    @Override protected void onDestroy() { super.onDestroy(); try { unregisterReceiver(refresh); } catch (Exception ignored) { } }

    @Override protected void onResume() { super.onResume(); Contacts.clear(); load(); }

    /** آخر تبويب فتحته: يفتح عليه التطبيق لو اخترت «آخر تبويب فتحته» في «ترتيب التبويبات». */
    @Override protected void onPause() { super.onPause(); Prefs.get(this).edit().putString(Tabs.LAST, tab).apply(); }

    @Override protected void onStop() { super.onStop(); if (!isChangingConfigurations()) Lock.unlocked.clear(); }

    // ---------------- البناء ----------------
    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);

        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(true);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(this, 90));

        header = Ui.col(this);
        int screenH = (int) (getResources().getDisplayMetrics().heightPixels / getResources().getDisplayMetrics().density);
        LinearLayout tb = Ui.col(this);
        tb.setGravity(Gravity.CENTER);
        bigTitle = Ui.text(this, "الرسائل", 31, Ui.TEXT, false);
        bigTitle.setGravity(Gravity.CENTER);
        bigTitle.setPadding(Ui.dp(this, 24), 0, Ui.dp(this, 24), 0);
        tb.addView(bigTitle, Ui.lp(Ui.MATCH, Ui.WRAP));
        pill = Ui.text(this, "عرض", 12.5f, Ui.PILL_TEXT, false);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(Ui.round(Ui.PILL, Ui.dp(this, 16)));
        pill.setPadding(Ui.dp(this, 24), Ui.dp(this, 5), Ui.dp(this, 24), Ui.dp(this, 5));
        Ui.ripple(pill, true);
        pill.setOnClickListener(v -> { unreadOnly = !unreadOnly; pill.setText(unreadOnly ? "الكل" : "عرض"); filter(); });
        LinearLayout.LayoutParams pp = Ui.lp(Ui.WRAP, Ui.WRAP);
        pp.topMargin = Ui.dp(this, 12);
        tb.addView(pill, pp);
        tb.setPadding(0, Ui.dp(this, 40), 0, Ui.dp(this, 40));
        titleBlock = tb;
        header.addView(tb, Ui.lp(Ui.MATCH, Ui.dp(this, Math.max(230, (int) (screenH * 0.36f)))));

        header.addView(toolbar(false), Ui.lp(Ui.MATCH, Ui.dp(this, 56)));
        headerTabs = tabsRow();
        header.addView(headerTabs);
        extras = Ui.col(this);
        header.addView(extras);
        list.addHeaderView(header, null, false);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            int i = pos - list.getHeaderViewsCount();
            if (i >= 0 && i < shown.size()) open(shown.get(i));
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            int i = pos - list.getHeaderViewsCount();
            if (i >= 0 && i < shown.size()) threadMenu(v, shown.get(i));
            return true;
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int count, int total) { onScrolled(first); }
        });
        swipe = new SwipeFrame(this);
        swipe.addView(list);
        root.addView(swipe);

        overlay = Ui.col(this);
        overlay.setBackgroundColor(Ui.BG);
        overlay.addView(toolbar(true), Ui.lp(Ui.MATCH, Ui.dp(this, 56)));
        overlayTabs = tabsRow();
        overlay.addView(overlayTabs);
        overlay.setAlpha(0f);
        overlay.setVisibility(View.INVISIBLE);
        root.addView(overlay, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP));

        // زر محادثة جديدة: دائرة بيضاء أسفل اليسار
        Icons fab = new Icons(this, Icons.NEW_CHAT, Ui.ICON);
        fab.setContentDescription("محادثة جديدة");
        int f = Ui.dp(this, 15);
        fab.setPadding(f, f, f, f);
        fab.setBackground(Ui.oval(Ui.dark ? 0xFF2A2A2C : 0xFFFFFFFF));
        fab.setElevation(Ui.dp(this, 5));
        Ui.ripple(fab, false);
        fab.setOnClickListener(v -> startActivity(new Intent(this, ComposeActivity.class)));
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56), Gravity.BOTTOM | Gravity.LEFT);
        fp.setMargins(Ui.dp(this, 18), 0, 0, Ui.dp(this, 26));
        root.addView(fab, fp);

        up = new Icons(this, Icons.UP, Ui.ICON);
        up.setContentDescription("إلى الأعلى");
        int u = Ui.dp(this, 9);
        up.setPadding(u, u, u, u);
        up.setBackground(Ui.oval(Ui.dark ? 0xFF2A2A2C : 0xFFFFFFFF));
        up.setElevation(Ui.dp(this, 3));
        up.setVisibility(View.GONE);
        up.setOnClickListener(v -> list.smoothScrollToPosition(0));
        FrameLayout.LayoutParams upp = new FrameLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        upp.bottomMargin = Ui.dp(this, 34);
        root.addView(up, upp);

        setContentView(root);
    }

    /** شريط الأدوات: الأيقونات على اليسار، والعنوان الصغير على اليمين عند الطي. */
    private View toolbar(boolean withTitle) {
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 6), 0);
        TextView t = Ui.text(this, withTitle ? "الرسائل" : "", 21, Ui.TEXT, false);
        if (withTitle) smallTitle = t;
        bar.addView(t, Ui.lpw(1));
        // قائمة التصفية بنفس ترتيب التبويبات، ومن غير المخفية
        bar.addView(Ui.iconButton(this, Icons.FILTER, "تصفية", v -> {
            List<String> keys = orderedTabs();
            String[] items = new String[keys.size() + 1];
            items[0] = "غير المقروءة فقط";
            for (int i = 0; i < keys.size(); i++) items[i + 1] = Tabs.INBOX.equals(keys.get(i)) ? "الكل" : Tabs.name(keys.get(i));
            Ui.popup(v, items, i -> {
                unreadOnly = i == 0;
                if (i >= 1) tab = keys.get(i - 1);
                refreshTabs(); filter();
            });
        }));
        bar.addView(Ui.iconButton(this, Icons.SEARCH, "بحث", v -> startActivity(new Intent(this, SearchActivity.class))));
        bar.addView(Ui.iconButton(this, Icons.MORE, "المزيد", this::mainMenu));
        return bar;
    }

    // ---------------- ترتيب التبويبات (1.16) ----------------
    /** التبويبات الظاهرة بالترتيب اللي اختاره من «ترتيب التبويبات». */
    private List<String> orderedTabs() {
        android.content.SharedPreferences p = Prefs.get(this);
        return Tabs.visible(p.getString(Tabs.ORDER, ""), p.getString(Tabs.HIDDEN, ""), Db.get(this).customCategories(this));
    }

    /** يفتح على أول تبويب في الترتيب، أو على آخر تبويب فتحته لو اختار هكي. */
    private String startTab() {
        if (!Prefs.on(this, Prefs.CATS, true)) return Tabs.INBOX;
        android.content.SharedPreferences p = Prefs.get(this);
        return Tabs.start(p.getString(Tabs.ORDER, ""), p.getString(Tabs.HIDDEN, ""), Db.get(this).customCategories(this),
                "last".equals(p.getString(Tabs.OPEN, "first")), p.getString(Tabs.LAST, ""));
    }

    /** ضغطة طويلة على تبويب: خلّيه الأول، حرّكه لليمين أو لليسار، أخفيه، أو افتح صفحة الترتيب. */
    private void tabMenu(View anchor, String key) {
        android.content.SharedPreferences p = Prefs.get(this);
        String saved = p.getString(Tabs.ORDER, ""), hidden = p.getString(Tabs.HIDDEN, "");
        List<String> customs = Db.get(this).customCategories(this);
        List<String> vis = Tabs.visible(saved, hidden, customs);
        int i = vis.indexOf(key);
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (i > 0) {
            items.add("اجعله الأول");
            acts.add(() -> p.edit().putString(Tabs.ORDER, Tabs.first(saved, customs, key)).apply());
            items.add("حرّكه لليمين");
            acts.add(() -> p.edit().putString(Tabs.ORDER, Tabs.move(saved, hidden, customs, key, -1)).apply());
        }
        if (i >= 0 && i < vis.size() - 1) {
            items.add("حرّكه لليسار");
            acts.add(() -> p.edit().putString(Tabs.ORDER, Tabs.move(saved, hidden, customs, key, 1)).apply());
        }
        if (!Tabs.INBOX.equals(key)) {
            items.add("إخفاء التبويب");
            acts.add(() -> {
                p.edit().putString(Tabs.HIDDEN, Tabs.setHidden(hidden, key, true)).apply();
                Ui.toast(this, "أُخفي «" + Tabs.name(key) + "» وأصبحت محادثاته في صندوق الوارد. يمكنك إرجاعه من الضبط ← ترتيب التبويبات");
            });
        }
        items.add("ترتيب التبويبات…");
        acts.add(() -> startActivity(new Intent(this, MoreActivity.class).putExtra("screen", "taborder")));
        Ui.popup(anchor, items.toArray(new String[0]), k -> {
            acts.get(k).run();
            refreshTabs();
            filter();
        });
    }

    private LinearLayout tabsRow() {
        LinearLayout wrap = Ui.col(this);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        FrameLayout fr = new FrameLayout(this);
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        fr.addView(r, new FrameLayout.LayoutParams(Ui.WRAP, Ui.MATCH));
        r.addOnLayoutChangeListener((v, l, t, rr, b, ol, ot, or, ob) -> { if (dragX == 0) placeIndicators(0); });
        View ind = new View(this);
        ind.setBackgroundColor(Ui.TEXT);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(0, Ui.dp(this, 2), Gravity.BOTTOM | Gravity.LEFT);
        ip.bottomMargin = Ui.dp(this, 8);
        fr.addView(ind, ip);
        hs.addView(fr);
        wrap.addView(hs, Ui.lp(Ui.MATCH, Ui.dp(this, 46)));
        return wrap;
    }

    private void refreshTabs() {
        tabOrder.clear();
        tabViews.clear();
        boolean cats = Prefs.on(this, Prefs.CATS, true);
        List<String> keys = cats ? orderedTabs() : java.util.Collections.singletonList(Tabs.INBOX);
        // التبويب المفتوح انخفى أو انحذفت فئته: نرجع لأول تبويب
        if (cats && !keys.contains(tab)) tab = keys.get(0);
        LinearLayout[] wraps = {headerTabs, overlayTabs};
        for (int k = 0; k < 2; k++) {
            LinearLayout wrap = wraps[k];
            FrameLayout fr = (FrameLayout) ((HorizontalScrollView) wrap.getChildAt(0)).getChildAt(0);
            LinearLayout r = (LinearLayout) fr.getChildAt(0);
            indicators[k] = fr.getChildAt(1);
            List<View> views = new ArrayList<>();
            tabViews.add(views);
            r.removeAllViews();
            View selected = null;
            for (String key : keys) {
                TextView tv = Ui.text(this, Tabs.name(key), 14, tab.equals(key) ? Ui.TEXT : Ui.SUB, false);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(Ui.dp(this, 9), 0, Ui.dp(this, 9), 0);
                tv.setSelected(tab.equals(key));
                if (tab.equals(key)) selected = tv;
                if (k == 0) tabOrder.add(key);
                views.add(tv);
                tv.setOnClickListener(v -> { tab = key; refreshTabs(); filter(); });
                if (cats) tv.setOnLongClickListener(v -> { tabMenu(v, key); return true; });
                r.addView(tv, Ui.lp(Ui.WRAP, Ui.MATCH));
            }
            if (cats) {
                Icons plus = new Icons(this, Icons.PLUS, Ui.SUB);
                plus.setContentDescription("فئة جديدة");
                int pd = Ui.dp(this, 12);
                plus.setPadding(pd, pd, pd, pd);
                plus.setOnClickListener(v -> newCategory());
                r.addView(plus, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));
            }
            reveal((HorizontalScrollView) wrap.getChildAt(0), r, selected);
        }
        headerTabs.post(() -> placeIndicators(0));
    }

    /** مكان الخط تحت التبويب: frac من -1 إلى 1 نحو التبويب السابق أو التالي أثناء السحب. */
    private void placeIndicators(float frac) {
        int idx = tabOrder.indexOf(tab);
        if (idx < 0) return;
        int inset = Ui.dp(this, 9);
        for (int k = 0; k < tabViews.size() && k < 2; k++) {
            List<View> views = tabViews.get(k);
            if (idx >= views.size() || indicators[k] == null) continue;
            View cur = views.get(idx);
            int ni = idx + (frac > 0 ? 1 : -1);
            View nb = ni >= 0 && ni < views.size() ? views.get(ni) : cur;
            float f = Math.min(1f, Math.abs(frac));
            float left = cur.getLeft() + (nb.getLeft() - cur.getLeft()) * f;
            float w = cur.getWidth() + (nb.getWidth() - cur.getWidth()) * f;
            if (w <= 0) continue;
            ViewGroup.LayoutParams lp = indicators[k].getLayoutParams();
            int width = Math.max(0, (int) (w - 2 * inset));
            if (lp.width != width) { lp.width = width; indicators[k].setLayoutParams(lp); }
            indicators[k].setTranslationX(left + inset);
        }
    }

    // ---------------- السحب بين التصنيفات (يمين = التالي، يسار = السابق) ----------------
    // 1.20: التبويب اللي جنبه ينرسم مع الصبع (قائمة «نظرة» فيها أول محادثاته)، باش ما يقعدش فراغ أبيض.
    private LinearLayout peek;
    private int peekDir;
    private View soloRow; // الصف اللي يتسحب بروحه وقت الاتصال

    private void setDrag(float dx, boolean moveIndicator) {
        dragX = dx;
        int first = list.getFirstVisiblePosition(), hc = list.getHeaderViewsCount();
        for (int i = 0; i < list.getChildCount(); i++) {
            View c = list.getChildAt(i);
            if (first + i >= hc && c != soloRow) c.setTranslationX(dx);
        }
        if (peek != null) peek.setTranslationX(dx - peekDir * swipe.getWidth());
        if (moveIndicator && swipe.getWidth() > 0) placeIndicators(dx / swipe.getWidth());
    }

    /** أين تبدأ الصفوف على الشاشة الآن (تحت الرأس لو ظاهر). */
    private int rowsTop() {
        int first = list.getFirstVisiblePosition(), hc = list.getHeaderViewsCount();
        for (int i = 0; i < list.getChildCount(); i++) if (first + i >= hc) return list.getTop() + list.getChildAt(i).getTop();
        return first < hc && header.getParent() != null ? list.getTop() + header.getBottom() : list.getTop();
    }

    /** يبني صفوف التبويب اللي جنبه (اللي في اتجاه السحب) قد ما تكفي الشاشة. ما يشتغلش إلا وقت السحب. */
    private void showPeek(int dir) {
        if (peek != null && peekDir == dir) return;
        hidePeek();
        int idx = tabOrder.indexOf(tab), target = idx + dir;
        if (target < 0 || target >= tabOrder.size()) return;
        List<Sms.Thread> ts = threadsFor(tabOrder.get(target));
        peek = Ui.col(this);
        peek.setBackgroundColor(Ui.BG);
        peek.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int top = rowsTop(), room = Math.max(0, swipe.getHeight() - top), used = 0;
        int wSpec = View.MeasureSpec.makeMeasureSpec(Math.max(1, swipe.getWidth()), View.MeasureSpec.EXACTLY);
        int hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        for (Sms.Thread t : ts) {
            if (used >= room) break;
            View r = Rows.threadRow(this);
            Rows.bind(this, r, t);
            r.measure(wSpec, hSpec);
            used += r.getMeasuredHeight();
            peek.addView(r, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        }
        if (ts.isEmpty()) {
            TextView e = Ui.text(this, "لا توجد محادثات", 15, Ui.SUB, false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(Ui.dp(this, 30), Ui.dp(this, 60), Ui.dp(this, 30), Ui.dp(this, 60));
            peek.addView(e, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        }
        peekDir = dir;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.MATCH, Math.max(1, room), Gravity.TOP);
        lp.topMargin = top;
        swipe.addView(peek, lp);
        peek.setTranslationX(dragX - dir * swipe.getWidth());
    }

    private void hidePeek() {
        if (peek != null) { swipe.removeView(peek); peek = null; }
    }

    private void animateDrag(float to, long ms, boolean moveIndicator, Runnable end) {
        if (settleAnim != null) settleAnim.cancel();
        settleAnim = android.animation.ValueAnimator.ofFloat(dragX, to).setDuration(ms);
        settleAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        settleAnim.addUpdateListener(a -> setDrag((float) a.getAnimatedValue(), moveIndicator));
        settleAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) { if (!cancelled && end != null) end.run(); }
        });
        settleAnim.start();
    }

    private void settle(float dx, float vx) {
        int w = swipe.getWidth();
        int idx = tabOrder.indexOf(tab);
        int dir = dx > 0 ? 1 : -1;
        int target = idx + dir;
        boolean far = Math.abs(dx) > w * 0.25f || (Math.abs(vx) > 900 && Math.signum(vx) == dir);
        if (far && target >= 0 && target < tabOrder.size()) {
            showPeek(dir); // لو السحب كان سريع وما لحقناش نبنوها
            animateDrag(dir * w, 160, true, () -> {
                tab = tabOrder.get(target);
                refreshTabs();
                filter();
                list.setSelection(0);
                setDrag(0, false);
                // النظرة تقعد لين القائمة الحقيقية ترسم صفوفها، باش ما يطلعش ولا إطار فاضي
                list.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        list.getViewTreeObserver().removeOnPreDrawListener(this);
                        list.post(MainActivity.this::hidePeek);
                        return true;
                    }
                });
            });
        } else {
            animateDrag(0, 180, true, this::hidePeek);
        }
    }


    /**
     * حاوية القائمة: تلتقط السحب الأفقي فقط، وتترك التمرير العادي والصفوف الأفقية في الرأس.
     * القرار من أول السحبة، والصفحة والصف عمرهم ما يتبادلوا في نفس السحبة (فيديو 1.20: الصفحة كانت تتحرك وبعدين ترجع فجأة):
     * يسار، أو على محادثة بدون رقم، أو نفضة من أولها = الصفحة تتبع الصبع والتبويب اللي جنبه يبان (تبويب).
     * يمين على مهل على محادثة فيها رقم = الصف بروحه يتحرك من أول لحظة وتحته الأخضر بالاسم والرقم.
     * الترك بعد الثلث = قائمة الخطوط، نفضة = تبويب، رجوع بعد ما جهز = ما يصير شي، ترك قبل الثلث بحركة خفيفة = تبويب.
     */
    private final class SwipeFrame extends FrameLayout {
        private float sx, sy;
        private boolean dragging, blocked, calling, reached;
        private View callRow;
        private android.graphics.drawable.Drawable rowBg;
        private Sms.Thread callThread;
        private String callNumber;
        private View callBg;
        private TextView callText;
        private android.view.VelocityTracker vt;
        private final int slop;

        SwipeFrame(Context c) {
            super(c);
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        }

        /** عرض منطقة سحبة الرجوع على الحافتين (من النظام، وعلى الأقل 24dp). */
        private int edgeInset() {
            int min = Ui.dp(getContext(), 24);
            if (android.os.Build.VERSION.SDK_INT >= 29 && getRootWindowInsets() != null) {
                android.graphics.Insets g = getRootWindowInsets().getSystemGestureInsets();
                return Math.max(min, Math.max(g.left, g.right));
            }
            return min;
        }

        private boolean inHeader(float y) {
            return list.getFirstVisiblePosition() == 0 && header.getParent() != null && y < header.getBottom();
        }

        /** المحادثة اللي بدا عليها السحب، لو فيها رقم ينفع يتصل بيه. */
        private void findRow(float x, float y) {
            callRow = null; callThread = null; callNumber = null;
            int pos = list.pointToPosition((int) (x - list.getLeft()), (int) (y - list.getTop()));
            int i = pos - list.getHeaderViewsCount();
            if (pos == AbsListView.INVALID_POSITION || i < 0 || i >= shown.size()) return;
            String n = CallSwipe.dialable(shown.get(i).address);
            if (n == null) return;
            callRow = list.getChildAt(pos - list.getFirstVisiblePosition());
            callThread = shown.get(i);
            callNumber = n;
        }

        /** الصفحة ترجع مكانها، والصف بروحه يتبع الصبع وتحته الأخضر بالاسم والرقم. */
        private void startCalling(float dx) {
            calling = true;
            reached = false;
            if (settleAnim != null) settleAnim.cancel();
            hidePeek();
            soloRow = callRow;
            rowBg = callRow.getBackground();
            callRow.setBackgroundColor(Ui.BG); // الصف مش شفاف، باش الأخضر يبان وراه بس
            setDrag(0, true);
            if (callBg == null) {
                callBg = new View(getContext());
                callBg.setBackgroundColor(0xFF0E6B5C);
                callText = Ui.text(getContext(), "", 14.5f, 0xFFFFFFFF, true);
                callText.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
                callText.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                callText.setPadding(Ui.dp(getContext(), 16), 0, Ui.dp(getContext(), 8), 0);
                callText.setMaxLines(3);
                callText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
            String who = CallSwipe.who(callThread.name, callNumber);
            callText.setTag(who);
            int top = list.getTop() + callRow.getTop(), h = callRow.getHeight(), w = getWidth();
            if (callBg.getParent() == null) addView(callBg, 0, new FrameLayout.LayoutParams(Ui.MATCH, h, Gravity.TOP));
            if (callText.getParent() == null) addView(callText, 1, new FrameLayout.LayoutParams((int) (w * CallSwipe.CALL_AT), h, Gravity.TOP | Gravity.LEFT));
            for (View v : new View[]{callBg, callText}) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
                lp.topMargin = top; lp.height = h;
                if (v == callText) lp.width = (int) (w * CallSwipe.CALL_AT);
                v.setLayoutParams(lp);
                v.setVisibility(View.VISIBLE);
            }
            moveRow(dx, 0);
        }

        /** قبل الثلث: «اسحب للاتصال» بأخضر خافت. بعده على مهل: «اترك لاختيار الخط» بأخضر كامل ورجفة. رجع بعدها: «اترك للإلغاء». */
        private void moveRow(float dx, float vx) {
            float d = Math.max(0, dx);
            callRow.setTranslationX(d);
            boolean zone = CallSwipe.inCallZone(d, getWidth());
            boolean ready = zone && CallSwipe.slowEnough(vx, getResources().getDisplayMetrics().density);
            boolean first = ready && !reached;
            if (ready) reached = true;
            String who = (String) callText.getTag();
            String line = zone ? "اترك لاختيار الخط" : reached ? "اترك للإلغاء" : "اسحب للاتصال";
            callBg.setAlpha(zone ? 1f : 0.55f);
            if (!line.equals(callText.getContentDescription())) {
                callText.setText(who + "\n" + line);
                callText.setContentDescription(line);
            }
            if (first) performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        }

        private void stopCalling() {
            calling = false;
            View r = soloRow;
            soloRow = null;
            if (callBg != null) callBg.setVisibility(View.GONE);
            if (callText != null) { callText.setVisibility(View.GONE); callText.setContentDescription(null); }
            if (r != null) {
                final android.graphics.drawable.Drawable bg = rowBg;
                r.animate().translationX(0).setDuration(180).withEndAction(() -> { r.setTranslationX(0); r.setBackground(bg); }).start();
            }
        }

        /** الصف اللي انضغط ما يقعدش مظلّل ويتحرك مع السحب. */
        private void clearPressed() {
            list.setPressed(false);
            for (int i = 0; i < list.getChildCount(); i++) {
                View c = list.getChildAt(i);
                c.setPressed(false);
                c.jumpDrawablesToCurrentState();
            }
            list.cancelLongPress();
        }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    sx = e.getX(); sy = e.getY(); dragging = false;
                    if (calling) stopCalling();
                    boolean head = inHeader(e.getY());
                    // من حافة الشاشة (مكان سحبة الرجوع في أندرويد): تبويب بس، عمره ما يكون اتصال
                    if (head || CallSwipe.fromEdge(e.getRawX(), getResources().getDisplayMetrics().widthPixels, edgeInset())) callRow = null;
                    else findRow(e.getX(), e.getY());
                    blocked = head || (tabOrder.size() < 2 && callRow == null);
                    if (vt != null) vt.recycle();
                    vt = android.view.VelocityTracker.obtain();
                    vt.addMovement(e);
                    if (settleAnim != null && settleAnim.isRunning()) settleAnim.end();
                    return false;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (vt != null) vt.addMovement(e);
                    if (blocked) return false;
                    float dx = e.getX() - sx, dy = e.getY() - sy;
                    if (Math.abs(dx) > slop * 1.5f && Math.abs(dx) > Math.abs(dy) * 1.7f) {
                        if (tabOrder.size() < 2 && dx < 0) return false; // تبويب واحد: بس الاتصال يمين
                        dragging = true;
                        sx = e.getX() - (dx > 0 ? slop : -slop) * 0.5f;
                        getParent().requestDisallowInterceptTouchEvent(true);
                        clearPressed();
                        float v0 = 0;
                        if (vt != null) { vt.computeCurrentVelocity(1000); v0 = vt.getXVelocity(); }
                        float den = getResources().getDisplayMetrics().density;
                        boolean row = CallSwipe.rowFirst(callRow != null && callRow.getParent() == list, dx, v0, den);
                        android.util.Log.i("Rasaili", "swipe start: mode=" + (row ? "row" : "page") + " v=" + (int) CallSwipe.dps(v0, den) + "dp/s");
                        if (row) startCalling(e.getX() - sx);
                        return true;
                    }
                    return false;
                default:
                    return false;
            }
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (!dragging) return super.onTouchEvent(e);
            if (vt != null) vt.addMovement(e);
            float dx = e.getX() - sx;
            int w = getWidth();
            int idx = tabOrder.indexOf(tab);
            boolean edge = tabOrder.size() < 2 || (dx > 0 && idx >= tabOrder.size() - 1) || (dx < 0 && idx <= 0);
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_MOVE: {
                    if (calling) {
                        float vx = 0;
                        if (vt != null) { vt.computeCurrentVelocity(1000); vx = vt.getXVelocity(); }
                        moveRow(dx, vx);
                        return true;
                    }
                    if (!edge) showPeek(dx > 0 ? 1 : -1);
                    setDrag(edge ? dx * 0.25f : dx, !edge);
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL: {
                    float vx = 0;
                    if (vt != null) { vt.computeCurrentVelocity(1000); vx = vt.getXVelocity(); vt.recycle(); vt = null; }
                    dragging = false;
                    boolean up = e.getActionMasked() == android.view.MotionEvent.ACTION_UP;
                    if (calling) {
                        float den = getResources().getDisplayMetrics().density;
                        int r = up ? CallSwipe.release(dx, w, vx, den, reached) : CallSwipe.NOTHING;
                        android.util.Log.i("Rasaili", "swipe up: dx=" + (int) dx + " calling=true result=" + (r == CallSwipe.CALL ? "call" : r == CallSwipe.TAB ? "tab" : "nothing")
                                + " v=" + (int) CallSwipe.dps(vx, den) + "dp/s reached=" + reached + " action=" + e.getActionMasked());
                        final Sms.Thread t = callThread; final String n = callNumber;
                        stopCalling();
                        if (r == CallSwipe.CALL) startCall(t, n);
                        else if (r == CallSwipe.TAB) {
                            if (edge) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            else settle(w, vx); // الصف يرجع والصفحة تمشي للتبويب اللي جنبها، من غير قفزة
                        }
                        return true;
                    }
                    android.util.Log.i("Rasaili", "swipe up: dx=" + (int) dx + " calling=false vx=" + (int) vx + " action=" + e.getActionMasked());
                    if (!up) animateDrag(0, 180, true, MainActivity.this::hidePeek);
                    else if (edge) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        animateDrag(0, 220, false, MainActivity.this::hidePeek);
                    } else settle(dx, vx);
                    return true;
                }
            }
            return true;
        }
    }

    /** بعد ما يوصل السحب لآخر الشاشة: المحظور ما يتصلش، والباقي يختار الخط. */
    private void startCall(Sms.Thread t, String number) {
        if (t == null || number == null) return;
        String who = t.name != null && !t.name.isEmpty() ? t.name : number;
        Receivers.FAST.execute(() -> {
            boolean blocked = false;
            try { blocked = android.provider.BlockedNumberContract.isBlocked(this, number); } catch (Exception ignored) { }
            final boolean b = blocked;
            ui.post(() -> {
                if (isFinishing()) return;
                if (b) { Ui.toast(this, "هذا الرقم محظور، لا يمكن الاتصال به من هنا"); return; }
                CallSwipe.ask(this, number, who);
            });
        });
    }

    /** في الواجهة العربية: نبدأ من اليمين ونُظهر التبويب المختار. */
    static void reveal(HorizontalScrollView hs, View row, View target) {
        Runnable go = () -> {
            int max = Math.max(0, row.getWidth() - hs.getWidth());
            int x = target == null ? max : target.getLeft() - (hs.getWidth() - target.getWidth()) / 2;
            hs.scrollTo(Math.max(0, Math.min(max, x)), 0);
        };
        hs.post(go);
        row.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol) { v.removeOnLayoutChangeListener(this); hs.post(go); }
            }
        });
    }

    /** خط تحت التبويب المختار، بدون أن يغيّر حشوة النص. */
    private android.graphics.drawable.Drawable underline() {
        int h = Ui.dp(this, 2), inset = Ui.dp(this, 9), bottom = Ui.dp(this, 8);
        return new android.graphics.drawable.Drawable() {
            final android.graphics.Paint p = new android.graphics.Paint();
            @Override public void draw(android.graphics.Canvas c) {
                p.setColor(Ui.TEXT);
                android.graphics.Rect b = getBounds();
                c.drawRect(b.left + inset, b.bottom - bottom - h, b.right - inset, b.bottom - bottom, p);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    private void onScrolled(int first) {
        int off;
        if (first == 0 && header.getParent() != null) off = -header.getTop();
        else off = 100000;
        int tbh = titleBlock.getHeight();
        if (tbh == 0) return;
        float a = Math.max(0f, Math.min(1f, (off - (tbh - Ui.dp(this, 56))) / (float) Ui.dp(this, 56)));
        overlay.setAlpha(a);
        overlay.setVisibility(a > 0.01f ? View.VISIBLE : View.INVISIBLE);
        bigTitle.setAlpha(Math.max(0f, 1f - off / (tbh * 0.55f)));
        pill.setAlpha(bigTitle.getAlpha());
        up.setVisibility(first > 6 ? View.VISIBLE : View.GONE);
    }

    // ---------------- البيانات ----------------
    private static final String CACHE = "threads.json";

    /** آخر قائمة محفوظة: تظهر فوراً عند فتح التطبيق، ثم تتحدث من المخزن. */
    private List<Sms.Thread> readCache() {
        List<Sms.Thread> l = new ArrayList<>();
        try {
            java.io.File f = new java.io.File(getFilesDir(), CACHE);
            if (!f.exists()) return l;
            byte[] data = java.nio.file.Files.readAllBytes(f.toPath());
            org.json.JSONArray a = new org.json.JSONArray(new String(data, java.nio.charset.StandardCharsets.UTF_8));
            java.util.Map<String, Db.Flags> flags = Db.get(this).allFlags();
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                Sms.Thread t = new Sms.Thread();
                t.id = o.getLong("i"); t.address = o.optString("a"); t.name = o.optString("n"); t.snippet = o.optString("s");
                t.date = o.optLong("d"); t.unread = o.optInt("u"); t.category = o.optInt("c"); t.known = o.optBoolean("k"); t.lastType = o.optInt("t", 1);
                Db.Flags fl = flags.get(Db.key(t.address));
                t.flags = fl != null ? fl : new Db.Flags();
                l.add(t);
            }
        } catch (Exception ignored) { }
        return l;
    }

    private void writeCache(List<Sms.Thread> l) {
        try {
            org.json.JSONArray a = new org.json.JSONArray();
            for (int i = 0; i < Math.min(l.size(), 300); i++) {
                Sms.Thread t = l.get(i);
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("i", t.id); o.put("a", t.address); o.put("n", t.name); o.put("s", t.snippet.length() > 300 ? t.snippet.substring(0, 300) : t.snippet);
                o.put("d", t.date); o.put("u", t.unread); o.put("c", t.category); o.put("k", t.known); o.put("t", t.lastType);
                a.put(o);
            }
            java.nio.file.Files.write(new java.io.File(getFilesDir(), CACHE).toPath(), a.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private void load() {
        if (all.isEmpty()) {
            List<Sms.Thread> cached = readCache();
            if (!cached.isEmpty()) { all.addAll(cached); refreshTabs(); filter(); }
        }
        Receivers.FAST.execute(() -> {
            List<Sms.Thread> t = Sms.threads(this);
            writeCache(t);
            ui.post(() -> {
                all.clear(); all.addAll(t);
                refreshTabs();
                filter();
            });
        });
    }

    /** محادثات تبويب معيّن (نفس قاعدة القائمة). تُستعمل للقائمة نفسها وللتبويب اللي جنبها وقت السحب. */
    private List<Sms.Thread> threadsFor(String key) {
        List<Sms.Thread> out = new ArrayList<>();
        // العروض تنشال من صندوق الوارد بس لو تبويبها ظاهر، ولو خفاه ترجع لصندوق الوارد عشان ما تضيعش
        boolean mutePromo = Prefs.on(this, Prefs.MUTE_PROMO, true) && Prefs.on(this, Prefs.CATS, true)
                && !Tabs.hidden(Prefs.get(this).getString(Tabs.HIDDEN, ""), Tabs.PROMO);
        for (Sms.Thread t : all) {
            if (t.flags.hidden) continue;
            boolean ok;
            switch (key) {
                case "inbox": ok = !(mutePromo && t.category == Parse.PROMO); break;
                case "bank": ok = t.category == Parse.BANK; break;
                case "code": ok = t.category == Parse.CODE; break;
                case "telecom": ok = t.category == Parse.TELECOM; break;
                case "person": ok = t.category == Parse.PERSON; break;
                case "promo": ok = t.category == Parse.PROMO; break;
                default: ok = key.startsWith("c:") && key.substring(2).equals(t.flags.cat);
            }
            if (ok && unreadOnly) ok = t.unread > 0;
            if (ok) out.add(t);
        }
        return out;
    }

    private void filter() {
        shown.clear();
        shown.addAll(threadsFor(tab));
        int unread = 0;
        for (Sms.Thread t : all) if (!t.flags.hidden) unread += t.unread;
        bigTitle.setText(unread > 0 ? Rows.latinDigits(unread + " رسالة غير مقروءة") : "الرسائل");
        pill.setVisibility(unread > 0 || unreadOnly ? View.VISIBLE : View.INVISIBLE);
        buildExtras();
        adapter.notifyDataSetChanged();
    }

    /** محتوى أعلى القائمة حسب التبويب: إعداد التطبيق، الأرصدة، آخر رمز، رصيد الخطوط. */
    private void buildExtras() {
        extras.removeAllViews();
        if (!Sms.isDefault(this)) extras.addView(setupCard());
        if (tab.equals("bank")) extras.addView(bankCards());
        else if (tab.equals("code")) { View v = codeCard(); if (v != null) extras.addView(v); }
        else if (tab.equals("telecom")) extras.addView(telecomCards());
        if (shown.isEmpty()) {
            TextView e = Ui.text(this, all.isEmpty() && !Sms.canRead(this) ? "اجعل «رسائلي» تطبيق الرسائل الافتراضي لعرض رسائلك" : "لا توجد محادثات", 15, Ui.SUB, false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(Ui.dp(this, 30), Ui.dp(this, 60), Ui.dp(this, 30), Ui.dp(this, 60));
            extras.addView(e);
        }
    }

    private View setupCard() {
        LinearLayout card = Ui.card(this);
        card.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16));
        card.setBackground(Ui.round(Ui.dark ? 0xFF1C1C1E : 0xFFF2F1F4, Ui.dp(this, 22)));
        card.addView(Ui.text(this, "اجعل «رسائلي» تطبيق الرسائل الافتراضي", 16, Ui.TEXT, true));
        TextView s = Ui.text(this, "لكي يستقبل الرسائل ويرسلها ويحذفها بدلاً من تطبيق سامسونج.", 13.5f, Ui.SUB, false);
        s.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        card.addView(s);
        LinearLayout btns = Ui.row(this);
        TextView set = Ui.text(this, "تعيين", 15, 0xFFFFFFFF, true);
        set.setGravity(Gravity.CENTER);
        set.setBackground(Ui.round(Ui.SENT, Ui.dp(this, 20)));
        set.setPadding(Ui.dp(this, 22), Ui.dp(this, 9), Ui.dp(this, 22), Ui.dp(this, 9));
        set.setOnClickListener(v -> requestRole());
        btns.addView(set);
        TextView help = Ui.text(this, "لم يظهر الطلب؟", 14, Ui.LINK, false);
        help.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
        help.setOnClickListener(v -> restrictedGuide());
        btns.addView(help);
        card.addView(btns);
        return card;
    }

    private HorizontalScrollView hscroll(LinearLayout inner) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        inner.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 10));
        hs.addView(inner);
        reveal(hs, inner, null);
        return hs;
    }

    private View miniCard(String title, String big, String sub, View.OnClickListener l) {
        LinearLayout c = Ui.col(this);
        c.setBackground(Ui.round(Ui.dark ? 0xFF1C1C1E : 0xFFF2F1F4, Ui.dp(this, 20)));
        c.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        c.addView(Ui.oneLine(Ui.text(this, title, 13, Ui.SUB, false)));
        TextView b = Ui.text(this, big, 21, Ui.TEXT, true);
        b.setTextDirection(View.TEXT_DIRECTION_LTR);
        b.setGravity(Gravity.END);
        c.addView(b);
        if (sub != null) c.addView(Ui.oneLine(Ui.text(this, sub, 12, Ui.SUB, false)));
        if (l != null) { c.setOnClickListener(l); }
        LinearLayout.LayoutParams p = Ui.lp(Ui.dp(this, 170), Ui.WRAP);
        p.setMarginEnd(Ui.dp(this, 8));
        c.setLayoutParams(p);
        return c;
    }

    private volatile int cardsGen;

    /** بطاقات الأرصدة لكل مصرف: آخر رصيد ومصروف الشهر (بنفس حساب الملخص الدقيق). */
    private View bankCards() {
        LinearLayout row = Ui.row(this);
        boolean any = false;
        for (Sms.Thread t : all) if (t.category == Parse.BANK) { any = true; break; }
        if (!any) return new View(this);
        java.util.function.Consumer<List<Ledger.Tx>> fill = l -> {
            row.removeAllViews();
            for (Ledger.Bank b : Money.bankCards(l).values())
                row.addView(miniCard(b.name, Ui.money(b.balance), "خصم الشهر " + Ui.money(b.out),
                        x -> startActivity(new Intent(this, MoreActivity.class).putExtra("screen", "summary"))));
        };
        // المحسوب من قبل يبان فوراً، ثم نتأكد من المخزن ونعيد الرسم فقط لو تغيّر شيء
        List<Ledger.Tx> had = Money.cached(this);
        if (had != null) fill.accept(had);
        int g = ++cardsGen;
        Receivers.DATA.execute(() -> {
            if (g != cardsGen) return; // القائمة انرسمت من جديد وطلبت بطاقاتها
            List<Ledger.Tx> l = Money.prepared(getApplicationContext());
            if (l != had) ui.post(() -> { if (g == cardsGen) fill.accept(l); });
        });
        return hscroll(row);
    }

    private View codeCard() {
        String code = Prefs.get(this).getString("last_code", null);
        if (code == null) return null;
        LinearLayout c = Ui.card(this);
        c.setBackground(Ui.round(Ui.dark ? 0xFF1C1C1E : 0xFFF2F1F4, Ui.dp(this, 22)));
        c.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 14));
        LinearLayout top = Ui.row(this);
        top.addView(Ui.text(this, "آخر رمز تحقق · " + Prefs.get(this).getString("last_code_from", ""), 13, Ui.SUB, false), Ui.lpw(1));
        TextView copy = Ui.text(this, "نسخ", 13, Ui.dark ? 0xFF7FD3B6 : 0xFF11604F, false);
        copy.setBackground(Ui.round(Ui.dark ? 0xFF143D35 : 0xFFE4F4F0, Ui.dp(this, 14)));
        copy.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        copy.setOnClickListener(v -> { Notify.copySecret(this, "رمز", code); Ui.toast(this, "تم نسخ " + code); });
        top.addView(copy);
        c.addView(top);
        TextView big = Ui.text(this, code, 34, Ui.TEXT, true);
        big.setLetterSpacing(0.15f);
        big.setTextDirection(View.TEXT_DIRECTION_LTR);
        big.setGravity(Gravity.END);
        c.addView(big);
        return c;
    }

    /** رصيد الخطوط من رسائل ليبيانا والمدار + أزرار الشركات. */
    private View telecomCards() {
        LinearLayout col = Ui.col(this);
        LinearLayout row = Ui.row(this);
        HorizontalScrollView hs = hscroll(row);
        col.addView(hs);
        hs.setVisibility(View.GONE);
        // رصيد وباقات كل خط (من رسائل الشركات)، وتلمسها تفتح «رصيد الخطوط»
        java.util.function.Consumer<List<Lines.L>> fill = ls -> {
                row.removeAllViews();
                for (Lines.L l : ls) {
                    View mc = miniCard(l.line.name, Double.isNaN(l.info.balance) ? "—" : Ui.money(l.info.balance) + " د.ل",
                            Lines.miniSub(this, l), x -> startActivity(new Intent(this, MoreActivity.class).putExtra("screen", "lines")));
                    mc.setContentDescription("رصيد " + l.line.name);
                    row.addView(mc);
                }
                hs.setVisibility(ls.isEmpty() ? View.GONE : View.VISIBLE);
        };
        if (Lines.last != null) fill.accept(Lines.last);
        int g = ++cardsGen;
        Receivers.DATA.execute(() -> {
            if (g != cardsGen) return;
            List<Lines.L> ls = Lines.compute(getApplicationContext());
            ui.post(() -> { if (g == cardsGen) fill.accept(ls); });
        });
        LinearLayout btns = Ui.row(this);
        for (Db.Cmd cmd : Db.get(this).commands()) {
            TextView b = Ui.text(this, cmd.label, 14, Ui.CHIP_TEXT, false);
            b.setBackground(Ui.round(Ui.CHIP, Ui.dp(this, 18)));
            b.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
            LinearLayout.LayoutParams p = Ui.lp(Ui.WRAP, Ui.WRAP); p.setMarginEnd(Ui.dp(this, 8));
            b.setOnClickListener(v -> runCommand(cmd));
            btns.addView(b, p);
        }
        TextView add = Ui.text(this, "+ زر جديد", 14, Ui.LINK, false);
        add.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        add.setOnClickListener(v -> startActivity(new Intent(this, MoreActivity.class).putExtra("screen", "commands")));
        btns.addView(add);
        col.addView(hscroll(btns));
        return col;
    }

    void runCommand(Db.Cmd cmd) {
        if (cmd.number.startsWith("*") || cmd.number.startsWith("#")) {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(cmd.number))));
            return;
        }
        Ui.dialog(this, cmd.label, Ui.text(this, "إرسال «" + cmd.text + "» إلى " + cmd.number + " من " + Sims.name(this, Sims.forAddress(this, cmd.number)), 15, Ui.TEXT, false),
                "إرسال", () -> Receivers.BG.execute(() -> {
                    long t = Sms.send(this, cmd.number, cmd.text, Sims.forAddress(this, cmd.number));
                    ui.post(() -> startActivity(new Intent(this, ChatActivity.class).putExtra("thread", t).putExtra("address", cmd.number)));
                }), "إلغاء");
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return shown.get(i).id; }
        @Override public View getView(int i, View v, ViewGroup p) {
            if (v == null) v = Rows.threadRow(MainActivity.this);
            Rows.bind(MainActivity.this, v, shown.get(i));
            v.setTranslationX(dragX);
            return v;
        }
    };

    // ---------------- الأفعال ----------------
    private void open(Sms.Thread t) {
        Lock.openLocked(this, t.address, () -> startActivity(new Intent(this, ChatActivity.class).putExtra("thread", t.id).putExtra("address", t.address)));
    }

    private void threadMenu(View anchor, Sms.Thread t) {
        Db db = Db.get(this);
        List<String> cats = db.customCategories(this);
        String[] items = {
                t.flags.pinned ? "إلغاء التثبيت" : "تثبيت في الأعلى",
                t.flags.favorite ? "إزالة من المفضلة" : "إضافة للمفضلة",
                t.flags.locked ? "إلغاء القفل بالبصمة" : "قفل بالبصمة",
                "إخفاء المحادثة",
                "نقل إلى فئة",
                "وضع علامة مقروءة",
                "حظر الرقم",
                "حذف"};
        Ui.popup(anchor, items, i -> {
            switch (i) {
                case 0: db.setFlag(t.address, "pinned", !t.flags.pinned); load(); break;
                case 1: db.setFlag(t.address, "favorite", !t.flags.favorite); Widgets.updateAll(this); load(); break;
                case 2: Lock.auth(this, t.flags.locked ? "إلغاء القفل" : "قفل المحادثة", () -> { db.setFlag(t.address, "locked", !t.flags.locked); load(); }, null); break;
                case 3:
                    Lock.pin(this, () -> { db.setFlag(t.address, "hidden", true); load(); Ui.toast(this, "أُخفيت. تجدها في ⋮ ← المحادثات المخفية"); });
                    break;
                case 4: {
                    List<String> opts = new ArrayList<>(cats);
                    opts.add("بدون فئة");
                    opts.add("+ فئة جديدة");
                    Ui.choose(this, "نقل إلى فئة", opts.toArray(new String[0]), k -> {
                        if (k < cats.size()) db.setFlag(t.address, "cat", cats.get(k));
                        else if (k == cats.size()) db.setFlag(t.address, "cat", null);
                        else newCategory();
                        load();
                    });
                    break;
                }
                case 5: Receivers.BG.execute(() -> { Sms.markRead(this, t.id); ui.post(this::load); }); break;
                case 6: block(t.address); break;
                case 7:
                    Ui.dialog(this, "حذف المحادثة؟", Ui.text(this, Prefs.on(this, Prefs.TRASH, true) ? "تنتقل الرسائل إلى سلة المحذوفات لمدة 30 يوماً." : "سيتم حذفها نهائياً.", 15, Ui.SUB, false),
                            "حذف", () -> Receivers.BG.execute(() -> { Sms.deleteThread(this, t.id); ui.post(this::load); }), "إلغاء");
                    break;
            }
        });
    }

    void block(String address) {
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, address);
            getContentResolver().insert(android.provider.BlockedNumberContract.BlockedNumbers.CONTENT_URI, v);
            Ui.toast(this, "تم حظر " + address);
        } catch (Exception e) {
            try { startActivity(((android.telecom.TelecomManager) getSystemService(TELECOM_SERVICE)).createManageBlockedNumbersIntent()); }
            catch (Exception ignored) { Ui.toast(this, "تعذّر الحظر"); }
        }
    }

    private void newCategory() {
        EditText e = new EditText(this);
        e.setHint("اسم الفئة");
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.SUB);
        Ui.dialog(this, "فئة جديدة", e, "إضافة", () -> {
            String n = e.getText().toString().trim().replace("\n", " ");
            if (n.isEmpty()) return;
            String cur = Prefs.get(this).getString("custom_cats", "");
            Prefs.get(this).edit().putString("custom_cats", cur + (cur.isEmpty() ? "" : "\n") + n).apply();
            Ui.toast(this, "اضغط مطولاً على أي محادثة ← نقل إلى فئة");
            refreshTabs();
        }, "إلغاء");
    }

    private void mainMenu(View anchor) {
        // نفس قائمة سامسونق، والمزايا الإضافية بعدها
        String[] items = {"حذف", "وضع علامة مقروء على الكل", "تعديل الفئات", "الرسائل المميزة بعلامة النجمة", "الرسائل المحظورة",
                "سلة المحذوفات", "الرسائل المجدولة", "إرسال جماعي", "ملخص الحسابات", "المحادثات المخفية", "الضبط"};
        Ui.popup(anchor, items, i -> {
            switch (i) {
                case 0: deleteMany(); break;
                case 1: Receivers.BG.execute(() -> { Sms.markAllRead(this); ui.post(this::load); }); break;
                case 2: more("cats"); break;
                case 3: more("starred"); break;
                case 4: more("blocked"); break;
                case 5: more("trash"); break;
                case 6: more("scheduled"); break;
                case 7: startActivity(new Intent(this, ComposeActivity.class).putExtra("bulk", true)); break;
                case 8: more("summary"); break;
                case 9: Lock.pin(this, () -> more("hidden")); break;
                case 10: more("settings"); break;
            }
        });
    }

    private void more(String screen) { startActivity(new Intent(this, MoreActivity.class).putExtra("screen", screen)); }

    /** «حذف»: اختيار عدة محادثات. */
    private void deleteMany() {
        if (shown.isEmpty()) return;
        LinearLayout box = Ui.col(this);
        List<android.widget.CheckBox> boxes = new ArrayList<>();
        for (Sms.Thread t : shown) {
            android.widget.CheckBox cb = new android.widget.CheckBox(this);
            cb.setText(t.name);
            cb.setTextColor(Ui.TEXT);
            cb.setTextSize(15);
            cb.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            box.addView(cb);
            boxes.add(cb);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        sv.setLayoutParams(new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 360)));
        Ui.dialog(this, "حذف المحادثات", sv, "حذف", () -> {
            List<Long> ids = new ArrayList<>();
            for (int k = 0; k < boxes.size(); k++) if (boxes.get(k).isChecked()) ids.add(shown.get(k).id);
            if (ids.isEmpty()) return;
            Receivers.BG.execute(() -> { for (long id : ids) Sms.deleteThread(this, id); ui.post(this::load); });
            Ui.toast(this, "حُذفت " + ids.size() + (Prefs.on(this, Prefs.TRASH, true) ? " — في سلة المحذوفات 30 يوماً" : ""));
        }, "إلغاء");
    }

    // ---------------- الإعداد الأول ----------------
    private void setup() {
        if (!Sms.isDefault(this) && !Prefs.get(this).getBoolean("asked_role", false)) {
            Prefs.get(this).edit().putBoolean("asked_role", true).apply();
            requestRole();
        } else askPerms();
    }

    void requestRole() {
        try {
            Intent i;
            if (Build.VERSION.SDK_INT >= 29) i = getSystemService(RoleManager.class).createRequestRoleIntent(RoleManager.ROLE_SMS);
            else i = new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, getPackageName());
            startActivityForResult(i, REQ_ROLE);
        } catch (Exception e) { restrictedGuide(); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_ROLE) {
            if (Sms.isDefault(this)) askPerms();
            else restrictedGuide();
            load();
        }
    }

    /** على جوالات أندرويد 13 فما فوق، التطبيق المثبت من ملف يحتاج «السماح بالإعدادات المقيدة». */
    void restrictedGuide() {
        TextView t = Ui.text(this, "إذا لم يظهر طلب «تطبيق الرسائل الافتراضي» أو ظهرت رسالة «إعداد مقيد»:\n\n" +
                "1. افتح الإعدادات ← التطبيقات ← رسائلي\n" +
                "2. اضغط ⋮ في الأعلى ← «السماح بالإعدادات المقيدة» وأكد بالبصمة\n" +
                "3. ارجع هنا واضغط «تعيين»\n\n" +
                "أو من الإعدادات ← التطبيقات ← اختيار التطبيقات الافتراضية ← تطبيق الرسائل ← رسائلي", 15, Ui.TEXT, false);
        t.setLineSpacing(0, 1.2f);
        Ui.dialog(this, "تعيين رسائلي", t, "فتح إعدادات التطبيق", () -> {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
            catch (Exception ignored) { }
        }, "لاحقاً");
    }

    private void askPerms() {
        List<String> need = new ArrayList<>();
        String[] want = Build.VERSION.SDK_INT >= 33
                ? new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, "android.permission.READ_PHONE_NUMBERS"}
                : new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS};
        for (String p : want) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_PERMS);
        else chooseRoamLine();
    }

    @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        super.onRequestPermissionsResult(req, p, r);
        if (req == CallSwipe.REQ_CALL) { CallSwipe.onPermission(this, r); return; }
        Contacts.clear();
        load();
        chooseRoamLine();
    }

    /** أول مرة: اختيار خط التجوال (هو الافتراضي للإرسال). */
    private void chooseRoamLine() {
        if (Prefs.get(this).contains("roam_sub")) return;
        List<Sims.Line> lines = Sims.lines(this);
        if (lines.size() < 2) { if (lines.size() == 1) Prefs.get(this).edit().putInt("roam_sub", lines.get(0).id).apply(); return; }
        String[] names = new String[lines.size()];
        for (int i = 0; i < names.length; i++) names[i] = lines.get(i).name;
        Ui.choose(this, "اختر خط الإرسال — منه تُرسل كل الرسائل", names, i -> Prefs.get(this).edit().putInt("roam_sub", lines.get(i).id).apply());
    }
}
