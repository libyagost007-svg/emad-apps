package ly.emad.midad.core;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.HashMap;
import java.util.Map;

/** Our own line icons for the companion app, drawn with Path (24-unit grid). Owner: app.
 *  Names used by everyone: back, chevron, search, settings, palette, brush, keyboard, globe, language, text, font, emoji, sticker,
 *  clipboard, password, lock, key, translate, mic, ai, sparkle, gesture, vibrate, sound, bell, calendar, clock, calculator, quran,
 *  athkar, decorate, shortcut, dictionary, backup, sync, cloud, bank, phone, external_keyboard, info, star, share, mail, whatsapp,
 *  telegram, x, instagram, youtube, tiktok, web, heart, trash, copy, paste, edit, plus, check, close, undo, redo, image, camera,
 *  scan, hand, move, resize, eye, eye_off, folder, pin, download, upload, user, request, code, motion, layout, theme, home.
 *  Extra names: more, minus, arrow_up, arrow_down, grid, bug, idea, shield, refresh, file, star_outline, drag, list, moon, sun.
 *  Unknown names draw "info". */
public final class AppIcons {
    private AppIcons() { }

    /** Icon = paths; a part that starts with '!' is filled instead of stroked. Parts are separated by '|'. */
    private static final Map<String, String> SRC = new HashMap<>();
    private static final Map<String, Path[]> CACHE = new HashMap<>();
    private static final Map<String, boolean[]> FILLED = new HashMap<>();
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Matrix M = new Matrix();
    private static final Path TMP = new Path();
    private static final String DOT = "a1 1 0 1 1-2 0a1 1 0 1 1 2 0";

    private static void d(String name, String src) { SRC.put(name, src); }

