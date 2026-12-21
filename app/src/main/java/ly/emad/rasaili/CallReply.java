package ly.emad.rasaili;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.app.role.RoleManager;
import android.content.pm.PackageManager;
import android.os.Build;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * «رفض مع رسالة» من رسائلي.
 *
 * «رفض مع رسالة» متاع شاشة الاتصال يبعتها الجوال نفسه (Telecom) من غير طلب تقرير تسليم، فما يجيش لها تقرير.
 * هنا: لما تجي مكالمة يطلع زر صغير فوق شاشتها؛ تضغطه وتختار الرد، والتطبيق يرفض المكالمة
 * (TelecomManager.endCall بإذن «الرد على المكالمات») ويبعت الرد بنفسه من نفس خط المكالمة بطلب تقرير تسليم.
 * رقم المتصل يجي من بث حالة الهاتف (PHONE_STATE) بإذن «سجل المكالمات».
 */
final class CallReply {
    private CallReply() { }

    static final String ON = "call_reply", LIST = "call_replies", POS = "call_reply_y";
    static final String[] DEFAULTS = {
            "لا يمكنني التحدث الآن. اتصل بي لاحقاً؟",
            "سأعاود الاتصال بك.",
            "أنا في اجتماع، نكلمك بعد شوية.",
            "نسوق توا، نكلمك أول ما نوقف.",
            "في الطريق."};

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static View pill;
    private static WindowManager.LayoutParams pillLp;
    static volatile String number;
    static volatile int sub = -1;
    /** اخترت رد للمكالمة هذي: الزر ما يرجعش لين تنتهي. */
    private static volatile boolean handled;
    /** ورقة الردود مفتوحة: الزر يتخبى عشان ما يغطيهاش. */
    static volatile boolean sheetOpen;
    private static long shownAt;

    static boolean enabled(Context c) { return Prefs.on(c, ON, true); }

    static boolean canReject(Context c) {
        return c.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED;
    }

