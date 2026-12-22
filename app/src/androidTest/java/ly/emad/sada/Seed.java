package ly.emad.sada;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;

import androidx.test.platform.app.InstrumentationRegistry;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** أدوات مشتركة للاختبارات: تطبيق الهدف، ملفات الأصوات، تسجيلات تجريبية، لقطات شاشة. */
final class Seed {
    private Seed() {}

    static Context app() { return InstrumentationRegistry.getInstrumentation().getTargetContext(); }

    /** ينسخ ملف من أصول الاختبار لمجلد مؤقت ويرجع المسار. */
    static File asset(String name) throws Exception {
        File out = new File(app().getCacheDir(), "t_" + name);
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name);
             OutputStream o = new FileOutputStream(out)) {
            byte[] b = new byte[65536]; int r;
            while ((r = in.read(b)) > 0) o.write(b, 0, r);
        }
        return out;
    }

    /** صوت فيه نغمات متغيرة (شبه كلام) بطول ms. */
    static AudioEdit.Pcm tone(long ms, int rate) {
        int n = (int) (ms * rate / 1000);
        short[] s = new short[n];
        for (int i = 0; i < n; i++) {
            double t = (double) i / rate;
            double f = 220 + 180 * Math.sin(2 * Math.PI * 0.7 * t);
            double env = 0.6 + 0.4 * Math.sin(2 * Math.PI * 3 * t);
            s[i] = (short) (9000 * env * Math.sin(2 * Math.PI * f * t) + 2500 * Math.sin(2 * Math.PI * 3 * f * t));
        }
        return new AudioEdit.Pcm(s, rate);
    }

    /** يضيف تسجيل للمكتبة من صوت جاهز. */
    static Rec rec(Store st, AudioEdit.Pcm p, String name, String number, String source, boolean incoming, long time) throws Exception {
        File f = new File(st.recDir(), "seed_" + System.nanoTime() + "." + AudioEdit.ext(Store.FMT_OPUS));
        AudioEdit.encode(p, f, Store.FMT_OPUS, 24000);
        Rec r = new Rec();
        r.file = f.getAbsolutePath();
        r.name = name;
        r.number = number;
        r.source = source;
        r.line = "خط تجوال";
        r.incoming = incoming;
        r.time = time;
        r.durationMs = p.durationMs();
        r.sizeBytes = f.length();
        st.add(r);
        return r;
    }

    static void wipe(Store st) {
        for (Rec r : st.all()) st.delete(r);
    }

    /** لقطة شاشة تنحفظ في ملفات التطبيق الخارجية (يسحبها سكربت المحاكي). */
    static void shot(String name) {
        SystemClock.sleep(700);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        Bitmap b = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        if (b == null) return;
        File d = new File(app().getExternalFilesDir(null), "shots");
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 90, o);
        } catch (Exception ignore) {}
    }
}
