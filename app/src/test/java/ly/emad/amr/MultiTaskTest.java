package ly.emad.amr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** جملة وحدة فيها 3 لين 10 مهام، بكلام طبيعي زي ما يحكي واحد من بنغازي. */
public class MultiTaskTest {

    static List<Cmd> all(String s) { return Cmd.parse(s, CmdTest.NAMES, CmdTest.NOW); }

    static String sig(List<Cmd> l) {
        List<String> o = new ArrayList<>();
        for (Cmd c : l) o.add(c.type + (c.who != null ? ":" + c.who : "") + (c.toggle != null ? ":" + c.toggle : "") + (c.app != null ? ":" + c.app : ""));
        return String.join(" | ", o);
    }

    static void expect(String s, String... types) {
        List<Cmd> l = all(s);
        assertEquals("«" + s + "» → " + sig(l), types.length, l.size());
        for (int i = 0; i < types.length; i++) assertTrue("«" + s + "» → " + sig(l) + " (المهمة " + (i + 1) + " لازم " + types[i] + ")", sig(l).split(" \\| ")[i].startsWith(types[i]));
    }

    @Test public void messageThenCall() {
        List<Cmd> l = all("ابعت لخالد قوله نجي بعد شوية واتصل بأحمد علي");
        assertEquals(sig(l), 2, l.size());
        assertEquals(Cmd.Type.SEND, l.get(0).type);
        assertEquals("خالد", l.get(0).who);
        assertEquals("نجي بعد شوية", l.get(0).text);
        assertEquals(Cmd.Type.CALL, l.get(1).type);
        assertEquals("أحمد علي", l.get(1).who);
    }

    @Test public void messageKeepsItsOwnAnd() {
        // «و» داخل الرسالة تبقى رسالة
        List<Cmd> l = all("ابعت لخالد قوله نجي بعد شوية ونتصل بيك");
        assertEquals(sig(l), 1, l.size());
        assertEquals("نجي بعد شوية ونتصل بيك", l.get(0).text);
        l = all("قول لسارة اتصلي بماما وقوليلها نجو بكرة");
        assertEquals(sig(l), 1, l.size());
        l = all("ابعت لوائل قوله شغل الكمبيوتر وابعتلي الملف");
        assertEquals(sig(l), 1, l.size());
    }

    @Test public void threeTasks() {
        expect("ابعت لخالد نتأخر شوية وابعت لسارة نجيك العشية واتصل بماما", "SEND:خالد", "SEND:سارة", "CALL:ماما");
        expect("ولع الواي فاي وطفي البلوتوث وابعت لحمودة وينك", "TOGGLE", "TOGGLE", "SEND:حمودة");
        expect("افتح الواتساب وابعت لخالد صباح الخير وبعدين اتصل بالحاج سالم", "SEND:خالد", "CALL:الحاج سالم");
    }

    @Test public void fourTasksWithFillers() {
        expect("امم ابعت لماما قولها وصلت يعني وابعت لبابا قوله العربية تمام واتصل بخالد الشريف وحطلي منبه الساعة ستة الصبح",
                "SEND:ماما", "SEND:بابا", "CALL:خالد الشريف", "ALARM");
    }

    @Test public void tenTasks() {
        String s = "ابعت لخالد صباح الخير وابعت لسارة نجيك بكرة وابعت لوائل الاجتماع تأجل وابعت لحمودة وينك"
                + " وابعت لماما وصلت الشغل وابعت لبابا نكلمك بعدين وولع البلوتوث وطفي الواي فاي"
                + " وحطلي منبه الساعة سبعة واتصل بأحمد علي";
        expect(s, "SEND:خالد", "SEND:سارة", "SEND:وائل", "SEND:حمودة", "SEND:ماما", "SEND:بابا", "TOGGLE", "TOGGLE", "ALARM", "CALL:أحمد علي");
        List<Cmd> l = all(s);
        assertEquals("الاجتماع تأجل", l.get(2).text);
        assertEquals("نكلمك بعدين", l.get(5).text);
    }

    @Test public void thenWords() {
        expect("اتصل بخالد وبعدين ابعت لسارة نتأخر ومن بعد افتح يوتيوب", "CALL:خالد", "SEND:سارة", "OPEN");
    }
}
