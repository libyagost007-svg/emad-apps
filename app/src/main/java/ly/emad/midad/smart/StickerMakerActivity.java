package ly.emad.midad.smart;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;

/** "ملصقاتي ← اصنع جديد": sticker from a photo (background removal), from words, drawing, or one or two emoji. */
public class StickerMakerActivity extends Activity {
    static final int REQ_PHOTO = 1;
    /** Which way to start (the tiles of «ملصقاتي ← اصنع جديد»): photo / text / draw / emoji. */
    public static final String EXTRA_MODE = "mode", MODE_PHOTO = "photo", MODE_TEXT = "text", MODE_DRAW = "draw", MODE_EMOJI = "emoji";
    static final String[] EMOJI = {
            "😀", "😂", "🤣", "😍", "🥰", "😘", "😎", "🤩", "🥳", "😇", "🙂", "😉", "😋", "😜", "🤪", "🤗", "🤔", "🤭", "😴", "😏",
            "😢", "😭", "😡", "🤯", "😱", "🥺", "😳", "🙄", "😬", "🤐", "👍", "👎", "👏", "🙏", "💪", "🤝", "✌️", "👌", "🫶", "❤️",
            "🧡", "💛", "💚", "💙", "💜", "🖤", "💔", "🔥", "✨", "⭐", "🌙", "☀️", "🌹", "🌸", "🎉", "🎁", "🎂", "☕", "🍕", "⚽",
            "🐱", "🐶", "🦁", "🐼", "🦋", "🌈", "💯", "✅", "❌", "💤"};
    static final int[] COLORS = {Color.WHITE, Color.BLACK, 0xFFE5484D, 0xFFFFC53D, 0xFF30A46C, 0xFF3E63DD, 0xFFE93D82, 0xFF8E4EC6, 0xFFF76B15, 0xFF12A594};

    AppUi.Pal p;
    StickerCanvas canvas;
    LinearLayout tabRow, tabBody;
    String tab = "text";
    StickerCanvas.ImageLayer image;
    int textColor = Color.WHITE, textStyle = 1;
    Typeface textFace = Typeface.DEFAULT_BOLD;
    StickerCanvas.TextLayer editing;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = AppUi.pal(this);
        LinearLayout content = AppUi.page(this, "اصنع ملصقاً");
        LinearLayout kinds = PanelUi.row(this);
        kinds.setPadding(AppUi.dp(this, 12), 0, AppUi.dp(this, 12), 0);
        kinds.addView(kind("من صورة", "image", v -> pickPhoto()));
        kinds.addView(kind("من كلام", "text", v -> { editing = null; showTab("text"); }));
        kinds.addView(kind("رسم", "brush", v -> showTab("draw")));
        kinds.addView(kind("من إيموجي", "emoji", v -> showTab("emoji")));
        kinds.addView(kind("GIF من فيديو", "camera", v -> startActivity(new Intent(this, GifMakerActivity.class))));
        content.addView(PanelUi.hscroll(this, kinds), new LinearLayout.LayoutParams(-1, -2));

