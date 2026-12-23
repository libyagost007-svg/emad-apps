package ly.emad.jalib

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * الصوت بصورة الغلاف واسم المقطع، والصوت من غير صورة ما يطيحش، والألبومات في المعرض:
 * الفيديو في «Movies/جالب» والصوت في «Music/جالب».
 */
@RunWith(AndroidJUnit4::class)
class CoverTest : TestKit("cover") {
    private fun relPath(uri: String): String? = c.contentResolver.query(Uri.parse(uri), arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }

    private fun meta(uri: String): Triple<ByteArray?, String?, String?> {
        val m = MediaMetadataRetriever()
        try { m.setDataSource(c, Uri.parse(uri)); return Triple(m.embeddedPicture, m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE), m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)) } finally { m.release() }
    }

    @Test fun coverAndAlbums() {
        try {
            fresh()
            // صفحة فيها فيديو وصورته (زي أي موقع): الجلب يلقى الصورة
            val inf = Engine.info(c, "$srv/song.html"); note("info: ${inf.title} thumb=${inf.thumb}"); assertNotNull("الصفحة ما فيهاش صورة", inf.thumb)
            for ((i, fmt) in listOf("mp3", "m4a").withIndex()) {
                ins.runOnMainSync { enqueue(c, inf, Kind.AUDIO, afmt = fmt) }
                waitLib(i + 1)
                val r = Library.items.first(); val (pic, title, artist) = meta(r.uri)
                note("$fmt: ${r.name} ${r.size}B cover=${pic?.size} title=$title artist=$artist path=${relPath(r.uri)}")
                assertTrue("$fmt من غير غلاف", (pic?.size ?: 0) > 1000)
                assertTrue("$fmt من غير اسم المقطع", title?.contains("أغنية تجريبية") == true)
                assertEquals("Music/جالب/", relPath(r.uri))
            }
            // مقطع من غير صورة: الصوت يتحفظ عادي
            Queue.add(c, Job(url = clipUrl, title = "بلا صورة", site = "web", kind = Kind.AUDIO, audioFmt = "mp3"))
            waitLib(3); val noPic = Library.items.first(); note("no thumb: ${noPic.name} ${noPic.size}B"); assertTrue(noPic.size > 20_000)
            // الفيديو في ألبوم جالب
            Queue.add(c, Job(url = clipUrl, title = "فيديو للألبوم", site = "web", kind = Kind.VIDEO))
            waitLib(4); val v = Library.items.first(); note("video path=${relPath(v.uri)}")
            assertEquals("Movies/جالب/", relPath(v.uri))
            // المكتبة والمشغل يوروا الصوت
            onMain { it.tab = 2 }; Thread.sleep(2000); shot("library")
            onMain { it.playing = Library.items[1]; it.page = "player" }; Thread.sleep(3000); shot("player-audio")
            onMain { it.page = null }
        } finally { shot("end") }
    }
}
