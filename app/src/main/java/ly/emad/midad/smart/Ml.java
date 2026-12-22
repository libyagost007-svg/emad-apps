package ly.emad.midad.smart;

/** Finds the ML Kit implementation (smart.ml.MlKit) at run time so the rest of smart compiles without ML Kit. */
public final class Ml {
    private Ml() { }
    private static MlBridge inst;
    private static boolean tried;

    public static synchronized MlBridge get() {
        if (!tried) {
            tried = true;
            try { inst = (MlBridge) Class.forName("ly.emad.midad.smart.ml.MlKit").getDeclaredConstructor().newInstance(); }
            catch (Throwable e) { inst = null; }
        }
        return inst;
    }

    public static final String MISSING = "هذه الميزة غير متاحة في هذه النسخة";
}
