package ly.emad.munazzif;

import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Email;
import android.provider.ContactsContract.CommonDataKinds.Note;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.Photo;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.RawContacts;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** أسماء وهمية للتجارب. */
final class Seed {
    private Seed() { }

    static void wipe(Context c) {
        ContentResolver cr = c.getContentResolver();
        Uri u = RawContacts.CONTENT_URI.buildUpon().appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true").build();
        cr.delete(u, RawContacts._ID + ">0", null);
    }

    static byte[] photo() {
        Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(Color.rgb(217, 180, 108));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return o.toByteArray();
    }

    static long add(Context c, String name, String acctType, String acctName, String email, boolean photo, String note, String... nums) throws Exception {
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        ops.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, acctType).withValue(RawContacts.ACCOUNT_NAME, acctName).build());
        if (name != null)
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE).withValue(StructuredName.DISPLAY_NAME, name).build());
        for (String n : nums)
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, n).withValue(Phone.TYPE, Phone.TYPE_MOBILE).build());
        if (email != null)
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, Email.CONTENT_ITEM_TYPE).withValue(Email.ADDRESS, email).build());
        if (note != null)
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, Note.CONTENT_ITEM_TYPE).withValue(Note.NOTE, note).build());
        if (photo)
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, Photo.CONTENT_ITEM_TYPE).withValue(Photo.PHOTO, photo()).build());
        return ContentUris.parseId(c.getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops)[0].uri);
    }

    static long local(Context c, String name, String... nums) throws Exception { return add(c, name, null, null, null, false, null, nums); }

    /** صورة كل الأسماء: «الاسم: الأرقام مرتبة» مرتبة، باش نقارنوا قبل وبعد. */
    static List<String> snapshot(Context c) {
        Prefs pf = new Prefs(c);
        List<String> l = new ArrayList<>();
        for (Model.Contact m : Book.read(c, pf)) {
            List<String> nums = new ArrayList<>();
            for (Model.Raw r : m.raws) for (Model.Row row : r.rows) nums.add(row.number);
            Collections.sort(nums);
            l.add(m.name + ": " + String.join(" ", nums));
        }
        Collections.sort(l);
        return l;
    }

    static Model.Contact byName(List<Model.Contact> book, String name) {
        for (Model.Contact c : book) if (name.equals(c.name)) return c;
        return null;
    }

    static List<String> nums(Model.Contact c) {
        List<String> l = new ArrayList<>();
        for (Model.Raw r : c.raws) for (Model.Row row : r.rows) l.add(row.number);
        return l;
    }

    static int count(Context c, long contactId, String mime) {
        try (android.database.Cursor cu = c.getContentResolver().query(Data.CONTENT_URI, new String[]{Data._ID},
                Data.CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?", new String[]{String.valueOf(contactId), mime}, null)) {
            return cu == null ? 0 : cu.getCount();
        }
    }
}
