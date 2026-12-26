package ly.emad.qabas;

import static ly.emad.qabas.Kit.*;
import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Color;

import org.junit.Test;
import org.junit.runner.RunWith;
import androidx.test.ext.junit.runners.AndroidJUnit4;

/**
 * The capture study. For each self-made screen (plain / FLAG_SECURE / data-sensitive,
 * drawn as real text views, a Canvas, or a WebView) it:
 *   1) asks the third-party AccessibilityService (Tree) to dump the node tree and
 *      call takeScreenshot();
 *   2) dumps the privileged shell (uiautomator) view of the same screen, for contrast;
 *   3) saves the privileged system screenshot and its black ratio.
 * Every name and number on the screens is invented. Nothing is bypassed or disabled.
 */
@RunWith(AndroidJUnit4.class)
public class MechStudyTest {

    static final String A = "ly.emad.qabas";
    static final String FILES = "/sdcard/Android/data/" + A + "/files";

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
        sh("rm -f " + FILES + "/*.done " + FILES + "/*-nodes.txt " + FILES + "/study.txt " + FILES + "/*-a11yshot.png " + FILES + "/*-ui.xml");

        boolean treeUp = until(20000, () -> sh("cat " + FILES + "/tree-up.txt 2>/dev/null").contains("connected"));
        log("Tree service bound: " + treeUp);
        assertTrue("the third-party accessibility service did not bind", treeUp);

        // tree_* = plain third-party accessibility service (what our app could use, no root/ADB).
        // shell_textNodes = privileged uiautomator (system-level), for contrast only.
        // priv_shot_black = UiAutomation screenshot (privileged test path, NOT available to a normal app), reference only.
        StringBuilder table = new StringBuilder("label | tree_textNodes | tree_takeScreenshot | shell_textNodes(priv) | priv_shot_black\n");

        for (String[] s : SCREENS) {
            String label = s[0], k = s[1];
            open(k);
            nap(1200);

            // 1) third-party accessibility service
            sh("am broadcast -a ly.emad.qabas.PROBE --es label " + label + " -p " + A);
            boolean done = until(20000, () -> sh("cat " + FILES + "/" + label + ".done 2>/dev/null").contains("ok"));
            String nodes = sh("cat " + FILES + "/" + label + "-nodes.txt 2>/dev/null");
            int treeText = count(nodes, "text=«", "text=«»");
            String shotLine = line(nodes, "takeScreenshot");
            log("[" + label + "] tree done=" + done + " textNodes=" + treeText + " | " + shotLine);

            // 2) privileged shell view (uiautomator), for contrast
            sh("uiautomator dump " + FILES + "/" + label + "-ui.xml >/dev/null 2>&1");
            String ui = sh("cat " + FILES + "/" + label + "-ui.xml 2>/dev/null");
            int shellText = countMatches(ui, " text=\"");

            // 3) the privileged system screenshot (same path the hardware/MediaProjection use)
            double sysBlack = systemShotBlack();
            shot(label + "-system");

            log("[" + label + "] shell(uiautomator) textNodes=" + shellText + " | system screenshot black=" + String.format("%.3f", sysBlack));
            table.append(label).append(" | ").append(treeText).append(" | ")
                 .append(shotLine.isEmpty() ? "?" : shotLine.replace("takeScreenshot ", "")).append(" | ")
                 .append(shellText).append(" | ").append(String.format("%.3f", sysBlack)).append('\n');

            assertTrue("probe did not finish for " + label, done);
            sh("input keyevent 3"); nap(500);
        }

        log("\n==== RESULTS TABLE ====\n" + table);
        try (java.io.FileWriter w = new java.io.FileWriter(new java.io.File(OUT, "table.txt"))) { w.write(table.toString()); } catch (Exception ignored) {}
    }

    void open(String k) {
        sh("logcat -c");
        sh("am start -n " + A + ".test/" + A + ".other.Other --es k " + k);
        must("other app shown", 25000, () -> top().contains("other.Other"));
        must("other app drawn", 15000, () -> sh("logcat -d -s OTHERAPP:I -v raw").contains("DRAWN"));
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

    static int count(String s, String needle, String skip) {
        int n = 0, i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) { if (skip == null || !s.startsWith(skip, i)) n++; i += needle.length(); }
        return n;
    }
    static int countMatches(String s, String needle) { return count(s, needle, null); }
    static String line(String s, String contains) {
        for (String l : s.split("\n")) if (l.contains(contains)) return l.trim();
        return "";
    }
}
