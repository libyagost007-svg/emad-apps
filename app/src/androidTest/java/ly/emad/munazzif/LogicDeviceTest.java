package ly.emad.munazzif;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.Context;
import android.database.Cursor;
import android.provider.ContactsContract.CommonDataKinds.Email;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.Photo;
import android.provider.ContactsContract.Data;
import android.provider.MediaStore;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** تجارب على قاعدة الأسماء الحقيقية في المحاكي، بأسماء وهمية فيها كل الحالات. */
@RunWith(AndroidJUnit4.class)
public class LogicDeviceTest {
    @Rule public GrantPermissionRule perms = GrantPermissionRule.grant(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS);
    Context c;
    Prefs pf;

    @Before public void setUp() {
        c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Seed.wipe(c);
        pf = new Prefs(c);
    }

    void seedAll() throws Exception {
        Seed.local(c, "أحمد المصراتي", "0912345678");
        Seed.local(c, "سالم العبيدي", "+218925550123");
        Seed.local(c, "مكتب الخزينة", "061 222 3344");
        Seed.local(c, "Ali Mansour", "00218 94 555 7788");
        Seed.local(c, "خالد", "0913765064", "+218913765064");
        Seed.local(c, "مكرر", "0913765111", "091 376 5111", "00218913765111");
        Seed.add(c, "محمد الفيتوري", null, null, "m@example.com", true, "ملاحظة", "0913334455", "+218913334455", "0927778899", "00201001234567");
        Seed.local(c, "ليبيانا", "1415", "*123#", "0921234567");
        Seed.local(c, "بلال", "091234567", "0922222222");
        Seed.add(c, "حسن", "vnd.sec.contact.sim", "SIM1", null, false, null, "0915556677");
        Seed.add(c, "واتساب فقط", "com.whatsapp", "WhatsApp", null, false, null, "+218911111111", "+218922222222");
        Seed.local(c, null, "0922223344", "0933334455");
        Seed.local(c, "سعد", "0948889900", "0911119999");
        Seed.local(c, "فتحي بنقازي", "0948889900");
        Seed.local(c, "أحمد", "0911111111", "0922221111");
        Seed.local(c, "أحمد 2", "0955555555");
    }

    List<Journal.Entry> applyAll(Plan.Result r) throws Exception {
        List<Journal.Entry> es = new ArrayList<>();
        List<Plan.Change> all = new ArrayList<>(r.pairs); all.addAll(r.splits); all.addAll(r.decide);
        String[] local = Book.localAccount(State.book == null ? Book.read(c, pf) : State.book);
        for (Plan.Change ch : all) if (ch.selected && !ch.ops.isEmpty()) es.add(Book.apply(c, ch, local));
        return es;
    }

    @Test public void scanFindsEveryCase() throws Exception {
        seedAll();
        List<Model.Contact> book = Book.read(c, pf);
        assertEquals(16, book.size());
        Plan.Result r = Plan.build(book, pf.settings(), null);
        Log.i("munazzif", "pairs=" + r.pairs.size() + " splits=" + r.splits.size() + " decide=" + r.decide.size() + " none=" + r.untouched);
        assertEquals(8, r.pairs.size());     // أحمد المصراتي، سالم، مكتب، علي، مكرر، ليبيانا، فتحي بنقازي، أحمد 2
        assertEquals(2, r.splits.size());    // محمد الفيتوري، أحمد
        assertEquals(4, r.decide.size());    // بلال، حسن، بدون اسم، سعد (واتساب ما يطلعش)
        assertEquals(2, r.untouched);        // خالد (مرتب)، واتساب فقط
        Model.Contact wa = Seed.byName(book, "واتساب فقط");
        for (Model.Raw raw : wa.raws) assertFalse(raw.writable);
    }

