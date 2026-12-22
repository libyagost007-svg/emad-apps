package ly.emad.sada;

import static org.junit.Assert.*;

import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** نسخة الكمبيوتر في Recordings/صدى: الاسم، المعلومات داخل الملف، التجديد، والمسح. والبحث بالرقم بكود ليبيا وبدونه. */
@RunWith(AndroidJUnit4.class)
public class PublicCopyTest {

    static String col(Uri u, String c) {
        try (Cursor cur = Seed.app().getContentResolver().query(u, new String[]{c}, null, null, null)) {
            return cur != null && cur.moveToFirst() ? cur.getString(0) : null;
        }
    }

    static byte[] read(Uri u) throws Exception {
        try (InputStream in = Seed.app().getContentResolver().openInputStream(u)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[65536]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    @Test public void copyForComputerWithNameAndTags() throws Exception {
        Store st = new Store(Seed.app());
        Seed.wipe(st);
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(2026, 11, 22, 11, 40, 0);
        Rec r = Seed.rec(st, Seed.tone(6000, 24000), "محمد علي", "+218912345678", "واتساب", true, cal.getTimeInMillis());
        r.video = true;
        assertTrue(PublicCopy.sync(Seed.app(), r));
        st.setPub(r.file, r.pub, r.pubSig);
        assertFalse("ما انحطتش نسخة", r.pub.isEmpty());
        Uri u = Uri.parse(r.pub);
        assertEquals("2026-12-22 11.40 - محمد علي - 0912345678 - واتساب فيديو - وارد.ogg", col(u, MediaStore.MediaColumns.DISPLAY_NAME));
        String rel = col(u, MediaStore.MediaColumns.RELATIVE_PATH);
        assertTrue(rel, rel != null && rel.contains("صدى"));
        byte[] data = read(u);
        String head = new String(data, 0, Math.min(data.length, 4096), StandardCharsets.UTF_8);
        assertTrue("المعلومات مش داخل الملف", head.contains("TITLE=محمد علي") && head.contains("ARTIST=0912345678") && head.contains("GENRE=فيديو"));
        // نفس الصوت: المدة ما تتغيرش
        java.io.File back = new java.io.File(Seed.app().getCacheDir(), "back.ogg");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(back)) { o.write(data); }
        long d = AudioEdit.decode(Seed.app(), back.getPath()).durationMs();
        assertTrue("المدة " + d, Math.abs(d - 6000) < 400);
        assertTrue(Math.abs(data.length - new java.io.File(r.file).length()) < 1024);

        // ما يتكررش لو ما تغيّر شي
        assertFalse(PublicCopy.sync(Seed.app(), r));

        // الاسم تغيّر: النسخة القديمة تنشال والجديدة باسمها
        String old = r.pub;
        r.name = "علي المصراتي";
        assertTrue(PublicCopy.sync(Seed.app(), r));
        assertNull("النسخة القديمة لازم تنمسح", col(Uri.parse(old), MediaStore.MediaColumns.DISPLAY_NAME));
        assertEquals("2026-12-22 11.40 - علي المصراتي - 0912345678 - واتساب فيديو - وارد.ogg", col(Uri.parse(r.pub), MediaStore.MediaColumns.DISPLAY_NAME));
        st.setPub(r.file, r.pub, r.pubSig);

        // البحث بالرقم بكل الأشكال، وبالنوع
        List<Rec> recs = new ArrayList<>(st.all());
        for (Rec x : recs) if (r.file.equals(x.file)) x.video = true;
        for (String q : new String[]{"0912345678", "912345678", "+218912345678", "00218912345678", "2345678", "واتساب", "فيديو", "محمد"})
            assertEquals("بحث «" + q + "»", 1, Transcripts.search(Seed.app(), recs, q).size());
        assertEquals(0, Transcripts.search(Seed.app(), recs, "0923456789").size());

        // المقفول بالبصمة يطلع من المجلد
        String before = r.pub;
        r.secret = true;
        assertTrue(PublicCopy.sync(Seed.app(), r));
        assertTrue(r.pub.isEmpty());
        assertNull(col(Uri.parse(before), MediaStore.MediaColumns.DISPLAY_NAME));
        r.secret = false;
        assertTrue(PublicCopy.sync(Seed.app(), r));
        st.setPub(r.file, r.pub, r.pubSig);

        // المسح من صدى يمسح النسخة
        String last = r.pub;
        st.delete(r);
        assertNull("النسخة ما انمسحتش مع التسجيل", col(Uri.parse(last), MediaStore.MediaColumns.DISPLAY_NAME));
        Seed.wipe(st);
    }

    @Test public void oldRecordingsGetCopiesOnce() throws Exception {
        Store st = new Store(Seed.app());
        Seed.wipe(st);
        Rec a = Seed.rec(st, Seed.tone(3000, 24000), "مكالمة", "", "خط", false, System.currentTimeMillis() - 3600_000);
        Rec b = Seed.rec(st, Seed.tone(3000, 24000), "هدى", "0911111111", "خط", true, System.currentTimeMillis());
        assertEquals(2, PublicCopy.syncAll(Seed.app(), st));
        assertEquals(0, PublicCopy.syncAll(Seed.app(), st));
        for (Rec r : st.all()) assertFalse(r.pub.isEmpty());
        Seed.wipe(st);
        for (Rec r : new Rec[]{a, b}) assertTrue(st.all().isEmpty());
    }
}
