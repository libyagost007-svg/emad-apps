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

    @Test public void pairCodes() {
        assertEquals("123456", Cmds.pairCode("123456"));
        assertEquals("123456", Cmds.pairCode(" 123 456 "));
        assertEquals("123456", Cmds.pairCode("\u0661\u0662\u0663\u0664\u0665\u0666"));
        assertNull(Cmds.pairCode("12345"));
        assertNull(Cmds.pairCode("1234567"));
        assertNull(Cmds.pairCode("12a456"));
        assertNull(Cmds.pairCode(null));
    }

    @Test public void lanIps() {
        assertEquals("192.168.1.5", Cmds.lanIp(Arrays.asList("100.64.2.1", "192.168.1.5")));
        assertEquals("10.0.0.7", Cmds.lanIp(Arrays.asList("10.0.0.7")));
        assertEquals("172.20.1.2", Cmds.lanIp(Arrays.asList("172.50.1.1", "172.20.1.2")));
        assertNull(Cmds.lanIp(Arrays.asList("100.64.2.1", "8.8.8.8")));
    }

    @Test public void shellId() {
        assertTrue(Cmds.isShell("uid=2000(shell) gid=2000(shell) groups=..."));
        assertFalse(Cmds.isShell("uid=10245(u0_a245)"));
        assertFalse(Cmds.isShell(""));
    }

    @Test public void pkgListParsing() {
        java.util.Map<String, Integer> m = Cmds.pkgList("package:com.facebook.katana uid:10245\npackage:com.whatsapp uid:10120,1010120\n\npackage:com.x.y\njunk line\n");
        assertEquals(Integer.valueOf(10245), m.get("com.facebook.katana"));
        assertEquals(Integer.valueOf(10120), m.get("com.whatsapp"));
        assertEquals(Integer.valueOf(-1), m.get("com.x.y"));
        assertFalse(m.containsKey("junk"));
        java.util.Map<String, Integer> w = Cmds.pkgList("package:com.whatsapp uid:10120");
        assertEquals(Integer.valueOf(10120), w.get("com.whatsapp"));
        assertTrue(Cmds.pkgList(null).isEmpty());
    }
}
