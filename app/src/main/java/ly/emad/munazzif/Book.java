package ly.emad.munazzif;

import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.SyncAdapterType;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.AggregationExceptions;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.Photo;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.RawContacts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** القراءة والكتابة في أسماء الجوال. كل اسم يتكتب في معاملة وحدة: يا كامل يا ولا شي. */
final class Book {
    private Book() { }

    static final String GOOGLE = "com.google", SAMSUNG = "com.osp.app.signin";

    static boolean isSim(String type) { return type != null && type.toLowerCase(Locale.ROOT).contains("sim"); }

    /** الحسابات اللي تقبل الكتابة (جوجل، سامسونج، الجوال…). واتساب وأمثاله: قراية بس. */
    static Set<String> uploadable() {
        Set<String> s = new HashSet<>();
        try {
            for (SyncAdapterType t : ContentResolver.getSyncAdapterTypes())
                if (ContactsContract.AUTHORITY.equals(t.authority) && t.supportsUploading()) s.add(t.accountType);
        } catch (RuntimeException ignored) { }
        return s;
    }

    static boolean writable(String type, Set<String> up, Prefs pf) {
        if (isSim(type)) return false;
        if (GOOGLE.equals(type)) return pf.google;
        if (SAMSUNG.equals(type)) return pf.samsung;
        if (type == null || "vnd.sec.contact.phone".equals(type) || "com.android.localphone".equals(type)
                || "local".equals(type) || "Local Phone Account".equals(type)) return pf.device;
        return pf.device && up.contains(type);
    }

