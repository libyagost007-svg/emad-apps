package ly.emad.jalib

import android.net.TrafficStats
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * صفحة دخول إنستقرام على نت 30 ك.ب في الثانية (part.sh يمرر النت على وكيل بطيء): لازم يبان التحميل من أول ثواني
 * (في 1.3 كانت بيضا)، و«دخلت» مقفول لين الصفحة تبان، وبعدها خانات الدخول الحقيقية تظهر. ونقطع النت: رسالة عربية وزر إعادة.
 * ما فيش أي تسجيل دخول لحساب.
 */
@RunWith(AndroidJUnit4::class)
class LoginTest : TestKit("login") {
    private fun webFields() = dev.findObjects(By.clazz("android.webkit.WebView")).sumOf { w -> runCatching { w.findObjects(By.clazz("android.widget.EditText")).size }.getOrDefault(0) }
    private fun open() { onMain { it.page = "accounts" }; see("حسابات المواقع"); val b = dev.findObjects(By.text("تسجيل الدخول")).firstOrNull(); assertNotNull(b); b!!.click() }
    private fun doneOff() = find("زر تم الدخول معطّل", 1500) != null
    private fun doneOn() = dev.findObject(By.desc("زر تم الدخول")) != null
    private fun airplane(on: Boolean) = sh("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}")

    private fun loginLink() = dev.findObject(By.text(java.util.regex.Pattern.compile("(?i)\\s*log ?in\\s*")))
    // خانات الدخول الحقيقية: من شجرة الشاشة أو من الصفحة نفسها (خانات كتابة باينة)
    private fun inputs() = LoginProbe.js.split("|").getOrNull(3)?.toIntOrNull() ?: 0
    private fun fieldsAppear(ms: Long, what: String) {
        val t0 = System.currentTimeMillis(); var tapped = false; var opened = false; var lastJs = ""
        until(ms, "$what (js=${LoginProbe.js})") {
            if (LoginProbe.js != lastJs) { lastJs = LoginProbe.js; note("page: ${lastJs.take(300)}") }
            val waited = System.currentTimeMillis() - t0
            // لو إنستقرام فتح الرئيسية بدل صفحة الدخول: نضغطوا Log in فيها، ولو ما لقيناهاش نفتحوا صفحة الدخول نفسها
            if (!tapped && LoginProbe.visible && inputs() < 2 && waited > 15000) loginLink()?.let { tapped = true; it.click(); note("home page: tapped Log in") }
            if (!opened && LoginProbe.visible && inputs() < 2 && waited > 40000) { opened = true; LoginProbe.open?.invoke("https://www.instagram.com/accounts/login/"); note("opened the login page directly") }
            webFields() >= 2 || inputs() >= 2
        }
        note("fields: tree=${webFields()} page=${inputs()}")
    }

    @Test fun slowLogin() {
        try {
            fresh()
            note("phone proxy: ${sh("settings get global http_proxy").trim()}")
            val t0 = System.currentTimeMillis()
            open()
            // نت 30 ك.ب في الثانية (part.sh): من أول ثواني شاشة التحميل باينة و«دخلت» مقفول (في 1.3 كانت الصفحة بيضا بلا شي)
            see("جارٍ فتح صفحة الدخول", 5000); shot("loading")
            assertTrue("«دخلت» لازم يكون مقفول قبل ما الصفحة تجهز (js=${LoginProbe.js} ready=${LoginProbe.visible})", doneOff() && !LoginProbe.visible)
            note("loading shown at ${System.currentTimeMillis() - t0}ms")
            // دقيقة ونص: الصفحة لسه على الشعار الأبيض، فالتحميل لازم يقعد باين بكم نزل، ثم رسالة النت الضعيف وزر الإعادة
            see("ك.ب في الثانية", 30000)
            see("الإنترنت ضعيف جدًا", 120000); shot("slow")
            assertTrue("شاشة التحميل لازم تقعد والصفحة مش جاهزة", find("جارٍ فتح صفحة الدخول", 1000) != null)
            assertTrue("«دخلت» لازم يقعد مقفول (js=${LoginProbe.js})", doneOff() && !LoginProbe.visible)
            note("slow note at ${(System.currentTimeMillis() - t0) / 1000}s after ${LoginProbe.kb} KB, ready=${LoginProbe.visible} js=${LoginProbe.js}")

            // يرجع النت العادي: «حاول مرة ثانية» تفتح خانات الدخول الحقيقية
            sh("settings put global http_proxy :0"); Thread.sleep(3000)
            val t1 = System.currentTimeMillis(); tap("حاول مرة أخرى")
            fieldsAppear(180000, "خانات دخول إنستقرام ما ظهرتش بعد ما رجع النت")
            note("LOGIN FIELDS ${(System.currentTimeMillis() - t1) / 1000}s after retry on normal network, ${LoginProbe.kb} KB"); shot("fields")
            until(10000, "شاشة التحميل ما راحتش") { find("جارٍ فتح صفحة الدخول", 300) == null }
            until(10000, "«دخلت» لازم يشتغل بعد ما الصفحة جهزت") { doneOn() }
            tap("إلغاء"); Thread.sleep(1000)

            // بلا نت: رسالة عربية وزر إعادة، ولما يرجع النت تفتح
            airplane(true); Thread.sleep(3000)
            open(); see("تعذّر فتح صفحة الدخول", 60000); see("حاول مرة أخرى"); shot("offline")
            assertTrue("«دخلت» لازم يكون مقفول بلا نت", doneOff())
            airplane(false); Thread.sleep(8000)
            tap("حاول مرة أخرى"); see("جارٍ فتح صفحة الدخول", 8000)
            fieldsAppear(180000, "ما فتحتش بعد ما رجع النت")
            shot("after-retry"); note("retry after offline ok"); tap("إلغاء")
        } finally { runCatching { airplane(false) }; shot("end") }
    }
}
