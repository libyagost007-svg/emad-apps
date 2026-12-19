package ly.emad.rasaili;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** أسماء جهات الاتصال من أرقامها، مع ذاكرة مؤقتة. */
final class Contacts {
    private Contacts() { }

    private static final ConcurrentHashMap<String, String> cache = new ConcurrentHashMap<>();
    private static final String NONE = "\u0000";

    static boolean can(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    /** اسم جهة الاتصال أو null. */
    static String name(Context c, String address) {
        if (address == null || address.isEmpty()) return null;
        String hit = cache.get(address);
        if (hit != null) return hit.equals(NONE) ? null : hit;
        String name = null;
        if (can(c) && Parse.isPhoneNumber(address)) {
            try (Cursor cur = c.getContentResolver().query(
                    Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)),
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
                if (cur != null && cur.moveToFirst()) name = cur.getString(0);
            } catch (Exception ignored) { }
        }
        cache.put(address, name == null ? NONE : name);
        return name;
    }

    static String display(Context c, String address) {
        String n = name(c, address);
        return n != null ? n : (address == null ? "" : address);
    }

    static void clear() { cache.clear(); }

    static final class Entry { String name, number; public String toString() { return name + "  " + number; } }

    /** كل الأرقام للاقتراحات عند كتابة المستلم. */
    static List<Entry> all(Context c) {
        List<Entry> l = new ArrayList<>();
        if (!can(c)) return l;
        try (Cursor cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)) {
            while (cur != null && cur.moveToNext()) {
                Entry e = new Entry(); e.name = cur.getString(0); e.number = cur.getString(1);
                if (e.number != null) l.add(e);
            }
        } catch (Exception ignored) { }
        return l;
    }
}