    @Test public void applyPairsSplitsKeepsDetailsAndSeparates() throws Exception {
        seedAll();
        List<Model.Contact> book = Book.read(c, pf);
        Plan.Result r = Plan.build(book, pf.settings(), null);
        applyAll(r);
        List<Model.Contact> after = Book.read(c, pf);
        assertEquals(Arrays.asList("0912345678", "+218912345678"), Seed.nums(Seed.byName(after, "أحمد المصراتي")));
        assertEquals(new HashSet<>(Arrays.asList("+218925550123", "0925550123")), new HashSet<>(Seed.nums(Seed.byName(after, "سالم العبيدي"))));
        assertEquals(new HashSet<>(Arrays.asList("0612223344", "+218612223344")), new HashSet<>(Seed.nums(Seed.byName(after, "مكتب الخزينة"))));
        assertEquals(new HashSet<>(Arrays.asList("0945557788", "+218945557788")), new HashSet<>(Seed.nums(Seed.byName(after, "Ali Mansour"))));
        assertEquals(2, Seed.nums(Seed.byName(after, "مكرر")).size());
        Model.Contact m = Seed.byName(after, "محمد الفيتوري");
        Model.Contact m2 = Seed.byName(after, "محمد الفيتوري 2");
        Model.Contact m3 = Seed.byName(after, "محمد الفيتوري 3");
        assertNotNull(m2); assertNotNull(m3);
        assertEquals(new HashSet<>(Arrays.asList("0913334455", "+218913334455")), new HashSet<>(Seed.nums(m)));
        assertEquals(new HashSet<>(Arrays.asList("0927778899", "+218927778899")), new HashSet<>(Seed.nums(m2)));
        assertEquals(Arrays.asList("+201001234567"), Seed.nums(m3));
        assertTrue("كل اسم لوحده", m.id != m2.id && m.id != m3.id && m2.id != m3.id);
        assertEquals(1, Seed.count(c, m.id, Email.CONTENT_ITEM_TYPE));
        assertEquals(0, Seed.count(c, m2.id, Email.CONTENT_ITEM_TYPE));
        assertEquals(1, Seed.count(c, m2.id, Photo.CONTENT_ITEM_TYPE));
        for (Model.Contact x : after) for (String n : Seed.nums(x)) assertFalse(x.name + " " + n, n.startsWith("00"));
        assertEquals(Arrays.asList("0922221111", "+218922221111"), Seed.nums(Seed.byName(after, "أحمد 3")));
        assertEquals(Arrays.asList("0955555555"), Seed.nums(Seed.byName(after, "أحمد 2")).subList(0, 1));
        assertEquals(Arrays.asList("1415", "*123#", "0921234567", "+218921234567"), Seed.nums(Seed.byName(after, "ليبيانا")));
        assertEquals(Arrays.asList("091234567", "0922222222"), Seed.nums(Seed.byName(after, "بلال")));
        assertEquals(Arrays.asList("+218911111111", "+218922222222"), Seed.nums(Seed.byName(after, "واتساب فقط")));
        Plan.Result again = Plan.build(after, pf.settings(), null);
        assertEquals(0, again.pairs.size() + again.splits.size());
    }

    @Test public void undoRestoresEverythingExactly() throws Exception {
        seedAll();
        List<String> before = Seed.snapshot(c);
        Plan.Result r = Plan.build(Book.read(c, pf), pf.settings(), null);
        List<Journal.Entry> es = applyAll(r);
        assertFalse(before.equals(Seed.snapshot(c)));
        for (int i = es.size() - 1; i >= 0; i--) { assertFalse(Book.changedSince(c.getContentResolver(), es.get(i))); Book.undo(c, es.get(i)); }
        assertEquals(before, Seed.snapshot(c));
    }

    @Test public void undoLeavesHandEditsAlone() throws Exception {
        Seed.local(c, "هند", "0911111111", "0922222222");
        Seed.local(c, "نوري", "0933333333");
        Plan.Result r = Plan.build(Book.read(c, pf), pf.settings(), null);
        List<Journal.Entry> es = applyAll(r);
        Model.Contact h2 = Seed.byName(Book.read(c, pf), "هند 2");
        // تعديل باليد على «هند 2»
        long data = h2.raws.get(0).rows.get(0).id;
        android.content.ContentValues v = new android.content.ContentValues();
        v.put(Phone.NUMBER, "0999999999");
        c.getContentResolver().update(android.content.ContentUris.withAppendedId(Data.CONTENT_URI, data), v, null, null);
        int edited = 0;
        for (Journal.Entry e : es) if (Book.changedSince(c.getContentResolver(), e)) edited++;
        assertEquals(1, edited);
    }

    @Test public void decisionsWhenChosenOnDevice() throws Exception {
        seedAll();
        List<Model.Contact> book = Book.read(c, pf);
        State.book = book;
        Plan.Decisions d = new Plan.Decisions();
        d.copySim.add(Seed.byName(book, "حسن").id);
        for (Model.Contact x : book) if (x.name.isEmpty()) d.names.put(x.id, "فرج");
        d.processAnyway.add(Seed.byName(book, "سعد").id);
        Plan.Result r = Plan.build(book, pf.settings(), d);
        applyAll(r);
        List<Model.Contact> after = Book.read(c, pf);
        assertNotNull(Seed.byName(after, "فرج 2"));
        assertNotNull(Seed.byName(after, "سعد 2"));
        int hasan = 0; for (Model.Contact x : after) if (x.name.equals("حسن")) for (Model.Raw raw : x.raws) if (raw.writable) hasan++;
        assertTrue("نسخة الشريحة انحفظت في الجوال", hasan >= 1);
        State.book = null;
    }

    @Test public void backupHasEveryContact() throws Exception {
        seedAll();
        List<Model.Contact> book = Book.read(c, pf);
        Backup.Made m = Backup.write(c, book, null);
        assertEquals(book.size(), m.count);
        try (Cursor cu = c.getContentResolver().query(m.uri, new String[]{MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.SIZE}, null, null, null)) {
            assertTrue("الملف في MediaStore", cu.moveToFirst());
            assertTrue(cu.getString(0), cu.getString(0).contains("منظف الأسماء"));
            assertTrue("الحجم " + cu.getLong(1), cu.getLong(1) > 500);
        }
        try (java.io.InputStream in = c.getContentResolver().openInputStream(m.uri)) {
            String all = new String(in.readAllBytes(), "UTF-8");
            // الـ vcf يكتب الأرقام بمسافات وشرطات حسب ما يعرضها الجوال: نقارنوا الأرقام بس
            StringBuilder lines = new StringBuilder();
            for (String ln : all.split("\n")) if (ln.startsWith("TEL")) lines.append(ln.substring(ln.indexOf(':') + 1).replaceAll("[^0-9+]", "")).append('|');
            assertTrue(lines.toString(), lines.toString().contains("0913334455|"));
            assertTrue(lines.toString(), lines.toString().contains("+218925550123|"));
            int cards = all.split("BEGIN:VCARD", -1).length - 1;
            assertEquals(book.size(), cards);
        }
    }

