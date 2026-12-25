package ly.emad.matn

import android.content.ClipData
import android.content.ClipboardManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import ly.emad.matn.Kit.app
import ly.emad.matn.Kit.io
import ly.emad.matn.Kit.str
import ly.emad.matn.Kit.ui
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** «ماذا لو؟»: كل حالة تخص المرحلة الأولى، على الشاشة نفسها. */
@RunWith(AndroidJUnit4::class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
class CaseTest {
    @get:org.junit.Rule val watch = Watch()
    @Before fun fresh() { Kit.repo.faults.clear(); io { Kit.repo.raw("PRAGMA max_page_count = 1000000") }; Kit.clean() }

    @Test fun a_storageFullWhileWriting() {
        val id = io { Kit.make("تقرير", listOf("نص محفوظ")) }; Kit.start(); Kit.tapText("تقرير"); Kit.openEditor(); io { Kit.repo.raw("PRAGMA max_page_count = 30") }; val big = "كلام يملأ المساحة ".repeat(9000); Kit.type(big)
        assertTrue(Kit.hasText(str(R.string.not_saved))); assertTrue(Kit.hasText(str(R.string.no_space))); assertEquals("نص محفوظ", Kit.text(id)); Kit.type("بعد الفشل "); Kit.back(); Thread.sleep(500); Kit.shot("c_full"); Kit.tapDesc(str(R.string.back)); assertTrue(Kit.hasText(str(R.string.leave_title))); Kit.shot("c_leave"); Kit.tapText(str(R.string.leave_stay)); assertTrue(Kit.editor.isEnabled)
        io { Kit.repo.raw("PRAGMA max_page_count = 1000000") }; Kit.waitSaved(40000); assertTrue(Kit.gone(By.text(str(R.string.no_space)))); val t = Kit.text(id)!!; assertTrue("the text was lost", t.contains("بعد الفشل") && t.length > big.length); Kit.leave()
    }
    @Test fun b_storageFullRetryButtonAndLeaving() {
        val id = io { Kit.make("تقرير", listOf("نص محفوظ")) }; Kit.start(); Kit.tapText("تقرير"); Kit.openEditor(); io { Kit.repo.raw("PRAGMA max_page_count = 30") }; Kit.type("كلام يملأ المساحة ".repeat(9000)); assertTrue(Kit.hasText(str(R.string.no_space))); io { Kit.repo.raw("PRAGMA max_page_count = 1000000") }; Kit.tapText(str(R.string.retry)); Kit.waitSaved(1900)
        io { Kit.repo.raw("PRAGMA max_page_count = 30") }; Kit.type("آخر ما كُتب ".repeat(9000)); assertTrue(Kit.hasText(str(R.string.no_space))); Kit.tapDesc(str(R.string.back)); Kit.tapText(str(R.string.leave_go)); assertTrue(Kit.gone(By.desc(str(R.string.doc_label)))); assertTrue(Kit.text(id)!!.contains("كلام يملأ")); assertFalse(Kit.text(id)!!.contains("آخر ما كُتب"))
    }
    @Test fun c_rotationAndRecreationKeepEverything() {
        io { Kit.make("طويل", Kit.paragraphs(60)) }; Kit.start(); Kit.tapText("طويل"); Kit.openEditor(); val c = Kit.ime(); ui { c.setSelection(3000, 3010) }; Thread.sleep(400); val seen = Kit.editor.text.take(60);
        try { Kit.dev.setOrientationLeft(); Thread.sleep(2500); Kit.shot("c_land"); Kit.editor; val d = Kit.ime(); ui { assertEquals(10, d.getSelectedText(0)!!.length); d.finishComposingText(); d.commitText("كلمة بعد الدوران", 1) }; Kit.waitSaved() } finally { Kit.dev.setOrientationNatural(); Thread.sleep(2000) }
        assertTrue(seen.isNotEmpty()); assertTrue(Kit.text(Kit.docs()[0].id)!!.contains("كلمة بعد الدوران")); assertTrue(Kit.editor.text.contains("كلمة بعد الدوران")); Kit.leave()
    }
    @Test fun d_leavingTheAppSavesAtOnce() {
        Kit.start(); Kit.newDoc("آخر جملة قبل الخروج"); Kit.dev.pressHome(); val t0 = System.currentTimeMillis(); while (Kit.docs().isEmpty() && System.currentTimeMillis() - t0 < 1500) Thread.sleep(20); Kit.log("CASE after leaving, saved within ${System.currentTimeMillis() - t0} ms"); assertEquals("آخر جملة قبل الخروج", Kit.text(Kit.docs()[0].id)); assertEquals("20", "" + Kit.docs()[0].cursor.let { if (it == "آخر جملة قبل الخروج".length) 20 else it })
    }
    @Test fun e_untouchedNewDocumentIsNotKept() {
        Kit.start(); Kit.newDoc(); Kit.leave(); assertEquals(0, Kit.docs().size); Kit.newDoc("نص"); Kit.waitSaved(); val c = Kit.ime(); ui { c.finishComposingText(); c.deleteSurroundingText(2, 0) }; Kit.waitSaved(); Kit.leave(); Thread.sleep(700); assertEquals("an empty document stayed, ${Kit.repo.faults}", 0, Kit.docs().size); Kit.newDoc(); Kit.option(R.string.rename); Kit.need(By.clazz("android.widget.EditText")).text = "فارغ مقصود"; Kit.tapText(str(R.string.save)); assertTrue(Kit.hasText("فارغ مقصود")); Kit.leave(); Thread.sleep(500); assertEquals("فارغ مقصود", Kit.docs().single().title)
    }
    @Test fun f_oddTitles() {
        val long = "عنوان طويل جدًا يتجاوز عرض الشاشة ".repeat(5).take(118); listOf(long, "😀🎉", "same", "same", "Mixed عربي 2026").forEach { io { Kit.make(it, listOf("نص")) } }; io { Kit.make(null, listOf("", "  ")) }; Kit.start(); assertTrue(Kit.hasText("عنوان طويل")); assertTrue(Kit.hasText(str(R.string.untitled))); assertEquals(2, Kit.docs().count { it.title == "same" }); Kit.shot("c_titles")
    }
    @Test fun g_clipboardEmptyOrPicture() {
        io { Kit.make("لصق", listOf("نص")) }; Kit.start(); Kit.tapText("لصق"); Kit.openEditor(); val m = app.getSystemService(ClipboardManager::class.java); ui { m.clearPrimaryClip() }; val c = Kit.ime(); ui { c.performContextMenuAction(android.R.id.paste) }; assertTrue(Kit.hasText(str(R.string.clip_empty))); assertEquals("نص", Kit.editor.text)
        ui { m.setPrimaryClip(ClipData.newPlainText("", "سطر\r\nثانٍ\u0000")); c.performContextMenuAction(android.R.id.selectAll); c.performContextMenuAction(android.R.id.paste) }; assertEquals("سطر\nثانٍ", Kit.editor.text); Kit.leave()
    }
    @Test fun h_hugeCopySaysSoAndCutLosesNothing() {
        val id = io { Kit.make("ضخم", Kit.paragraphs(9000)) }; val n = Kit.text(id)!!.length; Kit.start(); Kit.tapText("ضخم"); Kit.openEditor(); val c = Kit.ime(); ui { c.performContextMenuAction(android.R.id.selectAll); c.performContextMenuAction(android.R.id.cut) }; val said = Kit.hasText(str(R.string.clip_big), 4000); Kit.shot("c_big"); Kit.waitSaved(20000); val left = Kit.text(id)!!.length; Kit.log("CASE cut of $n letters: refused=$said left=$left"); assertTrue(if (said) left == n else left == 0)
    }
    @Test fun i_documentLimit() {
        io { Kit.make("حد", listOf("ا".repeat(5000)) + List(598) { "ب".repeat(5000) }) }; Kit.start(); Kit.tapText("حد"); Kit.openEditor(); val c = Kit.ime(); val t = System.nanoTime(); ui { c.finishComposingText(); c.setSelection(10, 10); c.commitText("ت".repeat(5000), 1) }; Kit.log(Kit.fmt("CASE a 3M document took a paste in %.0f ms", (System.nanoTime() - t) / 1e6)); assertTrue(Kit.hasText(str(R.string.limit_reached))); Kit.waitSaved(20000); assertEquals(3_000_000, Kit.docs()[0].chars + 598); Kit.leave()
    }
    @Test fun j_nothingPrivateLeaks() {
        val mark = "كلمةسريةجدا77"; val latin = "PRIVATEMARK77"; Kit.start(); Kit.newDoc("$mark $latin"); Kit.waitSaved(); Kit.leave(); Kit.search.text = latin; assertTrue(Kit.hasText(mark)); Kit.dev.pressHome(); Thread.sleep(1500)
        val log = Kit.sh("logcat -d"); assertFalse("document text in logcat", log.lines().any { (mark in it || latin in it) && "TestRunner" !in it && " UiObject2:" !in it && " UiDevice:" !in it }); val prefs = File(app.dataDir, "shared_prefs").listFiles().orEmpty(); assertTrue(prefs.isNotEmpty()); assertTrue(prefs.none { f -> f.readText().let { mark in it || latin in it } }); assertTrue(app.cacheDir.walk().filter { it.isFile }.none { it.readText(Charsets.ISO_8859_1).contains(latin) }); assertTrue(app.filesDir.walk().filter { it.isFile }.none { it.readText(Charsets.ISO_8859_1).contains(latin) })
        val p = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS); assertTrue("permissions: ${p.requestedPermissions?.toList()}", p.requestedPermissions.orEmpty().none { !it.startsWith("android.permission.REORDER_TASKS") })
    }
    @Test fun k_shareOpensTheChooser() {
        io { Kit.make("للمشاركة", listOf("سطر", "ثانٍ")) }; Kit.start(); Kit.tapDesc(str(R.string.more)); Kit.tapText(str(R.string.share)); val end = System.currentTimeMillis() + 8000; var top = ""; while (System.currentTimeMillis() < end) { top = Kit.sh("dumpsys activity activities").lines().firstOrNull { "ResumedActivity" in it }.orEmpty(); if ("ly.emad.matn/" !in top && top.isNotEmpty()) break; Thread.sleep(300) }; Kit.shot("c_share"); assertTrue(top, "hooser" in top || "resolver" in top.lowercase() || "ly.emad.matn/" !in top)
        val f = File(app.cacheDir, "share").listFiles()!!.single(); assertEquals("للمشاركة.txt", f.name); assertEquals("سطر\nثانٍ", f.readText()); Kit.dev.pressBack(); Thread.sleep(800)
    }
    @Test fun l_quickSwitchingBetweenDocuments() {
        val a = io { Kit.make("ألف", listOf("أ")) }; val b = io { Kit.make("باء", listOf("ب")) }; Kit.start()
        repeat(4) { n -> for ((t, id) in listOf("ألف" to a, "باء" to b)) { Kit.tapText(t); Kit.openEditor(); val c = Kit.ime(); ui { val l = 10000; c.finishComposingText(); c.setSelection(l, l); c.commitText("$n", 1) }; Kit.leave() } }; Thread.sleep(800); for (id in listOf(a, b)) for (n in 0..3) assertTrue("lost a letter in ${Kit.text(id)}", Kit.text(id)!!.contains("$n"))
    }
    @Test fun m_twoFingersAndKeysDoNotBreak() {
        io { Kit.make("ضغط", Kit.paragraphs(40)) }; Kit.start(); Kit.tapText("ضغط"); Kit.openEditor(); for (k in intArrayOf(19, 20, 21, 22, 122, 123, 92, 93, 67, 66, 61, 29)) Kit.dev.pressKeyCode(k); Kit.dev.pressKeyCode(android.view.KeyEvent.KEYCODE_A, android.view.KeyEvent.META_CTRL_ON); val r = java.util.Random(2); repeat(25) { val w = Kit.dev.displayWidth; val h = Kit.dev.displayHeight; Kit.dev.swipe(r.nextInt(w - 200) + 100, h / 4 + r.nextInt(h / 5), r.nextInt(w - 200) + 100, h / 4 + r.nextInt(h / 5), 2 + r.nextInt(8)) }
        Kit.waitSaved(); assertTrue(Kit.editor.isEnabled); Kit.leave()
    }
    @Test fun n_openingNeverFails() {
        var slowest = 0.0; Kit.start(); repeat(24) { n -> io { Kit.repo.eraseAll() }; val id = io { Kit.make("فتح $n", listOf("نص $n")) }; val t = System.nanoTime(); while (!Kit.drawn("فتح $n")) { check(System.nanoTime() - t < 5e9) { Kit.shot("n_late"); "the list did not show $n in 5 s" }; Thread.sleep(20) }; slowest = maxOf(slowest, (System.nanoTime() - t) / 1e6); Kit.tapText("فتح $n"); Kit.need(By.desc(str(R.string.doc_label)), 5000); Kit.leave(); if (n % 3 == 0) { Kit.dev.pressHome(); Thread.sleep(200); Kit.start() }; assertNotNull(id) }
        Kit.log(Kit.fmt("CASE the list showed 24 new documents, slowest %.0f ms", slowest)); assertTrue("faults ${Kit.repo.faults}", Kit.repo.faults.isEmpty())
    }
    @Test fun z_damagedDatabaseSaysSo() {
        io { Kit.make("مهم", listOf("نص مهم")) }; Kit.stop(); io { Kit.repo.settle() }; Kit.repo.close(); val f = app.getDatabasePath("matn.db"); File(f.path + "-wal").delete(); val good = f.readBytes(); f.writeBytes(good.copyOf().also { it.fill(1, 0, 6000) }); Kit.repo.retryOpen(); Kit.start()
        assertTrue(Kit.hasText(str(R.string.broken_title))); Kit.shot("c_broken"); f.writeBytes(good); File(f.path + "-wal").delete(); File(f.path + "-shm").delete(); Kit.tapText(str(R.string.retry)); Kit.need(By.text("مهم")); Kit.stop()
        Kit.repo.close(); File(f.path + "-wal").delete(); f.writeBytes(good.copyOf().also { it.fill(1, 0, 6000) }); Kit.repo.retryOpen(); Kit.start(); Kit.tapText(str(R.string.broken_new)); assertTrue(Kit.hasText(str(R.string.empty_title))); assertTrue(f.parentFile!!.listFiles()!!.any { "damaged" in it.name && it.length() == good.size.toLong() }); f.parentFile!!.listFiles()!!.filter { "damaged" in it.name }.forEach { it.delete() }
    }
}
