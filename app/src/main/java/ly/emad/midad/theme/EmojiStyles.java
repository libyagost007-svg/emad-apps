package ly.emad.midad.theme;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import ly.emad.midad.core.Prefs;

/** Emoji styles (pref `emoji_style`, default "system"): open-licensed colour emoji fonts downloaded on demand from their official
 *  GitHub releases, or a font file the user adds. Only the keyboard's own emoji panel uses them; text is sent as normal emoji. */
public final class EmojiStyles {
    private EmojiStyles() { }

    /** id, name, description, licence, size MB, url, minimum Android API. */
    public static final String[][] PACKS = {
            {"fluent", "Fluent", "إيموجي مايكروسوفت الملوّنة: ناعمة وواضحة وقريبة من الأشكال الحديثة", "MIT — Microsoft", "7",
                    "https://github.com/tetunori/fluent-emoji-webfont/releases/latest/download/FluentEmojiColor.ttf", "33"},
            {"noto", "Noto Color Emoji", "إيموجي جوجل الرسمية بأحدث إصدار", "SIL OFL 1.1 — Google", "11",
                    "https://github.com/googlefonts/noto-emoji/raw/main/fonts/NotoColorEmoji.ttf", "30"},
            {"twemoji", "Twemoji", "إيموجي تويتر/X: مسطّحة، ملوّنة وواضحة", "CC BY 4.0 — Twitter, Mozilla", "1.5",
                    "https://github.com/mozilla/twemoji-colr/releases/latest/download/Twemoji.Mozilla.ttf", "33"},
            {"blobmoji", "Blobmoji", "وجوه جوجل القديمة المحبوبة على شكل فقاعات", "Apache 2.0 — C1710", "10",
                    "https://github.com/C1710/blobmoji/releases/latest/download/Blobmoji.ttf", "30"},
            {"openmoji", "OpenMoji", "رسوم مفتوحة المصدر بخطوط واضحة وألوان هادئة", "CC BY-SA 4.0 — HfG Schwäbisch Gmünd", "6",
                    "https://github.com/hfg-gmuend/openmoji/releases/latest/download/openmoji-font.zip", "33"},
    };

    public static File dir(Context c) { File d = new File(c.getFilesDir(), "emoji"); d.mkdirs(); return d; }
    public static File file(Context c, String id) {
        if (id.startsWith("file:")) return new File(dir(c), "user_" + id.substring(5));
        return new File(dir(c), id + ".ttf");
    }
    public static boolean downloaded(Context c, String id) { File f = file(c, id); return f.exists() && f.length() > 10_000; }
    public static boolean supported(String[] pack) { return Build.VERSION.SDK_INT >= Integer.parseInt(pack[6]); }

    private static Typeface cachedTf;
    private static String cachedId;

    /** Typeface for the chosen emoji style, or null for the phone's own emoji. Used by the emoji panel (tools area). */
    public static synchronized Typeface typeface(Context c) {
        String id = Prefs.s(c, "emoji_style", "system");
        if (id == null || "system".equals(id)) return null;
        if (id.equals(cachedId)) return cachedTf;
        Typeface t = null;
        if (downloaded(c, id)) try { t = Typeface.createFromFile(file(c, id)); } catch (Throwable ignored) { }
        cachedId = id;
        cachedTf = t;
        return t;
    }

    public static synchronized void clear() { cachedId = null; cachedTf = null; }

    /** Downloads a pack (zip archives: the first colour .ttf inside is kept). */
    public static void download(Context c, String[] pack, Fonts.Progress p) {
        File dest = file(c, pack[0]);
        if (pack[5].endsWith(".zip")) {
            File zip = new File(dir(c), pack[0] + ".zip");
            Fonts.download(pack[5], zip, (pc, done, err) -> {
                if (!done || err != null) { p.on(pc, done, err); return; }
                new Thread(() -> {
                    String e = unzipFont(zip, dest);
                    zip.delete();
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> p.on(100, true, e));
                }).start();
            });
        } else Fonts.download(pack[5], dest, p);
    }

    private static String unzipFont(File zip, File dest) {
        try (ZipInputStream z = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry e;
            String best = null;
            while ((e = z.getNextEntry()) != null) {
                String n = e.getName().toLowerCase(java.util.Locale.ROOT);
                if (!n.endsWith(".ttf")) continue;
                boolean good = n.contains("colr") || n.contains("color");
                if (best == null || good) {
                    try (OutputStream out = new FileOutputStream(dest)) {
                        byte[] buf = new byte[32768];
                        int k;
                        while ((k = z.read(buf)) > 0) out.write(buf, 0, k);
                    }
                    best = n;
                    if (good) break;
                }
            }
            return best == null ? "لا يوجد خط داخل الملف" : null;
        } catch (Exception ex) { return ex.getMessage(); }
    }

    /** Copies a user font (CBDT, or COLR on Android 13+) into the app; returns its style id. */
    public static String importFile(Context c, android.net.Uri uri, String name) {
        String safe = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (!safe.toLowerCase(java.util.Locale.ROOT).endsWith(".ttf") && !safe.toLowerCase(java.util.Locale.ROOT).endsWith(".otf")) safe += ".ttf";
        String id = "file:" + safe;
        try (InputStream in = c.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(file(c, id))) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            Typeface.createFromFile(file(c, id));
            return id;
        } catch (Throwable e) { file(c, id).delete(); return null; }
    }
}
