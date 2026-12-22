package ly.emad.midad.smart;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Square sticker editor (512 units): photo, text and emoji layers you move with one finger and scale/rotate with two,
 *  finger drawing, and a white frame around the shapes. */
public class StickerCanvas extends View {
    public static final float S = 512f;

    public abstract static class Layer {
        public float cx = S / 2, cy = S / 2, scale = 1, rot = 0;
        abstract float w();
        abstract float h();
        abstract void drawLocal(Canvas c);
        void draw(Canvas c) {
            c.save();
            c.translate(cx, cy);
            c.rotate(rot);
            c.scale(scale, scale);
            drawLocal(c);
            c.restore();
        }
        boolean hit(float x, float y) {
            Matrix m = new Matrix();
            m.postTranslate(-cx, -cy);
            m.postRotate(-rot);
            m.postScale(1 / scale, 1 / scale);
            float[] p = {x, y};
            m.mapPoints(p);
            float pad = 24 / scale;
            return Math.abs(p[0]) <= w() / 2 + pad && Math.abs(p[1]) <= h() / 2 + pad;
        }
    }

    public static class ImageLayer extends Layer {
        public Bitmap orig, cut;
        public boolean useCut;
        final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        public ImageLayer(Bitmap b) {
            orig = b;
            scale = Math.min(460f / b.getWidth(), 460f / b.getHeight());
        }
        Bitmap bm() { return useCut && cut != null ? cut : orig; }
        float w() { return orig.getWidth(); }
        float h() { return orig.getHeight(); }
        void drawLocal(Canvas c) { c.drawBitmap(bm(), -w() / 2, -h() / 2, p); }
    }

