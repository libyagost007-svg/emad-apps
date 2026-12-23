package ly.emad.sada;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** منطق بدون جهاز: قواعد التسجيل، التنظيف التلقائي، توحيد الكتابة للبحث، تنظيف التفريغ. */
public class LogicTest {

    @Test public void digitsIgnoresPrefix() {
        assertEquals("912345678", Rules.digits("+218 91-234-5678"));
        assertEquals("912345678", Rules.digits("0912345678"));
        assertEquals("912345678", Rules.digits("٠٩١٢٣٤٥٦٧٨"));
        assertEquals("", Rules.digits(null));
    }

    @Test public void rulesAll() {
        assertTrue(Rules.shouldRecord(Rules.ALL, Arrays.asList(), "0911111111", "أحمد"));
    }

    @Test public void rulesOnly() {
        List<String> l = Arrays.asList("خالد الشريف · 0913334455", "ماما");
        assertTrue(Rules.shouldRecord(Rules.ONLY, Arrays.asList("0913334455"), "+218913334455", null));
        assertTrue(Rules.shouldRecord(Rules.ONLY, l, "0913334455", "خالد"));
        assertTrue(Rules.shouldRecord(Rules.ONLY, l, null, "ماما"));
        assertFalse(Rules.shouldRecord(Rules.ONLY, l, "0919999999", "أحمد"));
        assertFalse(Rules.shouldRecord(Rules.ONLY, Arrays.asList(), "0919999999", "أحمد"));
    }

    @Test public void rulesExcept() {
        List<String> l = Arrays.asList("0913334455", "عمر");
        assertFalse(Rules.shouldRecord(Rules.EXCEPT, l, "091-333-4455", null));
        assertFalse(Rules.shouldRecord(Rules.EXCEPT, l, null, "عُمَر"));
        assertTrue(Rules.shouldRecord(Rules.EXCEPT, l, "0912222222", "سالم"));
    }

    @Test public void cleanupKeepsStarredAndNew() {
        long day = 86_400_000L, now = 100 * day;
        long[][] recs = {{now - 40 * day, 0}, {now - 40 * day, 1}, {now - 5 * day, 0}, {now - 31 * day, 0}};
        List<long[]> gone = Rules.toClean(Arrays.asList(recs), now, 30, r -> r[0], r -> r[1] == 1);
        assertEquals(2, gone.size());
        assertSame(recs[0], gone.get(0));
        assertSame(recs[3], gone.get(1));
        assertTrue(Rules.toClean(Arrays.asList(recs), now, 0, r -> r[0], r -> false).isEmpty());
    }

    @Test public void normUnifiesArabic() {
        assertEquals(Transcripts.norm("الحوالة"), Transcripts.norm("الحواله"));
        assertEquals(Transcripts.norm("إبراهيم"), Transcripts.norm("ابراهيم"));
        assertEquals(Transcripts.norm("مُصْطَفَى"), Transcripts.norm("مصطفي"));
        assertEquals("123", Transcripts.norm("١٢٣"));
        assertTrue(Transcripts.norm("وصلت الحوالة للمصرف").contains(Transcripts.norm("الحواله")));
    }

    @Test public void asrCleanDropsHallucinations() {
        assertEquals("السلام عليكم", Asr.clean("السلام عليكم [موسيقى] ترجمة نانسي قنقر"));
        assertEquals("", Asr.clean("(تصفيق)"));
    }

    @Test public void callTimerDetection() {
        assertEquals(0, CallWatch.timerSeconds("00:00"));
        assertEquals(5, CallWatch.timerSeconds("0:05"));
        assertEquals(65, CallWatch.timerSeconds(" 01:05 "));
        assertEquals(3, CallWatch.timerSeconds("٠٠:٠٣"));
        assertEquals(3, CallWatch.timerSeconds("\u200E00:03"));
        assertEquals(3723, CallWatch.timerSeconds("1:02:03"));
        assertEquals(-1, CallWatch.timerSeconds("جارٍ الاتصال…"));
        assertEquals(-1, CallWatch.timerSeconds("0912345678"));
        assertEquals(-1, CallWatch.timerSeconds("Calling 0:05 HD extra long text"));
        assertTrue(CallWatch.isCallUi("com.samsung.android.incallui"));
        assertTrue(CallWatch.isCallUi("com.android.dialer"));
        assertTrue(CallWatch.isCallUi("com.google.android.dialer"));
        assertFalse(CallWatch.isCallUi("com.android.systemui"));
        assertFalse(CallWatch.isCallUi("com.whatsapp"));
    }