    static List<Model.Contact> read(Context ctx, Prefs pf) {
        ContentResolver cr = ctx.getContentResolver();
        LinkedHashMap<Long, Model.Contact> cs = new LinkedHashMap<>();
        try (Cursor c = cr.query(ContactsContract.Contacts.CONTENT_URI,
                new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                        ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.PHOTO_ID, ContactsContract.Contacts.DISPLAY_NAME_SOURCE},
                null, null, ContactsContract.Contacts._ID)) {
            while (c != null && c.moveToNext()) {
                // اسم ما تكتبش (الجوال يعرض الرقم مكانه) = بدون اسم
                boolean realName = c.getInt(4) > ContactsContract.DisplayNameSources.PHONE;
                Model.Contact m = new Model.Contact(c.getLong(0), realName ? c.getString(1) : "");
                m.lookup = c.getString(2);
                m.hasPhoto = !c.isNull(3) && c.getLong(3) > 0;
                cs.put(m.id, m);
            }
        }
        Set<String> up = uploadable();
        Map<Long, Model.Raw> raws = new HashMap<>();
        try (Cursor c = cr.query(RawContacts.CONTENT_URI,
                new String[]{RawContacts._ID, RawContacts.CONTACT_ID, RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME, RawContacts.VERSION},
                RawContacts.DELETED + "=0", null, RawContacts._ID)) {
            while (c != null && c.moveToNext()) {
                Model.Contact m = cs.get(c.getLong(1));
                if (m == null) continue;
                String type = c.getString(2);
                Model.Raw r = new Model.Raw(c.getLong(0), type, c.getString(3), writable(type, up, pf), isSim(type));
                r.version = c.getInt(4);
                m.raws.add(r);
                raws.put(r.id, r);
            }
        }
        try (Cursor c = cr.query(Data.CONTENT_URI,
                new String[]{Data._ID, Data.RAW_CONTACT_ID, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Data.IS_SUPER_PRIMARY},
                Data.MIMETYPE + "=?", new String[]{Phone.CONTENT_ITEM_TYPE}, Data._ID)) {
            while (c != null && c.moveToNext()) {
                Model.Raw r = raws.get(c.getLong(1));
                if (r == null) continue;
                r.rows.add(new Model.Row(c.getLong(0), c.getString(2), c.getInt(3), c.getString(4), c.getInt(5) != 0));
            }
        }
        return new ArrayList<>(cs.values());
    }

    /** حساب الجوال المحلي (سامسونج يستعمل vnd.sec.contact.phone). */
    static String[] localAccount(List<Model.Contact> book) {
        for (Model.Contact c : book) for (Model.Raw r : c.raws)
            if ("vnd.sec.contact.phone".equals(r.accountType)) return new String[]{r.accountType, r.accountName};
        return new String[]{null, null};
    }

    static byte[] photo(ContentResolver cr, long contactId) {
        Uri u = Uri.withAppendedPath(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId),
                ContactsContract.Contacts.Photo.CONTENT_DIRECTORY);
        try (Cursor c = cr.query(u, new String[]{ContactsContract.Contacts.Photo.PHOTO}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getBlob(0);
        } catch (RuntimeException ignored) { }
        return null;
    }

    static int safeType(int type, String label) {
        if (type == Phone.TYPE_CUSTOM && (label == null || label.isEmpty())) return Phone.TYPE_MOBILE;
        return type <= 0 && (label == null || label.isEmpty()) ? Phone.TYPE_MOBILE : type;
    }

    /** يطبّق تغيير اسم واحد في معاملة وحدة، ويرجّع اللي يلزم للتراجع. */
    static Journal.Entry apply(Context ctx, Plan.Change ch, String[] local) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        List<int[]> marks = new ArrayList<>(); // [index of op in ch.ops, index in batch]
        Journal.Entry e = new Journal.Entry();
        e.contactId = ch.contact.id;
        e.name = ch.contact.name;
        for (int i = 0; i < ch.ops.size(); i++) {
            Plan.Op o = ch.ops.get(i);
            if (o instanceof Plan.Update) {
                Plan.Update u = (Plan.Update) o;
                ops.add(ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI, u.dataId))
                        .withValue(Phone.NUMBER, u.to).build());
                e.undo.add(Journal.op("upd").put("data", u.dataId).put("from", u.from));
                e.raws.add(u.rawId);
            } else if (o instanceof Plan.Delete) {
                Plan.Delete d = (Plan.Delete) o;
                ops.add(ContentProviderOperation.newDelete(ContentUris.withAppendedId(Data.CONTENT_URI, d.row.id)).build());
                e.undo.add(Journal.op("del").put("raw", d.rawId).put("num", d.row.number).put("type", d.row.type)
                        .put("label", d.row.label == null ? "" : d.row.label).put("sp", d.row.superPrimary));
                e.raws.add(d.rawId);
            } else if (o instanceof Plan.Insert) {
                Plan.Insert in = (Plan.Insert) o;
                marks.add(new int[]{e.undo.size(), ops.size()});
                ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                        .withValue(Data.RAW_CONTACT_ID, in.rawId).withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                        .withValue(Phone.NUMBER, in.number).withValue(Phone.TYPE, safeType(in.type, in.label))
                        .withValue(Phone.LABEL, in.label).build());
                e.undo.add(Journal.op("ins"));
                e.raws.add(in.rawId);
            } else if (o instanceof Plan.SetName) {
                Plan.SetName sn = (Plan.SetName) o;
                marks.add(new int[]{e.undo.size(), ops.size()});
                ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI)
                        .withValue(Data.RAW_CONTACT_ID, sn.rawId).withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                        .withValue(StructuredName.DISPLAY_NAME, sn.name).build());
                e.undo.add(Journal.op("ins"));
                e.raws.add(sn.rawId);
            } else if (o instanceof Plan.NewContact) {
                Plan.NewContact n = (Plan.NewContact) o;
                String at = n.accountType, an = n.accountName;
                if (at == null && n.accountName == null && local != null) { at = local[0]; an = local[1]; }
                int idx = ops.size();
                marks.add(new int[]{e.undo.size(), idx});
                ops.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                        .withValue(RawContacts.ACCOUNT_TYPE, at).withValue(RawContacts.ACCOUNT_NAME, an).build());
                e.undo.add(Journal.op("new").put("name", n.name));
                ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, idx)
                        .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE).withValue(StructuredName.DISPLAY_NAME, n.name).build());
                for (String num : n.numbers)
                    ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, idx)
                            .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, num)
                            .withValue(Phone.TYPE, safeType(n.type, n.label)).withValue(Phone.LABEL, n.label).build());
                if (n.photoFromContact >= 0) {
                    byte[] ph = photo(cr, n.photoFromContact);
                    if (ph != null)
                        ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, idx)
                                .withValue(Data.MIMETYPE, Photo.CONTENT_ITEM_TYPE).withValue(Photo.PHOTO, ph).build());
                }
                for (long keep : n.keepApartFrom)
                    ops.add(ContentProviderOperation.newUpdate(AggregationExceptions.CONTENT_URI)
                            .withValue(AggregationExceptions.TYPE, AggregationExceptions.TYPE_KEEP_SEPARATE)
                            .withValue(AggregationExceptions.RAW_CONTACT_ID1, keep)
                            .withValueBackReference(AggregationExceptions.RAW_CONTACT_ID2, idx).build());
            }
        }
        if (ops.isEmpty()) return e;
        ContentProviderResult[] res = cr.applyBatch(ContactsContract.AUTHORITY, ops);
        for (int[] m : marks) {
            Uri u = res[m[1]].uri;
            long id = u == null ? -1 : ContentUris.parseId(u);
            Journal.Op jo = e.undo.get(m[0]);
            if ("new".equals(jo.kind)) { jo.put("raw", id); e.raws.add(id); }
            else jo.put("data", id);
        }
        for (long r : e.raws) e.snap.put(r, snapshot(cr, r));
        return e;
    }

    /** بصمة أرقام السجل واسمه: نقارنوا بيها قبل التراجع باش ما نمسحوش تعديل درته بيدك. */
    static String snapshot(ContentResolver cr, long rawId) {
        List<String> l = new ArrayList<>();
        try (Cursor c = cr.query(Data.CONTENT_URI, new String[]{Data.MIMETYPE, Phone.NUMBER, StructuredName.DISPLAY_NAME},
                Data.RAW_CONTACT_ID + "=? AND (" + Data.MIMETYPE + "=? OR " + Data.MIMETYPE + "=?)",
                new String[]{String.valueOf(rawId), Phone.CONTENT_ITEM_TYPE, StructuredName.CONTENT_ITEM_TYPE}, null)) {
            while (c != null && c.moveToNext()) {
                boolean ph = Phone.CONTENT_ITEM_TYPE.equals(c.getString(0));
                l.add((ph ? "p:" + c.getString(1) : "n:" + c.getString(2)));
            }
        }
        if (l.isEmpty() && !rawExists(cr, rawId)) return "gone";
        Collections.sort(l);
        return String.join("|", l);
    }

    static boolean rawExists(ContentResolver cr, long rawId) {
        try (Cursor c = cr.query(RawContacts.CONTENT_URI, new String[]{RawContacts._ID},
                RawContacts._ID + "=? AND " + RawContacts.DELETED + "=0", new String[]{String.valueOf(rawId)}, null)) {
            return c != null && c.moveToFirst();
        }
    }

    /** اسم تعدّل بعد التنظيف؟ */
    static boolean changedSince(ContentResolver cr, Journal.Entry e) {
        for (Map.Entry<Long, String> s : e.snap.entrySet())
            if (!s.getValue().equals(snapshot(cr, s.getKey()))) return true;
        return false;
    }

    /** يرجّع اسم واحد زي ما كان. */
    static void undo(Context ctx, Journal.Entry e) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        for (int i = e.undo.size() - 1; i >= 0; i--) {
            Journal.Op o = e.undo.get(i);
            switch (o.kind) {
                case "upd":
                    ops.add(ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI, o.l("data")))
                            .withValue(Phone.NUMBER, o.s("from")).build());
                    break;
                case "del": {
                    String label = o.s("label");
                    ContentProviderOperation.Builder b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                            .withValue(Data.RAW_CONTACT_ID, o.l("raw")).withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                            .withValue(Phone.NUMBER, o.s("num")).withValue(Phone.TYPE, safeType((int) o.l("type"), label))
                            .withValue(Phone.LABEL, label.isEmpty() ? null : label);
                    if (o.b("sp")) b.withValue(Data.IS_PRIMARY, 1).withValue(Data.IS_SUPER_PRIMARY, 1);
                    ops.add(b.build());
                    break;
                }
                case "ins":
                    if (o.l("data") > 0) ops.add(ContentProviderOperation.newDelete(ContentUris.withAppendedId(Data.CONTENT_URI, o.l("data"))).build());
                    break;
                case "new":
                    if (o.l("raw") > 0) ops.add(ContentProviderOperation.newDelete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, o.l("raw"))).build());
                    break;
                default:
            }
        }
        if (!ops.isEmpty()) cr.applyBatch(ContactsContract.AUTHORITY, ops);
    }
}
