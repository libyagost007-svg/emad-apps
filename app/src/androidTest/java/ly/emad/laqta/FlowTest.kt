package ly.emad.laqta

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import ly.emad.laqta.Kit.c
import ly.emad.laqta.Kit.dev
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Part 5: the screens, with fingers, from the first to the last. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING) @RunWith(AndroidJUnit4::class)
class FlowTest {
    private lateinit var a: MainActivity; private val vm get() = a.vm
    @Before fun up() { for (p in Store.all(c)) Store.delete(c, p.id); vm0() }
    private fun vm0() { java.io.File(c.filesDir, "photo-session.png").delete(); Exporter.state.value = ExportState.Idle }
    private fun film(vararg f: String) { a = Kit.open(Kit.send(*f.map { Kit.uri(it) }.toTypedArray())); Kit.until(60, "editor") { vm.screen == Screen.Video && vm.ready } }
    /** Every control must lie fully inside the screen. */
    /** The screen may answer late on a slow emulator, but it must answer. */
    private fun eq(want: Any?, f: () -> Any?) { val end = SystemClock.elapsedRealtime() + 8000; while (f() != want && SystemClock.elapsedRealtime() < end) SystemClock.sleep(80); assertEquals(want, f()) }
    private fun fits(n: String, sheet: Boolean = false) { val w = dev.displayWidth; val h = dev.displayHeight; for (o in dev.findObjects(By.pkg("ly.emad.laqta").clickable(true))) { val (r, d) = try { o.visibleBounds to (o.contentDescription ?: o.text) } catch (e: androidx.test.uiautomator.StaleObjectException) { continue }; assertTrue("$n: $d $r", r.left >= 0 && r.right <= w && r.top >= 0 && r.bottom <= h && (dev.hasObject(By.text("إلغاء")) || sheet || (r.width() > 40 && r.height() > 40))) } }

