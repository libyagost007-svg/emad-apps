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
    /** كل جهات الاتصال مرة واحدة (آخر 9 أرقام → الاسم) بدل البحث عن كل رقم لحاله. */
    private static volatile java.util.Map<String, String> book;

    static String tail(String n) {
        String d = Parse.norm(n).replaceAll("[^0-9]", "");
        return d.length() > 9 ? d.substring(d.length() - 9) : d;
    }

    static void preload(Context c) {
        if (book != null || !can(c)) return;
        java.util.Map<String, String> m = new java.util.HashMap<>();
        try (Cursor cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME}, null, null, null)) {
            while (cur != null && cur.moveToNext()) {
                String num = cur.getString(0), nm = cur.getString(1);
                if (num == null || nm == null) continue;
                String k = tail(num);
                if (k.length() >= 6 && !m.containsKey(k)) m.put(k, nm);
            }
        } catch (Exception e) { return; }
        book = m;
    }

    static String name(Context c, String address) {
        if (address == null || address.isEmpty()) return null;
        String hit = cache.get(address);
        if (hit != null) return hit.equals(NONE) ? null : hit;
        String name = null;
        java.util.Map<String, String> b = book;
        if (b != null && Parse.isPhoneNumber(address)) {
            name = b.get(tail(address));
            cache.put(address, name == null ? NONE : name);
            return name;
        }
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

    static void clear() { cache.clear(); book = null; }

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
