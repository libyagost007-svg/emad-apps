package ly.emad.amr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * كلام ليبي عادي كما يقوله واحد ماسك تلفونه: تردد («اممم»، «يعني»)، أوامر مركبة، «عيّط/دقلي/كلملي»،
 * وأخطاء المحرك الداخلي في الإملاء والتقسيم — كلها لازم توصل للأمر الصحيح والشخص الصحيح من 2500 اسم.
 */
public class LibyanTest {
    static Who who;
    static synchronized Who who() {
        if (who != null) return who;
        List<String> n = new ArrayList<>(Arrays.asList("عبدالعظيم", "عبودي", "وليد صميدة", "وليد سالم", "خالد الشريف", "خالد", "ماما", "سارة",
                "الحاج سالم", "أحمد الفيتوري", "محمد بكار", "حمودة", "عبدالسلام", "عبدالله", "ابوبكر الفيتوري", "عبد الحميد", "عبدالعزيز",
                "وليد الصميدعي", "وليد سعيد", "مفتاح بوزيد", "فرج العقوري", "خالتي فاطمة", "سالم"));
        java.util.Random r = new java.util.Random(11);
        String[] f = {"محمد", "أحمد", "علي", "عبد الله", "خالد", "سالم", "عمر", "مصطفى", "طارق", "وائل", "بشير", "سارة", "فاطمة", "عادل", "فرج"};
        String[] l = {"الشريف", "العبيدي", "المسماري", "الفيتوري", "البرعصي", "الحاسي", "العقوري", "المغربي", "بوزيد", "الشغل"};
        while (n.size() < 2500) n.add(f[r.nextInt(f.length)] + " " + l[r.nextInt(l.length)] + " " + n.size());
        return who = new Who(n);
    }

    /** كل الأوامر في lab/cases.tsv (مكتوبة صح) لازم تنفهم صح. */
    @Test public void allLabCasesTyped() throws Exception {
        List<String> lines = Files.readAllLines(Paths.get("../lab/cases.tsv"), StandardCharsets.UTF_8);
        int n = 0;
        for (String line : lines) {
            if (line.isBlank()) continue;
            String[] e = line.split("\t");
            n++;
            if (e[2].equals("ANS")) { assertEquals(e[1], e[4], Cmd.answer(e[1]).name()); continue; }
            Cmd c = Cmd.parse(e[1], who().index::words, 0).get(0);
            assertEquals(e[1], e[2], c.type.name());
            if (!e[3].equals("-")) assertEquals(e[1], e[3], c.channel.name());
            if (e[2].equals("CALL") || e[2].equals("SEND")) {
                Who.Hit h = who().find(c.whoFull != null && who().find(c.whoFull) != null ? c.whoFull : c.who);
                assertTrue(e[1] + " → " + c.who, h != null && Cmd.norm(h.name).equals(Cmd.norm(e[4])));
            }
        }
        assertTrue(n >= 50);
    }

    static Cmd heard(String whisper) { return Cmd.parse(Heal.fix(whisper, who().index::words), who().index::words, 0).get(0); }

    static void call(String whisper, String contact) {
        Cmd c = heard(whisper);
        assertEquals(whisper, Cmd.Type.CALL, c.type);
        Who.Hit h = who().find(c.whoFull != null && who().find(c.whoFull) != null ? c.whoFull : c.who);
        assertTrue(whisper + " → " + c.who + " → " + h, h != null && Cmd.norm(h.name).equals(Cmd.norm(contact)));
    }

    /** نصوص حقيقية طلعها Whisper من تسجيلات المختبر. */
    @Test public void repairsWhisperSpelling() {
        call("التصل بعبد العظيم.", "عبدالعظيم");
        call("اتصل بعبد العظيمي.", "عبدالعظيم");
        call("دقى على عبودي.", "عبودي");
        call("كلما احمد الفتوري.", "أحمد الفيتوري");
        Cmd s = heard("افتحوا تساب وبعت رسالة لوليد سميدة قوله نجي بعد شوي.");
        assertEquals(Cmd.Type.SEND, s.type);
        assertEquals(Cmd.Channel.WHATSAPP, s.channel);
        assertEquals("وليد صميدة", who().find(s.who).name);
        Cmd m = heard("ابعت مسجل سارة قولها نكلمك بعدين.");
        assertEquals(Cmd.Type.SEND, m.type);
        assertEquals(Cmd.Channel.SMS, m.channel);
        assertEquals("سارة", who().find(m.who).name);
        assertEquals("نكلمك بعدين", m.text);
        Cmd a = heard("حطم نبه الساعة ستة الصبح");
        assertEquals(Cmd.Type.ALARM, a.type);
        Cmd k = heard("ابعت لخالد شريف على الواتس ان نتأخر ربع ساعة");
        assertEquals("خالد الشريف", who().find(k.who).name);
    }

    /** التصليح ما يخربش كلام سليم ولا نص الرسالة. */
    @Test public void repairLeavesGoodSpeechAlone() {
        for (String ok : new String[]{"ابعت لعبد العظيم على الواتس قوله السلام عليكم", "اتصل بأبو بكر", "افتح الواتساب",
                "ابعت لماما قولها افتح الباب", "قول لسارة نجيك بعد شوية"}) {
            String f = Heal.fix(ok, who().index::words);
            assertEquals(ok, Cmd.norm(ok).replace(" ", ""), Cmd.norm(f).replace(" ", ""));
        }
    }

    /** «افتح واتساب واتصل بفلان» وبدون «و»: مكالمة واتساب، مش «تطبيق اسمه واتساب اتصل بفلان». */
    @Test public void compoundOpenThenCall() {
        for (String s : new String[]{"افتح واتساب واتصل بوليد صميدة", "افتح واتساب اتصل بوليد صميدة", "افتح الواتساب وكلم وليد صميدة", "افتح الواتس ودق على وليد صميدة"}) {
            List<Cmd> l = Cmd.parse(s, who().index::words, 0);
            assertEquals(s, 1, l.size());
            assertEquals(s, Cmd.Type.CALL, l.get(0).type);
            assertEquals(s, Cmd.Channel.WHATSAPP_CALL, l.get(0).channel);
        }
        List<Cmd> two = Cmd.parse("شغل الكشاف وطفي الواي فاي", who().index::words, 0);
        assertEquals(2, two.size());
        // فعل داخل نص الرسالة ما يقسمش الأمر
        List<Cmd> msg = Cmd.parse("ابعت لخالد قوله اتصل بي بعدين", who().index::words, 0);
        assertEquals(1, msg.size());
        assertEquals("اتصل بي بعدين", msg.get(0).text);
    }

    /** جواب «نرسل ولا لا؟» كما يطلع من المحرك الداخلي (كلمة قصيرة ناقصة). */
    @Test public void confirmAnswersFromEngine() {
        for (String y : new String[]{"ارسل.", "أرسل", "أفسل", "إرسل", "أيوه ابعته.", "بح.", "باهي", "ايه", "هيا ابعتها"})
            assertEquals(y, Cmd.Answer.YES, Heal.answer(y));
        for (String n : new String[]{"ل.", "لا", "للخلص.", "ليلة خلاصة.", "لماذا تبعش", "لا لا", "لا ما تبعتش"})
            assertEquals(n, Cmd.Answer.NO, Heal.answer(n));
        for (String u : new String[]{"افتح الواتساب", "ذهي", "شكرا"})
            assertEquals(u, Cmd.Answer.UNCLEAR, Heal.answer(u));
    }
}
