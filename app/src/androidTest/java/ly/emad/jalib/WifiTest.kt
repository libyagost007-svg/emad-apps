package ly.emad.jalib

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** الواي فاي بس للتحميل الكبير: القاعدة نفسها، والشاشة، وتجربة حقيقية على بيانات الجوال (الواي فاي طافي). */
@RunWith(AndroidJUnit4::class)
class WifiTest : TestKit("wifi") {
    private fun metered(): Boolean? {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return null
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return null
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    @Test fun wifiLimit() {
        try {
            // 1) القاعدة
            val mb = 1_000_000L
            assertFalse(Engine.waitsForWifi(false, true, 50, 500 * mb))        // الخيار طافي
            assertFalse(Engine.waitsForWifi(true, false, 50, 500 * mb))        // على الواي فاي
            assertTrue(Engine.waitsForWifi(true, true, 0, 1 * mb))             // «الكل»
            assertFalse(Engine.waitsForWifi(true, true, 50, 10 * mb))          // صغير يمشي على البيانات
            assertTrue(Engine.waitsForWifi(true, true, 50, 80 * mb))           // كبير يستنى
            assertTrue(Engine.waitsForWifi(true, true, 50, 0))                 // حجم مش معروف = كبير
            note("rule ok")

            // 2) الشاشة: الحدود تبان لما الخيار يشتغل
            fresh()
            ins.runOnMainSync { Prefs.saveWifi(false); Prefs.saveWifiLimit(0) }
            onMain { it.page = "settings" }; see("التحميل على الواي فاي فقط")
            assertTrue(gone("أكبر من 50 م.ب", 1500))
            tap("التحميل على الواي فاي فقط"); see("أكبر من 50 م.ب"); tap("أكبر من 50 م.ب"); Thread.sleep(500); shot("settings-limit")
            assertTrue(Prefs.wifiOnly); assertEquals(50, Prefs.wifiLimit)
            onMain { it.page = null }; Thread.sleep(800)

            // 3) حقيقي: نطفوا الواي فاي ونقعدوا على بيانات الجوال
            note("wifi off: " + sh("svc wifi disable")); Thread.sleep(8000)
            val m = metered(); note("on data: metered=$m")
            if (m != true) { note("SKIP live part: the emulator has no mobile data network (metered=$m)"); return }
            val small = Job(url = "$clipUrl?small=1", title = "صغير", site = "web", kind = Kind.VIDEO, size = 2 * mb)
            val big = Job(url = "$clipUrl?big=1", title = "كبير", site = "web", kind = Kind.VIDEO, size = 200 * mb)
            val unknown = Job(url = "$clipUrl?unknown=1", title = "مش معروف", site = "web", kind = Kind.VIDEO)
            Queue.addAll(c, listOf(small, big, unknown))
            until(120000, "الصغير ما تحملش على البيانات") { Queue.get(small.id)?.state == St.DONE }
            Thread.sleep(2000)
            val b = Queue.get(big.id)!!; val u = Queue.get(unknown.id)!!; note("big ${b.state} ${b.msg} | unknown ${u.state} ${u.msg}")
            assertEquals("الكبير لازم يستنى", St.WAITING, b.state); assertTrue(b.msg.contains("الواي فاي"))
            assertEquals("المجهول يستنى", St.WAITING, u.state)
            onMain { it.tab = 1 }; Thread.sleep(1500); shot("waiting-wifi")
            note("wifi on: " + sh("svc wifi enable"))
            until(180000, "الكبار ما كملوش لما رجع الواي فاي") { Queue.get(big.id)?.state == St.DONE && Queue.get(unknown.id)?.state == St.DONE }
            note("live ok")
        } finally { runCatching { sh("svc wifi enable") }; ins.runOnMainSync { Prefs.saveWifi(false); Prefs.saveWifiLimit(0) }; shot("end") }
    }
}