    @Test fun a_emptyHome() { a = Kit.open(); Kit.find("فيديو جديد"); assertTrue(Kit.has("لا مشاريع بعد")); fits("home"); Kit.shot("u01_home_empty"); Kit.tap("التراخيص"); Kit.find("MI-GAN"); Kit.shot("u02_about"); Kit.tap("MI-GAN"); SystemClock.sleep(500); dev.pressBack(); Kit.find("فيديو جديد") }
    @Test fun b_wholeVideo() {
        film("b30.mp4", "a.mp4", "photo.jpg"); eq(3) { vm.p!!.clips.size }; Kit.until(20, "thumbnails") { vm.thumbs.size >= 3 }; Kit.shot("u10_cut"); fits("cut")
        val r = dev.findObject(By.desc("الشريط الزمني")).visibleBounds; dev.click(r.left + r.width() / 12, r.centerY()); SystemClock.sleep(600); Kit.tap("قسّم هنا"); eq(4) { vm.p!!.clips.size }; Kit.tap("حذف"); eq(3) { vm.p!!.clips.size }; dev.findObject(By.desc("تراجع")).click(); SystemClock.sleep(400); eq(4) { vm.p!!.clips.size }; dev.findObject(By.desc("إعادة")).click(); SystemClock.sleep(400); eq(3) { vm.p!!.clips.size }
        Kit.tap("السرعة"); Kit.shot("u11_speed"); fits("speed"); Kit.tap("2×"); eq(2f) { vm.clip!!.speed }
        Kit.tap("الصوت"); Kit.shot("u12_sound"); fits("sound"); Kit.main { vm.music(Kit.uri("song.mp3")) }; Kit.until(60, "beats") { (vm.p!!.music?.beats?.size ?: 0) > 10 }; Kit.log("beats", "n", vm.p!!.music!!.beats.size, "first", vm.p!!.music!!.beats.take(6)); Kit.shot("u13_music"); fits("music")
        Kit.tap("النص"); fits("text"); Kit.tap("نص جديد"); Kit.type("اكتب النص هنا", "وصلت البضاعة الجديدة"); Kit.shot("u14_typing"); Kit.tapFor("حفظ") { vm.p!!.cues.size == 1 }; eq(1) { vm.p!!.cues.size }; Kit.tap("قفزة"); eq("bounce") { vm.p!!.look.style }; Kit.shot("u15_text"); Kit.tap("النصوص 1"); SystemClock.sleep(500); Kit.shot("u16_lines"); Kit.tap("وصلت البضاعة الجديدة"); Kit.find("تعديل النص"); dev.pressBack(); SystemClock.sleep(300); dev.pressBack(); SystemClock.sleep(300)
        if (Kit.has("حذف الكل")) dev.pressBack()
        Kit.tap("كتابة الكلام"); Kit.find("تنزيل الآن"); Kit.shot("u17_engine"); fits("engine", true); dev.pressBack(); SystemClock.sleep(400)
        Kit.tap("التأثيرات"); Kit.until(60, "samples") { FxBook.of("effect").all { vm.tiles.containsKey("effect/${it.id}") } }; Kit.tile("نبضة"); eq("beatzoom") { vm.clip!!.effect }; Kit.shot("u18_effects"); fits("effects"); Kit.tap("فلاتر"); Kit.until(60, "filters") { FxBook.of("filter").all { vm.tiles.containsKey("filter/${it.id}") } }; Kit.tile("سينمائي"); eq("cinema") { vm.clip!!.filter }; Kit.tap("للكل"); eq(true) { vm.p!!.clips.all { it.filter == "cinema" } }; Kit.shot("u19_filters")
        Kit.tap("الانتقال"); Kit.until(60, "transitions") { FxBook.of("transition").all { vm.tiles.containsKey("transition/${it.id}") } }; Kit.tile("اندفاع"); SystemClock.sleep(1800); Kit.shot("u20_transition"); fits("transition"); eq("zoom") { vm.p!!.clips[1].trans }; Kit.tap("للكل"); eq(true) { vm.p!!.clips.drop(1).all { it.trans == "zoom" } }
        Kit.tap("المقاس"); Kit.shot("u21_size"); fits("size"); Kit.tap("مربع 1:1"); eq(Shape.SQUARE) { vm.p!!.shape }; Kit.until(30, "square") { vm.ready }; Kit.shot("u22_square"); Kit.tap("تيك توك 9:16"); Kit.until(30, "tall") { vm.ready }; assertNull(vm.viewError)
        Kit.tap("تصدير"); Kit.find("ابدأ التصدير"); Kit.shot("u23_export"); fits("export", true); Kit.tap("720"); Kit.tap("ابدأ التصدير"); SystemClock.sleep(1500); allow(); Kit.until(40, "running") { Exporter.state.value !is ExportState.Idle }; for (i in 0..12) { allow(); SystemClock.sleep(300) }; if (Exporter.state.value is ExportState.Running) { dev.click(dev.displayWidth / 2, dev.displayHeight / 4); SystemClock.sleep(500); if (Exporter.state.value is ExportState.Running) Kit.find("إلغاء التصدير") }; Kit.shot("u24_running"); Kit.until(400, "done") { allow(); Exporter.state.value !is ExportState.Running }; assertNull(vm.viewError); val s = Exporter.state.value; if (s !is ExportState.Done) throw AssertionError("$s ${Exporter.lastCause}"); SystemClock.sleep(1500); allow(); Kit.find("اكتمل التصدير"); Kit.shot("u25_done"); fits("done", true); val f = Kit.Film(s); assertEquals(1280, maxOf(f.w, f.h)); f.strip("u26_film", 500, 1500, 3000, f.ms - 2500, f.ms - 1200)
        Kit.tap("متابعة التعديل"); Kit.until(30, "preview back") { vm.ready }; dev.pressBack(); Kit.find("فيديو جديد"); SystemClock.sleep(1200); assertTrue(Kit.has("مشروع واحد")); Kit.shot("u27_home"); fits("home1")
        val id = Store.all(c).single(); assertEquals("zoom", id.clips[1].trans); Kit.tap(id.name); Kit.until(40, "opened again") { vm.screen == Screen.Video && vm.ready }; eq(id.clips) { vm.p!!.clips }; dev.pressBack(); Kit.find("فيديو جديد"); dev.findObject(By.desc("خيارات ${id.name}")).click(); Kit.tap("حذف المشروع"); Kit.shot("u28_delete"); Kit.tap("حذف"); SystemClock.sleep(600); assertEquals(0, Store.all(c).size) }
    private fun allow() { dev.findObject(By.res("com.android.permissioncontroller:id/permission_allow_button"))?.click() }

