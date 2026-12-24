package ly.emad.subat;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** أسماء الحزم المسموح تنويمها. منطق خالص يُختبر على الحاسوب. */
final class Cmds {
    private Cmds() { }

    private static final Pattern PKG = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+");

    /** حزم لا تُنوَّم أبدًا مهما اختار المستخدم. */
    static final Set<String> NEVER = new HashSet<>();
    static {
        NEVER.add("ly.emad.subat");
        NEVER.add("ly.emad.idara");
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
}