    @Test public void removeRangesJoinsTheRest() {
        short[] s = new short[16000 * 10];
        for (int i = 0; i < s.length; i++) s[i] = (short) (i % 1000);
        AudioEdit.Pcm p = new AudioEdit.Pcm(s, 16000);
        List<long[]> cuts = Arrays.asList(new long[]{2000, 3000}, new long[]{2500, 4000}, new long[]{8000, 9500});
        List<long[]> m = AudioEdit.mergeRanges(cuts, 10000);
        assertEquals(2, m.size());
        assertArrayEquals(new long[]{2000, 4000}, m.get(0));
        AudioEdit.Pcm out = AudioEdit.removeRanges(p, cuts);
        // 10 ث − 2 ث − 1.5 ث = 6.5 ث (ناقص تداخل 15 مل عند كل وصلة)
        assertTrue("الطول " + out.durationMs(), Math.abs(out.durationMs() - 6500) <= 40);
        assertEquals(10000, AudioEdit.removeRanges(p, Arrays.asList()).durationMs());
    }

    @Test public void transcriptEditRoundTrip() {
        List<Asr.Seg> segs = Arrays.asList(new Asr.Seg(0, 3200, "السلام عليكم"), new Asr.Seg(64000, 69500, "الحوالة وصلت"));
        String t = Transcripts.asText(segs);
        assertEquals("[00:00] السلام عليكم\n[01:04] الحوالة وصلت", t);
        List<Asr.Seg> back = Transcripts.fromText(t.replace("الحوالة وصلت", "الحوالة وصلت للمصرف") + "\nاليوم الصبح", segs);
        assertEquals(2, back.size());
        assertEquals(64000, back.get(1).t0);
        assertEquals("الحوالة وصلت للمصرف اليوم الصبح", back.get(1).text);
        assertEquals(64000, back.get(0).t1);
    }

    @Test public void asrChunksCutAtQuietMoment() {
        float[] a = new float[16000 * 70];
        for (int i = 0; i < a.length; i++) a[i] = 0.3f * (float) Math.sin(i * 0.05);
        // سكتة عند الثانية 28
        for (int i = 16000 * 28; i < 16000 * 28 + 4000; i++) a[i] = 0f;
        int n = Asr.cutPoint(a, 0, 16000 * 30);
        assertTrue("القطع عند " + n / 16000.0, n >= 16000 * 28 && n <= 16000 * 28 + 4000);
        assertTrue(Asr.quiet(new float[32000], 0, 32000));
        assertFalse(Asr.quiet(a, 0, 16000));
    }

    @Test public void externalFileNames() {
        String[] a = SamsungLibrary.nameAndNumber("Call recording محمد_241222_101530.m4a");
        assertEquals("محمد", a[0]); assertNull(a[1]);
        String[] b = SamsungLibrary.nameAndNumber("علي (0912223344) 2026-12-22 09-00-00.amr");
        assertEquals("علي", b[0]); assertEquals("0912223344", b[1]);
        String[] c = SamsungLibrary.nameAndNumber("Call recording 0913334455_241222_101530.m4a");
        assertEquals("0913334455", c[0]); assertEquals("0913334455", c[1]);
        String[] d = SamsungLibrary.nameAndNumber("Call@سالم بكار(+218 91 222 3344)_20261222090000.amr");
        assertEquals("سالم بكار", d[0]); assertEquals("+218912223344", d[1]);
    }

    @Test public void tabsSplitBySource() {
        Rec own = new Rec(); own.source = "خط";
        Rec wa = new Rec(); wa.source = "واتساب";
        Rec cube = new Rec(); cube.source = "كيوب"; cube.external = true;
        Rec sam = new Rec(); sam.source = "سامسونج"; sam.external = true;
        // 1 صدى، 2 كيوب، 3 سامسونج، 4 خط، 5 تطبيقات
        assertTrue(Tabs.inTab(own, 1) && Tabs.inTab(wa, 1));
        assertFalse(Tabs.inTab(cube, 1) || Tabs.inTab(sam, 1));
        assertTrue(Tabs.inTab(cube, 2)); assertFalse(Tabs.inTab(sam, 2) || Tabs.inTab(own, 2));
        assertTrue(Tabs.inTab(sam, 3)); assertFalse(Tabs.inTab(cube, 3));
        assertTrue(Tabs.inTab(own, 4)); assertFalse(Tabs.inTab(sam, 4) || Tabs.inTab(wa, 4));
        assertTrue(Tabs.inTab(wa, 5)); assertFalse(Tabs.inTab(own, 5) || Tabs.inTab(cube, 5));
    }

