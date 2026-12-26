package ly.emad.midad.theme;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** A resolved keyboard theme: its colours and the look flags its drawing uses (2.x theme record, same JSON names as
 *  assets/themes/builtin.json). Pure data + colour rules, no Android calls (JVM-tested); {@link Painter} draws it. */
public final class KTheme {
    /** Key roles: how a key is coloured. */
    public static final int ROLE_LETTER = 0, ROLE_FN = 1, ROLE_ACCENT = 2, ROLE_SPACE = 3, ROLE_SHIFT = 4, ROLE_DELETE = 5, ROLE_MODE = 6,
            ROLE_DIGIT = 7, ROLE_EMOJI = 8, ROLE_LANG = 9;

    /** Minimum contrast of a key label on its key, and of a corner hint (smaller, lighter by design) on its key. */
    public static final double LABEL_MIN = 3.0, HINT_MIN = 2.5;

    public String id = "ios_light", name = "آيفون نهاري";
    public boolean dark, ios, iosFn;   // iosFn (3.1.12 «آيفون 7»): the iOS look with its darker function keys
    public int bg = 0xFFD1D4DA, key = 0xFFFFFFFF, keyFn = 0xFFADB2BB, keyPressed = 0xFFC5C9D0, text = 0xFF000000, textFn = 0xFF000000,
            accent = 0xFF007AFF, accentText = 0xFFFFFFFF, hint = 0xFF8A8A8E, preview = 0xFFFFFFFF, previewText = 0xFF000000,
            toolbarIcon = 0xFF5E5E63, selected = 0xFF007AFF;
    public int keyBottom = 0xFFFFFFFF, keyFnBottom = 0xFFADB2BB, accentStart = 0xFF007AFF, accentDeep = 0xFF007AFF, previewBottom = 0xFFFFFFFF;
    public int toolbarKey, glow, textGlow, outlineColor, softShadow, softHighlight, pressTint, ledColor, glassEdge, glassSheen, keyAlt, textAlt;
    public int shiftKey, shiftText, deleteKey, deleteText, modeKey, modeText, digitKey, digitText;
    public int rgb, bgScene, bgDim, gradientDir = -1, radiusPct = -1;
    public float keyDepthDp, outlineDp = 1f;
    public boolean glass, keycap, sculpted, upperLetters, plainEnter, gloss, sketch, expressive, spreadLight, enterGlow, reflectedGradient;
    public String bgImage, contour = "ROUNDED";
    public int[] rowKeys = new int[0], rowTexts = new int[0];
    public Map<String, String> keyPics = new HashMap<>();

    // gallery data
    public String autoDay, autoNight, section = "basic";
    public boolean isNew, hidden;

