package ly.emad.laqta.lab;

import static ly.emad.laqta.lab.Lab.*;
import static org.junit.Assert.*;
import ai.onnxruntime.*;
import android.graphics.*;
import android.os.Debug;
import java.io.*;
import java.nio.*;
import java.util.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.*;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class AiTest {
    static OrtSession open(String f) throws Exception { OrtSession.SessionOptions o = new OrtSession.SessionOptions(); o.setIntraOpNumThreads(2); return OrtEnvironment.getEnvironment().createSession(IN + f, o); }
    static float[] chw(Bitmap b, int n) { Bitmap s = Bitmap.createScaledBitmap(b, n, n, true); int[] p = new int[n * n]; s.getPixels(p, 0, n, 0, 0, n, n); float[] f = new float[3 * n * n]; for (int i = 0; i < p.length; i++) { f[i] = ((p[i] >> 16) & 255) / 255f; f[n * n + i] = ((p[i] >> 8) & 255) / 255f; f[2 * n * n + i] = (p[i] & 255) / 255f; } return f; }
    @Test public void cut() throws Exception {
        int n = 320; double worst = 1; OrtSession s = open("u2netp.onnx");
        for (String name : new String[]{"handbag", "watch", "running_shoe", "headphone"}) {
            Bitmap im = BitmapFactory.decodeFile(IN + name + ".jpg"), gt = BitmapFactory.decodeFile(IN + name + ".mask.png"); int x0 = 9999, y0 = 9999, x1 = 0, y1 = 0;
            for (int y = 0; y < gt.getHeight(); y += 4) for (int x = 0; x < gt.getWidth(); x += 4) if ((gt.getPixel(x, y) & 255) > 127) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
            int m = (int) (.12 * Math.max(x1 - x0, y1 - y0)); x0 = Math.max(0, x0 - m); y0 = Math.max(0, y0 - m); x1 = Math.min(gt.getWidth(), x1 + m); y1 = Math.min(gt.getHeight(), y1 + m);
            float[] f = chw(Bitmap.createBitmap(im, x0, y0, x1 - x0, y1 - y0), n); float[] me = {.485f, .456f, .406f}, sd = {.229f, .224f, .225f}; for (int c = 0; c < 3; c++) for (int i = 0; i < n * n; i++) f[c * n * n + i] = (f[c * n * n + i] - me[c]) / sd[c];
            long t = System.nanoTime(); float[][] o; try (OnnxTensor in = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(f), new long[]{1, 3, n, n}); OrtSession.Result r = s.run(Map.of(s.getInputNames().iterator().next(), in))) { o = ((float[][][][]) r.get(0).getValue())[0][0]; }
            long ms = (System.nanoTime() - t) / 1000000; Bitmap g = Bitmap.createScaledBitmap(Bitmap.createBitmap(gt, x0, y0, x1 - x0, y1 - y0), n, n, true); int I = 0, U = 0; for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { boolean a = o[y][x] > .5, b = (g.getPixel(x, y) & 255) > 127; if (a && b) I++; if (a || b) U++; }
            double iou = I / (double) U; worst = Math.min(worst, iou); log("cut", "img", name, "iou", iou, "ms", ms);
        }
        assertTrue(worst > .85);
    }
    @Test public void erase() throws Exception {
        if (!new File(IN + "migan.onnx").exists()) { log("erase", "SKIPPED", "no model"); return; }
        int n = 512; OrtSession s = open("migan.onnx"); Bitmap im = BitmapFactory.decodeFile(IN + "erase.png"), mk = BitmapFactory.decodeFile(IN + "erase_mask.png"); float[] c = chw(im, n), k = chw(mk, n), f = new float[4 * n * n];
        for (int i = 0; i < n * n; i++) { float h = k[i] > .5 ? 1 : 0; f[i] = .5f - h; for (int j = 0; j < 3; j++) f[(j + 1) * n * n + i] = (c[j * n * n + i] * 2 - 1) * (1 - h); }
        long t = System.nanoTime(); float[][][] o; try (OnnxTensor in = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(f), new long[]{1, 4, n, n}); OrtSession.Result r = s.run(Map.of(s.getInputNames().iterator().next(), in))) { o = ((float[][][][]) r.get(0).getValue())[0]; }
        log("erase", "ms", (System.nanoTime() - t) / 1000000, "nativeHeapMB", Debug.getNativeHeapAllocatedSize() >> 20);
        int[] p = new int[n * n]; for (int i = 0; i < n * n; i++) { int q = 255; for (int j = 0; j < 3; j++) { float v = k[i] > .5 ? (o[j][i / n][i % n] + 1) / 2 : c[j * n * n + i]; q = q << 8 | Math.max(0, Math.min(255, Math.round(v * 255))); } p[i] = q; }
        try (OutputStream u = new FileOutputStream(out("erase_out.png"))) { Bitmap.createBitmap(p, n, n, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, u); }
    }
}
