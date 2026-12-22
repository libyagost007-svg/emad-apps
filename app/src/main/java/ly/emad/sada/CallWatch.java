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

    public static void beginOutgoing() { outgoing = true; answerAt = 0; sawCallUi = false; lastScan = 0; }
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

    private static boolean take(Context c, CharSequence t) {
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
     * آخر المكالمة الصادرة: ينقص الرنين من أول الملف (يبقي 0.3 ث قبل الرد احتياطاً).
     * لو ما شفناش رد أبداً وعرفنا إن الجهاز يورّي العدّاد → المكالمة ما تمّش الرد عليها فننسوها.
     * يرجع null لو التسجيل انمسح.
     */
    static Rec finishOutgoing(Context c, Store st, Rec r, long recStartMs) {
        outgoing = false;
        if (r == null) return null;
        long ans = answerAt;
        if (ans == 0) {
            if (sawCallUi && st.answerSeenEver()) {
                Diag.log(c, "رد", "مكالمة صادرة ما تمّش الرد عليها — ما انحفظتش (كانت رنين بس)");
                st.delete(r);
                return null;
            }
            Diag.log(c, "رد", "ما قدرتش نحدد لحظة الرد — التسجيل كامل من الطلب");
            return r;
        }
        long cut = ans - recStartMs - 300;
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
}