    @Test public void sameExternalFileOnce() {
        Rec a = new Rec(); a.file = "/storage/emulated/0/CubeCallRecorder/All/x.amr"; a.sizeBytes = 100; a.external = true;
        Rec b = new Rec(); b.file = "content://com.android.externalstorage.documents/tree/primary%3ACube/document/primary%3ACube%2FAll%2Fx.amr"; b.sizeBytes = 100; b.external = true;
        assertEquals(Store.extKey(a), Store.extKey(b));
    }

    @Test public void appCallStates() {
        int R = AppCallWatch.RINGING, A = AppCallWatch.ANSWERED, U = AppCallWatch.UNKNOWN;
        // واتساب صادر قبل الرد
        assertEquals(R, AppCallWatch.classify("خالد جارٍ الاتصال…", false, 0, new String[]{"إنهاء"}));
        assertEquals(R, AppCallWatch.classify("Khaled Ringing…", false, 2, new String[]{"Hang up"}));
        // وارد يرن: CallStyle وارد أو زر «رد»
        assertEquals(R, AppCallWatch.classify("مكالمة صوتية عبر واتساب", false, 1, new String[]{"رفض", "رد"}));
        assertEquals(R, AppCallWatch.classify("WhatsApp voice call", false, 0, new String[]{"Decline", "Answer"}));
        // بعد الرد: عدّاد المدة
        assertEquals(A, AppCallWatch.classify("مكالمة صوتية جارية", true, 2, new String[]{"إنهاء"}));
        // «مكالمة واردة جارية» بعد الرد مش رنين
        assertEquals(U, AppCallWatch.classify("مكالمة صوتية واردة جارية", false, 2, new String[]{"إنهاء"}));
        assertEquals(U, AppCallWatch.classify("Ongoing voice call", false, 0, new String[]{"Hang up"}));
    }

    @Test public void appCallCut() {
        long st = 1_000_000;
        assertEquals("ما ردّوش = احذف", Long.MIN_VALUE, AppCallWatch.decideCut(true, 0, st));
        assertEquals("ما فيش إشارات = خليه كامل", -1, AppCallWatch.decideCut(false, 0, st));
        assertEquals(9_700, AppCallWatch.decideCut(true, st + 10_000, st));
        assertEquals("رد فوري = ما نقصوش", 0, AppCallWatch.decideCut(true, st + 500, st));
    }

    @Test public void genericCallTextIsNotAName() {
        assertTrue(CallNotificationService.isGenericName("مكالمة صوتية جارية"));
        assertTrue(CallNotificationService.isGenericName("WhatsApp voice call"));
        assertTrue(CallNotificationService.isGenericName("واتساب"));
        assertFalse(CallNotificationService.isGenericName("خالد الشريف"));
        assertFalse(CallNotificationService.isGenericName("Khaled"));
    }

    @Test public void transcriptRepeatsDropped() {
        java.util.List<Asr.Seg> before = new java.util.ArrayList<>();
        before.add(new Asr.Seg(0, 1000, "باهي، توا نبعتلك"));
        java.util.List<Asr.Seg> got = new java.util.ArrayList<>();
        got.add(new Asr.Seg(1000, 2000, "يجب أن يأتي بشيء."));
        got.add(new Asr.Seg(2000, 3000, "يجب أن يأتي بشيء."));
        got.add(new Asr.Seg(3000, 4000, "يجب أن يأتي بشيء"));
        got.add(new Asr.Seg(4000, 5000, "مع السلامة"));
        java.util.List<Asr.Seg> keep = Asr.dropRepeats(before, got);
        assertEquals(2, keep.size());
        assertEquals("مع السلامة", keep.get(1).text);
    }

