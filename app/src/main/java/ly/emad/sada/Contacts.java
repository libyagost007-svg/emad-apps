package ly.emad.sada;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.text.TextUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * اسم جهة الاتصال للرقم.
 * قبل 1.00 كان يسأل أندرويد على كل رقم (PhoneLookup)، والإجابة الفاضية تنحفظ في ذاكرة الشاشة طول ما الخدمة شغالة:
 * لو الشاشة انفتحت قبل ما يتعطى إذن جهات الاتصال (والطلب لسه على الشاشة) كل الأرقام تنحفظ «بلا اسم» وما ترجعش أبداً.
 * وأرقام ليبية تنكتب بصيغ مختلفة (+218 / 00218 / 09) وأندرويد ما يطابقهاش دايماً.
 * توا: نقروا كل أرقام جهات الاتصال مرة وحدة في فهرس بمفتاح الرقم الليبي (بدون كود وبدون صفر)،
 * ونعاودوا نبنوه لما يتعطى الإذن أو تتغير جهات الاتصال.
 */
public class Contacts {

    private static volatile Map<String, String> index;
    private static volatile boolean indexHadPermission;
    private static volatile long builtAt;
    private static volatile int version;
    private static android.database.ContentObserver observer;

    static boolean allowed(Context c) {
        return androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.READ_CONTACTS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** رقم الفهرس الحالي: يتغير لما يتبنى من جديد (الشاشة تمسح ذاكرة الأسماء). */
    static int version(Context c) { ensure(c); return version; }

    private static synchronized void ensure(Context c) {
        boolean ok = allowed(c);
        if (index != null && ok == indexHadPermission && System.currentTimeMillis() - builtAt < 10 * 60_000L) return;
        Map<String, String> m = new HashMap<>();
        if (ok) {
            try (Cursor cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER,
                            ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME},
                    null, null, null)) {
                while (cur != null && cur.moveToNext()) {
                    String name = cur.getString(2);
                    if (TextUtils.isEmpty(name)) continue;
                    for (int col = 0; col < 2; col++) {
                        String k = Phone.key(cur.getString(col));
                        if (k.length() >= 6) {
                            m.putIfAbsent(k, name);
                            if (k.length() > 9) m.putIfAbsent(k.substring(k.length() - 9), name);
                        }
                    }
                }
            } catch (Throwable t) {
                Diag.log(c, "اسم", "ما قدرتش نقرا جهات الاتصال: " + t.getClass().getSimpleName());
            }
            watch(c);
        }
        index = m;
        indexHadPermission = ok;
        builtAt = System.currentTimeMillis();
        version++;
        Diag.log(c, "اسم", ok ? "فهرس جهات الاتصال: " + m.size() + " رقم" : "إذن جهات الاتصال مقفول: الأسماء ما تبانش");
    }

    private static void watch(Context c) {
        if (observer != null) return;
        try {
            final Context app = c.getApplicationContext();
            observer = new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())) {
                @Override public void onChange(boolean self) { builtAt = 0; }
            };
            app.getContentResolver().registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer);
        } catch (Throwable ignore) {}
    }

    /** من الفهرس اللي في الذاكرة بس (بدون بحث أندرويد البطيء): سريع حتى مع آلاف الأرقام. */
    static String lookupIndex(Context ctx, String number) {
        if (TextUtils.isEmpty(number)) return null;
        String k = Phone.key(number);
        if (k.length() < 6) return null;
        ensure(ctx);
        Map<String, String> m = index;
        String nm = m == null ? null : m.get(k);
        if (nm == null && m != null && k.length() > 9) nm = m.get(k.substring(k.length() - 9));
        return nm;
    }

    /** اسم جهة الاتصال للرقم، أو null لو مش محفوظ (أو الإذن مقفول). */
    public static String lookup(Context ctx, String number) {
        if (TextUtils.isEmpty(number)) return null;
        String k = Phone.key(number);
        if (k.length() < 6) return null;
        ensure(ctx);
        Map<String, String> m = index;
        String nm = m == null ? null : m.get(k);
        if (nm == null && m != null && k.length() > 9) nm = m.get(k.substring(k.length() - 9));
        if (nm == null && indexHadPermission) nm = phoneLookup(ctx, number); // احتياط: مطابقة أندرويد نفسه
        return nm;
    }

    private static String phoneLookup(Context ctx, String number) {
        try {
            Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
            try (Cursor c = ctx.getContentResolver().query(uri, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    String name = c.getString(0);
                    if (!TextUtils.isEmpty(name)) return name;
                }
            }
        } catch (Throwable ignore) {}
        return null;
    }

    /** للتوافق: اسم جهة الاتصال، أو الرقم نفسه لو ما لقيناش. */
    public static String nameFor(Context ctx, String number) {
        String nm = lookup(ctx, number);
        return nm != null ? nm : number;
    }
}
