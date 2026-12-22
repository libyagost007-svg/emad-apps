package ly.emad.amr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

/** نصوص طلعت فعلاً من المحرك (المختبر والمحاكي) لكلام طبيعي بتردد ومجاملات: لازم تتفهم صح. */
public class NaturalSpeechTest {

    static List<Cmd> heard(String whisper) {
        Who w = LibyanTest.who();
        return Cmd.parse(Heal.fix(whisper, w.index::words), w.index::words, 0);
    }

    static void call(String whisper, String name) {
        List<Cmd> l = heard(whisper);
        assertFalse(whisper, l.isEmpty());
        assertEquals(whisper + " → " + Heal.fix(whisper, LibyanTest.who().index::words), Cmd.Type.CALL, l.get(0).type);
        Who.Hit h = LibyanTest.who().find(l.get(0).who);
        assertNotNull(whisper, h);
        assertEquals(whisper, Cmd.norm(name), Cmd.norm(h.name));
    }

    @Test public void fillersGluedToTheVerb() {
        call("طيب ودقلي على عبودي", "عبودي");
        call("اعتلعبودي", "عبودي");
        call("اعطل عبودي", "عبودي");
        call("التصلة بعبد العظيم", "عبدالعظيم");
        call("يا خوي اتصل بماما لو سمحت", "ماما");
        call("اتصل بعبودي لا قصدي بخالتي فاطمة", "خالتي فاطمة");
        assertEquals(Cmd.Type.TOGGLE, heard("امشغل الوايثي بسرعة").get(0).type);
        assertEquals(Cmd.Type.TOGGLE, heard("يخوي تفي الوايثاء").get(0).type);
    }

    @Test public void answersTheEngineMishears() {
        assertEquals(Cmd.Answer.YES, Heal.answer("أيها الرسل"));
        assertEquals(Cmd.Answer.NO, Heal.answer("لماذا تبعت"));
        assertEquals(Cmd.Answer.YES, Heal.answer("أفسل"));
        assertEquals(Cmd.Answer.NO, Heal.answer("لا ما تبعتش"));
    }

    @Test public void threeTasksAsTheEngineHeardThem() {
        for (String s : new String[]{
                "ابعت لما ما قولها وصل والتلخالد الشريف قوله نجي بعد شوي والتصل بعبد العظيم",
                "ابعت لماما قولها وصل والطلخالد الشريف قوله نجي بعد شوي والتصل بعبد العظيم"}) {
            List<Cmd> l = heard(s);
            assertEquals(s, 3, l.size());
            assertEquals(Cmd.Type.SEND, l.get(0).type);
            assertEquals(Cmd.Type.SEND, l.get(1).type);
            assertEquals(Cmd.Type.CALL, l.get(2).type);
            assertEquals("وصل", l.get(0).text);
        }
    }
}