    static {
        d("back", "M19.5 12H5|M11 5.5L4.5 12l6.5 6.5");
        d("chevron", "M9.5 5.5l6.5 6.5-6.5 6.5");
        d("search", "M17.5 11a6.5 6.5 0 1 1-13 0a6.5 6.5 0 1 1 13 0|M16 16l4.5 4.5");
        d("settings", "GEAR|M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0");
        d("palette", "M12 3.5a8.5 8.5 0 0 0 0 17c1.4 0 2-0.9 2-1.9 0-1.3-1.1-1.7-1.1-2.9 0-1.1 0.9-1.9 2-1.9h1.9c2.1 0 3.7-1.6 3.7-3.7C20.5 6.6 16.7 3.5 12 3.5z"
                + "|!M8.2 9.3" + DOT + "|!M11.8 7.1" + DOT + "|!M16.1 8.3" + DOT + "|!M7.9 13.6" + DOT);
        d("brush", "M19.5 4.5c-2.5 1.2-7 5.4-8.8 8.2l1.6 1.6c2.8-1.8 7-6.3 8.2-8.8z|M10.7 12.7c-2.4 0-3.7 1.6-3.7 3.5 0 1.6-1 2.4-2.5 2.8 1.2 1 2.6 1.5 4.1 1.5 2.6 0 4-1.7 4-4.1");
        d("keyboard", "M5 6h14a2.5 2.5 0 0 1 2.5 2.5v7A2.5 2.5 0 0 1 19 18H5a2.5 2.5 0 0 1-2.5-2.5v-7A2.5 2.5 0 0 1 5 6z|M8.5 14.5h7"
                + "|!M7 9.8" + DOT + "|!M10.3 9.8" + DOT + "|!M13.6 9.8" + DOT + "|!M16.9 9.8" + DOT + "|!M20.2 9.8" + DOT);
        d("globe", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0|M3.5 12h17|M12 3c2.4 2.4 3.6 5.4 3.6 9s-1.2 6.6-3.6 9|M12 3c-2.4 2.4-3.6 5.4-3.6 9s1.2 6.6 3.6 9");
        d("language", "M3.5 5.5h9|M8 3.5v2|M10.5 5.5c-0.6 3.6-3 6.6-6.5 8.3|M6 9c1 1.9 2.7 3.5 4.9 4.6|M12.5 20.5l4-9.5 4 9.5|M13.8 17.5h5.4");
        d("text", "M5 6.5V5h14v1.5|M12 5v14|M9 19h6");
        d("font", "M3 19l5-13 5 13|M4.8 14.5h6.4|M20.5 12.5v6.5|M20.5 15.7a2.9 2.9 0 1 1-5.8 0a2.9 2.9 0 1 1 5.8 0");
        d("emoji", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0|M8 14.2c1 1.4 2.4 2.1 4 2.1s3-0.7 4-2.1|!M10 9.6" + DOT + "|!M16.2 9.6" + DOT);
        d("sticker", "M20.5 13V7a3.5 3.5 0 0 0-3.5-3.5H7A3.5 3.5 0 0 0 3.5 7v10A3.5 3.5 0 0 0 7 20.5h6z|M13 20.5V17a4 4 0 0 1 4-4h3.5|M8.5 10.5c0.8 1 2 1.5 3.5 1.5");
        d("clipboard", "M8.5 5H7a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-1.5|M9.5 3h5a1 1 0 0 1 1 1v1.5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z|M8.5 12h7|M8.5 16h4.5");
        d("password", "M5 7h14a2.5 2.5 0 0 1 2.5 2.5v5A2.5 2.5 0 0 1 19 17H5a2.5 2.5 0 0 1-2.5-2.5v-5A2.5 2.5 0 0 1 5 7z|M7 10.5v3|M5.7 11.2l2.6 1.6|M8.3 11.2l-2.6 1.6|M12 10.5v3|M10.7 11.2l2.6 1.6|M13.3 11.2l-2.6 1.6|M16 13.5h2.5");
        d("lock", "M6.5 10.5h11a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2h-11a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z|M8 10.5V8a4 4 0 0 1 8 0v2.5|M12 14.5v2");
        d("key", "M11 8.5a4.5 4.5 0 1 1-9 0a4.5 4.5 0 1 1 9 0|M10.2 11l9.8 9.8|M16.5 17.3l2-2|M14 14.8l1.8-1.8");
        d("translate", "M3 5h8|M7 3v2|M9.6 5C9 8.4 6.8 11 3.5 12.5|M5 8c0.9 1.7 2.4 3.1 4.4 4.1|M12 21l4.25-9.5L20.5 21|M13.4 18h5.7|M14 3.5h3.5a3 3 0 0 1 3 3V8|M19 6.5l1.5 1.5 1.5-1.5");
        d("mic", "M12 3a3 3 0 0 1 3 3v5.5a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3z|M5.5 11a6.5 6.5 0 0 0 13 0|M12 17.5V21|M9 21h6");
        d("ai", "M10 3.5c0.7 3.9 2.6 5.8 6.5 6.5-3.9 0.7-5.8 2.6-6.5 6.5-0.7-3.9-2.6-5.8-6.5-6.5 3.9-0.7 5.8-2.6 6.5-6.5z|M18 14c0.4 2 1.3 2.9 3.3 3.3-2 0.4-2.9 1.3-3.3 3.3-0.4-2-1.3-2.9-3.3-3.3 2-0.4 2.9-1.3 3.3-3.3z");
        d("sparkle", "M12 2.5c0.9 4.9 3.6 7.6 8.5 8.5-4.9 0.9-7.6 3.6-8.5 8.5-0.9-4.9-3.6-7.6-8.5-8.5 4.9-0.9 7.6-3.6 8.5-8.5z|M19 17.5v4|M17 19.5h4");
        d("gesture", "M3.5 16c2-6 4-9 5.5-9 2.5 0-1 10 1.8 10 2 0 3.5-7 5.6-7 1.6 0 0.6 4.5 2.1 4.5 0.8 0 1.5-0.7 2-1.5");
        d("vibrate", "M9 4h6a1.5 1.5 0 0 1 1.5 1.5v13A1.5 1.5 0 0 1 15 20H9a1.5 1.5 0 0 1-1.5-1.5v-13A1.5 1.5 0 0 1 9 4z|M4.5 8.5v7|M2 10.5v3|M19.5 8.5v7|M22 10.5v3");
        d("sound", "M4 9.5h3.2L12 5.5v13l-4.8-4H4a1 1 0 0 1-1-1v-3a1 1 0 0 1 1-1z|M15.5 9a4 4 0 0 1 0 6|M18 6.5a7.5 7.5 0 0 1 0 11");
        d("bell", "M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15z|M10 20.5a2.2 2.2 0 0 0 4 0");
        d("calendar", "M5.5 5h13a2 2 0 0 1 2 2v11.5a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z|M3.5 10h17|M8 3v4|M16 3v4|!M9 14" + DOT + "|!M13 14" + DOT + "|!M9 17.3" + DOT);
        d("clock", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0|M12 7v5l3.2 2");
        d("calculator", "M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z|M8 6.5h8v3H8z"
                + "|!M9.2 13" + DOT + "|!M13 13" + DOT + "|!M16.8 13" + DOT + "|!M9.2 17" + DOT + "|!M13 17" + DOT + "|!M16.8 17" + DOT);
        d("quran", "M12 6.5C10 5 7 4.5 3 5v13c4-0.5 7 0 9 1.5 2-1.5 5-2 9-1.5V5c-4-0.5-7 0-9 1.5z|M12 6.5V19.5|M15 9.5c1.2-0.4 2.4-0.5 3.5-0.4|M15 12.5c1.2-0.4 2.4-0.5 3.5-0.4");
        d("athkar", "BEADS");
        d("decorate", "M4 20L14.5 9.5|M13 8l3 3|M17.5 3l0.6 1.9 1.9 0.6-1.9 0.6-0.6 1.9-0.6-1.9-1.9-0.6 1.9-0.6z|M20 11l0.4 1.1 1.1 0.4-1.1 0.4-0.4 1.1-0.4-1.1-1.1-0.4 1.1-0.4z|M9.5 3.5l0.4 1.1 1.1 0.4-1.1 0.4-0.4 1.1-0.4-1.1-1.1-0.4 1.1-0.4z");
        d("shortcut", "M13 3L5.5 13.5H12L11 21l7.5-10.5H12z");
        d("dictionary", "M5 4.5A1.5 1.5 0 0 1 6.5 3H19v15H6.5A1.5 1.5 0 0 0 5 19.5z|M5 19.5A1.5 1.5 0 0 0 6.5 21H19v-3|M9 13l2.5-6.5L14 13|M9.8 11h3.4");
        d("backup", "M4 7.5h16v11a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z|M3 4h18v3.5H3z|M12 17.5v-6|M9.5 14l2.5-2.5 2.5 2.5");
        d("sync", "M19.5 9A8 8 0 0 0 5 7.5|M5 3.5v4h4|M4.5 15A8 8 0 0 0 19 16.5|M19 20.5v-4h-4");
        d("cloud", "M7 19a4.5 4.5 0 0 1-0.6-9A6 6 0 0 1 18 9.6 4.7 4.7 0 0 1 17.5 19z");
        d("bank", "M3 9.5L12 4l9 5.5z|M5 10v7.5|M9.7 10v7.5|M14.3 10v7.5|M19 10v7.5|M3 20.5h18|M4 17.5h16");
        d("phone", "M8 2.5h8a2 2 0 0 1 2 2v15a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2v-15a2 2 0 0 1 2-2z|M10.5 18.5h3");
        d("external_keyboard", "M4 10h16a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z|M7.5 17h9|M12 10V7.5c0-1.5 1-2.5 2.5-2.5h0.5c1.5 0 2.5-1 2.5-2.5"
                + "|!M6.4 13.4" + DOT + "|!M10.1 13.4" + DOT + "|!M13.8 13.4" + DOT + "|!M17.5 13.4" + DOT);
        d("info", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0|M12 11v5.5|!M13.1 7.8a1.1 1.1 0 1 1-2.2 0a1.1 1.1 0 1 1 2.2 0");
        d("star", "!M12 2.8l2.75 5.8 6.35 0.8-4.65 4.4 1.2 6.3L12 17l-5.65 3.1 1.2-6.3L2.9 9.4l6.35-0.8z");
        d("star_outline", "M12 3.3l2.6 5.4 5.9 0.8-4.3 4.1 1.1 5.8L12 16.6l-5.3 2.8 1.1-5.8-4.3-4.1 5.9-0.8z");
        d("share", "M19 7a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0|M10 12a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0|M19 17a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0|M9.7 10.8l4.6-2.6|M9.7 13.2l4.6 2.6");
        d("mail", "M4.5 5.5h15a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-15a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z|M3 7l9 6.5L21 7");
        d("whatsapp", "M4 20l1.2-4A8.5 8.5 0 1 1 8.5 19z|M9 8.5c0 3.5 3 6.5 6.5 6.5l1-1.7-2-1-1 1c-1-0.5-2-1.5-2.6-2.6l1-1-1-2z");
        d("telegram", "M21 4L2.8 11.2l6 2.2L18 7l-7 8.5 6.5 4.5z|M8.8 13.4v5.6l3-3");
        d("x", "M4.5 4h4.3l10.7 16h-4.3z|M19.5 4l-6.2 7|M10.7 13l-6.2 7");
        d("instagram", "M7.5 3h9A4.5 4.5 0 0 1 21 7.5v9a4.5 4.5 0 0 1-4.5 4.5h-9A4.5 4.5 0 0 1 3 16.5v-9A4.5 4.5 0 0 1 7.5 3z|M16 12a4 4 0 1 1-8 0a4 4 0 1 1 8 0|!M18.2 6.8" + DOT);
        d("youtube", "M6 5.5h12a3.5 3.5 0 0 1 3.5 3.5v6a3.5 3.5 0 0 1-3.5 3.5H6A3.5 3.5 0 0 1 2.5 15V9A3.5 3.5 0 0 1 6 5.5z|!M10 9v6l5.2-3z");
        d("tiktok", "M13 3v12.5a3.5 3.5 0 1 1-3.5-3.5|M13 3c0.5 2.8 2.4 4.6 5.5 4.8");
        d("web", "M10 14a4 4 0 0 0 5.7 0l3.5-3.5a4 4 0 0 0-5.7-5.7l-1 1|M14 10a4 4 0 0 0-5.7 0l-3.5 3.5a4 4 0 0 0 5.7 5.7l1-1");
        d("heart", "M12 20s-8-4.7-8-10.5A4.5 4.5 0 0 1 12 6.8a4.5 4.5 0 0 1 8 2.7C20 15.3 12 20 12 20z");
        d("trash", "M4 6.5h16|M9.5 6.5V4.5a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v2|M6 6.5l0.9 12.6a2 2 0 0 0 2 1.9h6.2a2 2 0 0 0 2-1.9L18 6.5|M10 10.5v6|M14 10.5v6");
        d("copy", "M9.5 8.5h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z|M16.5 8.5v-3a2 2 0 0 0-2-2h-9a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h2");
        d("paste", "M15.5 5H17a2 2 0 0 1 2 2v3|M8.5 5H7a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h4|M9.5 3h5a1 1 0 0 1 1 1v1.5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z|M13.5 12h6a1.5 1.5 0 0 1 1.5 1.5v6a1.5 1.5 0 0 1-1.5 1.5h-6a1.5 1.5 0 0 1-1.5-1.5v-6a1.5 1.5 0 0 1 1.5-1.5z");
        d("edit", "M4 20l0.8-4L15.5 5.3a2 2 0 0 1 2.8 0l0.4 0.4a2 2 0 0 1 0 2.8L8 19.2z|M13.5 7.3l3.2 3.2|M13 20h7");
        d("plus", "M12 5v14|M5 12h14");
        d("minus", "M5 12h14");
        d("check", "M4.5 12.5l5 5 10-11");
        d("close", "M6 6l12 12|M18 6L6 18");
        d("undo", "M9 14L4.5 9.5 9 5|M4.5 9.5H15a5 5 0 0 1 0 10h-3");
        d("redo", "M15 14l4.5-4.5L15 5|M19.5 9.5H9a5 5 0 0 0 0 10h3");
        d("image", "M5.5 4h13a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z|M3.5 16.5l4.8-4.8a1.5 1.5 0 0 1 2.1 0l5.6 5.6|M14 15l1.7-1.7a1.5 1.5 0 0 1 2.1 0l2.7 2.7|M16.8 8.6a1.6 1.6 0 1 1-3.2 0a1.6 1.6 0 1 1 3.2 0");
        d("camera", "M4.5 7.5h3l1.6-2.5h5.8l1.6 2.5h3a2 2 0 0 1 2 2v8.5a2 2 0 0 1-2 2h-15a2 2 0 0 1-2-2V9.5a2 2 0 0 1 2-2z|M15.8 13.3a3.8 3.8 0 1 1-7.6 0a3.8 3.8 0 1 1 7.6 0");
        d("scan", "M3.5 8V6a2.5 2.5 0 0 1 2.5-2.5h2|M16 3.5h2A2.5 2.5 0 0 1 20.5 6v2|M20.5 16v2a2.5 2.5 0 0 1-2.5 2.5h-2|M8 20.5H6A2.5 2.5 0 0 1 3.5 18v-2|M7 12h10");
        d("hand", "M8 12.5V5.5a1.5 1.5 0 0 1 3 0V11|M11 10.5V4a1.5 1.5 0 0 1 3 0v6.5|M14 10.5V5.5a1.5 1.5 0 0 1 3 0v6.5|M17 11.5V9a1.5 1.5 0 0 1 3 0v5a7 7 0 0 1-7 7h-1a6 6 0 0 1-4.8-2.4L4.3 15a1.6 1.6 0 0 1 2.4-2.1L8 14.2");
        d("move", "M12 3v18|M3 12h18|M9.5 5.5L12 3l2.5 2.5|M9.5 18.5L12 21l2.5-2.5|M5.5 9.5L3 12l2.5 2.5|M18.5 9.5L21 12l-2.5 2.5");
        d("resize", "M14 4h6v6|M20 4l-6.5 6.5|M10 20H4v-6|M4 20l6.5-6.5");
        d("eye", "M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z|M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0");
        d("eye_off", "M4 4l16 16|M9.9 6c0.7-0.3 1.4-0.5 2.1-0.5 6 0 9.5 6.5 9.5 6.5s-0.9 1.7-2.6 3.4|M6.4 7.4C3.9 9.3 2.5 12 2.5 12S6 18.5 12 18.5c1.6 0 3-0.4 4.2-1.1|M9.9 9.9a3 3 0 0 0 4.2 4.2");
        d("folder", "M3.5 7a2 2 0 0 1 2-2h4l2 2.5h7a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z");
        d("pin", "M9 3.5h6|M10 3.5v5.5l-3 3.5h10l-3-3.5V3.5|M12 12.5V20.5");
        d("download", "M12 4v11|M7.5 10.5L12 15l4.5-4.5|M4.5 15.5v2a2.5 2.5 0 0 0 2.5 2.5h10a2.5 2.5 0 0 0 2.5-2.5v-2");
        d("upload", "M12 15V4|M7.5 8.5L12 4l4.5 4.5|M4.5 15.5v2a2.5 2.5 0 0 0 2.5 2.5h10a2.5 2.5 0 0 0 2.5-2.5v-2");
        d("user", "M16 8a4 4 0 1 1-8 0a4 4 0 1 1 8 0|M4.5 20.5c0.8-3.8 3.8-6 7.5-6s6.7 2.2 7.5 6");
        d("request", "M5 4h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-7l-4.5 3.5V17H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z|M7.5 8.5h9|M7.5 12.5h6");
        d("code", "M8.5 7L3.5 12l5 5|M15.5 7l5 5-5 5|M13.5 4.5l-3 15");
        d("motion", "M21 12a4.5 4.5 0 1 1-9 0a4.5 4.5 0 1 1 9 0|M3 8.5h6|M2 12h7.5|M3 15.5h6");
        d("layout", "M5 4h5a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z|M14 4h5a1 1 0 0 1 1 1v2a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z|M14 11h5a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z|M5 15h5a1 1 0 0 1 1 1v3a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-3a1 1 0 0 1 1-1z");
        d("theme", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0|!M12 3a9 9 0 0 1 0 18z");
        d("home", "M4 10.5L12 4l8 6.5V19a1.5 1.5 0 0 1-1.5 1.5H15v-5.5a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v5.5H5.5A1.5 1.5 0 0 1 4 19z");
        d("more", "!M13.3 5.5a1.3 1.3 0 1 1-2.6 0a1.3 1.3 0 1 1 2.6 0|!M13.3 12a1.3 1.3 0 1 1-2.6 0a1.3 1.3 0 1 1 2.6 0|!M13.3 18.5a1.3 1.3 0 1 1-2.6 0a1.3 1.3 0 1 1 2.6 0");
        d("arrow_up", "M12 19V5|M6 11l6-6 6 6");
        d("arrow_down", "M12 5v14|M6 13l6 6 6-6");
        d("grid", "M5 4h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z|M15 4h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z|M5 14h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1z|M15 14h4a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1z");
        d("bug", "M8 9.5a4 4 0 0 1 8 0v4.5a4 4 0 0 1-8 0z|M12 10v8|M8 12H4|M20 12h-4|M8.3 16.5L5 19|M15.7 16.5L19 19|M8.3 8.5L5.5 6|M15.7 8.5l2.8-2.5|M10 5.8L9 3.5|M14 5.8l1-2.3");
        d("idea", "M9 17.5h6|M10 20.5h4|M12 3a6 6 0 0 0-3.5 10.9c0.4 0.3 0.5 0.8 0.5 1.3v0.3h6v-0.3c0-0.5 0.1-1 0.5-1.3A6 6 0 0 0 12 3z");
        d("shield", "M12 3l7.5 3v5.5c0 4.5-3.2 8.2-7.5 9.5-4.3-1.3-7.5-5-7.5-9.5V6z|M8.8 12l2.2 2.2 4.3-4.4");
        d("refresh", "M20 12a8 8 0 1 1-2.3-5.7|M20 4v4.5h-4.5");
        d("file", "M6.5 3h7.5l5 5v11.5a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 19.5v-15A1.5 1.5 0 0 1 6.5 3z|M14 3v5h5|M8.5 13h7|M8.5 16.5h5");
        d("drag", "!M9.6 6" + "a1.3 1.3 0 1 1-2.6 0a1.3 1.3 0 1 1 2.6 0|!M9.6 12a1.3 1.3 0 1 1-2.6 0a1.3 1.3 0 1 1 2.6 0|!M9.6 18a1.3 1.3 0 1 1-2.6 0a1.3 1.3 0 1 1 2.6 0|!M17 6a1.3 1.3 0 1 1-2.6 0a1.3 1.3 0 1 1 2.6 0|!M17 12a1.3 1.3 0 1 1-2.6 0a1.3 1.3 0 1 1 2.6 0|!M17 18a1.3 1.3 0 1 1-2.6 0a1.3 1.3 0 1 1 2.6 0");
        d("list", "M9 6.5h11|M9 12h11|M9 17.5h11|!M5.6 6.5a1.1 1.1 0 1 1-2.2 0a1.1 1.1 0 1 1 2.2 0|!M5.6 12a1.1 1.1 0 1 1-2.2 0a1.1 1.1 0 1 1 2.2 0|!M5.6 17.5a1.1 1.1 0 1 1-2.2 0a1.1 1.1 0 1 1 2.2 0");
        d("moon", "M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z");
        d("sun", "M16 12a4 4 0 1 1-8 0a4 4 0 1 1 8 0|M12 2.5v2|M12 19.5v2|M2.5 12h2|M19.5 12h2|M5.3 5.3l1.4 1.4|M17.3 17.3l1.4 1.4|M5.3 18.7l1.4-1.4|M17.3 6.7l1.4-1.4");
    }

    public static boolean has(String name) { return name != null && SRC.containsKey(name); }

    public static void draw(Canvas c, String name, float cx, float cy, float size, int color) {
        if (!has(name)) name = "info";
        Path[] parts;
        boolean[] filled;
        synchronized (AppIcons.class) {
            parts = parts(name);
            filled = FILLED.get(name);
            float s = size / 24f;
            M.reset();
            M.setScale(s, s);
            M.postTranslate(cx - size / 2f, cy - size / 2f);
            P.setColor(color);
            P.setStrokeCap(Paint.Cap.ROUND);
            P.setStrokeJoin(Paint.Join.ROUND);
            P.setStrokeWidth(Math.max(1f, 1.75f * s));
            for (int i = 0; i < parts.length; i++) {
                TMP.reset();
                parts[i].transform(M, TMP);
                P.setStyle(filled[i] ? Paint.Style.FILL : Paint.Style.STROKE);
                c.drawPath(TMP, P);
            }
        }
    }

    private static Path[] parts(String name) {
        Path[] p = CACHE.get(name);
        if (p != null) return p;
        String[] src = SRC.get(name).split("\\|");
        p = new Path[src.length];
        boolean[] f = new boolean[src.length];
        for (int i = 0; i < src.length; i++) {
            String s = src[i];
            if (s.startsWith("!")) { f[i] = true; s = s.substring(1); }
            if (s.equals("GEAR")) p[i] = gear();
            else if (s.equals("BEADS")) p[i] = beads();
            else p[i] = parse(s);
        }
        CACHE.put(name, p);
        FILLED.put(name, f);
        return p;
    }

    private static Path gear() {
        Path p = new Path();
        int n = 8 * 4;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n - Math.PI / 2 + Math.PI / n;
            float r = (i % 4 == 0 || i % 4 == 1) ? 9.6f : 7.4f;
            float x = 12 + (float) (Math.cos(a) * r), y = 12 + (float) (Math.sin(a) * r);
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.close();
        return p;
    }

    private static Path beads() {
        Path p = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI * 2 * i / 11 - Math.PI / 2 + Math.PI / 11;
            p.addCircle(12 + (float) Math.cos(a) * 7f, 10.5f + (float) Math.sin(a) * 7f, 1.45f, Path.Direction.CW);
        }
        p.moveTo(12, 17.8f);
        p.lineTo(12, 22f);
        return p;
    }

    // ---------------- tiny SVG path parser (M L H V C S Q T A Z, absolute and relative) ----------------
    private static Path parse(String d) {
        Path p = new Path();
        int[] pos = {0};
        float cx = 0, cy = 0, sx = 0, sy = 0, lcx = 0, lcy = 0;
        char cmd = 'M', prev = ' ';
        int n = d.length();
        while (true) {
            skip(d, pos);
            if (pos[0] >= n) break;
            char ch = d.charAt(pos[0]);
            if (Character.isLetter(ch)) { cmd = ch; pos[0]++; }
            boolean rel = Character.isLowerCase(cmd);
            char up = Character.toUpperCase(cmd);
            float ox = rel ? cx : 0, oy = rel ? cy : 0;
            char done = cmd;
            switch (up) {
                case 'M': {
                    float x = num(d, pos) + ox, y = num(d, pos) + oy;
                    p.moveTo(x, y); cx = sx = x; cy = sy = y;
                    cmd = rel ? 'l' : 'L';
                    break;
                }
                case 'L': { float x = num(d, pos) + ox, y = num(d, pos) + oy; p.lineTo(x, y); cx = x; cy = y; break; }
                case 'H': { float x = num(d, pos) + ox; p.lineTo(x, cy); cx = x; break; }
                case 'V': { float y = num(d, pos) + oy; p.lineTo(cx, y); cy = y; break; }
                case 'C': {
                    float x1 = num(d, pos) + ox, y1 = num(d, pos) + oy, x2 = num(d, pos) + ox, y2 = num(d, pos) + oy,
                            x = num(d, pos) + ox, y = num(d, pos) + oy;
                    p.cubicTo(x1, y1, x2, y2, x, y); lcx = x2; lcy = y2; cx = x; cy = y;
                    break;
                }
                case 'S': {
                    char pu = Character.toUpperCase(prev);
                    boolean refl = pu == 'C' || pu == 'S';
                    float x1 = refl ? 2 * cx - lcx : cx, y1 = refl ? 2 * cy - lcy : cy;
                    float x2 = num(d, pos) + ox, y2 = num(d, pos) + oy, x = num(d, pos) + ox, y = num(d, pos) + oy;
                    p.cubicTo(x1, y1, x2, y2, x, y); lcx = x2; lcy = y2; cx = x; cy = y;
                    break;
                }
                case 'Q': {
                    float x1 = num(d, pos) + ox, y1 = num(d, pos) + oy, x = num(d, pos) + ox, y = num(d, pos) + oy;
                    p.quadTo(x1, y1, x, y); lcx = x1; lcy = y1; cx = x; cy = y;
                    break;
                }
                case 'T': {
                    char pu = Character.toUpperCase(prev);
                    boolean refl = pu == 'Q' || pu == 'T';
                    float x1 = refl ? 2 * cx - lcx : cx, y1 = refl ? 2 * cy - lcy : cy;
                    float x = num(d, pos) + ox, y = num(d, pos) + oy;
                    p.quadTo(x1, y1, x, y); lcx = x1; lcy = y1; cx = x; cy = y;
                    break;
                }
                case 'A': {
                    float rx = num(d, pos), ry = num(d, pos), rot = num(d, pos);
                    boolean large = flag(d, pos), sweep = flag(d, pos);
                    float x = num(d, pos) + ox, y = num(d, pos) + oy;
                    arc(p, cx, cy, x, y, rx, ry, rot, large, sweep);
                    cx = x; cy = y;
                    break;
                }
                case 'Z': p.close(); cx = sx; cy = sy; break;
                default: pos[0]++;
            }
            prev = done;
        }
        return p;
    }

    private static void skip(String d, int[] pos) {
        while (pos[0] < d.length() && (d.charAt(pos[0]) == ' ' || d.charAt(pos[0]) == ',')) pos[0]++;
    }

    private static boolean flag(String d, int[] pos) {
        skip(d, pos);
        boolean f = d.charAt(pos[0]) == '1';
        pos[0]++;
        return f;
    }

    private static float num(String d, int[] pos) {
        skip(d, pos);
        int s = pos[0], n = d.length();
        if (pos[0] < n && (d.charAt(pos[0]) == '-' || d.charAt(pos[0]) == '+')) pos[0]++;
        boolean dot = false;
        while (pos[0] < n) {
            char c = d.charAt(pos[0]);
            if (Character.isDigit(c)) pos[0]++;
            else if (c == '.' && !dot) { dot = true; pos[0]++; }
            else break;
        }
        if (s == pos[0]) return 0;
        return Float.parseFloat(d.substring(s, pos[0]));
    }

    /** SVG elliptical arc → cubic curves (endpoint parameterisation). */
    private static void arc(Path p, float x0, float y0, float x, float y, float rx, float ry, float angle, boolean large, boolean sweep) {
        if (rx == 0 || ry == 0) { p.lineTo(x, y); return; }
        double phi = Math.toRadians(angle), cos = Math.cos(phi), sin = Math.sin(phi);
        double dx2 = (x0 - x) / 2.0, dy2 = (y0 - y) / 2.0;
        double x1 = cos * dx2 + sin * dy2, y1 = -sin * dx2 + cos * dy2;
        double rxs = Math.abs(rx), rys = Math.abs(ry);
        double lam = (x1 * x1) / (rxs * rxs) + (y1 * y1) / (rys * rys);
        if (lam > 1) { rxs *= Math.sqrt(lam); rys *= Math.sqrt(lam); }
        double num = rxs * rxs * rys * rys - rxs * rxs * y1 * y1 - rys * rys * x1 * x1;
        double den = rxs * rxs * y1 * y1 + rys * rys * x1 * x1;
        double co = den == 0 ? 0 : Math.sqrt(Math.max(0, num / den)) * (large == sweep ? -1 : 1);
        double cxp = co * rxs * y1 / rys, cyp = -co * rys * x1 / rxs;
        double ccx = cos * cxp - sin * cyp + (x0 + x) / 2.0, ccy = sin * cxp + cos * cyp + (y0 + y) / 2.0;
        double th1 = Math.atan2((y1 - cyp) / rys, (x1 - cxp) / rxs);
        double th2 = Math.atan2((-y1 - cyp) / rys, (-x1 - cxp) / rxs);
        double dth = th2 - th1;
        if (sweep && dth < 0) dth += 2 * Math.PI;
        else if (!sweep && dth > 0) dth -= 2 * Math.PI;
        int segs = Math.max(1, (int) Math.ceil(Math.abs(dth) / (Math.PI / 2) - 1e-6));
        double step = dth / segs, t = 4.0 / 3.0 * Math.tan(step / 4);
        double a = th1;
        for (int i = 0; i < segs; i++) {
            double ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(a + step), sb = Math.sin(a + step);
            double e1x = rxs * (ca - t * sa), e1y = rys * (sa + t * ca);
            double e2x = rxs * (cb + t * sb), e2y = rys * (sb - t * cb);
            double ex = rxs * cb, ey = rys * sb;
            p.cubicTo((float) (ccx + cos * e1x - sin * e1y), (float) (ccy + sin * e1x + cos * e1y),
                    (float) (ccx + cos * e2x - sin * e2y), (float) (ccy + sin * e2x + cos * e2y),
                    (float) (ccx + cos * ex - sin * ey), (float) (ccy + sin * ex + cos * ey));
            a += step;
        }
    }
}
