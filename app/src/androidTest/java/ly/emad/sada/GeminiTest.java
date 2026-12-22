package ly.emad.sada;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Gemini بسيرفر وهمي على الجهاز: الطلب صح، الرد يتحول لمقاطع، والفشل يرجع للمحرك الداخلي. */
@RunWith(AndroidJUnit4.class)
public class GeminiTest {
    ServerSocket srv;
    final List<String> seen = new CopyOnWriteArrayList<>();
    volatile int code200For = 1; // أول نموذج 404، الثاني 200
    volatile int status = 200;
    static final String REPLY = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"```json\\n[{\\\"start\\\":\\\"00:01\\\",\\\"end\\\":\\\"00:04\\\",\\\"speaker\\\":1,\\\"text\\\":\\\"السلام عليكم شن الأخبار\\\"},{\\\"start\\\":\\\"00:05\\\",\\\"end\\\":\\\"00:08\\\",\\\"speaker\\\":2,\\\"text\\\":\\\"باهي توا نبعتلك الحوالة\\\"},{\\\"start\\\":\\\"00:09\\\",\\\"end\\\":\\\"00:10\\\",\\\"speaker\\\":2,\\\"text\\\":\\\"باهي توا نبعتلك الحوالة\\\"}]\\n```\"}]}}]}";

    @Before public void up() throws Exception {
        srv = new ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            int n = 0;
            while (!srv.isClosed()) {
                try (Socket s = srv.accept()) {
                    s.setSoTimeout(30000);
                    java.io.InputStream in = s.getInputStream();
                    java.io.ByteArrayOutputStream hb = new java.io.ByteArrayOutputStream();
                    int c0, state = 0;
                    while (state < 4 && (c0 = in.read()) >= 0) {   // لين \r\n\r\n
                        hb.write(c0);
                        state = (c0 == '\r' && (state == 0 || state == 2)) || (c0 == '\n' && (state == 1 || state == 3)) ? state + 1 : 0;
                    }
                    String h = new String(hb.toByteArray(), StandardCharsets.UTF_8);
                    int len = 0;
                    for (String line : h.split("\r\n")) if (line.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(line.substring(15).trim());
                    byte[] body = new byte[len]; int got = 0;
                    while (got < len) { int r = in.read(body, got, len - got); if (r < 0) break; got += r; }
                    seen.add(h + "\n" + new String(body, 0, got, StandardCharsets.UTF_8));
                    int st = status != 200 ? status : (n++ < code200For ? 404 : 200);
                    byte[] out = (st == 200 ? REPLY : "{}").getBytes(StandardCharsets.UTF_8);
                    OutputStream o = s.getOutputStream();
                    o.write(("HTTP/1.1 " + st + " X\r\nContent-Type: application/json\r\nContent-Length: " + out.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                    o.write(out); o.flush();
                } catch (Exception ignore) {}
            }
        });
        t.setDaemon(true); t.start();
        GeminiAsr.BASE = "http://127.0.0.1:" + srv.getLocalPort() + "/v1beta/models/";
        new Store(Seed.app()).setGeminiKey("AIzaTEST-not-a-real-key");
        new Store(Seed.app()).setGeminiOn(true);
    }

    @After public void down() throws Exception {
        srv.close();
        GeminiAsr.BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
        new Store(Seed.app()).setGeminiKey("");
    }

    @Test public void requestAndParse() throws Exception {
        Store st = new Store(Seed.app());
        Rec r = Seed.rec(st, Seed.tone(10_000, 24000), "تجربة جيميناي", null, "خط", false, System.currentTimeMillis());
        List<Asr.Seg> segs = GeminiAsr.transcribe(Seed.app(), r.file);
        assertNotNull("ما رجعش مقاطع: " + GeminiAsr.lastError, segs);
        assertEquals("الجملة المكررة لازم تنشال", 2, segs.size());
        assertEquals(1000, segs.get(0).t0);
        assertEquals("السلام عليكم شن الأخبار", segs.get(0).text);
        assertTrue("تبدّل المتكلم يبان", segs.get(1).text.startsWith("— "));
        assertEquals("نموذجين: الأول 404 والثاني رد", 2, seen.size());
        String req = seen.get(1);
        assertTrue(req.contains(":generateContent"));
        assertTrue("المفتاح في الرأس مش في الرابط", req.toLowerCase().contains("x-goog-api-key: aizatest-not-a-real-key") && !req.split("\n")[0].contains("AIza"));
        assertTrue("الصوت مرفق", req.contains("\"mime_type\":\"audio\\/ogg\"") || req.contains("\"mime_type\":\"audio/ogg\""));
        assertTrue("تعليمات اللهجة", req.contains("بنغازي"));
        st.delete(r);
    }

    @Test public void refusedKeyFallsBackToPhoneEngine() throws Exception {
        status = 403;
        assertNull(GeminiAsr.transcribe(Seed.app(), Seed.asset("speech.mp3").getPath()));
        assertTrue(GeminiAsr.lastError, GeminiAsr.lastError.contains("403"));
        if (!Asr.modelReady(Seed.app())) assertTrue(Asr.download(Seed.app(), (d, t) -> {}));
        Store st = new Store(Seed.app());
        AudioEdit.Pcm speech = AudioEdit.decode(Seed.app(), Seed.asset("speech.mp3").getPath());
        Rec r = Seed.rec(st, speech, "رجوع للمحرك الداخلي", null, "خط", false, System.currentTimeMillis());
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final List<Asr.Seg>[] got = new List[1];
        final String[] err = new String[1];
        Transcripts.enqueueNow(Seed.app(), r, (s, e) -> { got[0] = s; err[0] = e; done.countDown(); });
        assertTrue(done.await(15, java.util.concurrent.TimeUnit.MINUTES));
        assertNull("فشل بدل ما يرجع للمحرك الداخلي: " + err[0], err[0]);
        assertFalse(got[0].isEmpty());
        st.delete(r);
    }
}
