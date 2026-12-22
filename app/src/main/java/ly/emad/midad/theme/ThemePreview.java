package ly.emad.midad.theme;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;


/** Gallery card: a mini keyboard drawn with a theme on its own background (automatic themes: day half | night half).
 *  Width from the parent, height = width / 1.3. Drawn as vectors in onDraw like the 2.x gallery (hardware display lists: no
 *  bitmap per card, so a gallery of all themes stays light); generated pictures load in the background and the card redraws
 *  when they are ready. {@link #setSelected(boolean)} draws a gold outline around the card. */
final class ThemePreview extends View {
    static final float ASPECT = 1.3f;
    private final String id;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path clip = new Path();
    private String state;
    private Painter day, night;

    ThemePreview(Context c, String id) {
        super(c);
        this.id = id == null ? "" : id;
        density = c.getResources().getDisplayMetrics().density;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setForceDarkAllowed(false);
        setContentDescription(Themes.name(c, this.id));
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED || w <= 0) w = Math.round(160 * density);
        int h = Math.round(w / ASPECT);
        if (MeasureSpec.getMode(hs) == MeasureSpec.EXACTLY) h = MeasureSpec.getSize(hs);
        else if (MeasureSpec.getMode(hs) == MeasureSpec.AT_MOST) h = Math.min(h, MeasureSpec.getSize(hs));
        setMeasuredDimension(w, Math.max(1, h));
    }

    private void resolve() {
        String st = Themes.stateKey(getContext(), id);
        if (st.equals(state) && day != null) return;
        state = st;
        KTheme d = Themes.resolveFor(getContext(), id, false);
        KTheme n = Themes.isAutoId(getContext(), id) ? Themes.resolveFor(getContext(), id, true) : null;
        day = d == null ? null : new Painter(d, density, this::invalidate);
        night = n == null ? null : new Painter(n, density, this::invalidate);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        resolve();
        float rad = 14 * density;
        box.set(0, 0, w, h);
        if (day == null) {
            paint.setColor(0x22888888);
            c.drawRoundRect(box, rad, rad, paint);
            return;
        }
        int save = c.save();
        clip.reset();
        clip.addRoundRect(box, rad, rad, Path.Direction.CW);
        c.clipPath(clip);
        float scale = w / (360f * density);
        drawMini(c, box, day, scale);
        if (night != null) {
            c.clipRect(w / 2f, 0, w, h);
            drawMini(c, box, night, scale);
            c.restoreToCount(save);
            save = c.save();
            paint.setColor(0x66FFFFFF);
            paint.setStrokeWidth(Math.max(1f, density));
            c.drawLine(w / 2f, 0, w / 2f, h, paint);
        }
        c.restoreToCount(save);
        if (isSelected()) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f * density);
            paint.setColor(0xFFD4AF37);
            float in = 1.25f * density;
            box.set(in, in, w - in, h - in);
            c.drawRoundRect(box, rad - in, rad - in, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    @Override public void setSelected(boolean s) { super.setSelected(s); invalidate(); }

    /** The start of his own rows (default layout, ض at the left, delete at the right). */
    private static final String[][] ROWS = {{"ض", "ص", "ق", "ف", "غ", "ع", "ه"}, {"ش", "س", "ي", "ب", "ل", "ا", "ت"}, {"ظ", "ط", "ذ", "د", "ز", "ر"}};

    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG), ip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF(), capR = new RectF();
    private final Path q = new Path();

    /** A 4-row mini keyboard (7 keys a row, delete, ?123, emoji, space, enter) in box drawn by p. */
    private void drawMini(Canvas cv, RectF box, Painter p, float scale) {
        p.scale = Math.max(0.35f, Math.min(1f, scale));
        p.drawBackground(cv, box, 4_200L);
        float top = box.top + box.height() * 0.05f, bottom = box.bottom - box.height() * 0.04f;
        float rowH = (bottom - top) / 4f;
        float sd = this.density * p.scale;
        float gy = Math.min(p.rowGapDp() * sd * 0.6f, rowH * 0.16f), gx = Math.min(p.keyInsetDp() * sd, rowH * 0.12f);
        float side = box.width() * 0.015f;
        float unit = (box.width() - 2 * side) / 7f;
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(Typeface.DEFAULT);
        ip.setStyle(Paint.Style.STROKE);
        ip.setStrokeCap(Paint.Cap.ROUND);
        ip.setStrokeJoin(Paint.Join.ROUND);
        for (int row = 0; row < 3; row++) {
            String[] keys = ROWS[row];
            for (int i = 0; i < keys.length; i++) {
                float l = box.left + side + i * unit;
                r.set(l + gx, top + row * rowH + gy, l + unit - gx, top + (row + 1) * rowH - gy);
                key(cv, p, r, capR, KTheme.ROLE_LETTER, row, i, keys[i], "r" + row + "c" + i, tp, ip, box);
            }
            if (row == 2) {
                float l = box.left + side + 6 * unit;
                r.set(l + gx, top + row * rowH + gy, l + unit - gx, top + (row + 1) * rowH - gy);
                key(cv, p, r, capR, KTheme.ROLE_DELETE, row, 6, null, "delete", tp, ip, box);
            }
        }
        float[] wu = {1.5f, 1f, 3f, 1.5f};
        int[] roles = {KTheme.ROLE_MODE, KTheme.ROLE_EMOJI, KTheme.ROLE_SPACE, KTheme.ROLE_ACCENT};
        String[] labels = {"؟١٢٣", null, "", null};
        String[] pics = {"symbols", "emoji", "space", "enter"};
        float x = box.left + side;
        for (int i = 0; i < 4; i++) {
            r.set(x + gx, top + 3 * rowH + gy, x + wu[i] * unit - gx, bottom - gy);
            x += wu[i] * unit;
            key(cv, p, r, capR, roles[i], 3, i, labels[i], pics[i], tp, ip, box);
        }
    }

    private void key(Canvas cv, Painter p, RectF r, RectF capR, int role, int row, int col, String label, String pic, Paint tp, Paint ip,
                            RectF box) {
        KTheme t = p.t;
        p.drawKey(cv, r, role, 0f, row, col, 0, pic);
        p.capRect(r, 0f, capR);
        int c = t.label(role, row, col, (r.centerX() - box.left) / box.width(), (r.centerY() - box.top) / box.height(), 4_200L);
        float hh = capR.height(), cx = capR.centerX(), cy = capR.centerY();
        if (label == null) {
            float sz = Math.min(hh * 0.5f, capR.width() * 0.5f) / 2f;
            ip.setColor(c);
            ip.setStrokeWidth(Math.max(1f, sz * 0.16f));
            q.reset();
            if (role == KTheme.ROLE_DELETE) {
                q.moveTo(cx - sz * 1.1f, cy);
                q.lineTo(cx - sz * 0.45f, cy - sz * 0.72f);
                q.lineTo(cx + sz, cy - sz * 0.72f);
                q.lineTo(cx + sz, cy + sz * 0.72f);
                q.lineTo(cx - sz * 0.45f, cy + sz * 0.72f);
                q.close();
                cv.drawPath(q, ip);
                float k = sz * 0.3f, ox = cx + sz * 0.22f;
                cv.drawLine(ox - k, cy - k, ox + k, cy + k, ip);
                cv.drawLine(ox - k, cy + k, ox + k, cy - k, ip);
            } else if (role == KTheme.ROLE_ACCENT) {
                q.moveTo(cx + sz * 0.9f, cy - sz * 0.8f);
                q.lineTo(cx + sz * 0.9f, cy + sz * 0.15f);
                q.lineTo(cx - sz * 0.9f, cy + sz * 0.15f);
                cv.drawPath(q, ip);
                cv.drawLine(cx - sz * 0.9f, cy + sz * 0.15f, cx - sz * 0.45f, cy - sz * 0.3f, ip);
                cv.drawLine(cx - sz * 0.9f, cy + sz * 0.15f, cx - sz * 0.45f, cy + sz * 0.6f, ip);
            } else {
                cv.drawCircle(cx, cy, sz * 0.95f, ip);
                cv.drawArc(cx - sz * 0.5f, cy - sz * 0.2f, cx + sz * 0.5f, cy + sz * 0.55f, 20, 140, false, ip);
                ip.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - sz * 0.35f, cy - sz * 0.25f, sz * 0.12f, ip);
                cv.drawCircle(cx + sz * 0.35f, cy - sz * 0.25f, sz * 0.12f, ip);
                ip.setStyle(Paint.Style.STROKE);
            }
            return;
        }
        if (label.isEmpty()) return;
        boolean letter = role == KTheme.ROLE_LETTER;
        tp.setTextSize(letter ? hh * 0.5f : hh * 0.34f);
        tp.setColor(c);
        p.styleLabel(tp);
        Paint.FontMetrics fm = tp.getFontMetrics();
        cv.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2, tp);
        tp.clearShadowLayer();
    }
}
