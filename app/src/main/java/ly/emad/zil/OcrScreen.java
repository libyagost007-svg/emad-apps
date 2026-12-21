package ly.emad.zil;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * استخراج النص من أي صورة: من واتساب، المعرض، أو «مشاركة» من أي تطبيق.
 * بدون إنترنت للأرقام والإنجليزي، وبالذكاء الاصطناعي للعربي. كل نص وكل رقم ينسخ.
 */
public class OcrScreen extends Activity {
    static final int PICK = 7;

    String path;
    Bitmap bmp;
    ImageView img;
    TextView status, fullText, offBtn, aiBtn;
    LinearLayout hitsBox;
    String offlineText = "", aiText = "";
    boolean showAi;
    String lastText = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Prefs.apply(this);
        Ui.statusBars(this);

        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout head = Ui.row(this);
        head.setBackgroundColor(Ui.BAR);
        head.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        TextView back = Ui.text(this, "›", 30, Ui.bold, Ui.GOLD);
        back.setGravity(Gravity.CENTER);
        back.setMinWidth(Ui.dp(this, 44)); back.setMinHeight(Ui.dp(this, 44));
        back.setContentDescription("رجوع");
        back.setOnClickListener(v -> finish());
        head.addView(back);
        head.addView(Ui.text(this, "نص الصورة", 20, Ui.bold, Ui.TEXT), Ui.weight());
        root.addView(head);

