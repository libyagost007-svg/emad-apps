package ly.emad.sada;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * لحظة رد الطرف الثاني في المكالمة الصادرة.
 * أندرويد يعطي «OFFHOOK» لحظة الطلب مش لحظة الرد، فالتسجيل يبدأ من الطلب (ما تضيعش ولا كلمة)
 * و«الموصّل» يراقب شاشة المكالمة: أول ما يبدأ عدّاد المكالمة (00:00) نعرفوا لحظة الرد بالضبط،
 * وفي آخر المكالمة ينقص الرنين من أول التسجيل بدون إعادة ترميز.
 */
public final class CallWatch {
    private CallWatch() {}

    static volatile boolean outgoing;
    static volatile long answerAt;      // وقت الرد (ms، ساعة النظام)
    static volatile boolean sawCallUi;  // شفنا شاشة المكالمة
    private static volatile long lastScan;
    private static final Pattern TIMER = Pattern.compile("^(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})$");

    public static void beginOutgoing() { outgoing = true; answerAt = 0; sawCallUi = false; lastScan = 0; seenTexts.clear(); }
    public static void end() { outgoing = false; }

    static boolean isCallUi(CharSequence pkg) {
        if (pkg == null) return false;
        String p = pkg.toString();
        return p.contains("incallui") || p.contains("dialer") || p.endsWith(".telecom") || p.equals("com.android.phone")
                || p.contains("callui") || p.equals("com.samsung.android.app.telephonyui");
    }

    /** نص عدّاد مكالمة؟ يرجع الثواني، أو -1. يقبل الأرقام العربية الهندية. */
    static int timerSeconds(CharSequence cs) {
        if (cs == null) return -1;
        String t = cs.toString().trim();
        if (t.isEmpty() || t.length() > 12) return -1;
        StringBuilder b = new StringBuilder();
        for (char ch : t.toCharArray()) {
            if (ch >= '٠' && ch <= '٩') b.append((char) ('0' + (ch - '٠')));
            else if (ch >= '۰' && ch <= '۹') b.append((char) ('0' + (ch - '۰')));
            else if (ch == '\u200E' || ch == '\u200F' || ch == '\u061C') continue;
            else b.append(ch);
        }
        Matcher m = TIMER.matcher(b.toString());
        if (!m.matches()) return -1;
        int h = m.group(1) == null ? 0 : Integer.parseInt(m.group(1));
        int s = h * 3600 + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
        return s <= 86400 ? s : -1;
    }

