package ly.emad.miqat;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Random;

/**
 * يرسم وجه الساعة وعقاربها صورًا ثابتة مرة واحدة فقط عند الحفظ.
 * بعد ذلك يتولى مشغّل الشاشة تدوير العقارب بنفسه، فلا يعمل التطبيق في الخلفية أبدًا.
 */
final class Dial {
    private Dial() { }

    static final class Art {
        Bitmap dial, hour, min, sec;
        int bytes() {
            int n = dial.getByteCount() + hour.getByteCount() + min.getByteCount();
            return sec == null ? n : n + sec.getByteCount();
        }
    }

    static final int BAR = 0, IOS = 1, LEAF = 2, TAPER = 3, ORBIT = 4, CRESCENT = 5, STAR = 6, NEEDLE = 7,
            GLOW = 8, SEC = 9, SEC_DISC = 10;

    /** عقرب واحد؛ كل الأطوال بوحدة نصف قطر الوجه. */
    static final class Hand {
        final int type; final float len, tail, w; final int color; int color2; float glow; boolean round = true, outline;
        Hand(int type, float len, float tail, float w, int color) {
            this.type = type; this.len = len; this.tail = tail; this.w = w; this.color = color; this.color2 = color;
        }
        Hand c2(int c) { color2 = c; return this; }
        Hand glow(float g) { glow = g; return this; }
        Hand square() { round = false; return this; }
        Hand outline() { outline = true; return this; }
        float half() {
            switch (type) {
                case ORBIT: return w * 1.9f;
                case CRESCENT: case STAR: return w;
                case LEAF: return w * 0.62f;
                case SEC_DISC: return Math.max(w * 2.6f, w / 2);
                case IOS: return w * 0.8f;
                default: return w / 2f;
            }
        }
    }

    static final class Cap {
        final float r, r2; final int color, color2;
        Cap(float r, int color, float r2, int color2) { this.r = r; this.color = color; this.r2 = r2; this.color2 = color2; }
    }

    // ===================================================================================== الرسم الرئيسي

