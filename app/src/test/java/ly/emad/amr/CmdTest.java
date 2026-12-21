package ly.emad.amr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/** أوامر باللهجة الليبية (المنطقة الشرقية): المتوقعة والغريبة. */
public class CmdTest {

    static final List<String> CONTACTS = Arrays.asList("خالد", "حمودة", "ماما", "أحمد علي", "عبد الله", "الحاج سالم", "خالد الشريف", "بابا", "سارة", "وائل");

    static final Cmd.Names NAMES = (nw, from) -> {
        int best = 0;
        for (String c : CONTACTS) {
            List<String> cw = Cmd.words(Cmd.norm(c));
            if (from + cw.size() > nw.size()) continue;
            boolean ok = true;
            for (int k = 0; k < cw.size(); k++) if (!nw.get(from + k).equals(cw.get(k))) { ok = false; break; }
            if (ok && cw.size() > best) best = cw.size();
        }
        return best;
    };

    /** الإثنين 21 ديسمبر 2026، الساعة 1:30 الظهر. */
    static final long NOW;
    static {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, 21, 13, 30, 0);
        c.set(Calendar.MILLISECOND, 0);
        NOW = c.getTimeInMillis();
    }

    static Cmd p(String s) {
        List<Cmd> l = Cmd.parse(s, NAMES, NOW);
        assertFalse("ما فيش أمر: " + s, l.isEmpty());
        return l.get(0);
    }

    static Calendar cal(long ms) { Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms); return c; }

    static void at(Cmd c, int dayOfMonth, int h, int m) {
        assertTrue("بدون وقت: " + c, c.at > 0);
        Calendar k = cal(c.at);
        assertEquals("اليوم " + c, dayOfMonth, k.get(Calendar.DAY_OF_MONTH));
        assertEquals("الساعة " + c, h, k.get(Calendar.HOUR_OF_DAY));
        assertEquals("الدقيقة " + c, m, k.get(Calendar.MINUTE));
    }

    // ------------------------------------------------ الإرسال

    @Test public void sendWhatsapp() {
        Cmd c = p("ابعت لخالد على الواتس إني نتأخر ربع ساعة");
        assertEquals(Cmd.Type.SEND, c.type);
        assertEquals(Cmd.Channel.WHATSAPP, c.channel);
        assertEquals("خالد", c.who);
        assertEquals("نتأخر ربع ساعة", c.text);
        assertEquals(0, c.at);
    }

    @Test public void sendVariants() {
        Cmd a = p("ابعث لحمودة صباح الخير");
        assertEquals("حمودة", a.who); assertEquals("صباح الخير", a.text);
        Cmd b = p("راسل ماما ع الواتس قولها وصلت");
        assertEquals("ماما", b.who); assertEquals(Cmd.Channel.WHATSAPP, b.channel); assertEquals("وصلت", b.text);
        Cmd d = p("قول لسارة نجيك بعد شوية");
        assertEquals(Cmd.Type.SEND, d.type); assertEquals("سارة", d.who); assertEquals("نجيك بعد شوية", d.text); assertEquals(0, d.at);
        Cmd e = p("خبّر وائل إن الاجتماع تأجل");
        assertEquals("وائل", e.who); assertEquals("الاجتماع تأجل", e.text);
        Cmd f = p("ابعت مسج لخالد الشريف قوله باهي");
        assertEquals("خالد الشريف", f.who); assertEquals(Cmd.Channel.SMS, f.channel); assertEquals("باهي", f.text);
    }

    @Test public void sendPronounAndTwoWordNames() {
        Cmd a = p("قوله توا نكلمك");
        assertEquals(Cmd.Type.SEND, a.type); assertEquals(Cmd.LAST, a.who); assertEquals("توا نكلمك", a.text);
        Cmd b = p("ابعتله على الواتس مشغول");
        assertEquals(Cmd.LAST, b.who); assertEquals(Cmd.Channel.WHATSAPP, b.channel); assertEquals("مشغول", b.text);
        Cmd c = p("ابعت لعبد الله نكلمك بعدين");
        assertEquals("عبد الله", c.who); assertEquals("نكلمك بعدين", c.text);
        Cmd d = p("ابعت للحاج سالم السلام عليكم");
        assertEquals("الحاج سالم", d.who); assertEquals("السلام عليكم", d.text);
    }

    @Test public void sendLocationAndNumbers() {
        Cmd a = p("ابعتله موقعي");
        assertTrue(a.location); assertNull(a.missing());
        Cmd b = p("ابعت لماما اللوكيشن");
        assertTrue(b.location); assertEquals("ماما", b.who);
        Cmd c = p("ابعت ل 0912345678 وصلت");
        assertEquals("0912345678", c.who); assertEquals("وصلت", c.text);
    }

    @Test public void sendMissingPieces() {
        assertEquals("text", p("ابعت لخالد").missing());
        assertEquals("text", p("ابعت لخالد على الواتساب").missing());
        Cmd c = p("ابعت رسالة");
        assertEquals(Cmd.Type.SEND, c.type);
    }

    @Test public void sendWithLine() {
        Cmd c = p("ابعت لخالد مسج بالخط التاني وصلت");
        assertEquals("2", c.sim); assertEquals("خالد", c.who);
        assertEquals(Cmd.Channel.SMS, c.channel);
        Cmd d = p("ابعت لخالد من خط ليبيانا وصلت");
        assertEquals("ليبيانا", d.sim);
    }

    @Test public void scheduledSend() {
        Cmd c = p("الساعة تمانية الصبح ابعت لخالد صباح الخير");
        assertEquals(Cmd.Type.SEND, c.type);
        assertEquals("خالد", c.who); assertEquals("صباح الخير", c.text);
        at(c, 22, 8, 0);
        Cmd d = p("بعد ساعة دق على ماما");
        assertEquals(Cmd.Type.CALL, d.type); assertEquals("ماما", d.who); at(d, 21, 14, 30);
        // الوقت داخل الرسالة يبقى كلام
        Cmd e = p("قوله نتلاقوا الساعة تمانية");
        assertEquals("نتلاقوا الساعة تمانية", e.text); assertEquals(0, e.at);
    }

    @Test public void fixedPhrasesExpand() {
        assertEquals("مبروك، ربي يتمم عليك بالخير", p("ابعت لسارة مبروك").text);
    }

    // ------------------------------------------------ الرد

    @Test public void reply() {
        Cmd a = p("رد عليه باهي");
        assertEquals(Cmd.Type.REPLY, a.type); assertEquals(Cmd.LAST, a.who); assertEquals("باهي", a.text);
        Cmd b = p("رد على خالد نكلمك بعد شوية");
        assertEquals("خالد", b.who); assertEquals("نكلمك بعد شوية", b.text);
        Cmd c = p("جاوبه في اجتماع");
        assertEquals(Cmd.Type.REPLY, c.type); assertEquals("في اجتماع", c.text);
        Cmd d = p("رد عليها بباهي");
        assertEquals("باهي", d.text);
        Cmd e = p("رد عليه بأي حاجة");
        assertNull("يحتاج ذكاء اصطناعي", e.text);
        assertEquals("text", e.missing());
    }

    // ------------------------------------------------ القراءة

    @Test public void read() {
        assertEquals(Cmd.Type.READ, p("شن جاني").type);
        assertEquals(Cmd.Type.READ, p("فيه رسايل؟").type);
        assertEquals(Cmd.Type.READ, p("منو بعتلي").type);
        assertEquals(Cmd.Type.READ, p("طمني").type);
        Cmd r = p("قرالي رسايل خالد");
        assertEquals(Cmd.Type.READ, r.type); assertEquals("خالد", r.who);
        Cmd s = p("شن قال حمودة");
        assertEquals(Cmd.Type.READ, s.type); assertEquals("حمودة", s.who);
        assertEquals(Cmd.Type.MISSED_CALLS, p("منو اتصل بيا").type);
        assertEquals(Cmd.Type.MISSED_CALLS, p("حد دق عليا؟").type);
    }

    // ------------------------------------------------ الاتصال

    @Test public void call() {
        Cmd a = p("دق على خالد");
        assertEquals(Cmd.Type.CALL, a.type); assertEquals("خالد", a.who); assertEquals(Cmd.Channel.PHONE, a.channel); assertNull(a.sim);
        Cmd b = p("رن على ماما بالخط التاني");
        assertEquals("ماما", b.who); assertEquals("2", b.sim);
        Cmd c = p("كلم حمودة واتساب");
        assertEquals(Cmd.Channel.WHATSAPP_CALL, c.channel); assertEquals("حمودة", c.who);
        Cmd d = p("اتصل بخالد بالمدار");
        assertEquals("خالد", d.who); assertEquals("المدار", d.sim);
        Cmd e = p("دقله");
        assertEquals(Cmd.LAST, e.who);
        assertEquals(Cmd.Type.CALL_BACK, p("رجع الاتصال").type);
        assertEquals(Cmd.Type.CALL_BACK, p("دق على آخر واحد اتصل").type);
        Cmd f = p("دق على 0925556677");
        assertEquals("0925556677", f.who);
    }

    // ------------------------------------------------ الوقت والتذكير والمنبه

    @Test public void reminders() {
        Cmd a = p("ذكرني نشري خبزة بعد ساعة");
        assertEquals(Cmd.Type.REMIND, a.type); assertEquals("نشري خبزة", a.text); at(a, 21, 14, 30);
        Cmd b = p("فكرني بالدوا بعد نص ساعة");
        assertEquals("الدوا", b.text); at(b, 21, 14, 0);
        Cmd c = p("ذكرني بكرة الصبح نكلم البنك");
        assertEquals("نكلم البنك", c.text); at(c, 22, 8, 0);
        Cmd d = p("ذكرني العشية نجيب الصغار");
        at(d, 21, 17, 0);
        Cmd e = p("ذكرني الساعة سبعة إلا ربع نطلع");
        at(e, 21, 18, 45); assertEquals("نطلع", e.text);
        Cmd f = p("ذكرني بعد ربع ساعة");
        at(f, 21, 13, 45); assertEquals("text", f.missing());
        Cmd g = p("ذكرني بعد ساعتين نشحن الجوال");
        at(g, 21, 15, 30);
        Cmd h = p("ذكرني بعد عشر دقايق");
        at(h, 21, 13, 40);
    }

    @Test public void alarms() {
        Cmd a = p("صحيني الساعة ستة");
        assertEquals(Cmd.Type.ALARM, a.type); at(a, 22, 6, 0);
        at(p("حط منبه على سبعة ونص"), 21, 19, 30);
        at(p("صحيني بكرة الصبح بدري"), 22, 6, 0);
        at(p("صحيني الساعة 6:45"), 22, 6, 45);
        at(p("حط منبه الساعة تمانية الصبح"), 22, 8, 0);
        at(p("صحيني بعد ساعة"), 21, 14, 30);
        assertEquals("at", p("حط منبه").missing());
    }

    @Test public void simpleQuestions() {
        assertEquals(Cmd.Type.TIME, p("الساعة كم توا؟").type);
        assertEquals(Cmd.Type.TIME, p("كم الساعة").type);
        assertEquals(Cmd.Type.DATE, p("اليوم شن؟").type);
        assertEquals(Cmd.Type.DATE, p("التاريخ كم").type);
        assertEquals(Cmd.Type.BATTERY, p("كم الشحن").type);
        assertEquals(Cmd.Type.SCREENSHOT, p("خذ سكرين").type);
        assertEquals(Cmd.Type.LOCK, p("اقفل الشاشة").type);
    }

    // ------------------------------------------------ الهاتف

    @Test public void toggles() {
        Cmd a = p("طفي الواي فاي");
        assertEquals(Cmd.Type.TOGGLE, a.type); assertEquals(Cmd.Toggle.WIFI, a.toggle); assertFalse(a.on);
        Cmd b = p("شغل البلوتوث");
        assertEquals(Cmd.Toggle.BLUETOOTH, b.toggle); assertTrue(b.on);
        Cmd c = p("ولع الكشاف");
        assertEquals(Cmd.Toggle.TORCH, c.toggle); assertTrue(c.on);
        assertEquals(Cmd.Toggle.SILENT, p("حط الصامت").toggle);
        assertEquals(Cmd.Toggle.VIBRATE, p("خليه هزاز").toggle);
        assertEquals(Cmd.Toggle.SOUND, p("رجع الصوت").toggle);
        assertEquals(Cmd.Toggle.DND, p("ما نبيش حد يزعجني").toggle);
        Cmd d = p("سكر النت");
        assertEquals(Cmd.Toggle.DATA, d.toggle); assertFalse(d.on);
        List<Cmd> two = Cmd.parse("طفي الواي فاي والبلوتوث", NAMES, NOW);
        assertEquals(2, two.size());
        assertEquals(Cmd.Toggle.BLUETOOTH, two.get(1).toggle); assertFalse(two.get(1).on);
    }

    @Test public void volumeAndOpen() {
        assertEquals(1, p("علي الصوت").volumeDir);
        assertEquals(-1, p("وطي الصوت شوية").volumeDir);
        Cmd o = p("افتح الواتساب");
        assertEquals(Cmd.Type.OPEN, o.type); assertEquals("الواتساب", o.app);
        Cmd o2 = p("حل الكاميرا");
        assertEquals(Cmd.Type.OPEN, o2.type); assertEquals("الكاميرا", o2.app);
        Cmd o3 = p("خش على يوتيوب");
        assertEquals("يوتيوب", o3.app);
    }

    @Test public void compound() {
        List<Cmd> l = Cmd.parse("ابعت لخالد إني نتأخر وبعدين دق على ماما", NAMES, NOW);
        assertEquals(2, l.size());
        assertEquals(Cmd.Type.SEND, l.get(0).type); assertEquals("نتأخر", l.get(0).text);
        assertEquals(Cmd.Type.CALL, l.get(1).type); assertEquals("ماما", l.get(1).who);
    }

    @Test public void politeFillersIgnored() {
        Cmd c = p("لو سمحت ابعت لخالد وصلت");
        assertEquals(Cmd.Type.SEND, c.type); assertEquals("خالد", c.who);
        Cmd d = p("يا ريت");
        assertEquals(Cmd.Type.UNKNOWN, d.type);
    }

    // ------------------------------------------------ التأكيد

    @Test public void confirmAnswers() {
        for (String s : new String[]{"ارسل", "ابعت", "باهي", "تم", "إيه", "هيا", "أكيد", "ايوه", "ماشي", "أرسلها"})
            assertEquals(s, Cmd.Answer.YES, Cmd.answer(s));
        for (String s : new String[]{"لا", "خلاص", "بلاش", "الغيه", "استنى", "لا تبعت", "ما تبعتش"})
            assertEquals(s, Cmd.Answer.NO, Cmd.answer(s));
        assertEquals(Cmd.Answer.EDIT, Cmd.answer("بدل الكلام لنتأخر نص ساعة"));
        assertEquals(Cmd.Answer.APPEND, Cmd.answer("زيد عليها وجيب معاك خبزة"));
        assertEquals(Cmd.Answer.UNCLEAR, Cmd.answer("شن قلت"));
        assertEquals("وجيب معاك خبزة", Cmd.answerText("زيد عليها وجيب معاك خبزة"));
        assertEquals("نتأخر نص ساعة", Cmd.answerText("بدل الكلام نتأخر نص ساعة"));
    }

    @Test public void ownSettingsNotPhoneSettings() {
        assertEquals(Cmd.Type.SETTINGS, p("افتح إعدادات أمر").type);
        assertEquals(Cmd.Type.SETTINGS, p("الإعدادات حقتك").type);
        Cmd o = p("افتح الإعدادات");
        assertEquals(Cmd.Type.OPEN, o.type);
    }

    @Test public void normalization() {
        assertEquals("اني", Cmd.norm("إنّي"));
        assertEquals("ساعه", Cmd.norm("ساعة"));
        assertEquals("12", Cmd.norm("١٢"));
        assertEquals(Integer.valueOf(11), When.num("حداش"));
        assertEquals(Integer.valueOf(2), When.num("زوز"));
    }

    @Test public void describeIsReadable() {
        assertEquals("نبعت لـخالد على واتساب: نتأخر", p("ابعت لخالد على الواتس نتأخر").describe());
        assertNotNull(p("طفي الواي فاي").describe());
    }

    @Test public void openThenCallWithoutWaw() {
        java.util.List<Cmd> l = Cmd.parse("افتح واتساب اتصل بوليد اصميدة", Cmd.NO_NAMES, System.currentTimeMillis());
        assertEquals(l.toString(), 1, l.size());
        assertEquals(Cmd.Type.CALL, l.get(0).type);
        assertEquals(Cmd.Channel.WHATSAPP_CALL, l.get(0).channel);
        l = Cmd.parse("افتح واتساب واتصل بوليد اصميدة", Cmd.NO_NAMES, System.currentTimeMillis());
        assertEquals(1, l.size());
        assertEquals(Cmd.Channel.WHATSAPP_CALL, l.get(0).channel);
        l = Cmd.parse("افتح الواتساب ابعت رسالة لخالد قوله انا جاي", Cmd.NO_NAMES, System.currentTimeMillis());
        assertEquals(1, l.size());
        assertEquals(Cmd.Type.SEND, l.get(0).type);
        assertEquals(Cmd.Channel.WHATSAPP, l.get(0).channel);
        l = Cmd.parse("طفي الواي فاي شغل البلوتوث", Cmd.NO_NAMES, System.currentTimeMillis());
        assertEquals(2, l.size());
        // رسالة فيها فعل ما تتقسمش
        l = Cmd.parse("ابعت لخالد قوله اتصل بيا", Cmd.NO_NAMES, System.currentTimeMillis());
        assertEquals(1, l.size());
        assertEquals(Cmd.Type.SEND, l.get(0).type);
    }
}