    private static final java.util.Set<String> seenTexts = java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<>());

    private static boolean take(Context c, CharSequence t) {
        if (t != null && t.length() > 0 && t.length() <= 40 && seenTexts.size() < 12 && seenTexts.add(t.toString()))
            Diag.log(c, "رد", "شاشة المكالمة: «" + t + "»");
        int s = timerSeconds(t);
        if (s < 0 || s > 20) return false; // عداد قديم/ساعة ثانية
        answerAt = System.currentTimeMillis() - s * 1000L;
        new Store(c).setAnswerSeen();
        Diag.log(c, "رد", "رد الطرف الثاني (عدّاد المكالمة «" + t + "»)");
        return true;
    }

    /** من خدمة الإتاحة: يدور على عدّاد المكالمة في شاشة الاتصال. */
    static void onEvent(AccessibilityService svc, AccessibilityEvent e) {
        if (!outgoing || answerAt != 0 || e == null) return;
        if (!isCallUi(e.getPackageName())) return;
        sawCallUi = true;
        for (CharSequence t : e.getText()) if (take(svc, t)) return;
        if (take(svc, e.getContentDescription())) return;
        long now = System.currentTimeMillis();
        if (now - lastScan < 200) return;
        lastScan = now;
        AccessibilityNodeInfo root = null;
        try { root = e.getSource(); } catch (Throwable ignore) {}
        if (root == null || !scan(svc, root, new int[]{0})) {
            try {
                AccessibilityNodeInfo w = svc.getRootInActiveWindow();
                if (w != null && isCallUi(w.getPackageName())) scan(svc, w, new int[]{0});
            } catch (Throwable ignore) {}
        }
    }

    private static boolean scan(Context c, AccessibilityNodeInfo n, int[] seen) {
        if (n == null || seen[0]++ > 400) return false;
        if (take(c, n.getText()) || take(c, n.getContentDescription())) return true;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo ch;
            try { ch = n.getChild(i); } catch (Throwable t) { ch = null; }
            if (ch != null && scan(c, ch, seen)) return true;
        }
        return false;
    }

    /**
     * مدة الكلام الحقيقية من سجل المكالمات (أندرويد يكتبها بعد ما تخلص المكالمة؛ صفر = ما ردّوش).
     * يرجع -1 لو ما لقيناش السجل.
     */
    static long callLogTalkMs(Context c, String number, long since) {
        String want = Rules.digits(number);
        for (int i = 0; i < 12; i++) {
            try (android.database.Cursor cur = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                    new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.DURATION, android.provider.CallLog.Calls.DATE},
                    android.provider.CallLog.Calls.TYPE + "=? AND " + android.provider.CallLog.Calls.DATE + ">=?",
                    new String[]{String.valueOf(android.provider.CallLog.Calls.OUTGOING_TYPE), String.valueOf(since - 60_000)},
                    android.provider.CallLog.Calls.DATE + " DESC")) {
                if (cur != null) while (cur.moveToNext()) {
                    String n = Rules.digits(cur.getString(0));
                    if (want.isEmpty() || n.equals(want)) return cur.getLong(1) * 1000L;
                }
            } catch (Throwable t) { return -1; }
            try { Thread.sleep(250); } catch (InterruptedException e) { return -1; }
        }
        return -1;
    }

    /** رقم خدمة قصير (120، 1414، *123#...) مش رقم شخص: 6 أرقام أو أقل، أو فيه * أو #. */
    static boolean serviceNumber(String number) {
        if (number == null) return false;
        String n = number.trim();
        if (n.isEmpty()) return false;
        if (n.contains("*") || n.contains("#")) return true;
        String d = Phone.digits(n);
        return !d.isEmpty() && d.length() <= 6;
    }

    /**
     * آخر المكالمة الصادرة: ينقص الرنين من أول الملف.
     * لحظة الرد من عدّاد شاشة المكالمة (دقيق)، أو من مدة الكلام في سجل المكالمات (احتياط).
     * مكالمة مدتها في السجل صفر = ما ردّوش → التسجيل (رنين بس) ينمسح.
     */
    static Rec finishOutgoing(Context c, Store st, Rec r, long recStartMs, long recEndMs, long ans) {
        if (r == null) return null;
        long recLen = Math.max(0, recEndMs - recStartMs);
        long talk = callLogTalkMs(c, r.number, recStartMs);
        Diag.log(c, "رد", "سجل المكالمات: مدة الكلام " + (talk < 0 ? "غير معروفة" : talk + "مل") + "، التسجيل " + recLen + "مل");
        if (serviceNumber(r.number)) {
            // أرقام الخدمة (120 وغيرها): الرد الآلي يحكي قبل ما الشبكة تحسب المكالمة «مردود عليها»،
            // فسجل المكالمات يكتب مدة صفر. نخلّوا التسجيل كامل بدون قص وبدون مسح.
            Diag.log(c, "رد", "رقم خدمة (" + r.number + "): التسجيل ينحفظ كامل حتى لو السجل كتب صفر");
            return r;
        }
        if (talk == 0 && ans == 0) {
            Diag.log(c, "رد", "مكالمة صادرة ما تمّش الرد عليها — ما انحفظتش (كانت رنين بس)");
            st.delete(r);
            return null;
        }
        long cut;
        if (ans > 0) cut = ans - recStartMs - 300;
        else if (talk > 0) cut = recLen - talk - 1200; // السجل بالثواني: نخلّوا هامش
        else { Diag.log(c, "رد", "ما قدرتش نحدد لحظة الرد — التسجيل كامل من الطلب"); return r; }
        if (cut < 800) return r;
        File f = new File(r.file);
        long before = r.durationMs;
        try {
            long kept = AudioEdit.dropHead(c, f, cut);
            if (kept > 0) {
                r.durationMs = kept;
                r.sizeBytes = f.length();
                r.time = r.time + cut;
                st.update(r);
                Diag.log(c, "رد", "قصّيت الرنين " + cut + "مل من أول التسجيل — المدة " + before + " ← " + kept + "مل");
            }
        } catch (Throwable t) {
            Diag.log(c, "رد", "تعذّر قص الرنين (" + t.getMessage() + ") — التسجيل كامل");
        }
        return r;
    }

    /**
     * مكالمة خط بدون رقم (أندرويد ما عطاش الرقم): ناخذوه من سجل المكالمات،
     * وبعدين اسم الجهة من جهات الاتصال. كل تسجيل باسم صاحبه.
     */
    static void fillFromCallLog(Context c, Store st, Rec r, long since) {
        try {
            if (r.number == null || r.number.isEmpty()) {
                for (int i = 0; i < 8 && (r.number == null || r.number.isEmpty()); i++) {
                    try (android.database.Cursor cur = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                            new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.CACHED_NAME},
                            android.provider.CallLog.Calls.DATE + ">=?", new String[]{String.valueOf(since - 90_000)},
                            android.provider.CallLog.Calls.DATE + " DESC")) {
                        if (cur != null && cur.moveToFirst()) {
                            r.number = cur.getString(0);
                            String cached = cur.getString(1);
                            if (cached != null && !cached.isEmpty() && (r.name == null || r.name.isEmpty() || "مكالمة".equals(r.name))) r.name = cached;
                        }
                    }
                    if (r.number == null || r.number.isEmpty()) Thread.sleep(250);
                }
            }
            if (r.number != null && !r.number.isEmpty() && (r.name == null || r.name.isEmpty() || "مكالمة".equals(r.name) || r.name.equals(r.number))) {
                String nm = Contacts.nameFor(c, r.number);
                if (nm != null && !nm.isEmpty()) r.name = nm;
            }
            // الشريحة اللي طلعت منها المكالمة (أو جت عليها)
            for (int i = 0; i < 8 && (r.sim == null || r.sim.isEmpty()); i++) {
                String acc = Sims.accountFromCallLog(c, r.number, since, 120_000);
                if (acc != null) r.sim = acc; else Thread.sleep(250);
            }
            if (r.sim != null && !r.sim.isEmpty()) {
                Sims.Info si = Sims.forAccount(c, r.sim);
                Diag.log(c, "شريحة", "المكالمة على الشريحة " + (si == null ? "؟" : si.slot + " " + si.carrier + (si.number.isEmpty() ? "" : " " + si.number)));
            }
            st.update(r);
        } catch (Throwable t) {
            Diag.log(c, "اسم", "ما قدرتش نجيب الرقم من سجل المكالمات: " + t.getClass().getSimpleName());
        }
    }

    /**
     * تسجيلات الخط القديمة اللي انحفظت بلا رقم (قبل 0.97): نلقوا مكالمتها في سجل المكالمات بالوقت
     * ونكملوا الرقم والاسم. يرجع عدد اللي اتصلحوا.
     */
    static int backfillOld(Context c, Store st) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.READ_CALL_LOG)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return 0;
        int fixed = 0;
        java.util.Set<Long> used = new java.util.HashSet<>();
        for (Rec r : st.all()) {
            if (r.external || r.time <= 0 || !"خط".equals(r.source) || (r.number != null && !r.number.isEmpty())) continue;
            String num = null, cached = null; long best = Long.MAX_VALUE, bestDate = 0;
            int want = r.incoming ? android.provider.CallLog.Calls.INCOMING_TYPE : android.provider.CallLog.Calls.OUTGOING_TYPE;
            try (android.database.Cursor cur = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                    new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.CACHED_NAME,
                            android.provider.CallLog.Calls.DATE, android.provider.CallLog.Calls.TYPE},
                    android.provider.CallLog.Calls.DATE + " BETWEEN ? AND ?",
                    new String[]{String.valueOf(r.time - 180_000), String.valueOf(r.time + 60_000)}, null)) {
                while (cur != null && cur.moveToNext()) {
                    long d = cur.getLong(2);
                    if (used.contains(d)) continue;
                    long diff = Math.abs(d - r.time) + (cur.getInt(3) == want ? 0 : 600_000);
                    if (diff < best) { best = diff; num = cur.getString(0); cached = cur.getString(1); bestDate = d; }
                }
            } catch (Throwable t) { return fixed; }
            if (num == null || num.isEmpty() || best > 600_000) continue;
            used.add(bestDate);
            String nm = Contacts.nameFor(c, num);
            if (nm == null || nm.isEmpty()) nm = cached;
            boolean generic = !Names.realName(r);
            if (st.setCaller(r.file, num, generic ? nm : null)) fixed++;
        }
        if (fixed > 0) Diag.log(c, "اسم", "كمّلت أرقام " + fixed + " تسجيل خط قديم من سجل المكالمات");
        return fixed;
    }

    /** تسجيلات الخط اللي انحفظت قبل 1.00 بدون الشريحة: نلقوها في سجل المكالمات بالوقت والرقم. */
    static int backfillSims(Context c, Store st) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.READ_CALL_LOG)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return 0;
        int fixed = 0;
        for (Rec r : st.all()) {
            if (r.external || r.time <= 0 || !"خط".equals(r.source) || (r.sim != null && !r.sim.isEmpty())) continue;
            String acc = Sims.accountFromCallLog(c, r.number, r.time, 180_000);
            if (acc != null && st.setSim(r.file, acc)) fixed++;
        }
        if (fixed > 0) Diag.log(c, "شريحة", "حطّيت الشريحة على " + fixed + " تسجيل خط قديم من سجل المكالمات");
        return fixed;
    }
}
