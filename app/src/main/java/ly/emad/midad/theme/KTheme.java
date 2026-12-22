package ly.emad.midad.theme;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** A resolved keyboard theme. Owner: theme. Consumers (kb, tools, smart) use only the public API below. */
public class KTheme implements Cloneable {
    public static final int ROLE_LETTER = 0, ROLE_FN = 1, ROLE_ACCENT = 2, ROLE_SPACE = 3;
    /** Added roles (optional for callers): per-key colour overrides and key-picture slots. Unknown roles are drawn as ROLE_FN. */
    public static final int ROLE_SHIFT = 4, ROLE_DELETE = 5, ROLE_MODE = 6, ROLE_DIGIT = 7, ROLE_EMOJI = 8, ROLE_LANG = 9;

    public String id = "ios_light", name = "آيفون نهاري";
    public boolean dark, ios = true;
    public int bg = 0xFFD1D4DA, key = 0xFFFFFFFF, keyFn = 0xFFADB2BB, keyPressed = 0xFFC5C9D0, text = 0xFF000000, textFn = 0xFF000000,
            accent = 0xFF007AFF, accentText = 0xFFFFFFFF, hint = 0xFF8A8A8E, preview = 0xFFFFFFFF, previewText = 0xFF000000,
            toolbarIcon = 0xFF5E5E63, selected = 0xFF007AFF;
    /** Background of panels (emoji, clipboard...) drawn over the keyboard background; usually transparent. */
    public int panelBg = 0x00000000;
    public Typeface arFont = Typeface.DEFAULT, enFont = Typeface.DEFAULT, boldFont = Typeface.DEFAULT_BOLD;

    // ---------------- theme record (spec themes §1.1) ----------------
    public int keyBottom = 0xFFFFFFFF, keyFnBottom = 0xFFADB2BB, accentStart = 0xFF007AFF, accentDeep = 0xFF007AFF, previewBottom = 0xFFFFFFFF;
    public int toolbarKey, glow, textGlow, outlineColor, softShadow, softHighlight, pressTint, ledColor, glassEdge, glassSheen, keyAlt, textAlt;
    public int shiftKey, shiftText, deleteKey, deleteText, modeKey, modeText, digitKey, digitText;
    public int rgb, bgScene, bgDim, bgBlur, gradientDir = -1, radiusPct = -1;
    public float keyDepthDp, outlineDp = 1f;
    public boolean glass, iosLayout, keycap, sculpted, upperLetters, plainEnter, gloss, pro, symbolHints, sketch, expressive, remotePremium,
            spreadLight, enterGlow, reflectedGradient;
    public String bgImage, font, design, contour = "ROUNDED";
    public int[] rowKeys = new int[0], rowTexts = new int[0];
    public Map<String, String> keyPics = new HashMap<>();
    /** Custom themes: palette used at night (null = same colours day and night). */
    public KTheme nightColors;

    // gallery data
    public String autoDay, autoNight, section = "basic";
    public boolean isNew, hidden, custom;
    /** Name of the owner for community themes (unused: no server). */
    public String author;

    // ---------------- user look settings (filled by current(); neutral for previews) ----------------
    public boolean keyBorders = true, roundCustom = true, squircle = true, userOutline, user3d, glassKeys, glassBlur = true, seeThrough, bgContrast = true;
    public int keyRound = 50, userOutlineW = 1, userDepth = 2, transparency, glassKeysEdge = 0x99FFFFFF, glassKeysSheen = 0x38FFFFFF, glassTint = 14,
            behindKeyOpacity = 100, bgOpacity = 55, behindBlur = 30, userBgDim = 35;
    /** Background picture (theme's own or the user's), and its blurred copy for glass keys. */
    public transient Bitmap bgBitmap, bgBlurred;
    /** True when the user's own picture is the background (not the theme's). */
    public boolean userImage;
    public int pressLight, pressSpread = 2, pressStrength = 70, pressShapes;
    public boolean pressAll, pressRainbow, keyAura;
    /** Multiplies dp sizes (previews draw at a smaller scale). */
    public float scale = 1f;
    private float density;

    /** Theme chosen in settings (handles auto day/night and schedule). */
    public static KTheme current(Context c) { return Themes.current(c); }

    /** Package name of the app being typed in (kb sets it on start of input); used by the «لون التطبيق» themes. */
    public static volatile String targetPackage;

    // =====================================================================================================
    // JSON (also the .kbtheme file format)
    // =====================================================================================================
    public static KTheme fromJson(JSONObject o) {
        KTheme t = new KTheme();
        t.apply(o);
        return t;
    }

