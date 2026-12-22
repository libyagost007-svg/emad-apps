package ly.emad.cards;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * محاكاة حيّة لشاشة «معلومات التطبيق» في إعدادات الجهاز، مع هالة نابضة فوق المكان الصح
 * خطوة بخطوة. أرسمها كاملة بنفسي فالهالة تتثبّت على البكسل الدقيق للزر.
 * الواجهة عربية (RTL): الرجوع أعلى اليمين و«مزيد» أعلى اليسار (النظام يعكس الشريط).
 */
final class PhoneMock extends View {

    interface OnTap { void onTap(); }

    private final Theme th;
    private final DeviceGuide.Family fam;
    private final Typeface reg, bold;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private int step = 0;
    private OnTap tap;

    /** النص الظاهر على زر القائمة حسب الواجهة: سامسونج «مزيد»، غيرها ثلاث نقاط. */
    private final boolean samsungMore;

    PhoneMock(Context c, Theme th, DeviceGuide.Family fam) {
        super(c);
        this.th = th;
        this.fam = fam;
        this.samsungMore = (fam == DeviceGuide.Family.SAMSUNG);
        this.reg = c.getResources().getFont(R.font.tajawal);
        this.bold = c.getResources().getFont(R.font.tajawal_bold);
        this.d = c.getResources().getDisplayMetrics().density;
    }

