package ly.emad.midad.tools;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.HashMap;
import java.util.Map;

/** Our own line icons for the tools (24-unit grid, rounded strokes). A name ending in "~" is drawn mirrored. */
public final class ToolIcons {
    private ToolIcons() { }

    private static final class Icon { final Path stroke = new Path(), fill = new Path(); float width = 1.75f; }
    private static final Map<String, Icon> CACHE = new HashMap<>();
    private static final Paint SP = new Paint(Paint.ANTI_ALIAS_FLAG), FP = new Paint(Paint.ANTI_ALIAS_FLAG);
    static {
        SP.setStyle(Paint.Style.STROKE); SP.setStrokeCap(Paint.Cap.ROUND); SP.setStrokeJoin(Paint.Join.ROUND);
        FP.setStyle(Paint.Style.FILL);
    }

    public static boolean has(String name) { return build(strip(name)) != null; }

    public static void draw(Canvas c, String name, float cx, float cy, float size, int color) {
        if (name == null) return;
        boolean mirror = name.endsWith("~");
        Icon ic;
        synchronized (CACHE) { ic = build(strip(name)); }
        if (ic == null) return;
        int save = c.save();
        c.translate(cx - size / 2f, cy - size / 2f);
        float s = size / 24f;
        if (mirror) { c.translate(size, 0); c.scale(-s, s); } else c.scale(s, s);
        synchronized (SP) {
            SP.setColor(color); SP.setStrokeWidth(ic.width);
            FP.setColor(color);
            c.drawPath(ic.stroke, SP);
            c.drawPath(ic.fill, FP);
        }
        c.restoreToCount(save);
    }

    private static String strip(String n) { return n.endsWith("~") ? n.substring(0, n.length() - 1) : n; }

    // ------------------------------------------------------------------ builders
    private static Icon cur;
    private static void p(String d) { Svg.parse(d, cur.stroke); }
    private static void f(String d) { Svg.parse(d, cur.fill); }
    private static void circ(double x, double y, double r) { cur.stroke.addCircle((float) x, (float) y, (float) r, Path.Direction.CW); }
    private static void dot(double x, double y, double r) { cur.fill.addCircle((float) x, (float) y, (float) r, Path.Direction.CW); }
    private static void dot(double x, double y) { dot(x, y, 1.15); }
    private static void rr(double x, double y, double w, double h, double r) {
        cur.stroke.addRoundRect(new RectF((float) x, (float) y, (float) (x + w), (float) (y + h)), (float) r, (float) r, Path.Direction.CW);
    }
    private static void frr(double x, double y, double w, double h, double r) {
        cur.fill.addRoundRect(new RectF((float) x, (float) y, (float) (x + w), (float) (y + h)), (float) r, (float) r, Path.Direction.CW);
    }

    private static Icon build(String n) {
        Icon got = CACHE.get(n);
        if (got != null) return got;
        cur = new Icon();
        if (!define(n)) { cur = null; return null; }
        CACHE.put(n, cur);
        return cur;
    }

    private static final String SPEAKER = "M4 9.5H7.5L12 5.5V18.5L7.5 14.5H4Z";
    private static final String STAR4 = "M10 3.5L11.6 8.4L16.5 10L11.6 11.6L10 16.5L8.4 11.6L3.5 10L8.4 8.4Z";