    /** دور «معرّف المتصل والبريد العشوائي»: تيليكوم يعطينا المكالمة ورقمها في نفس اللحظة، قبل ما ترن. */
    static boolean screeningRole(Context c) {
        try {
            RoleManager rm = c.getSystemService(RoleManager.class);
            return rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) && rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
        } catch (Exception e) { return false; }
    }

    /** رقم المتصل: من الدور (فوري)، وإلا من بث حالة الهاتف بإذن «سجل المكالمات» (ممكن يتأخر). */
    static boolean canSeeNumber(Context c) {
        return screeningRole(c) || c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean canOverlay(Context c) { return Settings.canDrawOverlays(c); }

    static boolean ready(Context c) { return canReject(c) && canSeeNumber(c) && canOverlay(c); }

    static List<String> replies(Context c) {
        String s = Prefs.get(c).getString(LIST, null);
        if (s == null) return new ArrayList<>(Arrays.asList(DEFAULTS));
        List<String> out = new ArrayList<>();
        for (String r : s.split("\n")) if (!r.trim().isEmpty()) out.add(r.trim());
        return out;
    }

    static void saveReplies(Context c, List<String> list) {
        StringBuilder b = new StringBuilder();
        for (String r : list) if (r != null && !r.trim().isEmpty()) b.append(r.trim().replace('\n', ' ')).append('\n');
        Prefs.get(c).edit().putString(LIST, b.toString()).apply();
    }

    /** المكالمة ترن: البث يجي مرتين (مرة بالرقم ومرة من غيره)، نحفظ الرقم والخط ونطلّع الزر. */
    static void ringing(Context c, String num, int s) { ringing(c, num, s, false); }

    /**
     * fromScreening: جا من خدمة معرّف المتصل قبل ما ترن، فما نتأكدوش من الرنين. من بث حالة الهاتف
     * (ممكن يوصل متأخر): نطلّع الزر بس لو فيه مكالمة ترن فعلاً توا.
     */
    static void ringing(Context c, String num, int s, boolean fromScreening) {
        if (!fromScreening && !stillRinging(c)) { Log.i("Rasaili", "call ringing ignored (late, nothing rings now)"); return; }
        if (num != null && !num.trim().isEmpty()) number = num.trim();
        if (s >= 0) sub = s;
        boolean on = enabled(c), ok = ready(c);
        Log.i("Rasaili", "call ringing number=" + (number != null) + " sub=" + sub + " on=" + on + " ready=" + ok + " handled=" + handled);
        if (number == null || !on || !ok || handled) return;
        Context app = c.getApplicationContext();
        UI.post(() -> { if (!sheetOpen) showPill(app); watch(app); });
    }

    /** انتهى الرنين (رد أو رفض أو قفل المتصل). */
    static void idle(Context c) {
        number = null;
        sub = -1;
        handled = false;
        Context app = c.getApplicationContext();
        UI.post(() -> { hidePill(app); CallReplyActivity.closeAll(); });
    }

    /**
     * طول ما الزر ظاهر: نتأكد كل شوية إن المكالمة لسه ترن (كل الخطوط)، باش يختفي أول ما ترد أو تنتهي،
     * من غير ما نستنى بث حالة الهاتف اللي ممكن يتأخر.
     */
    private static boolean watching;
    @SuppressWarnings("deprecation")
    private static void watch(Context c) {
        if (watching) return;
        watching = true;
        final long t0 = System.currentTimeMillis();
        UI.postDelayed(new Runnable() {
            int misses;
            boolean seen;
            @Override public void run() {
                boolean ring;
                try { ring = callState(c) == TelephonyManager.CALL_STATE_RINGING; } catch (Exception e) { ring = true; }
                if (ring) seen = true;
                // من معرّف المتصل نجيو قبل الرنين بشوية: ما نحسبوش «ما ترنش» قبل ما نشوفوها ترن (أقصى 8 ثواني)
                if (!seen && System.currentTimeMillis() - t0 < 8000) { UI.postDelayed(this, 600); return; }
                misses = ring ? 0 : misses + 1;
                if (misses >= 2 || System.currentTimeMillis() - shownAt > 3 * 60 * 1000L) {
                    watching = false;
                    Log.i("Rasaili", "call no longer ringing");
                    idle(c);
                    return;
                }
                UI.postDelayed(this, 600);
            }
        }, 800);
    }

    /** حالة كل المكالمات في الجوال (كل الخطوط)، بإذن «حالة الهاتف». */
    @SuppressWarnings("deprecation")
    static int callState(Context c) { return c.getSystemService(TelephonyManager.class).getCallState(); }

    static boolean stillRinging(Context c) {
        try { return callState(c) == TelephonyManager.CALL_STATE_RINGING; } catch (Exception e) { return false; }
    }

    /** الورقة تسكرت من غير رد والمكالمة لسه ترن: الزر يرجع. */
    static void sheetClosed(Context c) {
        sheetOpen = false;
        Context app = c.getApplicationContext();
        if (!handled && number != null && stillRinging(app)) UI.post(() -> showPill(app));
    }

    @SuppressWarnings("deprecation")
    private static void showPill(Context c) {
        if (pill != null || handled || number == null) return;
        Ui.init(c);
        WindowManager wm = c.getSystemService(WindowManager.class);
        int h = c.getResources().getDisplayMetrics().heightPixels;

        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(c, 14);
        v.setPadding(Ui.dp(c, 18), p - 4, Ui.dp(c, 14), p - 4);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF01C1C1E);
        bg.setCornerRadius(Ui.dp(c, 30));
        bg.setStroke(Ui.dp(c, 1), 0x40FFFFFF);
        v.setBackground(bg);
        v.setElevation(Ui.dp(c, 10));

        View dot = new Icons(c, Icons.SEND, 0xFF1C1C1E);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(0xFF1AAB93);
        dot.setBackground(ring);
        int d = Ui.dp(c, 36);
        dot.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
        v.addView(dot, new LinearLayout.LayoutParams(d, d));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 4), 0);
        TextView t = new TextView(c);
        t.setText("رفض مع رسالة");
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(15);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        TextView s = new TextView(c);
        s.setText("من رسائلي · بتقرير تسليم");
        s.setTextColor(0xFF8FE3D3);
        s.setTextSize(11.5f);
        col.addView(t);
        col.addView(s);
        v.addView(col);
        v.setContentDescription("رفض مع رسالة من رسائلي");

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                // FLAG_SHOW_WHEN_LOCKED: يطلع فوق شاشة المكالمة حتى والجوال مقفول (لما شاشة المكالمة تغطي القفل)
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = Prefs.get(c).getInt(POS, (int) (h * 0.30f));
        lp.setTitle("RasailiCallReply");

        // ضغطة: تفتح الردود. سحب لفوق/لتحت: يبعد الزر عن أزرار المكالمة، ويتذكر مكانه
        final float slop = Ui.dp(c, 8);
        v.setOnTouchListener(new View.OnTouchListener() {
            float y0; int lp0; boolean drag;
            @Override public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: y0 = e.getRawY(); lp0 = lp.y; drag = false; return true;
                    case MotionEvent.ACTION_MOVE:
                        float dy = e.getRawY() - y0;
                        if (!drag && Math.abs(dy) > slop) drag = true;
                        if (drag) {
                            lp.y = Math.max(0, Math.min(h - Ui.dp(c, 120), lp0 - (int) dy));
                            try { wm.updateViewLayout(view, lp); } catch (Exception ignored) { }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (drag) Prefs.get(c).edit().putInt(POS, lp.y).apply();
                        else { view.performClick(); open(c); }
                        return true;
                }
                return false;
            }
        });
        try {
            wm.addView(v, lp);
            pill = v;
            pillLp = lp;
            shownAt = System.currentTimeMillis();
            Log.i("Rasaili", "call reply button shown");
        } catch (Exception e) {
            Log.w("Rasaili", "call reply button failed: " + e);
        }
    }

    private static void hidePill(Context c) {
        if (pill == null) return;
        try { c.getSystemService(WindowManager.class).removeViewImmediate(pill); } catch (Exception ignored) { }
        pill = null;
        pillLp = null;
        Log.i("Rasaili", "call reply button hidden");
    }

    private static void open(Context c) {
        String num = number;
        if (num == null) return;
        sheetOpen = true;
        hidePill(c);
        Intent i = new Intent(c, CallReplyActivity.class)
                .putExtra("number", num).putExtra("sub", sub)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try { c.startActivity(i); } catch (Exception e) { Log.w("Rasaili", "call reply sheet failed: " + e); }
    }

    // ---------- علامة «رد على مكالمة رفضتها» في سجل التسليم والمحادثة ----------
    private static final String MARK_LOG = "call_reply_logs", MARK_MSG = "call_reply_msgs";

    static void mark(Context c, long lid, android.net.Uri uri) {
        long mid = -1;
        try { if (uri != null) mid = android.content.ContentUris.parseId(uri); } catch (Exception ignored) { }
        add(c, MARK_LOG, lid);
        add(c, MARK_MSG, mid);
    }

    private static void add(Context c, String key, long id) {
        if (id < 0) return;
        java.util.Set<String> s = new java.util.LinkedHashSet<>(Prefs.get(c).getStringSet(key, new java.util.HashSet<>()));
        s.add(String.valueOf(id));
        while (s.size() > 300) s.remove(s.iterator().next());
        Prefs.get(c).edit().putStringSet(key, s).apply();
    }

    static boolean isReplyLog(Context c, long lid) {
        return lid >= 0 && Prefs.get(c).getStringSet(MARK_LOG, java.util.Collections.emptySet()).contains(String.valueOf(lid));
    }

    static boolean isReplyMsg(Context c, long mid) {
        return mid >= 0 && Prefs.get(c).getStringSet(MARK_MSG, java.util.Collections.emptySet()).contains(String.valueOf(mid));
    }

    /** يرفض المكالمة اللي ترن (بإذن «الرد على المكالمات»). */
    @SuppressWarnings("deprecation")
    static boolean reject(Context c) {
        try {
            TelecomManager tm = c.getSystemService(TelecomManager.class);
            boolean ok = tm != null && tm.endCall();
            Log.i("Rasaili", "call reject endCall=" + ok);
            return ok;
        } catch (Exception e) {
            Log.w("Rasaili", "call reject failed: " + e);
            return false;
        }
    }

    /** يرفض المكالمة ويبعت الرد من رسائلي (من نفس خط المكالمة) بطلب تقرير تسليم. */
    static void rejectAndReply(Context c, String num, int s, String text) {
        Context app = c.getApplicationContext();
        handled = true;
        sheetOpen = false;
        UI.post(() -> hidePill(app));
        boolean rejected = reject(app);
        int line = s >= 0 ? s : Sims.forAddress(app, num);
        Receivers.BG.execute(() -> {
            long id = Sms.send(app, num, text, line, true);
            Log.i("Rasaili", "call reply sent id=" + id + " sub=" + line + " rejected=" + rejected);
        });
        Ui.toast(app, rejected ? "رفضنا المكالمة وانبعت الرد · تقرير التسليم يجيك"
                : "انبعت الرد · ما قدرناش نرفض المكالمة، ارفضها من الشاشة");
    }
}