    @Test public void stuckWordsCollapsed() {
        assertEquals("السلام عليكم، يخالد، المصرف، مصر،", Asr.collapse("السلام عليكم، يخالد، المصرف، مصر، مصر، مصر، مصر، مصر،"));
        assertEquals("نبي نمشي نبي نمشي", Asr.collapse("نبي نمشي نبي نمشي"));
        assertEquals("يجب أن يأتي", Asr.collapse("يجب أن يأتي يجب أن يأتي يجب أن يأتي"));
    }

    @Test public void geminiReplyToSegments() {
        java.util.List<Asr.Seg> a = GeminiAsr.parseSegments("```json\n[{\"start\":\"01:05\",\"end\":\"01:09\",\"speaker\":1,\"text\":\"شن الأخبار\"},"
                + "{\"start\":\"1:10\",\"end\":\"1:12\",\"speaker\":2,\"text\":\"باهي\"}]\n```");
        assertEquals(2, a.size());
        assertEquals(65_000, a.get(0).t0);
        assertEquals("— باهي", a.get(1).text);
        assertEquals(0, GeminiAsr.parseSegments("[]").size());
        assertNull(GeminiAsr.parseSegments("ما فيش"));
        assertEquals(3_723_000, GeminiAsr.mmss("1:02:03"));
    }

    @Test public void libyanNumbersMatchWithOrWithoutCode() {
        assertEquals("912345678", Phone.key("0912345678"));
        assertEquals("912345678", Phone.key("+218 91 234 5678"));
        assertEquals("912345678", Phone.key("00218912345678"));
        assertEquals("912345678", Phone.key("218912345678"));
        assertEquals("0912345678", Phone.local("+218912345678"));
        assertEquals("0912345678", Phone.local("912345678"));
        assertEquals("0912345678", Phone.local("٠٩١٢٣٤٥٦٧٨"));
        assertEquals("+201001234567", Phone.local("+201001234567"));
        for (String q : new String[]{"0912345678", "912345678", "+218912345678", "00218912345678", "218912345678", "2345678", "091 234"})
            assertTrue(q, Phone.looksLikeNumber(q) && Phone.matches("+218912345678", q));
        assertFalse(Phone.matches("0912345678", "0923"));
        assertFalse(Phone.looksLikeNumber("محمد"));
        assertFalse(Phone.looksLikeNumber("09"));
    }

