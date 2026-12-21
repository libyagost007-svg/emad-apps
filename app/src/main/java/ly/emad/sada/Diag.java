package ly.emad.sada;

import android.content.Context;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Locale;

/** محلّل أخطاء/تشخيص بسيط: يسجّل أحداث التسجيل في ملف لعرضها ومشاركتها. */
public class Diag {

    private static final int MAX = 24000; // حد حجم السجل
    private static final SimpleDateFormat TF = new SimpleDateFormat("HH:mm:ss", Locale.US);

    private static File file(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "diag.txt");
    }

    public static synchronized void log(Context c, String tag, String msg) {
        try { android.util.Log.i("SadaDiag", "[" + tag + "] " + msg); } catch (Throwable ignore) {}
        try {
            File f = file(c);
            String old = f.exists() ? Io.readText(f) : "";
            String line = TF.format(System.currentTimeMillis()) + "  [" + tag + "] " + msg + "\n";
            String out = old + line;
            if (out.length() > MAX) out = out.substring(out.length() - MAX);
            Io.writeText(f, out);
        } catch (Exception ignore) {}
    }

    public static synchronized String read(Context c) {
        try {
            File f = file(c);
            if (!f.exists()) return "لا يوجد سجل بعد. سجّل مكالمة ثم ارجع هنا.";
            String s = Io.readText(f);
            return s.isEmpty() ? "السجل فارغ." : s;
        } catch (Exception e) {
            return "تعذّر قراءة السجل: " + e;
        }
    }

    public static synchronized void clear(Context c) {
        try { file(c).delete(); } catch (Exception ignore) {}
    }
}
