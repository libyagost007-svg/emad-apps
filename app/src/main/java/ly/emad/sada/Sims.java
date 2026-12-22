package ly.emad.sada;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * الشريحة اللي طلعت منها مكالمة الخط (أو جت عليها): من PHONE_ACCOUNT_ID في سجل المكالمات
 * ← حساب الاتصال في أندرويد ← الشريحة (الفتحة، الشركة، اللون، ورقم الخط لو الشريحة تعطيه).
 */
public final class Sims {
    private Sims() {}

    /** طريقة العرض في القائمة (الإعدادات > عرض الخط). */
    static final int SHOW_BOTH = 0, SHOW_NUMBER = 1, SHOW_ICON = 2, SHOW_NONE = 3;

    public static final class Info {
        public int slot;          // 1 أو 2 (0 = مش معروف)
        public String carrier = "";
        public String number = ""; // رقم الخط نفسه (09xxxxxxxx) لو متوفر
        public int color;
    }

    private static final Map<String, Info> CACHE = new ConcurrentHashMap<>();
    private static volatile long builtAt;

    /** يرجع الشريحة لحساب الاتصال، أو null لو ما عرفناهاش. */
    static Info forAccount(Context c, String acc) {
        if (acc == null || acc.isEmpty()) return null;
        if (System.currentTimeMillis() - builtAt > 10 * 60_000L) rebuild(c);
        Info i = CACHE.get(acc);
        if (i == null && CACHE.size() == 1) {
            // شريحة وحدة شغالة بس: أكيد هي (بعض الأجهزة تكتب في السجل رقم ثاني للحساب)
            i = CACHE.values().iterator().next();
        }
        return i;
    }

