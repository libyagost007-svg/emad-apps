package ly.emad.midad.smart;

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
import android.os.Build;
import android.os.Bundle;
import android.os.ext.SdkExtensions;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;

import ly.emad.midad.core.Prefs;

/** Scan text: camera or a photo → text (ML Kit for Latin, Tesseract for Arabic, optional AI pass) → insert into the field. */
public class ScanTextActivity extends Activity {
    /** Arabic data for tess-two (Tesseract 3.05 needs the 3.04 format). */
    public static final String TESS_URL = "https://github.com/tesseract-ocr/tessdata/raw/3.04.00/ara.traineddata";
    static final int REQ_CAM = 1, REQ_PICK = 2;

    AppUi.Pal p;
    LinearLayout sheet, start, resultBox;
    TextView status;
    EditText result;
    ImageView thumb;
    File camFile;
    Bitmap bitmap;
    String lang;
    TextView arChip, enChip;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = AppUi.pal(this);
        lang = Prefs.s(this, "scan_lang", "ar");
        getWindow().setBackgroundDrawable(new ColorDrawable(0x99000000));
        FrameLayout root = new FrameLayout(this);
        root.setOnClickListener(v -> finish());
        sheet = PanelUi.col(this);
        sheet.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sheet.setClickable(true);
        int pd = AppUi.dp(this, 20);
        sheet.setPadding(pd, pd, pd, AppUi.dp(this, 24));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{p.s1, p.s2});
        float r = AppUi.dp(this, 26);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(g);
        sheet.addView(AppUi.text(this, "استخراج النص", 18, p.text, true));
        TextView sub = AppUi.text(this, "صوّر صفحة أو شاشة أو لافتة، أو اختر صورة، ويُكتب نصها في الحقل.", 13, p.muted, false);
        sub.setPadding(0, AppUi.dp(this, 6), 0, 0);
        sheet.addView(sub);

        LinearLayout langs = PanelUi.row(this);
        arChip = AppUi.secondary(this, "العربية", v -> setLang("ar"));
        enChip = AppUi.secondary(this, "English", v -> setLang("en"));
        langs.addView(arChip, new LinearLayout.LayoutParams(0, -2, 1));
        langs.addView(new View(this), new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
        langs.addView(enChip, new LinearLayout.LayoutParams(0, -2, 1));
        sheet.addView(langs, lp(14));
        paintLang();

        start = PanelUi.col(this);
        start.addView(AppUi.primary(this, "الكاميرا", v -> camera()), lp(0));
        start.addView(AppUi.secondary(this, "صورة من المعرض", v -> pick()), lp(8));
        sheet.addView(start, lp(14));

        resultBox = PanelUi.col(this);
        resultBox.setVisibility(View.GONE);
        LinearLayout top = PanelUi.row(this);
        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(PanelUi.round(this, p.field, 12));
        thumb.setClipToOutline(true);
        top.addView(thumb, new LinearLayout.LayoutParams(AppUi.dp(this, 56), AppUi.dp(this, 56)));
        status = AppUi.text(this, "", 13, p.muted, false);
        status.setPadding(AppUi.dp(this, 12), 0, 0, 0);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        resultBox.addView(top);
        result = AppUi.field(this, "يظهر النص هنا، ويمكنك تعديله", "", true);
        result.setMaxLines(8);
        resultBox.addView(result, lp(10));
        LinearLayout row1 = PanelUi.row(this);
        row1.addView(AppUi.primary(this, "إدراج", v -> insert()), new LinearLayout.LayoutParams(0, -2, 1));
        row1.addView(new View(this), new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
        row1.addView(AppUi.secondary(this, "نسخ", v -> {
            SmartBus.copy(this, "نص", result.getText().toString(), false);
            AppUi.toast(this, "نُسخ");
        }), new LinearLayout.LayoutParams(0, -2, 1));
        resultBox.addView(row1, lp(10));
        LinearLayout row2 = PanelUi.row(this);
        row2.addView(AppUi.secondary(this, "أدق بالذكاء الاصطناعي", v -> aiPass()), new LinearLayout.LayoutParams(0, -2, 1));
        row2.addView(new View(this), new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
        row2.addView(AppUi.secondary(this, "صورة أخرى", v -> { resultBox.setVisibility(View.GONE); start.setVisibility(View.VISIBLE); }), new LinearLayout.LayoutParams(0, -2, 1));
        resultBox.addView(row2, lp(8));
        sheet.addView(resultBox, lp(14));

        root.addView(sheet, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
    }

    LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = AppUi.dp(this, top);
        return l;
    }

    void setLang(String l) {
        lang = l;
        Prefs.put(this, "scan_lang", l);
        paintLang();
        if (bitmap != null) ocr();
    }

    void paintLang() {
        arChip.setBackground(lang.equals("ar") ? AppUi.grad(this, 0xFF2B47C9, p.g1, 22) : PanelUi.round(this, p.field, 22));
        arChip.setTextColor(lang.equals("ar") ? 0xFFFFFFFF : p.accent);
        enChip.setBackground(lang.equals("en") ? AppUi.grad(this, 0xFF2B47C9, p.g1, 22) : PanelUi.round(this, p.field, 22));
        enChip.setTextColor(lang.equals("en") ? 0xFFFFFFFF : p.accent);
    }

    void camera() {
        camFile = new File(SmartProvider.cameraDir(this), "scan_" + System.currentTimeMillis() + ".jpg");
        Uri u = SmartProvider.camera(this, camFile);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        i.putExtra(MediaStore.EXTRA_OUTPUT, u);
        i.setClipData(ClipData.newRawUri("scan", u));
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(i, REQ_CAM); } catch (ActivityNotFoundException e) { AppUi.toast(this, "لا يوجد تطبيق كاميرا"); }
    }

    static boolean hasPhotoPicker() {
        return Build.VERSION.SDK_INT >= 33 || SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2;
    }

    void pick() {
        Intent i;
        if (hasPhotoPicker()) i = new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*");
        else i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, REQ_PICK); } catch (ActivityNotFoundException e) { AppUi.toast(this, "لا يوجد تطبيق صور"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        Uri u = req == REQ_CAM ? SmartProvider.camera(this, camFile) : data == null ? null : data.getData();
        if (u == null) return;
        Bitmap bm = load(this, u, 2200);
        if (req == REQ_CAM && camFile != null) camFile.delete();
        if (bm == null) { AppUi.toast(this, "تعذّرت قراءة الصورة"); return; }
        bitmap = bm;
        thumb.setImageBitmap(bm);
        start.setVisibility(View.GONE);
        resultBox.setVisibility(View.VISIBLE);
        ocr();
    }

    /** Decodes a picture scaled so its long side ≤ max, turned upright by its EXIF orientation. */
    public static Bitmap load(android.content.Context c, Uri u, int max) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / s > max) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            Bitmap bm;
            try (InputStream in = c.getContentResolver().openInputStream(u)) { bm = BitmapFactory.decodeStream(in, null, o); }
            if (bm == null) return null;
            int rot = 0;
            try (InputStream in = c.getContentResolver().openInputStream(u)) {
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

    void ocr() {
        MlBridge ml = Ml.get();
        status.setText("جارٍ قراءة النص…");
        result.setText("");
        if (ml == null) { status.setText(Ml.MISSING + "، جرّب «أدق بالذكاء الاصطناعي»"); return; }
        MlBridge.Cb<String> cb = new MlBridge.Cb<String>() {
            @Override public void ok(String v) {
                if (v == null || v.trim().isEmpty()) { status.setText("لم يُعثر على نص في الصورة. جرّب اللغة الأخرى أو صورة أوضح"); return; }
                status.setText("تمت القراءة، راجع النص ثم أدرجه");
                result.setText(v.trim());
            }
            @Override public void err(String msg) { status.setText("تعذّرت قراءة الصورة" + (msg == null ? "" : ": " + msg)); }
        };
        if (lang.equals("en")) { ml.ocrLatin(this, bitmap, cb); return; }
        File parent = new File(getFilesDir(), "tesseract");
        File data = new File(parent, "tessdata/ara.traineddata");
        if (data.exists() && data.length() > 100000) { ml.ocrArabic(this, bitmap, parent, cb); return; }
        status.setText("جارٍ تنزيل ملف العربية مرة واحدة… 0٪");
        Net.io(() -> {
            try {
                Net.download(TESS_URL, data, (done, total) -> {
                    if (total > 0) { int pc = (int) (done * 100 / total); Net.ui(() -> status.setText("جارٍ تنزيل ملف العربية مرة واحدة… " + pc + "٪")); }
                });
                Net.ui(() -> { status.setText("جارٍ قراءة النص…"); ml.ocrArabic(this, bitmap, parent, cb); });
            } catch (Exception e) {
                Net.ui(() -> status.setText(Net.noNet(e) ? "يحتاج تنزيل ملف العربية إلى الإنترنت مرة واحدة" : "تعذّر تنزيل ملف العربية"));
            }
        });
    }

    void aiPass() {
        if (bitmap == null) return;
        if (!Ai.hasKey(this)) { AppUi.toast(this, "أضف مفتاح المساعد أولاً من إعدادات AI Keyboard"); return; }
        status.setText("جارٍ القراءة بالذكاء الاصطناعي…");
        final Bitmap bm = bitmap;
        Net.io(() -> {
            try {
                Bitmap s = bm;
                int max = Math.max(s.getWidth(), s.getHeight());
                if (max > 1600) s = Bitmap.createScaledBitmap(s, s.getWidth() * 1600 / max, s.getHeight() * 1600 / max, true);
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                s.compress(Bitmap.CompressFormat.JPEG, 88, o);
                String r = Ai.vision(getApplicationContext(),
                        "Extract all the text in this image exactly as written, keeping lines and order (Arabic right to left). Reply with the text only.", o.toByteArray());
                Net.ui(() -> { result.setText(r); status.setText("تمت القراءة بالذكاء الاصطناعي"); });
            } catch (Ai.AiError e) { Net.ui(() -> status.setText(e.arabic())); }
        });
    }

    void insert() {
        String t = result.getText().toString();
        if (t.trim().isEmpty()) { AppUi.toast(this, "لا يوجد نص"); return; }
        SmartBus.insertLater(t);
        finish();
    }
}
