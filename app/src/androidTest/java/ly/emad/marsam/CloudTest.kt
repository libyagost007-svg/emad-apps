package ly.emad.marsam

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException

/** The integration layer against a pretend service that gives every ending in turn. No real Gemini here: that needs the person's own key. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class CloudTest {
    private val c = Lab.c; private fun photo(seed: Long = 5): Photo { val b = Lab.scene(1200, 900, seed); Lab.ball(b, 420f, 600f, 80f); return Lab.photo(Lab.jpeg(b, "cloud$seed.jpg")) }; private fun mask(p: Photo) = Lab.disc(p.src.view.width, p.src.view.height, 420f, 600f, 86f)
    private fun err(code: Int, status: String, msg: String) = code to JSONObject().put("error", JSONObject().put("code", code).put("status", status).put("message", msg)).toString()
    private fun fin(r: String, words: String = "") = 200 to JSONObject().put("candidates", JSONArray().put(JSONObject().put("finishReason", r).put("content", JSONObject().put("parts", if (words == "") JSONArray() else JSONArray().put(JSONObject().put("text", words)))))).toString()
    private fun block(r: String) = 200 to JSONObject().put("promptFeedback", JSONObject().put("blockReason", r)).toString()

    /** Every way of declining: shown, final, and the phone does not do it instead. */
    @Test fun a_refusalsAreFinal() { val cases = listOf("SAFETY" to fin("SAFETY"), "IMAGE_SAFETY" to fin("IMAGE_SAFETY"), "PROHIBITED_CONTENT" to fin("PROHIBITED_CONTENT"), "IMAGE_PROHIBITED_CONTENT" to fin("IMAGE_PROHIBITED_CONTENT"), "RECITATION" to fin("RECITATION"), "IMAGE_RECITATION" to fin("IMAGE_RECITATION"), "SPII" to fin("SPII"), "BLOCKLIST" to fin("BLOCKLIST"), "blocked prompt" to block("SAFETY"), "blocked prompt 2" to block("PROHIBITED_CONTENT"), "blocked prompt 3" to block("OTHER"), "says no in words" to fin("STOP", "I can't help with editing this image."), "error with policy" to err(400, "INVALID_ARGUMENT", "The request was blocked by our safety policy"))
        for ((i, k) in cases.withIndex()) { val (n, a) = k; val p = photo(100L + i); val before = Lab.px(p.shown()); val s = Lab.Server { _, _ -> a }; val name = "ref$i"; val w = Lab.work(s, name); fun tryIt(q: Photo, m: Bitmap, by: Mode, x: Work = w): Stopped? = try { x.rebuild(q, m, by); null } catch (e: Stopped) { e }
            val e = tryIt(p, mask(p), Mode.GEMINI); assertNotNull(n, e); assertTrue(n, e!!.refused); assertEquals("$n: asked once", 1, s.asked.size); assertEquals("$n: nothing ran", 0, w.ran.size); assertArrayEquals(before, Lab.px(p.shown()))
            // the same again: with Gemini, on the phone, with a slightly different mask, after the app was closed, and from a copy of the picture at another size
            val copy = Lab.photo(Lab.jpeg(Pic.shrink(p.src.view, 900, 675), "copy$i.jpg", 80)); for ((t, x) in listOf("again" to tryIt(p, mask(p), Mode.GEMINI), "phone" to tryIt(p, mask(p), Mode.PHONE), "mask" to tryIt(p, Lab.disc(1200, 900, 440f, 590f, 70f), Mode.PHONE), "restart" to tryIt(p, mask(p), Mode.PHONE, Lab.work(s, name)), "copy" to tryIt(copy, Lab.disc(900, 675, 315f, 450f, 60f), Mode.PHONE))) { assertNotNull("$n $t", x); assertTrue("$n $t", x!!.refused) }; assertEquals("$n: never sent again", 1, s.asked.size)
            // another place in the same picture is another task
            val g = w.rebuild(p, Lab.disc(1200, 900, 950f, 700f, 40f), Mode.PHONE); assertEquals(Mode.PHONE, g.by); Lab.log("refused", "case", n.replace(' ', '_'), "asked", s.asked.size, "phone_ran", false) } }

    /** Every fault: the phone does it, and says why. */
    @Test fun b_faultsGoToThePhone() { val cases = listOf<Triple<String, Why, () -> Pair<Int, String>>>(Triple("no network", Why.OFFLINE) { throw IOException("Unable to resolve host") }, Triple("timeout", Why.TIMEOUT) { throw SocketTimeoutException() }, Triple("quota", Why.QUOTA) { err(429, "RESOURCE_EXHAUSTED", "You exceeded your current quota") }, Triple("free tier has none", Why.BILLING) { err(429, "RESOURCE_EXHAUSTED", "Quota exceeded for metric free_tier_requests, limit: 0") }, Triple("server 500", Why.SERVER) { err(500, "INTERNAL", "An internal error has occurred") }, Triple("server 503", Why.SERVER) { err(503, "UNAVAILABLE", "The model is overloaded") }, Triple("504", Why.TIMEOUT) { err(504, "DEADLINE_EXCEEDED", "Deadline expired") }, Triple("bad key", Why.BAD_KEY) { err(400, "INVALID_ARGUMENT", "API key not valid. Please pass a valid API key.") }, Triple("403", Why.BAD_KEY) { err(403, "PERMISSION_DENIED", "Method doesn't allow unregistered callers") })
        for ((i, k) in cases.withIndex()) { val (n, why, f) = k; val p = photo(200L + i); val s = Lab.Server { _, _ -> f() }; val w = Lab.work(s); val g = w.rebuild(p, mask(p), Mode.GEMINI); assertEquals(n, Mode.PHONE, g.by); assertTrue("$n: ${g.note}", g.note!!.startsWith(why.say)); assertEquals("$n: asked once", 1, s.asked.size); assertEquals(listOf("REBUILD"), w.ran); w.rebuild(p, mask(p), Mode.PHONE); Lab.log("fault", "case", n.replace(' ', '_'), "by", g.by) }
        val w = Work(c, Gemini({ null }) { _, _, _ -> error("no key, no request") }, Ledger(File(Lab.out, "nk.txt")), Guard.Log(File(Lab.out, "nk2.txt"))); val p = photo(300); val g = w.rebuild(p, mask(p), Mode.GEMINI); assertTrue(g.note!!.startsWith(Why.NO_KEY.say)) }

    /** Broken or strange answers: nothing of them is used, and nothing is done in their place without a tap. */
    @Test fun c_strangeAnswers() { val p = photo(400); for ((n, a) in listOf("empty" to (200 to ""), "not json" to (200 to "<html>sign in</html>"), "no candidates" to (200 to "{}"), "broken picture" to (200 to JSONObject().put("candidates", JSONArray().put(JSONObject().put("finishReason", "STOP").put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/png").put("data", "bm90IGEgcGljdHVyZQ=="))))))).toString()))) { val s = Lab.Server { _, _ -> a }; val w = Lab.work(s); val e = try { w.rebuild(p, mask(p), Mode.GEMINI); null } catch (e: Stopped) { e }; assertNotNull(n, e); assertFalse(n, e!!.refused); w.rebuild(p, mask(p), Mode.PHONE) }
        for (a in listOf("{\"light\":10,\"contrast\":5,\"warm\":0,\"sat\":900}", "{\"light\":10}", "{\"light\":10,\"contrast\":5,\"warm\":0,\"sat\":0,\"delete\":true}", "{\"light\":\"x\",\"contrast\":5,\"warm\":0,\"sat\":0}")) { val e = try { Lab.work(Lab.Server { _, _ -> Lab.good(a) }).tune(p, Mode.GEMINI); null } catch (e: Stopped) { e }; assertNotNull(a, e) }; val g = Lab.work(Lab.Server { _, _ -> Lab.good("{\"light\":10,\"contrast\":5,\"warm\":-20,\"sat\":0}") }).tune(p, Mode.GEMINI); assertEquals(Look(.1f, .05f, -.2f, 0f), g.value) }

    /** A returned picture: only the marked place is taken, whatever else it changed; both results are kept to choose from. */
    @Test fun d_onlyTheMarkedPlace() { val p = photo(500); val W = p.src.w; val H = p.src.h; val s = Lab.Server { _, j -> val parts = j.getJSONArray("contents").getJSONObject(0).getJSONArray("parts"); assertEquals(3, parts.length()); val g = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888); g.eraseColor(Color.rgb(100, 130, 62)); Lab.image(g) }; val m = mask(p); val a = Lab.work(s); val g = a.rebuild(p, m, Mode.GEMINI); assertEquals(Mode.GEMINI, g.by); val h = a.rebuild(p, m, Mode.PHONE); val R = Rect(0, 0, W, H); val o = p.full(R); for ((n, q) in listOf("gemini" to g.value, "phone" to h.value)) { val z = p.full(R, Step(listOf(q))); val (_, most) = Lab.diff(o, z) { x, y -> kotlin.math.hypot(x - 420f, y - 600f) > 100 }; assertEquals(n, 0, most); Lab.save(z, "both_$n") }; assertTrue(Lab.diff(p.full(R, Step(listOf(g.value))), p.full(R, Step(listOf(h.value)))).second > 0) }
    /** Words read from the picture are never part of what is asked. */
    @Test fun e_whatIsSent() { val k = Trial.cases.first(); val s = Lab.Server { _, _ -> err(503, "UNAVAILABLE", "") }; Lab.work(s).read(k.draw(c), Mode.GEMINI, "t"); val all = s.asked.single().second; val t = all.getJSONObject("systemInstruction").toString() + all.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").let { a -> (0 until a.length()).mapNotNull { a.getJSONObject(it).optString("text").ifBlank { null } } }; assertFalse(t, t.any { it in '\u0600'..'\u06ff' }); assertTrue(all.getJSONObject("generationConfig").has("responseSchema")) }
    @Test fun f_keyIsLocked() { val k = "AIzaTest-0123456789-pretend"; Key.save(c, k); assertTrue(Key.has(c)); assertEquals(k, Key.load(c)); val f = File(c.filesDir, "gk.bin").readBytes().toString(Charsets.ISO_8859_1); assertFalse("AIza" in f); val all = c.filesDir.parentFile!!.walk().filter { it.isFile && it.length() < 2_000_000 }.filter { k in it.readBytes().toString(Charsets.ISO_8859_1) }.toList(); assertEquals(emptyList<File>(), all); Key.clear(c); assertNull(Key.load(c)); assertFalse(Key.has(c)) }
    /** The real door to the network, with no network behind it. */
    @Test fun g_realDoorOffline() { Lab.dev.executeShellCommand("svc wifi disable"); Lab.dev.executeShellCommand("svc data disable"); try { android.os.SystemClock.sleep(3000); val o = Gemini({ "k" }).run(Task.ELEMENTS, listOf(ByteArray(10))); assertTrue("$o ${(o as? Outcome.Unusable)?.why}", o is Outcome.Unavailable); Lab.log("offline", "why", (o as Outcome.Unavailable).why); assertTrue(o.why == Why.OFFLINE || o.why == Why.TIMEOUT) } finally { Lab.dev.executeShellCommand("svc wifi enable"); Lab.dev.executeShellCommand("svc data enable") } }
}