    public static class TextLayer extends Layer {
        public String text;
        public int color = Color.WHITE, style = 1; // 0 plain, 1 outline, 2 bubble
        public Typeface face = Typeface.DEFAULT_BOLD;
        StaticLayout layout;
        final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        public TextLayer(String s) { text = s; rebuild(); }
        public void rebuild() {
            tp.setTextSize(64);
            tp.setTypeface(face);
            int w = (int) Math.min(440, Math.max(60, StaticLayout.getDesiredWidth(text, tp) + 4));
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), tp, w).setAlignment(Layout.Alignment.ALIGN_CENTER).build();
        }
        float w() { return layout.getWidth() + (style == 2 ? 48 : 16); }
        float h() { return layout.getHeight() + (style == 2 ? 36 : 16); }
        void drawLocal(Canvas c) {
            if (style == 2) {
                Paint b = new Paint(Paint.ANTI_ALIAS_FLAG);
                b.setColor(Color.WHITE);
                RectF r = new RectF(-w() / 2, -h() / 2, w() / 2, h() / 2);
                c.drawRoundRect(r, 36, 36, b);
                Path tail = new Path();
                tail.moveTo(-w() / 4, h() / 2 - 2);
                tail.lineTo(-w() / 4 - 22, h() / 2 + 26);
                tail.lineTo(-w() / 4 + 26, h() / 2 - 2);
                tail.close();
                c.drawPath(tail, b);
            }
            c.save();
            c.translate(-layout.getWidth() / 2f, -layout.getHeight() / 2f);
            if (style == 1) {
                tp.setStyle(Paint.Style.STROKE);
                tp.setStrokeWidth(12);
                tp.setStrokeJoin(Paint.Join.ROUND);
                tp.setColor(color == Color.BLACK ? Color.WHITE : Color.BLACK);
                layout.draw(c);
                tp.setStyle(Paint.Style.FILL);
            }
            tp.setColor(style == 2 && color == Color.WHITE ? Color.BLACK : color);
            layout.draw(c);
            c.restore();
        }
    }

    public static class EmojiLayer extends Layer {
        public String emoji;
        final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        public EmojiLayer(String e) { emoji = e; tp.setTextSize(200); tp.setTextAlign(Paint.Align.CENTER); }
        float w() { return tp.measureText(emoji); }
        float h() { return 220; }
        void drawLocal(Canvas c) {
            Paint.FontMetrics fm = tp.getFontMetrics();
            c.drawText(emoji, 0, -(fm.ascent + fm.descent) / 2, tp);
        }
    }

    public static class Stroke { final Path path = new Path(); float width; int color; }

    public final List<Layer> layers = new ArrayList<>();
    public final List<Stroke> strokes = new ArrayList<>();
    public Layer selected;
    public boolean drawMode;
    public float penWidth = 14;
    public int penColor = Color.WHITE;
    /** 0 none, 1 thin, 2 wide. */
    public int frame = 1;
    public Runnable onChange;
    public interface OnTap { void tap(Layer l); }
    public OnTap onTap;

    final Paint checker = new Paint();
    final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG), selPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    Bitmap cache;
    boolean dragging;

    public StickerCanvas(Context c) {
        super(c);
        Bitmap ch = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        Canvas cc = new Canvas(ch);
        cc.drawColor(0xFF2A2D3A);
        Paint q = new Paint();
        q.setColor(0xFF353948);
        cc.drawRect(0, 0, 16, 16, q);
        cc.drawRect(16, 16, 32, 32, q);
        checker.setShader(new BitmapShader(ch, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeCap(Paint.Cap.ROUND);
        sp.setStrokeJoin(Paint.Join.ROUND);
        selPaint.setStyle(Paint.Style.STROKE);
        selPaint.setColor(0xCCA0ADE6);
        selPaint.setStrokeWidth(3);
        selPaint.setPathEffect(new android.graphics.DashPathEffect(new float[]{14, 10}, 0));
    }

    @Override protected void onMeasure(int w, int h) {
        int s = MeasureSpec.getSize(w);
        setMeasuredDimension(s, s);
    }

    float k() { return getWidth() / S; }

    /** Draws everything in 512 units (no frame). */
    public void drawContent(Canvas c) {
        for (Stroke s : strokes) {
            sp.setStrokeWidth(s.width);
            sp.setColor(s.color);
            c.drawPath(s.path, sp);
        }
        for (Layer l : layers) l.draw(c);
    }

    /** Content with the white frame around shapes. */
    public Bitmap render(int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float pad = frame == 0 ? 0 : frame == 1 ? 10 : 20;
        float s = (size - 2 * pad * size / S) / S;
        c.translate(pad * size / S, pad * size / S);
        c.scale(s, s);
        drawContent(c);
        if (frame == 0) return b;
        Bitmap alpha = b.extractAlpha();
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas oc = new Canvas(out);
        Paint w = new Paint(Paint.ANTI_ALIAS_FLAG);
        w.setColor(Color.WHITE);
        float r = (frame == 1 ? 7 : 16) * size / S;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            oc.drawBitmap(alpha, (float) (Math.cos(a) * r), (float) (Math.sin(a) * r), w);
        }
        oc.drawBitmap(alpha, 0, 0, w);
        oc.drawBitmap(b, 0, 0, null);
        return out;
    }

    public boolean empty() { return layers.isEmpty() && strokes.isEmpty(); }

    void changed() {
        cache = null;
        invalidate();
        if (onChange != null) onChange.run();
    }

    @Override protected void onDraw(Canvas c) {
        float r = getWidth() * 0.06f;
        c.save();
        Path clip = new Path();
        clip.addRoundRect(new RectF(0, 0, getWidth(), getHeight()), r, r, Path.Direction.CW);
        c.clipPath(clip);
        c.drawRect(0, 0, getWidth(), getHeight(), checker);
        if (frame != 0 && !dragging && !empty()) {
            if (cache == null || cache.getWidth() != getWidth()) cache = render(getWidth());
            c.drawBitmap(cache, 0, 0, null);
        } else {
            c.save();
            c.scale(k(), k());
            drawContent(c);
            c.restore();
        }
        if (selected != null && !drawMode && layers.contains(selected)) {
            c.save();
            c.scale(k(), k());
            c.translate(selected.cx, selected.cy);
            c.rotate(selected.rot);
            float w = selected.w() * selected.scale / 2 + 10, h = selected.h() * selected.scale / 2 + 10;
            c.drawRoundRect(new RectF(-w, -h, w, h), 16, 16, selPaint);
            c.restore();
        }
        c.restore();
    }

    // ---------------------------------------------------------------- touch
    float lx, ly, lDist, lAngle, downX, downY;
    long downT;
    Stroke cur;
    boolean moved;

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        getParent().requestDisallowInterceptTouchEvent(true);
        float x = e.getX() / k(), y = e.getY() / k();
        if (drawMode) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    cur = new Stroke();
                    cur.width = penWidth;
                    cur.color = penColor;
                    cur.path.moveTo(x, y);
                    cur.path.lineTo(x + 0.1f, y);
                    strokes.add(cur);
                    dragging = true;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (cur != null) { cur.path.lineTo(x, y); invalidate(); }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    cur = null;
                    dragging = false;
                    changed();
                    return true;
            }
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                selected = null;
                for (int i = layers.size() - 1; i >= 0; i--) if (layers.get(i).hit(x, y)) { selected = layers.get(i); break; }
                lx = x; ly = y; downX = x; downY = y; downT = System.currentTimeMillis();
                moved = false;
                dragging = selected != null;
                invalidate();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() >= 2) { lDist = dist(e); lAngle = angle(e); }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (selected == null) return true;
                if (e.getPointerCount() >= 2) {
                    float d = dist(e), a = angle(e);
                    if (lDist > 0) selected.scale = Math.max(0.08f, Math.min(8f, selected.scale * d / lDist));
                    selected.rot += a - lAngle;
                    lDist = d;
                    lAngle = a;
                    moved = true;
                } else {
                    if (Math.abs(x - downX) + Math.abs(y - downY) > 6) moved = true;
                    selected.cx += x - lx;
                    selected.cy += y - ly;
                }
                lx = x; ly = y;
                invalidate();
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                int up = e.getActionIndex(), keep = up == 0 ? 1 : 0;
                lx = e.getX(keep) / k();
                ly = e.getY(keep) / k();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (!moved && selected != null && System.currentTimeMillis() - downT < 300 && onTap != null) onTap.tap(selected);
                changed();
                return true;
        }
        return true;
    }

    static float dist(MotionEvent e) { return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); }
    static float angle(MotionEvent e) { return (float) Math.toDegrees(Math.atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0))); }

    public void add(Layer l) { layers.add(l); selected = l; changed(); }
    public void remove(Layer l) { layers.remove(l); if (selected == l) selected = null; changed(); }
    public void undoStroke() { if (!strokes.isEmpty()) { strokes.remove(strokes.size() - 1); changed(); } }
    public void clearStrokes() { strokes.clear(); changed(); }
    public void refresh() { changed(); }
}
