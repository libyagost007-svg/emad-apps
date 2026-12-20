package ly.emad.rasad;

/**
 * يولّد الإشارتين بالحساب (بدون ملفات صوت):
 * - الضياع: ثلاث نغمات هابطة حادّة، تتكرر مرتين — تحذير.
 * - العودة: أربع نغمات صاعدة ناعمة مثل الجرس — اطمئنان.
 * الفرق في الاتجاه (هبوط/صعود) والطابع (حاد/ناعم) يكفي للتمييز بدون النظر للشاشة.
 */
final class Tones {
    static final int RATE = 44100;
    // الضياع: لا (A5) ← مي (E5) ← لا (A4) ، مرتين
    static final double[] LOSS = {880, 659.25, 440, 0, 880, 659.25, 440};
    // العودة: دو ← مي ← صول ← دو العليا
    static final double[] RESTORE = {523.25, 659.25, 783.99, 1046.5};

    static short[] loss() { return render(LOSS, 0.17, 0.03, true); }
    static short[] restore() { return render(RESTORE, 0.13, 0.0, false); }

    /** sharp=true: موجة غنية بالتوافقيات (حادة). false: جرس ناعم يخفت تدريجيًا. */
    static short[] render(double[] notes, double noteSec, double gapSec, boolean sharp) {
        int noteN = (int) (RATE * noteSec), gapN = (int) (RATE * gapSec);
        int tail = sharp ? 0 : (int) (RATE * 0.45); // الجرس يرنّ بعد آخر نغمة
        int total = notes.length * (noteN + gapN) + tail;
        short[] out = new short[total];
        int pos = 0;
        for (int k = 0; k < notes.length; k++) {
            double f = notes[k];
            int len = noteN + (k == notes.length - 1 ? tail : 0);
            for (int i = 0; i < len && pos + i < total; i++) {
                if (f <= 0) continue;
                double t = (double) i / RATE;
                double v;
                if (sharp) {
                    // ثلاث توافقيات فردية تقرّب الموجة المربعة: صوت إنذار واضح
                    v = Math.sin(2 * Math.PI * f * t) + Math.sin(6 * Math.PI * f * t) / 3 + Math.sin(10 * Math.PI * f * t) / 5;
                    v *= 0.62;
                    double a = Math.min(1, i / (RATE * 0.005)) * Math.min(1, (len - i) / (RATE * 0.012));
                    v *= a;
                } else {
                    v = Math.sin(2 * Math.PI * f * t) * 0.8 + Math.sin(4 * Math.PI * f * t) * 0.12;
                    v *= Math.min(1, i / (RATE * 0.004)) * Math.exp(-t * (k == notes.length - 1 ? 3.2 : 7.0));
                }
                int s = pos + i;
                double mixed = out[s] / 32767.0 + v * 0.85;
                out[s] = (short) Math.round(Math.max(-1, Math.min(1, mixed)) * 32767);
            }
            pos += noteN + gapN;
        }
        return out;
    }

    /** تردد تقريبي لقطعة من الصوت بعدّ مرات عبور الصفر (للاختبار). */
    static double freqAt(short[] pcm, double fromSec, double lenSec) {
        int a = (int) (fromSec * RATE), b = Math.min(pcm.length, a + (int) (lenSec * RATE));
        int crossings = 0;
        for (int i = a + 1; i < b; i++) if ((pcm[i - 1] < 0) != (pcm[i] < 0)) crossings++;
        return crossings / 2.0 / ((b - a) / (double) RATE);
    }
}