    @Test public void computerFileNames() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(2026, 11, 22, 16, 3, 0);
        Rec r = new Rec();
        r.time = cal.getTimeInMillis(); r.name = "محمد علي"; r.number = "+218912345678"; r.source = "خط"; r.incoming = false;
        assertEquals("2026-12-22 16.03 - محمد علي - 0912345678 - خط - صادر.ogg", Names.fileName(r, "ogg"));
        r.source = "واتساب"; r.incoming = true;
        assertEquals("2026-12-22 16.03 - محمد علي - 0912345678 - واتساب صوت - وارد.ogg", Names.fileName(r, "ogg"));
        r.source = "تيلجرام"; r.video = true; r.number = ""; r.incoming = false;
        assertEquals("2026-12-22 16.03 - محمد علي - تيليجرام فيديو - صادر.ogg", Names.fileName(r, "ogg"));
        r.source = "خط"; r.video = false; r.name = "0923456789"; r.number = "0923456789";
        assertEquals("2026-12-22 16.03 - 0923456789 - خط - صادر.ogg", Names.fileName(r, "ogg"));
        r.name = "مكالمة"; r.number = "";
        assertEquals("2026-12-22 16.03 - بدون رقم - خط - صادر.ogg", Names.fileName(r, "ogg"));
        r.name = "علي: \"المدير\" / الفرع?"; r.number = "0912345678"; r.edited = true;
        String n = Names.fileName(r, "ogg");
        for (char ch : "\\/:*?\"<>|".toCharArray()) assertTrue(n, n.indexOf(ch) < 0);
        assertTrue(n, n.endsWith(" - خط - صادر - معدّل.ogg"));
        r.name = "مكالمة واتساب"; r.source = "واتساب"; r.number = ""; r.edited = false;
        assertEquals("2026-12-22 16.03 - بدون رقم - واتساب صوت - صادر.ogg", Names.fileName(r, "ogg"));
    }

    @Test public void tabOrderAndHiding() {
        assertEquals(java.util.Arrays.asList(2, 0, 1), Tabs.parseOrder("2,0,1,0,x,99"));
        java.util.List<Integer> full = Tabs.fullOrder(java.util.Arrays.asList(2, 0));
        assertEquals(10, full.size());
        assertEquals(Integer.valueOf(2), full.get(0));
        assertEquals(Integer.valueOf(0), full.get(1));
        assertEquals(Integer.valueOf(1), full.get(2));
        java.util.Set<Integer> hid = new java.util.HashSet<>(java.util.Arrays.asList(9, 8));
        java.util.List<Integer> vis = Tabs.visible(java.util.Arrays.asList(2), hid);
        assertEquals(8, vis.size());
        assertFalse(vis.contains(9));
        java.util.Set<Integer> all = new java.util.HashSet<>();
        for (int i = 0; i < 10; i++) all.add(i);
        assertEquals(java.util.Collections.singletonList(0), Tabs.visible(new java.util.ArrayList<>(), all));
    }

    @Test public void cubeRingsHiddenUnlessShowAll() {
        Rec ring = new Rec(); ring.external = true; ring.source = "كيوب"; ring.talk = 0;
        Rec talk = new Rec(); talk.external = true; talk.source = "كيوب"; talk.talk = 1;
        Rec unknown = new Rec(); unknown.external = true; unknown.source = "كيوب";
        assertFalse(Tabs.shows(ring, 2, false));
        assertFalse(Tabs.shows(ring, 0, false));
        assertTrue(Tabs.shows(ring, 2, true));
        assertTrue(Tabs.shows(talk, 2, false));
        assertTrue("الملف اللي ما انفحصش يقعد ظاهر", Tabs.shows(unknown, 2, false));
    }

    @Test public void whatsappTypeTextAndVariant() {
        assertEquals("أعمال", CallNotificationService.variantLabel(true, false));
        assertEquals("المكرّر", CallNotificationService.variantLabel(false, true));
        assertEquals("العادي", CallNotificationService.variantLabel(false, false));
        Rec r = new Rec(); r.source = "واتساب"; r.appVar = "أعمال";
        assertEquals("مكالمة واتساب · أعمال", Kind.typeText(r));
        r.appVar = ""; r.video = true;
        assertEquals("مكالمة واتساب فيديو", Kind.typeText(r));
        r.source = "خط";
        assertEquals("خط", Kind.typeText(r));
    }

    @Test public void simDisplayModes() {
        Sims.Info i = new Sims.Info(); i.slot = 2; i.carrier = "ليبيانا"; i.number = "0925551234";
        assertEquals("0925551234", Sims.label(i, Sims.SHOW_BOTH));
        assertTrue(Sims.showIcon(i, Sims.SHOW_BOTH));
        assertEquals("0925551234", Sims.label(i, Sims.SHOW_NUMBER));
        assertFalse(Sims.showIcon(i, Sims.SHOW_NUMBER));
        assertEquals("", Sims.label(i, Sims.SHOW_ICON));
        assertTrue(Sims.showIcon(i, Sims.SHOW_ICON));
        assertFalse(Sims.showIcon(i, Sims.SHOW_NONE));
        i.number = "";
        assertTrue("بدون رقم الخط تبان الأيقونة", Sims.showIcon(i, Sims.SHOW_NUMBER));
        assertEquals("ليبيانا", Sims.label(i, Sims.SHOW_BOTH));
    }

    @Test public void contactKeysMatchEveryLibyanFormat() {
        String k = Phone.key("0917770002");
        for (String f : new String[]{"+218 91-777-0002", "00218917770002", "218917770002", "091 777 0002", "917770002"})
            assertEquals(f, k, Phone.key(f));
    }

    @Test public void genericNamesGetLookedUp() {
        Rec r = new Rec(); r.number = "+218917770003";
        r.name = "مكالمة"; assertTrue(MainActivity.needsName(r));
        r.name = "0917770003"; assertTrue(MainActivity.needsName(r));
        r.name = "+218 91 777 0003"; assertTrue(MainActivity.needsName(r));
        r.name = ""; assertTrue(MainActivity.needsName(r));
        r.name = "نوري"; assertFalse(MainActivity.needsName(r));
        r.number = ""; r.name = "مكالمة"; assertFalse(MainActivity.needsName(r));
    }

    @Test public void numberNotGluedToYear() {
        assertEquals("0915550001", SamsungLibrary.nameAndNumber("0915550001 2026-12-22 06-00-00.mp3")[1]);
        assertEquals("+218912345678", SamsungLibrary.nameAndNumber("علي +218 91 234 5678 2026-12-22.m4a")[1]);
        assertEquals("0912223344", SamsungLibrary.nameAndNumber("علي (0912223344) 2026-12-22 09-00-00.wav")[1]);
    }

    @Test public void serviceNumbersAreNeverDroppedAsUnanswered() {
        for (String n : new String[]{"120", "1414", "*123#", "#100#", "177"}) assertTrue(n, CallWatch.serviceNumber(n));
        for (String n : new String[]{"0912345678", "+218912345678", "", null, "912345678"}) assertFalse(String.valueOf(n), CallWatch.serviceNumber(n));
    }

    @Test public void dragOrderKeepsHiddenTabsInPlace() {
        java.util.List<Integer> saved = java.util.Arrays.asList(0, 1, 2, 3, 4, 5, 6);
        java.util.Set<Integer> hidden = new java.util.HashSet<>(java.util.Arrays.asList(2));
        java.util.List<Integer> moved = java.util.Arrays.asList(4, 0, 1, 3, 5, 6);
        java.util.List<Integer> got = Tabs.withVisibleOrder(saved, hidden, moved);
        assertEquals(java.util.Arrays.asList(4, 0, 2, 1, 3, 5, 6).subList(0, 7), got.subList(0, 7));
        assertEquals(moved, Tabs.visible(got, hidden).subList(0, moved.size()));
    }

    @Test public void sada8PicksTheLabWinnerPerCallType() {
        int base = Sada8.LEVEL | Sada8.LIMIT | Sada8.DENOISE | Sada8.DNSOFT;
        assertEquals(base | Sada8.AUTOBW, Sada8.flagsFor("خط", 8));
        assertEquals(base | Sada8.AUTOBW, Sada8.flagsFor(null, 12));
        assertEquals(base, Sada8.flagsFor("خط", 24));
        assertEquals(base, Sada8.flagsFor("واتساب", 8));
        assertEquals(base, Sada8.flagsFor("واتساب", 24));
    }

    @org.junit.Test
    public void longSilenceIsSqueezedAndTimesMapBack() {
        int sr = 16000;
        float[] a = new float[sr * 7];                         // 2 ث كلام، 3 ث سكوت، 2 ث كلام
        for (int i = 0; i < a.length; i++) if (i < sr * 2 || i >= sr * 5) a[i] = (float) (0.3 * Math.sin(i * 0.05));
        ly.emad.sada.Asr.Squeeze q = ly.emad.sada.Asr.Squeeze.of(a);
        org.junit.Assert.assertTrue("squeezed", q.pcm.length < sr * 5);
        org.junit.Assert.assertTrue("kept speech", q.pcm.length > sr * 4);
        long after = q.pcm.length * 1000L / sr - 1000;          // ثانية قبل الآخر في المقصوص
        org.junit.Assert.assertEquals(6000, q.orig(after), 30);  // = ثانية قبل الآخر في الأصل
        org.junit.Assert.assertEquals(500, q.orig(500));
        // 20 ث سكوت قبل الكلام: بداية الجملة لو المحرك حطها عند صفر تنحسب عند بداية الكلام تقريباً، مش صفر
        float[] c = new float[sr * 25];
        for (int i = sr * 20; i < c.length; i++) c[i] = (float) (0.3 * Math.sin(i * 0.05));
        ly.emad.sada.Asr.Squeeze q2 = ly.emad.sada.Asr.Squeeze.of(c);
        org.junit.Assert.assertTrue("start snapped past the silence: " + q2.orig(0, true), q2.orig(0, true) >= 19_500);
        org.junit.Assert.assertEquals(0, q2.orig(0, false));
        float[] b = new float[sr * 3];
        for (int i = 0; i < b.length; i++) b[i] = (float) (0.3 * Math.sin(i * 0.05));
        org.junit.Assert.assertSame(b, ly.emad.sada.Asr.Squeeze.of(b).pcm);
    }

    @org.junit.Test
    public void cubeFilesAreNeverHidden() {
        Rec r = new Rec(); r.external = true; r.source = "كيوب";
        r.talk = -1;                                                           // CubeTalk.apply يحطها -1 دايماً، حتى لو نسخة قديمة كانت حافظة «رنين»
        org.junit.Assert.assertFalse(Tabs.isRing(r));
        org.junit.Assert.assertTrue(Tabs.shows(r, 2, false));
    }
}
