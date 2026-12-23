package ly.emad.jalib

import android.net.TrafficStats
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * صفحة دخول إنستقرام على نت بطيء (part.sh يبطّئ نت الهاتف الافتراضي): لازم يبان التحميل بنسبته من أول ثواني
 * (في 1.3 كانت بيضا)، و«دخلت» مقفول لين الصفحة تبان، وبعدها خانات الدخول الحقيقية تظهر. ونقطع النت: رسالة عربية وزر إعادة.
 * ما فيش أي تسجيل دخول لحساب.
 */
@RunWith(AndroidJUnit4::class)
class LoginTest : TestKit("login") {
    private fun webFields() = dev.findObjects(By.clazz("android.webkit.WebView")).sumOf { w -> runCatching { w.findObjects(By.clazz("android.widget.EditText")).size }.getOrDefault(0) }
    private fun open() { onMain { it.page = "accounts" }; see("حسابات المواقع"); val b = dev.findObjects(By.text("تسجيل الدخول")).firstOrNull(); assertNotNull(b); b!!.click() }
    private fun airplane(on: Boolean) = sh("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}")

    @Test fun slowLogin() {
        try {
            fresh()
            val rx0 = TrafficStats.getUidRxBytes(android.os.Process.myUid()); val t0 = System.currentTimeMillis()
            open()
            // من أول ثواني: التحميل باين، و«دخلت» مقفول
            see("يفتح صفحة الدخول", 5000); shot("loading")
            assertFalse("«دخلت» لازم يكون مقفول قبل ما الصفحة تبان", see("زر دخلت").isEnabled)
            note("loading shown at ${(System.currentTimeMillis() - t0)}ms, progress=${LoginProbe.progress}")
            // خانات الدخول الحقيقية (لو إنستقرام فتح الرئيسية بدل صفحة الدخول: نضغطوا Log in فيها)
            var tappedHome = false
            until(240000, "خانات دخول إنستقرام ما ظهرتش") {
                if (!tappedHome && LoginProbe.visible && webFields() == 0 && System.currentTimeMillis() - t0 > 40000) {
                    dev.findObject(By.text("Log in"))?.let { tappedHome = true; it.click(); note("home page: tapped Log in") }
                }
                webFields() >= 2
            }
            val kb = (TrafficStats.getUidRxBytes(android.os.Process.myUid()) - rx0) / 1024; val sec = (System.currentTimeMillis() - t0) / 1000
            note("LOGIN FIELDS after ${sec}s, $kb KB (≈ ${kb / maxOf(sec, 1)} KB/s)"); shot("fields")
            until(10000, "شاشة التحميل ما راحتش") { find("يفتح صفحة الدخول", 300) == null }
            assertTrue("«دخلت» لازم يشتغل بعد ما الصفحة بانت", see("زر دخلت").isEnabled)
            tap("إلغاء"); Thread.sleep(1000)

            // بلا نت: رسالة عربية وزر إعادة، ولما يرجع النت تفتح
            airplane(true); Thread.sleep(3000)
            open(); see("صفحة الدخول ما فتحتش", 60000); see("حاول مرة ثانية"); shot("offline")
            assertFalse(see("زر دخلت").isEnabled)
            airplane(false); Thread.sleep(8000)
            tap("حاول مرة ثانية"); see("يفتح صفحة الدخول", 8000)
            until(240000, "ما فتحتش بعد ما رجع النت") {
                if (LoginProbe.visible && webFields() == 0) dev.findObject(By.text("Log in"))?.click()
                webFields() >= 2
            }
            shot("after-retry"); note("retry after offline ok"); tap("إلغاء")
        } finally { runCatching { airplane(false) }; shot("end") }
    }
}