    private static boolean define(String n) {
        switch (n) {
            // ---------------- tools
            case "emoji": case "cat_smileys":
                circ(12, 12, 9); dot(9, 10); dot(15, 10); p("M8.2 14.2Q12 18.2 15.8 14.2"); return true;
            case "clipboard":
                p("M8.5 4.5H6.8A2.3 2.3 0 0 0 4.5 6.8V19.2A2.3 2.3 0 0 0 6.8 21.5H17.2A2.3 2.3 0 0 0 19.5 19.2V6.8A2.3 2.3 0 0 0 17.2 4.5H15.5");
                rr(8.5, 2.5, 7, 4, 1.3); p("M8.5 11.5H15.5"); p("M8.5 15.5H13"); return true;
            case "text_edit":
                p("M4 6H15"); p("M4 10H12"); p("M4 14H8.5");
                p("M15.6 10.9L19.1 14.4L12.2 21.3H8.7V17.8Z"); p("M14 12.5L17.5 16"); return true;
            case "trackpad":
                rr(3.5, 3.5, 17, 17, 3); p("M3.5 15H20.5"); p("M12 15V20.5"); return true;
            case "date_time": case "calendar":
                rr(3.5, 5, 17, 15.5, 2.6); p("M3.5 10H20.5"); p("M8 3V7"); p("M16 3V7");
                dot(8, 13.6, 1); dot(12, 13.6, 1); dot(16, 13.6, 1); dot(8, 17.2, 1); dot(12, 17.2, 1); return true;
            case "calculator":
                rr(5, 2.5, 14, 19, 2.6); rr(8, 5.5, 8, 3.8, 1);
                dot(8.6, 12.8, 1); dot(12, 12.8, 1); dot(15.4, 12.8, 1);
                dot(8.6, 15.8, 1); dot(12, 15.8, 1); dot(15.4, 15.8, 1);
                dot(8.6, 18.6, 1); dot(12, 18.6, 1); dot(15.4, 18.6, 1); return true;
            case "quran":
                p("M12 6.6C10 5.1 7 4.6 3.5 5V18.6C7 18.2 10 18.6 12 20.1C14 18.6 17 18.2 20.5 18.6V5C17 4.6 14 5.1 12 6.6Z");
                p("M12 6.6V20.1"); return true;
            case "translate":
                p("M3.5 5.5H12.5"); p("M8 3.5V5.5"); p("M10.8 5.5C10.3 8.8 7.9 11.6 4.6 13.4"); p("M6.2 8.6C7.2 10.6 9 12.1 11.2 12.9");
                p("M12.5 20.5L16.5 11L20.5 20.5"); p("M14 17H19"); return true;
            case "one_hand":
                rr(4.5, 2.5, 15, 19, 2.8); rr(10.5, 12, 6.5, 6.5, 1.4); p("M8.6 15.2H6.6"); p("M7.7 13.9L6.4 15.2L7.7 16.5"); return true;
            case "voice": case "mic":
                rr(9, 3, 6, 11, 3); p("M6 11A6 6 0 0 0 18 11"); p("M12 17V21"); p("M9 21H15"); return true;
            case "incognito":
                p("M3 11.5H21"); p("M5.6 11.5L7.5 5.7A1.1 1.1 0 0 1 8.8 5L12 6L15.2 5A1.1 1.1 0 0 1 16.5 5.7L18.4 11.5");
                circ(7.5, 16.5, 2.8); circ(16.5, 16.5, 2.8); p("M10.3 16.1Q12 15 13.7 16.1"); return true;
            case "settings": {
                Path g = cur.stroke;
                for (int k = 0; k < 8; k++) {
                    double a = Math.toRadians(k * 45 - 90);
                    double[] ang = {a - Math.toRadians(16), a - Math.toRadians(9), a + Math.toRadians(9), a + Math.toRadians(16)};
                    double[] rad = {7.2, 9.4, 9.4, 7.2};
                    for (int j = 0; j < 4; j++) {
                        float x = (float) (12 + rad[j] * Math.cos(ang[j])), y = (float) (12 + rad[j] * Math.sin(ang[j]));
                        if (k == 0 && j == 0) g.moveTo(x, y); else g.lineTo(x, y);
                    }
                }
                g.close(); circ(12, 12, 3); return true;
            }
            case "hide":
                rr(3, 3.5, 18, 11.5, 2.4); dot(7, 7.6, 0.95f); dot(10.3, 7.6, 0.95f); dot(13.7, 7.6, 0.95f); dot(17, 7.6, 0.95f);
                p("M8 11.4H16"); p("M9 18L12 21L15 18"); return true;
            case "resize":
                p("M14 4H20V10"); p("M20 4L13.5 10.5"); p("M10 20H4V14"); p("M4 20L10.5 13.5"); return true;
            case "media": case "sticker":
                p("M20 12.5V7A3.5 3.5 0 0 0 16.5 3.5H7.5A3.5 3.5 0 0 0 4 7V16.5A3.5 3.5 0 0 0 7.5 20H12.5");
                p("M12.5 20C12.5 15.8 15.8 12.5 20 12.5L12.5 20Z"); dot(9, 9.3); dot(14.3, 9.3); p("M8.6 13.4Q10.6 15.4 12.6 14.4"); return true;
            case "my_stickers":
                p("M20 12.5V7A3.5 3.5 0 0 0 16.5 3.5H7.5A3.5 3.5 0 0 0 4 7V16.5A3.5 3.5 0 0 0 7.5 20H12.5");
                p("M12.5 20C12.5 15.8 15.8 12.5 20 12.5L12.5 20Z");
                p("M10.5 14.4C10.5 14.4 7 12.3 7 9.9A1.9 1.9 0 0 1 10.5 8.9A1.9 1.9 0 0 1 14 9.9C14 12.3 10.5 14.4 10.5 14.4Z"); return true;
            case "athkar": {
                for (int k = 0; k < 11; k++) {
                    double a = Math.toRadians(k * 30 + 120);
                    dot((float) (12 + 6.6 * Math.cos(a)), (float) (9.6 + 6.6 * Math.sin(a)), 1.25f);
                }
                p("M12 16.4V19.5"); p("M10.3 21.4L12 19.5L13.7 21.4"); return true;
            }
            case "secret": case "lock":
                rr(5, 10.5, 14, 10.5, 2.6); p("M8 10.5V7.5A4 4 0 0 1 16 7.5V10.5"); dot(12, 15.2, 1.3f); p("M12 15.5V17.8"); return true;
            case "unlock":
                rr(5, 10.5, 14, 10.5, 2.6); p("M8 10.5V7.5A4 4 0 0 1 15.8 6.3"); dot(12, 15.2, 1.3f); p("M12 15.5V17.8"); return true;
            case "decorate":
                p("M4.5 19.5L14.5 9.5"); p("M13 8L16 11"); p("M18.5 3.5V6.5"); p("M17 5H20"); p("M19.5 11.5V14"); p("M18.25 12.75H20.75");
                p("M9.5 3.5V6"); p("M8.25 4.75H10.75"); return true;
            case "hide_bar":
                rr(3, 3.5, 18, 6, 2.4); p("M12 20.5V13"); p("M8.8 16.2L12 13L15.2 16.2"); return true;
            case "ios_bar":
                rr(3, 3, 18, 11.5, 2.4); p("M7 8.6H17"); circ(6.8, 19.2, 2.4); p("M4.4 19.2H9.2"); p("M6.8 16.8C5.9 18 5.9 20.4 6.8 21.6"); p("M6.8 16.8C7.7 18 7.7 20.4 6.8 21.6");
                rr(16.3, 16.4, 2.4, 3.8, 1.2); p("M15.2 19.4Q17.5 22.2 19.8 19.4"); return true;
            case "bottom_gap":
                rr(3, 3, 18, 10, 2.4); p("M12 15.2V20.2"); p("M10 16.8L12 14.8L14 16.8"); p("M10 18.6L12 20.6L14 18.6"); p("M4 21.4H20"); return true;
            case "top_row":
                rr(3, 3, 18, 18, 3); p("M3 9.4H21"); circ(7.6, 6.2, 1.3f); circ(12, 6.2, 1.3f); circ(16.4, 6.2, 1.3f);
                p("M7 13.5H17"); p("M7 17H14"); return true;
            case "passwords": case "key":
                circ(8, 15.5, 4.2); p("M11 12.5L19.5 4"); p("M16.4 7.1L18.9 9.6"); p("M14.2 9.3L16 11.1"); return true;
            case "split":
                rr(2.5, 6, 8, 12, 2.2); rr(13.5, 6, 8, 12, 2.2); p("M5.2 10H7.8"); p("M16.2 10H18.8"); p("M5.2 14H7.8"); p("M16.2 14H18.8"); return true;
            case "floating":
                rr(4, 6.5, 16, 11, 2.4); p("M10 4H14"); p("M7.5 20.5H16.5"); p("M7.5 10.5H16.5"); p("M7.5 13.8H13"); return true;
            case "paste":
                p("M8.5 4.5H6.8A2.3 2.3 0 0 0 4.5 6.8V19.2A2.3 2.3 0 0 0 6.8 21.5H17.2A2.3 2.3 0 0 0 19.5 19.2V6.8A2.3 2.3 0 0 0 17.2 4.5H15.5");
                rr(8.5, 2.5, 7, 4, 1.3); p("M12 10V17"); p("M9 14L12 17L15 14"); return true;
            case "mute":
                p(SPEAKER); p("M16 9.5L21 14.5"); p("M21 9.5L16 14.5"); return true;
            case "quick_row":
                rr(3, 3.5, 18, 6.5, 2.4); f("M13.6 11.5L9.2 17.6H12.4L11.2 22L15.6 15.9H12.4Z"); return true;
            case "languages": case "globe":
                circ(12, 12, 9); p("M3 12H21"); p("M12 3C9.1 6 9.1 18 12 21"); p("M12 3C14.9 6 14.9 18 12 21"); return true;
            case "themes": case "palette":
                p("M12 3A9 9 0 0 0 12 21C13.4 21 14.1 20 13.7 18.8C13.2 17.5 14 16.5 15.3 16.5H17A4 4 0 0 0 21 12.5C21 7.3 17 3 12 3Z");
                dot(7.6, 11.6, 1.25f); dot(9.4, 7.6, 1.25f); dot(14.4, 7.2, 1.25f); dot(17.4, 10.6, 1.25f); return true;
            case "ai": case "sparkle":
                p(STAR4); p("M17.5 13L18.3 15.2L20.5 16L18.3 16.8L17.5 19L16.7 16.8L14.5 16L16.7 15.2Z"); p("M17.5 3.5V6.5"); p("M16 5H19"); return true;
            case "read_aloud":
                p(SPEAKER); p("M15.5 9A4.2 4.2 0 0 1 15.5 15"); p("M18 6.5A7.8 7.8 0 0 1 18 17.5"); return true;
            case "scan_text": case "scan":
                p("M3.5 8V5.7A2.2 2.2 0 0 1 5.7 3.5H8"); p("M16 3.5H18.3A2.2 2.2 0 0 1 20.5 5.7V8"); p("M20.5 16V18.3A2.2 2.2 0 0 1 18.3 20.5H16");
                p("M8 20.5H5.7A2.2 2.2 0 0 1 3.5 18.3V16"); p("M8 9.5H16"); p("M8 12.5H16"); p("M8 15.5H13"); return true;
            case "reply_templates":
                p("M4 6A2.5 2.5 0 0 1 6.5 3.5H17.5A2.5 2.5 0 0 1 20 6V14A2.5 2.5 0 0 1 17.5 16.5H10.5L5.8 20.4V16.5A2.5 2.5 0 0 1 4 14Z");
                p("M8 8H16"); p("M8 11.8H13"); return true;
            case "app_profile": case "keyboard":
                rr(2.5, 5.5, 19, 13, 2.6);
                dot(6.4, 9.4, 0.95f); dot(9.8, 9.4, 0.95f); dot(13.2, 9.4, 0.95f); dot(16.6, 9.4, 0.95f);
                dot(6.4, 12.4, 0.95f); dot(9.8, 12.4, 0.95f); dot(13.2, 12.4, 0.95f); dot(16.6, 12.4, 0.95f);
                p("M8.5 15.4H15.5"); return true;
            case "clipboard_folders": case "folder":
                p("M3 7.2A2.2 2.2 0 0 1 5.2 5H9.4L11.4 7.2H18.8A2.2 2.2 0 0 1 21 9.4V17.3A2.2 2.2 0 0 1 18.8 19.5H5.2A2.2 2.2 0 0 1 3 17.3Z"); return true;
            case "replace_text":
                circ(10.5, 10.5, 6.5); p("M15.3 15.3L20.5 20.5"); p("M8 9.5H13"); p("M11.5 8L13 9.5L11.5 11"); p("M13 11.8H8"); p("M9.5 10.3L8 11.8L9.5 13.3"); return true;
            case "search":
                circ(10.5, 10.5, 6.5); p("M15.3 15.3L20.5 20.5"); return true;
            case "handwriting": case "edit":
                p("M15.6 4.4L19.6 8.4L8.8 19.2L4 20L4.8 15.2Z"); p("M13.6 6.4L17.6 10.4"); return true;
            case "more":
                dot(6, 12, 1.6f); dot(12, 12, 1.6f); dot(18, 12, 1.6f); return true;
            case "apps":
                rr(4, 4, 6.5, 6.5, 1.8); rr(13.5, 4, 6.5, 6.5, 1.8); rr(4, 13.5, 6.5, 6.5, 1.8); rr(13.5, 13.5, 6.5, 6.5, 1.8); return true;

            // ---------------- editing
            case "copy":
                rr(8.5, 8.5, 12, 12, 2.2); p("M15.5 8.5V5.7A2.2 2.2 0 0 0 13.3 3.5H5.7A2.2 2.2 0 0 0 3.5 5.7V13.3A2.2 2.2 0 0 0 5.7 15.5H8.5"); return true;
            case "cut":
                circ(6.5, 17.5, 3); circ(17.5, 17.5, 3); p("M8.6 15.4L18 4"); p("M15.4 15.4L6 4"); return true;
            case "undo":
                p("M9 14L4 9L9 4"); p("M4 9H14.5A5.5 5.5 0 0 1 14.5 20H11"); return true;
            case "redo":
                p("M15 14L20 9L15 4"); p("M20 9H9.5A5.5 5.5 0 0 0 9.5 20H13"); return true;
            case "up": p("M6 15L12 9L18 15"); return true;
            case "down": p("M6 9L12 15L18 9"); return true;
            case "left": p("M15 6L9 12L15 18"); return true;
            case "right": p("M9 6L15 12L9 18"); return true;
            case "to_start": p("M17 6L11 12L17 18"); p("M7 6V18"); return true;
            case "to_end": p("M7 6L13 12L7 18"); p("M17 6V18"); return true;
            case "select":
                p("M9 4H15"); p("M9 20H15"); p("M12 4V20"); return true;
            case "select_all":
                p("M3.5 7.5V5.5A2 2 0 0 1 5.5 3.5H7.5"); p("M16.5 3.5H18.5A2 2 0 0 1 20.5 5.5V7.5"); p("M20.5 16.5V18.5A2 2 0 0 1 18.5 20.5H16.5");
                p("M7.5 20.5H5.5A2 2 0 0 1 3.5 18.5V16.5"); p("M11 3.5H13"); p("M11 20.5H13"); p("M3.5 11V13"); p("M20.5 11V13");
                frr(7.5, 7.5, 9, 9, 1.5); return true;
            case "select_word":
                p("M4.5 7V17"); p("M19.5 7V17"); p("M8 12H16"); p("M4.5 7H6.5"); p("M4.5 17H6.5"); p("M19.5 7H17.5"); p("M19.5 17H17.5"); return true;
            case "copy_word":
                rr(8.5, 8.5, 12, 12, 2.2); p("M15.5 8.5V5.7A2.2 2.2 0 0 0 13.3 3.5H5.7A2.2 2.2 0 0 0 3.5 5.7V13.3A2.2 2.2 0 0 0 5.7 15.5H8.5");
                p("M11.5 14.5H17.5"); return true;
            case "cut_word":
                circ(6.5, 17.5, 3); circ(17.5, 17.5, 3); p("M8.6 15.4L18 4"); p("M15.4 15.4L6 4"); return true;
            case "copy_all":
                rr(8.5, 8.5, 12, 12, 2.2); p("M15.5 8.5V5.7A2.2 2.2 0 0 0 13.3 3.5H5.7A2.2 2.2 0 0 0 3.5 5.7V13.3A2.2 2.2 0 0 0 5.7 15.5H8.5");
                p("M11.5 12.5H17.5"); p("M11.5 16.5H17.5"); return true;
            case "delete_all": case "trash":
                p("M4 6.5H20"); p("M9.5 6.5V4.5H14.5V6.5"); p("M6 6.5L7 19.8A1.7 1.7 0 0 0 8.7 21.5H15.3A1.7 1.7 0 0 0 17 19.8L18 6.5"); p("M10 10.5V17"); p("M14 10.5V17"); return true;
            case "backspace":
                p("M8.6 5H19A2 2 0 0 1 21 7V17A2 2 0 0 1 19 19H8.6L3 12Z"); p("M11.5 9.5L16.5 14.5"); p("M16.5 9.5L11.5 14.5"); return true;
            case "enter":
                p("M19.5 5V11.5A2.5 2.5 0 0 1 17 14H5"); p("M9 10L5 14L9 18"); return true;
            case "insert":
                p("M12 3.5V14"); p("M8 10L12 14L16 10"); p("M4.5 15.5V18.5A2 2 0 0 0 6.5 20.5H17.5A2 2 0 0 0 19.5 18.5V15.5"); return true;

            // ---------------- UI
            case "close": p("M6 6L18 18"); p("M18 6L6 18"); return true;
            case "check": p("M5 12.5L10 17.5L19 7"); return true;
            case "plus": p("M12 5V19"); p("M5 12H19"); return true;
            case "pin":
                p("M9 3.5H15"); p("M10 3.5V9.8L7 13.5H17L14 9.8V3.5"); p("M12 13.5V20.5"); return true;
            case "pin_off":
                p("M9 3.5H15"); p("M10 3.5V9.8L7 13.5H17L14 9.8V3.5"); p("M12 13.5V20.5"); p("M4 4L20 20"); return true;
            case "sort":
                p("M7.5 4V20"); p("M4.5 7L7.5 4L10.5 7"); p("M16.5 20V4"); p("M13.5 17L16.5 20L19.5 17"); return true;
            case "list":
                p("M9 6.5H20"); p("M9 12H20"); p("M9 17.5H20"); dot(5, 6.5); dot(5, 12); dot(5, 17.5); return true;
            case "drag": // ≡ handle for reordering pinned clips
                p("M5 8H19"); p("M5 12H19"); p("M5 16H19"); return true;
            case "grid":
                rr(4, 4, 7, 7, 1.8); rr(13, 4, 7, 7, 1.8); rr(4, 13, 7, 7, 1.8); rr(13, 13, 7, 7, 1.8); return true;
            case "shuffle":
                p("M4 7H7.5C12 7 12 17 16.5 17H20"); p("M4 17H7.5C9.2 17 10.3 15.7 11.2 14.1"); p("M12.8 9.9C13.7 8.3 14.8 7 16.5 7H20");
                p("M17.5 4.5L20 7L17.5 9.5"); p("M17.5 14.5L20 17L17.5 19.5"); return true;
            case "ordered":
                p("M10 6.5H20"); p("M10 12H20"); p("M10 17.5H20"); p("M4.5 5.5L5.8 4.6V9"); p("M4.4 13.3C4.6 12.2 6.6 12.1 6.6 13.3C6.6 14.3 4.4 15.6 4.4 16.4H6.8"); return true;
            case "phone":
                p("M5.2 3.8H8.4L10 8.3L8 9.8C9 12.4 11.6 15 14.2 16L15.7 14L20.2 15.6V18.8A1.6 1.6 0 0 1 18.6 20.4C10.4 20 4 13.6 3.6 5.4A1.6 1.6 0 0 1 5.2 3.8Z"); return true;
            case "chat":
                p("M12 3.5A8.5 8.5 0 0 0 4.7 16.3L3.6 20.4L7.8 19.3A8.5 8.5 0 1 0 12 3.5Z"); return true;
            case "link":
                p("M10 14A4.2 4.2 0 0 0 15.9 14L18.6 11.3A4.2 4.2 0 0 0 12.7 5.4L11.4 6.7"); p("M14 10A4.2 4.2 0 0 0 8.1 10L5.4 12.7A4.2 4.2 0 0 0 11.3 18.6L12.6 17.3"); return true;
            case "clean_link":
                p("M9 15A4.2 4.2 0 0 0 14.9 15L17.6 12.3A4.2 4.2 0 0 0 11.7 6.4L10.4 7.7"); p("M13 11A4.2 4.2 0 0 0 7.1 11L4.4 13.7A4.2 4.2 0 0 0 10.3 19.6L11.6 18.3");
                p("M19 2.5L19.6 4.4L21.5 5L19.6 5.6L19 7.5L18.4 5.6L16.5 5L18.4 4.4Z"); return true;
            case "mail":
                rr(3, 5, 18, 14, 2.4); p("M3.6 6.6L12 13L20.4 6.6"); return true;
            case "map":
                p("M12 21C12 21 5 14.6 5 9.6A7 7 0 0 1 19 9.6C19 14.6 12 21 12 21Z"); circ(12, 9.6, 2.5); return true;
            case "hash":
                p("M9.5 4L7.5 20"); p("M16.5 4L14.5 20"); p("M4.5 9H20"); p("M4 15H19.5"); return true;
            case "open":
                p("M13.5 4.5H19.5V10.5"); p("M19.5 4.5L11 13"); p("M17 13.5V18A2 2 0 0 1 15 20H6A2 2 0 0 1 4 18V9A2 2 0 0 1 6 7H10.5"); return true;
            case "eye":
                p("M2.5 12C4.5 7.8 8 5.5 12 5.5C16 5.5 19.5 7.8 21.5 12C19.5 16.2 16 18.5 12 18.5C8 18.5 4.5 16.2 2.5 12Z"); circ(12, 12, 3); return true;
            case "eye_off":
                p("M2.5 12C4.5 7.8 8 5.5 12 5.5C16 5.5 19.5 7.8 21.5 12C19.5 16.2 16 18.5 12 18.5C8 18.5 4.5 16.2 2.5 12Z"); circ(12, 12, 3); p("M4 4L20 20"); return true;
            case "refresh":
                p("M19.5 12A7.5 7.5 0 1 1 17.3 6.7"); p("M19.5 4V8.5H15"); return true;
            case "back": p("M15 5L8 12L15 19"); return true;
            case "chevron_down": p("M7 10L12 15L17 10"); return true;
            case "star": case "cat_mine":
                p("M12 3.5L14.6 8.9L20.5 9.6L16.1 13.7L17.3 19.5L12 16.6L6.7 19.5L7.9 13.7L3.5 9.6L9.4 8.9Z"); return true;
            case "repeat":
                p("M17 2.5L20.5 6L17 9.5"); p("M3.5 11.5V10A4 4 0 0 1 7.5 6H20.5"); p("M7 21.5L3.5 18L7 14.5"); p("M20.5 12.5V14A4 4 0 0 1 16.5 18H3.5"); return true;
            case "user": case "cat_people":
                circ(12, 8, 4); p("M4.5 20.5A7.5 7.5 0 0 1 19.5 20.5"); return true;
            case "cat_recent": case "clock":
                circ(12, 12, 9); p("M12 7V12L15.5 14.2"); return true;
            case "cat_hearts": case "heart":
                p("M12 20.3C12 20.3 3.5 15.2 3.5 9.2A4.6 4.6 0 0 1 12 6.6A4.6 4.6 0 0 1 20.5 9.2C20.5 15.2 12 20.3 12 20.3Z"); return true;
            case "cat_nature":
                p("M5 19C5 10.5 10 5.2 20 4C19.4 14 14.4 19 5 19Z"); p("M5 19L13.2 10.8"); return true;
            case "cat_food":
                p("M12 7.6C9 5.6 4.5 7 4.5 12C4.5 17 8 20.5 10 20.5C11 20.5 11.3 20 12 20C12.7 20 13 20.5 14 20.5C16 20.5 19.5 17 19.5 12C19.5 7 15 5.6 12 7.6Z");
                p("M12 7.6C12 5.6 13 4 15 3.5"); return true;
            case "cat_activities":
                circ(12, 12, 9); p("M3 12H21"); p("M12 3V21"); p("M5.6 5.6C8.4 8.5 8.4 15.5 5.6 18.4"); p("M18.4 5.6C15.6 8.5 15.6 15.5 18.4 18.4"); return true;
            case "cat_travel":
                p("M4 15.5V12.5L6 7.6A2 2 0 0 1 7.9 6.2H16.1A2 2 0 0 1 18 7.6L20 12.5V15.5A1 1 0 0 1 19 16.5H5A1 1 0 0 1 4 15.5Z");
                p("M4 12.5H20"); p("M6.6 16.5V18.6"); p("M17.4 16.5V18.6"); dot(7.6, 14.3, 1); dot(16.4, 14.3, 1); return true;
            case "cat_objects":
                p("M9 18H15"); p("M10 21H14"); p("M9 15.6C7.2 14.3 6 12.3 6 10A6 6 0 0 1 18 10C18 12.3 16.8 14.3 15 15.6V18H9Z"); return true;
            case "cat_symbols":
                circ(7, 7, 2.6f); circ(17, 17, 2.6f); p("M18.5 5.5L5.5 18.5"); return true;
            case "cat_flags":
                p("M5.5 21V4"); p("M5.5 4.5H17.5L15.3 8.5L17.5 12.5H5.5"); return true;
            default: return false;
        }
    }

