package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.accessibility.AccessibilityNodeInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import java.io.File;

/**
 * The capture study. For each self-made screen (plain / FLAG_SECURE / accessibility-
 * data-sensitive, drawn as real TextViews, a Canvas, or a WebView) it asks the plain
 * third-party AccessibilityService (Tree) to dump the node tree and call
 * takeScreenshot(), and for contrast reads the privileged in-process UiAutomation
 * view (node text + system screenshot). The test and Tree share this app's uid, so
 * they talk through a file. Every name and number on the screens is invented; nothing
 * is bypassed or disabled.
 */
@RunWith(AndroidJUnit4.class)
public class MechStudyTest {

    static final String A = "ly.emad.qabas";

    // label -> the Other-app screen kind (Other branches on comma-separated substrings)
    static final String[][] SCREENS = {
        {"plain",    "text"},               // real TextViews, no protection
        {"secure",   "text,secure"},        // real TextViews + FLAG_SECURE
        {"senssec",  "text,secure,sens"},   // real TextViews + FLAG_SECURE + accessibility-data-sensitive
        {"sensonly", "text,sens"},          // real TextViews + data-sensitive, no FLAG_SECURE
        {"canvas",   "canvas"},             // text painted on a Canvas, no protection
        {"scanvas",  "canvas,secure"},      // text painted on a Canvas + FLAG_SECURE
        {"web",      "web"},                // WebView, no protection
        {"sweb",     "web,secure"},         // WebView + FLAG_SECURE
    };

    @Test
    public void study() {
        ready();
        log("STUDY api=" + API + " release=" + sh("getprop ro.build.version.release").trim());
        log("accessibility services: " + sh("settings get secure enabled_accessibility_services").trim()
                + " enabled=" + sh("settings get secure accessibility_enabled").trim());
        for (File f : OUT.listFiles() != null ? OUT.listFiles() : new File[0]) {
            String n = f.getName();
            if (n.endsWith(".done") || n.endsWith("-nodes.txt") || n.equals("study.txt") || n.equals("table.txt")
                    || n.equals("cmd.txt") || n.equals("tree-alive.txt"))
                f.delete();
        }

        // Enable the plain third-party accessibility service now that the app process is up (so the
        // process restart am instrument does can't kill it before the run). Wait for a FRESH heartbeat.
        sh("settings put secure enabled_accessibility_services " + A + "/" + A + ".study.Tree");
        sh("settings put secure accessibility_enabled 1");
        boolean treeUp = until(35000, () -> new File(OUT, "tree-alive.txt").exists());
        log("Tree service alive: " + treeUp);
        assertTrue("the third-party accessibility service is not alive", treeUp);

        // tree_* = plain third-party accessibility service (what our app could use, no root/ADB).
        // priv_* = privileged in-process UiAutomation (test-only, NOT available to a normal app), contrast.
        StringBuilder table = new StringBuilder("label | tree_textNodes | tree_takeScreenshot | priv_textNodes | priv_shot_black\n");

        int token = 0;
        for (String[] s : SCREENS) {
            String label = s[0], k = s[1];
            open(k);
            nap(k.contains("web") ? 2800 : 1200); // WebView builds its accessibility tree asynchronously

            // 1) plain third-party accessibility service, via the shared-uid command file
            writeCmd(++token, label);
            boolean done = until(22000, () -> new File(OUT, label + ".done").exists());
            String nodes = read(new File(OUT, API + "-" + label + "-nodes.txt"));
            int treeText = count(nodes, "text=«", "text=«»");
            String shotLine = line(nodes, "takeScreenshot");

            // 2) privileged in-process view, for contrast
            int privText = privTextNodes();
            double privBlack = systemShotBlack();
            shot(label + "-priv-system");

            log("[" + label + "] tree done=" + done + " textNodes=" + treeText + " | " + shotLine
                    + " || priv textNodes=" + privText + " shot black=" + String.format("%.3f", privBlack));
            table.append(label).append(" | ").append(treeText).append(" | ")
                 .append(shotLine.isEmpty() ? "?" : shotLine.replace("takeScreenshot ", "")).append(" | ")
                 .append(privText).append(" | ").append(String.format("%.3f", privBlack)).append('\n');

            assertTrue("probe did not finish for " + label, done);
            sh("input keyevent 3"); nap(500);
        }

        log("\n==== RESULTS TABLE ====\n" + table);
        try (java.io.FileWriter w = new java.io.FileWriter(new File(OUT, "table.txt"))) { w.write(table.toString()); } catch (Exception ignored) {}
    }

    void open(String k) {
        sh("logcat -c");
        sh("am start -n " + A + ".test/" + A + ".other.Other --es k " + k);
        must("other app shown", 25000, () -> top().contains("other.Other"));
        must("other app drawn", 15000, () -> sh("logcat -d -s OTHERAPP:I -v raw").contains("DRAWN"));
    }

    void writeCmd(int token, String label) {
        try (java.io.FileWriter w = new java.io.FileWriter(new File(OUT, "cmd.txt"))) { w.write(token + " " + label); }
        catch (Exception e) { log("writeCmd EX " + e); }
    }

    /** Privileged node-text count via the in-process UiAutomation connection. */
    int privTextNodes() {
        int[] c = {0};
        for (int i = 0; i < 15; i++) {
            AccessibilityNodeInfo r = U.getRootInActiveWindow();
            if (r != null) { walkPriv(r, c); if (c[0] > 0) break; }
            nap(300);
        }
        return c[0];
    }
    void walkPriv(AccessibilityNodeInfo n, int[] c) {
        if (n == null) return;
        CharSequence t = n.getText();
        if (t != null && t.length() > 0) c[0]++;
        for (int i = 0; i < n.getChildCount(); i++) walkPriv(n.getChild(i), c);
    }

    double systemShotBlack() {
        Bitmap b = U.takeScreenshot();
        if (b == null) return -1;
        long black = 0, total = 0;
        int sx = Math.max(1, b.getWidth() / 120), sy = Math.max(1, b.getHeight() / 240);
        for (int y = 0; y < b.getHeight(); y += sy)
            for (int x = 0; x < b.getWidth(); x += sx) {
                int p = b.getPixel(x, y);
                if (Color.red(p) < 16 && Color.green(p) < 16 && Color.blue(p) < 16) black++;
                total++;
            }
        b.recycle();
        return total == 0 ? -1 : (double) black / total;
    }

    static String read(File f) { try { return f.exists() ? new String(java.nio.file.Files.readAllBytes(f.toPath())) : ""; } catch (Exception e) { return ""; } }
    static int count(String s, String needle, String skip) {
        int n = 0, i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) { if (skip == null || !s.startsWith(skip, i)) n++; i += needle.length(); }
        return n;
    }
    static String line(String s, String contains) {
        for (String l : s.split("\n")) if (l.contains(contains)) return l.trim();
        return "";
    }
}
