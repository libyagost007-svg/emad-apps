package ly.emad.jalib

import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * إخفاء فيديوهات جالب من المعرض: الموجودة تنتقل لمكان جالب الخاص (ما تبانش في المعرض)، الجديدة تتحفظ مخفية،
 * تتشغل وتتشارك من جالب، الصوت ما يتخباش، ولما الخيار يطفى كلهم يرجعوا للألبوم.
 */
@RunWith(AndroidJUnit4::class)
class HideTest : TestKit("hide") {
    private fun galleryNames(): List<String> = c.contentResolver.query(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
        arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf("Movies/جالب/"), null)?.use { cur ->
        val l = ArrayList<String>(); while (cur.moveToNext()) l += cur.getString(0); l } ?: emptyList()

    @Test fun hideAndShow() {
        try {
            fresh(); ins.runOnMainSync { Prefs.saveHideVideos(false) }
            Queue.add(c, Job(url = "$clipUrl?h=1", title = "فيديو 1", site = "web", kind = Kind.VIDEO)); waitLib(1)
            Queue.add(c, Job(url = "$clipUrl?h=2", title = "صوت 1", site = "web", kind = Kind.AUDIO)); waitLib(2)
            val v1 = Library.items.first { !it.audio }; note("before: ${v1.uri} gallery=${galleryNames()}")
            assertTrue(galleryNames().contains(v1.name))

            // تشغيل الخيار من الإعدادات (فيه سؤال تأكيد)
            onMain { it.page = "settings" }; seek("إخفاء فيديوهات جالب من المعرض").click()
            see("هل نُخفي فيديوهات جالب من المعرض؟"); shot("ask"); tap("أخفِها")
            until(30000, "ما تخباش") { Library.items.first { it.id == v1.id }.hidden }
            Thread.sleep(1500); shot("hidden-on")
            val h1 = Library.items.first { it.id == v1.id }; note("hidden: ${h1.uri}")
            assertFalse("لسه في المعرض", galleryNames().contains(v1.name))
            val f = File(Uri.parse(h1.uri).path!!); assertTrue("الملف المخفي مش موجود", f.exists() && f.length() == v1.size)
            assertFalse("الصوت تخبى", Library.items.first { it.audio }.hidden)

            // الجديد يتحفظ مخفي
            Queue.add(c, Job(url = "$clipUrl?h=3", title = "فيديو 2", site = "web", kind = Kind.VIDEO)); waitLib(3)
            val v2 = Library.items.first(); note("new while hidden: ${v2.uri}"); assertTrue(v2.hidden); assertFalse(galleryNames().contains(v2.name))

            // يتشغل من جالب، والمشاركة تخدم
            onMain { it.page = null; it.tab = 2 }; Thread.sleep(2000); shot("library-hidden")
            onMain { it.playing = v2; it.page = "player" }
            until(20000, "المشغل ما شغلش المخفي") { var ok = false; ins.runOnMainSync { ok = PlayerProbe.p?.playbackState == Player.STATE_READY || PlayerProbe.p?.isPlaying == true }; ok }
            shot("player-hidden"); onMain { it.page = null }
            val shareUri = androidx.core.content.FileProvider.getUriForFile(c, "${c.packageName}.files", File(Uri.parse(v2.uri).path!!))
            c.contentResolver.openInputStream(shareUri)!!.use { assertTrue(it.read() >= 0) }; note("share uri ok: $shareUri")

            // نطفيه: كلهم يرجعوا للألبوم
            onMain { it.page = "settings" }; seek("إخفاء فيديوهات جالب من المعرض").click()
            until(30000, "ما رجعوش") { Library.items.filter { !it.audio }.none { it.hidden } }
            Thread.sleep(1000); shot("shown-again")
            val names = galleryNames(); note("gallery after: $names")
            Library.items.filter { !it.audio }.forEach { r -> assertTrue("${r.name} ما رجعش", names.contains(r.name)); c.contentResolver.openFileDescriptor(Uri.parse(r.uri), "r")!!.use { assertTrue(it.statSize > 50_000) } }
            assertTrue("المكان الخاص ما تفضاش", Library.hiddenDir(c).listFiles().isNullOrEmpty())
            onMain { it.page = null }
        } finally { ins.runOnMainSync { Prefs.saveHideVideos(false) }; shot("end") }
    }
}
