package ly.emad.subat;

import static org.junit.Assert.*;

import java.util.Arrays;

import org.junit.Test;

public class CmdsTest {
    @Test public void safety() {
        assertTrue(Cmds.safe("com.facebook.katana"));
        assertTrue(Cmds.safe("com.zhiliaoapp.musically"));
        assertFalse("لا يجمّد نفسه", Cmds.safe("ly.emad.subat"));
        assertFalse("لا يجمّد Shizuku", Cmds.safe("moe.shizuku.privileged.api"));
        assertFalse(Cmds.safe("com.android.systemui"));
        assertFalse("يمنع حقن أوامر", Cmds.safe("com.x; rm -rf /"));
        assertFalse(Cmds.safe("com.x && reboot"));
        assertFalse(Cmds.safe("nodot"));
        assertFalse(Cmds.safe(""));
        assertFalse(Cmds.safe(null));
    }

    @Test public void freezeCommands() {
        assertEquals("am force-stop com.a.b; pm disable-user --user 0 com.a.b", Cmds.freeze("com.a.b"));
        assertEquals("pm enable --user 0 com.a.b", Cmds.unfreeze("com.a.b"));
    }

    @Test public void sleepCommands() {
        String s = Cmds.sleep("com.a.b");
        assertTrue(s.startsWith("am force-stop com.a.b"));
        assertTrue(s.contains("RUN_ANY_IN_BACKGROUND ignore"));
        assertTrue(s.contains("set-standby-bucket com.a.b restricted"));
        String w = Cmds.wake("com.a.b");
        assertTrue(w.contains("RUN_ANY_IN_BACKGROUND allow"));
        assertTrue(w.contains("set-standby-bucket com.a.b active"));
    }

    @Test public void batchSkipsUnsafe() {
        String b = Cmds.batch(Arrays.asList("com.a.b", "ly.emad.subat", "bad;cmd", "com.c.d"), true, true);
        assertEquals(Cmds.freeze("com.a.b") + "; " + Cmds.freeze("com.c.d"), b);
        assertEquals("", Cmds.batch(Arrays.asList("ly.emad.subat"), true, true));
        assertEquals(Cmds.wake("com.a.b"), Cmds.batch(Arrays.asList("com.a.b"), false, false));
    }
}