    /** Minimal SVG path parser (M L H V C Q A Z, absolute and relative). */
    static final class Svg {
        private final String s; private int i; private float cx, cy, sx, sy;
        private Svg(String s) { this.s = s; }

        static void parse(String d, Path out) { new Svg(d).run(out); }

        private void run(Path p) {
            char cmd = 'M';
            while (true) {
                skip();
                if (i >= s.length()) break;
                char ch = s.charAt(i);
                if (Character.isLetter(ch)) { cmd = ch; i++; }
                boolean rel = Character.isLowerCase(cmd);
                float ox = rel ? cx : 0, oy = rel ? cy : 0;
                switch (Character.toUpperCase(cmd)) {
                    case 'M': cx = ox + num(); cy = oy + num(); p.moveTo(cx, cy); sx = cx; sy = cy; cmd = rel ? 'l' : 'L'; break;
                    case 'L': cx = ox + num(); cy = oy + num(); p.lineTo(cx, cy); break;
                    case 'H': cx = ox + num(); p.lineTo(cx, cy); break;
                    case 'V': cy = (rel ? cy : 0) + num(); p.lineTo(cx, cy); break;
                    case 'C': {
                        float x1 = ox + num(), y1 = oy + num(), x2 = ox + num(), y2 = oy + num(), x = ox + num(), y = oy + num();
                        p.cubicTo(x1, y1, x2, y2, x, y); cx = x; cy = y; break;
                    }
                    case 'Q': {
                        float x1 = ox + num(), y1 = oy + num(), x = ox + num(), y = oy + num();
                        p.quadTo(x1, y1, x, y); cx = x; cy = y; break;
                    }
                    case 'A': {
                        float rx = num(), ry = num(), rot = num(); boolean large = num() != 0, sweep = num() != 0;
                        float x = ox + num(), y = oy + num();
                        arc(p, cx, cy, x, y, rx, ry, rot, large, sweep); cx = x; cy = y; break;
                    }
                    case 'Z': p.close(); cx = sx; cy = sy; break;
                    default: return;
                }
            }
        }