        ScrollView sc = new ScrollView(this);
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 16));
        sc.addView(l);
        root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        img = new ImageView(this);
        img.setAdjustViewBounds(true);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setBackground(Ui.round(this, Ui.CARD, 0, 18));
        img.setClipToOutline(true);
        img.setMaxHeight(Ui.dp(this, 260));
        img.setContentDescription("الصورة");
        l.addView(img, Ui.lp(-1, -2));

        LinearLayout seg = Ui.row(this);
        seg.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        seg.setBackground(Ui.round(this, Ui.FIELD, Ui.LINE, 14));
        offBtn = Ui.button(this, "بدون إنترنت · سريع", Ui.GREEN, Ui.INK, 0);
        aiBtn = Ui.button(this, "ذكاء اصطناعي · أدق للعربي", 0, Ui.SOFT, 0);
        offBtn.setTextSize(13); aiBtn.setTextSize(13);
        offBtn.setOnClickListener(v -> { showAi = false; render(); });
        aiBtn.setOnClickListener(v -> {
            showAi = true;
            if (aiText.isEmpty()) runAi(); else render();
        });
        seg.addView(offBtn, Ui.weight());
        seg.addView(aiBtn, Ui.weight());
        l.addView(seg, Ui.margins(this, -1, -2, 0, 14, 0, 0));

        status = Ui.text(this, "", 13, Ui.med, Ui.MUTED);
        status.setPadding(0, Ui.dp(this, 10), 0, 0);
        l.addView(status);

        TextView hl = Ui.text(this, "أرقام مكتشفة", 13, Ui.bold, Ui.GOLD);
        hl.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        l.addView(hl);
        hitsBox = Ui.col(this);
        l.addView(hitsBox);

        LinearLayout full = Ui.col(this);
        full.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 14));
        full.setBackground(Ui.round(this, Ui.BAR, Ui.LINE2, 16));
        LinearLayout fh = Ui.row(this);
        fh.addView(Ui.text(this, "النص الكامل", 13, Ui.bold, Ui.GOLD), Ui.weight());
        fh.addView(Ui.text(this, "حدّد أي جزء وانسخه", 12, Ui.reg, Ui.MUTED));
        full.addView(fh);
        fullText = Ui.text(this, "", 15, Ui.reg, Ui.SOFT);
        fullText.setTextIsSelectable(true);
        fullText.setPadding(0, Ui.dp(this, 8), 0, 0);
        full.addView(fullText);
        l.addView(full, Ui.margins(this, -1, -2, 0, 12, 0, 0));

        LinearLayout bottom = Ui.row(this);
        bottom.setBackgroundColor(Ui.BAR);
        bottom.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 14));
        TextView gal = Ui.button(this, "صورة من المعرض", Ui.FIELD, Ui.TEXT, Ui.LINE);
        gal.setOnClickListener(v -> pick());
        bottom.addView(gal, Ui.weight());
        View g = new View(this);
        bottom.addView(g, Ui.lp(Ui.dp(this, 8), 1));
        TextView copy = Ui.button(this, "نسخ النص كامل", Ui.GOLD, Ui.INK, 0);
        copy.setOnClickListener(v -> {
            if (lastText.isEmpty()) Ui.toast(this, "ما فيش نص لسه");
            else Ui.copy(this, "نص", lastText);
        });
        bottom.addView(copy, Ui.weight());
        root.addView(bottom);
        setContentView(root);

        handle(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handle(i);
    }

    @SuppressWarnings("deprecation")
    void handle(Intent i) {
        if (i == null) return;
        if (i.getStringExtra("path") != null) { open(i.getStringExtra("path")); return; }
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            Uri u = (Uri) i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) { openUri(u); return; }
        }
        if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) { openUri(i.getData()); return; }
        if (i.getBooleanExtra("pick", false)) pick();
    }

    void pick() {
        Intent p = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(Intent.createChooser(p, "اختر صورة"), PICK); }
        catch (RuntimeException e) { Ui.toast(this, "ما فيش معرض صور"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK && res == RESULT_OK && data != null && data.getData() != null) openUri(data.getData());
        else if (req == PICK && path == null) finish();
    }

    /** ننسخ الصورة لمجلد مؤقت حتى نقدر نقراها ونرسلها. */
    void openUri(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            if (in == null) throw new java.io.IOException();
            File f = new File(getCacheDir(), "ocr_" + System.currentTimeMillis() + ".img");
            try (OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            }
            open(f.getAbsolutePath());
        } catch (Exception e) {
            Ui.toast(this, "ما قدرناش نفتح الصورة");
        }
    }

    void open(String p) {
        path = p;
        offlineText = ""; aiText = "";
        showAi = false;
        status.setText("جاري القراءة بدون إنترنت…");
        new Thread(() -> {
            String out, err = null;
            try {
                bmp = Ocr.load(p);
                runOnUiThread(() -> img.setImageBitmap(bmp));
                out = Ocr.offline(bmp);
            } catch (Exception e) {
                out = "";
                err = "ما قدرناش نقرا الصورة";
            }
            final String o = out, er = err;
            runOnUiThread(() -> {
                offlineText = o;
                if (er != null) status.setText(er);
                render();
                // العربي: لو المفتاح موجود، الذكاء الاصطناعي يقرا لحاله بعد القراءة السريعة
                if (er == null && Ai.ready(this) && Prefs.of(this).getBoolean("aiAuto", true)) runAi();
            });
        }).start();
    }

    void runAi() {
        if (bmp == null) return;
        if (!Ai.ready(this)) {
            Ui.toast(this, "حط مفتاح Gemini من الإعدادات حتى نقرا العربي.");
            startActivity(new Intent(this, Settings.class));
            return;
        }
        showAi = true;
        status.setText("جاري القراءة بالذكاء الاصطناعي…");
        render();
        Bitmap b = bmp;
        new Thread(() -> {
            String out = null, err = null;
            try { out = Ai.withFile(this, Ai.OCR_PROMPT, Ocr.jpeg(b), "image/jpeg"); }
            catch (Ai.AiException e) { err = e.getMessage(); }
            final String o = out, er = err;
            runOnUiThread(() -> {
                if (er != null) { status.setText(er); showAi = false; }
                else aiText = o;
                render();
            });
        }).start();
    }

    void render() {
        offBtn.setBackground(Ui.round(this, showAi ? 0 : Ui.GREEN, 0, 11));
        offBtn.setTextColor(showAi ? Ui.SOFT : Ui.INK);
        aiBtn.setBackground(Ui.round(this, showAi ? Ui.GREEN : 0, 0, 11));
        aiBtn.setTextColor(showAi ? Ui.INK : Ui.SOFT);
        String text = showAi && !aiText.isEmpty() ? aiText : offlineText;
        lastText = text == null ? "" : text;
        fullText.setText(lastText.isEmpty() ? "ما لقيناش نص." : lastText);
        if (!(showAi && aiText.isEmpty())) {
            status.setText(showAi ? "قراءة بالذكاء الاصطناعي" : "قراءة بدون إنترنت" + (Ai.ready(this) ? "" : " · العربي يحتاج مفتاح Gemini"));
        }
        // الأرقام من القراءتين معاً، بدون تكرار
        Map<String, Extract.Hit> all = new LinkedHashMap<>();
        for (Extract.Hit h : Extract.find(offlineText)) all.put(h.value, h);
        for (Extract.Hit h : Extract.find(aiText)) all.put(h.value, h);
        hitsBox.removeAllViews();
        List<Extract.Hit> hs = new ArrayList<>(all.values());
        if (hs.isEmpty()) hitsBox.addView(Ui.text(this, "ما فيش أرقام هواتف أو حسابات.", 13, Ui.reg, Ui.MUTED));
        for (Extract.Hit h : hs) hitsBox.addView(Chat.hitRow(this, h), Ui.margins(this, -1, -2, 0, 6, 0, 0));
    }
}