    static Art render(Context ctx, Cfg cfg, int size) {
        int S = Math.max(64, size) & ~1;
        float c = S / 2f;
        Face f = cfg.f();
        Bitmap dial = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(dial);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        // الخلفية
        if (cfg.shape != Face.SH_NONE && cfg.bgA > 0) {
            p.setColor(withAlpha(cfg.bg, cfg.bgA * 255 / 100));
            if (cfg.shape == Face.SH_CIRCLE) cv.drawCircle(c, c, c - 0.5f, p);
            else {
                float rr = cfg.shape == Face.SH_SQUIRCLE ? S * 0.225f : S * 0.12f;
                cv.drawRoundRect(new RectF(0.5f, 0.5f, S - 0.5f, S - 0.5f), rr, rr, p);
            }
        }
        float R;
        if (cfg.shape == Face.SH_NONE) R = c * 0.95f;
        else if (cfg.shape == Face.SH_CIRCLE) R = c * (f.id == Face.PHOTO ? 0.80f : f.id == Face.GX_DOTS ? 0.86f : 0.90f);
        else R = c * 0.86f;

        int a = cfg.alpha * 255 / 100;
        cv.saveLayerAlpha(0, 0, S, S, a);
        Hand hh, mh, sh; Cap cap; boolean shadow = false;
        int acc = cfg.accent;
        p.reset(); p.setFlags(Paint.ANTI_ALIAS_FLAG);

        switch (f.id) {
            case Face.IOS_LIGHT: case Face.IOS_DARK: {
                boolean light = f.id == Face.IOS_LIGHT;
                fillCircle(cv, c, R, light ? 0xFFFFFFFF : 0xFF0D0D0F);
                ticks(cv, c, R, 60, 0.975f, 0.035f, 0.008f, light ? 0xFFB8B8BC : 0xFF56565C, true, false);
                ticks(cv, c, R, 12, 0.975f, 0.06f, 0.016f, light ? 0xFF2C2C2E : 0xFFD8D8DC, false, false);
                numbers(cv, c, R, 0.74f, arabic(), T.dm(ctx, 460), 0.2f, light ? 0xFF000000 : 0xFFFFFFFF);
                int hc = light ? 0xFF1C1C1E : 0xFFF2F2F7;
                hh = new Hand(IOS, 0.5f, 0, 0.075f, hc);
                mh = new Hand(IOS, 0.8f, 0, 0.055f, hc);
                sh = new Hand(SEC, 0.92f, 0.2f, 0.016f, acc);
                cap = new Cap(0.042f, acc, 0.016f, light ? 0xFFFFFFFF : 0xFF000000);
                shadow = light;
                break;
            }
            case Face.IOS_STANDBY: {
                ticks(cv, c, R, 60, 0.99f, 0.045f, 0.01f, 0xFF4A4A4E, true, false);
                ticks(cv, c, R, 12, 0.99f, 0.07f, 0.02f, 0xFFBDBDC2, false, false);
                numbers(cv, c, R, 0.72f, arabic(), T.dm(ctx, 650), 0.25f, 0xFFFFFFFF);
                hh = new Hand(IOS, 0.5f, 0, 0.085f, 0xFFFFFFFF);
                mh = new Hand(IOS, 0.82f, 0, 0.062f, 0xFFFFFFFF);
                sh = new Hand(SEC, 0.94f, 0.26f, 0.018f, acc);
                cap = new Cap(0.045f, acc, 0.017f, 0xFF000000);
                break;
            }
            case Face.SQUARE: {
                float h = 0.9f;
                Paint tp = textPaint(T.font(ctx, ly.emad.miqat.R.font.poppins_medium), 0.17f * R, 0xFFFFFFFF);
                String[] lb = arabic();
                for (int i = 0; i < 12; i++) {
                    double an = Math.toRadians(i * 30);
                    double s = Math.sin(an), co = Math.cos(an);
                    double k = h / Math.max(Math.abs(s), Math.abs(co));
                    // تدوير الزوايا قليلاً ليشبه المربع الآيفوني
                    if (i % 3 != 0) k *= 0.97;
                    drawCentered(cv, lb[i], (float) (c + s * k * R), (float) (c - co * k * R), tp);
                }
                for (int i = 0; i < 60; i++) {
                    if (i % 5 == 0) continue;
                    double an = Math.toRadians(i * 6);
                    double s = Math.sin(an), co = Math.cos(an);
                    double k = 0.72 / Math.max(Math.abs(s), Math.abs(co));
                    p.setColor(0x55FFFFFF);
                    cv.drawCircle((float) (c + s * k * R), (float) (c - co * k * R), 0.01f * R, p);
                }
                hh = new Hand(IOS, 0.48f, 0, 0.075f, 0xFFFFFFFF);
                mh = new Hand(IOS, 0.74f, 0, 0.055f, 0xFFFFFFFF);
                sh = new Hand(SEC, 0.82f, 0.2f, 0.016f, acc);
                cap = new Cap(0.042f, acc, 0.016f, 0xFF000000);
                break;
            }
            case Face.GX_DOTS: {
                for (int i = 0; i < 60; i++) {
                    double an = Math.toRadians(i * 6);
                    boolean hr = i % 5 == 0, q = i % 15 == 0;
                    p.setColor(hr ? 0xFFFFFFFF : 0x55FFFFFF);
                    float r = q ? 0.055f : hr ? 0.035f : 0.012f;
                    cv.drawCircle((float) (c + Math.sin(an) * 0.88f * R), (float) (c - Math.cos(an) * 0.88f * R), r * R, p);
                }
                hh = new Hand(BAR, 0.48f, 0, 0.085f, 0xFFFFFFFF);
                mh = new Hand(BAR, 0.76f, 0, 0.06f, 0xFFFFFFFF);
                sh = new Hand(SEC_DISC, 0.84f, 0.18f, 0.016f, acc);
                cap = new Cap(0.055f, 0xFFFFFFFF, 0.025f, acc);
                shadow = true;
                break;
            }
            case Face.GX_ONEUI: {
                p.setShader(new RadialGradient(c, c - R * 0.3f, R * 1.3f, 0xFF2D3B55, 0xFF0E1420, Shader.TileMode.CLAMP));
                cv.drawCircle(c, c, R, p);
                p.setShader(null);
                ticks(cv, c, R, 60, 0.96f, 0.04f, 0.01f, 0xFF6F7A8E, true, true);
                ticks(cv, c, R, 12, 0.96f, 0.075f, 0.022f, 0xFFFFFFFF, false, true);
                String[] lb = new String[12];
                lb[0] = "12"; lb[3] = "3"; lb[6] = "6"; lb[9] = "9";
                numbers(cv, c, R, 0.7f, lb, T.mont(ctx, 600), 0.24f, 0xFFFFFFFF);
                hh = new Hand(TAPER, 0.5f, 0.08f, 0.075f, 0xFFFFFFFF).c2(0xFFC9D3E3);
                mh = new Hand(TAPER, 0.78f, 0.08f, 0.055f, 0xFFFFFFFF).c2(0xFFC9D3E3);
                sh = new Hand(SEC, 0.9f, 0.2f, 0.014f, acc);
                cap = new Cap(0.04f, 0xFFFFFFFF, 0.016f, acc);
                shadow = true;
                break;
            }
            case Face.ROYAL: {
                p.setShader(new RadialGradient(c, c - R * 0.25f, R * 1.25f, 0xFF1C2A4D, 0xFF080C19, Shader.TileMode.CLAMP));
                cv.drawCircle(c, c, R, p);
                p.setShader(null);
                Shader gold = new LinearGradient(0, c - R, 0, c + R, new int[]{0xFFF7E3A6, 0xFFC79A3E, 0xFFF2D58C, 0xFFA8772A},
                        null, Shader.TileMode.CLAMP);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0x16E8C77E);
                p.setStrokeWidth(R * 0.004f);
                for (float r = 0.08f; r < 0.6f; r += 0.026f) cv.drawCircle(c, c, r * R, p);
                p.setShader(gold);
                p.setStrokeWidth(R * 0.014f);
                cv.drawCircle(c, c, R * 0.975f, p);
                p.setStrokeWidth(R * 0.006f);
                cv.drawCircle(c, c, R * 0.865f, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 60; i++) {
                    double an = Math.toRadians(i * 6);
                    float r = i % 5 == 0 ? 0.02f : 0.008f;
                    cv.drawCircle((float) (c + Math.sin(an) * 0.92f * R), (float) (c - Math.cos(an) * 0.92f * R), r * R, p);
                }
                Paint tp = textPaint(T.font(ctx, ly.emad.miqat.R.font.cardo_bold), 0.15f * R, 0xFFE8C77E);
                tp.setShader(gold);
                String[] ro = {"XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI"};
                for (int i = 0; i < 12; i++) {
                    double an = Math.toRadians(i * 30);
                    drawCentered(cv, ro[i], (float) (c + Math.sin(an) * 0.71f * R), (float) (c - Math.cos(an) * 0.71f * R), tp);
                }
                hh = new Hand(LEAF, 0.5f, 0.1f, 0.11f, 0xFFF7DE98).c2(0xFFB08236);
                mh = new Hand(LEAF, 0.8f, 0.1f, 0.085f, 0xFFF7DE98).c2(0xFFB08236);
                sh = new Hand(SEC_DISC, 0.88f, 0.22f, 0.012f, acc);
                cap = new Cap(0.045f, 0xFFE8C77E, 0.017f, 0xFF0B0F1A);
                shadow = true;
                break;
            }
            case Face.MASHRIQ: {
                fillCircle(cv, c, R, 0xFFF6EEDB);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0xFF6B4A21);
                p.setStrokeWidth(R * 0.02f);
                cv.drawCircle(c, c, R * 0.97f, p);
                p.setStrokeWidth(R * 0.006f);
                cv.drawCircle(c, c, R * 0.895f, p);
                // نجمة ثمانية في المركز
                Path star = new Path();
                for (int k = 0; k < 2; k++) {
                    Path sq = new Path();
                    float s = R * 0.2f;
                    sq.addRect(c - s, c - s, c + s, c + s, Path.Direction.CW);
                    android.graphics.Matrix m = new android.graphics.Matrix();
                    m.setRotate(k * 45, c, c);
                    sq.transform(m);
                    star.op(sq, Path.Op.UNION);
                }
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x1A6B4A21);
                cv.drawPath(star, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.006f);
                p.setColor(0x556B4A21);
                cv.drawPath(star, p);
                p.setStyle(Paint.Style.FILL);
                ticks(cv, c, R, 60, 0.955f, 0.03f, 0.008f, 0xFF8C6A3E, true, false);
                numbers(cv, c, R, 0.72f, new String[]{"١٢", "١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "١٠", "١١"},
                        T.font(ctx, ly.emad.miqat.R.font.tajawal_bold), 0.22f, 0xFF5A3E1B);
                hh = new Hand(TAPER, 0.48f, 0.1f, 0.08f, 0xFF3B2A14).c2(0xFF5C4426);
                mh = new Hand(TAPER, 0.76f, 0.1f, 0.06f, 0xFF3B2A14).c2(0xFF5C4426);
                sh = new Hand(SEC, 0.86f, 0.18f, 0.013f, acc);
                cap = new Cap(0.045f, 0xFF3B2A14, 0.017f, acc);
                shadow = true;
                break;
            }
            case Face.CHRONO: {
                fillCircle(cv, c, R, 0xFF0E0E10);
                Paint tp = textPaint(T.mont(ctx, 600), 0.075f * R, 0xFF9A9A9A);
                for (int i = 0; i < 12; i++) {
                    double an = Math.toRadians(i * 30);
                    String s = i == 0 ? "60" : String.format(java.util.Locale.US, "%02d", i * 5);
                    drawCentered(cv, s, (float) (c + Math.sin(an) * 0.91f * R), (float) (c - Math.cos(an) * 0.91f * R), tp);
                }
                ticks(cv, c, R, 60, 0.83f, 0.04f, 0.008f, 0xFF6D6D72, true, false);
                ticks(cv, c, R, 12, 0.83f, 0.06f, 0.014f, 0xFFFFFFFF, false, false);
                for (int i = 0; i < 12; i++) {
                    if (i == 3 || i == 9) continue;
                    double an = Math.toRadians(i * 30);
                    float w = (i == 0 ? 0.07f : 0.045f) * R;
                    cv.save();
                    cv.rotate(i * 30, c, c);
                    p.setColor(0xFFFFFFFF);
                    RectF rr = new RectF(c - w / 2, c - 0.76f * R, c + w / 2, c - 0.58f * R);
                    cv.drawRoundRect(rr, w * 0.2f, w * 0.2f, p);
                    if (i == 0) {
                        p.setColor(acc);
                        cv.drawRect(c - w * 0.12f, c - 0.74f * R, c + w * 0.12f, c - 0.6f * R, p);
                    }
                    cv.restore();
                }
                for (int sd = -1; sd <= 1; sd += 2) {
                    float sx = c + sd * 0.4f * R, sr = 0.16f * R;
                    p.setColor(0xFF19191C);
                    cv.drawCircle(sx, c, sr, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(R * 0.006f);
                    p.setColor(0xFF4A4A50);
                    cv.drawCircle(sx, c, sr, p);
                    p.setStyle(Paint.Style.FILL);
                    for (int k = 0; k < 12; k++) {
                        double an = Math.toRadians(k * 30);
                        p.setColor(0xFF8A8A90);
                        cv.drawCircle((float) (sx + Math.sin(an) * sr * 0.8f), (float) (c - Math.cos(an) * sr * 0.8f), R * 0.006f, p);
                    }
                    p.setColor(sd < 0 ? 0xFFDDDDDD : acc);
                    p.setStrokeWidth(R * 0.01f);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    double an = Math.toRadians(sd < 0 ? 300 : 120);
                    cv.drawLine(sx, c, (float) (sx + Math.sin(an) * sr * 0.75f), (float) (c - Math.cos(an) * sr * 0.75f), p);
                }
                hh = new Hand(BAR, 0.5f, 0.08f, 0.07f, 0xFFFFFFFF).outline();
                mh = new Hand(BAR, 0.8f, 0.08f, 0.05f, 0xFFFFFFFF).outline();
                sh = new Hand(SEC_DISC, 0.9f, 0.24f, 0.014f, acc);
                cap = new Cap(0.04f, acc, 0.015f, 0xFF000000);
                break;
            }
            case Face.GLASS: {
                p.setColor(0x2EFFFFFF);
                cv.drawCircle(c, c, R, p);
                p.setShader(new LinearGradient(0, c - R, 0, c, 0x40FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                cv.drawCircle(c, c, R * 0.97f, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.018f);
                p.setColor(0xB8FFFFFF);
                cv.drawCircle(c, c, R * 0.99f, p);
                p.setStyle(Paint.Style.FILL);
                p.setShadowLayer(R * 0.02f, 0, 0, 0x55000000);
                for (int i = 0; i < 12; i++) {
                    float w = (i == 0 ? 0.045f : 0.025f) * R;
                    cv.save();
                    cv.rotate(i * 30, c, c);
                    p.setColor(0xFFFFFFFF);
                    cv.drawRoundRect(new RectF(c - w / 2, c - 0.93f * R, c + w / 2, c - (i % 3 == 0 ? 0.76f : 0.82f) * R), w / 2, w / 2, p);
                    cv.restore();
                }
                p.clearShadowLayer();
                hh = new Hand(BAR, 0.5f, 0, 0.062f, 0xFFFFFFFF);
                mh = new Hand(BAR, 0.78f, 0, 0.045f, 0xFFFFFFFF);
                sh = new Hand(SEC, 0.88f, 0.16f, 0.014f, acc);
                cap = new Cap(0.042f, 0xFFFFFFFF, 0.018f, acc);
                shadow = true;
                break;
            }
            case Face.NEON: {
                int ring = cfg.fg;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.03f);
                p.setColor(withAlpha(ring, 0xAA));
                p.setMaskFilter(new BlurMaskFilter(R * 0.05f, BlurMaskFilter.Blur.NORMAL));
                cv.drawCircle(c, c, R * 0.95f, p);
                p.setMaskFilter(null);
                p.setStrokeWidth(R * 0.012f);
                p.setColor(lighten(ring));
                cv.drawCircle(c, c, R * 0.95f, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 60; i++) {
                    double an = Math.toRadians(i * 6);
                    if (i % 5 != 0) {
                        p.setColor(withAlpha(ring, 0x60));
                        cv.drawCircle((float) (c + Math.sin(an) * 0.86f * R), (float) (c - Math.cos(an) * 0.86f * R), R * 0.01f, p);
                    }
                }
                glowTicks(cv, c, R, ring);
                hh = new Hand(GLOW, 0.5f, 0, 0.05f, 0xFFFF2BD6).glow(0.05f);
                mh = new Hand(GLOW, 0.78f, 0, 0.04f, ring).glow(0.05f);
                sh = new Hand(GLOW, 0.88f, 0.16f, 0.014f, acc).glow(0.035f);
                cap = new Cap(0.03f, 0xFFFFFFFF, 0, 0);
                break;
            }
            case Face.MINIMAL: {
                p.setShadowLayer(R * 0.02f, 0, 0, 0x66000000);
                p.setColor(0xFFFFFFFF);
                for (int i = 0; i < 12; i++) {
                    cv.save();
                    cv.rotate(i * 30, c, c);
                    if (i % 3 == 0) {
                        float w = 0.032f * R;
                        cv.drawRoundRect(new RectF(c - w / 2, c - R, c + w / 2, c - 0.84f * R), w / 2, w / 2, p);
                    } else {
                        p.setColor(0xBBFFFFFF);
                        cv.drawCircle(c, c - 0.93f * R, 0.014f * R, p);
                        p.setColor(0xFFFFFFFF);
                    }
                    cv.restore();
                }
                p.clearShadowLayer();
                hh = new Hand(BAR, 0.52f, 0, 0.036f, 0xFFFFFFFF);
                mh = new Hand(BAR, 0.82f, 0, 0.026f, 0xFFFFFFFF);
                sh = new Hand(SEC, 0.9f, 0.15f, 0.011f, acc);
                cap = new Cap(0.028f, 0xFFFFFFFF, 0.011f, acc);
                shadow = true;
                break;
            }
            case Face.ORBIT: {
                stars(cv, c, R, 70, 11, 0xFFFFFFFF);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1, R * 0.005f));
                p.setColor(0x3CFFFFFF);
                for (float r : new float[]{0.42f, 0.66f, 0.9f}) cv.drawCircle(c, c, r * R, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 12; i++) {
                    double an = Math.toRadians(i * 30);
                    p.setColor(i % 3 == 0 ? 0xCCFFFFFF : 0x77FFFFFF);
                    cv.drawCircle((float) (c + Math.sin(an) * 0.9f * R), (float) (c - Math.cos(an) * 0.9f * R), (i % 3 == 0 ? 0.016f : 0.01f) * R, p);
                }
                p.setShader(new RadialGradient(c, c, R * 0.24f, new int[]{0xFFFFF4D2, 0xFFF5A623, 0x55F5A623, 0x00F5A623},
                        new float[]{0, 0.35f, 0.6f, 1}, Shader.TileMode.CLAMP));
                cv.drawCircle(c, c, R * 0.24f, p);
                p.setShader(null);
                hh = new Hand(ORBIT, 0.42f, 0, 0.07f, cfg.fg).glow(0.04f);
                mh = new Hand(ORBIT, 0.66f, 0, 0.052f, 0xFF6FB7FF).glow(0.035f);
                sh = new Hand(ORBIT, 0.9f, 0, 0.026f, acc).glow(0.03f);
                cap = null;
                break;
            }
            case Face.CRESCENT: {
                p.setShader(new RadialGradient(c, c - R * 0.35f, R * 1.4f, 0xFF1D2F6B, 0xFF050A1C, Shader.TileMode.CLAMP));
                cv.drawCircle(c, c, R, p);
                p.setShader(null);
                cv.save();
                Path clip = new Path();
                clip.addCircle(c, c, R, Path.Direction.CW);
                cv.clipPath(clip);
                stars(cv, c, R, 90, 7, 0xFFFFFFFF);
                cv.restore();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.008f);
                p.setColor(0x88E8C77E);
                cv.drawCircle(c, c, R * 0.985f, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 12; i++) {
                    double an = Math.toRadians(i * 30);
                    sparkle(cv, (float) (c + Math.sin(an) * 0.84f * R), (float) (c - Math.cos(an) * 0.84f * R),
                            (i % 3 == 0 ? 0.075f : 0.042f) * R, 0xFFE8C77E);
                }
                hh = new Hand(CRESCENT, 0.5f, 0.06f, 0.085f, 0xFFF2D58C);
                mh = new Hand(STAR, 0.78f, 0.06f, 0.065f, 0xFFF2D58C);
                sh = new Hand(SEC, 0.9f, 0.15f, 0.009f, acc);
                cap = new Cap(0.035f, 0xFFE8C77E, 0.012f, 0xFF0A1230);
                shadow = true;
                break;
            }
            case Face.COMPASS: {
                p.setShader(new RadialGradient(c, c, R, 0xFFF6F0DF, 0xFFDDD2B4, Shader.TileMode.CLAMP));
                cv.drawCircle(c, c, R, p);
                p.setShader(null);
                // وردة البوصلة الباهتة
                Path rose = new Path();
                for (int i = 0; i < 16; i++) {
                    double an = Math.toRadians(i * 22.5);
                    float r = (i % 2 == 0 ? (i % 4 == 0 ? 0.55f : 0.38f) : 0.14f) * R;
                    float x = (float) (c + Math.sin(an) * r), y = (float) (c - Math.cos(an) * r);
                    if (i == 0) rose.moveTo(x, y); else rose.lineTo(x, y);
                }
                rose.close();
                p.setColor(0x1A2A2418);
                cv.drawPath(rose, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.014f);
                p.setColor(0xFF2A2418);
                cv.drawCircle(c, c, R * 0.975f, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 72; i++) {
                    cv.save();
                    cv.rotate(i * 5, c, c);
                    boolean big = i % 6 == 0;
                    p.setColor(big ? 0xFF2A2418 : 0xFF7A6A4E);
                    float w = (big ? 0.016f : 0.007f) * R;
                    cv.drawRect(c - w / 2, c - 0.95f * R, c + w / 2, c - (big ? 0.86f : 0.9f) * R, p);
                    cv.restore();
                }
                String[] big = new String[12], small = new String[12];
                String[] lb = arabic();
                for (int i = 0; i < 12; i++) { if (i % 3 == 0) big[i] = lb[i]; else small[i] = lb[i]; }
                numbers(cv, c, R, 0.73f, big, T.font(ctx, ly.emad.miqat.R.font.cardo_bold), 0.2f, 0xFF2A2418);
                numbers(cv, c, R, 0.74f, small, T.font(ctx, ly.emad.miqat.R.font.cardo_bold), 0.11f, 0xFF6B5B3E);
                hh = new Hand(NEEDLE, 0.52f, 0.18f, 0.1f, 0xFF2A2418).c2(0xFF8A7A5C);
                mh = new Hand(NEEDLE, 0.82f, 0.3f, 0.09f, cfg.fg).c2(0xFF2A2418);
                sh = new Hand(SEC, 0.9f, 0.2f, 0.01f, acc);
                cap = new Cap(0.045f, 0xFFB08D57, 0.016f, 0xFF2A2418);
                shadow = true;
                break;
            }
            case Face.BAUHAUS: {
                fillCircle(cv, c, R, 0xFFFBF6EA);
                RectF ov = new RectF(c - 0.6f * R, c - 0.6f * R, c + 0.6f * R, c + 0.6f * R);
                p.setColor(0xFF2B59C3);
                cv.drawArc(ov, 180, 90, true, p);
                p.setColor(0xFFD9452B);
                cv.drawArc(ov, 0, 90, true, p);
                p.setColor(0xFFF2C230);
                cv.drawCircle(c + 0.36f * R, c - 0.36f * R, 0.17f * R, p);
                p.setColor(0xFF1A1A1A);
                cv.drawRect(c - 0.6f * R, c + 0.3f * R, c - 0.3f * R, c + 0.33f * R, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.02f);
                cv.drawCircle(c, c, R * 0.985f, p);
                p.setStyle(Paint.Style.FILL);
                String[] lb = new String[12];
                lb[0] = "12"; lb[3] = "3"; lb[6] = "6"; lb[9] = "9";
                numbers(cv, c, R, 0.79f, lb, T.mont(ctx, 800), 0.2f, 0xFF1A1A1A);
                hh = new Hand(BAR, 0.5f, 0.06f, 0.08f, 0xFF1A1A1A).square();
                mh = new Hand(BAR, 0.8f, 0.06f, 0.06f, 0xFF1A1A1A).square();
                sh = new Hand(SEC, 0.9f, 0.16f, 0.016f, acc);
                cap = new Cap(0.05f, 0xFF1A1A1A, 0.022f, 0xFFF2C230);
                break;
            }
            case Face.PHOTO:
            default: {
                Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
                fp.setColor(0xFFFFFFFF);
                if (cfg.shape != Face.SH_NONE) fp.setShadowLayer(R * 0.07f, 0, R * 0.02f, 0x77000000);
                cv.drawCircle(c, c, R, fp);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.01f);
                p.setColor(0xFFDADDE5);
                cv.drawCircle(c, c, R * 0.995f, p);
                p.setStyle(Paint.Style.FILL);
                numbers(cv, c, R, 0.79f, arabic(), T.dm(ctx, 520), 0.205f, 0xFF20263A);
                hh = new Hand(BAR, 0.5f, 0, 0.05f, 0xFF121212);
                mh = new Hand(BAR, 0.75f, 0, 0.036f, 0xFF121212);
                sh = new Hand(SEC, 0.86f, 0.14f, 0.014f, acc);
                cap = new Cap(0.05f, 0xFF121212, 0, 0);
                shadow = true;
                break;
            }
        }
        cv.restore();

        Art art = new Art();
        art.dial = dial;
        art.hour = hand(hh, R, S, a, null, shadow);
        if (cfg.seconds) {
            art.min = hand(mh, R, S, a, null, shadow);
            art.sec = hand(sh, R, S, a, cap, shadow);
        } else {
            art.min = hand(mh, R, S, a, cap, shadow);
        }
        return art;
    }

    // ===================================================================================== العقارب

    static Bitmap hand(Hand h, float R, int S, int alpha, Cap cap, boolean shadow) {
        float half = h.half() * R;
        if (cap != null) half = Math.max(half, cap.r * R);
        float pad = (shadow ? R * 0.04f : 0) + h.glow * R * 2.2f + 3;
        int W = ((int) Math.ceil(2 * (half + pad)) + 1) & ~1;
        Bitmap b = Bitmap.createBitmap(W, S, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.saveLayerAlpha(0, 0, W, S, alpha);
        float x = W / 2f, y = S / 2f;
        drawHand(cv, h, x, y, R, shadow);
        if (cap != null) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(cap.color);
            if (shadow) p.setShadowLayer(R * 0.02f, 0, 0, 0x55000000);
            cv.drawCircle(x, y, cap.r * R, p);
            p.clearShadowLayer();
            if (cap.r2 > 0) {
                p.setColor(cap.color2);
                cv.drawCircle(x, y, cap.r2 * R, p);
            }
        }
        cv.restore();
        return b;
    }

    private static void drawHand(Canvas cv, Hand h, float x, float y, float R, boolean shadow) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(h.color);
        if (shadow) p.setShadowLayer(R * 0.025f, 0, 0, 0x50000000);
        float len = h.len * R, tail = h.tail * R, w = h.w * R;
        switch (h.type) {
            case IOS: {
                float neck = 0.16f * R, nw = Math.max(1.5f, w * 0.34f);
                cv.drawRoundRect(new RectF(x - nw / 2, y - neck - w / 2, x + nw / 2, y), nw / 2, nw / 2, p);
                cv.drawRoundRect(new RectF(x - w / 2, y - len, x + w / 2, y - neck), w / 2, w / 2, p);
                cv.drawCircle(x, y, w * 0.78f, p);
                break;
            }
            case LEAF: case TAPER: case NEEDLE: {
                Path path = new Path();
                if (h.type == LEAF) {
                    path.moveTo(x, y + tail);
                    path.cubicTo(x + w * 0.5f, y + tail * 0.2f, x + w * 0.62f, y - len * 0.42f, x, y - len);
                    path.cubicTo(x - w * 0.62f, y - len * 0.42f, x - w * 0.5f, y + tail * 0.2f, x, y + tail);
                } else if (h.type == TAPER) {
                    path.moveTo(x - w / 2, y + tail);
                    path.lineTo(x + w / 2, y + tail);
                    path.lineTo(x + w * 0.14f, y - len);
                    path.lineTo(x - w * 0.14f, y - len);
                } else {
                    path.moveTo(x, y - len);
                    path.lineTo(x + w / 2, y);
                    path.lineTo(x, y + tail);
                    path.lineTo(x - w / 2, y);
                }
                path.close();
                if (h.type == NEEDLE) {
                    p.setColor(h.color2);
                    cv.drawPath(path, p);
                    p.clearShadowLayer();
                    cv.save();
                    cv.clipRect(x - w, y - len - 2, x + w, y);
                    p.setColor(h.color);
                    cv.drawPath(path, p);
                    cv.restore();
                    cv.save();
                    cv.clipRect(x, y - len - 2, x + w, y + tail + 2);
                    p.setColor(0x33000000);
                    cv.drawPath(path, p);
                    cv.restore();
                } else {
                    cv.drawPath(path, p);
                    p.clearShadowLayer();
                    cv.save();
                    cv.clipRect(x, y - len - 2, x + w, y + tail + 2);
                    p.setColor(h.color2);
                    cv.drawPath(path, p);
                    cv.restore();
                }
                break;
            }
            case ORBIT: {
                p.clearShadowLayer();
                p.setColor(withAlpha(h.color, 0x99));
                p.setMaskFilter(new BlurMaskFilter(Math.max(1, h.glow * R), BlurMaskFilter.Blur.NORMAL));
                cv.drawCircle(x, y - len, w * 1.25f, p);
                p.setMaskFilter(null);
                p.setShader(new RadialGradient(x - w * 0.35f, y - len - w * 0.35f, w * 1.3f,
                        lighten(h.color), h.color, Shader.TileMode.CLAMP));
                cv.drawCircle(x, y - len, w, p);
                p.setShader(null);
                if (h.len < 0.5f) { // حلقة كوكب للساعات
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1, w * 0.16f));
                    p.setColor(withAlpha(lighten(h.color), 0xCC));
                    cv.drawOval(new RectF(x - w * 1.8f, y - len - w * 0.5f, x + w * 1.8f, y - len + w * 0.5f), p);
                    p.setStyle(Paint.Style.FILL);
                }
                break;
            }
            case CRESCENT: case STAR: {
                float sw = Math.max(1.5f, 0.016f * R);
                cv.drawRoundRect(new RectF(x - sw / 2, y - len + w * 0.6f, x + sw / 2, y + tail), sw / 2, sw / 2, p);
                Path shape = new Path();
                if (h.type == CRESCENT) {
                    Path a = new Path(), b = new Path();
                    a.addCircle(x, y - len, w, Path.Direction.CW);
                    b.addCircle(x + w * 0.42f, y - len - w * 0.22f, w * 0.84f, Path.Direction.CW);
                    shape.op(a, b, Path.Op.DIFFERENCE);
                } else {
                    for (int i = 0; i < 10; i++) {
                        double an = Math.toRadians(i * 36);
                        float r = i % 2 == 0 ? w : w * 0.45f;
                        float px = (float) (x + Math.sin(an) * r), py = (float) (y - len - Math.cos(an) * r);
                        if (i == 0) shape.moveTo(px, py); else shape.lineTo(px, py);
                    }
                    shape.close();
                }
                cv.drawPath(shape, p);
                break;
            }
            case GLOW: {
                p.clearShadowLayer();
                p.setColor(withAlpha(h.color, 0xCC));
                p.setMaskFilter(new BlurMaskFilter(Math.max(1, h.glow * R), BlurMaskFilter.Blur.NORMAL));
                cv.drawRoundRect(new RectF(x - w / 2, y - len, x + w / 2, y + tail), w / 2, w / 2, p);
                p.setMaskFilter(null);
                p.setColor(h.color);
                cv.drawRoundRect(new RectF(x - w / 2, y - len, x + w / 2, y + tail), w / 2, w / 2, p);
                p.setColor(withAlpha(0xFFFFFFFF, 0xB0));
                float cw = w * 0.36f;
                cv.drawRoundRect(new RectF(x - cw / 2, y - len + w * 0.3f, x + cw / 2, y + tail - w * 0.3f), cw / 2, cw / 2, p);
                break;
            }
            case SEC_DISC: {
                cv.drawRoundRect(new RectF(x - w / 2, y - len, x + w / 2, y + tail), w / 2, w / 2, p);
                cv.drawCircle(x, y + tail * 0.72f, w * 2.4f, p);
                break;
            }
            case SEC:
            case BAR:
            default: {
                float r = h.round ? w / 2 : w * 0.12f;
                RectF rr = new RectF(x - w / 2, y - len, x + w / 2, y + tail);
                cv.drawRoundRect(rr, r, r, p);
                if (h.outline) {
                    p.clearShadowLayer();
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1, w * 0.14f));
                    p.setColor(0xFF2A2A2E);
                    cv.drawRoundRect(rr, r, r, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0x6648FFB0);
                    float iw = w * 0.4f;
                    cv.drawRoundRect(new RectF(x - iw / 2, y - len + w * 0.6f, x + iw / 2, y - len * 0.35f), iw / 2, iw / 2, p);
                }
                break;
            }
        }
    }

    // ===================================================================================== أدوات

    static String[] arabic() { return new String[]{"12", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11"}; }

    static int withAlpha(int color, int a) { return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

    static int lighten(int c) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return Color.argb(Color.alpha(c), r + (255 - r) / 2, g + (255 - g) / 2, b + (255 - b) / 2);
    }

    private static void fillCircle(Canvas cv, float c, float R, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        cv.drawCircle(c, c, R, p);
    }

    private static void ticks(Canvas cv, float c, float R, int n, float rOut, float len, float w, int color,
                              boolean skipHours, boolean round) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        float ww = Math.max(1f, w * R);
        for (int i = 0; i < n; i++) {
            if (skipHours && n == 60 && i % 5 == 0) continue;
            cv.save();
            cv.rotate(i * 360f / n, c, c);
            RectF r = new RectF(c - ww / 2, c - rOut * R, c + ww / 2, c - (rOut - len) * R);
            float rad = round ? ww / 2 : ww * 0.15f;
            cv.drawRoundRect(r, rad, rad, p);
            cv.restore();
        }
    }

    private static void glowTicks(Canvas cv, float c, float R, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int pass = 0; pass < 2; pass++) {
            p.setColor(pass == 0 ? withAlpha(color, 0xAA) : lighten(color));
            p.setMaskFilter(pass == 0 ? new BlurMaskFilter(R * 0.035f, BlurMaskFilter.Blur.NORMAL) : null);
            for (int i = 0; i < 12; i++) {
                float w = (i % 3 == 0 ? 0.03f : 0.018f) * R;
                cv.save();
                cv.rotate(i * 30, c, c);
                cv.drawRoundRect(new RectF(c - w / 2, c - 0.9f * R, c + w / 2, c - (i % 3 == 0 ? 0.74f : 0.79f) * R), w / 2, w / 2, p);
                cv.restore();
            }
        }
    }

    private static void stars(Canvas cv, float c, float R, int n, long seed, int color) {
        Random rnd = new Random(seed);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < n; i++) {
            double an = rnd.nextDouble() * Math.PI * 2, rr = Math.sqrt(rnd.nextDouble()) * R * 0.98;
            p.setColor(withAlpha(color, 40 + rnd.nextInt(170)));
            cv.drawCircle((float) (c + Math.cos(an) * rr), (float) (c + Math.sin(an) * rr), R * (0.003f + rnd.nextFloat() * 0.008f), p);
        }
    }

    private static void sparkle(Canvas cv, float x, float y, float s, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        Path path = new Path();
        path.moveTo(x, y - s);
        path.quadTo(x, y, x + s, y);
        path.quadTo(x, y, x, y + s);
        path.quadTo(x, y, x - s, y);
        path.quadTo(x, y, x, y - s);
        path.close();
        cv.drawPath(path, p);
    }

    private static Paint textPaint(Typeface tf, float size, int color) {
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        tp.setTypeface(tf);
        tp.setTextSize(size);
        tp.setColor(color);
        return tp;
    }

    private static void numbers(Canvas cv, float c, float R, float rr, String[] labels, Typeface tf, float size, int color) {
        Paint tp = textPaint(tf, size * R, color);
        for (int i = 0; i < 12; i++) {
            if (labels[i] == null) continue;
            double an = Math.toRadians(i * 30);
            drawCentered(cv, labels[i], (float) (c + Math.sin(an) * rr * R), (float) (c - Math.cos(an) * rr * R), tp);
        }
    }

    private static void drawCentered(Canvas cv, String s, float x, float y, Paint tp) {
        Rect b = new Rect();
        tp.getTextBounds(s, 0, s.length(), b);
        tp.setTextAlign(Paint.Align.LEFT);
        cv.drawText(s, x - (b.left + b.right) / 2f, y - (b.top + b.bottom) / 2f, tp);
    }

    /** الخطوط المستخدمة في الوجوه. */
    static final class T {
        private static final java.util.Map<String, Typeface> cache = new java.util.HashMap<>();

        static synchronized Typeface dm(Context c, int w) { return variable(c, "fonts/dmsans.ttf", "'opsz' 14, 'wght' " + w); }
        static synchronized Typeface mont(Context c, int w) { return variable(c, "fonts/montserrat.ttf", "'wght' " + w); }

        private static Typeface variable(Context c, String path, String axes) {
            String k = path + axes;
            Typeface t = cache.get(k);
            if (t == null) {
                try {
                    t = new Typeface.Builder(c.getAssets(), path).setFontVariationSettings(axes).build();
                } catch (RuntimeException e) { t = null; }
                if (t == null) t = Typeface.DEFAULT_BOLD;
                cache.put(k, t);
            }
            return t;
        }

        static synchronized Typeface font(Context c, int res) {
            String k = "r" + res;
            Typeface t = cache.get(k);
            if (t == null) {
                try { t = c.getResources().getFont(res); } catch (RuntimeException e) { t = Typeface.DEFAULT_BOLD; }
                cache.put(k, t);
            }
            return t;
        }
    }
}
