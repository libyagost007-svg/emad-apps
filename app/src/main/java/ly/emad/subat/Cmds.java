package ly.emad.subat;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** أوامر الشِل لكل وضع. منطق خالص يُختبر على الحاسوب. */
final class Cmds {
    private Cmds() { }

    /** أسماء حزم آمنة فقط: تمنع إدخال أي أمر غريب في الشِل. */
    private static final Pattern PKG = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+");

    /** حزم لا تُجمَّد أبدًا مهما اختار المستخدم. */
    static final Set<String> NEVER = new HashSet<>();
    static {
        NEVER.add("ly.emad.subat");
        NEVER.add("moe.shizuku.privileged.api");
        NEVER.add("com.android.systemui");
        NEVER.add("com.android.settings");
        NEVER.add("com.android.phone");
        NEVER.add("com.android.shell");
        NEVER.add("com.sec.android.app.launcher");
        NEVER.add("com.samsung.android.honeyboard");
        NEVER.add("com.google.android.gms");
        NEVER.add("com.android.vending");
    }

    static boolean safe(String pkg) {
        return pkg != null && PKG.matcher(pkg).matches() && !NEVER.contains(pkg);
    }

    /** تجميد كامل: يتوقف التطبيق كليًا وتختفي أيقونته، فلا يستهلك شيئًا. */
    static String freeze(String pkg) {
        return "am force-stop " + pkg + "; pm disable-user --user 0 " + pkg;
    }

    static String unfreeze(String pkg) {
        return "pm enable --user 0 " + pkg;
    }

    /** سكون عميق: إيقاف إجباري ومنع العمل في الخلفية ووضعه في الفئة المقيّدة. */
    static String sleep(String pkg) {
        return "am force-stop " + pkg
                + "; cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND ignore"
                + "; cmd appops set " + pkg + " RUN_IN_BACKGROUND ignore"
                + "; am set-standby-bucket " + pkg + " restricted";
    }

    static String wake(String pkg) {
        return "cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow"
                + "; cmd appops set " + pkg + " RUN_IN_BACKGROUND allow"
                + "; am set-standby-bucket " + pkg + " active";
    }

    /** يجمع أوامر عدة حزم في سكربت واحد، ويتجاهل غير الآمن منها. */
    static String batch(Collection<String> pkgs, boolean freezeMode, boolean on) {
        StringBuilder b = new StringBuilder();
        for (String p : pkgs) {
            if (!safe(p)) continue;
            String c = freezeMode ? (on ? freeze(p) : unfreeze(p)) : (on ? sleep(p) : wake(p));
            if (b.length() > 0) b.append("; ");
            b.append(c);
        }
        return b.toString();
    }

    /** رمز الإقران: ستة أرقام بالضبط (يقبل الأرقام العربية ويحوّلها). يرجع null إن لم يكن صالحًا. */
    static String pairCode(String raw) {
        if (raw == null) return null;
        StringBuilder b = new StringBuilder();
        for (char ch : raw.toCharArray()) {
            if (ch >= '0' && ch <= '9') b.append(ch);
            else if (ch >= '\u0660' && ch <= '\u0669') b.append((char) ('0' + ch - '\u0660'));
            else if (ch >= '\u06F0' && ch <= '\u06F9') b.append((char) ('0' + ch - '\u06F0'));
            else if (!Character.isWhitespace(ch) && ch != '-') return null;
        }
        return b.length() == 6 ? b.toString() : null;
    }

    /** يختار عنوان الشبكة المحلية (واي فاي) من قائمة عناوين IPv4. */
    static String lanIp(java.util.List<String> ips) {
        for (String ip : ips) {
            if (ip == null) continue;
            if (ip.startsWith("192.168.") || ip.startsWith("10.")) return ip;
            if (ip.startsWith("172.")) {
                try {
                    int second = Integer.parseInt(ip.split("\\.")[1]);
                    if (second >= 16 && second <= 31) return ip;
                } catch (RuntimeException ignored) { }
            }
        }
        return null;
    }

    /** هل مخرجات الأمر id تثبت صلاحية shell؟ */
    static boolean isShell(String idOutput) {
        return idOutput != null && (idOutput.contains("uid=2000") || idOutput.contains("uid=0("));
    }

    /** يحلل مخرجات «pm list packages -U»: كل سطر package:الحزمة uid:الرقم. يرجع الحزمة ← uid (أو -1). */
    static java.util.Map<String, Integer> pkgList(String out) {
        java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
        if (out == null) return m;
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("^package:(\\S+?)(?:\\s+uid:(\\d+)\\S*)?\\s*$");
        for (String l : out.split("\n")) {
            java.util.regex.Matcher x = p.matcher(l.trim());
            if (!x.matches()) continue;
            int uid = -1;
            if (x.group(2) != null) {
                try { uid = Integer.parseInt(x.group(2)); } catch (NumberFormatException ignored) { }
            }
            m.put(x.group(1), uid);
        }
        return m;
    }
}
