package ly.emad.amr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.content.res.AssetManager;
import android.graphics.Rect;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * من الصوت للتنفيذ، بالمحرك الداخلي: تسجيلات صوتية حقيقية (أصوات ليبية وعربية، نظيفة وفيها ضجة)
 * تدخل للميكروفون، الضغطة الثانية على الأيقونة، المحرك الداخلي يفهم، ويتنفذ الأمر فعلاً
 * (مكالمة حقيقية، رسالة واتساب في محادثة، رسالة نصية) مع 2500 جهة اتصال فيها أسماء متشابهة.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class VoiceTest {
    static final String NUM_AZIM = "0913334455", NUM_ABOUDI = "0914445566", NUM_WALID = "0915556677", NUM_KHALED = "0916667788",
            NUM_MAMA = "0917778899", NUM_SARA = "15555215554", NUM_WALID2 = "0918889900", NUM_ABDELSALAM = "0919990011";
    static boolean contactsReady;

    static float[] wav(String name) {
        AssetManager am = InstrumentationRegistry.getInstrumentation().getContext().getAssets();
        try (InputStream in = am.open("voice/" + name + ".wav")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384]; int r;
            while ((r = in.read(b)) > 0) o.write(b, 0, r);
            byte[] all = o.toByteArray();
            // نلقوا جزء «data» في ملف WAV (16 بت، 16000، قناة وحدة)
            int i = 12;
            while (i + 8 < all.length) {
                String id = new String(all, i, 4, "US-ASCII");
                int len = ByteBuffer.wrap(all, i + 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
                if (id.equals("data")) {
                    ByteBuffer bb = ByteBuffer.wrap(all, i + 8, Math.min(len, all.length - i - 8)).order(ByteOrder.LITTLE_ENDIAN);
                    float[] f = new float[bb.remaining() / 2];
                    for (int k = 0; k < f.length; k++) f[k] = bb.getShort() / 32768f;
                    return f;
                }
                i += 8 + len;
            }
        } catch (Exception e) { throw new AssertionError("ملف الصوت " + name + ": " + e); }
        throw new AssertionError("ملف الصوت بدون بيانات: " + name);
    }

    @BeforeClass public static void setUpClass() throws Exception {
        DeviceTest.setUp();
        if (!contactsReady) {
            DeviceTest.addContact("عبدالعظيم", NUM_AZIM);
            DeviceTest.addContact("عبودي", NUM_ABOUDI);
            DeviceTest.addContact("وليد صميدة", NUM_WALID);
            DeviceTest.addContact("وليد سالم", NUM_WALID2);
            DeviceTest.addContact("خالد الشريف", NUM_KHALED);
            DeviceTest.addContact("ماما", NUM_MAMA);
            DeviceTest.addContact("سارة", NUM_SARA);
            DeviceTest.addContact("عبدالسلام", NUM_ABDELSALAM);
            DeviceTest.addContact("عبد الحميد", "0921110000");
            DeviceTest.addContact("عبدالعزيز", "0921110001");
            DeviceTest.addContact("وليد الصميدعي", "0921110002");
            DeviceTest.addContact("خالد", "0921110003");
            many(2400);
            contactsReady = true;
        }
        People.reset();
        assertTrue("جهات الاتصال: " + People.all(DeviceTest.ctx).size(), People.all(DeviceTest.ctx).size() >= 2400);
        // نجهزوا المحرك الداخلي (أول مرة: نسخ النموذج وتحميله)
        long t = SystemClock.uptimeMillis();
        assertTrue("المحرك الداخلي ما تحملش: " + Asr.lastError, Asr.ready(DeviceTest.ctx));
        android.util.Log.i("AmrVoice", "تحميل المحرك " + (SystemClock.uptimeMillis() - t) + "ms · " + Asr.info());
        // المحرك لازم يكون سريع: أمر قصير (ثانيتين) يتفهم في وقت معقول حتى على المحاكي
        float[] warm = wav("c02__ly-omar__clean");
        long t2 = SystemClock.uptimeMillis();
        String w = Asr.hear(DeviceTest.ctx, warm, warm.length, Asr.PROMPT_CMD);
        long ms = SystemClock.uptimeMillis() - t2;
        android.util.Log.i("AmrVoice", "أول فهم: " + ms + "ms «" + w + "»");
        assertTrue("المحرك بطيء جداً على المحاكي: " + ms + "ms · " + Asr.info(), ms < 30000);
    }

    static void many(int n) throws Exception {
        String[] first = {"محمد", "أحمد", "علي", "عبد الله", "عبدالرحمن", "سالم", "عمر", "يوسف", "مصطفى", "طارق", "Mohamed", "Ahmed", "عبد الحكيم",
                "عبدالمنعم", "وليد", "خالد", "عادل", "فرج", "مفتاح", "سعاد", "هند"};
        String[] last = {"الشريف", "العبيدي", "المسماري", "الفيتوري", "البرعصي", "Alsharif", "بن علي", "العقوري", "الزوي", "بوزيد", "الشغل"};
        java.util.Random r = new java.util.Random(5);
        int made = 0, batch = 0;
        while (made < n) {
            ArrayList<android.content.ContentProviderOperation> ops = new ArrayList<>();
            for (int i = 0; i < 150 && made < n; i++, made++) {
                int base = ops.size();
                ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.RawContacts.CONTENT_URI)
                        .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                        .withValue(android.provider.ContactsContract.RawContacts.ACCOUNT_NAME, null).build());
                ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, base)
                        .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                        .withValue(android.provider.ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,
                                first[r.nextInt(first.length)] + " " + last[r.nextInt(last.length)] + " " + made).build());
                ops.add(android.content.ContentProviderOperation.newInsert(android.provider.ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(android.provider.ContactsContract.Data.RAW_CONTACT_ID, base)
                        .withValue(android.provider.ContactsContract.Data.MIMETYPE, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, "092" + (1000000 + made))
                        .withValue(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE, 2).build());
            }
            DeviceTest.ctx.getContentResolver().applyBatch(android.provider.ContactsContract.AUTHORITY, ops);
            batch++;
        }
    }

    @Before public void each() {
        DeviceTest.ins = InstrumentationRegistry.getInstrumentation();
        new DeviceTest().each();
        Prefs.of(DeviceTest.ctx).edit().putString("listen2", "inside").putBoolean(Prefs.AUTO_RUN, true).putInt(Prefs.CONFIRM_WAIT, 10).apply();
        Tap.fakeMic = false;
        Mic.fake = true;
        Mic.fakeClips.clear();
        FakeChat.sent = null;
        FakeChat.sentAll.clear();
        Runner.waPackageOverride = DeviceTest.PKG;
        Runner.waIntentOverride = new Intent().setClassName(DeviceTest.PKG, DeviceTest.PKG + ".FakeChat");
    }

    @org.junit.Rule public org.junit.rules.TestName name = new org.junit.rules.TestName();

    @After public void after() {
        if (Tap.lastTrail != null) for (String l : Tap.lastTrail.split("\n"))
            if (l.contains("سمع") || l.contains("الجواب") || l.contains("فهمت") || l.contains("جاهز:") || l.contains("انتهى") || l.contains("إلغاء"))
                android.util.Log.i("AmrVoice", name.getMethodName() + " " + l);
        busy(0);
        Asr.forceThreads = 0;
        Asr.limitOverride = 0;
        Tap.fakeMic = true;
        Mic.fake = false;
        Mic.fakeClips.clear();
        Runner.waPackageOverride = null;
        Runner.waIntentOverride = null;
        if (DeviceTest.inCall()) { DeviceTest.sh("input keyevent KEYCODE_ENDCALL"); DeviceTest.waitFor(() -> !DeviceTest.inCall(), 8000); SystemClock.sleep(1200); }
    }

    /** زي الواقع: ضغطة على الأيقونة، تتكلم، وتسكت → ينفّذ بروحه (بدون ضغطة ثانية). */
    static void speak(String cmdClip, String... answers) {
        Mic.fakeClips.add(wav(cmdClip));
        for (String a : answers) Mic.fakeClips.add(wav(a));
        Rect icon = DeviceTest.icon(0.5f, 0.6f);
        DeviceTest.launchAt(icon);
        assertTrue("الكلام ما وصلش للميكروفون", DeviceTest.waitFor(() -> Mic.fakeDone, 20000));
    }

    /** الطريقة الثانية: «ينفّذ لما تسكت» مطفية، والضغطة الثانية على الأيقونة هي اللي تنفّذ. */
    static void speakAndTap(String cmdClip, String... answers) {
        Prefs.set(DeviceTest.ctx, Prefs.AUTO_RUN, false);
        Mic.fakeClips.add(wav(cmdClip));
        for (String a : answers) Mic.fakeClips.add(wav(a));
        Rect icon = DeviceTest.icon(0.5f, 0.6f);
        DeviceTest.launchAt(icon);
        assertTrue("الكلام ما وصلش للميكروفون", DeviceTest.waitFor(() -> Mic.fakeDone, 20000));
        SystemClock.sleep(400);
        DeviceTest.tapScreen(icon.centerX(), icon.centerY());
    }

    static String trail() { return Tap.lastResult + "\n" + Tap.lastTrail; }

    /** الاسم في سطر «جاهز:» (الرقم ممكن يختلف لو عندك أكثر من جهة بنفس الاسم: يتصل بالأكثر استعمالاً). */
    static String readyLine() {
        for (String l : Tap.lastTrail.split("\n")) if (l.contains("جاهز:")) return l;
        return "";
    }

    static boolean sameName(String line, String name) {
        return Cmd.norm(line).replace(" ", "").contains(Cmd.norm(name).replace(" ", ""));
    }

    static void called(String number) { calledName(number, null); }

    /** اتصل فعلاً، بالرقم هذا أو بأي جهة اسمها هذا الاسم. */
    static void calledName(String number, String name) {
        DeviceTest.finished(90000);
        assertTrue(trail(), Tap.lastOk);
        assertTrue("اتصل بالرقم الغلط\n" + trail(), Tap.lastTrail.contains(number) || (name != null && sameName(readyLine(), name)));
        assertTrue("المكالمة ما طلعتش\n" + trail(), DeviceTest.waitFor(DeviceTest::inCall, 15000));
    }

    static void sentOnWhatsapp(String name, String... textAlternatives) {
        DeviceTest.finished(120000);
        assertTrue(trail(), Tap.lastOk);
        assertNotNull("ما انبعتتش\n" + trail(), FakeChat.sent);
        assertTrue("للشخص الغلط\n" + trail(), sameName(readyLine(), name));
        boolean ok = false;
        for (String t : textAlternatives) if (Match.lev(Cmd.norm(FakeChat.sent), Cmd.norm(t)) <= Math.max(2, t.length() / 4)) ok = true;
        assertTrue("نص الرسالة «" + FakeChat.sent + "»\n" + trail(), ok);
    }

    // ------------------------------------------------ المكالمات

    @Test public void v01_callAbdelazim_libyanVoice() { speak("c01__ly-omar__clean"); calledName(NUM_AZIM, "عبد العظيم"); }

    @Test public void v02_callAbdelazim_noisy() { speak("c01__ly-iman__noisy"); calledName(NUM_AZIM, "عبد العظيم"); }

    @Test public void v03_callAboudi_notAbdelazim_secondTap() { speakAndTap("c02__ly-omar__clean"); called(NUM_ABOUDI); }

    /** «اتصل بوليد صميدة»: اسم صعب على المحرك. لازم يا يتصل بوليد صميدة، يا يسأل/يوقف — أبداً ما يتصلش بحد ثاني. */
    @Test public void v04_hardNameNeverCallsSomeoneElse() {
        speak("c25__ly-omar__clean", "a03__ly-omar__clean");
        DeviceTest.finished(90000);
        if (DeviceTest.inCall()) assertTrue("اتصل بحد ثاني\n" + trail(), sameName(readyLine(), "وليد صميدة"));
        else assertFalse(trail(), Tap.lastOk && Tap.lastTrail.contains("نجح: نتصل"));
    }

    @Test public void v05_callAbdelsalam_similarName() { speak("c20__ly-omar__noisy"); called(NUM_ABDELSALAM); }

    // ------------------------------------------------ واتساب + التأكيد بالصوت

    @Test public void v06_openWhatsappSendToWalid_confirmByVoice() {
        speak("c03__ly-omar__clean", "a01__ly-omar__clean");
        sentOnWhatsapp("وليد صميدة", "نجي بعد شوية", "نجي بعد شويه", "نجي بعد شوي");
    }

    @Test public void v07_sendToKhaledAlsharif_fast() {
        speak("c04__ly-iman__fast", "a02__ly-iman__clean");
        sentOnWhatsapp("خالد الشريف", "نتأخر ربع ساعة", "نتاخر ربع ساعه", "إني نتأخر ربع ساعة");
    }

    @Test public void v08_sendToAbdelazim_notAboudi() {
        speak("c24__ly-omar__noisy", "a05__ly-omar__clean");
        sentOnWhatsapp("عبدالعظيم", "السلام عليكم");
    }

    @Test public void v09_sayToMama_defaultWhatsapp() {
        speak("c05__ly-iman__clean", "a01__ly-iman__noisy");
        sentOnWhatsapp("ماما", "وصلت");
    }

    @Test public void v10_voiceNoDoesNotSend() {
        speak("c17__ly-omar__clean", "a04__ly-omar__clean");
        DeviceTest.finished(90000);
        assertFalse(trail(), Tap.lastOk);
        assertEquals(trail(), null, FakeChat.sent);
        assertTrue(trail(), Tap.lastResult.startsWith("ما بعتش"));
    }

    // ------------------------------------------------ رسالة نصية، فتح تطبيق، ضغطتين بدون كلام

    @Test public void v11_smsToSara_secondTap() {
        speakAndTap("c06__ly-omar__clean", "a01__ly-omar__clean");
        DeviceTest.finished(120000);
        assertTrue(trail(), Tap.lastOk);
        assertTrue(trail(), Tap.lastResult.contains("انبعتت رسالة نصية"));
        assertTrue(trail(), Tap.lastTrail.contains("سارة"));
    }

    @Test public void v12_openWhatsappApp() {
        speak("c09__ly-iman__clean");
        DeviceTest.finished(90000);
        assertTrue(trail(), Tap.lastTrail.contains("فهمت") && Tap.lastTrail.contains("OPEN"));
    }

    @Test public void v13_twoTapsWithoutSpeechOpenSettings() {
        Rect icon = DeviceTest.icon(0.5f, 0.6f);
        DeviceTest.launchAt(icon);
        SystemClock.sleep(1500);
        DeviceTest.tapScreen(icon.centerX(), icon.centerY());
        DeviceTest.finished(10000);
        assertEquals(trail(), "الإعدادات", Tap.lastResult);
        assertTrue(DeviceTest.waitFor(() -> DeviceTest.findSetup() != null, 6000));
        Setup st = DeviceTest.findSetup();
        DeviceTest.ins.runOnMainSync(st::finish);
    }

    @Test public void v14_googleVoiceAndJordanianVoice() {
        speak("c07__google__clean");
        DeviceTest.finished(90000);
        // «رن على الحاج سالم»: الحاج سالم مش في جهات الاتصال هنا → ما يتصلش بحد غلط بدون سؤال
        assertFalse("اتصل بحد غلط بدون سؤال\n" + trail(), DeviceTest.inCall() && !Tap.lastTrail.contains("سالم"));
        Mic.fakeClips.clear();
        speak("c25__jo-kareem__noisy");
        calledName(NUM_WALID, "وليد صميدة");
    }

    /** الأرقام: كم ياخذ المحرك الداخلي للأمر الواحد على المحاكي. */
    @Test public void v15_speedReport() {
        float[] pcm = wav("c03__ly-omar__clean");
        long t = SystemClock.uptimeMillis();
        String s = Asr.hear(DeviceTest.ctx, pcm, pcm.length, Asr.PROMPT_CMD);
        long ms = SystemClock.uptimeMillis() - t;
        android.util.Log.i("AmrVoice", "فهم " + (pcm.length / 16) + "ms صوت في " + ms + "ms: " + s);
        assertNotNull(s);
        assertTrue("بطيء: " + ms + "ms", ms < 60000);
        assertTrue(s, Cmd.norm(s).contains("صميد") || Cmd.norm(s).contains("سميد"));
    }
    // ------------------------------------------------ كلام ليبي عادي (تردد، «عيّط»، «دقلي»، أوامر مركبة)

    @Test public void v16_hesitationThenCall() { speak("n01__ly-omar__clean"); calledName(NUM_AZIM, "عبد العظيم"); }

    @Test public void v17_ayyetLeAboudi() { speak("n04__ly-iman__clean"); called(NUM_ABOUDI); }

    @Test public void v18_daqqliAlaMama_noisy() { speak("n03__ly-omar__noisy"); called(NUM_MAMA); }

    @Test public void v19_openWhatsappThenCall_isOneWhatsappCall() {
        speak("n05__ly-iman__clean");
        DeviceTest.finished(90000);
        // ما يقولش «ما لقيتش تطبيق اسمه واتساب واتصل…»: مكالمة واتساب لوليد صميدة (واتساب مش متثبت في المحاكي)
        assertFalse(trail(), Tap.lastTrail.contains("تطبيق اسمه"));
        assertTrue(trail(), Tap.lastTrail.contains("CALL") && Tap.lastTrail.contains("وليد صميدة") && Tap.lastTrail.contains("واتساب"));
    }

    @Test public void v20_longMessageToMama_confirmYesVariant() {
        speak("n08__ly-omar__clean", "a06__ly-omar__clean");
        sentOnWhatsapp("ماما", "نتعشى برا الليلة", "نتعشو برا الليلة");
    }

    @Test public void v21_confirmNoVariant() {
        speak("c05__ly-omar__clean", "a07__ly-omar__clean");
        DeviceTest.finished(90000);
        assertFalse(trail(), Tap.lastOk);
        assertEquals(trail(), null, FakeChat.sent);
    }

    // ------------------------------------------------ مشاكل ممكن تصير

    /** اسم مش في جهات الاتصال: ما يتصلش بحد غلط. */
    @Test public void v22_unknownNameDoesNotCallSomeoneElse() {
        speak("f01__ly-omar__clean", "a03__ly-omar__clean");
        DeviceTest.finished(90000);
        assertFalse("اتصل بحد غلط\n" + trail(), DeviceTest.inCall());
    }

    /** «اتصل بوليد» وعندك أكثر من وليد: يتصل مباشرة بواحد من «وليد» (الأكثر استعمالاً، زي نسخة 2.3)، مش بحد اسمه غير وليد. */
    @Test public void v23_firstNameOnlyCallsAWalidDirectly() {
        speak("f02__ly-iman__clean");
        DeviceTest.finished(90000);
        assertTrue(trail(), Tap.lastOk);
        assertTrue("اتصل بحد مش اسمه وليد\n" + trail(), Tap.lastTrail.contains("نتصل بـوليد"));
        assertTrue(DeviceTest.waitFor(DeviceTest::inCall, 15000));
    }

    /** تطبيق مش متثبت: رسالة واضحة، بدون تعليق. */
    @Test public void v24_appNotInstalled() {
        speak("f03__ly-omar__clean");
        DeviceTest.finished(60000);
        assertFalse(trail(), Tap.lastOk);
        assertNotNull(Tap.lastResult);
    }

    /** ضجة بس بدون كلام: ما ينفّذ شي. */
    @Test public void v25_noiseOnlyDoesNothing() {
        float[] noise = new float[16000 * 3];
        java.util.Random r = new java.util.Random(1);
        float b = 0;
        for (int i = 0; i < noise.length; i++) { b = 0.97f * b + 0.03f * (r.nextFloat() * 2 - 1); noise[i] = b * 0.6f; }
        Mic.fakeClips.add(noise);
        Rect icon = DeviceTest.icon(0.5f, 0.6f);
        DeviceTest.launchAt(icon);
        assertTrue(DeviceTest.waitFor(() -> Mic.fakeDone, 20000));
        SystemClock.sleep(1500);
        DeviceTest.tapScreen(icon.centerX(), icon.centerY());
        DeviceTest.finished(60000);
        assertFalse("اتصل من ضجة\n" + trail(), DeviceTest.inCall());
        assertEquals(trail(), null, FakeChat.sent);
    }

    /** زر الرجوع وهو يسمع: يلغي، وما يتصلش. */
    @Test public void v26_backCancelsWhileListening() {
        Prefs.set(DeviceTest.ctx, Prefs.AUTO_RUN, false);
        Mic.fakeClips.add(wav("c01__ly-omar__clean"));
        Rect icon = DeviceTest.icon(0.5f, 0.6f);
        DeviceTest.launchAt(icon);
        SystemClock.sleep(800);
        DeviceTest.sh("input keyevent KEYCODE_BACK");
        DeviceTest.finished(15000);
        assertFalse(Tap.lastOk);
        assertFalse(DeviceTest.inCall());
    }

    /** بدون نت (وضع الطيران): المحرك الداخلي يفهم عادي. */
    @Test public void v27_worksInAirplaneMode() {
        DeviceTest.sh("cmd connectivity airplane-mode enable");
        try {
            SystemClock.sleep(1500);
            speak("c05__ly-iman__clean", "a01__ly-iman__clean");
            sentOnWhatsapp("ماما", "وصلت");
        } finally { DeviceTest.sh("cmd connectivity airplane-mode disable"); SystemClock.sleep(1500); }
    }

    /** ضغطة متأخرة على الأيقونة بعد ما بدا ينفّذ بروحه: ما تأكدش الإرسال بالغلط. */
    @Test public void v28_lateTapDoesNotConfirmSend() {
        Mic.fakeClips.add(wav("c17__ly-omar__clean"));
        Mic.fakeClips.add(wav("a07__ly-omar__clean"));
        Rect icon = DeviceTest.icon(0.5f, 0.6f);
        DeviceTest.launchAt(icon);
        assertTrue(DeviceTest.waitFor(() -> Mic.fakeDone, 20000));
        assertTrue("ما سألش «نرسل ولا لا؟»", DeviceTest.waitFor(() -> Tap.live != null && Tap.live.phase() == Tap.Phase.CONFIRM, 60000));
        DeviceTest.tapScreen(icon.centerX(), icon.centerY());
        DeviceTest.finished(90000);
        assertEquals("انبعتت بضغطة متأخرة\n" + trail(), null, FakeChat.sent);
    }

    /** السرعة: من آخر كلمة لين يبدا التنفيذ. */
    @Test public void v29_reactsQuicklyAfterSpeech() {
        speak("c01__ly-omar__clean");
        long t = SystemClock.uptimeMillis();
        assertTrue(DeviceTest.waitFor(() -> Tap.lastTrail != null && Tap.lastTrail.contains("المحرك الداخلي سمع"), 60000));
        long ms = SystemClock.uptimeMillis() - t;
        android.util.Log.i("AmrVoice", "من آخر الكلام لين فهم الأمر على المحاكي: " + ms + "ms");
        calledName(NUM_AZIM, "عبد العظيم");
    }

    // ------------------------------------------------ 3.1: مهام كثيرة في جملة وحدة

    /** «ابعت لماما … وابعت لخالد الشريف … واتصل بعبد العظيم»: تأكيد مرة وحدة، الرسالتين، والمكالمة آخر شي. */
    @Test public void v30_threeTasksInOneSentence() {
        speak("f04__ly-omar__clean", "a01__ly-omar__clean");
        DeviceTest.finished(180000);
        String t = trail();
        assertTrue("ما فهمش 3 مهام\n" + t, Tap.lastTrail.contains("فهمت 3 مهام"));
        assertTrue("الرسالتين ما انبعتوش " + FakeChat.sentAll + "\n" + t, FakeChat.sentAll.size() == 2);
        assertTrue("المكالمة ما طلعتش\n" + t, DeviceTest.waitFor(DeviceTest::inCall, 15000));
        assertTrue("اتصل بالرقم الغلط\n" + t, Tap.lastTrail.contains(NUM_AZIM) || Tap.lastTrail.contains("عبد العظيم") || Tap.lastTrail.contains("عبدالعظيم"));
        assertTrue(t, Tap.lastOk);
    }

    /** نفس الجملة بس «لا» للتأكيد: ولا مهمة تتنفذ. */
    @Test public void v31_manyTasksNoDoesNothing() {
        speak("f04__ly-iman__clean", "a03__ly-omar__clean");
        DeviceTest.finished(120000);
        assertTrue(trail(), FakeChat.sentAll.isEmpty());
        assertFalse("اتصل وهو قال لا\n" + trail(), DeviceTest.inCall());
    }

    // ------------------------------------------------ التلفون مشغول (3.1 كانت تعلق على «لحظة… نفهم في كلامك»)

    private static final java.util.List<Thread> busyThreads = new ArrayList<>();
    private static volatile boolean busyStop;

    /** شغل ثاني على المعالج (زي تسجيل الشاشة أو تطبيق ثاني): n خيوط تحسب بدون وقفة. */
    static void busy(int n) {
        busyStop = true;
        for (Thread t : busyThreads) { try { t.join(); } catch (InterruptedException ignored) { } }
        busyThreads.clear();
        busyStop = false;
        for (int i = 0; i < n; i++) {
            Thread t = new Thread(() -> { double x = 1; while (!busyStop) for (int k = 0; k < 100000; k++) x = Math.sin(x) + 1.0001; }, "busy" + i);
            t.start(); busyThreads.add(t);
        }
    }

    /** 3 أنوية من 4 مشغولة: الأمر يتفهم وينفذ (بخيوط أكثر من الأنوية الفاضية كان ياخذ 16–50 ثانية، وبالـ6: 100). */
    @Test public void v32_busyPhoneStillQuick() {
        busy(3);
        speak("c01__ly-omar__clean");
        long t = SystemClock.uptimeMillis();
        assertTrue(trail(), DeviceTest.waitFor(() -> Tap.lastTrail != null && Tap.lastTrail.contains("المحرك الداخلي سمع"), 40000));
        long ms = SystemClock.uptimeMillis() - t;
        android.util.Log.i("AmrVoice", "التلفون مشغول: من آخر الكلام لين فهم الأمر " + ms + "ms · فهم " + Asr.lastMs + "ms · " + Asr.lastTiming);
        busy(0);
        assertTrue("المحرك بطيء والتلفون مشغول: " + Asr.lastMs + "ms · " + Asr.lastTiming, Asr.lastMs < 20000);
        calledName(NUM_AZIM, "عبد العظيم");
    }

    /** المحرك ثقيل جداً (خيوط أكثر من الأنوية والجهاز مشغول): ما يعلقش أبداً، يقول عاود في وقته، وما يتصلش بحد. */
    @Test public void v33_slowEngineNeverHangs() {
        Asr.forceThreads = 6;
        Asr.limitOverride = 1500;
        busy(3);
        long t0 = SystemClock.uptimeMillis();
        speak("c01__ly-omar__clean");
        long t = SystemClock.uptimeMillis();
        // من آخر الكلام لين يقول «عاود» (مش لين تتسكر النافذة، تقعد ثانيتين باش تقرا الرسالة)
        assertTrue("علق: " + trail(), DeviceTest.waitFor(() -> Tap.lastResult != null, Asr.uiLimitMs() + 10000));
        long ms = SystemClock.uptimeMillis() - t;
        DeviceTest.finished(10000);
        busy(0);
        android.util.Log.i("AmrVoice", "محرك ثقيل: وقف بعد " + ms + "ms · " + Tap.lastResult + " · " + Asr.lastError);
        assertFalse(trail(), Tap.lastOk);
        assertEquals(trail(), Tap.SLOW_MSG, Tap.lastResult);
        assertTrue("طوّل: " + ms + "ms", ms < Asr.uiLimitMs() + 4000);
        assertFalse("اتصل وهو ما فهمش\n" + trail(), DeviceTest.inCall());
    }
}
