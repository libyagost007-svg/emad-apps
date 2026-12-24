package ly.emad.midad.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import ly.emad.midad.core.Prefs;

/** «استخراج النص» (3.1.1, the [T] in the bar, like the Samsung keyboard he sent): a photo from the camera or the gallery →
 *  its text, which he can fix before «إدراج» types it into the field he was in. English and other Latin letters: ML Kit, in
 *  the app. Arabic: Tesseract, whose Arabic data (about 1 MB) downloads once. No AI and nothing sent anywhere else. */
public class ScanTextActivity extends Activity {
    /** Tesseract 3.04 Arabic data (the format tess-two reads). */
    static final String TESS_URL = "https://github.com/tesseract-ocr/tessdata/raw/3.04.00/ara.traineddata";
    static final int REQ_CAM = 1, REQ_PICK = 2;

    private LinearLayout start, resultBox;
    private TextView status, arChip, enChip;
    private EditText result;
    private ImageView thumb;
    private Bitmap bitmap;
    private String lang;
    private int run;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.apply(this, Prefs.real(this));
        lang = Prefs.s(this, "scan_lang", "ar");
        getWindow().setBackgroundDrawable(new ColorDrawable(0x99000000));
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setOnClickListener(v -> finish());
        LinearLayout sheet = Ui.vbox(this);
        sheet.setClickable(true);
        int pd = Ui.dp(this, 20);
        sheet.setPadding(pd, pd, pd, Ui.dp(this, 26));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.CARD2, Ui.BG});
        float r = Ui.dp(this, 26);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        g.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.ga(0x44));
        sheet.setBackground(g);

        // info at the top, controls low (his rule for every screen)
        sheet.addView(Ui.text(this, "استخراج النص", 19, 700, Ui.TEXT));
        TextView sub = Ui.text(this, "صوّر ورقة أو شاشة أو لوحة، أو اختر صورة، فيُكتب نصها في الخانة التي كنت فيها.", 13, 400, Ui.MUTED);
        sub.setPadding(0, Ui.dp(this, 6), 0, 0);
        sheet.addView(sub);

        resultBox = Ui.vbox(this);
        resultBox.setVisibility(View.GONE);
        LinearLayout top = Ui.hbox(this);
        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(Ui.round(Ui.CARD, Ui.dp(this, 12)));
        thumb.setClipToOutline(true);
        top.addView(thumb, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
        status = Ui.text(this, "", 13, 400, Ui.TEXT2);
        status.setPadding(Ui.dp(this, 12), 0, 0, 0);
        status.setContentDescription("حالة القراءة");
        top.addView(status, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        resultBox.addView(top);
        result = Ui.field(this, "يظهر النص هنا، ويمكنك تعديله", "النص المستخرج");
        result.setMinLines(3);
        result.setMaxLines(8);
        resultBox.addView(result, lp(10));
        sheet.addView(resultBox, lp(14));

        LinearLayout langs = Ui.hbox(this);
        arChip = Ui.chip(this, "العربية", "ar".equals(lang), v -> setLang("ar"));
        enChip = Ui.chip(this, "English", "en".equals(lang), v -> setLang("en"));
        langs.addView(arChip, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        langs.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        langs.addView(enChip, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        sheet.addView(langs, lp(14));

        start = Ui.vbox(this);
        start.addView(Ui.primary(this, "الكاميرا", v -> camera()), lp(0));
        start.addView(Ui.secondary(this, "صورة من المعرض", v -> pick()), lp(8));
        sheet.addView(start, lp(12));

        LinearLayout acts = Ui.vbox(this);
        LinearLayout row1 = Ui.hbox(this);
        row1.addView(Ui.primary(this, "إدراج", v -> insert()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        row1.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        row1.addView(Ui.secondary(this, "نسخ", v -> copy()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        acts.addView(row1);
        acts.addView(Ui.secondary(this, "صورة أخرى", v -> again()), lp(8));
        acts.setVisibility(View.GONE);
        acts.setTag("acts");
        sheet.addView(acts, lp(12));

        root.addView(sheet, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        setContentView(root);
        Ui.fontTree(root);
        // tests: a picture the test put in the app's files (only while test mode is on), as if picked from the gallery
        File test = getExternalFilesDir(null) == null ? null : new File(getExternalFilesDir(null), "scan_test.png");
        if (test != null && test.isFile() && ly.emad.midad.core.TestMode.on(this)) {
            Bitmap tb = load(Uri.fromFile(test), 2200);
            //noinspection ResultOfMethodCallIgnored
            test.delete();
            show(tb);
        }
    }

    private LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP);
        l.topMargin = Ui.dp(this, top);
        return l;
    }

    private void setLang(String l) {
        lang = l;
        Prefs.put(this, "scan_lang", l);
        Ui.setChip(arChip, "ar".equals(l));
        Ui.setChip(enChip, "en".equals(l));
        if (bitmap != null) read();
    }

    private void camera() {
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        Uri u = ScanFiles.uri();
        i.putExtra(MediaStore.EXTRA_OUTPUT, u);
        i.setClipData(ClipData.newRawUri("photo", u));
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(i, REQ_CAM); } catch (ActivityNotFoundException e) { toast("لم يُعثر على تطبيق كاميرا"); }
    }

    private void pick() {
        Intent i = new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*");
        try { startActivityForResult(i, REQ_PICK); } catch (ActivityNotFoundException e) {
            try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_PICK); }
            catch (ActivityNotFoundException e2) { toast("لم يُعثر على تطبيق صور"); }
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        Uri u = req == REQ_CAM ? Uri.fromFile(ScanFiles.photo(this)) : data == null ? null : data.getData();
        if (u == null) return;
        Bitmap bm = load(u, 2200);
        if (req == REQ_CAM) //noinspection ResultOfMethodCallIgnored
            ScanFiles.photo(this).delete();
        show(bm);
    }

    private void show(Bitmap bm) {
        if (bm == null) { toast("تعذّر فتح الصورة"); return; }
        bitmap = bm;
        thumb.setImageBitmap(bm);
        start.setVisibility(View.GONE);
        resultBox.setVisibility(View.VISIBLE);
        View acts = ((View) start.getParent()).findViewWithTag("acts");
        if (acts != null) acts.setVisibility(View.VISIBLE);
        read();
    }

    private void again() {
        bitmap = null;
        run++;
        resultBox.setVisibility(View.GONE);
        View acts = ((View) start.getParent()).findViewWithTag("acts");
        if (acts != null) acts.setVisibility(View.GONE);
        start.setVisibility(View.VISIBLE);
    }

    /** Decodes a picture with its long side ≤ max, turned upright by its EXIF orientation. */
    private Bitmap load(Uri u, int max) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = open(u)) { BitmapFactory.decodeStream(in, null, o); }
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / s > max) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            Bitmap bm;
            try (InputStream in = open(u)) { bm = BitmapFactory.decodeStream(in, null, o); }
            if (bm == null) return null;
            int rot = 0;
            try (InputStream in = open(u)) {
                int or = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                rot = or == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : or == ExifInterface.ORIENTATION_ROTATE_180 ? 180 : or == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            } catch (Exception ignored) { }
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                bm = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
            }
            if (bm.getConfig() != Bitmap.Config.ARGB_8888) bm = bm.copy(Bitmap.Config.ARGB_8888, false);
            return bm;
        } catch (Exception e) { return null; }
    }

    private InputStream open(Uri u) throws Exception {
        if ("file".equals(u.getScheme())) return new FileInputStream(new File(u.getPath()));
        return getContentResolver().openInputStream(u);
    }

    private void read() {
        final int my = ++run;
        Ocr ocr = Ocr.get();
        result.setText("");
        if (ocr == null) { status.setText("قارئ النص غير موجود في هذه النسخة"); return; }
        status.setText("جارٍ قراءة النص…");
        Ocr.Cb cb = new Ocr.Cb() {
            @Override public void ok(String v) {
                if (my != run) return;
                if (v == null || v.trim().isEmpty()) { status.setText("لم يُعثر على نص في الصورة. جرّب اللغة الأخرى أو صورة أوضح"); return; }
                status.setText("انتهى، راجع النص ثم اضغط «إدراج»");
                result.setText(v.trim());
            }
            @Override public void err(String msg) { if (my == run) status.setText(msg); }
        };
        if ("en".equals(lang)) { ocr.latin(this, bitmap, cb); return; }
        File parent = new File(getFilesDir(), "tesseract");
        File data = new File(parent, "tessdata/ara.traineddata");
        if (data.exists() && data.length() > 100000) { ocr.arabic(parent, bitmap, cb); return; }
        status.setText("جارٍ تنزيل ملف العربية مرة واحدة فقط… 0٪");
        new Thread(() -> {
            String err = null;
            try { download(data, my); } catch (Exception e) { err = e instanceof java.net.UnknownHostException || e instanceof java.net.SocketException
                    ? "يحتاج ملف العربية إلى الإنترنت مرة واحدة فقط" : "تعذّر تنزيل ملف العربية"; }
            final String fe = err;
            runOnUiThread(() -> {
                if (my != run || isFinishing()) return;
                if (fe != null) { status.setText(fe); return; }
                status.setText("جارٍ قراءة النص…");
                ocr.arabic(parent, bitmap, cb);
            });
        }, "midad-tess").start();
    }

    private void download(File to, int my) throws Exception {
        //noinspection ResultOfMethodCallIgnored
        to.getParentFile().mkdirs();
        File part = new File(to.getPath() + ".part");
        HttpURLConnection h = (HttpURLConnection) new URL(TESS_URL).openConnection();
        h.setInstanceFollowRedirects(true);
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        long total = h.getContentLengthLong(), done = 0;
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[64 * 1024];
            int n, lastPc = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                int pc = total > 0 ? (int) (done * 100 / total) : -1;
                if (pc != lastPc && pc >= 0) { lastPc = pc; runOnUiThread(() -> { if (my == run) status.setText("جارٍ تنزيل ملف العربية مرة واحدة فقط… " + pc + "٪"); }); }
            }
        } finally { h.disconnect(); }
        if (done < 100000 || !part.renameTo(to)) throw new Exception("short");
    }

    private void insert() {
        String t = result.getText().toString();
        if (t.trim().isEmpty()) { toast("لا يوجد نص"); return; }
        ly.emad.midad.kb.Pending.set(t);
        finish();
    }

    private void copy() {
        String t = result.getText().toString();
        if (t.trim().isEmpty()) { toast("لا يوجد نص"); return; }
        try { getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("نص", t)); } catch (Throwable ignored) { }
        toast("نُسخ");
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
