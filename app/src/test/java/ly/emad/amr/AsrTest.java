package ly.emad.amr;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** تنظيف كلام المحرك الداخلي وكشف الكلام في الصوت. */
public class AsrTest {
    @Test public void readsEngineConfidence() {
        float[] m = Asr.meta("\u00010.734 0.412\u0001 اتصل بخالد");
        assertNotNull(m);
        assertEquals(0.734f, m[0], 1e-4);
        assertEquals(0.412f, m[1], 1e-4);
        assertEquals(" اتصل بخالد", Asr.stripMeta("\u00010.734 0.412\u0001 اتصل بخالد"));
        assertNull(Asr.meta("اتصل بخالد"));
        assertEquals("اتصل بخالد", Asr.stripMeta("اتصل بخالد"));
    }

    @Test public void cleansPunctuationAndHallucinations() {
        assertEquals("اتصل بعبد العظيم", Asr.clean(" اتصل بعبد العظيم."));
        assertEquals("", Asr.clean("ترجمة نانسي قنقر"));
        assertEquals("", Asr.clean("[موسيقى]"));
        assertEquals("ابعت لوليد قوله نجي", Asr.clean("ابعت لوليد، قوله: «نجي»!"));
        assertEquals("", Asr.clean("اشتركوا في القناة"));
    }

    static float[] tone(int ms, float amp) {
        float[] f = new float[ms * 16];
        for (int i = 0; i < f.length; i++) f[i] = (float) (amp * Math.sin(i * 2 * Math.PI * 220 / 16000));
        return f;
    }

    static float[] cat(float[]... parts) {
        int n = 0; for (float[] p : parts) n += p.length;
        float[] o = new float[n]; int k = 0;
        for (float[] p : parts) { System.arraycopy(p, 0, o, k, p.length); k += p.length; }
        return o;
    }

    @Test public void silenceIsNoSpeech() {
        assertNull(Vad.trim(new float[16000 * 3], 16000 * 3));
        assertNull(Vad.trim(tone(3000, 0.002f), 48000)); // ضجة خفيفة
    }

    @Test public void trimsAroundSpeech() {
        float[] a = cat(new float[16000 * 2], tone(1500, 0.2f), new float[16000 * 2]);
        int[] c = Vad.trim(a, a.length);
        assertNotNull(c);
        assertTrue("البداية " + c[0], c[0] >= 16000 * 2 - 16 * 330 && c[0] <= 16000 * 2);
        assertTrue("النهاية " + c[1], c[1] >= 16000 * 2 + 16 * 1500 && c[1] <= 16000 * 2 + 16 * 1850);
    }

    @Test public void speechWithoutPausesIsKept() {
        float[] a = tone(3000, 0.2f);
        assertArrayEquals(new int[]{0, a.length}, Vad.trim(a, a.length));
    }

    @Test public void longSpeechSplitsAtPauses() {
        // 6 مهام كل وحدة 4 ثواني ووقفة نص ثانية بينهم = 26.5 ثانية
        java.util.List<float[]> ps = new java.util.ArrayList<>();
        ps.add(new float[8000]);
        for (int i = 0; i < 6; i++) { ps.add(tone(4000, 0.2f)); ps.add(new float[8000]); }
        float[] a = cat(ps.toArray(new float[0][]));
        java.util.List<int[]> c = Vad.chunks(a, 0, a.length, 16000 * 95 / 10, 16000 * 25);
        assertTrue("قطع: " + c.size(), c.size() >= 3);
        int prev = 0;
        for (int[] x : c) {
            assertEquals(prev, x[0]);
            assertTrue("قطعة طويلة: " + (x[1] - x[0]), x[1] - x[0] <= 16000 * 95 / 10);
            // القطع في الوقفة، مش في نص الكلام
            if (x[1] < a.length) assertTrue("قطع وسط كلام", Math.abs(a[x[1]]) < 1e-6);
            prev = x[1];
        }
        assertEquals(a.length, prev);
        // قصير: قطعة وحدة
        assertEquals(1, Vad.chunks(a, 0, 16000 * 5, 16000 * 95 / 10, 16000 * 25).size());
    }

    @Test public void noiseIsNotSpeech() {
        java.util.Random r = new java.util.Random(1);
        float[] brown = new float[16000 * 3]; float b = 0;
        for (int i = 0; i < brown.length; i++) { b = 0.97f * b + 0.03f * (r.nextFloat() * 2 - 1); brown[i] = b * 0.6f; }
        float[] white = new float[16000 * 3];
        for (int i = 0; i < white.length; i++) white[i] = (r.nextFloat() * 2 - 1) * 0.1f;
        assertTrue(Vad.voicedRatio(brown, 0, brown.length) < Vad.MIN_VOICED);
        assertTrue(Vad.voicedRatio(white, 0, white.length) < Vad.MIN_VOICED);
        // صوت فيه رنة (حرف متحرك بتوافقيات) + ضجة خفيفة
        float[] v = new float[16000 * 2];
        double ph = 0;
        for (int i = 0; i < v.length; i++) {
            ph += 2 * Math.PI * (130 + 20 * Math.sin(i / 3000.0)) / 16000.0;
            double x = 0; for (int h = 1; h <= 10; h++) x += Math.sin(h * ph) / h;
            v[i] = (float) (0.15 * x) + (r.nextFloat() * 2 - 1) * 0.01f;
        }
        assertTrue("رنة: " + Vad.voicedRatio(v, 0, v.length), Vad.voicedRatio(v, 0, v.length) > 0.5f);
    }

    /** خيوط المحرك ما توصلش لعدد الأنوية: التلفون (8) ياخذ 4 مش 6 (3.1 كانت تعلق لما التلفون مشغول). */
    @Test public void threadsLeaveCoresFree() {
        assertEquals(4, Asr.threadsFor(8));
        assertEquals(4, Asr.threadsFor(12));
        assertEquals(3, Asr.threadsFor(6));
        assertEquals(2, Asr.threadsFor(4));
        assertEquals(1, Asr.threadsFor(2));
        assertEquals(1, Asr.threadsFor(1));
    }
}
