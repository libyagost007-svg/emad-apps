package ly.emad.zil;

import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.database.DataSetObserver;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Adapter;
import android.widget.AdapterView;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * يقرأ أداة «الرسائل غير المقروءة» التي يقدّمها واتساب نفسه للشاشة الرئيسية، كما يفعل أي مشغّل شاشة.
 * الأداة لا تُعرض ولا تُلمس: لا ضغط على صف ولا تشغيل لأي PendingIntent، فلا تُفتح محادثة ولا يُرسل إشعار قراءة.
 * لا منبهات ولا خدمة: القراءة تبدأ حين يخبرنا النظام أن واتساب حدّث أداته، أو حين يفتح المستخدم ظِل.
 */
final class WaWidget {
    static final int HOST = 0x5A11;
    static final String[] PKGS = {Listener.WA, Listener.WB};
    static final String OK = "ok", NO_APP = "no_app", NO_WIDGET = "no_widget", NO_GRANT = "no_grant", NO_VIEW = "no_view",
            NO_LIST = "no_list", EMPTY = "empty", HIDDEN = "hidden", UNREAD_ROWS = "rows", FAILED = "failed";
    private static final String ON = "wOn", ID = "wId_", FULL = "wFull_", PICK = "wPick_", SEEN = "wSeen_";
    /** من أندرويد 15 يرسل النظام القائمة جاهزة مع الأداة، وقبله تُطلب صفًا صفًا من خدمة واتساب. */
    static final boolean READY = Build.VERSION.SDK_INT >= 35;
    static final int BATCH = 10, AT_LEAST = 20;

    private static WaWidget one;
    static synchronized WaWidget get(Context c) { if (one == null) one = new WaWidget(c.getApplicationContext()); return one; }

    final Context c;
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService db = Executors.newSingleThreadExecutor();
    final AppWidgetManager mgr;
    final Map<String, Slot> slots = new HashMap<>();
    Host host;
    /** للاختبارات: وقف القراءة مؤقتًا. */
    volatile boolean paused;

    private WaWidget(Context c) { this.c = c; mgr = AppWidgetManager.getInstance(c); }

