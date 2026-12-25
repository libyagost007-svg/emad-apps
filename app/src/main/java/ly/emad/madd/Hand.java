package ly.emad.madd;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * أزرار لا يسمح أندرويد لتطبيق بتبديلها (وضع الطيران وأخواته). في الوضع الكامل، وبضغطة منك فقط، نفتح لوحة النظام السريعة ونضغط زرها
 * ثم نغلقها. وإن لم يكن الزر فيها فتحنا صفحته وضغطنا مفتاحها ورجعنا. ننظر في نوافذ النظام والإعدادات وحدها، ولا نقول «تم» إلا إن تبدلت الحال فعلًا.
 */
final class Hand {
    interface State { boolean on(); }
    /** @param ok تبدلت الحال، @param left ما بقي له: ‎0 لا شيء، ‎1 سؤال أو صفحة مفتوحة ليكمل منها، ‎2 الصفحة مفتوحة وليس له زر في اللوحة السريعة */
    interface End { void done(boolean ok, int left); }

    static final int PANEL = 1, PAGE = 2;
    static final Set<String> IDS = new LinkedHashSet<>(Arrays.asList("plane", "data", "hot", "loc", "saver", "nfc"));
    /** آخر ما جرى، للتجارب وحدها. */
    static String trace = "";
    static boolean debug;
    private boolean lost;       // ضُغط الزر ولم يصل
    private boolean again;      // أُعيد فتح اللوحة في هذه الضغطة
    private long shut;         // متى أغلقنا اللوحة آخر مرة
    private boolean warm;      // فُتحت لوحة النظام من قبل وظهرت أزرارها كاملة

    private final FullService s;
    private final Handler h = new Handler(Looper.getMainLooper());
    private Ctl.Item it;
    private boolean want, busy, wide;
    private State state;
    private End end;
    private Runnable leaving;
    private Set<String> names;
    private int way, scrolls, presses;
    private long began, loaded, pressedAt;
    private int window = -1;
    private boolean second, was, taken, missing;
    private Rect seen;
    private final Runnable tick = this::step;

    Hand(FullService s) { this.s = s; }

    boolean busy() { return busy; }
    String id() { return busy ? it.id : null; }
    boolean wide() { return wide; }

    /** @param leaving ما يُفعل قبل أن نغادر إلى الصفحة (إغلاق الستارة). */
    boolean run(Ctl.Item it, boolean want, State state, Runnable leaving, End end) {
        if (busy) return false;
        busy = true; wide = true; this.it = it; this.want = want; this.state = state; this.leaving = leaving; this.end = end; second = missing = again = lost = false;
        names = names(s, it.id); trace = it.id + ">" + want + ":";
        s.listen();
        if (P.way(s, it.id) == PAGE) page();
        else { long rest = shut + 700 - SystemClock.uptimeMillis(); if (rest > 0) h.postDelayed(() -> { if (busy) panel(); }, rest); else panel(); }      // لا نفتحها وهي تُغلق
        return true;
    }

    /** أُطفئت الشاشة ونحن في الطريق: لا نفتح شيئًا بعدها. */
    void cancel() { if (busy) { trace += " cancelled"; if (way == PANEL) shutPanel(); finish(false, 0); } }

    /** أُطفئت الخدمة ونحن في الطريق. */
    void stop() { h.removeCallbacksAndMessages(null); busy = wide = false; }

    private void begin(int w) { way = w; window = -1; scrolls = presses = 0; pressedAt = 0; seen = null; loaded = 0; began = SystemClock.uptimeMillis(); }

