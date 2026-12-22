package ly.emad.rasaili;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** اختبارات 1.17: كل رسالة واردة تعرف خطها (ومنه نغمته) حتى لو الجوال ما كتبش رقم الخط صح. */
public class V117Test {
    private static final List<Integer> TWO = Arrays.asList(3, 7);

    @Test public void lineFromTheBroadcastWinsWhenItIsAnActiveLine() {
        assertEquals(7, LineOf.pick(7, 3, TWO, 3, 3));
    }

    @Test public void missingOrStaleLineFallsBackToTheSimSlot() {
        assertEquals(3, LineOf.pick(-1, 3, TWO, 7, 7));
        assertEquals(3, LineOf.pick(12, 3, TWO, 7, 7)); // رقم خط قديم مش موجود
    }

    @Test public void withoutSlotUseTheLineTheSenderLastWroteOn() {
        assertEquals(7, LineOf.pick(-1, -1, TWO, 7, 3));
    }

    @Test public void thenTheDefaultSmsLineThenTheFirstLine() {
        assertEquals(3, LineOf.pick(-1, -1, TWO, -1, 3));
        assertEquals(3, LineOf.pick(-1, -1, TWO, -1, 99));
    }

    @Test public void aSingleLineIsAlwaysThatLine() {
        assertEquals(5, LineOf.pick(-1, -1, Collections.singletonList(5), 9, 9));
    }

    @Test public void noPhonePermissionKeepsWhatTheBroadcastSays() {
        assertEquals(4, LineOf.pick(4, -1, Collections.emptyList(), -1, -1));
        assertEquals(-1, LineOf.pick(-1, -1, Collections.emptyList(), -1, -1));
    }

    private static byte[] mmsNotification(String from) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        int[] head = {0x8C, 0x82, 0x98, 'x', 0, 0x8D, 0x90};
        for (int b : head) o.write(b);
        byte[] f = from.getBytes();
        o.write(0x89); o.write(f.length + 2); o.write(0x80); o.write(f, 0, f.length); o.write(0);
        int[] tail = {0x8A, 0x80, 0x8E, 0x02, 0x10, 0x00};
        for (int b : tail) o.write(b);
        return o.toByteArray();
    }

    @Test public void mmsSenderIsReadFromTheNotification() {
        assertEquals("0912000999", Receivers.MmsIn.mmsFrom(mmsNotification("0912000999/TYPE=PLMN")));
        assertEquals("+218912000999", Receivers.MmsIn.mmsFrom(mmsNotification("+218912000999")));
        assertNull(Receivers.MmsIn.mmsFrom(null));
        assertNull(Receivers.MmsIn.mmsFrom(new byte[]{(byte) 0x8C, (byte) 0x82}));
    }
}