        private void skip() { while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == ',')) i++; }

        private float num() {
            skip();
            int st = i;
            if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
            boolean dot = false;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (Character.isDigit(c)) i++;
                else if (c == '.' && !dot) { dot = true; i++; }
                else break;
            }
            return Float.parseFloat(s.substring(st, i));
        }

        /** Endpoint-to-centre conversion (SVG implementation notes F.6.5), rotation ignored when 0. */
        private static void arc(Path p, float x1, float y1, float x2, float y2, float rx, float ry, float rotDeg, boolean large, boolean sweep) {
            if (rx == 0 || ry == 0) { p.lineTo(x2, y2); return; }
            double phi = Math.toRadians(rotDeg), cos = Math.cos(phi), sin = Math.sin(phi);
            double dx = (x1 - x2) / 2.0, dy = (y1 - y2) / 2.0;
            double x1p = cos * dx + sin * dy, y1p = -sin * dx + cos * dy;
            double rxs = rx * rx, rys = ry * ry, x1ps = x1p * x1p, y1ps = y1p * y1p;
            double lam = x1ps / rxs + y1ps / rys;
            if (lam > 1) { double sq = Math.sqrt(lam); rx *= sq; ry *= sq; rxs = rx * rx; rys = ry * ry; }
            double num = rxs * rys - rxs * y1ps - rys * x1ps, den = rxs * y1ps + rys * x1ps;
            double co = Math.sqrt(Math.max(0, num / den)) * (large == sweep ? -1 : 1);
            double cxp = co * rx * y1p / ry, cyp = -co * ry * x1p / rx;
            double ccx = cos * cxp - sin * cyp + (x1 + x2) / 2.0, ccy = sin * cxp + cos * cyp + (y1 + y2) / 2.0;
            double th1 = ang(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry);
            double dth = ang((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry);
            if (!sweep && dth > 0) dth -= 2 * Math.PI; else if (sweep && dth < 0) dth += 2 * Math.PI;
            RectF oval = new RectF((float) (ccx - rx), (float) (ccy - ry), (float) (ccx + rx), (float) (ccy + ry));
            p.arcTo(oval, (float) Math.toDegrees(th1), (float) Math.toDegrees(dth), false);
        }

        private static double ang(double ux, double uy, double vx, double vy) {
            double a = Math.atan2(uy, ux), b = Math.atan2(vy, vx), d = b - a;
            while (d > Math.PI) d -= 2 * Math.PI;
            while (d < -Math.PI) d += 2 * Math.PI;
            return d;
        }
    }
}