    /** Copies every field present in o onto this theme. */
    public void apply(JSONObject o) {
        id = o.optString("id", id);
        name = o.optString("name", name);
        bg = c(o, "background", bg);
        key = c(o, "key", key);
        keyFn = c(o, "keyFn", keyFn);
        keyPressed = c(o, "keyPressed", keyPressed);
        text = c(o, "text", text);
        textFn = c(o, "textFn", textFn);
        accent = c(o, "accent", accent);
        accentText = c(o, "accentText", accentText);
        hint = c(o, "hint", hint);
        preview = c(o, "preview", preview);
        previewText = c(o, "previewText", previewText);
        toolbarIcon = c(o, "toolbarIcon", toolbarIcon);
        dark = o.optBoolean("isDark", dark);
        keyBottom = o.has("keyBottom") ? c(o, "keyBottom", key) : key;
        keyFnBottom = o.has("keyFnBottom") ? c(o, "keyFnBottom", keyFn) : keyFn;
        accentStart = o.has("accentStart") ? c(o, "accentStart", accent) : accent;
        accentDeep = o.has("accentDeep") ? c(o, "accentDeep", accent) : accent;
        selected = o.has("selected") ? c(o, "selected", accent) : accent;
        previewBottom = o.has("previewBottom") ? c(o, "previewBottom", preview) : preview;
        glow = c(o, "glow", glow);
        textGlow = c(o, "textGlow", textGlow);
        toolbarKey = c(o, "toolbarKey", toolbarKey);
        outlineColor = c(o, "outlineColor", outlineColor);
        softShadow = c(o, "softShadow", softShadow);
        softHighlight = c(o, "softHighlight", softHighlight);
        pressTint = c(o, "pressTint", pressTint);
        ledColor = c(o, "ledColor", ledColor);
        glassEdge = c(o, "glassEdge", glassEdge);
        glassSheen = c(o, "glassSheen", glassSheen);
        keyAlt = c(o, "keyAlt", keyAlt);
        textAlt = c(o, "textAlt", textAlt);
        shiftKey = c(o, "shiftKey", shiftKey); shiftText = c(o, "shiftText", shiftText);
        deleteKey = c(o, "deleteKey", deleteKey); deleteText = c(o, "deleteText", deleteText);
        modeKey = c(o, "modeKey", modeKey); modeText = c(o, "modeText", modeText);
        digitKey = c(o, "digitKey", digitKey); digitText = c(o, "digitText", digitText);
        ios = o.optBoolean("ios", o.has("id") ? false : ios);
        iosLayout = o.optBoolean("iosLayout", iosLayout);
        glass = o.optBoolean("glass", glass);
        keyDepthDp = (float) o.optDouble("keyDepthDp", keyDepthDp);
        keycap = o.optBoolean("keycap", keycap);
        sculpted = o.optBoolean("sculpted", sculpted);
        upperLetters = o.optBoolean("upperLetters", upperLetters);
        plainEnter = o.optBoolean("plainEnter", plainEnter);
        gloss = o.optBoolean("gloss", gloss);
        sketch = o.optBoolean("sketch", sketch);
        expressive = o.optBoolean("expressive", expressive);
        pro = o.optBoolean("pro", pro);
        remotePremium = o.optBoolean("remotePremium", remotePremium);
        symbolHints = o.optBoolean("symbolHints", symbolHints);
        spreadLight = o.optBoolean("spreadLight", spreadLight);
        enterGlow = o.optBoolean("enterGlow", enterGlow);
        reflectedGradient = o.optBoolean("reflectedGradient", reflectedGradient);
        outlineDp = (float) o.optDouble("outlineDp", outlineDp);
        radiusPct = o.optInt("radiusPct", radiusPct);
        rgb = o.optInt("rgb", rgb);
        bgScene = o.optInt("bgScene", o.optInt("scene", bgScene));
        bgDim = o.optInt("bgDim", bgDim);
        bgBlur = o.optInt("bgBlur", bgBlur);
        gradientDir = o.optInt("gradientDir", gradientDir);
        bgImage = o.has("bgImage") && !o.isNull("bgImage") ? o.optString("bgImage") : bgImage;
        font = o.has("font") && !o.isNull("font") ? o.optString("font") : font;
        design = o.has("design") && !o.isNull("design") ? o.optString("design") : design;
        contour = o.optString("keyContour", contour);
        JSONArray rk = o.optJSONArray("rowKeys"), rt = o.optJSONArray("rowTexts");
        if (rk != null) { rowKeys = new int[rk.length()]; for (int i = 0; i < rk.length(); i++) rowKeys[i] = Col.parse(rk.opt(i), 0); }
        if (rt != null) { rowTexts = new int[rt.length()]; for (int i = 0; i < rt.length(); i++) rowTexts[i] = Col.parse(rt.opt(i), 0); }
        JSONObject kp = o.optJSONObject("keyPics");
        if (kp != null) { keyPics = new HashMap<>(); for (Iterator<String> it = kp.keys(); it.hasNext(); ) { String k = it.next(); keyPics.put(k, kp.optString(k)); } }
        JSONObject nc = o.optJSONObject("nightColors");
        if (nc != null) { nightColors = new KTheme(); nightColors.apply(this.toJson()); nightColors.apply(nc); }
        autoDay = o.optString("autoDay", autoDay);
        autoNight = o.optString("autoNight", autoNight);
        if ("".equals(autoDay)) autoDay = null;
        if ("".equals(autoNight)) autoNight = null;
        section = o.optString("section", section);
        isNew = o.optBoolean("isNew", isNew);
        hidden = o.optBoolean("hidden", hidden);
        custom = id.startsWith("custom_");
        author = o.optString("author", author);
    }

