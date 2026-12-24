package ly.emad.midad.app;

import static org.junit.Assert.*;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

import ly.emad.midad.core.Prefs;

/** 3.1.6 his words «لما نحفظ تغيير يقولي لايوجد شي للحفظ»: a switch, slider or choice on a settings page whose key the draft
 *  doesn't know changes nothing and «حفظ» finds nothing to save. Every key that a page writes must be known. */
public class PageKeysTest {
    @Test public void everyPageKeyIsKnown() throws Exception {
        Pattern p = Pattern.compile("(?:\\bsw|\\bslider|\\bchoice|d\\.put)\\(\\s*Prefs\\.([A-Z_0-9]+)");
        List<String> missing = new ArrayList<>();
        int seen = 0;
        File dir = new File("src/main/java/ly/emad/midad/app");
        for (File f : dir.listFiles()) {
            if (!f.getName().endsWith(".java")) continue;
            Matcher m = p.matcher(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            while (m.find()) {
                Field fl = Prefs.class.getField(m.group(1));
                String key = (String) fl.get(null);
                seen++;
                if (!Keys.known(key)) missing.add(f.getName() + ": Prefs." + m.group(1) + " (" + key + ")");
            }
        }
        assertTrue("the pages were read (" + seen + " keys)", seen > 30);
        assertTrue("keys the draft ignores: " + missing, missing.isEmpty());
    }

    @Test public void theFourFromHisReportSave() {
        for (String k : new String[]{Prefs.EDIT_ROW, Prefs.CLIP_LOCK, Prefs.FONT, Prefs.ACCENT}) assertTrue(k, Keys.known(k));
        Draft d = new Draft(new java.util.HashMap<>());
        d.put(Prefs.EDIT_ROW, false);
        assertTrue("turning the pills off is a change to save", d.dirty());
        assertEquals(java.util.Collections.singletonList(Prefs.EDIT_ROW), d.dirtyKeys());
        assertFalse(d.b(Prefs.EDIT_ROW, true));
    }
}