    // ================================================================== JSON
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
        ios = o.optBoolean("ios", ios);
        iosFn = o.optBoolean("iosFn", iosFn);
        glass = o.optBoolean("glass", glass);
        keyDepthDp = (float) o.optDouble("keyDepthDp", keyDepthDp);
        keycap = o.optBoolean("keycap", keycap);
        sculpted = o.optBoolean("sculpted", sculpted);
        upperLetters = o.optBoolean("upperLetters", upperLetters);
        plainEnter = o.optBoolean("plainEnter", plainEnter);
        gloss = o.optBoolean("gloss", gloss);
        sketch = o.optBoolean("sketch", sketch);
        expressive = o.optBoolean("expressive", expressive);
        spreadLight = o.optBoolean("spreadLight", spreadLight);
        enterGlow = o.optBoolean("enterGlow", enterGlow);
        reflectedGradient = o.optBoolean("reflectedGradient", reflectedGradient);
        outlineDp = (float) o.optDouble("outlineDp", outlineDp);
        radiusPct = o.optInt("radiusPct", radiusPct);
        rgb = o.optInt("rgb", rgb);
        bgScene = o.optInt("bgScene", bgScene);
        bgDim = o.optInt("bgDim", bgDim);
        gradientDir = o.optInt("gradientDir", gradientDir);
        if (o.has("bgImage") && !o.isNull("bgImage")) bgImage = o.optString("bgImage");
        contour = o.optString("keyContour", contour);
        JSONArray rk = o.optJSONArray("rowKeys"), rt = o.optJSONArray("rowTexts");
        if (rk != null) { rowKeys = new int[rk.length()]; for (int i = 0; i < rk.length(); i++) rowKeys[i] = Col.parse(rk.opt(i), 0); }
        if (rt != null) { rowTexts = new int[rt.length()]; for (int i = 0; i < rt.length(); i++) rowTexts[i] = Col.parse(rt.opt(i), 0); }
        JSONObject kp = o.optJSONObject("keyPics");
        if (kp != null) { keyPics = new HashMap<>(); for (Iterator<String> it = kp.keys(); it.hasNext(); ) { String k = it.next(); keyPics.put(k, kp.optString(k)); } }
        autoDay = emptyNull(o.optString("autoDay", autoDay));
        autoNight = emptyNull(o.optString("autoNight", autoNight));
        section = o.optString("section", section);
        isNew = o.optBoolean("isNew", isNew);
        hidden = o.optBoolean("hidden", hidden);
    }

    private static String emptyNull(String s) { return s == null || s.isEmpty() ? null : s; }
    private static int c(JSONObject o, String k, int def) { return o.has(k) ? Col.parse(o.opt(k), def) : def; }

    public KTheme copy() {
        KTheme t = new KTheme();
        t.id = id; t.name = name; t.dark = dark; t.ios = ios; t.iosFn = iosFn;
        t.bg = bg; t.key = key; t.keyFn = keyFn; t.keyPressed = keyPressed; t.text = text; t.textFn = textFn; t.accent = accent;
        t.accentText = accentText; t.hint = hint; t.preview = preview; t.previewText = previewText; t.toolbarIcon = toolbarIcon;
        t.selected = selected; t.keyBottom = keyBottom; t.keyFnBottom = keyFnBottom; t.accentStart = accentStart; t.accentDeep = accentDeep;
        t.previewBottom = previewBottom; t.toolbarKey = toolbarKey; t.glow = glow; t.textGlow = textGlow; t.outlineColor = outlineColor;
        t.softShadow = softShadow; t.softHighlight = softHighlight; t.pressTint = pressTint; t.ledColor = ledColor; t.glassEdge = glassEdge;
        t.glassSheen = glassSheen; t.keyAlt = keyAlt; t.textAlt = textAlt; t.shiftKey = shiftKey; t.shiftText = shiftText;
        t.deleteKey = deleteKey; t.deleteText = deleteText; t.modeKey = modeKey; t.modeText = modeText; t.digitKey = digitKey;
        t.digitText = digitText; t.rgb = rgb; t.bgScene = bgScene; t.bgDim = bgDim; t.gradientDir = gradientDir; t.radiusPct = radiusPct;
        t.keyDepthDp = keyDepthDp; t.outlineDp = outlineDp; t.glass = glass; t.keycap = keycap; t.sculpted = sculpted;
        t.upperLetters = upperLetters; t.plainEnter = plainEnter; t.gloss = gloss; t.sketch = sketch; t.expressive = expressive;
        t.spreadLight = spreadLight; t.enterGlow = enterGlow; t.reflectedGradient = reflectedGradient; t.bgImage = bgImage;
        t.contour = contour; t.rowKeys = rowKeys.clone(); t.rowTexts = rowTexts.clone(); t.keyPics = new HashMap<>(keyPics);
        t.autoDay = autoDay; t.autoNight = autoNight; t.section = section; t.isNew = isNew; t.hidden = hidden;
        return t;
    }

    /** The keyboard repaints continuously (animated scene background or RGB labels). */
    public boolean animatedBackground() { return bgScene >= 1 && bgScene <= 7; }
    public boolean animatedLabels() { return rgb > 0; }

    // ================================================================== colour rules (shared by the painter and the tests)
    /** Enter with a field action is the accent key unless the theme keeps Enter plain. */
    public boolean accentKey(int role) { return role == ROLE_ACCENT && !plainEnter; }

    private int roleOverride(int role) {
        switch (role) {
            case ROLE_SHIFT: return shiftKey;
            case ROLE_DELETE: return deleteKey;
            case ROLE_MODE: return modeKey;
            case ROLE_DIGIT: return digitKey;
            default: return 0;
        }
    }

    private int roleTextOverride(int role) {
        switch (role) {
            case ROLE_SHIFT: return shiftText;
            case ROLE_DELETE: return deleteText;
            case ROLE_MODE: return modeText;
            case ROLE_DIGIT: return digitText;
            default: return 0;
        }
    }

    /** {top, bottom} colours of a key body (before press). row/col = the key's row and index in it (per-row and checker themes). */
    public int[] keyColors(int role, int row, int col) {
        int top, bot;
        if (accentKey(role)) { return new int[]{accentStart, accentDeep}; }
        if ((ios && !iosFn) || role == ROLE_LETTER || role == ROLE_SPACE || role == ROLE_DIGIT) { top = key; bot = keyBottom; }
        else { top = keyFn; bot = keyFnBottom; }
        int ov = roleOverride(role);
        if (ov != 0) return new int[]{ov, ov};
        if (rowKeys.length > 0 && row >= 0) top = bot = rowKeys[row % rowKeys.length];
        if (keyAlt != 0 && row >= 0 && col >= 0 && ((row + col) & 1) == 1) top = bot = keyAlt;
        return new int[]{top, bot};
    }

    /** The key body as an opaque colour over the keyboard background (for contrast and the test files). */
    public int keyBody(int role, int row, int col) {
        int[] k = keyColors(role, row, col);
        return Col.over(Col.mix(k[0], k[1], 0.5f), bg);
    }

    /** The theme's own label colour (no contrast fix). fx/fy = key centre as a fraction of the board (RGB themes); t = ms clock. */
    public int rawLabel(int role, int row, int col, float fx, float fy, long t) {
        int ov = roleTextOverride(role);
        if (ov != 0 && !accentKey(role)) return ov;
        int c;
        if (accentKey(role)) c = accentText;
        else if (ios) c = role == ROLE_LETTER || role == ROLE_SPACE ? text : textFn;
        else if (role == ROLE_LETTER || role == ROLE_SPACE || role == ROLE_DIGIT) c = text;
        else c = textFn;
        if (!accentKey(role)) {
            if (rowTexts.length > 0 && row >= 0) c = rowTexts[row % rowTexts.length];
            if (keyAlt != 0 && textAlt != 0 && row >= 0 && col >= 0 && ((row + col) & 1) == 1) c = textAlt;
            if (rgb > 0) {
                float hue = (fx * 300f + fy * 50f - rgb * t * 0.036f) % 360f;
                c = Col.hsv(hue, 0.88f, 1f);
            }
        }
        return c;
    }

    /** Label colour readable on the key: the theme's colour, corrected only when it would be hard to read. */
    public int label(int role, int row, int col, float fx, float fy, long t) {
        return Col.readable(rawLabel(role, row, col, fx, fy, t), keyBody(role, row, col), LABEL_MIN);
    }

    public int label(int role, int row, int col) { return label(role, row, col, 0.5f, 0.5f, 0); }

    /** Corner-hint colour readable on the key. */
    public int hintOn(int body) { return Col.readable(hint, body | 0xFF000000, HINT_MIN); }

    public int hint(int role, int row, int col) { return hintOn(keyBody(role, row, col)); }

    /** Text colour for a key with its own colour (key editor) when no text colour was chosen: the theme's label colour if it is
     *  readable there, else dark or white. */
    public int labelOnOwn(int role, int row, int col, int ownBg) {
        int body = Col.over(ownBg, bg);
        int c = rawLabel(role, row, col, 0.5f, 0.5f, 0);
        if (Col.contrast(Col.over(c, body), body) >= LABEL_MIN) return c;
        return Col.contrastText(body);
    }

    // ---- surfaces around the keys
    public int popupBg() { return Col.over(preview, bg); }
    public int popupText() { return Col.readable(previewText, popupBg(), 4.5); }
    public int selectedBg() { return Col.over(selected, popupBg()); }
    public int selectedText() { return Col.readable(accentText, selectedBg(), 4.5); }
    /** Suggestion bar text drawn straight on the background. */
    public int barText() { return Col.readable(toolbarIcon, bg | 0xFF000000, 4.5); }
    /** Phrase suggestions (accent) on the background. */
    public int barAccent() { return Col.readable(accent, bg | 0xFF000000, 3.0); }
}