    private static int c(JSONObject o, String k, int def) { return o.has(k) ? Col.parse(o.opt(k), def) : def; }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id); o.put("name", name);
            o.put("background", Col.hex(bg)); o.put("key", Col.hex(key)); o.put("keyFn", Col.hex(keyFn)); o.put("keyPressed", Col.hex(keyPressed));
            o.put("text", Col.hex(text)); o.put("textFn", Col.hex(textFn)); o.put("accent", Col.hex(accent)); o.put("accentText", Col.hex(accentText));
            o.put("hint", Col.hex(hint)); o.put("preview", Col.hex(preview)); o.put("previewText", Col.hex(previewText)); o.put("toolbarIcon", Col.hex(toolbarIcon));
            o.put("isDark", dark); o.put("keyBottom", Col.hex(keyBottom)); o.put("keyFnBottom", Col.hex(keyFnBottom));
            o.put("accentStart", Col.hex(accentStart)); o.put("accentDeep", Col.hex(accentDeep)); o.put("selected", Col.hex(selected));
            o.put("previewBottom", Col.hex(previewBottom));
            putC(o, "glow", glow); putC(o, "textGlow", textGlow); putC(o, "toolbarKey", toolbarKey); putC(o, "outlineColor", outlineColor);
            putC(o, "softShadow", softShadow); putC(o, "softHighlight", softHighlight); putC(o, "pressTint", pressTint); putC(o, "ledColor", ledColor);
            putC(o, "glassEdge", glassEdge); putC(o, "glassSheen", glassSheen); putC(o, "keyAlt", keyAlt); putC(o, "textAlt", textAlt);
            putC(o, "shiftKey", shiftKey); putC(o, "shiftText", shiftText); putC(o, "deleteKey", deleteKey); putC(o, "deleteText", deleteText);
            putC(o, "modeKey", modeKey); putC(o, "modeText", modeText); putC(o, "digitKey", digitKey); putC(o, "digitText", digitText);
            if (ios) o.put("ios", true);
            if (iosLayout) o.put("iosLayout", true);
            if (glass) o.put("glass", true);
            if (keyDepthDp != 0) o.put("keyDepthDp", keyDepthDp);
            if (keycap) o.put("keycap", true);
            if (sculpted) o.put("sculpted", true);
            if (upperLetters) o.put("upperLetters", true);
            if (plainEnter) o.put("plainEnter", true);
            if (gloss) o.put("gloss", true);
            if (sketch) o.put("sketch", true);
            if (expressive) o.put("expressive", true);
            if (pro) o.put("pro", true);
            if (symbolHints) o.put("symbolHints", true);
            if (spreadLight) o.put("spreadLight", true);
            if (enterGlow) o.put("enterGlow", true);
            if (reflectedGradient) o.put("reflectedGradient", true);
            if (outlineDp != 1f) o.put("outlineDp", outlineDp);
            if (radiusPct != -1) o.put("radiusPct", radiusPct);
            if (rgb != 0) o.put("rgb", rgb);
            if (bgScene != 0) o.put("bgScene", bgScene);
            if (bgDim != 0) o.put("bgDim", bgDim);
            if (bgBlur != 0) o.put("bgBlur", bgBlur);
            if (gradientDir != -1) o.put("gradientDir", gradientDir);
            if (bgImage != null) o.put("bgImage", bgImage);
            if (font != null) o.put("font", font);
            if (design != null) o.put("design", design);
            if (!"ROUNDED".equals(contour)) o.put("keyContour", contour);
            if (rowKeys.length > 0) { JSONArray a = new JSONArray(); for (int v : rowKeys) a.put(Col.hex(v)); o.put("rowKeys", a); }
            if (rowTexts.length > 0) { JSONArray a = new JSONArray(); for (int v : rowTexts) a.put(Col.hex(v)); o.put("rowTexts", a); }
            if (!keyPics.isEmpty()) { JSONObject k = new JSONObject(); for (Map.Entry<String, String> e : keyPics.entrySet()) k.put(e.getKey(), e.getValue()); o.put("keyPics", k); }
            if (nightColors != null) o.put("nightColors", nightColors.colorsJson());
        } catch (Exception ignored) { }
        return o;
    }

    /** Only the colour fields (used for nightColors). */
    public JSONObject colorsJson() {
        JSONObject all = toJson(), o = new JSONObject();
        String[] keys = {"background", "key", "keyFn", "keyPressed", "text", "textFn", "accent", "accentText", "hint", "preview", "previewText", "toolbarIcon",
                "isDark", "keyBottom", "keyFnBottom", "accentStart", "accentDeep", "selected", "previewBottom", "glow", "outlineColor", "softShadow", "toolbarKey"};
        try { for (String k : keys) if (all.has(k)) o.put(k, all.get(k)); } catch (Exception ignored) { }
        return o;
    }

    private static void putC(JSONObject o, String k, int v) throws Exception { if (v != 0) o.put(k, Col.hex(v)); }

    public KTheme copy() {
        try {
            KTheme t = (KTheme) super.clone();
            t.rowKeys = rowKeys.clone();
            t.rowTexts = rowTexts.clone();
            t.keyPics = new HashMap<>(keyPics);
            t.nightColors = nightColors == null ? null : nightColors.copy();
            t.rd = null;
            return t;
        } catch (CloneNotSupportedException e) { return fromJson(toJson()); }
    }

    /** Pro test (spec §1.1). We unlock everything; the gallery only shows the badge. */
    public boolean isPro() { return remotePremium || glassEdge != 0 || glassSheen != 0 || pro || bgScene != 0; }
    public boolean isAuto() { return autoDay != null && autoNight != null; }
    public boolean hasOwnBackground() { return bgScene != 0 || bgImage != null; }

    // =====================================================================================================
    // Rendering
    // =====================================================================================================
    private transient Render rd;
    private Render r() { if (rd == null) rd = new Render(); return rd; }

    private float px(float dp) { return dp * (density == 0 ? 3f : density) * scale; }
    private void dens(Context c) { if (density == 0 && c != null) density = c.getResources().getDisplayMetrics().density; }

    /** Fills the whole keyboard background (bar + keys) inside r, with top corners rounded by topCorner px. */
    public void drawBackground(Context c, Canvas cv, RectF r, float topCorner, long timeMs) {
        dens(c);
        Render R = r();
        R.board.set(r);
        R.frameTime = SystemClock.uptimeMillis();
        cv.save();
        if (topCorner > 0) {
            R.path.reset();
            float tc = topCorner;
            R.path.addRoundRect(r, new float[]{tc, tc, tc, tc, 0, 0, 0, 0}, Path.Direction.CW);
            cv.clipPath(R.path);
        }
        Paint p = R.fill;
        p.setShader(null);
        p.clearShadowLayer();
        int base = seeThrough ? Col.withA(bg, Math.round(255 * bgOpacity / 100f)) : bg;
        p.setColor(base);
        cv.drawRect(r, p);
        if (Scenes.isScene(bgScene) && !seeThrough) {
            Scenes.draw(cv, r, bgScene, timeMs);
            if (bgDim > 0) { p.setColor(Col.withA(0, Math.round(bgDim * 2.55f))); cv.drawRect(r, p); }
        } else if (bgBitmap != null && !seeThrough) {
            drawCover(cv, bgBitmap, r, p);
            int dim = userImage ? userBgDim : bgDim;
            if (dim > 0) { p.setColor(Col.withA(0, Math.round(dim * 2.55f))); cv.drawRect(r, p); }
        }
        if (Col.a(glow) > 0) {
            float rad = Math.max(r.width(), r.height()) * 0.75f;
            R.glowP.setShader(new RadialGradient(r.centerX(), r.bottom - r.height() * 0.15f, rad, new int[]{glow, Col.alpha(glow, 0.35f), 0},
                    new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
            cv.drawRect(r, R.glowP);
            R.glowP.setShader(new RadialGradient(r.left + r.width() * 0.2f, r.top, rad * 0.6f, new int[]{Col.alpha(glow, 0.6f), 0}, null, Shader.TileMode.CLAMP));
            cv.drawRect(r, R.glowP);
            R.glowP.setShader(null);
        }
        cv.restore();
        R.auraCount = R.auraNext;
        R.auraNext = 0;
    }

    private final Matrix coverM = new Matrix();
    private void drawCover(Canvas cv, Bitmap b, RectF r, Paint p) {
        float s = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight());
        coverM.reset();
        coverM.postScale(s, s);
        coverM.postTranslate(r.left + (r.width() - b.getWidth() * s) / 2, r.top + (r.height() - b.getHeight() * s) / 2);
        p.setFilterBitmap(true);
        cv.drawBitmap(b, coverM, p);
    }

    /** Draws one key body (not its label) in r (the visible key rect, gaps already removed). press 0..1. row/col let per-row effects work. */
    public void drawKey(Context c, Canvas cv, RectF r, int role, float press, int row, int col) {
        dens(c);
        float w = r.width(), h = r.height();
        if (w < 1 || h < 1) return;
        Render R = r();
        long now = R.frameTime == 0 ? SystemClock.uptimeMillis() : R.frameTime;
        R.lastRow = row; R.lastCol = col; R.lastCx = r.centerX(); R.lastCy = r.centerY();
        Effects.track(this, R, r, role, press, row, col, now);

        boolean accentKey = role == ROLE_ACCENT && !plainEnter;
        boolean wide = role == ROLE_SPACE || role == ROLE_ACCENT || w > 1.6f * h;
        boolean special = wide || (role != ROLE_LETTER && role != ROLE_DIGIT);

        // ---- colours ----
        int top, bot;
        if (accentKey) { top = accentStart; bot = accentDeep; }
        else if (ios) { top = key; bot = keyBottom; }
        else if (role == ROLE_LETTER || role == ROLE_SPACE || role == ROLE_DIGIT) { top = key; bot = keyBottom; }
        else { top = keyFn; bot = keyFnBottom; }
        int ov = 0;
        if (role == ROLE_SHIFT) ov = shiftKey; else if (role == ROLE_DELETE) ov = deleteKey; else if (role == ROLE_MODE) ov = modeKey; else if (role == ROLE_DIGIT) ov = digitKey;
        if (ov != 0) { top = ov; bot = ov; }
        if (!accentKey && ov == 0) {
            if (rowKeys.length > 0 && row >= 0) { top = bot = rowKeys[row % rowKeys.length]; }
            if (keyAlt != 0 && row >= 0 && col >= 0 && ((row + col) & 1) == 1) { top = bot = keyAlt; }
        }
        int pressedCol = accentKey ? Col.darken(accent, 0.2f) : keyPressed;
        if (press > 0 && !sculpted) {
            top = Col.mix(top, pressedCol, press);
            bot = Col.mix(bot, pressedCol, press);
        }
        // press lighting / aura tint
        int lightCol = Effects.tint(this, R, r, role, row, col, now);
        float lightAmt = R.tintAmt;
        if (lightAmt > 0) { top = Col.mixRgb(top, lightCol, lightAmt); bot = Col.mixRgb(bot, lightCol, lightAmt); }

        float alphaMul = 1f - transparency / 100f;
        if (seeThrough) alphaMul *= behindKeyOpacity / 100f;
        if (userImage && bgBitmap != null && !glassBlur) alphaMul = Math.min(alphaMul, 200f / 255f);

        if (!keyBorders) {
            if (press > 0 || lightAmt > 0) {
                Path pth = shapePath(role, w, h, press, row, col, special);
                cv.save(); cv.translate(r.left, r.top);
                R.fill.setShader(null); R.fill.clearShadowLayer();
                R.fill.setColor(Col.alpha(pressedCol, 0.55f * Math.max(press, lightAmt)));
                cv.drawPath(pth, R.fill);
                cv.restore();
            }
            drawPics(cv, r, role, row, col);
            return;
        }

        float depth = user3d ? px(userDepth) : px(keyDepthDp);
        if (depth > h * 0.25f) depth = h * 0.25f;
        float capH = h - depth;
        float sink = depth * 0.75f * press;
        Path cap = shapePath(role, w, capH, press, row, col, special);

        cv.save();
        cv.translate(r.left, r.top);
        Paint f = R.fill;
        f.setShader(null);
        f.clearShadowLayer();

        // enter halo
        if (accentKey && enterGlow) {
            f.setColor(Col.alpha(accent, alphaMul));
            f.setShadowLayer(px(9), 0, px(2), Col.alpha(accent, 0.55f));
            cv.drawPath(cap, f);
            f.clearShadowLayer();
        }
        // glow light halo around pressed key
        if (pressLight == 1 && R.haloAmt > 0) {
            R.glowP.setShader(new RadialGradient(w / 2, h / 2, Math.max(w, h) * 0.95f,
                    new int[]{Col.alpha(R.haloCol, 0.55f * R.haloAmt), Col.alpha(R.haloCol, 0.25f * R.haloAmt), 0}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
            cv.drawCircle(w / 2, h / 2, Math.max(w, h) * 0.95f, R.glowP);
            R.glowP.setShader(null);
        }
        // iOS light-mode soft bottom shadow
        if (ios && !dark && !seeThrough && depth == 0) {
            f.setColor(Col.alpha(0x40000000, alphaMul));
            cv.save(); cv.translate(0, px(1)); cv.drawPath(cap, f); cv.restore();
        }
        // 3-D base / keycap skirt
        if (depth > 0) {
            int base = keycap ? Col.darken(bot, dark ? 0.35f : 0.22f) : Col.darken(bot, dark ? 0.45f : 0.28f);
            f.setColor(Col.alpha(base, alphaMul));
            cv.save(); cv.translate(0, depth); cv.drawPath(cap, f); cv.restore();
        }
        cv.translate(0, sink);

        if (sculpted) {
            drawSculpted(cv, R, cap, w, capH, top, press, alphaMul);
        } else {
            // soft shadow / highlight (neumorphic)
            if (Col.a(softHighlight) > 0 && alphaMul > 0.5f) {
                f.setColor(Col.alpha(top, alphaMul));
                f.setShadowLayer(px(3), -px(1.4f), -px(1.4f), softHighlight);
                cv.drawPath(cap, f);
                f.clearShadowLayer();
            }
            if (Col.a(softShadow) > 0) {
                f.setColor(Col.alpha(top, alphaMul));
                f.setShadowLayer(px(3.5f), 0, px(1.6f) * (1 - 0.5f * press), softShadow);
                cv.drawPath(cap, f);
                f.clearShadowLayer();
            }
            boolean wash = seeThrough || (userImage && glassBlur && bgBlurred != null);
            if (wash) {
                if (!seeThrough && bgBlurred != null) {
                    R.bmpM.reset();
                    float s = Math.max(R.board.width() / bgBlurred.getWidth(), R.board.height() / bgBlurred.getHeight());
                    R.bmpM.postScale(s, s);
                    R.bmpM.postTranslate(R.board.left + (R.board.width() - bgBlurred.getWidth() * s) / 2 - r.left,
                            R.board.top + (R.board.height() - bgBlurred.getHeight() * s) / 2 - r.top - sink);
                    if (R.blurShader == null || R.blurShaderBmp != bgBlurred) {
                        R.blurShader = new BitmapShader(bgBlurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        R.blurShaderBmp = bgBlurred;
                    }
                    R.blurShader.setLocalMatrix(R.bmpM);
                    f.setShader(R.blurShader);
                    f.setColor(0xFFFFFFFF);
                    cv.drawPath(cap, f);
                    f.setShader(null);
                }
                float tint = glassTint / 100f * (role == ROLE_LETTER || role == ROLE_SPACE ? 1f : 0.7f) + 0.18f * press;
                if (accentKey) {
                    f.setShader(grad(Col.alpha(accentStart, 0.9f), Col.alpha(accentDeep, 0.9f), 1, w, capH));
                } else {
                    f.setShader(grad(Col.alpha(0xFFFFFFFF, tint), Col.alpha(0xFFFFFFFF, tint * 0.45f), 0, w, capH));
                }
                cv.drawPath(cap, f);
                f.setShader(null);
                if (lightAmt > 0) { f.setColor(Col.alpha(lightCol, lightAmt * 0.6f)); cv.drawPath(cap, f); }
                topHighlight(cv, R, w, 0x4FFFFFFF);
                borderGrad(cv, R, cap, w, capH, Col.alpha(0xFFFFFFFF, 0.42f), Col.alpha(0xFFFFFFFF, 0.08f), px(1));
            } else if (glass) {
                if (accentKey) {
                    f.setShader(grad(Col.alpha(accentStart, alphaMul), Col.alpha(accentDeep, alphaMul), 1, w, capH));
                    cv.drawPath(cap, f);
                    f.setShader(null);
                    if (press > 0) { f.setColor(Col.alpha(0x2E000000, press)); cv.drawPath(cap, f); }
                    borderGrad(cv, R, cap, w, capH, Col.alpha(accent, 0.8f), Col.alpha(accent, 0.18f), px(1));
                } else {
                    f.setShader(grad(Col.alpha(top, alphaMul), Col.alpha(bot, alphaMul), 0, w, capH));
                    cv.drawPath(cap, f);
                    f.setShader(null);
                    topHighlight(cv, R, w, 0x40FFFFFF);
                    float b0 = (role == ROLE_LETTER || role == ROLE_SPACE ? 0.30f : 0.22f) * (1 + 0.25f * press);
                    borderGrad(cv, R, cap, w, capH, Col.alpha(0xFFFFFFFF, b0), Col.alpha(0xFFFFFFFF, 0.05f), px(1));
                }
            } else {
                int dir = gradientDir >= 0 ? gradientDir : 0;
                if (top != bot) f.setShader(grad(Col.alpha(top, alphaMul), Col.alpha(bot, alphaMul), dir, w, capH));
                else f.setColor(Col.alpha(top, alphaMul));
                cv.drawPath(cap, f);
                f.setShader(null);
            }
        }

        // ---- overlays ----
        if (gloss) {
            R.over.setShader(grad(0x33FFFFFF, 0x00FFFFFF, 0, w, capH * 0.55f));
            cv.drawPath(cap, R.over);
            R.over.setShader(null);
        }
        if ("PLUSH".equals(contour)) {
            if (R.fibre == null) R.fibre = Scenes.fibreShader();
            R.over.setShader(R.fibre);
            R.over.setAlpha(150);
            cv.drawPath(cap, R.over);
            R.over.setShader(null);
            R.over.setAlpha(255);
        }
        int ge = glassEdge != 0 ? glassEdge : (glassKeys ? glassKeysEdge : 0);
        int gs = glassSheen != 0 ? glassSheen : (glassKeys ? glassKeysSheen : 0);
        if (gs != 0) {
            R.over.setShader(gradStops(new int[]{0, Col.alpha(gs, 0.4f), gs, Col.alpha(gs, 0.4f), 0}, new float[]{0, 0.3f, 0.48f, 0.62f, 1f}, 2, w, capH));
            cv.drawPath(cap, R.over);
            R.over.setShader(null);
        }
        if (ge != 0) {
            Paint s = R.stroke;
            s.setStrokeWidth(px(1.3f));
            s.setShader(gradStops(new int[]{ge, Col.alpha(ge, 0.25f), 0, 0, Col.alpha(ge, 0.25f), ge}, new float[]{0, 0.2f, 0.38f, 0.62f, 0.8f, 1f}, 2, w, capH));
            cv.drawPath(cap, s);
            s.setShader(null);
        }
        if (sketch) drawSketch(cv, R, w, capH, role, row, col);
        int oc = outlineColor;
        float ow = px(outlineDp);
        if (userOutline) { ow = px(userOutlineW); if (oc == 0) oc = Col.alpha(labelColor(role, row, col), 0.45f); }
        if (oc != 0 && !sketch) {
            Paint s = R.stroke;
            s.setStrokeWidth(ow);
            if (reflectedGradient) {
                int dir = gradientDir >= 0 ? gradientDir : 0;
                s.setShader(grad(oc, Col.alpha(oc, 0.28f), dir, w, capH));
                s.setColor(0xFFFFFFFF);
            } else { s.setShader(null); s.setColor(oc); }
            cv.save();
            cv.scale((w - ow) / w, (capH - ow) / capH, w / 2, capH / 2);
            cv.drawPath(cap, s);
            cv.restore();
            s.setShader(null);
        }
        if ("CAT_STICKER".equals(contour)) {
            Paint s = R.stroke;
            s.setShader(null);
            s.setStrokeWidth(px(1.6f));
            s.setColor(Col.alpha(bg, 0.9f));
            cv.drawPath(cap, s);
        }
        if (Col.a(ledColor) > 0 && !accentKey) {
            Paint s = R.stroke;
            s.setShader(null);
            s.setStrokeWidth(px(1.4f));
            s.setColor(Col.alpha(ledColor, 0.55f + 0.45f * press));
            s.setShadowLayer(px(4), 0, 0, Col.alpha(ledColor, 0.8f));
            float m = Math.min(w, capH);
            cv.drawLine(m * 0.3f, capH - px(1), w - m * 0.3f, capH - px(1), s);
            s.clearShadowLayer();
        }
        if (lightAmt > 0 && pressLight >= 2) {
            R.over.setShader(new RadialGradient(w / 2, capH / 2, Math.max(w, capH) * 0.7f,
                    new int[]{Col.alpha(lightCol, 0.45f * lightAmt), Col.alpha(lightCol, 0.12f * lightAmt), 0}, new float[]{0, 0.74f, 1}, Shader.TileMode.CLAMP));
            cv.drawPath(cap, R.over);
            R.over.setShader(null);
        }
        if ("RIBBON".equals(contour) && role != ROLE_SPACE && !accentKey) {
            float bw = Math.min(w, capH) * 0.2f;
            Art.bow(cv, w / 2, bw * 0.55f, bw, 0xFFF4A7BB, false);
        }
        if ("PLUSH".equals(contour) && role == ROLE_SPACE) {
            Shapes.TMP.set(0, 0, w, capH);
            Art.kitten(cv, Shapes.TMP);
        }
        cv.restore();
        if (!keyPics.isEmpty()) {
            Shapes.TMP.set(r.left, r.top + sink, r.right, r.top + sink + capH);
            drawPics(cv, Shapes.TMP, role, row, col);
        }
    }

    private void drawPics(Canvas cv, RectF r, int role, int row, int col) {
        if (keyPics.isEmpty()) return;
        String slot;
        switch (role) {
            case ROLE_SHIFT: slot = "shift"; break;
            case ROLE_DELETE: slot = "delete"; break;
            case ROLE_MODE: slot = "symbols"; break;
            case ROLE_EMOJI: slot = "emoji"; break;
            case ROLE_LANG: slot = "lang"; break;
            case ROLE_SPACE: slot = "space"; break;
            case ROLE_ACCENT: slot = "enter"; break;
            default: slot = "r" + row + "c" + col;
        }
        String pic = keyPics.get(slot);
        if (pic == null) return;
        Render R = r();
        float inset = Math.min(r.width(), r.height()) * 0.12f;
        R.tmp.set(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset);
        if (pic.startsWith("file:")) {
            android.graphics.Bitmap b = Img.load(pic.substring(5), 256);
            if (b != null) {
                float s = Math.min(R.tmp.width() / b.getWidth(), R.tmp.height() / b.getHeight());
                float bw = b.getWidth() * s, bh = b.getHeight() * s;
                R.tmp.set(R.tmp.centerX() - bw / 2, R.tmp.centerY() - bh / 2, R.tmp.centerX() + bw / 2, R.tmp.centerY() + bh / 2);
                R.fill.setShader(null);
                R.fill.setColor(0xFFFFFFFF);
                R.fill.setFilterBitmap(true);
                cv.drawBitmap(b, null, R.tmp, R.fill);
            }
            return;
        }
        Art.sticker(cv, pic, R.tmp, Col.alpha(text, 0.85f));
    }

    /** Shape path at the origin for this key. */
    private Path shapePath(int role, float w, float h, float press, int row, int col, boolean special) {
        float m = Math.min(w, h);
        float rad;
        if (expressive) {
            float base = role == ROLE_LETTER || role == ROLE_DIGIT ? 0.38f : 0.5f;
            rad = m * base * (1f - (role == ROLE_LETTER ? 0.45f : 0.3f) * press);
        } else if (roundCustom) rad = m * keyRound / 100f;
        else if (radiusPct >= 0) rad = m * radiusPct / 100f;
        else if (ios) rad = 0.30f * m;
        else rad = px(glass || sketch || seeThrough ? 10 : 7);
        String shape = contour == null ? "ROUNDED" : contour;
        boolean sq = squircle && "ROUNDED".equals(shape) && !sketch;
        int variant = (col & 1) | ((row & 1) << 1);
        if (Shapes.decorative(shape) || "ROUNDED".equals(shape) || "CAPSULE".equals(shape)) variant = 0;
        return Shapes.get(shape, w, h, rad, sq, variant, special);
    }

    private void topHighlight(Canvas cv, Render R, float w, int col) {
        Paint s = R.stroke;
        s.setStrokeWidth(Math.max(1f, px(0.5f)));
        R.lineShader = new LinearGradient(w * 0.2f, 0, w * 0.8f, 0, new int[]{0, col, 0}, null, Shader.TileMode.CLAMP);
        s.setShader(R.lineShader);
        float y = px(0.8f);
        cv.drawLine(w * 0.2f, y, w * 0.8f, y, s);
        s.setShader(null);
    }

    private void borderGrad(Canvas cv, Render R, Path p, float w, float h, int c1, int c2, float width) {
        Paint s = R.stroke;
        s.setStrokeWidth(width);
        s.setShader(grad(c1, c2, 0, w, h));
        cv.drawPath(p, s);
        s.setShader(null);
    }

    private void drawSculpted(Canvas cv, Render R, Path body, float w, float h, int base, float press, float alphaMul) {
        Paint f = R.fill;
        int top = Col.lighten(base, dark ? 0.06f : 0.12f), bot = Col.darken(base, dark ? 0.28f : 0.16f);
        f.setShader(grad(Col.alpha(top, alphaMul), Col.alpha(bot, alphaMul), 0, w, h));
        if (Col.a(softShadow) > 0) f.setShadowLayer(px(3.5f), 0, px(1.6f) * (1 - 0.6f * press), softShadow);
        cv.drawPath(body, f);
        f.clearShadowLayer();
        f.setShader(gradStops(new int[]{0, 0, 0x1F000000}, new float[]{0, 0.7f, 1f}, 1, w, h));
        cv.drawPath(body, f);
        f.setShader(null);
        float m = Math.min(w, h);
        float rad = (roundCustom ? m * keyRound / 100f : radiusPct >= 0 ? m * radiusPct / 100f : px(7)) * 0.8f;
        float l = w * 0.085f, t = px(1.4f), rr = w - w * 0.085f, b = h * 0.8f;
        R.path.reset();
        Shapes.rounded(R.path, l, t, rr, b, Math.min(rad, (b - t) / 2), squircle);
        int face = Col.mix(base, pressTint != 0 ? pressTint : base, 0.55f * press);
        f.setShader(new LinearGradient(0, t, 0, b, new int[]{Col.alpha(Col.lighten(face, 0.1f), alphaMul), Col.alpha(face, alphaMul),
                Col.alpha(Col.darken(face, 0.06f), alphaMul)}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
        cv.drawPath(R.path, f);
        f.setShader(null);
        Paint s = R.stroke;
        s.setShader(null);
        s.setStrokeWidth(px(0.8f));
        s.setColor(Col.alpha(Col.darken(base, 0.25f), 0.5f));
        cv.drawPath(R.path, s);
        borderGrad(cv, R, body, w, h, dark ? 0x29FFFFFF : 0x80FFFFFF, 0, px(1));
    }

    private void drawSketch(Canvas cv, Render R, float w, float h, int role, int row, int col) {
        int ink = outlineColor != 0 ? outlineColor : labelColor(role, row, col);
        Paint s = R.stroke;
        s.setShader(null);
        s.setColor(Col.alpha(ink, 0.9f));
        s.setStrokeWidth(px(1.2f));
        long seed = (row * 31L + col) * 2654435761L;
        for (int pass = 0; pass < 2; pass++) {
            R.path.reset();
            float m = Math.min(w, h), rad = Math.min(m * 0.22f, px(10));
            float j = px(1.1f);
            float[] pts = {rad, 0, w - rad, 0, w, rad, w, h - rad, w - rad, h, rad, h, 0, h - rad, 0, rad};
            for (int i = 0; i < pts.length; i++) {
                seed = seed * 6364136223846793005L + 1442695040888963407L + pass;
                pts[i] += ((seed >>> 33) % 1000 / 1000f - 0.5f) * 2 * j;
            }
            R.path.moveTo(pts[0], pts[1]);
            R.path.lineTo(pts[2], pts[3]);
            R.path.quadTo(w, 0, pts[4], pts[5]);
            R.path.lineTo(pts[6], pts[7]);
            R.path.quadTo(w, h, pts[8], pts[9]);
            R.path.lineTo(pts[10], pts[11]);
            R.path.quadTo(0, h, pts[12], pts[13]);
            R.path.lineTo(pts[14], pts[15]);
            R.path.quadTo(0, 0, pts[0] + j, pts[1]);
            cv.save();
            float rot = ((seed >>> 40) % 100 / 100f - 0.5f) * 1.6f;
            cv.rotate(rot, w / 2, h / 2);
            cv.drawPath(R.path, s);
            cv.restore();
            s.setStrokeWidth(px(0.7f));
            s.setColor(Col.alpha(ink, 0.45f));
        }
    }

    // ---- gradient shader cache (unit shaders + local matrix) ----
    private Shader grad(int c1, int c2, int dir, float w, float h) {
        Render R = r();
        long k = ((long) c1 << 32) ^ (c2 & 0xFFFFFFFFL) ^ ((long) dir << 61);
        LinearGradient g = R.grads.get(k);
        if (g == null) {
            float x0 = 0, y0 = 0, x1 = 0, y1 = 1;
            if (dir == 1) { x1 = 1; y1 = 0; } else if (dir == 2) { x1 = 1; y1 = 1; } else if (dir == 3) { y0 = 1; x1 = 1; y1 = 0; }
            g = new LinearGradient(x0, y0, x1, y1, c1, c2, Shader.TileMode.CLAMP);
            if (R.grads.size() > 160) R.grads.clear();
            R.grads.put(k, g);
        }
        R.gm.setScale(w, h);
        g.setLocalMatrix(R.gm);
        return g;
    }

    private Shader gradStops(int[] cols, float[] pos, int dir, float w, float h) {
        float x0 = 0, y0 = 0, x1 = 0, y1 = h;
        if (dir == 1) { x1 = w; y1 = 0; } else if (dir == 2) { x1 = w; y1 = h; } else if (dir == 3) { y0 = h; x1 = w; y1 = 0; }
        return new LinearGradient(x0, y0, x1, y1, cols, pos, Shader.TileMode.CLAMP);
    }

    /** Label colour for a key. */
    public int labelColor(int role, int row, int col) {
        int c;
        if (role == ROLE_ACCENT && !plainEnter) c = accentText;
        else if (ios || role == ROLE_LETTER || role == ROLE_SPACE || role == ROLE_DIGIT) c = (ios && role != ROLE_LETTER && role != ROLE_SPACE) ? textFn : text;
        else c = textFn;
        int ov = 0;
        if (role == ROLE_SHIFT) ov = shiftText; else if (role == ROLE_DELETE) ov = deleteText; else if (role == ROLE_MODE) ov = modeText; else if (role == ROLE_DIGIT) ov = digitText;
        if (ov != 0) return ov;
        if (role != ROLE_ACCENT || plainEnter) {
            if (rowTexts.length > 0 && row >= 0) c = rowTexts[row % rowTexts.length];
            if (keyAlt != 0 && textAlt != 0 && row >= 0 && col >= 0 && ((row + col) & 1) == 1) c = textAlt;
        }
        if (rgb > 0 && role != ROLE_ACCENT) {
            Render R = r();
            float cx, cy, W = Math.max(1, R.board.width()), H = Math.max(1, R.board.height());
            if (R.lastRow == row && R.lastCol == col) { cx = R.lastCx - R.board.left; cy = R.lastCy - R.board.top; }
            else { cx = (col + 0.5f) / 10f * W; cy = (row + 0.5f) / 5f * H; }
            long t = SystemClock.uptimeMillis();
            float hue = (cx / W * 300f + cy / H * 50f - rgb * t * 0.036f) % 360f;
            return Col.hsv(hue, 0.88f, 1f);
        }
        return c;
    }

    /** Applies the label glow (textGlow themes: neon, terminal, galaxy) to a label paint; call before drawing a key label. */
    public void styleLabel(Paint p, int role) {
        if (Col.a(textGlow) > 0) p.setShadowLayer(px(5) * Math.max(0.5f, Col.a(textGlow) / 255f), 0, 0, textGlow);
        else p.clearShadowLayer();
    }

    /** Scale for a pressed key (non-iOS themes shrink to 95 %); apply around the key centre for body and label. */
    public float pressScale(float press) { return ios ? 1f : 1f - 0.05f * press; }

    /** True while the theme needs continuous redraw (animated backgrounds); the view then invalidates every frame. */
    public boolean animated() {
        return (Scenes.isScene(bgScene) && !seeThrough) || rgb > 0 || (rd != null && Effects.active(rd, SystemClock.uptimeMillis()));
    }

    /** Draws flying press shapes above the keys (call after the keys and labels). */
    public void drawOverlay(Canvas cv, long timeMs) { if (rd != null) Effects.drawParticles(this, rd, cv, SystemClock.uptimeMillis()); }

    /** Gaps in dp: vertical gap inside a row and horizontal inset per side (spec: iOS 5.5 / 3, others 4.2 / 2.6). */
    public float rowGapDp() { return ios ? 5.5f : 4.2f; }
    public float keyInsetDp() { return ios ? 3f : 2.6f; }

    /** Render state (paints, caches, light sources). Not shared between copies. */
    static final class Render {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), over = new Paint(Paint.ANTI_ALIAS_FLAG),
                glowP = new Paint(Paint.ANTI_ALIAS_FLAG), part = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path(), path2 = new Path();
        final RectF board = new RectF(), tmp = new RectF();
        final Matrix gm = new Matrix(), bmpM = new Matrix();
        final HashMap<Long, LinearGradient> grads = new HashMap<>();
        Shader fibre, blurShader; Bitmap blurShaderBmp;
        LinearGradient lineShader;
        long frameTime;
        int lastRow = -9, lastCol = -9; float lastCx, lastCy;
        // light sources
        final float[] sx = new float[8], sy = new float[8], sw = new float[8];
        final long[] sStart = new long[8], sRel = new long[8];
        final int[] sRow = new int[8], sCol = new int[8], sCol2 = new int[8];
        int seq;
        float tintAmt, haloAmt; int haloCol;
        // aura sources (coloured keys)
        final float[] ax = new float[12], ay = new float[12], aw = new float[12]; final int[] ac = new int[12];
        int auraCount, auraNext;
        // particles
        final float[] px = new float[64], py = new float[64], vx = new float[64], vy = new float[64], rot = new float[64], size = new float[64];
        final long[] pt = new long[64]; final int[] pk = new int[64], pc = new int[64];
        int pn;
        Render() {
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 8; i++) sStart[i] = -1;
        }
    }
}
