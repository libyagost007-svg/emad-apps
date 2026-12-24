package ly.emad.jalib

import android.content.Intent
import android.webkit.CookieManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * ريلز إنستقرام المقيّدة: الرسالة الصح، الدخول من نفس الشاشة، الرجوع والجلب وحده، الدخول المنتهي، الحساب الممنوع.
 * ما فيه حساب حقيقي: الدخول يتحاكى بكوكي sessionid وهمية، والجلب بعد الدخول بمعلومات جاهزة.
 */
@RunWith(AndroidJUnit4::class)
class IgGateTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val dev = UiDevice.getInstance(ins)
    private val out = File(c.getExternalFilesDir(null), "ig").apply { deleteRecursively(); mkdirs() }; private var n = 1
    private val log = StringBuilder()
    private val reel = "https://www.instagram.com/reel/DhIauppNAde/?igsh=test"
    private val restrictedMsg = "ERROR: [Instagram] DhIauppNAde: This content isn't available to everyone: It can't be seen by certain audiences."
    private val expiredMsg = "[debug] [Instagram] Found Instagram account cookies\nERROR: [Instagram] DhIauppNAde: Failed to parse JSON (caused by JSONDecodeError(\"Expecting value in '<!DOCTYPE ': line 1 column 1 (char 0)\"))"

    private fun shot(s: String) { dev.takeScreenshot(File(out, "%d-%s.png".format(java.util.Locale.US, n++, s)), 1f, 90) }
    private fun note(s: String) { log.append(s).append('\n'); android.util.Log.i("jalib-ig", s); File(out, "ig.txt").writeText(log.toString()) }
    private fun onScreen(o: androidx.test.uiautomator.UiObject2) = runCatching { val b = o.visibleBounds; b.width() > 4 && b.height() > 4 && b.centerX() in 0 until dev.displayWidth }.getOrDefault(false)
    private fun find(t: String, ms: Long = 15000): androidx.test.uiautomator.UiObject2? {
        val end = System.currentTimeMillis() + ms
        while (true) {
            (dev.findObjects(By.textContains(t)) + dev.findObjects(By.descContains(t))).firstOrNull { onScreen(it) }?.let { return it }
            if (System.currentTimeMillis() > end) return null
            Thread.sleep(250)
        }
    }
    private fun see(t: String, ms: Long = 20000) { if (find(t, ms) == null) { shot("missing"); diag(); fail("لم يظهر: $t") } }
    /** لو شي ما ظهرش: شن اللي على الشاشة، وحالة الدخول، باش يبان في سجل البناء نفسه. */
    private fun diag() {
        val texts = dev.findObjects(By.textContains("")).mapNotNull { runCatching { it.text }.getOrNull() }.filter { it.isNotBlank() }.distinct().take(40)
        var page: String? = null; var after = -1
        ins.runOnMainSync { androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<MainActivity>().firstOrNull()?.let { page = it.page; after = it.afterLogin } }
        note("DIAG page=$page afterLogin=$after loggedIn=${Cookies.has(c, "instagram")} info=${TestHooks.info != null} err=${TestHooks.err != null}\nDIAG screen: " + texts.joinToString(" | "))
    }
    private fun tap(t: String, ms: Long = 15000) { val o = find(t, ms); if (o == null) { shot("missing"); fail("لم يظهر: $t") }
        try { o!!.click() } catch (e: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500); find(t, ms)!!.click() } }
    private fun enterUrl(u: String) {
        find("مسح", 1500)?.click(); Thread.sleep(400)
        val f = dev.wait(Until.findObject(By.desc("رابط الفيديو")), 10000)
        assertNotNull("حقل الرابط", f); f!!.click(); Thread.sleep(300); f.text = u; Thread.sleep(400); dev.pressBack(); Thread.sleep(300)
        // لو جلب قبله لسه شغال (إنستقرام الحقيقي بطيء) نستنوا الزر يرجع
        find("جلب الفيديو", 90000)
        // الضغطة بعد قفل الكيبورد أحياناً ما توصلش: نتأكدوا إن الجلب بدا (عدّاد في التطبيق) ونعاودوا
        for (i in 0 until 4) { val n = TestHooks.fetches; tap("جلب الفيديو"); val e = System.currentTimeMillis() + 3000
            while (TestHooks.fetches == n && System.currentTimeMillis() < e) Thread.sleep(150)
            if (TestHooks.fetches != n) return; Thread.sleep(500) }
        fail("زر الجلب ما اشتغلش")
    }
    private fun fakeLogin() = ins.runOnMainSync {
        val cm = CookieManager.getInstance()
        cm.setCookie("https://www.instagram.com", "sessionid=1234%3AFAKE%3A1; Domain=.instagram.com; Path=/; Secure; HttpOnly")
        cm.setCookie("https://www.instagram.com", "csrftoken=fakecsrf; Domain=.instagram.com; Path=/; Secure")
        cm.setCookie("https://www.instagram.com", "ds_user_id=1234; Domain=.instagram.com; Path=/; Secure"); cm.flush()
    }
    private fun clearLogin() { Cookies.remove(c, "instagram"); ins.runOnMainSync { CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush() }; Thread.sleep(500) }

    @Test fun gateRules() {
        clearLogin()
        assertEquals(Gate.IG_LOGIN, Engine.gate(c, restrictedMsg))
        assertEquals(Gate.IG_VISITOR_LIMIT, Engine.gate(c, "ERROR: [Instagram] X: Instagram sent an empty media response. Check if this post is accessible"))
        assertEquals(Gate.IG_VISITOR_LIMIT, Engine.gate(c, "ERROR: [Instagram] X: The webpage request was redirected to the login page. You have exceeded the rate-limit for accessing posts anonymously"))
        assertEquals(Gate.IG_LOGIN, Engine.gate(c, "ERROR: [Instagram] X: Restricted Video: You must be 18 years old"))
        assertEquals(Gate.NONE, Engine.gate(c, "ERROR: [Instagram] X: Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>"))
        assertEquals(Gate.NONE, Engine.gate(c, "ERROR: [youtube] abc: Sign in to confirm your age"))
        assertEquals(Gate.NONE, Engine.gate(c, null))
        assertEquals(Gate.IG_EXPIRED, Engine.gate(c, "WARNING: [Instagram] The provided Instagram account cookies are no longer valid\nERROR: [Instagram] X: This content isn't available to everyone"))
        // بدون sessionid ما يتحسبش دخول
        ins.runOnMainSync { CookieManager.getInstance().setCookie("https://www.instagram.com", "csrftoken=x; Domain=.instagram.com; Path=/"); CookieManager.getInstance().flush() }
        var ok = true; ins.runOnMainSync { ok = Cookies.capture(c, sitesList.first { it.key == "instagram" }) }
        assertFalse("دخول بدون sessionid", ok); assertFalse(Cookies.has(c, "instagram"))
        fakeLogin(); ins.runOnMainSync { ok = Cookies.capture(c, sitesList.first { it.key == "instagram" }) }
        assertTrue("الدخول اتلقط", ok); assertTrue(Cookies.has(c, "instagram"))
        val file = Engine.cookieFile(c).readText(); assertTrue("ملف المحرك فيه الجلسة", file.contains("\tsessionid\t"))
        // المحرك مسح الجلسة من ملفه: قبل الطلب الجاي ترجع من حسابات المواقع
        Engine.cookieFile(c).writeText("# Netscape HTTP Cookie File\n"); Cookies.sync(c); assertTrue(Engine.cookieFile(c).readText().contains("\tsessionid\t"))
        assertEquals(Gate.IG_EXPIRED, Engine.gate(c, expiredMsg))
        assertEquals(Gate.IG_BLOCKED, Engine.gate(c, restrictedMsg))
        clearLogin()
        note("gate rules OK")
    }

    @Test fun flow() {
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 0L
        clearLogin(); TestHooks.info = null
        try {
            // ١) الجلب الحقيقي من إنستقرام بدون حساب: نفس اللي صار على جواله، لكن بالرسالة والأزرار الجديدة
            c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            assertNotNull(dev.wait(Until.findObject(By.text("جالب")), 30000)); Thread.sleep(1500)
            enterUrl(reel)
            val real = find("هذا الريل مقيّد على الزوار", 120000)
            note("real fetch, no account: " + (if (real != null) "restricted card shown" else "card NOT shown"))
            if (real == null) { diag(); TestHooks.err = restrictedMsg; enterUrl(reel); see("هذا الريل مقيّد على الزوار") }
            Thread.sleep(800); shot("ريل-مقيد-بدون-حساب")
            see("سجّل الدخول إلى إنستقرام واجلبه")

            // ٢) صفحة الدخول داخل جالب (صفحة إنستقرام الحقيقية)
            tap("سجّل الدخول إلى إنستقرام واجلبه"); see("سجّل الدخول إلى حسابك في إنستقرام"); Thread.sleep(12000); shot("صفحة-الدخول")

            // ٣) الدخول كمل: جالب يلقطه وحده ويرجع يجيب الريل بدون ما تضغط شي
            TestHooks.err = null
            TestHooks.info = Info(reel, "ريل مقيّد · lepetomanepuant", null, 11, "instagram", listOf(Quality(1080, 4_200_000), Quality(720, 2_600_000)), 180_000, false)
            // الكوكي الوهمية لو وصلت لإنستقرام يمسحها في ثانية (جلسة مش صحيحة)، فنوقفوا الصفحة قبل ما نحطوها.
            // في الدخول الحقيقي إنستقرام هو اللي يحط الجلسة الصحيحة، فما فيش سباق.
            ins.runOnMainSync {
                val act = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<MainActivity>().first()
                fun walk(v: android.view.View) { if (v is android.webkit.WebView) { v.stopLoading(); v.loadUrl("about:blank") } else if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
                walk(act.window.decorView)
            }
            Thread.sleep(1500)
            fakeLogin()
            see("وهذا الريل المقيّد جاهز", 20000); Thread.sleep(800); shot("دخلت-وجاب-الريل")
            assertTrue(Cookies.has(c, "instagram"))
            note("auto-detected login and refetched")

            // ٤) الدخول انتهى
            TestHooks.info = null; TestHooks.err = expiredMsg; enterUrl(reel)
            see("انتهت جلسة دخولك إلى إنستقرام"); Thread.sleep(800); shot("الدخول-انتهى")
            assertFalse("الدخول المنتهي يتمسح", Cookies.has(c, "instagram")); see("سجّل الدخول من جديد واجلبه")

            // ٥) داخل، لكن إنستقرام مانع الريل على الحساب
            fakeLogin(); ins.runOnMainSync { Cookies.capture(c, sitesList.first { it.key == "instagram" }) }
            TestHooks.err = restrictedMsg; enterUrl(reel)
            see("يحجب هذا الريل حتى عن حسابك"); Thread.sleep(800); shot("الحساب-ممنوع")
            see("حساب آخر")

            // ٦) حسابات المواقع
            TestHooks.err = null
            tap("الإعدادات"); Thread.sleep(1500); tap("حسابات المواقع"); Thread.sleep(1200); shot("حسابات-المواقع")
            dev.pressBack(); Thread.sleep(600); dev.pressBack(); Thread.sleep(600)

            // ٧) ريل عام بدون حساب: ما تغيرش شي
            clearLogin(); enterUrl("https://www.instagram.com/reel/Chunk8-jurw/")
            val pub = find("تحميل الفيديو", 60000); note("public reel without account: " + (if (pub != null) "preview OK" else "not shown: " + (find("يتطلب إنستقرام تسجيل الدخول", 1000)?.let { "visitor-limit card" } ?: find("مقيّد", 1000)?.let { "restricted card" } ?: "other")))
            Thread.sleep(800); shot("ريل-عام")
            // زائر مقفول (كثرة طلبات): نفس الدخول يحلها
            TestHooks.err = "ERROR: [Instagram] X: The webpage request was redirected to the login page. You have exceeded the rate-limit for accessing posts anonymously"
            enterUrl(reel); see("يتطلب إنستقرام تسجيل الدخول لجلب هذا الفيديو"); Thread.sleep(800); shot("زائر-مقفول"); TestHooks.err = null
            note("DONE")
        } finally { TestHooks.err = null; TestHooks.info = null; clearLogin() }
    }
}
