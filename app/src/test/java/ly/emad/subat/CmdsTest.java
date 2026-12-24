package ly.emad.subat;

import static org.junit.Assert.*;

import org.junit.Test;

public class CmdsTest {
    @Test public void safety() {
        assertTrue(Cmds.safe("com.facebook.katana"));
        assertTrue(Cmds.safe("com.zhiliaoapp.musically"));
        assertFalse("لا ينوّم نفسه", Cmds.safe("ly.emad.subat"));
        assertFalse(Cmds.safe("com.android.systemui"));
        assertFalse(Cmds.safe("com.android.settings"));
        assertFalse(Cmds.safe("com.x; rm -rf /"));
        assertFalse(Cmds.safe("nodot"));
        assertFalse(Cmds.safe(""));
        assertFalse(Cmds.safe(null));
    }
}
