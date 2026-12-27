package ly.emad.roam;

/** نسخة الاختبار أم نسخة التثبيت؟ */
public final class BuildInfo {
    public static volatile boolean DEBUG;
    private BuildInfo() { }
    public static void read(android.content.Context c) { DEBUG = (c.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0; }
}
