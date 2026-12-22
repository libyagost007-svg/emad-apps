package ly.emad.midad.theme;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Press lighting (glow / wave / spread / water), the always-on aura of coloured keys and the flying press shapes (spec themes §4.3). */
final class Effects {
    private Effects() { }
    private static final long LIFE = 520, RING = 900;

    private static boolean wantsSources(KTheme t) { return t.pressLight > 0 || t.pressShapes > 0; }

    /** Called from drawKey for every key: keeps the light sources and aura sources up to date. */
    static void track(KTheme t, KTheme.Render R, RectF r, int role, float press, int row, int col, long now) {
        // aura sources: coloured keys
        if (t.keyAura && R.auraNext < R.ax.length) {
            int c = 0;
            if (role == KTheme.ROLE_ACCENT && !t.plainEnter) c = t.accent;
            else if (role == KTheme.ROLE_SHIFT && t.shiftKey != 0) c = t.shiftKey;
            else if (role == KTheme.ROLE_DELETE && t.deleteKey != 0) c = t.deleteKey;
            else if (role == KTheme.ROLE_MODE && t.modeKey != 0) c = t.modeKey;
            if (c != 0) { int i = R.auraNext++; R.ax[i] = r.centerX(); R.ay[i] = r.centerY(); R.aw[i] = r.width(); R.ac[i] = c; }
        }
        if (!wantsSources(t)) return;
        int found = -1;
        for (int i = 0; i < 8; i++) if (R.sStart[i] >= 0 && R.sRow[i] == row && R.sCol[i] == col && R.sRel[i] < 0) { found = i; break; }
        if (press > 0.05f) {
            if (found < 0) {
                int slot = 0; long oldest = Long.MAX_VALUE;
                for (int i = 0; i < 8; i++) {
                    if (R.sStart[i] < 0) { slot = i; break; }
                    if (R.sStart[i] < oldest) { oldest = R.sStart[i]; slot = i; }
                }
                R.sStart[slot] = now; R.sRel[slot] = -1; R.sRow[slot] = row; R.sCol[slot] = col;
                R.sx[slot] = r.centerX(); R.sy[slot] = r.centerY(); R.sw[slot] = Math.min(r.width(), r.height() * 1.2f);
                R.seq++;
                R.sCol2[slot] = t.pressRainbow ? Col.hsv(R.seq * 47f, 0.75f, 1f) : (t.dark ? t.accent : Col.darken(t.accent, 0.05f));
                if (t.pressShapes > 0) spawn(t, R, r, R.sCol2[slot], now);
            }
        } else if (found >= 0) R.sRel[found] = now;
    }

    /** Light tint for a key; sets R.tintAmt (0..1) and the halo amount for the pressed key; returns the colour. */
    static int tint(KTheme t, KTheme.Render R, RectF r, int role, int row, int col, long now) {
        R.tintAmt = 0; R.haloAmt = 0;
        int col0 = t.accent;
        float strength = t.pressStrength / 100f;
        if (t.pressLight > 0) {
            float kx = r.centerX(), ky = r.centerY();
            for (int i = 0; i < 8; i++) {
                if (R.sStart[i] < 0) continue;
                long age = now - R.sStart[i];
                float fade = R.sRel[i] < 0 ? 1f : 1f - (now - R.sRel[i]) / (float) LIFE;
                if (fade <= 0 && age > RING) { R.sStart[i] = -1; continue; }
                fade = Math.max(0, fade);
                float unit = Math.max(1, R.sw[i]);
                float d = (float) Math.hypot(kx - R.sx[i], (ky - R.sy[i]) * 1.15f) / unit;
                float amt = 0;
                boolean self = R.sRow[i] == row && R.sCol[i] == col;
                switch (t.pressLight) {
                    case 1: if (self) { amt = fade; R.haloAmt = Math.max(R.haloAmt, fade); R.haloCol = R.sCol2[i]; } break;
                    case 2: {
                        float rad = age / 90f, ringFade = Math.max(0, 1f - age / (float) RING);
                        amt = Math.max(0, 1f - Math.abs(d - rad) / 0.9f) * ringFade;
                        if (self) amt = Math.max(amt, fade * 0.8f);
                        break;
                    }
                    case 3: {
                        float reach = t.pressAll ? 14f : t.pressSpread + 0.6f;
                        amt = Math.max(0, 1f - d / reach) * fade;
                        break;
                    }
                    case 4: {
                        float ringFade = Math.max(0, 1f - age / (float) (RING + 300));
                        for (int k = 0; k < 2; k++) {
                            float rad = (age - k * 180) / 110f;
                            if (rad < 0) continue;
                            amt = Math.max(amt, Math.max(0, 1f - Math.abs(d - rad) / 0.7f) * ringFade * (k == 0 ? 1f : 0.6f));
                        }
                        if (self) amt = Math.max(amt, fade * 0.6f);
                        break;
                    }
                }
                if (amt > R.tintAmt) { R.tintAmt = amt; col0 = R.sCol2[i]; }
            }
            R.tintAmt *= 0.8f * strength;
        }
        if (t.keyAura && R.auraCount > 0 && role != KTheme.ROLE_ACCENT) {
            float kx = r.centerX(), ky = r.centerY();
            for (int i = 0; i < R.auraCount; i++) {
                if (Math.abs(R.ax[i] - kx) < 1 && Math.abs(R.ay[i] - ky) < 1) continue;
                float d = (float) Math.hypot(kx - R.ax[i], (ky - R.ay[i]) * 1.15f) / Math.max(1, Math.min(R.aw[i], r.width() * 1.4f));
                float amt = Math.max(0, 1f - d / 1.7f) * 0.32f * strength;
                if (amt > R.tintAmt) { R.tintAmt = amt; col0 = R.ac[i]; }
            }
        }
        return col0;
    }

