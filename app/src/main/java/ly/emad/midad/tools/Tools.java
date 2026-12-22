package ly.emad.midad.tools;

import android.graphics.Canvas;

import ly.emad.midad.core.Host;

/** Toolbar tool catalogue. Owner: tools. */
public final class Tools {
    private Tools() { }
    /** All 39 tool ids in catalogue order (spec keyboard.md §3.2). */
    public static final String[] IDS = {};
    public static String label(String id) { return id; }
    /** Draws the tool's own icon (our design) centred at cx,cy, size px, tinted color. */
    public static void drawIcon(Canvas c, String id, float cx, float cy, float size, int color) { }
    /** Runs a tool: opens its panel through h.showPanel, or performs its action. */
    public static void open(String id, Host h) { }
    /** Called by the keyboard on clipboard change / text commit so tools can keep history (clipboard, emoji recents...). */
    public static void onClip(Host h, CharSequence text) { }
    /** Registers the tools' settings pages (clipboard, shortcuts, decorate, reply_templates, app_profiles, quick_row). */
    public static void registerPages() { }
}