    @Test fun c_wholePhoto() {
        a = Kit.open(Kit.send(Kit.uri("handbag.jpg"), type = "image/jpeg")); Kit.until(30, "photo") { vm.photo.shown != null }; Kit.until(30, "filters") { vm.tiles.size >= 10 }; Kit.shot("u30_photo"); fits("photo"); Kit.tile("ذهبي"); eq("gold") { vm.photo.step!!.filter }; Kit.tap("الضبط"); Kit.tap("الدفء"); val sl = Kit.find("الدفء"); Kit.shot("u31_tune"); fits("tune"); assertNotNull(sl)
        Kit.tap("القص"); Kit.tap("1:1"); Kit.shot("u32_crop"); fits("crop"); val v = dev.findObject(By.desc("الصورة")).visibleBounds; val w0 = vm.photo.step!!.base.width; Kit.tap("4:5"); dev.findObjects(By.text("قص")).last().click(); Kit.until(20, "cropped") { vm.busy == null && vm.photo.step!!.base.let { Math.abs(it.width / it.height.toFloat() - .8f) < .01f } }; eq(true) { vm.photo.step!!.base.width <= w0 }; Kit.tap("تراجع"); eq(w0) { vm.photo.step!!.base.width }
        Kit.tap("مسح عنصر"); dev.swipe(v.centerX() - 60, v.centerY(), v.centerX() + 60, v.centerY() + 20, 20); Kit.shot("u33_erase"); fits("erase"); val b0 = vm.photo.step!!.base; dev.findObjects(By.text("مسح")).last().click(); Kit.until(60, "wiped") { vm.busy == null && vm.photo.step!!.base !== b0 }; Kit.shot("u34_wiped"); Kit.tap("تراجع")
        Kit.tap("الخلفية"); dev.drag(v.left + v.width() / 14, v.centerY() - v.width() * 45 / 100, v.right - v.width() / 14, v.centerY() + v.width() * 45 / 100, 30); Kit.shot("u35_box"); fits("box"); Kit.tap("إزالة الخلفية"); Kit.until(60, "cut") { vm.photo.cutMask != null || vm.say != null }; assertNotNull(vm.say, vm.photo.cutMask); SystemClock.sleep(500); Kit.shot("u36_cut"); fits("cutout"); dev.swipe(v.centerX(), v.centerY(), v.centerX() + 50, v.centerY(), 10); SystemClock.sleep(300); eq(true) { vm.photo.canUnmask }; Kit.tap("تراجع"); assertFalse(vm.photo.canUnmask)
        Kit.tap("إنشاء بطاقة"); Kit.tap("اكتب الاسم والسعر واسم المتجر", 30); Kit.type("اسم البضاعة", "حقيبة يد"); Kit.type("السعر، مثال: 120", "120"); Kit.type("اسم المتجر", "متجري"); Kit.shot("u37_card_text"); Kit.tap("تم"); SystemClock.sleep(900); Kit.shot("u38_card"); fits("card"); Kit.tap("ليلي"); Kit.tap("مربع"); SystemClock.sleep(800); Kit.shot("u39_card_night"); Kit.tap("ستوري"); dev.findObjects(By.text("حفظ")).last().click(); Kit.until(30, "saved") { vm.say?.contains("حُفظت") == true }
        SystemClock.sleep(4500); Kit.tap("تحويل إلى فيديو"); Kit.until(60, "card video") { vm.screen == Screen.Video && vm.ready }; eq(1) { vm.p!!.clips.size }; eq(6000L) { vm.tl.total }; SystemClock.sleep(1500); Kit.shot("u40_card_video") }
    @Test fun d_unsavedPhotoAsks() { a = Kit.open(Kit.send(Kit.uri("watch.jpg"), type = "image/jpeg")); Kit.until(30, "photo") { vm.photo.shown != null }; Kit.tile("دافئ"); dev.pressBack(); Kit.find("تعديلاتك لم تُحفظ"); Kit.shot("u41_leave"); fits("leave", true); Kit.tap("متابعة"); eq(Screen.Photo) { vm.screen }; Kit.tap("حفظ صورة جديدة"); Kit.until(30, "saved") { !vm.photo.dirty && vm.busy == null }; dev.pressBack(); Kit.find("فيديو جديد") }
    @Test fun e_systemPicker() { // the phone's own picker, with no storage permission at all
        val u = Media.saveVideo(c, java.io.File(Kit.IN + "red.mp4")); assertNotNull(u); SystemClock.sleep(2500); a = Kit.open(); Kit.tap("فيديو جديد"); val it = dev.wait(Until.findObject(By.descContains("Video taken")), 15_000) ?: dev.wait(Until.findObject(By.descContains("Video")), 5000) ?: dev.wait(Until.findObject(By.descContains("taken on")), 5000); Kit.shot("u50_picker"); assertNotNull("nothing in the picker", it); it.click(); SystemClock.sleep(800); (dev.findObject(By.textStartsWith("Add")) ?: dev.findObject(By.text("Done")))?.click(); Kit.until(40, "editor") { vm.screen == Screen.Video && vm.ready }; Kit.shot("u51_picked"); eq(true) { vm.p!!.clips[0].uri.startsWith("content://") } }
    @Test fun f_bigLetters() { try { dev.executeShellCommand("settings put system font_scale 1.3"); SystemClock.sleep(1500); film("b30.mp4", "a.mp4"); for (t in Tool.entries) { Kit.tap(t.ar); fits("big ${t.ar}") }; Kit.shot("u60_big_letters") } finally { dev.executeShellCommand("settings put system font_scale 1.0") } }
}