    void setStep(int s) { step = s; invalidate(); }
    int stepCount() { return 3; }
    void setOnTap(OnTap t) { tap = t; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP && tap != null) { tap.onTap(); return true; }
        return true;
    }

    @Override
    protected void onDraw(Canvas cv) {
        float W = getWidth(), H = getHeight();
        // إطار الجهاز
        float bez = dp(6);
        RectF dev = new RectF(bez, bez, W - bez, H - bez);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF0E1116);
        rr(cv, dev, dp(30));
        // الشاشة
        RectF s = new RectF(dev.left + dp(4), dev.top + dp(4), dev.right - dp(4), dev.bottom - dp(4));
        p.setColor(0xFFF4F5F7);
        rr(cv, s, dp(26));
        cv.save();
        cv.clipPath(roundPath(s, dp(26)));

        float sx = s.left, sy = s.top, sw = s.width(), sh = s.height();

        // شريط الحالة
        p.setColor(0xFFF4F5F7);
        cv.drawRect(sx, sy, s.right, sy + sh * 0.055f, p);
        p.setColor(0xFF3A414B);
        p.setTypeface(bold);
        p.setTextSize(sh * 0.028f);
        p.setTextAlign(Paint.Align.LEFT);
        cv.drawText("9:41", sx + sw * 0.07f, sy + sh * 0.042f, p);
        // أيقونات يمين شريط الحالة
        p.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("▮ ▾ ⚹", s.right - sw * 0.07f, sy + sh * 0.042f, p);

        // الشريط العلوي: الرجوع يمين، العنوان، «مزيد» يسار
        float barTop = sy + sh * 0.07f, barH = sh * 0.075f, barMid = barTop + barH / 2;
        // سهم الرجوع (يمين في RTL)
        p.setColor(0xFF3A414B);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2.4f));
        p.setStrokeCap(Paint.Cap.ROUND);
        float bx = s.right - sw * 0.085f, bq = sh * 0.018f;
        Path back = new Path();
        back.moveTo(bx - bq, barMid - bq);
        back.lineTo(bx + bq * 0.2f, barMid);
        back.lineTo(bx - bq, barMid + bq);
        cv.drawPath(back, p);
        p.setStyle(Paint.Style.FILL);
        // العنوان
        p.setColor(0xFF20272F);
        p.setTypeface(bold);
        p.setTextSize(sh * 0.032f);
        p.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("معلومات التطبيق", s.right - sw * 0.17f, barMid + sh * 0.012f, p);

        // زر «مزيد» / النقاط الثلاث (يسار)
        float mx = sx + sw * 0.11f;
        boolean menuTarget = (step == 0);
        if (samsungMore) {
            p.setColor(menuTarget ? th.acc : 0xFF3A414B);
            p.setTypeface(bold);
            p.setTextSize(sh * 0.03f);
            p.setTextAlign(Paint.Align.CENTER);
            cv.drawText("مزيد", mx, barMid + sh * 0.011f, p);
        } else {
            p.setColor(menuTarget ? th.acc : 0xFF3A414B);
            p.setStyle(Paint.Style.FILL);
            for (int i = -1; i <= 1; i++) cv.drawCircle(mx, barMid + i * sh * 0.022f, dp(2.3f), p);
        }

        // هوية التطبيق
        float icR = sh * 0.062f, icY = barTop + barH + sh * 0.085f, icX = sx + sw / 2;
        RectF ic = new RectF(icX - icR, icY - icR, icX + icR, icY + icR);
        p.setShader(new LinearGradient(ic.left, ic.top, ic.right, ic.bottom,
                th.acc, th.deep, Shader.TileMode.CLAMP));
        rr(cv, ic, icR * 0.42f);
        p.setShader(null);
        // قوس الجسر داخل الأيقونة
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2.6f));
        p.setColor(0xFFFFFFFF);
        RectF arc = new RectF(ic.left + icR * 0.35f, icY - icR * 0.1f, ic.right - icR * 0.35f, icY + icR * 0.7f);
        cv.drawArc(arc, 180, 180, false, p);
        cv.drawLine(arc.left, icY + icR * 0.3f, arc.left, icY + icR * 0.62f, p);
        cv.drawLine(arc.right, icY + icR * 0.3f, arc.right, icY + icR * 0.62f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF20272F);
        p.setTypeface(bold);
        p.setTextSize(sh * 0.036f);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText("جسر", icX, icY + icR + sh * 0.055f, p);
        p.setColor(0xFF8A929D);
        p.setTypeface(reg);
        p.setTextSize(sh * 0.024f);
        cv.drawText("ly.emad.cards", icX, icY + icR + sh * 0.092f, p);

        // صفوف الإعدادات
        String[] rows = {"الأذونات", "الإشعارات", "التخزين", "البطارية"};
        float rowTop = icY + icR + sh * 0.14f, rowH = sh * 0.082f;
        for (int i = 0; i < rows.length; i++) {
            float ry = rowTop + i * rowH;
            p.setColor(0xFFFFFFFF);
            cv.drawRect(sx + sw * 0.05f, ry, s.right - sw * 0.05f, ry + rowH - dp(6), p);
            p.setColor(0xFF2A313A);
            p.setTypeface(reg);
            p.setTextSize(sh * 0.028f);
            p.setTextAlign(Paint.Align.RIGHT);
            cv.drawText(rows[i], s.right - sw * 0.1f, ry + rowH * 0.42f, p);
            p.setColor(0xFFE4E7EB);
            cv.drawRect(sx + sw * 0.05f, ry + rowH - dp(6), s.right - sw * 0.05f, ry + rowH - dp(5), p);
        }

        float tcx = mx, tcy = barMid; // هدف الهالة الافتراضي: زر القائمة

        // الخطوة 1: القائمة المنسدلة مفتوحة من زر «مزيد» (يسار)
        if (step >= 1) {
            if (step == 1) dim(cv, s, 0x22000000);
            float mw = sw * 0.62f, mLeft = sx + sw * 0.06f, mTop = barTop + barH * 0.75f;
            String[] items = {"إلغاء التثبيت", "فتح", "السماح بالإعدادات المقيّدة"};
            float ih = sh * 0.07f, mh = ih * items.length + dp(12);
            RectF menu = new RectF(mLeft, mTop, mLeft + mw, mTop + mh);
            shadowCard(cv, menu, dp(16));
            for (int i = 0; i < items.length; i++) {
                float iy = mTop + dp(6) + i * ih;
                boolean isTarget = (i == items.length - 1);
                if (isTarget && step == 1) {
                    p.setColor(withA(th.acc, 28));
                    RectF hl = new RectF(mLeft + dp(6), iy, menu.right - dp(6), iy + ih);
                    rr(cv, hl, dp(10));
                }
                p.setColor(isTarget ? th.deep : 0xFF2A313A);
                p.setTypeface(isTarget ? bold : reg);
                p.setTextSize(sh * 0.027f);
                p.setTextAlign(Paint.Align.RIGHT);
                cv.drawText(items[i], menu.right - sw * 0.05f, iy + ih * 0.6f, p);
            }
            if (step == 1) { tcx = menu.right - sw * 0.5f; tcy = mTop + dp(6) + (items.length - 0.5f) * ih; }
        }

        // الخطوة 2: نافذة التأكيد
        if (step == 2) {
            dim(cv, s, 0x55000000);
            float dw = sw * 0.78f, dLeft = sx + (sw - dw) / 2, dTop = sy + sh * 0.34f, dh = sh * 0.3f;
            RectF dlg = new RectF(dLeft, dTop, dLeft + dw, dTop + dh);
            shadowCard(cv, dlg, dp(22));
            p.setColor(0xFF1B222B);
            p.setTypeface(bold);
            p.setTextSize(sh * 0.032f);
            p.setTextAlign(Paint.Align.RIGHT);
            cv.drawText("السماح بالإعدادات المقيّدة؟", dlg.right - sw * 0.06f, dTop + sh * 0.06f, p);
            p.setColor(0xFF69717B);
            p.setTypeface(reg);
            p.setTextSize(sh * 0.025f);
            cv.drawText("للتطبيقات من خارج المتجر.", dlg.right - sw * 0.06f, dTop + sh * 0.11f, p);
            cv.drawText("اضغط «السماح» لتفعيل جسر.", dlg.right - sw * 0.06f, dTop + sh * 0.145f, p);
            // أزرار
            float by = dTop + dh - sh * 0.055f;
            p.setColor(0xFF8A929D);
            p.setTypeface(bold);
            p.setTextSize(sh * 0.028f);
            p.setTextAlign(Paint.Align.CENTER);
            cv.drawText("إلغاء", dLeft + dw * 0.3f, by, p);
            // زر السماح (هدف الهالة)
            float okx = dLeft + dw * 0.72f;
            RectF ok = new RectF(okx - dw * 0.18f, by - sh * 0.032f, okx + dw * 0.18f, by + sh * 0.016f);
            p.setColor(withA(th.acc, 30));
            rr(cv, ok, dp(12));
            p.setColor(th.deep);
            cv.drawText("السماح", okx, by, p);
            tcx = okx; tcy = (ok.top + ok.bottom) / 2;
        }

        // الهالة فوق الهدف
        float rCore = sh * 0.03f, rMax = sh * 0.075f;
        Halo.draw(cv, p, tcx, tcy, rCore, rMax, th.acc);
        p.setShader(null);

        cv.restore();
        postInvalidateOnAnimation();
    }

    // ===== أدوات رسم =====
    private void dim(Canvas cv, RectF s, int color) {
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        cv.drawRect(s, p);
    }

    private void shadowCard(Canvas cv, RectF r, float rad) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x33000000);
        rr(cv, new RectF(r.left, r.top + dp(3), r.right, r.bottom + dp(5)), rad);
        p.setColor(0xFFFFFFFF);
        rr(cv, r, rad);
    }

    private void rr(Canvas cv, RectF r, float rad) { cv.drawRoundRect(r, rad, rad, p); }

    private Path roundPath(RectF r, float rad) {
        Path pa = new Path();
        pa.addRoundRect(r, rad, rad, Path.Direction.CW);
        return pa;
    }

    private int withA(int c, int a) { return Color.argb(a, Color.red(c), Color.green(c), Color.blue(c)); }
    private float dp(float v) { return v * d; }
}
