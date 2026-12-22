package ly.emad.midad.theme;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.Typeface;

/** A resolved keyboard theme. Owner: theme. Consumers (kb, tools, smart) use only the public API below. */
public class KTheme {
    public static final int ROLE_LETTER = 0, ROLE_FN = 1, ROLE_ACCENT = 2, ROLE_SPACE = 3;

    public String id = "ios_light", name = "آيفون نهاري";
    public boolean dark, ios = true;
    public int bg = 0xFFD1D4DA, key = 0xFFFFFFFF, keyFn = 0xFFADB2BB, keyPressed = 0xFFC5C9D0, text = 0xFF000000, textFn = 0xFF000000,
            accent = 0xFF007AFF, accentText = 0xFFFFFFFF, hint = 0xFF8A8A8E, preview = 0xFFFFFFFF, previewText = 0xFF000000,
            toolbarIcon = 0xFF5E5E63, selected = 0xFF007AFF;
    /** Background of panels (emoji, clipboard...) drawn over the keyboard background; usually transparent. */
    public int panelBg = 0x00000000;
    public Typeface arFont = Typeface.DEFAULT, enFont = Typeface.DEFAULT, boldFont = Typeface.DEFAULT_BOLD;

    /** Theme chosen in settings (handles auto day/night and schedule). */
    public static KTheme current(Context c) { return new KTheme(); }

    /** Fills the whole keyboard background (bar + keys) inside r, with top corners rounded by topCorner px. */
    public void drawBackground(Context c, Canvas cv, RectF r, float topCorner, long timeMs) { }
    /** Draws one key body (not its label) in r (the visible key rect, gaps already removed). press 0..1. row/col let per-row effects work. */
    public void drawKey(Context c, Canvas cv, RectF r, int role, float press, int row, int col) { }
    /** Label colour for a key. */
    public int labelColor(int role, int row, int col) { return role == ROLE_ACCENT ? accentText : role == ROLE_FN ? textFn : text; }
    /** True while the theme needs continuous redraw (animated backgrounds); the view then invalidates every frame. */
    public boolean animated() { return false; }
    /** Gaps in dp: vertical gap inside a row and horizontal inset per side (spec: iOS 5.5 / 3, others 4.2 / 2.6). */
    public float rowGapDp() { return ios ? 5.5f : 4.2f; }
    public float keyInsetDp() { return ios ? 3f : 2.6f; }
}