    static synchronized void rebuild(Context c) {
        CACHE.clear();
        builtAt = System.currentTimeMillis();
        try {
            android.telecom.TelecomManager tm = (android.telecom.TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            android.telephony.TelephonyManager tel = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            android.telephony.SubscriptionManager sm = (android.telephony.SubscriptionManager) c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            if (tm == null) return;
            for (android.telecom.PhoneAccountHandle h : tm.getCallCapablePhoneAccounts()) {
                Info i = new Info();
                android.telecom.PhoneAccount pa = null;
                try { pa = tm.getPhoneAccount(h); } catch (Throwable ignore) {}
                int subId = -1;
                if (android.os.Build.VERSION.SDK_INT >= 30 && tel != null) {
                    try { subId = tel.getSubscriptionId(h); } catch (Throwable ignore) {}
                }
                if (subId < 0) try { subId = Integer.parseInt(h.getId()); } catch (Throwable ignore) {}
                android.telephony.SubscriptionInfo si = null;
                if (sm != null && subId >= 0) try { si = sm.getActiveSubscriptionInfo(subId); } catch (Throwable ignore) {}
                if (si != null) {
                    i.slot = si.getSimSlotIndex() + 1;
                    CharSequence cn = si.getDisplayName();
                    if (cn == null || cn.length() == 0) cn = si.getCarrierName();
                    i.carrier = cn == null ? "" : cn.toString();
                    i.color = si.getIconTint();
                    i.number = lineNumber(c, sm, si);
                }
                if (pa != null) {
                    if (i.carrier.isEmpty() && pa.getLabel() != null) i.carrier = pa.getLabel().toString();
                    if (i.color == 0) i.color = pa.getHighlightColor();
                    if (i.number.isEmpty()) {
                        android.net.Uri a = pa.getSubscriptionAddress() != null ? pa.getSubscriptionAddress() : pa.getAddress();
                        if (a != null && a.getSchemeSpecificPart() != null) i.number = Phone.local(a.getSchemeSpecificPart());
                    }
                }
                if (i.color == 0 || (i.color & 0xFFFFFF) == 0) i.color = i.slot == 2 ? 0xFF4FC3F7 : 0xFFE0B252;
                if (Phone.digits(i.number).length() < 6) i.number = "";
                CACHE.put(h.getId(), i);
                if (subId >= 0) CACHE.putIfAbsent(String.valueOf(subId), i);
            }
            int n = 0;
            for (Info i : CACHE.values()) if (i.slot == 0) n++;
            if (n > 0) {
                // ما عرفناش الفتحة: نرقموهم بالترتيب
                int k = 1;
                for (Info i : new java.util.LinkedHashSet<>(CACHE.values())) if (i.slot == 0) i.slot = k++;
            }
        } catch (Throwable t) {
            Diag.log(c, "شريحة", "ما قدرتش نقرا الشرائح: " + t.getClass().getSimpleName());
        }
    }

    private static String lineNumber(Context c, android.telephony.SubscriptionManager sm, android.telephony.SubscriptionInfo si) {
        String n = "";
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) n = sm.getPhoneNumber(si.getSubscriptionId());
        } catch (Throwable ignore) {}
        if (n == null || n.isEmpty()) try { n = si.getNumber(); } catch (Throwable ignore) {}
        return n == null || n.isEmpty() ? "" : Phone.local(n);
    }

    /** حساب الاتصال لمكالمة من سجل المكالمات قريبة من وقت التسجيل (ونفس الرقم لو معروف). */
    static String accountFromCallLog(Context c, String number, long timeMs, long windowMs) {
        String best = null; long bestDiff = Long.MAX_VALUE;
        String nk = Phone.key(number);
        try (android.database.Cursor cur = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.DATE, android.provider.CallLog.Calls.PHONE_ACCOUNT_ID},
                android.provider.CallLog.Calls.DATE + " BETWEEN ? AND ?",
                new String[]{String.valueOf(timeMs - windowMs), String.valueOf(timeMs + windowMs)}, null)) {
            while (cur != null && cur.moveToNext()) {
                String acc = cur.getString(2);
                if (acc == null || acc.isEmpty()) continue;
                if (!nk.isEmpty() && !nk.equals(Phone.key(cur.getString(0)))) continue;
                long d = Math.abs(cur.getLong(1) - timeMs);
                if (d < bestDiff) { bestDiff = d; best = acc; }
            }
        } catch (Throwable ignore) {}
        return best;
    }

    /** أيقونة شريحة صغيرة بلون الشريحة ورقم الفتحة جواها. */
    static Drawable icon(Context c, Info i, int sizePx) {
        return new SimDrawable(i.color, String.valueOf(i.slot <= 0 ? "" : i.slot), sizePx);
    }

    /** النص اللي يتعرض جنب الأيقونة حسب الإعداد. */
    static String label(Info i, int mode) {
        if (mode == SHOW_NONE || mode == SHOW_ICON) return "";
        if (!i.number.isEmpty()) return i.number;
        return mode == SHOW_NUMBER ? "" : i.carrier;
    }

    /** الأيقونة تبان؟ (رقم بس، والرقم مش معروف ← الأيقونة بروحها) */
    static boolean showIcon(Info i, int mode) {
        if (mode == SHOW_NONE) return false;
        if (mode == SHOW_NUMBER) return i.number.isEmpty();
        return true;
    }

    private static final class SimDrawable extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String label;
        private final int size;

        SimDrawable(int color, String label, int size) {
            this.label = label;
            this.size = size;
            fill.setColor(color | 0xFF000000);
            text.setColor(0xFF15120C);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setTextSize(size * 0.55f);
        }

        @Override public int getIntrinsicWidth() { return (int) (size * 0.78f); }
        @Override public int getIntrinsicHeight() { return size; }

        @Override public void draw(Canvas cv) {
            RectF b = new RectF(getBounds());
            float w = b.width(), h = b.height(), r = w * 0.16f, cut = w * 0.32f;
            Path p = new Path();
            p.moveTo(b.left + r, b.top);
            p.lineTo(b.right - cut, b.top);
            p.lineTo(b.right, b.top + cut);
            p.lineTo(b.right, b.bottom - r);
            p.quadTo(b.right, b.bottom, b.right - r, b.bottom);
            p.lineTo(b.left + r, b.bottom);
            p.quadTo(b.left, b.bottom, b.left, b.bottom - r);
            p.lineTo(b.left, b.top + r);
            p.quadTo(b.left, b.top, b.left + r, b.top);
            p.close();
            cv.drawPath(p, fill);
            Paint.FontMetrics fm = text.getFontMetrics();
            cv.drawText(label, b.centerX(), b.centerY() + h * 0.06f - (fm.ascent + fm.descent) / 2f, text);
        }

        @Override public void setAlpha(int a) { fill.setAlpha(a); text.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
