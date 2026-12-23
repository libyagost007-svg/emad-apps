package ly.emad.jalib

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** مختبر: صفحة دخول إنستقرام داخل جالب، بأكثر من متصفح وعنوان، شن يرجّع إنستقرام لكل وحدة. */
@RunWith(AndroidJUnit4::class)
class LoginProbe {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val c = ins.targetContext; private val dev = UiDevice.getInstance(ins)
    private val out = File(c.getExternalFilesDir(null), "probe").apply { deleteRecursively(); mkdirs() }
    private val log = StringBuilder()
    private fun note(s: String) { log.append(s).append('\n'); android.util.Log.i("jalib-probe", s); File(out, "probe.txt").writeText(log.toString()) }

    @Test fun probe() {
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 0L
        var def = ""; ins.runOnMainSync { def = WebSettings.getDefaultUserAgent(c) }
        val chrome = "Mozilla/5.0 (Linux; Android 14; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertNotNull(dev.wait(Until.findObject(By.text("جالب")), 30000)); Thread.sleep(1500)
        dev.wait(Until.findObject(By.desc("الإعدادات")), 5000)?.click(); Thread.sleep(1500)
        dev.wait(Until.findObject(By.text("حسابات المواقع")), 8000)?.click(); Thread.sleep(1200)
        TestHooks.web.clear(); TestHooks.ua = null; TestHooks.loginUrl = null
        dev.wait(Until.findObject(By.text("تسجيل الدخول")), 8000)!!.click(); Thread.sleep(15000)
        dev.takeScreenshot(File(out, "1-fallback.png"), 1f, 80); note("== app default (login → fallback)\n" + TestHooks.web.joinToString("\n"))
        note("hint shown: " + (dev.findObject(By.textContains("Log in»")) != null))
        // نضغطوا Log in في صفحة إنستقرام نفسها: هل النموذج يطلع (تنقل داخل الصفحة) ولا يطلب صفحة الدخول من الخادم ويترفض؟
        TestHooks.web.clear()
        val li = dev.wait(Until.findObject(By.text("Log in")), 10000); note("Log in link found: ${li != null}")
        li?.click(); Thread.sleep(15000)
        dev.takeScreenshot(File(out, "2-after-login-tap.png"), 1f, 80)
        note("== after tapping Log in\n" + TestHooks.web.joinToString("\n"))
        val form = listOf("Password", "Phone number", "username", "Log in with Facebook", "Forgot password").associateWith { dev.findObject(By.textContains(it)) != null || dev.findObject(By.descContains(it)) != null }
        note("form fields: $form")
        // Open Instagram (يفتح التطبيق) لازم يقعد داخل جالب
        dev.wait(Until.findObject(By.text("إلغاء")), 5000)?.click(); Thread.sleep(1500)
        TestHooks.ua = null; TestHooks.loginUrl = null
    }
}
