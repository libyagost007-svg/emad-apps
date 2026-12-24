package ly.emad.laqta

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.laqta.Kit.c
import ly.emad.laqta.Kit.dev
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** Part 6: what happens if… */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class CaseTest {
    private lateinit var a: MainActivity; private val vm get() = a.vm
    @Before fun up() { for (p in Store.all(c)) Store.delete(c, p.id); File(c.filesDir, "photo-session.png").delete(); Exporter.state.value = ExportState.Idle; FxBook.load(c) }
    private fun own(f: String): Uri = Uri.fromFile(File(File(c.cacheDir, "own").apply { mkdirs() }, f).also { File(Kit.IN + f).copyTo(it, true) })
    private fun open(p: Project) { Store.save(c, p); a = Kit.open(); Kit.main { vm.open(p.id) }; Kit.until(30, "editor") { vm.screen == Screen.Video } }

    @Test fun a_theVideoWasDeleted() { val u = own("red.mp4"); val k = Media.clip(c, u, Store.dir(c, "src")); val p = Kit.project(k, Kit.clip("blue.mp4", "b")); File(u.path!!).delete(); open(p); Kit.until(15, "noticed") { vm.lost.isNotEmpty() }; Kit.find("ملف أحد المقاطع لم يعد موجودًا"); Kit.shot("w01_lost"); val s = Kit.export(p); assertTrue("$s", s is ExportState.Failed && s.say.contains("لم يعد موجودًا")); Kit.main { vm.sel = k.id; vm.replace(Kit.uri("a.mp4")) }; Kit.until(30, "replaced") { vm.lost.isEmpty() && vm.ready && vm.viewError == null }; Kit.done(vm.p!!) }
    @Test fun b_noSpace() { val k = Kit.clip("a.mp4").copy(srcMs = 90L * 3600_000, outMs = 90L * 3600_000); val s = Kit.export(Kit.project(k), 2160); assertTrue("$s", s is ExportState.Failed && s.say.contains("المساحة غير كافية") && s.lower == 720); Kit.log("space", "say", (s as ExportState.Failed).say) }
    @Test fun c_brokenFiles() { a = Kit.open(); for (f in listOf("broken.mp4", "music.mp3", "empty.mp4", "broken.jpg")) try { Media.clip(c, Kit.uri(f), Store.dir(c, "src")); fail(f) } catch (e: Media.Bad) { Kit.log("bad", "file", f, "say", e.say) }; Kit.main { vm.newVideo(listOf(Kit.uri("broken.mp4"), Kit.uri("red.mp4"))) }; Kit.until(40, "the good one opens") { vm.screen == Screen.Video && vm.ready }; assertEquals(1, vm.p!!.clips.size); assertTrue(vm.say!!.contains("تعذّرت إضافة 1 من 2")) }
    @Test fun d_onlyBrokenFiles() { a = Kit.open(Kit.send(Kit.uri("broken.mp4"))); Kit.until(20, "said") { vm.say != null }; assertEquals(Screen.Home, vm.screen); assertEquals(0, Store.all(c).size) }
    @Test fun e_diedDuringExport() { val p = Kit.project(Kit.clip("red.mp4")); Store.save(c, p); File(c.filesDir, "export.mark").writeText(p.id); File(Exporter.temp(c), "out-half.mp4").writeBytes(ByteArray(9000)); a = Kit.open(); Kit.find("توقّف التصدير قبل أن يكتمل"); Kit.shot("w02_interrupted"); assertEquals(0, Exporter.temp(c).listFiles()!!.size); Kit.tap("فتح المشروع"); Kit.until(30, "opened") { vm.p?.id == p.id } }
    @Test fun f_leavesDuringExport() { // out of the app, the work goes on in its notice, then stops completely
        dev.executeShellCommand("pm grant ly.emad.laqta android.permission.POST_NOTIFICATIONS"); val k = Kit.clip("a.mp4"); val p = Kit.project(k.copy(id = "1"), k.copy(id = "2", trans = "spin"), k.copy(id = "3")); a = Kit.open(); Kit.main { Exporter.start(c, p, 720) }; Kit.until(40, "going") { ((Exporter.state.value as? ExportState.Running)?.pct ?: 0) > 1 }; dev.pressHome(); SystemClock.sleep(1500); val nm = c.getSystemService(NotificationManager::class.java); assertTrue("no notice", nm.activeNotifications.any { it.id == 1 }); dev.openNotification(); SystemClock.sleep(1200); Kit.shot("w03_notice"); dev.pressBack()
        Kit.until(300, "finished") { Exporter.state.value !is ExportState.Running }; assertTrue("${Exporter.state.value}", Exporter.state.value is ExportState.Done); Kit.until(10, "done notice") { nm.activeNotifications.any { it.id == 2 } && nm.activeNotifications.none { it.id == 1 } }; val s = dev.executeShellCommand("dumpsys activity services ly.emad.laqta"); assertFalse(s, s.contains("ExportService")); val pw = dev.executeShellCommand("dumpsys power").lines().filter { it.contains("laqta:export") && it.contains("PARTIAL_WAKE_LOCK") && it.contains("(uid") }; assertTrue("$pw", pw.isEmpty()) }
    @Test fun g_noNotificationsAllowed() { val s = Kit.export(Kit.project(Kit.clip("red.mp4").copy(outMs = 1000))); assertTrue("$s", s is ExportState.Done) }
    @Test fun h_noNetworkForTheEngine() { try { a = Kit.open(); dev.executeShellCommand("cmd connectivity airplane-mode enable"); SystemClock.sleep(3000); assertNull(Kit.main { Fetch.start(c, Model.FAST, false) }); Kit.until(40, "waiting") { val s = Fetch.look(c, Model.FAST); (s is Fetch.S.Going && s.waiting != null) || s is Fetch.S.Bad }; Kit.log("offline", "state", Fetch.look(c, Model.FAST)); Kit.main { Fetch.stop(c, Model.FAST) } } finally { dev.executeShellCommand("cmd connectivity airplane-mode disable") } }
    @Test fun i_everythingComesBack() { val p = Kit.project(Kit.clip("red.mp4", "r"), Kit.clip("blue.mp4", "b").copy(trans = "zoom")); open(p); Kit.until(30, "ready") { vm.ready }; Kit.main { vm.editClip { it.copy(filter = "gold") } }; SystemClock.sleep(1200); assertEquals("gold", Store.load(c, p.id)!!.clips[0].filter); val again = Kit.open(); Kit.main { again.vm.open(p.id) }; Kit.until(30, "again") { again.vm.p?.clips?.get(0)?.filter == "gold" } }
    @Test fun j_shareWhileEditing() { val p = Kit.project(Kit.clip("red.mp4", "r")); open(p); c.startActivity(Kit.send(Kit.uri("blue.mp4")).setClass(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Kit.until(40, "the new one") { vm.p != null && vm.p!!.id != p.id && vm.ready }; SystemClock.sleep(800); assertEquals(2, Store.all(c).size) }
    @Test fun k_soundlessWithoutMusic() { val f = Kit.done(Kit.project(Kit.clip("c.mp4").copy(outMs = 1500))); assertTrue("${f.ms}", f.ms in 1350..1700) }
    @Test fun l_longFilm() { val k = Kit.clip("long.mp4").copy(inMs = 1_800_000, outMs = 1_803_000); val f = Kit.done(Kit.project(k)); assertTrue("${f.ms}", f.ms in 2800..3200) }
    @Test fun m_fourK() { val s = Kit.export(Kit.project(Kit.clip("k4.mp4").copy(outMs = 1500)), 2160); Kit.log("4k", "state", s); assertTrue("$s", s is ExportState.Done || (s is ExportState.Failed && s.lower > 0)); if (s is ExportState.Done && minOf(s.w, s.h) < 2160) assertNotNull(s.note) }
    @Test fun n_hdrNeverCrashes() { val k = Kit.clip("hdr.mp4"); assertTrue(k.hdr); val s = Kit.export(Kit.project(k)); Kit.log("hdr", "state", s); assertTrue("$s", s is ExportState.Done || (s is ExportState.Failed && s.say.contains("HDR"))); open(Kit.project(k)); Kit.until(40, "shown or explained") { vm.ready || vm.viewError != null }; Kit.log("hdr_view", "ready", vm.ready, "say", vm.viewError); Kit.shot("w04_hdr") }
    @Test fun o_twoExportsAtOnce() { a = Kit.open(); val p = Kit.project(Kit.clip("a.mp4").copy(outMs = 4000)); Kit.main { Exporter.start(c, p, 540); Exporter.start(c, p, 540) }; Kit.until(120, "one result") { Exporter.state.value !is ExportState.Running }; assertTrue(Exporter.state.value is ExportState.Done) }
    @Test fun p_hotPhone() { a = Kit.open(); val p = Kit.project(Kit.clip("a.mp4")); Kit.main { Exporter.start(c, p, 540) }; Kit.until(40, "going") { ((Exporter.state.value as? ExportState.Running)?.pct ?: 0) > 3 }; dev.executeShellCommand("cmd thermalservice override-status 4"); Kit.until(10, "resting") { (Exporter.state.value as? ExportState.Running)?.hot == true }; SystemClock.sleep(1500); val x = (Exporter.state.value as ExportState.Running).pct; SystemClock.sleep(4000); val y = (Exporter.state.value as ExportState.Running).pct; dev.executeShellCommand("cmd thermalservice reset"); assertTrue("$x to $y while too hot", y - x <= 2); Kit.until(200, "goes on when it cools") { Exporter.state.value is ExportState.Done } }
}
