package ly.emad.idara;

import static org.junit.Assert.*;

import org.junit.Test;

/** قراءة قائمة خدمات إمكانية الوصول: نعرفوا خدمة حارس/سُبات القدام من غير ما نخلطوها بخدمة إدارة. */
public class CoexistLogicTest {
    @Test public void findsOldServices() {
        String l = "ly.emad.idara/ly.emad.roam.GuardService:ly.emad.roam/ly.emad.roam.GuardService:ly.emad.subat/ly.emad.subat.Hand";
        assertTrue(Coexist.servicesContain(l, Coexist.OLD_ROAM));
        assertTrue(Coexist.servicesContain(l, Coexist.OLD_SUBAT));
        assertTrue(Coexist.servicesContain(l, "ly.emad.idara"));
    }

    @Test public void idaraServiceIsNotTheOldOne() {
        // خدمة إدارة اسم كلاسها ly.emad.roam.GuardService، لكن حزمتها ly.emad.idara: ما تتحسبش «حارس القديم»
        String l = "ly.emad.idara/ly.emad.roam.GuardService";
        assertFalse(Coexist.servicesContain(l, Coexist.OLD_ROAM));
        assertFalse(Coexist.servicesContain(l, Coexist.OLD_SUBAT));
    }

    @Test public void emptyAndNull() {
        assertFalse(Coexist.servicesContain(null, Coexist.OLD_ROAM));
        assertFalse(Coexist.servicesContain("", Coexist.OLD_ROAM));
        assertFalse(Coexist.servicesContain("ly.emad.roamx/x.Y", Coexist.OLD_ROAM));
        assertFalse(Coexist.servicesContain("a/b", null));
    }

    @Test public void labels() {
        assertEquals("إدارة يخدمه", Coexist.label(Coexist.IDARA));
        assertEquals("القديم يخدمه", Coexist.label(Coexist.OLD));
        assertEquals("الاثنين", Coexist.label(Coexist.BOTH));
    }
}