    static boolean active(KTheme.Render R, long now) {
        for (int i = 0; i < 8; i++) if (R.sStart[i] >= 0 && (R.sRel[i] < 0 || now - R.sRel[i] < RING + 300 || now - R.sStart[i] < RING + 300)) return true;
        for (int i = 0; i < R.pn; i++) if (now - R.pt[i] < 900) return true;
        return false;
    }

    // ---------------- flying shapes ----------------
    private static void spawn(KTheme t, KTheme.Render R, RectF r, int col, long now) {
        int n = 6;
        for (int k = 0; k < n; k++) {
            int i = -1;
            for (int j = 0; j < R.px.length; j++) if (j >= R.pn || now - R.pt[j] > 900) { i = j; break; }
            if (i < 0) return;
            if (i >= R.pn) R.pn = i + 1;
            double a = -Math.PI / 2 + (Math.random() - 0.5) * 2.2;
            float sp = (float) (0.12 + Math.random() * 0.18) * Math.min(r.width(), r.height()) / 30f;
            R.px[i] = r.centerX(); R.py[i] = r.centerY();
            R.vx[i] = (float) Math.cos(a) * sp; R.vy[i] = (float) Math.sin(a) * sp;
            R.rot[i] = (float) (Math.random() * 60 - 30);
            R.size[i] = Math.min(r.width(), r.height()) * (0.16f + (float) Math.random() * 0.12f);
            R.pt[i] = now;
            int kind = t.pressShapes == 5 ? 1 + (int) (Math.random() * 4) : t.pressShapes;
            R.pk[i] = kind;
            R.pc[i] = t.pressRainbow ? Col.hsv((float) (Math.random() * 360), 0.7f, 1f) : col;
        }
    }

    private static final Path P = new Path();

    static void drawParticles(KTheme t, KTheme.Render R, Canvas c, long now) {
        Paint p = R.part;
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < R.pn; i++) {
            long age = now - R.pt[i];
            if (age < 0 || age > 900) continue;
            float f = age / 900f;
            float x = R.px[i] + R.vx[i] * age, y = R.py[i] + R.vy[i] * age + 0.00012f * age * age * R.size[i];
            float s = R.size[i] * (0.6f + 0.6f * (float) Math.sin(Math.min(1, f * 3) * Math.PI / 2));
            p.setColor(Col.alpha(R.pc[i], 1f - f * f));
            c.save();
            c.rotate(R.rot[i] * (1 + f), x, y);
            switch (R.pk[i]) {
                case 1: heart(c, x, y, s / 2, p); break;
                case 2: star(c, x, y, s / 2, p); break;
                case 3: catFace(c, x, y, s / 2, p); break;
                default: sparkle(c, x, y, s / 2, p);
            }
            c.restore();
        }
    }

    private static void heart(Canvas c, float cx, float cy, float r, Paint p) {
        P.reset();
        P.moveTo(cx, cy + r);
        P.cubicTo(cx - r * 1.6f, cy - r * 0.1f, cx - r * 0.8f, cy - r * 1.3f, cx, cy - r * 0.45f);
        P.cubicTo(cx + r * 0.8f, cy - r * 1.3f, cx + r * 1.6f, cy - r * 0.1f, cx, cy + r);
        P.close();
        c.drawPath(P, p);
    }

    private static void star(Canvas c, float cx, float cy, float r, Paint p) {
        P.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? r : r * 0.45f;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) P.moveTo(x, y); else P.lineTo(x, y);
        }
        P.close();
        c.drawPath(P, p);
    }

    private static void sparkle(Canvas c, float x, float y, float r, Paint p) {
        P.reset();
        P.moveTo(x, y - r); P.quadTo(x, y, x + r, y); P.quadTo(x, y, x, y + r); P.quadTo(x, y, x - r, y); P.quadTo(x, y, x, y - r);
        P.close();
        c.drawPath(P, p);
    }

    private static void catFace(Canvas c, float x, float y, float r, Paint p) {
        P.reset();
        P.addOval(x - r, y - r * 0.8f, x + r, y + r * 0.9f, Path.Direction.CW);
        P.moveTo(x - r * 0.95f, y - r * 0.2f); P.lineTo(x - r * 0.75f, y - r * 1.25f); P.lineTo(x - r * 0.2f, y - r * 0.75f); P.close();
        P.moveTo(x + r * 0.95f, y - r * 0.2f); P.lineTo(x + r * 0.75f, y - r * 1.25f); P.lineTo(x + r * 0.2f, y - r * 0.75f); P.close();
        c.drawPath(P, p);
    }
}
