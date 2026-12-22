package ly.emad.roam;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** تقرير تشخيص لآخر محاولة فاشلة: ما كان ظاهرًا في الإعدادات وقتها، ليرسله المستخدم. */
final class Diag {
    static File file(Context c) { return new File(c.getFilesDir(), "last_report.txt"); }

    static void save(Context c, String what, List<AccessibilityNodeInfo> roots) {
        StringBuilder sb = new StringBuilder();
        sb.append("حارس التجوال — تقرير تشخيص\n");
        sb.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())).append('\n');
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(" · Android ").append(Build.VERSION.RELEASE)
                .append(" · ").append(Build.DISPLAY).append('\n');
        sb.append("العملية: ").append(what).append("\n\nالخطوات:\n");
        synchronized (GuardService.trail) { for (String t : GuardService.trail) sb.append(t).append('\n'); }
        sb.append('\n');
        int[] lines = {0};
        for (AccessibilityNodeInfo r : roots) {
            sb.append("== ").append(r.getPackageName()).append(" ==\n");
            dump(r, 0, sb, lines);
        }
        try (FileOutputStream o = new FileOutputStream(file(c))) {
            o.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private static void dump(AccessibilityNodeInfo n, int d, StringBuilder sb, int[] lines) {
        if (n == null || d > 30 || lines[0] > 500) return;
        lines[0]++;
        for (int i = 0; i < d; i++) sb.append("  ");
        CharSequence cls = n.getClassName();
        String c = cls == null ? "?" : cls.toString();
        sb.append(c.substring(c.lastIndexOf('.') + 1));
        if (n.getText() != null && n.getText().length() > 0) sb.append(" «").append(n.getText()).append('»');
        if (n.getContentDescription() != null && n.getContentDescription().length() > 0) sb.append(" [").append(n.getContentDescription()).append(']');
        if (n.getViewIdResourceName() != null) sb.append(" #").append(n.getViewIdResourceName().replaceAll(".*:id/", ""));
        if (n.isCheckable()) sb.append(n.isChecked() ? " ☑" : " ☐");
        if (n.isClickable()) sb.append(" (ضغط)");
        if (n.isScrollable()) sb.append(" (تمرير)");
        if (!n.isEnabled()) sb.append(" (معطّل)");
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        sb.append(" ").append(r.top).append('\n');
        for (int i = 0; i < n.getChildCount(); i++) dump(n.getChild(i), d + 1, sb, lines);
    }

    static String read(Context c) {
        try { return new String(Files.readAllBytes(file(c).toPath()), StandardCharsets.UTF_8); }
        catch (Exception e) { return null; }
    }
}
