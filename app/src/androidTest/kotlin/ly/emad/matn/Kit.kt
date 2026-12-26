package ly.emad.matn

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import ly.emad.matn.data.DocumentRepository
import ly.emad.matn.editor.EditorConnection
import ly.emad.matn.editor.currentConnection
import ly.emad.matn.model.Block
import ly.emad.matn.model.Document
import ly.emad.matn.model.DocumentChange
import ly.emad.matn.model.Titles
import ly.emad.matn.ui.ThemeChoice
import java.io.File
import java.util.Locale

/** أدوات مشتركة بين الاختبارات. */
object Kit {
    val ins = InstrumentationRegistry.getInstrumentation(); val app: Context = ins.targetContext.applicationContext; val dev: UiDevice = UiDevice.getInstance(ins)
    val doors: Doors = EntryPointAccessors.fromApplication(app, Doors::class.java); val repo: DocumentRepository get() = doors.repository(); val prefs: Prefs get() = doors.prefs()
    val out = File(app.getExternalFilesDir(null), "").also { it.mkdirs() }
    fun log(s: String) { File(out, "log.txt").appendText(s + "\n") }
    fun <T> ui(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    fun <T> io(f: suspend () -> T): T = runBlocking { f() }
    fun sh(c: String): String = dev.executeShellCommand(c)
    fun str(id: Int, vararg a: Any): String = Prefs.localized(app).getString(id, *a)

    private val sample = listOf("بلغت نسبة الإنجاز 87.5% حتى تاريخ 2026/12/24، وسُلّم الملف report v2.1 إلى مدير المشروع.", "اجتمعت لجنة المتابعة صباح اليوم وناقشت خطة العمل للربع القادم وأقرّت توزيع المهام على الأقسام.", "Sara will send the updated table by Sunday, then the team reviews it.", "أولًا: مراجعة البيانات قبل اعتمادها، وحفظ نسخة من كل مستند.", "", "تلتزم كل إدارة بتسليم تقريرها في الموعد المحدد، ويُرفع الملخص إلى الإدارة العامة خلال ثلاثة أيام عمل.")
    /** نص مصنوع، من غير أي بيانات حقيقية. */
    fun paragraphs(n: Int): List<String> = List(n) { sample[it % sample.size].let { s -> if (s.isEmpty()) s else if (it % 3 == 0) "$s $s $s" else s } }

    suspend fun make(title: String?, body: List<String>, r: DocumentRepository = repo, favorite: Boolean = false): Long {
        r.load(-1); val id = r.newDocumentId(); val b = body.mapIndexed { i, t -> Block(r.newBlockId(), (i + 1) * 1000L, t) }
        r.save(DocumentChange(id, 1, b, emptyList(), Titles.from(body.firstOrNull { it.isNotBlank() } ?: ""), body.filter { it.isNotBlank() }.getOrNull(1) ?: "", body.sumOf { ly.emad.matn.model.Counter.words(it) }, body.sumOf { it.length }, 0, true))
        if (title != null) r.rename(id, title); if (favorite) r.favorite(id, true); return id
    }
    fun text(id: Long, r: DocumentRepository = repo): String? = io { r.load(id)?.blocks?.let { l -> buildString { l.forEachIndexed { i, b -> if (i > 0 && !b.joined) append('\n'); append(b.text) } } } }
    fun docs(): List<Document> = io { repo.documents.first() }
    fun clean(language: Language = Language.ARABIC, theme: ThemeChoice = ThemeChoice.LIGHT) { stop(); io { repo.eraseAll() }; ui { prefs.language(language); prefs.theme(theme); prefs.size(WritingSize.MEDIUM); prefs.sort(ly.emad.matn.model.Sort()) } }

    fun start() { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); check(dev.wait(androidx.test.uiautomator.Until.hasObject(By.pkg(app.packageName).depth(0)), 20000)) { "never opened" }; Thread.sleep(700) }
    fun stop() { ui { androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().let { m -> androidx.test.runner.lifecycle.Stage.entries.filter { it != androidx.test.runner.lifecycle.Stage.DESTROYED }.flatMap { s -> m.getActivitiesInStage(s) }.forEach { it.finishAndRemoveTask() } } }; Thread.sleep(600) }
    fun activity(): MainActivity = ui { androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).first() as MainActivity }
    fun home() { dev.pressHome(); Thread.sleep(700) }

    /** ما رسمه التطبيق فعلًا، من شجرته هو لا من نسخة UiAutomator المخبأة. */
    fun drawn(t: String): Boolean = ui {
        fun roots(v: android.view.View): List<androidx.compose.ui.node.RootForTest> = (if (v is androidx.compose.ui.node.RootForTest) listOf(v) else emptyList()) + (if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { roots(v.getChildAt(it)) } else emptyList())
        fun has(n: androidx.compose.ui.semantics.SemanticsNode): Boolean = n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }.orEmpty().any { it.text == t } || n.children.any { has(it) }
        androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any { a -> roots(a.window.decorView).any { has(it.semanticsOwner.unmergedRootSemanticsNode) } }
    }
    /** نسخة UiAutomator من الشاشة قد تبقى قديمة بعد تغيّر سريع: تُفرَّغ إن طال البحث، ويُسجَّل ذلك. */
    fun find(s: BySelector, ms: Long = 10000): UiObject2? { val t0 = System.currentTimeMillis(); val end = t0 + ms; var fresh = t0 + 1500; while (true) { unblock(); dev.findObject(s)?.let { if (fresh > t0 + 1500) log("CASE found only after a fresh look: $s"); return it }; if (System.currentTimeMillis() > fresh && android.os.Build.VERSION.SDK_INT >= 34) { fresh = System.currentTimeMillis() + 1500; ins.uiAutomation.clearCache() }; if (System.currentTimeMillis() > end) return null; Thread.sleep(80) } }
    private fun unblock() { if (System.currentTimeMillis() % 7 == 0L) dev.findObject(By.res("android:id/aerr_wait"))?.click() }
    fun need(s: BySelector, ms: Long = 10000): UiObject2 = find(s, ms) ?: run { shot("missing_" + System.currentTimeMillis() % 100000); error("missing $s; faults ${repo.faults}; on screen: " + dev.findObjects(By.pkg(app.packageName)).mapNotNull { o -> runCatching { o.text ?: o.contentDescription }.getOrNull() }.filter { it.isNotBlank() }.take(40)) }
    fun hasText(t: String, ms: Long = 10000) = find(By.textContains(t), ms) != null
    fun gone(s: BySelector, ms: Long = 6000): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (dev.findObject(s) == null) return true; Thread.sleep(80) }; return false }
    fun tapText(t: String, ms: Long = 10000) = tap(By.text(t), ms)
    fun tapDescOrText(t: String) { val end = System.currentTimeMillis() + 10000; while (true) { if (dev.findObject(By.desc(t)) != null) return tapDesc(t); if (dev.findObject(By.text(t)) != null) return tapText(t); check(System.currentTimeMillis() < end) { shot("missing_dt"); "no «$t»" }; Thread.sleep(100) } }
    fun resumed() = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).firstOrNull()
    fun tapDesc(t: String, ms: Long = 10000) = tap(By.desc(t), ms)
    fun tap(s: BySelector, ms: Long = 10000) { repeat(12) { try { val c = need(s, ms).visibleCenter; dev.click(c.x, c.y); Thread.sleep(350); return } catch (_: StaleObjectException) { Thread.sleep(150) } }; error("stale $s") }
    fun shot(n: String): Bitmap? { val b = ins.uiAutomation.takeScreenshot() ?: return null; File(out, "$n.png").outputStream().use { b.copy(Bitmap.Config.ARGB_8888, false).compress(Bitmap.CompressFormat.PNG, 90, it) }; return b }

    val search: UiObject2 get() = need(By.pkg(app.packageName).clazz("android.widget.EditText"))
    val editor: UiObject2 get() { repeat(20) { try { need(By.desc(str(R.string.doc_label))).findObject(By.clazz("android.widget.EditText"))?.let { return it } } catch (_: StaleObjectException) { }; Thread.sleep(100) }; error("the document has no text field") }
    /** التركيز بلمسة قارئ الشاشة: لا تنقل المؤشر من مكانه. */
    fun focusOnly() { fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? { if (n == null) return null; if (n.contentDescription?.toString() == str(R.string.doc_label)) return (0 until n.childCount).mapNotNull { n.getChild(it) }.first { it.className == "android.widget.EditText" }; for (i in 0 until n.childCount) find(n.getChild(i))?.let { return it }; return null }; editor; check(find(ins.uiAutomation.rootInActiveWindow)!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)); ime(); Thread.sleep(600) }
    fun openEditor(): UiObject2 { tap(By.desc(str(R.string.doc_label))); ime(); return editor }
    fun ime(): EditorConnection { val end = System.currentTimeMillis() + 10000; while (System.currentTimeMillis() < end) { currentConnection()?.let { return it }; Thread.sleep(50) }; error("no keyboard session") }
    fun type(s: String) { val c = ime(); ui { c.finishComposingText(); c.commitText(s, 1) }; Thread.sleep(60) }
    fun waitSaved(ms: Long = 8000) { need(By.text(str(R.string.saved)), ms) }
    fun back() { dev.pressBack(); Thread.sleep(450) }
    /** يغلق لوحة المفاتيح إن كانت ظاهرة ثم يخرج من المستند. */
    fun leave() { tap(By.pkg(app.packageName).desc(str(R.string.back))); check(gone(By.desc(str(R.string.doc_label)))) { "the editor stayed open" }; Thread.sleep(300) }
    /** ورقة خيارات المستند المفتوح، ثم أحد سطورها. */
    fun option(id: Int) { tapText(str(R.string.options)); need(By.text(str(R.string.duplicate))); Thread.sleep(400); tapText(str(id)); Thread.sleep(900) }
    /** حقل البحث داخل المستند: أقصر الحقلين الظاهرين. */
    fun finder(): UiObject2 { need(By.desc(str(R.string.find_close))); repeat(30) { try { val l = dev.findObjects(By.pkg(app.packageName).clazz("android.widget.EditText")); if (l.size > 1) return l.minBy { it.visibleBounds.height() } } catch (_: StaleObjectException) { }; Thread.sleep(100) }; error("no search field") }
    fun engine() = ime().let { c -> val f = c.javaClass.declaredMethods.first { it.name.startsWith("getEngine") }; f.isAccessible = true; f.invoke(c) as ly.emad.matn.editor.EditorEngine }
    fun newDoc(text: String? = null) { tapText(str(R.string.new_doc)); need(By.desc(str(R.string.doc_label))); ime(); Thread.sleep(500); if (text != null) type(text) }
    fun center(o: UiObject2): Point = o.visibleCenter
    fun fmt(f: String, vararg a: Any) = String.format(Locale.US, f, *a)
}

/** عند الفشل: صورة الشاشة وآخر الأعطال، وزمن كل اختبار. */
class Watch : org.junit.rules.TestWatcher() {
    private var t = 0L
    override fun starting(d: org.junit.runner.Description) { t = System.nanoTime() }
    override fun failed(e: Throwable, d: org.junit.runner.Description) { Kit.log("FAILED ${d.methodName}: ${e.message?.take(300)}; faults ${Kit.repo.faults}"); Kit.shot("fail_${d.methodName}") }
    override fun finished(d: org.junit.runner.Description) { Kit.log(Kit.fmt("time %s %.1f s", d.methodName, (System.nanoTime() - t) / 1e9)); if (Kit.repo.faults.isNotEmpty()) Kit.log("CASE faults in ${d.methodName}: ${Kit.repo.faults}") }
}
