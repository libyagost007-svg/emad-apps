package ly.emad.jalib

import android.content.Intent
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * حالات واتساب: part.sh يحط حالات في نفس مجلد واتساب الحقيقي (Android/media/com.whatsapp/…/.Statuses).
 * تختار المجلد من شاشة أندرويد نفسها، تحفظ المختار، الحفظ التلقائي لما يتفتح جالب، والإذن لو راح.
 */
@RunWith(AndroidJUnit4::class)
class StatusTest : TestKit("status") {
    private val dir = "/sdcard/Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
    private fun album(): List<String> = listOf(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)).flatMap { u ->
        c.contentResolver.query(u, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf("${Library.STATUS_DIR}/"), null)?.use { cur ->
            val l = ArrayList<String>(); while (cur.moveToNext()) l += cur.getString(0); l } ?: emptyList()
    }
    private fun clickRx(rx: String, ms: Long = 15000): Boolean {
        val o = dev.wait(Until.findObject(By.text(Pattern.compile(rx, Pattern.CASE_INSENSITIVE))), ms) ?: return false
        o.click(); return true
    }

    @Test fun statuses() {
        try {
            note("files: " + sh("ls -la $dir"))
            fresh(); ins.runOnMainSync { Prefs.saveStatusTrees(emptySet()); Prefs.saveStatusAuto(false) }
            c.getSharedPreferences("prefs", 0).edit().remove("ssaved").commit()
            // من الرئيسية
            seek("حالات واتساب").click(); see("احفظ الحالات التي شاهدتها"); shot("intro")
            tap("اختر مجلد واتساب")
            // شاشة أندرويد: تفتح على مجلد الحالات جاهز
            Thread.sleep(3000); shot("picker")
            note("picker screen: " + screenText())
            assertTrue("زر «استخدام هذا المجلد» ما ظهرش", clickRx("(use this folder|استخدام هذا المجلد)", 20000))
            Thread.sleep(1500); shot("allow")
            assertTrue("زر السماح ما ظهرش", clickRx("^(allow|سماح)$", 15000))
            see("3 حالة", 20000); shot("grid")
            assertEquals(1, c.contentResolver.persistedUriPermissions.size)

            // نختار ثنتين ونحفظوهم
            val tiles = dev.findObjects(By.descStartsWith("حالة ")); note("tiles: ${tiles.size}"); assertEquals(3, tiles.size)
            tiles[0].click(); Thread.sleep(300); tiles[1].click(); Thread.sleep(300)
            // أسماء الأزرار اللي فيها أرقام تتبدل، وUiAutomator أحياناً يقرا النسخة القديمة: نضغطوا الزر باسمه الثابت
            tap("زر حفظ المختار"); until(20000, "ما تحفظوش") { album().size == 2 }
            Thread.sleep(1200); shot("saved-2"); assertEquals(2, Prefs.savedStatuses().size)
            note("album: ${album()}")

            // الحفظ التلقائي: حالة جديدة، ونفتح جالب من جديد → تتحفظ الجديدة والباقية بس (بلا تكرار)
            tap("احفظ الجديدة تلقائيًا عند فتح جالب"); until(5000, "الحفظ التلقائي ما تفعّلش") { Prefs.statusAuto }
            sh("cp $dir/s1.jpg $dir/s4-new.jpg"); sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$dir/s4-new.jpg")
            dev.pressHome(); Thread.sleep(1000); launch(); see("جالب", 20000)
            until(30000, "الحفظ التلقائي ما خدمش") { album().size == 4 }
            Thread.sleep(3000); note("after auto: ${album()}"); assertEquals(4, album().size)
            dev.pressHome(); Thread.sleep(800); launch(); Thread.sleep(5000); assertEquals("كرر الحفظ", 4, album().size)

            // الإذن راح: الشاشة تقول ويطلب يختار من جديد
            c.contentResolver.persistedUriPermissions.forEach { c.contentResolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            onMain { it.page = "statuses" }; see("لم يعد جالب قادرًا على قراءة مجلد الحالات"); shot("lost"); see("اختر مجلد واتساب")
            onMain { it.page = null }
        } finally { ins.runOnMainSync { Prefs.saveStatusAuto(false) }; shot("end") }
    }
}