    private void panel() {
        begin(PANEL); trace += " panel";
        if (!s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)) { page(); return; }
        h.postDelayed(tick, 120);
    }

    private void page() {
        begin(PAGE); trace += " page";
        if (leaving != null) leaving.run();
        if (!Ctl.page(s, it, Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)) { finish(false, 0); return; }
        h.postDelayed(tick, 200);
    }

    private void shutPanel() {
        shut = SystemClock.uptimeMillis();
        if (Build.VERSION.SDK_INT >= 31) s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        else try { s.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)); } catch (RuntimeException ignored) { }
    }

    private void step() {
        if (!busy) return;
        long now = SystemClock.uptimeMillis();
        if (state.on() == want) { win(now); return; }
        if (Build.VERSION.SDK_INT >= 33) s.clearCache();
        List<AccessibilityNodeInfo> roots = roots();
        if (pressedAt > 0) {
            long since = now - pressedAt;
            // سؤال من النظام («إيقاف بيانات الهاتف المحمول؟»): جوابه له وحده
            if (since > 350 && dialog(roots)) { trace += " question"; P.way(s, it.id, way); if (leaving != null) leaving.run(); finish(false, 1); return; }
            if (!taken && since > 900) { AccessibilityNodeInfo n = find(roots); if (n != null && (n.isChecked() != was || !n.isEnabled())) { taken = true; trace += " taken"; } }
            // لم يتحرك المفتاح: محاولة ثانية بلمسة حقيقية على المكان نفسه. وإن تحرك فالنظام يعمل عليه، فننتظره ولا نضغط مرتين
            if (!taken && since > 2000 && presses == 1) { presses = 2; AccessibilityNodeInfo n = find(roots); if (n != null) { pressedAt = now; trace += " touch"; touch(n); } }
            else if (since > (taken ? 9000 : 3200)) { lose(true); return; }
            again(80); return;
        }
        AccessibilityNodeInfo n = find(roots);
        if (n != null) {
            Rect r = new Rect(); n.getBoundsInScreen(r);
            // ننتظر حتى تستقر اللوحة في مكانها. وزر في صفحة أخرى من اللوحة يُضغط من مكانه من غير تقليبها
            if (n.isVisibleToUser() ? r.equals(seen) || now - began > 1500 : now - began > 1100) {
                // ضغطناه قبل قليل وها هو على ما نريد، والنظام يعمل عليه: ننتظر ولا نضغط
                if (lost && n.isCheckable() && n.isChecked() == want) { lost = false; presses = 1; pressedAt = now; window = n.getWindowId(); was = !want; taken = true; trace += " already"; again(80); return; }
                presses = 1; pressedAt = now; window = n.getWindowId(); was = n.isChecked(); taken = false;
                trace += n.isVisibleToUser() ? " press" : " press-aside";
                if (!press(n) && n.isVisibleToUser()) touch(n);
            }
            seen = r; again(60); return;
        }
        if (way == PANEL) {
            if (!roots.isEmpty() && scrolls == 0 && now - began > 1300) { scrolls = 1; trace += " again"; s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); }
            else if (scrolls > 0 && scrolls < 4 && now - began > 1700 + 500 * scrolls) { scrolls++; AccessibilityNodeInfo sc = scroller(roots); if (sc != null) { trace += " turn"; sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); } }
            boolean tiles = tiles(roots);
            // أول فتح للوحة منذ عمل الخدمة قد تنقصه أزرار الصفحة الظاهرة، ويكتمل إن أُغلقت وفُتحت مرة ثانية. وكذلك زر وجدناه فيها من قبل
            if (!again && (!warm || P.way(s, it.id) == PANEL) && now - began > (tiles ? 3800 : 6500)) { reopen(); return; }
            // هاتف بطيء لم تظهر فيه أزرار اللوحة بعد: نصبر عليه أكثر
            if (now - began > (tiles ? 4000 : 7000)) { lose(false); return; }
        } else {
            if (loaded == 0 && open(roots)) loaded = now;
            if (loaded > 0 && scrolls < 2 && now - loaded > 1300 + 900 * scrolls) { scrolls++; AccessibilityNodeInfo sc = scroller(roots); if (sc != null) { trace += " scroll"; sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); } }
            if (now - began > 7000 || loaded > 0 && now - loaded > 3600) { lose(false); return; }
        }
        again(70);
    }

    /** ظهرت صفحة الإعدادات نفسها، لا شريط الحالة وحده. */
    private static boolean open(List<AccessibilityNodeInfo> roots) { for (AccessibilityNodeInfo r : roots) if (!String.valueOf(r.getPackageName()).equals("com.android.systemui") && all(r).size() > 12) return true; return false; }

    private void again(long ms) { h.removeCallbacks(tick); h.postDelayed(tick, ms); }

    private void win(long now) {
        if (way == PANEL) warm = true;
        trace += " ok " + (now - began) + "ms";
        P.way(s, it.id, way);
        if (way == PANEL) { shutPanel(); finish(true, 0); }
        else h.postDelayed(() -> back(3), 260);
    }

    /** قد يظهر فوق الصفحة تنبيه من النظام، فنرجع حتى تذهب صفحتنا نفسها. */
    private void back(int left) {
        if (left == 0 || !there()) { finish(true, 0); return; }
        s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        h.postDelayed(() -> back(left - 1), 550);
    }

    /** نرجع من الصفحة التي فتحناها وحدها. */
    private boolean there() { for (AccessibilityNodeInfo r : roots()) if (r.getWindowId() == window) return true; return false; }

    /** نغلق اللوحة ونفتحها مرة واحدة أخرى: لم يظهر الزر، أو ضاعت الضغطة وهي تتحرك. */
    private void reopen() {
        again = warm = true; trace += " reopen"; shutPanel();
        h.removeCallbacks(tick);
        h.postDelayed(() -> { if (!busy) return; if (state.on() == want) { win(SystemClock.uptimeMillis()); return; } panel(); }, 900);
    }

    private void lose(boolean pressed) {
        if (pressed && way == PANEL && !taken && !again) { lost = true; trace += " lost"; reopen(); return; }
        trace += pressed ? " no-change" : " not-found" + (debug ? look() : "");
        if (way == PANEL) { missing = !pressed; shutPanel(); h.postDelayed(this::page, 250); return; }
        Intent other = second || pressed ? null : Ctl.second(it.id);
        if (other != null && Ctl.go(s, other)) { second = true; begin(PAGE); trace += " second"; h.postDelayed(tick, 200); return; }
        P.way(s, it.id, 0);
        finish(false, missing ? 2 : 1);
    }

    private void finish(boolean ok, int left) {
        h.removeCallbacksAndMessages(null);
        busy = false;
        End e = end; end = null; leaving = null; state = null;
        if (e != null) e.done(ok, left);
        h.postDelayed(() -> { if (!busy) { wide = false; s.listen(); } }, 300);
    }

    // ---------------------------------------------------------------- النظر في نوافذ النظام

    private static boolean ours(CharSequence p, int way) {
        String k = String.valueOf(p);
        if (way == PANEL) return k.equals("com.android.systemui");
        // لوحة النظام قد تكون ما زالت تُغلق فوق الصفحة، فلا نضغط فيها
        return k.equals("com.android.settings") || k.startsWith("com.samsung.android.app.telephonyui") || k.equals("com.android.phone") || k.startsWith("com.samsung.android.lool") || k.startsWith("com.samsung.android.sm");
    }

    /** للتجارب وحدها: ماذا ظهر لنا. */
    private String look() {
        StringBuilder b = new StringBuilder(" [");
        try { for (AccessibilityWindowInfo w : s.getWindows()) { AccessibilityNodeInfo r = w.getRoot(); b.append(w.getType()).append('/').append(r == null ? "-" : r.getPackageName() + "#" + all(r).size()); if (r != null && ours(r.getPackageName(), way)) for (AccessibilityNodeInfo n : all(r)) { if (isSwitch(n)) b.append("|S:").append(n.getClassName()).append(n.isCheckable()).append(n.isVisibleToUser()); if (is(n.getText())) { AccessibilityNodeInfo q = n; for (int k = 0; k < 6 && q != null; k++, q = q.getParent()) b.append("|^").append(q.getClassName()).append(q.isCheckable() ? "c" : "").append(switches(q).size()); } CharSequence t = n.getContentDescription() != null ? n.getContentDescription() : n.getText(); if (t != null) b.append(n.isVisibleToUser() ? "|" : "|~").append(t.length() > 24 ? t.subSequence(0, 24) : t); } b.append(' '); } } catch (RuntimeException e) { b.append(e); }
        return b.append(']').toString();
    }

    private List<AccessibilityNodeInfo> roots() {
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        try {
            for (AccessibilityWindowInfo w : s.getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && ours(r.getPackageName(), way) && r.getChildCount() > 0) l.add(r);
            }
        } catch (RuntimeException ignored) { }
        return l;
    }

    private static boolean dialog(List<AccessibilityNodeInfo> roots) {
        for (AccessibilityNodeInfo r : roots) for (String id : new String[]{"android:id/button1", "com.android.settings:id/button1"}) try { if (!r.findAccessibilityNodeInfosByViewId(id).isEmpty()) return true; } catch (RuntimeException ignored) { }
        return false;
    }

    /** أزرار اللوحة نفسها ظاهرة في الشجرة، لا شريط الحالة وحده. */
    private static boolean tiles(List<AccessibilityNodeInfo> roots) { int k = 0; for (AccessibilityNodeInfo r : roots) for (AccessibilityNodeInfo n : all(r)) if (isSwitch(n) && ++k > 1) return true; return false; }

    private AccessibilityNodeInfo find(List<AccessibilityNodeInfo> roots) {
        AccessibilityNodeInfo best = null; int rank = 0;
        for (AccessibilityNodeInfo r : roots) for (AccessibilityNodeInfo n : all(r)) {
            boolean seen = n.isVisibleToUser();
            if (!seen && way == PAGE || !(is(n.getContentDescription()) || is(n.getText()))) continue;
            if (way == PAGE) { AccessibilityNodeInfo k = rowSwitch(n, r); if (k != null) return k; continue; }
            AccessibilityNodeInfo k = n; int up = 0;
            while (k != null && !k.isClickable() && up++ < 4) k = k.getParent();
            if (k == null || !k.isClickable() || !k.isEnabled()) continue;
            if (k != n && !names(k)) continue;               // زر الإنترنت يكتب تحته «وضع الطيران» وهو مفعّل، فليس هو
            int q = isSwitch(k) ? 3 : k == n ? 2 : 1;
            if (q == 1 && all(k).size() > 9) continue;       // حاوية كبيرة لا زر
            if (seen) q += 3;
            if (q > rank) { rank = q; best = k; }
        }
        return best;
    }

    /** أهذا اسم الزر نفسه، لا حالٌ مكتوبة تحت زر آخر؟ */
    private boolean names(AccessibilityNodeInfo k) {
        if (k.getContentDescription() != null && k.getContentDescription().length() > 0) return is(k.getContentDescription());
        for (AccessibilityNodeInfo n : all(k)) for (CharSequence t : new CharSequence[]{n.getContentDescription(), n.getText()}) if (t != null && clean(t.toString()).length() > 0) return is(t);
        return false;
    }

    private boolean is(CharSequence t) { return t != null && t.length() < 160 && match(t.toString(), names); }

    /** المفتاح الذي في صف هذا الاسم؛ أو المفتاح الرئيس في صفحة لها مفتاح واحد. */
    private AccessibilityNodeInfo rowSwitch(AccessibilityNodeInfo n, AccessibilityNodeInfo root) {
        AccessibilityNodeInfo a = n;
        for (int i = 0; i < 6 && a != null; i++, a = a.getParent()) {
            List<AccessibilityNodeInfo> l = switches(a);
            if (l.size() == 1) return l.get(0);
            if (l.size() > 1) return null;
        }
        List<AccessibilityNodeInfo> l = switches(root);
        return l.size() == 1 && !another(l.get(0)) ? l.get(0) : null;
    }

    /** في صف هذا المفتاح اسم زر آخر من أزرار النظام، فليس لنا. */
    private boolean another(AccessibilityNodeInfo k) {
        AccessibilityNodeInfo a = k;
        for (int i = 0; i < 3 && a.getParent() != null && all(a.getParent()).size() < 14; i++) a = a.getParent();
        for (AccessibilityNodeInfo n : all(a)) for (CharSequence t : new CharSequence[]{n.getText(), n.getContentDescription()}) if (t != null && !is(t)) for (String id : IDS) if (!id.equals(it.id) && match(t.toString(), names(s, id))) return true;
        return false;
    }

    private static List<AccessibilityNodeInfo> switches(AccessibilityNodeInfo r) { List<AccessibilityNodeInfo> l = new ArrayList<>(); for (AccessibilityNodeInfo n : all(r)) if (isSwitch(n) && n.isVisibleToUser() && !inside(n, l)) l.add(n); return l; }
    // صف يُعد مفتاحًا وفي داخله مفتاح: واحد لا اثنان
    private static boolean inside(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> l) { AccessibilityNodeInfo p = n.getParent(); for (int i = 0; i < 4 && p != null; i++, p = p.getParent()) if (l.contains(p)) return true; return false; }

    private static boolean isSwitch(AccessibilityNodeInfo n) { String k = String.valueOf(n.getClassName()); return k.contains("Switch") || k.contains("Toggle") || k.contains("CheckBox") || n.isCheckable() && !k.contains("Radio"); }

    private static List<AccessibilityNodeInfo> all(AccessibilityNodeInfo r) {
        List<AccessibilityNodeInfo> l = new ArrayList<>(); ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<>(); q.add(r);
        while (!q.isEmpty() && l.size() < 900) { AccessibilityNodeInfo n = q.poll(); l.add(n); for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo k = n.getChild(i); if (k != null) q.add(k); } }
        return l;
    }

    private static AccessibilityNodeInfo scroller(List<AccessibilityNodeInfo> roots) { for (AccessibilityNodeInfo r : roots) for (AccessibilityNodeInfo n : all(r)) if (n.isScrollable() && n.isVisibleToUser() && n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)) return n; return null; }

    private static boolean press(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo k = n;
        for (int i = 0; i < 5 && k != null; i++, k = k.getParent()) if (k.isClickable()) return k.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }

    private void touch(AccessibilityNodeInfo n) {
        Rect r = new Rect(); n.getBoundsInScreen(r);
        if (r.isEmpty()) return;
        Path p = new Path(); p.moveTo(r.exactCenterX(), r.exactCenterY());
        s.dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null);
    }

    // ---------------------------------------------------------------- الأسماء

    /** الاسم وحده، أو الاسم ثم فاصلة والحال («وضع الطيران، إيقاف، زر»). «مشاركة الموقع» ليست «الموقع». */
    static boolean match(String text, Set<String> names) {
        String t = clean(text);
        for (String n : names) if (t.equals(n) || t.length() > n.length() && t.startsWith(n) && ",،.:;؛\n".indexOf(t.charAt(n.length())) >= 0) return true;
        return false;
    }

    /** سامسونج تضع علامات اتجاه خفية في الواجهة العربية. */
    static String clean(String s) { return s.replaceAll("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF\\u0640]", "").replaceAll("[ \\u00A0\\t]+", " ").trim().toLowerCase(Locale.ROOT); }

    /** الأسماء المعروفة بالعربية والإنجليزية، ومعها ما تسميه به لوحة هذا الهاتف وإعداداته بلغته الحالية. */
    static Set<String> names(Context c, String id) {
        Set<String> r = new LinkedHashSet<>();
        for (String x : known(id)) r.add(clean(x));
        String[] keys = keys(id);
        for (String pkg : new String[]{"com.android.systemui", "com.android.settings"}) try {
            Resources q = c.getPackageManager().getResourcesForApplication(pkg);
            for (String k : keys) { int i = q.getIdentifier(k, "string", pkg); if (i != 0) { String v = clean(q.getString(i)); if (v.length() > 1 && v.length() < 60) r.add(v); } }
        } catch (Exception ignored) { }
        return r;
    }

    static String[] known(String id) {
        switch (id) {
            case "plane": return new String[]{"وضع الطيران", "نمط الطيران", "وضع الطائرة", "Airplane mode", "Aeroplane mode", "Flight mode"};
            case "data": return new String[]{"بيانات الهاتف المحمول", "بيانات الجوال", "بيانات الهاتف", "بيانات المحمول", "Mobile data", "Cellular data"};
            case "hot": return new String[]{"نقطة اتصال الهاتف المحمول", "نقطة الاتصال المحمولة", "نقطة اتصال محمولة", "نقطة اتصال الجوال", "نقطة اتصال", "نقطة الاتصال", "نقطة اتصال Wi-Fi", "نقطة اتصال Wi‑Fi", "Mobile hotspot", "Hotspot", "Wi-Fi hotspot", "Wi‑Fi hotspot"};
            case "loc": return new String[]{"الموقع", "استخدام الموقع", "استخدام الموقع الجغرافي", "الموقع الجغرافي", "Location", "Use location"};
            case "saver": return new String[]{"توفير الطاقة", "توفير شحن البطارية", "موفر البطارية", "استخدام ميزة \"توفير شحن البطارية\"", "Power saving", "Power saving mode", "Battery Saver", "Use Battery Saver"};
            case "nfc": return new String[]{"NFC", "NFC والمدفوعات دون تلامس", "NFC والدفع دون تلامس", "NFC and contactless payments", "Use NFC", "الاتصال القريب المدى (NFC)"};
        }
        return new String[0];
    }

    private static String[] keys(String id) {
        switch (id) {
            case "plane": return new String[]{"airplane_mode", "quick_settings_airplane_mode_label"};
            case "data": return new String[]{"mobile_data_settings_title", "data_usage_enable_mobile", "quick_settings_cellular_detail_title", "quick_settings_mobile_data_label"};
            case "hot": return new String[]{"quick_settings_hotspot_label", "wifi_hotspot_checkbox_text", "quick_settings_mobile_hotspot_label"};
            case "loc": return new String[]{"quick_settings_location_label", "location_settings_title", "location_settings_primary_switch_title"};
            case "saver": return new String[]{"battery_detail_switch_title", "battery_saver", "battery_saver_master_switch_title"};
            case "nfc": return new String[]{"quick_settings_nfc_label", "nfc_quick_toggle_title", "nfc_main_switch_title"};
        }
        return new String[0];
    }
}
