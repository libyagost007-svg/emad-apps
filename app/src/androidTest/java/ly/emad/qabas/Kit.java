package ly.emad.qabas;

import static org.junit.Assert.*;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** Hands and eyes of the device tests: a real finger through the input system, and the state of the app read inside its process. */
class Kit {
    static final Instrumentation I = InstrumentationRegistry.getInstrumentation(); static final Context C = I.getTargetContext(); static final UiAutomation U = I.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
    static final String ME = "ly.emad.qabas"; static final int API = Build.VERSION.SDK_INT; static final float D = C.getResources().getDisplayMetrics().density; static final File OUT = C.getExternalFilesDir(null);
    interface Ok { boolean is() throws Exception; }
    static String sh(String c) { try (InputStream i = new ParcelFileDescriptor.AutoCloseInputStream(U.executeShellCommand(c))) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); return o.toString("UTF-8"); } catch (Exception e) { throw new RuntimeException(e); } }
    static void nap(long m) { SystemClock.sleep(m); }
    static boolean until(long ms, Ok o) { long t = SystemClock.uptimeMillis() + ms; do { try { if (o.is()) return true; } catch (Exception ignored) { } nap(40); } while (SystemClock.uptimeMillis() < t); return false; }
    static void must(String what, long ms, Ok o) { if (!until(ms, o)) { shot("FAIL-" + what.replaceAll("[^a-zA-Z0-9]+", "-")); fail(what + " | " + state()); } }
    static <T> T ui(Callable<T> c) { AtomicReference<T> r = new AtomicReference<>(); AtomicReference<Throwable> x = new AtomicReference<>(); I.runOnMainSync(() -> { try { r.set(c.call()); } catch (Throwable e) { x.set(e); } }); if (x.get() != null) throw new RuntimeException(x.get()); return r.get(); }
    static void log(String s) { android.util.Log.i("QABASTEST", s); try (FileWriter w = new FileWriter(new File(OUT, "log.txt"), true)) { w.write(s + "\n"); } catch (Exception ignored) { } }
    static void shot(String n) { try { Bitmap b = U.takeScreenshot(); if (b == null) return; try (FileOutputStream f = new FileOutputStream(new File(OUT, API + "-" + n + ".png"))) { b.copy(Bitmap.Config.ARGB_8888, false).compress(Bitmap.CompressFormat.PNG, 90, f); } } catch (Exception ignored) { } }
    static String state() { return ui(() -> { Sess s = Sess.Companion.getLive(); Board b = board0(); return "sess=" + (s == null ? "none" : "shown=" + s.getShown()) + " board=" + (b == null ? "none" : "ready=" + b.getReady() + " rows=" + (b.getScene().getRows() == null ? -1 : b.getScene().getRows().size()) + " chosen=" + b.getChosen() + " target=" + b.getTarget() + " sure=" + b.getSure() + " own=" + b.getOwn() + " said=" + b.getSaid() + " last=" + b.getLast() + " trace=" + b.getTrace() + " broken=" + b.getScene().getBroken()) + " ask=" + (Ask.Companion.getLive() != null); }) + " top=" + top(); }
    static String top() { java.util.regex.Matcher m = java.util.regex.Pattern.compile("ResumedActivity[=:].*? (\\S+/\\S+)").matcher(sh("dumpsys activity activities")); return m.find() ? m.group(1) : "?"; }

    static void ready() { sh("input keyevent 224"); sh("wm dismiss-keyguard"); sh("settings put system screen_off_timeout 1800000"); sh("settings put secure immersive_mode_confirmations confirmed"); sh("settings put system accelerometer_rotation 0"); sh("settings put system user_rotation 0"); }
    static void see(boolean y) { sh("settings put secure assist_screenshot_enabled " + (y ? 1 : 0)); sh("settings put secure assist_structure_enabled " + (y ? 1 : 0)); }
    static void role(boolean y) { sh("cmd role " + (y ? "add" : "remove") + "-role-holder android.app.role.ASSISTANT " + ME); if (y) { must("assistant up", 15000, () -> Keep.Companion.getMe() != null); see(true); } nap(400); }
    static void prefs(String way) { ui(() -> { C.getSharedPreferences("p", 0).edit().clear().putString("way", way).commit(); return 0; }); }
    /** The reading of words, turned on or off where the phone keeps it. */
    static void hear(boolean y) { if (y) { ui(() -> { Hear.Companion.known(C, true); return 0; }); must("the phone lists it", 20000, () -> ui(() -> Hear.Companion.listed(C))); nap(400); sh("settings put secure enabled_accessibility_services " + ME + "/" + ME + ".Hear"); sh("settings put secure accessibility_enabled 1"); must("the reading is on", 20000, () -> Hear.Companion.getMe() != null); nap(300); } else { sh("settings delete secure enabled_accessibility_services"); must("the reading is off", 15000, () -> Hear.Companion.getMe() == null); ui(() -> { Hear.Companion.known(C, false); return 0; }); nap(600); } }
    static void own() { ready(); prefs("own"); role(true); }
    static Map<String, int[]> pos = new HashMap<>();
    /** Opens the other app and learns where it put its texts. */
    /** A page of the other app with lines of ours on it, at l0, l1 and so on. */
    static void lines(String... t) { page("textnote", t); }
    static void page(String k, String... t) { more = " --es t " + android.util.Base64.encodeToString(String.join("\n", t).getBytes(java.nio.charset.StandardCharsets.UTF_8), android.util.Base64.NO_WRAP); try { other(k); } finally { more = ""; } }
    private static String more = "";
    static void other(String k) { sh("logcat -c"); sh("am start -n " + ME + ".test/" + ME + ".other.Other --es k " + k + more); must("other app", 25000, () -> top().contains("other.Other")); must("the other app has drawn", 15000, () -> sh("logcat -d -s OTHERAPP:I -v raw").contains("DRAWN")); nap(1500); if (k.startsWith("text") || k.startsWith("canvas")) must("places of the texts", 15000, () -> sh("logcat -d -s OTHERAPP:I -v raw").contains("POS ")); if (!k.contains("secure")) until(12000, () -> { Bitmap b = now(); int o = b.getPixel(b.getWidth() / 2, Math.round(60 * D)); for (int y = Math.round(60 * D); y < b.getHeight() * .8f; y += 7) for (int x = 9; x < b.getWidth(); x += 23) { int p = b.getPixel(x, y); if (Math.abs(Color.red(p) - Color.red(o)) + Math.abs(Color.blue(p) - Color.blue(o)) > 40) return true; } nap(300); return false; }); if (!k.contains("secure")) rest(); pos.clear(); for (String l : sh("logcat -d -s OTHERAPP:I -v raw").split("\n")) if (l.startsWith("POS ")) { String[] a = l.split(" "); pos.put(a[1], new int[]{Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5])}); } }
    /** Where the n-th word of a text stands in the other app: left, top, right, bottom. */
    static int[] word(String k, int n) { int[] r = null; for (String l : sh("logcat -d -s OTHERAPP:I -v raw").split("\n")) if (l.startsWith("WORD " + k + " " + n + " ")) { String[] a = l.split(" "); r = new int[]{Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5]), Integer.parseInt(a[6])}; } assertNotNull("word " + n + " of " + k, r); return r; }
    static void icon() { sh("am start -n " + ME + "/.Go"); }
    static Board board0() { Sess s = Sess.Companion.getLive(); if (s != null && s.getShown() && s.getBoard() != null) return s.getBoard(); Ask a = Ask.Companion.getLive(); return a == null ? null : a.getBoard(); }
    static Board board() { return ui(Kit::board0); }
    static void frozen() { must("frozen", 15000, () -> board() != null); must("lines found", 25000, () -> ui(() -> board0().getReady())); nap(700); }
    static void freeze() { icon(); frozen(); }
    static void closed() { must("closed", 6000, () -> board() == null); nap(500); }
    static void shut() { ui(() -> { Sess s = Sess.Companion.getLive(); if (s != null && s.getShown()) s.hide(); Ask a = Ask.Companion.getLive(); if (a != null) a.finish(); return 0; }); until(4000, () -> board() == null); nap(400); }

    static void touch(long down, long at, int what, float x, float y) { MotionEvent e = MotionEvent.obtain(down, at, what, x, y, 1, 1, 0, 1, 1, 0, 0); e.setSource(InputDevice.SOURCE_TOUCHSCREEN); U.injectInputEvent(e, false); e.recycle(); }
    /** A finger along the points, one report every 8 ms. */
    static void draw(int ms, float... xy) { acted = System.currentTimeMillis(); int n = Math.max(6, ms / 8), s = xy.length / 2 - 1; long t0 = SystemClock.uptimeMillis(); for (int i = 0; i <= n; i++) { long t = t0 + (long) ms * i / n, w = t - SystemClock.uptimeMillis(); if (w > 0) nap(w); float q = (float) i / n * s; int k = Math.min(s - 1, (int) q); q -= k; touch(t0, t, i == 0 ? 0 : 2, xy[2 * k] + (xy[2 * k + 2] - xy[2 * k]) * q, xy[2 * k + 1] + (xy[2 * k + 3] - xy[2 * k + 1]) * q); } touch(t0, t0 + ms + 1, 1, xy[xy.length - 2], xy[xy.length - 1]); nap(60); }
    static int[] at(String k) { int[] p = pos.get(k); assertNotNull("place of " + k + " in " + pos.keySet(), p); return p; }
    /** A stroke over a text of the other app, a little wobbly like a real one. */
    static void stroke(String k) { acted = System.currentTimeMillis(); int[] p = at(k); float y = p[1] + p[3] * .55f, x0 = p[0] + p[2] + 6 * D, x1 = p[0] - 6 * D; draw(380, x0, y - 3 * D, (x0 + x1) / 2, y + 2 * D, x1, y + 4 * D); done(); log("stroke " + k + " | " + state()); if (ui(() -> board0() != null && board0().getTarget().isEmpty())) { log("EMPTY after " + k + " at " + java.util.Arrays.toString(p) + " | " + state() + " | rows " + ui(() -> { StringBuilder b = new StringBuilder(); for (Box z : board0().getScene().getRows()) b.append((int) z.getL()).append(',').append((int) z.getT()).append(',').append((int) z.getR()).append(',').append((int) z.getB()).append("; "); return b.toString(); })); shot("EMPTY-" + k); } }
    static void loop(float l, float t, float r, float b) { float x = (l + r) / 2, y = (t + b) / 2; draw(620, x, t, l + (x - l) * .3f, t + (y - t) * .3f, l, y, l + (x - l) * .3f, b - (b - y) * .3f, x, b, r - (r - x) * .3f, b - (b - y) * .3f, r, y, r - (r - x) * .3f, t + (y - t) * .3f, x + 4 * D, t + 5 * D); done(); }
    static void done() { must("answer after the stroke", 25000, () -> ui(() -> board0() != null && board0().getReady() && (!board0().getTarget().isEmpty() || find0(board0(), "نسخ الصورة") != null || find0(board0(), "لا يوجد نص هنا") != null))); nap(350); }
    static String chosen() { return ui(() -> board0().getChosen()); }
    static String target() { return ui(() -> board0().getTarget()); }
    /** Only the app in front may look at what was copied, so the other app tells it. */
    /** When he last pressed or drew: what the other app read before that is an old reading. */
    private static volatile long acted; static void acted() { acted = System.currentTimeMillis(); }
    static String clip() { if (!top().contains("other.Other")) { sh("am start -n " + ME + ".test/" + ME + ".other.Other --es k empty"); until(6000, () -> top().contains("other.Other")); } nap(600); String[] r = {""}; long since = acted;
        until(9000, () -> { boolean fresh = false; for (String l : sh("logcat -d -s OTHERAPP:I -v epoch").split("\n")) { int c = l.indexOf(" CLIP "); if (c < 0) continue; r[0] = new String(android.util.Base64.decode(l.substring(c + 6).trim(), 0), java.nio.charset.StandardCharsets.UTF_8); fresh = (long) (Double.parseDouble(l.trim().split("\\s+")[0]) * 1000) >= since; } return fresh; }); return r[0]; }
    static String mail(String action) { return sh("dumpsys activity activities"); }

    static View find(View r, String d) { return ui(() -> find0(r, d)); }
    static View find0(View r, String d) { if (r.getVisibility() != View.VISIBLE) return null; if (r.getContentDescription() != null && r.getContentDescription().toString().startsWith(d)) return r; if (r instanceof android.widget.TextView && ((android.widget.TextView) r).getText().toString().startsWith(d)) return r; if (r instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) r).getChildCount(); i++) { View x = find0(((ViewGroup) r).getChildAt(i), d); if (x != null) return x; } return null; }
    @SuppressWarnings("unchecked") static View any(String d) { return ui(() -> { List<View> l = android.view.inspector.WindowInspector.getGlobalWindowViews(); for (int i = l.size() - 1; i >= 0; i--) { View x = find0(l.get(i), d); if (x != null) return x; } return null; }); }
    static void tap(View v) { int[] m = ui(() -> { int[] a = new int[2]; v.getLocationOnScreen(a); return new int[]{a[0] + v.getWidth() / 2, a[1] + v.getHeight() / 2}; }); long t = SystemClock.uptimeMillis(); touch(t, t, 0, m[0], m[1]); nap(50); touch(t, t + 50, 1, m[0], m[1]); nap(120); }
    static void press(String d) { View[] v = new View[1]; must("button " + d.length() + " " + d, 6000, () -> (v[0] = any(d)) != null); nap(150); int[] p = new int[2], q = new int[2]; for (int i = 0; i < 12; i++) { ui(() -> { v[0].getLocationOnScreen(p); return 0; }); nap(180); ui(() -> { v[0].getLocationOnScreen(q); return 0; }); if (p[0] == q[0] && p[1] == q[1]) break; } acted = System.currentTimeMillis(); tap(v[0]); }
    static String notice() { return ui(() -> { for (View v : android.view.inspector.WindowInspector.getGlobalWindowViews()) { Notice n = note0(v); if (n != null) return n.getW().name(); } return ""; }); }
    static Notice note0(View v) { if (v instanceof Notice) return (Notice) v; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { Notice n = note0(((ViewGroup) v).getChildAt(i)); if (n != null) return n; } return null; }

    /** What stands on the phone's own pages, pressed the way he does it. */
    static boolean settle(String words) { android.accessibilityservice.AccessibilityServiceInfo s = U.getServiceInfo(); s.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS; U.setServiceInfo(s); java.util.regex.Pattern p = java.util.regex.Pattern.compile(words, 2); return until(9000, () -> { for (android.view.accessibility.AccessibilityWindowInfo w : U.getWindows()) if (w.getRoot() != null && !String.valueOf(w.getRoot().getPackageName()).startsWith(ME) && node(w.getRoot(), p)) return true; return false; }); }
    private static boolean node(android.view.accessibility.AccessibilityNodeInfo a, java.util.regex.Pattern p) { if (a.getText() != null && p.matcher(a.getText().toString().replaceAll("[\u200e\u200f\u202a-\u202e\u2066-\u2069]", "")).matches() && a.isVisibleToUser()) { Rect b = new Rect(); a.getBoundsInScreen(b); if (b.height() > 0) { log("press on the phone's page: " + a.getText()); sh("input tap " + b.centerX() + " " + b.centerY()); nap(1500); return true; } } for (int i = 0; i < a.getChildCount(); i++) if (a.getChild(i) != null && node(a.getChild(i), p)) return true; return false; }
    /** A page counts as open when it is still there after a while, not when it flashes by. */
    static void stays(String what, Ok o) { must(what, 9000, o); nap(2500); must(what + " and stays", 100, o); }
    static Point real() { Point z = new Point(); C.getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(z); return z; }
    /** The icon pressed in the side panel of a phone that opens apps in half a screen. */
    static void half(String who) { sh("am start -n " + ME + ".test/" + ME + ".other.Other --es beside " + (who.isEmpty() ? "settings" : ME + "/" + ME + "." + who)); }
    /** Whether the other app was made to share the screen since it was opened. */
    static boolean split() { return sh("logcat -d -s OTHERAPP:I -v raw").contains("MULTI true"); }
    /** How much of the screen, without the status and navigation bars, two pictures have in common. */
    static float same(Bitmap a, Bitmap b) { if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return -1; int n = 0, k = 0; for (int y = Math.round(40 * D); y < a.getHeight() - 60 * D; y += 9) for (int x = 4; x < a.getWidth(); x += 9) { int p = a.getPixel(x, y), q = b.getPixel(x, y); n++; if (Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q)) < 40) k++; } return (float) k / n; }
    static Bitmap now() { return U.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false); }
    /** His screen once it has come to rest. */
    static Bitmap rest() { Bitmap a = now(); for (int i = 0; i < 20; i++) { nap(350); Bitmap b = now(); if (same(a, b) > .9995f) return b; a = b; } return a; }
    static void keep(String n, Bitmap b) { try (FileOutputStream f = new FileOutputStream(new File(OUT, API + "-" + n + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, f); } catch (Exception ignored) { } }
    static Bitmap shown() { return ui(() -> board0().getScene().getShown()); }
    /** The whole button can be seen and pressed, whatever the size of the window. */
    static void whole(String d) { View v = any(d); assertNotNull("button " + d, v); String s = ui(() -> { Rect r = new Rect(); boolean y = v.getGlobalVisibleRect(r); View t = v.getRootView(); return y && r.height() >= v.getHeight() && r.width() >= v.getWidth() && r.bottom <= t.getHeight() ? "" : r + " of " + v.getWidth() + "x" + v.getHeight() + " in " + t.getWidth() + "x" + t.getHeight(); }); if (!s.isEmpty()) { shot("CUT"); fail("not wholly visible: " + d + " " + s); } }

    /** Everything written lies inside the screen and no line is cut by its own box. */
    static void fits(String what) { String bad = unfit(); if (!bad.isEmpty()) { /* a slow screen that has just changed its size is measured again when it stands */ nap(2000); bad = unfit(); } if (!bad.isEmpty()) { shot("FIT-" + what); fail(what + " doesn't fit: " + bad); } }
    private static String unfit() { Point s = new Point(); C.getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(s); return ui(() -> { StringBuilder b = new StringBuilder(); List<View> l = android.view.inspector.WindowInspector.getGlobalWindowViews(); fit0(l.get(l.size() - 1), s, b, false); return b.toString(); }); }
    private static void fit0(View v, Point s, StringBuilder b, boolean side) { if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0) return; if (v instanceof android.widget.HorizontalScrollView) side = true;
        if (v instanceof android.widget.TextView && ((android.widget.TextView) v).length() > 0) { android.widget.TextView t = (android.widget.TextView) v; int[] a = new int[2]; v.getLocationOnScreen(a); if (!side && a[0] < -1 || a[1] < -1 || !side && a[0] + v.getWidth() > s.x + 1 || a[1] + v.getHeight() > s.y + 1) b.append(t.getText()).append(" outside; "); android.text.Layout l = t.getLayout(); if (l != null && t.getMaxLines() != 5 && l.getHeight() + v.getPaddingTop() + v.getPaddingBottom() > v.getHeight() + 2) b.append(t.getText()).append(" cut; "); if (l != null && t.getMaxLines() == 1) for (int i = 0; i < l.getLineCount(); i++) if (l.getEllipsisCount(i) > 0) b.append(t.getText()).append(" shortened; "); }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) fit0(((ViewGroup) v).getChildAt(i), s, b, side); }
}