    static SharedPreferences prefs(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return prefs(c).getBoolean(ON, false); }
    static boolean installed(Context c, String pkg) {
        try { c.getPackageManager().getPackageInfo(pkg, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    final class V extends AppWidgetHostView {
        Slot slot;
        V(Context c) { super(c); }
        @Override public void updateAppWidget(android.widget.RemoteViews r) {
            super.updateAppWidget(r);
            if (slot != null && slot.view == this) slot.updated();
        }
    }
    final class Host extends AppWidgetHost {
        Host() { super(c, HOST); }
        @Override protected AppWidgetHostView onCreateView(Context x, int i, AppWidgetProviderInfo p) { return new V(x); }
        @Override protected void onProviderChanged(int id, AppWidgetProviderInfo p) { super.onProviderChanged(id, p); reset(id); }
        @Override protected void onProvidersChanged() { ui.postDelayed(() -> start(), 1500); }
        @Override public void onAppWidgetRemoved(int id) { ui.post(() -> start()); }
    }
    /** تحديث واتساب: الأداة تُبنى من جديد من ملفاته الجديدة. */
    private void reset(int id) { for (Slot s : slots.values()) if (s.id == id) { s.view = null; s.wake(1500); } }

    // ———— الأداة المناسبة والموافقة ————

    /** أدوات واتساب المثبّتة، الأرجح أولًا: أداة القائمة كبيرة وتقبل التكبير، وأدوات الكاميرا والحالة صغيرة. */
    static List<AppWidgetProviderInfo> providers(Context c, String pkg) {
        List<AppWidgetProviderInfo> out = new ArrayList<>();
        for (AppWidgetProviderInfo p : AppWidgetManager.getInstance(c).getInstalledProviders())
            if (p.provider.getPackageName().equals(pkg)) out.add(p);
        out.sort((a, b) -> Long.compare(score(b), score(a)));
        return out;
    }
    private static long score(AppWidgetProviderInfo p) {
        String n = p.provider.getClassName().toLowerCase(java.util.Locale.ROOT);
        long s = (long) p.minWidth * p.minHeight;
        if (p.resizeMode == AppWidgetProviderInfo.RESIZE_BOTH) s += 10_000_000L;
        if (n.endsWith(".widgetprovider")) s += 1_000_000_000L;
        if (n.contains("camera") || n.contains("status") || n.contains("shortcut")) s -= 1_000_000_000L;
        return s;
    }
    AppWidgetProviderInfo picked(String pkg) {
        List<AppWidgetProviderInfo> ps = providers(c, pkg);
        return ps.isEmpty() ? null : ps.get(prefs(c).getInt(PICK + pkg, 0) % ps.size());
    }
    void pickNext(String pkg) { prefs(c).edit().putInt(PICK + pkg, prefs(c).getInt(PICK + pkg, 0) + 1).apply(); }

    /** مقاس كبير: واتساب يعطي المقاس الصغير عددًا بلا رسائل. */
    Bundle options(int salt) {
        Bundle b = new Bundle();
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 380); b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 380);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 640 + salt); b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 640 + salt);
        b.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
        ArrayList<android.util.SizeF> z = new ArrayList<>();
        z.add(new android.util.SizeF(380, 640 + salt));
        b.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, z);
        return b;
    }

    Host host() { if (host == null) host = new Host(); return host; }

    /** أول واتساب مثبّت لم تُربط أداته بعد، أو null. */
    String missing() {
        for (String p : PKGS) if (installed(c, p) && !bound(p) && picked(p) != null) return p;
        return null;
    }
    boolean bound(String pkg) {
        int id = prefs(c).getInt(ID + pkg, 0);
        return id != 0 && mgr.getAppWidgetInfo(id) != null;
    }

    /** يحاول الربط. يرجع null لو سمح النظام دون سؤال، وإلا نافذة الموافقة. */
    Intent bind(String pkg, int id) {
        AppWidgetProviderInfo p = picked(pkg);
        if (p == null) return null;
        if (mgr.bindAppWidgetIdIfAllowed(id, p.getProfile(), p.provider, options(0))) return null;
        return new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, p.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, p.getProfile())
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options(0));
    }
    void accept(String pkg, int id) {
        drop(pkg);
        prefs(c).edit().putBoolean(ON, true).putInt(ID + pkg, id).putBoolean(FULL + pkg, false).putBoolean(SEEN + pkg, false).apply();
        start();
    }
    private void drop(String pkg) {
        int id = prefs(c).getInt(ID + pkg, 0);
        if (id != 0) host().deleteAppWidgetId(id);
        prefs(c).edit().remove(ID + pkg).apply();
        Slot s = slots.remove(pkg);
        if (s != null) s.close();
    }
    /** إيقاف: تُحذف الأداة من ظِل، والرسائل المحفوظة تبقى. */
    void off() {
        for (String p : PKGS) drop(p);
        host().deleteHost();
        try { host().stopListening(); } catch (RuntimeException ignored) { }
        host = null;
        prefs(c).edit().putBoolean(ON, false).apply();
        changed();
    }

    // ———— التشغيل ————

    /** يُستدعى مع قارئ الإشعارات ومع فتح التطبيق. لا يفعل شيئًا لو لم يُفعَّل. */
    void start() {
        if (Looper.myLooper() != Looper.getMainLooper()) { ui.post(this::start); return; }
        if (!on(c)) return;
        try { host().startListening(); } catch (RuntimeException e) { Log.w("Zil", "widget host", e); }
        for (String p : PKGS) {
            int id = prefs(c).getInt(ID + p, 0);
            if (id == 0 && (!installed(c, p) || !Listener.WA.equals(p))) continue;
            Slot s = slots.get(p);
            if (s == null || s.id != id) { if (s != null) s.close(); s = new Slot(p, id); slots.put(p, s); }
            s.open();
        }
    }

    /** فُتح ظِل: نطلب من واتساب رسم أداته من جديد، فلو فاتنا تحديث يصل الآن. */
    void fresh(boolean full) {
        if (!on(c)) return;
        if (Looper.myLooper() != Looper.getMainLooper()) { ui.post(() -> fresh(full)); return; }
        start();
        for (Slot s : slots.values()) s.poke(full);
    }

    void changed() { c.sendBroadcast(new Intent(Main.CHANGED).setPackage(c.getPackageName())); }

    /** أداة تطبيق واتساب واحد. كل ما هنا في خيط الواجهة، والحفظ في خيطه. */
    final class Slot {
        final String pkg; final int id;
        V view;
        boolean reading, again, stale = true, full, closed, built, checked;
        Adapter watched;
        int updates, signals, salt, reads, rows, head, saved, unparsed, retried, nudges;
        long lastUpdate, lastRead, lastMs, lastPoke, idleDelay = 1500;
        /** −1: لم تكتمل قراءة بعد. */
        int total = -1;
        String code = "", tree = "", shape = "", adapterName = "";

        Slot(String pkg, int id) { this.pkg = pkg; this.id = id; full = !prefs(c).getBoolean(FULL + pkg, false); }

        void close() { closed = true; ui.removeCallbacks(run); unwatch(); view = null; }

        private final Runnable run = this::read;
        private final DataSetObserver obs = new DataSetObserver() {
            @Override public void onChanged() {
                if (reading || closed) return; // القراءة نفسها توصل الأداة فتنبّه: لا ندور في حلقة
                signals++;
                wake(idleDelay);
            }
        };
        private void unwatch() { if (watched != null) try { watched.unregisterDataSetObserver(obs); } catch (RuntimeException ignored) { } watched = null; }

        void updated() {
            updates++; lastUpdate = System.currentTimeMillis();
            idleDelay = 1500;
            // أندرويد 14 وما قبله: إذا بدّل واتساب نوع قائمته بقيت القائمة القديمة في الأداة، فنبنيها من جديد
            checked = false;
            if (!READY && !reading && adapterName.contains("CollectionItems")) { adapterName = ""; unwatch(); view = null; }
            if (reading) again = true; else wake(1000);
        }

        /** القراءة تُجمع: رسائل كثيرة في لحظة = قراءة واحدة، والشاشة المطفأة تُمهل أكثر. */
        void wake(long delay) {
            if (closed) return;
            boolean lit = c.getSystemService(PowerManager.class).isInteractive();
            long gap = lastRead == 0 ? 0 : (lit ? 1500 : 20_000) - (SystemClock.elapsedRealtime() - lastRead);
            ui.removeCallbacks(run);
            ui.postDelayed(run, Math.max(delay, gap));
        }

        void open() {
            if (view != null && mgr.getAppWidgetInfo(id) != null) return;
            AppWidgetProviderInfo p = id == 0 ? null : mgr.getAppWidgetInfo(id);
            if (p == null) {
                view = null;
                end(!installed(c, pkg) ? NO_APP : providers(c, pkg).isEmpty() ? NO_WIDGET : NO_GRANT);
                return;
            }
            unwatch();
            try {
                V v = (V) host().createView(c, id, p);
                v.slot = this; view = v; built = true;
            } catch (RuntimeException e) { Log.w("Zil", "widget view", e); end(FAILED); return; }
            wake(300);
        }

        void poke(boolean all) {
            if (all) full = true;
            long now = SystemClock.elapsedRealtime();
            if (view == null) return;
            if (!all && lastPoke != 0 && now - lastPoke < 30_000) return;
            lastPoke = now;
            try {
                mgr.updateAppWidgetOptions(id, options(salt = 1 - salt));
                AdapterView<?> l = list(view);
                if (!READY && l != null && l.getId() != View.NO_ID && !adapterName.contains("Items")) mgr.notifyAppWidgetViewDataChanged(id, l.getId());
            } catch (RuntimeException e) { Log.w("Zil", "widget poke", e); }
            if (all) wake(1200);
        }

        private void layout() {
            float d = c.getResources().getDisplayMetrics().density;
            view.measure(View.MeasureSpec.makeMeasureSpec((int) (380 * d), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((int) (640 * d), View.MeasureSpec.EXACTLY));
            view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
        }

        void read() {
            if (closed || paused) return;
            if (reading) { again = true; return; }
            if (view == null) { open(); return; }
            reading = true; again = false;
            attempt(SystemClock.uptimeMillis());
        }

        private void attempt(long t0) {
            if (closed || view == null) { reading = false; return; }
            long ms = SystemClock.uptimeMillis() - t0;
            try {
                layout();
                AdapterView<?> l = list(view);
                Adapter a = l == null ? null : l.getAdapter();
                int n = a == null ? -1 : a.getCount();
                adapterName = a == null ? "" : a.getClass().getSimpleName();
                head = header(view);
                // المراقب قبل السؤال عن العدد: القائمة الفارغة اليوم قد تمتلئ بتنبيه البيانات وحده
                if (a != null && watched != a) { unwatch(); a.registerDataSetObserver(obs); watched = a; }
                if (!READY && a != null && !adapterName.contains("CollectionItems") && l.getId() != View.NO_ID) {
                    // القائمة المبنية للتو قد تحمل صفوفًا محفوظة من قبل: نطلبها من واتساب من جديد
                    if (built) { built = false; mgr.notifyAppWidgetViewDataChanged(id, l.getId()); ui.postDelayed(() -> attempt(t0), 500); return; }
                    // العدد فوق لا يطابق القائمة: بقيت على حال قديم. مرة واحدة لكل تحديث
                    if (!checked && n > 0 && head != n) { checked = true; rebuild(); return; }
                }
                if (n <= 0) {
                    // القائمة تُحمَّل في لحظات. الفارغة حقًا تبقى فارغة
                    if (ms < (l == null ? 2500 : n < 0 ? 8000 : head != 0 ? 4000 : 3000)) { ui.postDelayed(() -> attempt(t0), 150); return; }
                    tree = tree(view);
                    if (retried++ == 0 && l != null) { rebuild(); return; }
                    total = 0; rows = 0;
                    boolean nothing = view.getChildCount() == 0;
                    done(nothing ? NO_VIEW : l == null ? NO_LIST : head > 0 ? HIDDEN : EMPTY, t0);
                    return;
                }
                batch(t0, l, a, new ArrayList<>(), 0, n, new int[2]);
            } catch (RuntimeException | LinkageError e) { broke(e, t0); }
        }

        /** الأداة بقيت على حال قديم: تُبنى من جديد مرة واحدة، ثم يُقال السبب. */
        private void rebuild() { reading = false; unwatch(); view = null; open(); }

        private void broke(Throwable e, long t0) {
            Log.w("Zil", "widget read", e);
            if (retried++ == 0) { rebuild(); return; }
            shape = e.getClass().getSimpleName();
            done(FAILED, t0);
        }

        private void batch(long t0, AdapterView<?> l, Adapter a, List<Row> out, int from, int n, int[] known) {
            int to = Math.min(n, from + BATCH);
            List<View> vs = new ArrayList<>();
            for (int i = from; i < to && i < a.getCount(); i++) vs.add(a.getView(i, null, l));
            long s = SystemClock.uptimeMillis();
            poll(t0, l, a, out, to, n, known, vs, s);
        }

        private void poll(long t0, AdapterView<?> l, Adapter a, List<Row> out, int to, int n, int[] known, List<View> vs, long s) {
            if (closed) { reading = false; return; }
            try {
                long ms = SystemClock.uptimeMillis() - s;
                List<Row> rs = new ArrayList<>();
                int wait = 0;
                for (View v : vs) {
                    Row r = parse(v);
                    if (r == null) wait++;
                    else { if (r.text == null) { if (ms < 400) wait++; r.text = r.icon.isEmpty() ? "رسالة بلا نص" : r.icon; } rs.add(r); }
                }
                if (wait > 0 && ms < 4000) { ui.postDelayed(() -> poll(t0, l, a, out, to, n, known, vs, s), 20); return; }
                if (out.isEmpty() && !vs.isEmpty()) shape = shape(vs.get(0));
                unparsed += vs.size() - rs.size();
                out.addAll(rs);
                rows = out.size(); total = n;
                if (out.isEmpty()) { finish(t0, out, false); return; } // شكل لا نعرفه: لا نكمل مئات الصفوف
                long now = System.currentTimeMillis();
                boolean h24 = DateFormat.is24HourFormat(c);
                List<Row> seen = new ArrayList<>(out); // نسخة: خيط الواجهة يكمل على الأصل
                db.execute(() -> {
                    int[] k = new int[2];
                    try {
                        List<Db.W> ws = new ArrayList<>();
                        if (!full) for (Row r : rs) ws.add(r.db(c, pkg, now, h24, seen));
                        if (!full) k = Db.get(c).known(pkg, ws);
                    } catch (RuntimeException | LinkageError e) { Log.w("Zil", "widget known", e); }
                    int[] kn = k;
                    ui.post(() -> {
                        if (closed) { reading = false; return; }
                        known[0] = kn[0] == rs.size() && !rs.isEmpty() ? known[0] + 1 : 0;
                        known[1] += kn[1];
                        // عند أول دفعة كلها محفوظة من قبل نقف: ما تحتها قُرئ في مرة سابقة
                        boolean stop = !full && to >= AT_LEAST && known[0] > 0 && known[1] > 0;
                        int left = Math.min(n, a.getCount());
                        if (!stop && to < left) { batch(t0, l, a, out, to, left, known); return; }
                        finish(t0, out, to >= left);
                    });
                });
            } catch (RuntimeException | LinkageError e) { broke(e, t0); }
        }

        private void finish(long t0, List<Row> out, boolean whole) {
            tree = tree(view);
            if (out.isEmpty()) { done(UNREAD_ROWS, t0); return; }
            long now = System.currentTimeMillis();
            boolean h24 = DateFormat.is24HourFormat(c), old = stale;
            db.execute(() -> {
                int added = 0;
                try {
                    List<Db.W> ws = new ArrayList<>();
                    for (Row r : out) ws.add(r.db(c, pkg, now, h24, out));
                    added = Db.get(c).ingestWidget(pkg, ws, old);
                    for (Db.W w : ws) if (!Parse.TEXT.equals(Parse.kindOf(w.text))) { if (added > 0) Saver.scanSoon(c, 4000); break; }
                    prefs(c).edit().putBoolean(SEEN + pkg, true).putBoolean(FULL + pkg, whole || prefs(c).getBoolean(FULL + pkg, false)).apply();
                } catch (RuntimeException | LinkageError e) { Log.w("Zil", "widget save", e); added = Integer.MIN_VALUE; }
                int got = added;
                ui.post(() -> {
                    if (whole) full = false;
                    stale = false; retried = 0;
                    saved += Math.max(0, got);
                    if (got != 0) { idleDelay = 1500; } else idleDelay = Math.min(300_000, idleDelay * 2);
                    done(got == Integer.MIN_VALUE ? FAILED : OK, t0);
                });
            });
        }

        private void done(String code, long t0) {
            reading = false;
            reads++; lastMs = SystemClock.uptimeMillis() - t0; lastRead = SystemClock.elapsedRealtime();
            if (!OK.equals(code)) retried = 0;
            // عدد بلا رسائل: قد يكون واتساب نائمًا في الخلفية فأرسل قائمة فارغة. نطلبها منه ثلاث مرات ثم نقول السبب
            if (!HIDDEN.equals(code) && !NO_VIEW.equals(code)) nudges = 0;
            else if (nudges < 3) { ui.postDelayed(() -> { if (!closed) { lastPoke = 0; poke(false); wake(3000); } }, new long[]{1500, 10_000, 40_000}[nudges]); nudges++; }
            end(code);
            if (again) wake(1000);
        }

        private void end(String code) {
            boolean news = !code.equals(this.code);
            if (news) Log.i("Zil", "widget " + code + " head=" + head + " list=" + total + " read=" + rows + " updates=" + updates + " nudges=" + nudges);
            this.code = code;
            prefs(c).edit().putString("wCode_" + pkg, code).putLong("wWhen_" + pkg, System.currentTimeMillis()).apply();
            if (news || saved != shown) { shown = saved; changed(); }
        }
        int shown;
    }

    // ———— قراءة الصف ————

    static final class Row {
        String conv = "", sender = "", text, time = "", icon = "";
        Db.W db(Context c, String pkg, long now, boolean h24, List<Row> all) {
            String g = Parse.cleanTitle(conv), s = Parse.noMarks(sender).trim(), t = text.trim();
            boolean group = !s.isEmpty();
            if (!group) {
                // المرسل ليس بخط عريض: نفصله من النص إذا كانت محادثة نعرف أنها غرفة، أو كان كل صفوفها «اسم: نص»
                String[] n = Parse.splitNamed(t);
                if (n != null && (n[0].startsWith("~") || Db.get(c).isGroup(pkg, g) || allNamed(all, conv))) { group = true; s = n[0]; t = n[1]; }
            }
            return new Db.W(g, s, t, group, RowTime.of(time, now, h24));
        }
        private static boolean allNamed(List<Row> all, String conv) {
            Set<String> who = new HashSet<>();
            for (Row r : all) if (r.conv.equals(conv)) { String[] n = r.text == null ? null : Parse.splitNamed(r.text); if (n == null) return false; who.add(n[0]); }
            return who.size() > 1;
        }
    }

    static AdapterView<?> list(View v) {
        if (v instanceof AdapterView) return (AdapterView<?>) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { AdapterView<?> a = list(((ViewGroup) v).getChildAt(i)); if (a != null) return a; }
        return null;
    }
    private static void texts(View v, List<TextView> out, StringBuilder icon) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) { if (!Parse.noMarks(((TextView) v).getText()).isEmpty()) out.add((TextView) v); }
        else if (v instanceof ImageView) { if (v.getContentDescription() != null && icon.length() == 0) icon.append(v.getContentDescription()); }
        else if (v instanceof ViewGroup && !(v instanceof AdapterView)) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), out, icon);
    }

    /** صف الأداة كما يرسمه واتساب: اسم المحادثة، الوقت، ثم «المرسل: النص» والمرسل بخط عريض. null: لم يُحمَّل بعد. */
    static Row parse(View v) {
        List<TextView> ts = new ArrayList<>();
        StringBuilder icon = new StringBuilder();
        texts(v, ts, icon);
        if (ts.size() < 2) return null;
        Row r = new Row();
        r.icon = icon.toString();
        // رسالة نصها «أمس» أو «3:42» لا تُحسب وقتًا: خانة الوقت باسمها، وإلا فالأولى بعد اسم المحادثة
        TextView time = null;
        for (TextView t : ts) if (t != ts.get(0) && RowTime.looksLike(t.getText())) {
            boolean named = id(t).matches(".*(date|time).*");
            if (time == null || named) time = t;
            if (named) break;
        }
        CharSequence body = null;
        for (TextView t : ts) {
            if (t == time) r.time = t.getText().toString();
            else if (r.conv.isEmpty()) r.conv = t.getText().toString();
            else if (body == null) body = t.getText();
        }
        if (body == null) return r;
        r.text = body.toString().trim();
        if (body instanceof Spanned) for (StyleSpan sp : ((Spanned) body).getSpans(0, body.length(), StyleSpan.class)) {
            int a = ((Spanned) body).getSpanStart(sp), b = ((Spanned) body).getSpanEnd(sp);
            if ((sp.getStyle() & Typeface.BOLD) == 0 || !Parse.noMarks(body.subSequence(0, a)).isEmpty() || b <= a) continue;
            String who = Parse.noMarks(body.subSequence(a, b)), rest = Parse.noMarks(body.subSequence(b, body.length()));
            if (!who.endsWith(":") && !rest.startsWith(":")) continue;
            who = who.replaceAll("\\s*:$", "").trim();
            String t = body.subSequence(b, body.length()).toString().replaceAll("^[\\s\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]*:?[\\s\\u200E\\u200F]*", "").trim();
            if (who.isEmpty() || t.isEmpty()) continue;
            r.sender = who; r.text = t;
            break;
        }
        return r;
    }

    private static String id(View v) {
        if (v.getId() == View.NO_ID) return "";
        try { return v.getResources().getResourceEntryName(v.getId()); } catch (Resources.NotFoundException e) { return "?"; }
    }

    /** العدد في أعلى الأداة «825 رسالة غير مقروءة». */
    static int header(View v) {
        List<TextView> ts = new ArrayList<>();
        texts(v, ts, new StringBuilder());
        for (TextView t : ts) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{1,6}").matcher(Extract.normalize(t.getText()).replaceAll("(?<=\\d)[,٬.](?=\\d{3})", ""));
            if (m.find()) return Integer.parseInt(m.group());
        }
        return 0;
    }

    // ———— الحالة والتقرير ————

    String code(String pkg) { Slot s = slots.get(pkg); return s != null && !s.code.isEmpty() ? s.code : prefs(c).getString("wCode_" + pkg, ""); }

    /** أداة مفعّلة لا تعطي شيئًا: ما يستحق أن يُقال فوق القائمة. الفارغة وحدها ليست عطلًا. */
    String problem() {
        if (!on(c)) return null;
        for (String p : PKGS) {
            int id = prefs(c).getInt(ID + p, 0), other = prefs(c).getInt(ID + (p.equals(Listener.WA) ? Listener.WB : Listener.WA), 0);
            if (id == 0 && (!p.equals(Listener.WA) || (!installed(c, p) && other != 0))) continue;
            String k = code(p);
            Slot s = slots.get(p);
            if (s != null && (k.equals(HIDDEN) || k.equals(NO_VIEW)) && s.nudges < 3) continue; // ما زلنا نطلبها
            // أندرويد 17 يترك العدد القديم فوق قائمة فرغت. من عملت عنده الأداة من قبل لا يُقلَق بهذا
            if (k.equals(HIDDEN) && prefs(c).getBoolean(SEEN + p, false)) continue;
            if (!k.isEmpty() && !k.equals(OK) && !k.equals(EMPTY)) return reason(k);
        }
        return null;
    }

    static String reason(String code) {
        switch (code) {
            case OK: return "تعمل: تُقرأ رسائل الغرف المكتومة.";
            case NO_APP: return "واتساب غير مثبّت في هذا الهاتف.";
            case NO_WIDGET: return "لا يقدّم واتساب المثبّت أداة للشاشة الرئيسية. حدّث واتساب ثم أعد المحاولة.";
            case NO_GRANT: return "سُحب إذن الأداة أو أُعيد تثبيت واتساب. فعّلها من جديد.";
            case NO_VIEW: return "لم يرسل واتساب محتوى أداته بعد. افتح واتساب مرة ثم حدّث.";
            case NO_LIST: return "أداة واتساب لا تعرض رسائل الآن. تأكد من تسجيل الدخول في واتساب ومن أن قفل التطبيق لا يخفي المحتوى.";
            case EMPTY: return "لا توجد رسائل غير مقروءة في أداة واتساب الآن.";
            case HIDDEN: return "تذكر أداة واتساب رسائل غير مقروءة ولا تسلّم نصها.";
            case UNREAD_ROWS: return "وصلت صفوف من أداة واتساب بشكل غير معروف.";
            case FAILED: return "تعذّرت قراءة أداة واتساب.";
            default: return "جارٍ قراءة أداة واتساب…";
        }
    }

    /** للنسخ والإرسال: أعداد وأشكال فقط، بلا اسم ولا كلمة من أي رسالة. */
    String report() {
        StringBuilder b = new StringBuilder("تقرير أداة واتساب في ظِل\n");
        try { b.append("ظِل ").append(c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName); } catch (PackageManager.NameNotFoundException ignored) { }
        b.append(" | Android ").append(Build.VERSION.RELEASE).append(" (").append(Build.VERSION.SDK_INT).append(") | ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        b.append("on=").append(on(c)).append(" listener=").append(Prefs.listenerOn(c)).append('/').append(Listener.connected).append('\n');
        for (String p : PKGS) {
            if (!installed(c, p)) { b.append(p).append(": not installed\n"); continue; }
            try { b.append(p).append(' ').append(c.getPackageManager().getPackageInfo(p, 0).versionName).append('\n'); } catch (PackageManager.NameNotFoundException ignored) { }
            for (AppWidgetProviderInfo i : providers(c, p)) b.append("  widget ").append(i.provider.getShortClassName()).append(' ').append(i.minWidth).append('x').append(i.minHeight).append(" r").append(i.resizeMode).append('\n');
            Slot s = slots.get(p);
            b.append("  id=").append(prefs(c).getInt(ID + p, 0)).append(" bound=").append(bound(p)).append(" code=").append(code(p)).append('\n');
            if (s == null) continue;
            b.append("  updates=").append(s.updates).append(" signals=").append(s.signals).append(" reads=").append(s.reads).append(" lastUpdate=").append(ago(s.lastUpdate)).append(" ms=").append(s.lastMs).append('\n');
            b.append("  head=").append(s.head).append(" list=").append(s.total).append(" read=").append(s.rows).append(" unparsed=").append(s.unparsed).append(" saved=").append(s.saved).append(" nudges=").append(s.nudges).append(" adapter=").append(s.adapterName).append('\n');
            b.append("  view ").append(s.tree).append('\n').append("  row ").append(s.shape).append('\n');
        }
        return b.toString().trim();
    }
    private static String ago(long t) { return t == 0 ? "never" : (System.currentTimeMillis() - t) / 1000 + "s"; }

    /** شكل الأداة: أنواع العناصر وأسماؤها وأطوال نصوصها، بلا النصوص. */
    private static String tree(View v) { StringBuilder b = new StringBuilder(); tree(v, b, 0); return b.length() > 700 ? b.substring(0, 700) + "…" : b.toString(); }
    private static void tree(View v, StringBuilder b, int depth) {
        if (depth > 8 || b.length() > 700) return;
        b.append(name(v));
        if (v instanceof AdapterView) { Adapter a = ((AdapterView<?>) v).getAdapter(); b.append('[').append(a == null ? "null" : a.getCount() + "").append(']'); return; }
        if (v instanceof ViewGroup && ((ViewGroup) v).getChildCount() > 0) {
            b.append('(');
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { if (i > 0) b.append(' '); tree(((ViewGroup) v).getChildAt(i), b, depth + 1); }
            b.append(')');
        }
    }
    private static String name(View v) {
        String id = id(v);
        if (!id.isEmpty()) id = "#" + id;
        String s = v.getClass().getSimpleName().replace("AppWidgetHostView", "") + id + (v.getVisibility() == View.VISIBLE ? "" : "!");
        if (!(v instanceof TextView)) return s;
        CharSequence t = ((TextView) v).getText();
        StringBuilder b = new StringBuilder(s).append(':').append(t.length());
        if (RowTime.looksLike(t)) b.append(" time=").append(Extract.normalize(t).replaceAll("\\d", "9").replace("\u0001", "^"));
        if (t instanceof Spanned) for (StyleSpan sp : ((Spanned) t).getSpans(0, t.length(), StyleSpan.class))
            b.append(" b").append(((Spanned) t).getSpanStart(sp)).append('-').append(((Spanned) t).getSpanEnd(sp));
        int colon = t.toString().indexOf(':');
        if (colon >= 0) b.append(" c").append(colon);
        if (Parse.cut(t)) b.append(" cut");
        return b.toString();
    }
    private static String shape(View v) { return tree(v); }
}
