package ly.emad.rasaili;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;

import java.util.List;

/**
 * سحب المحادثة يمين لآخر الشاشة: تطلع قائمة الخطوط، والمكالمة تطلع من الخط اللي تختاره.
 * ما فيش مكالمة من غير ما تختار خط، والوقوف قبل الآخر ما يدير شي.
 */
final class CallSwipe {
    private CallSwipe() { }

    static final int REQ_CALL = 41;
    /** بعد ثلث عرض الشاشة السحبة على مهل تتحول اتصال. أسرع من 1500dp في الثانية = نفضة = تبويب. */
    static final float CALL_AT = 1f / 3f, FLICK_DP = 1500f;

    private static String pendingNumber;
    private static int pendingSub = -1;

    /**
     * الرقم اللي ينفع يتصل بيه بالسحب، أو null.
     * ما ينفعش: اسم مرسل بحروف (مصرف، شركة)، رقم قصير أو خدمة، محادثة جماعية، رقم مخفي.
     */
    static String dialable(String address) {
        if (address == null) return null;
        String a = address.trim();
        if (a.isEmpty()) return null;
        if (a.indexOf(',') >= 0 || a.indexOf(';') >= 0 || a.indexOf('|') >= 0) return null; // جماعية
        String d = a.replaceAll("[\\s\\-().\\u200E\\u200F\\u2066-\\u2069]", "");
        if (!d.matches("\\+?[0-9]+")) return null; // فيه حروف: مرسل باسم
        String digits = d.startsWith("+") ? d.substring(1) : d;
        if (digits.length() < 7 || digits.length() > 15) return null; // أرقام قصيرة وخدمات
        if (digits.matches("0+")) return null;
        return d;
    }

    /** الصف متسحب أكثر من ثلث الشاشة: الترك هني = اختيار الخط. */
    static boolean inCallZone(float dragPx, float width) {
        return width > 0 && dragPx >= width * CALL_AT;
    }

    /** السحبة بدت عند حافة الشاشة (مكان سحبة الرجوع): ما تكونش اتصال. */
    static boolean fromEdge(float rawX, float screenWidth, float inset) {
        return rawX < inset || rawX > screenWidth - inset;
    }

    /** السحبة على مهل (مش نفضة سريعة): السريعة ديما تبديل تبويب مهما طالت. */
    static boolean slowEnough(float velocityPxPerSec, float density) {
        return Math.abs(velocityPxPerSec) / Math.max(0.5f, density) < FLICK_DP;
    }

    /** اللي يطلع في الأخضر: الاسم والرقم، أو الرقم بس لو ما فيش اسم غيره. */
    static String who(String name, String number) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.replaceAll("[\\s\\-+]", "").equals(number.replace("+", ""))) return "\u2066" + number + "\u2069";
        return n + " · \u2066" + number + "\u2069";
    }

    /** بعد ما توصل لآخر الشاشة وتترك: قائمة الخطوط النظيفة، والضغط برا يلغي. */
    static void ask(Activity a, String number, String who) {
        List<Sims.Line> lines = Sims.lines(a);
        if (lines.isEmpty()) { dial(a, number); return; }
        int def = Sims.forAddress(a, number);
        Tones.lineSheet(a, def, "اتصال بـ" + who + " عبر ", "اختيار خط الاتصال بـ" + who, sub -> call(a, number, sub));
    }

    static void call(Activity a, String number, int sub) {
        if (a.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            pendingNumber = number;
            pendingSub = sub;
            a.requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQ_CALL);
            return;
        }
        place(a, number, sub);
    }

    /** نتيجة طلب إذن الاتصال: لو وافق نتصل، لو رفض نفتح الرقم في تطبيق الاتصال. */
    static void onPermission(Activity a, int[] r) {
        String n = pendingNumber;
        int sub = pendingSub;
        pendingNumber = null;
        pendingSub = -1;
        if (n == null) return;
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) place(a, n, sub);
        else {
            Ui.toast(a, "لم تمنح إذن الاتصال، لذلك فُتح الرقم في تطبيق الاتصال");
            dial(a, n);
        }
    }

    private static void place(Activity a, String number, int sub) {
        Uri uri = Uri.fromParts("tel", number, null);
        try {
            TelecomManager tm = a.getSystemService(TelecomManager.class);
            PhoneAccountHandle h = handleFor(a, sub);
            Bundle extras = new Bundle();
            if (h != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, h);
            android.util.Log.i("Rasaili", "swipe call: sub=" + sub + " account=" + (h != null));
            tm.placeCall(uri, extras);
        } catch (SecurityException e) {
            dial(a, number);
        } catch (Exception e) {
            android.util.Log.w("Rasaili", "swipe call failed: " + e);
            dial(a, number);
        }
    }

    /** حساب الاتصال الخاص بالشريحة (subId) عشان المكالمة تطلع من الخط اللي اخترته. */
    static PhoneAccountHandle handleFor(Context c, int sub) {
        try {
            TelecomManager tm = c.getSystemService(TelecomManager.class);
            TelephonyManager tel = c.getSystemService(TelephonyManager.class);
            for (PhoneAccountHandle h : tm.getCallCapablePhoneAccounts()) {
                int s;
                if (android.os.Build.VERSION.SDK_INT >= 30) s = tel.getSubscriptionId(h);
                else { try { s = Integer.parseInt(h.getId()); } catch (Exception e) { s = -1; } }
                if (s == sub) return h;
            }
        } catch (Exception ignored) { }
        return null;
    }

    static void dial(Context c, String number) {
        try {
            c.startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) { Ui.toast(c, "لم يُعثر على تطبيق اتصال"); }
    }
}