    @Test public void thousandFiveHundredContactsFast() throws Exception {
        ArrayList<android.content.ContentProviderOperation> ops = new ArrayList<>();
        for (int i = 0; i < 1500; i++) {
            int base = ops.size();
            ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_NAME, null).build());
            ops.add(android.content.ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, base)
                    .withValue(Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(android.provider.ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, "اسم " + i).build());
            ops.add(android.content.ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, base)
                    .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, String.format(java.util.Locale.US, "091%07d", i)).build());
            if (i % 5 == 0) ops.add(android.content.ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, base)
                    .withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, String.format(java.util.Locale.US, "092%07d", i)).build());
            if (ops.size() > 400) { c.getContentResolver().applyBatch(android.provider.ContactsContract.AUTHORITY, ops); ops.clear(); }
        }
        if (!ops.isEmpty()) c.getContentResolver().applyBatch(android.provider.ContactsContract.AUTHORITY, ops);
        long t = System.currentTimeMillis();
        List<Model.Contact> book = Book.read(c, pf);
        Plan.Result r = Plan.build(book, pf.settings(), null);
        long ms = System.currentTimeMillis() - t;
        Log.i("munazzif", "scan 1500: " + ms + "ms");
        assertEquals(1500, book.size());
        assertEquals(1200, r.pairs.size());
        assertEquals(300, r.splits.size());
        assertTrue("الفحص خذا " + ms + "ms", ms < 8000);
        t = System.currentTimeMillis();
        Backup.Made m = Backup.write(c, book, null);
        Log.i("munazzif", "backup 1500: " + (System.currentTimeMillis() - t) + "ms");
        assertEquals(1500, m.count);
    }

    @Test public void journalSurvivesTornLine() throws Exception {
        Journal.start(c, new org.json.JSONObject().put("at", 1).put("backup", "x.vcf").put("total", 3));
        Journal.Entry e = new Journal.Entry(); e.contactId = 5; e.name = "س"; e.undo.add(Journal.op("ins").put("data", 9)); e.snap.put(3L, "p:1");
        Journal.pending(c, 5); Journal.done(c, e); Journal.pending(c, 6);
        try (java.io.FileOutputStream f = new java.io.FileOutputStream(Journal.file(c), true)) { f.write("{\"t\":\"do".getBytes()); }
        Journal.Run run = Journal.load(c);
        assertEquals("running", run.state);
        assertTrue(run.interrupted());
        assertEquals(1, run.done.size());
        assertEquals(1, run.pending.size());
        assertTrue(run.undoable());
        Journal.file(c).delete();
        assertNull(Journal.load(c).start);
    }

    @Test public void v11TypoForeignAndUndoOnDevice() throws Exception {
        Seed.local(c, "عبدالرازق", "0918030874", "091803087");
        Seed.local(c, "سالم", "0925550123", "09255501233");
        Seed.local(c, "عمر عمّان", "0791234567");
        Seed.local(c, "حسام القاهرة", "01001234567");
        Seed.local(c, "قروض", "0937770001", "0021893777000", "0947770001");
        List<String> before = Seed.snapshot(c);
        Plan.Result r = Plan.build(Book.read(c, pf), pf.settings(), null);
        assertEquals(0, r.decide.size());
        List<Journal.Entry> es = applyAll(r);
        List<Model.Contact> after = Book.read(c, pf);
        assertEquals(new HashSet<>(Arrays.asList("0918030874", "+218918030874")), new HashSet<>(Seed.nums(Seed.byName(after, "عبدالرازق"))));
        assertEquals(new HashSet<>(Arrays.asList("0925550123", "+218925550123")), new HashSet<>(Seed.nums(Seed.byName(after, "سالم"))));
        assertEquals(Arrays.asList("0791234567"), Seed.nums(Seed.byName(after, "عمر عمّان")));
        assertEquals(Arrays.asList("01001234567"), Seed.nums(Seed.byName(after, "حسام القاهرة")));
        assertEquals(new HashSet<>(Arrays.asList("0937770001", "+218937770001")), new HashSet<>(Seed.nums(Seed.byName(after, "قروض"))));
        assertEquals(new HashSet<>(Arrays.asList("0947770001", "+218947770001")), new HashSet<>(Seed.nums(Seed.byName(after, "قروض 2"))));
        assertNull(Seed.byName(after, "عبدالرازق 2"));
        for (int i = es.size() - 1; i >= 0; i--) Book.undo(c, es.get(i));
        assertEquals(before, Seed.snapshot(c));
    }
}
