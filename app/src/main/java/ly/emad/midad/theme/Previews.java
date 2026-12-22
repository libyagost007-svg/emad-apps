package ly.emad.midad.theme;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;
import java.util.function.IntConsumer;


/** Preview views: the gallery card box and the live interactive keyboard preview. */
final class Previews {
    private Previews() { }

    /** Gallery card preview: aspect 1.3:1, radius 16 dp, day|night split for auto themes, selected outline, Pro badge, options button. */
    static final class Card extends View {
        KTheme day, night;
        boolean selected, proBadge, options;
        int accentOutline;
        float aspect = 1.3f, radiusDp = 16;
        Runnable onOptions;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF(), half = new RectF();
        private final Ui ui;

        Card(Context c, Ui ui) { super(c); this.ui = ui; }

        void set(KTheme day, KTheme night, boolean selected) {
            this.day = day; this.night = night; this.selected = selected;
            accentOutline = day.accent;
            invalidate();
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            setMeasuredDimension(w, Math.round(w / aspect));
        }

        @Override protected void onDraw(Canvas cv) {
            if (day == null) return;
            float d = getResources().getDisplayMetrics().density, pad = selected ? 2.5f * d : 0.5f * d;
            box.set(pad, pad, getWidth() - pad, getHeight() - pad);
            float rad = radiusDp * d;
            day.scale = night == null ? box.width() / (390 * d) : box.width() / (390 * d);
            if (night == null) Mini.draw(getContext(), cv, box, day, 2600, rad, null, -1);
            else {
                night.scale = day.scale;
                cv.save();
                half.set(box.left, box.top, box.centerX(), box.bottom);
                cv.clipRect(half);
                Mini.draw(getContext(), cv, box, day, 2600, rad, null, -1);
                cv.restore();
                cv.save();
                half.set(box.centerX(), box.top, box.right, box.bottom);
                cv.clipRect(half);
                Mini.draw(getContext(), cv, box, night, 2600, rad, null, -1);
                cv.restore();
            }
            p.setStyle(Paint.Style.STROKE);
            if (selected) {
                p.setStrokeWidth(2 * d);
                p.setColor(accentOutline | 0xFF000000);
                p.setShadowLayer(6 * d, 0, 0, Col.alpha(accentOutline, 0.7f));
                cv.drawRoundRect(box, rad, rad, p);
                p.clearShadowLayer();
            } else {
                p.setStrokeWidth(Math.max(1, 0.8f * d));
                p.setColor(Col.alpha(ui.ink, 0.1f));
                cv.drawRoundRect(box, rad, rad, p);
            }
            p.setStyle(Paint.Style.FILL);
            if (proBadge) {
                float r = 11 * d, cx = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? box.left + 6 * d + r : box.right - 6 * d - r, cy = box.top + 6 * d + r;
                p.setColor(Col.alpha(ui.dark ? 0xFF15161C : 0xFFFFFFFF, 0.7f));
                cv.drawCircle(cx, cy, r, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(0.8f * d);
                p.setColor(Col.alpha(ui.ink, 0.25f));
                cv.drawCircle(cx, cy, r, p);
                p.setStyle(Paint.Style.FILL);
                crown(cv, cx, cy, 6.5f * d, 0xFFE9B949);
            }
            if (options) {
                float r = 14 * d, cx = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? box.right - 5 * d - r : box.left + 5 * d + r, cy = box.top + 5 * d + r;
                p.setColor(0x73000000);
                cv.drawCircle(cx, cy, r, p);
                p.setColor(0xFFFFFFFF);
                for (int i = -1; i <= 1; i++) cv.drawCircle(cx, cy + i * 4.5f * d, 1.7f * d, p);
            }
        }

        private final Path cp = new Path();
        private void crown(Canvas cv, float cx, float cy, float s, int col) {
            cp.reset();
            cp.moveTo(cx - s, cy + s * 0.6f);
            cp.lineTo(cx - s, cy - s * 0.5f);
            cp.lineTo(cx - s * 0.45f, cy);
            cp.lineTo(cx, cy - s * 0.75f);
            cp.lineTo(cx + s * 0.45f, cy);
            cp.lineTo(cx + s, cy - s * 0.5f);
            cp.lineTo(cx + s, cy + s * 0.6f);
            cp.close();
            p.setColor(col);
            cv.drawPath(cp, p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (options && onOptions != null && e.getAction() == MotionEvent.ACTION_UP) {
                float d = getResources().getDisplayMetrics().density, r = 16 * d;
                float cx = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? getWidth() - 5 * d - r : 5 * d + r, cy = 5 * d + r;
                if (Math.hypot(e.getX() - cx, e.getY() - cy) < r * 1.4f) { onOptions.run(); return true; }
            }
            return super.onTouchEvent(e);
        }
    }

    /** Live preview: animates scenes / RGB / press lighting and reacts to touches. */
    static class Live extends View {
        KTheme theme;
        float aspect = 1.35f, radiusDp = 20;
        int selectedGroup = -1;
        IntConsumer onKey;          // receives the touched slot's role
        java.util.function.Consumer<Mini.Slot> onSlot;
        private List<Mini.Slot> slots;
        private final RectF box = new RectF();
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui;
        /** Optional extra transform for the press motion demo. */
        int pressMotion = -1;

        Live(Context c, Ui ui) {
            super(c);
            this.ui = ui;
            border.setStyle(Paint.Style.STROKE);
        }

        void setTheme(KTheme t) { theme = t; slots = null; invalidate(); }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            setMeasuredDimension(w, Math.round(w / aspect));
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { slots = null; }

        @Override protected void onDraw(Canvas cv) {
            if (theme == null) return;
            float d = getResources().getDisplayMetrics().density;
            box.set(0, 0, getWidth(), getHeight());
            theme.scale = Math.min(1f, box.width() / (390 * d));
            if (slots == null) slots = Mini.layout(box, theme, d);
            long now = SystemClock.uptimeMillis();
            boolean anim = false;
            for (Mini.Slot s : slots) {
                if (s.downAt >= 0) {
                    float up = s.upAt < 0 ? 1f : 1f - Math.min(1f, (now - s.upAt) / 170f);
                    float dn = Math.min(1f, (now - s.downAt) / 45f);
                    s.press = Math.min(dn, up);
                    if (s.upAt >= 0 && now - s.upAt > 170 && (pressMotion <= 0 || now - s.downAt > 600)) { s.downAt = -1; s.upAt = -1; s.press = 0; }
                    else anim = true;
                }
            }
            if (pressMotion > 0) {
                cv.save();
                Path clip = new Path();
                clip.addRoundRect(box, radiusDp * d, radiusDp * d, Path.Direction.CW);
                cv.clipPath(clip);
                theme.drawBackground(getContext(), cv, box, 0, now);
                for (Mini.Slot s : slots) {
                    cv.save();
                    if (s.downAt >= 0) Motion.applyPress(cv, s.r, pressMotion, Math.min(1f, (now - s.downAt) / (float) Motion.pressMs(pressMotion)), s.r.width() > 1.6f * s.r.height());
                    theme.drawKey(getContext(), cv, s.r, s.role, s.press, s.row, s.col);
                    Mini.label(getContext(), cv, theme, s);
                    cv.restore();
                }
                theme.drawOverlay(cv, now);
                cv.restore();
            } else Mini.draw(getContext(), cv, box, theme, now, radiusDp * d, slots, selectedGroup);
            border.setStrokeWidth(Math.max(1, d));
            border.setColor(Col.alpha(ui.ink, 0.1f));
            cv.drawRoundRect(box.left + 0.5f, box.top + 0.5f, box.right - 0.5f, box.bottom - 0.5f, radiusDp * d, radiusDp * d, border);
            if (anim || theme.animated()) postInvalidateOnAnimation();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (slots == null) return false;
            long now = SystemClock.uptimeMillis();
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                Mini.Slot best = null;
                float bd = Float.MAX_VALUE;
                for (Mini.Slot s : slots) {
                    float dd = (float) Math.hypot(s.r.centerX() - e.getX(), s.r.centerY() - e.getY());
                    if (s.r.contains(e.getX(), e.getY())) { best = s; break; }
                    if (dd < bd) { bd = dd; best = s; }
                }
                if (best != null) {
                    best.downAt = now; best.upAt = -1;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    if (onKey != null) onKey.accept(best.role);
                    if (onSlot != null) onSlot.accept(best);
                    invalidate();
                }
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                for (Mini.Slot s : slots) if (s.downAt >= 0 && s.upAt < 0) s.upAt = Math.max(now, s.downAt + 60);
                invalidate();
                return true;
            }
            return true;
        }

        /** Simulates a tap on a random letter (used to demo motions). */
        void demoTap() {
            if (slots == null || slots.isEmpty()) { post(this::demoTap); return; }
            Mini.Slot s = slots.get((int) (Math.random() * Math.min(20, slots.size())));
            long now = SystemClock.uptimeMillis();
            s.downAt = now; s.upAt = now + 110;
            invalidate();
        }
    }

}