        canvas = new StickerCanvas(this);
        canvas.onTap = l -> { if (l instanceof StickerCanvas.TextLayer) { editing = (StickerCanvas.TextLayer) l; showTab("text"); } };
        canvas.onChange = () -> { if (tab.equals("emoji")) syncEmojiSliders(); };
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.setMargins(AppUi.dp(this, 28), AppUi.dp(this, 12), AppUi.dp(this, 28), AppUi.dp(this, 4));
        content.addView(canvas, cl);
        TextView hint = AppUi.text(this, "اسحب لتحريك، وبإصبعين لتكبير أو تدوير، واضغط الكلام لتعديله", 12, p.muted, false);
        hint.setGravity(Gravity.CENTER);
        content.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        tabRow = PanelUi.row(this);
        tabRow.setPadding(AppUi.dp(this, 12), AppUi.dp(this, 10), AppUi.dp(this, 12), 0);
        content.addView(PanelUi.hscroll(this, tabRow));
        tabBody = PanelUi.col(this);
        content.addView(tabBody, AppUi.cardLp(this));
        TextView save = AppUi.primary(this, "حفظ في «ملصقاتي»", v -> save());
        content.addView(AppUi.pad(this, save, 16, 10));
        String mode = getIntent().getStringExtra(EXTRA_MODE);
        if (MODE_DRAW.equals(mode)) showTab("draw");
        else if (MODE_EMOJI.equals(mode)) showTab("emoji");
        else showTab("text");
        if (b == null && MODE_PHOTO.equals(mode)) pickPhoto();
    }

    View kind(String label, String icon, View.OnClickListener l) {
        LinearLayout v = PanelUi.col(this);
        v.setGravity(Gravity.CENTER);
        v.setPadding(AppUi.dp(this, 12), AppUi.dp(this, 10), AppUi.dp(this, 12), AppUi.dp(this, 10));
        v.setBackground(AppUi.cardBg(this, p));
        IconView iv = new IconView(this, icon, Color.WHITE, AppUi.dp(this, 20));
        iv.setBackground(AppUi.grad(this, p.g1, p.g2, 99));
        v.addView(iv, new LinearLayout.LayoutParams(AppUi.dp(this, 38), AppUi.dp(this, 38)));
        TextView t = AppUi.text(this, label, 12.5f, p.text, false);
        t.setPadding(0, AppUi.dp(this, 6), 0, 0);
        v.addView(t);
        v.setOnClickListener(l);
        PanelUi.press(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(AppUi.dp(this, 4), AppUi.dp(this, 6), AppUi.dp(this, 4), AppUi.dp(this, 6));
        v.setLayoutParams(lp);
        return v;
    }

    TextView chip(String s, boolean on, View.OnClickListener l) {
        TextView v = AppUi.text(this, s, 13.5f, on ? Color.WHITE : p.text, on);
        v.setPadding(AppUi.dp(this, 14), AppUi.dp(this, 8), AppUi.dp(this, 14), AppUi.dp(this, 8));
        v.setBackground(on ? AppUi.grad(this, 0xFF2B47C9, p.g1, 99) : PanelUi.round(this, p.field, 99));
        v.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(AppUi.dp(this, 3), AppUi.dp(this, 3), AppUi.dp(this, 3), AppUi.dp(this, 3));
        v.setLayoutParams(lp);
        return v;
    }

    void showTab(String id) {
        tab = id;
        canvas.drawMode = id.equals("draw");
        tabRow.removeAllViews();
        String[][] tabs = image != null
                ? new String[][]{{"image", "الصورة"}, {"text", "كلام"}, {"emoji", "إيموجي"}, {"draw", "رسم"}, {"frame", "الإطار"}}
                : new String[][]{{"text", "كلام"}, {"emoji", "إيموجي"}, {"draw", "رسم"}, {"frame", "الإطار"}};
        for (String[] t : tabs) tabRow.addView(chip(t[1], t[0].equals(id), v -> showTab(t[0])));
        tabBody.removeAllViews();
        tabBody.setBackground(AppUi.cardBg(this, p));
        int pd = AppUi.dp(this, 14);
        tabBody.setPadding(pd, pd, pd, pd);
        switch (id) {
            case "text": textTab(); break;
            case "emoji": emojiTab(); break;
            case "draw": drawTab(); break;
            case "frame": frameTab(); break;
            case "image": imageTab(); break;
        }
    }

    LinearLayout wrapRow() {
        LinearLayout r = PanelUi.row(this);
        r.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    View swatches(int selected, java.util.function.IntConsumer pick) {
        LinearLayout r = wrapRow();
        for (int col : COLORS) {
            View s = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col);
            g.setStroke(AppUi.dp(this, col == selected ? 3 : 1), col == selected ? p.accent : 0x55888888);
            s.setBackground(g);
            s.setOnClickListener(v -> pick.accept(col));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(AppUi.dp(this, 30), AppUi.dp(this, 30));
            lp.setMargins(AppUi.dp(this, 3), AppUi.dp(this, 4), AppUi.dp(this, 3), AppUi.dp(this, 4));
            r.addView(s, lp);
        }
        return PanelUi.hscroll(this, r);
    }

    // ---------------------------------------------------------------- كلام
    void textTab() {
        tabBody.addView(AppUi.text(this, "كلمة بخط ولون وإطار", 13, p.sub, true));
        EditText e = AppUi.field(this, "اكتب الكلام", editing != null ? editing.text : "", false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = AppUi.dp(this, 10);
        tabBody.addView(e, lp);
        if (editing != null) { textColor = editing.color; textStyle = editing.style; textFace = editing.face; }
        tabBody.addView(swatches(textColor, col -> { textColor = col; applyText(e, false); showTab("text"); }));
        LinearLayout styles = wrapRow();
        styles.addView(chip("حدّ", textStyle == 1, v -> { textStyle = 1; applyText(e, false); showTab("text"); }));
        styles.addView(chip("فقاعة", textStyle == 2, v -> { textStyle = 2; applyText(e, false); showTab("text"); }));
        styles.addView(chip("بدون", textStyle == 0, v -> { textStyle = 0; applyText(e, false); showTab("text"); }));
        styles.addView(chip("عريض", textFace == Typeface.DEFAULT_BOLD, v -> { textFace = Typeface.DEFAULT_BOLD; applyText(e, false); showTab("text"); }));
        styles.addView(chip("عادي", textFace == Typeface.DEFAULT, v -> { textFace = Typeface.DEFAULT; applyText(e, false); showTab("text"); }));
        styles.addView(chip("أنيق", textFace == Typeface.SERIF, v -> { textFace = Typeface.SERIF; applyText(e, false); showTab("text"); }));
        tabBody.addView(PanelUi.hscroll(this, styles));
        LinearLayout btns = wrapRow();
        btns.addView(AppUi.primary(this, editing != null ? "حدّث الكلام" : "أضف الكلام", v -> applyText(e, true)), new LinearLayout.LayoutParams(0, -2, 1));
        if (editing != null) {
            btns.addView(new View(this), new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
            btns.addView(AppUi.secondary(this, "حذف", v -> { canvas.remove(editing); editing = null; showTab("text"); }), new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = AppUi.dp(this, 10);
        tabBody.addView(btns, bl);
    }

    void applyText(EditText e, boolean add) {
        String s = e.getText().toString().trim();
        if (editing != null) {
            if (!s.isEmpty()) editing.text = s;
            editing.color = textColor;
            editing.style = textStyle;
            editing.face = textFace;
            editing.rebuild();
            canvas.refresh();
        } else if (add) {
            if (s.isEmpty()) { AppUi.toast(this, "اكتب الكلام أولاً"); return; }
            StickerCanvas.TextLayer l = new StickerCanvas.TextLayer(s);
            l.color = textColor;
            l.style = textStyle;
            l.face = textFace;
            l.rebuild();
            if (image != null) l.cy = StickerCanvas.S * 0.8f;
            canvas.add(l);
            editing = l;
            showTab("text");
        }
    }

    // ---------------------------------------------------------------- إيموجي
    SeekBar sizeBar, rotBar;

    void emojiTab() {
        tabBody.addView(AppUi.text(this, "اختر إيموجي أو اثنين", 13, p.sub, true));
        GridLayout g = new GridLayout(this);
        g.setColumnCount(8);
        for (String em : EMOJI) {
            TextView v = AppUi.text(this, em, 24, p.text, false);
            v.setGravity(Gravity.CENTER);
            v.setOnClickListener(x -> addEmoji(em));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = AppUi.dp(this, 44);
            g.addView(v, lp);
        }
        tabBody.addView(g, new LinearLayout.LayoutParams(-1, -2));
        tabBody.addView(AppUi.text(this, "حجم الإيموجي", 13, p.text, false));
        sizeBar = bar(10, 300, v -> { StickerCanvas.EmojiLayer l = selEmoji(); if (l != null) { l.scale = v / 100f; canvas.invalidate(); } });
        tabBody.addView(sizeBar);
        tabBody.addView(AppUi.text(this, "دوران الإيموجي", 13, p.text, false));
        rotBar = bar(0, 360, v -> { StickerCanvas.EmojiLayer l = selEmoji(); if (l != null) { l.rot = v - 180; canvas.invalidate(); } });
        tabBody.addView(rotBar);
        tabBody.addView(AppUi.secondary(this, "مسح الاختيار", v -> {
            for (int i = canvas.layers.size() - 1; i >= 0; i--) if (canvas.layers.get(i) instanceof StickerCanvas.EmojiLayer) canvas.layers.remove(i);
            canvas.selected = null;
            canvas.refresh();
        }));
        syncEmojiSliders();
    }

    interface IntCb { void on(int v); }

    SeekBar bar(int min, int max, IntCb cb) {
        SeekBar s = new SeekBar(this);
        s.setMin(min);
        s.setMax(max);
        s.setProgressTintList(ColorStateList.valueOf(p.accent));
        s.setThumbTintList(ColorStateList.valueOf(p.accent));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (user) cb.on(v); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { canvas.refresh(); }
        });
        s.setPadding(AppUi.dp(this, 8), AppUi.dp(this, 10), AppUi.dp(this, 8), AppUi.dp(this, 14));
        return s;
    }

    StickerCanvas.EmojiLayer selEmoji() {
        if (canvas.selected instanceof StickerCanvas.EmojiLayer) return (StickerCanvas.EmojiLayer) canvas.selected;
        for (int i = canvas.layers.size() - 1; i >= 0; i--) if (canvas.layers.get(i) instanceof StickerCanvas.EmojiLayer) return (StickerCanvas.EmojiLayer) canvas.layers.get(i);
        return null;
    }

    void syncEmojiSliders() {
        StickerCanvas.EmojiLayer l = selEmoji();
        if (l == null || sizeBar == null) return;
        sizeBar.setProgress(Math.round(l.scale * 100));
        rotBar.setProgress(Math.round(((l.rot % 360) + 540) % 360));
    }

    void addEmoji(String em) {
        int n = 0;
        StickerCanvas.EmojiLayer first = null;
        for (StickerCanvas.Layer l : canvas.layers) if (l instanceof StickerCanvas.EmojiLayer) { n++; if (first == null) first = (StickerCanvas.EmojiLayer) l; }
        if (n >= 2 && first != null) canvas.layers.remove(first);
        StickerCanvas.EmojiLayer e = new StickerCanvas.EmojiLayer(em);
        if (n == 1) { e.cx = StickerCanvas.S * 0.66f; e.cy = StickerCanvas.S * 0.62f; e.scale = 0.75f; }
        canvas.add(e);
        syncEmojiSliders();
    }

    // ---------------------------------------------------------------- رسم
    void drawTab() {
        tabBody.addView(AppUi.text(this, "ارسم بإصبعك", 13, p.sub, true));
        LinearLayout w = wrapRow();
        w.addView(chip("رفيع", canvas.penWidth == 8, v -> { canvas.penWidth = 8; showTab("draw"); }));
        w.addView(chip("وسط", canvas.penWidth == 14, v -> { canvas.penWidth = 14; showTab("draw"); }));
        w.addView(chip("عريض", canvas.penWidth == 26, v -> { canvas.penWidth = 26; showTab("draw"); }));
        tabBody.addView(w);
        tabBody.addView(swatches(canvas.penColor, col -> { canvas.penColor = col; showTab("draw"); }));
        LinearLayout b = wrapRow();
        b.addView(AppUi.secondary(this, "تراجع", v -> canvas.undoStroke()), new LinearLayout.LayoutParams(0, -2, 1));
        b.addView(new View(this), new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
        b.addView(AppUi.secondary(this, "مسح الرسم", v -> canvas.clearStrokes()), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = AppUi.dp(this, 8);
        tabBody.addView(b, bl);
    }

    // ---------------------------------------------------------------- الإطار
    void frameTab() {
        tabBody.addView(AppUi.text(this, "إطار أبيض حول الملصق", 13, p.sub, true));
        LinearLayout r = wrapRow();
        String[] n = {"بدون", "رفيع", "عريض"};
        for (int i = 0; i < 3; i++) { final int f = i; r.addView(chip(n[i], canvas.frame == i, v -> { canvas.frame = f; canvas.refresh(); showTab("frame"); })); }
        tabBody.addView(r);
    }

    // ---------------------------------------------------------------- الصورة
    void imageTab() {
        tabBody.addView(AppUi.text(this, "الصورة", 13, p.sub, true));
        LinearLayout r = wrapRow();
        r.addView(AppUi.primary(this, image.useCut ? "رجّع الخلفية" : "شيل الخلفية", v -> {
            if (image.useCut) { image.useCut = false; canvas.refresh(); showTab("image"); }
            else removeBg();
        }), new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(new View(this), new LinearLayout.LayoutParams(AppUi.dp(this, 8), 1));
        r.addView(AppUi.secondary(this, "صورة أخرى", v -> pickPhoto()), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = AppUi.dp(this, 10);
        tabBody.addView(r, lp);
    }

    void pickPhoto() {
        Intent i = ScanTextActivity.hasPhotoPicker() ? new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
                : new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, REQ_PHOTO); } catch (ActivityNotFoundException e) { AppUi.toast(this, "لا يوجد تطبيق صور"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PHOTO || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        Bitmap bm = ScanTextActivity.load(this, u, 1024);
        if (bm == null) { AppUi.toast(this, "تعذّرت قراءة الصورة"); return; }
        if (image != null) canvas.layers.remove(image);
        image = new StickerCanvas.ImageLayer(bm);
        canvas.layers.add(0, image);
        canvas.selected = image;
        canvas.refresh();
        showTab("image");
        removeBg();
    }

    void removeBg() {
        if (image == null) return;
        if (image.cut != null) { image.useCut = true; canvas.refresh(); showTab("image"); return; }
        MlBridge ml = Ml.get();
        if (ml == null) { AppUi.toast(this, Ml.MISSING); return; }
        AppUi.toast(this, "جارٍ إزالة الخلفية…");
        final StickerCanvas.ImageLayer target = image;
        ml.removeBackground(this, image.orig, new MlBridge.Cb<Bitmap>() {
            @Override public void ok(Bitmap v) {
                target.cut = v;
                target.useCut = true;
                canvas.refresh();
                if (target == image && tab.equals("image")) showTab("image");
            }
            @Override public void err(String msg) {
                AppUi.toast(StickerMakerActivity.this, "تعذّرت إزالة الخلفية الآن. اتصل بالإنترنت أول مرة ليُنزّل النموذج ثم حاول مجدداً");
            }
        });
    }

    void save() {
        if (canvas.empty()) { AppUi.toast(this, "أضف صورة أو كلاماً أو إيموجي أولاً"); return; }
        canvas.selected = null;
        Bitmap b = canvas.render(512);
        File f = Stickers.newFile(this, "webp");
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, o);
            AppUi.toast(this, "حُفظ في «ملصقاتي»");
            finish();
        } catch (Exception e) { AppUi.toast(this, "تعذّر الحفظ"); }
    }
}
