package ly.emad.nasikh

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File

/**
 * ملفات مِرسال في منتقي الملفات (تحت اسم «مِرسال»): المستندات الممسوحة اللي تنرفق في رسالة أوتلوك المفتوحة.
 * مشاركة الملف لأوتلوك تفتح رسالة جديدة وتضيّع الرد، فالإرفاق يمشي من زر الإرفاق في أوتلوك نفسه، وأوتلوك يقرا الملف من هنا.
 * للقراية بس، وما يبانش إلا في منتقي النظام (MANAGE_DOCUMENTS).
 */
class AttachProvider : DocumentsProvider() {
    private val rootCols = arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID, DocumentsContract.Root.COLUMN_FLAGS, DocumentsContract.Root.COLUMN_TITLE, DocumentsContract.Root.COLUMN_SUMMARY,
        DocumentsContract.Root.COLUMN_DOCUMENT_ID, DocumentsContract.Root.COLUMN_ICON, DocumentsContract.Root.COLUMN_MIME_TYPES)
    private val docCols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_FLAGS)
    private fun dir() = Attach.dir(context!!)
    private fun cols(p: Array<out String>?, d: Array<String>): Array<String> = p?.map { it }?.toTypedArray() ?: d
    override fun onCreate() = true
    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(cols(projection, rootCols)).apply {
        newRow().add(DocumentsContract.Root.COLUMN_ROOT_ID, ROOT).add(DocumentsContract.Root.COLUMN_FLAGS, DocumentsContract.Root.FLAG_LOCAL_ONLY or DocumentsContract.Root.FLAG_SUPPORTS_RECENTS)
            .add(DocumentsContract.Root.COLUMN_TITLE, context!!.getString(R.string.app_name)).add(DocumentsContract.Root.COLUMN_SUMMARY, "المستندات الممسوحة للإرفاق")
            .add(DocumentsContract.Root.COLUMN_DOCUMENT_ID, DIR).add(DocumentsContract.Root.COLUMN_ICON, R.mipmap.ic_launcher).add(DocumentsContract.Root.COLUMN_MIME_TYPES, "application/pdf\nimage/jpeg")
    }
    private fun row(c: MatrixCursor, id: String) {
        val r = c.newRow()
        if (id == DIR) { r.add(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DIR).add(DocumentsContract.Document.COLUMN_DISPLAY_NAME, context!!.getString(R.string.app_name)).add(DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.MIME_TYPE_DIR).add(DocumentsContract.Document.COLUMN_FLAGS, 0); return }
        val f = file(id)
        r.add(DocumentsContract.Document.COLUMN_DOCUMENT_ID, id).add(DocumentsContract.Document.COLUMN_DISPLAY_NAME, f.name).add(DocumentsContract.Document.COLUMN_MIME_TYPE, mime(f.name))
            .add(DocumentsContract.Document.COLUMN_SIZE, f.length()).add(DocumentsContract.Document.COLUMN_LAST_MODIFIED, f.lastModified()).add(DocumentsContract.Document.COLUMN_FLAGS, 0)
    }
    private fun file(id: String): File {
        val f = File(dir(), id.removePrefix("f/"))
        // ما يطلعش برّا مجلد الإرفاق
        require(id.startsWith("f/") && f.canonicalFile.parentFile == dir().canonicalFile && f.exists()) { "no such document" }
        return f
    }
    private fun mime(n: String) = if (n.endsWith(".pdf", true)) "application/pdf" else "image/jpeg"
    private fun files() = (dir().listFiles() ?: emptyArray()).filter { it.isFile && !it.name.startsWith(".") }.sortedByDescending { it.lastModified() }
    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor = MatrixCursor(cols(projection, docCols)).apply { row(this, documentId) }
    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor = MatrixCursor(cols(projection, docCols)).apply { if (parentDocumentId == DIR) files().forEach { row(this, "f/" + it.name) } }
    override fun queryRecentDocuments(rootId: String, projection: Array<out String>?): Cursor = MatrixCursor(cols(projection, docCols)).apply { files().take(10).forEach { row(this, "f/" + it.name) } }
    override fun isChildDocument(parentDocumentId: String, documentId: String) = parentDocumentId == DIR && documentId.startsWith("f/")
    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor = ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.MODE_READ_ONLY)
    companion object { const val ROOT = "mirsal"; const val DIR = "dir" }
}

/** المسح وقت الرد مفتوح: الماسح يفتح، وبعد ما تراجع الصفحات نرجعوا لنفس رسالة أوتلوك ونرفقوا. */
object ScanAttach {
    @Volatile var active = false
    fun start(c: Context) {
        active = true
        runCatching { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }
        Nav.home(); Nav.go(Scr.Cam(Store.create(Mode.COLOR)))
    }
    /** لغيت المسح (رجوع من الكاميرا ولا «إلغاء»): نرجعوا للرد زي ما كان. */
    fun cancel(a: Activity?) { if (!active) return; active = false; if (a == null) { Mail.resume(SendService.me ?: return, null); return }; Mail.resume(a, null); back(a) }
    fun done(a: Activity, f: File) { active = false; Mail.resume(a, f); back(a) }
    // الغطاء يرجع قبل ما أوتلوك يرجع قدّام: لو الغطاء انضاف وأوتلوك قدّام، الغطاء ياخذ التركيز ومِرسال ما يشوفش أوتلوك
    private fun back(a: Activity) {
        // أوتلوك في مهمّته: نرجّعوا مِرسال لورا فيرجع أوتلوك قدّام على نفس الرسالة.
        // (أوتلوك التجريبي في الاختبار جوّا مهمّة مِرسال: نجيبوا شاشته لقدّام بنفسها)
        val t = Outlook.activity
        if (t != null && Outlook.pkg == a.packageName) runCatching { a.startActivity(Intent().setClassName(Outlook.pkg, t).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }
        else a.moveTaskToBack(true)
        Nav.home()
    }
}

object Attach {
    class Item(val name: String, val size: Long, val pages: Int, val mine: Boolean, removable: Boolean = false) { var removable by mutableStateOf(removable) }
    /** الملفات اللي ظاهرة في الرسالة توا (أوتلوك أكّدها). */
    val items = mutableStateListOf<Item>()
    /** منتقي الملفات مفتوح من مِرسال (الحارس يسمح بيه). */
    @Volatile var picking = false
    /** الماسح ولا منتقي ملفات الهاتف مفتوح من الرسالة (الغطاء مخفي): أي تطبيق مسموح إلا الشاشة الرئيسية. */
    @Volatile var away = false
    /** عدد صفحات المستند اللي ماشي للإرفاق (يبان تحت اسم الملف). */
    @Volatile var pendingPages = 0
    /** أكبر ملف يقبله البريد في أغلب حسابات Office 365 (25 م.ب للمرفق في أوتلوك للجوال). */
    const val BIG = 20L * 1048576

    fun dir(c: Context) = File(c.filesDir, "attach").apply { mkdirs() }
    /** الملفات اللي فاتت عليها يومين تنمسح (الإرفاق ينسخها لأوتلوك، وما تقعدش مستندات البنك في الهاتف). */
    fun clean(c: Context) { val old = System.currentTimeMillis() - 2 * 86400_000L; dir(c).listFiles()?.filter { it.lastModified() < old }?.forEach { it.delete() } }
    fun reset() { items.clear(); picking = false }

    val L_ATTACH = listOf("إرفاق", "إرفاق ملف", "إرفاق ملفات", "أرفق", "أرفق ملفًا", "إضافة مرفق", "إدراج مرفق", "attach", "attach file", "attach files", "add attachment", "insert attachment", "attachment")
    private val ID_ATTACH = listOf("attach", "compose_attach", "action_attach", "attachment_button", "compose_attachment_button", "menu_attach", "toolbar_attach")
    val L_FILES = listOf("إرفاق ملف", "إرفاق ملفات", "الملفات", "ملفات", "ملف", "استعراض", "تصفح", "استعراض الملفات", "اختيار ملف", "اختيار ملفات", "من الجهاز", "ملفات الجهاز", "المستندات", "ملفاتي",
        "files", "file", "browse", "browse files", "choose file", "choose files", "attach file", "attach files", "from device", "device", "documents", "my files")
    private val L_SHEET = L_FILES + listOf("الصور", "صور", "الكاميرا", "التقاط صورة", "photos", "camera", "take photo", "onedrive")
    private val L_ROOTS = listOf("show roots", "عرض الجذور", "إظهار الجذور", "open navigation drawer", "فتح لوحة التنقل", "فتح درج التنقل", "عرض المصادر", "القائمة")
    private val L_PICK = listOf("select", "تحديد", "اختيار", "open", "فتح", "done", "تم", "ok", "موافق", "choose")
    private val L_ONCE = listOf("just once", "مرة واحدة", "مرة واحدة فقط")
    private val L_RM = listOf("إزالة المرفق", "حذف المرفق", "إزالة", "حذف", "remove attachment", "delete attachment", "remove", "delete", "close", "إغلاق", "✕", "×")

    private fun svc() = SendService.me
    private fun norm(n: AccessibilityNodeInfo) = Bridge.label(n).lowercase()
    private fun idOf(n: AccessibilityNodeInfo) = n.viewIdResourceName?.substringAfter(":id/")?.lowercase().orEmpty()
    /** نوافذ التطبيقات اللي مش أوتلوك ولا مِرسال: منتقي الملفات، «إكمال الإجراء باستخدام». */
    fun pickerRoots(c: Context): List<AccessibilityNodeInfo> {
        val ws = runCatching { svc()?.windows }.getOrNull() ?: return emptyList()
        return ws.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { runCatching { it.root }.getOrNull() }
            .filter { r -> val p = r.packageName?.toString(); p != null && p != Outlook.pkg && p != c.packageName && p != "com.android.systemui" }
    }
    private fun nodes(rs: List<AccessibilityNodeInfo>) = rs.flatMap { Bridge.dfs(it) }.filter { it.isVisibleToUser }

    /** زر الإرفاق في أوتلوك (أسماء متسامحة، وما يكونش داخل قايمة المرفقات). */
    fun attachButton(): AccessibilityNodeInfo? {
        val ns = Bridge.all().filter { it.isVisibleToUser && Bridge.clickable(it) != null && it.className?.toString()?.contains("EditText") != true }
        fun inList(n: AccessibilityNodeInfo): Boolean { var x = n.parent; var k = 0; while (x != null && k < 6) { if (idOf(x).contains("compose_attachments")) return true; x = x.parent; k++ }; return false }
        val ok = ns.filter { !inList(it) }
        ok.firstOrNull { idOf(it) in ID_ATTACH }?.let { return it }
        ok.firstOrNull { n -> norm(n) in L_ATTACH }?.let { return it }
        return ok.firstOrNull { n -> val l = norm(n); l.startsWith("إرفاق") || l.startsWith("attach") }
    }
    /** أسماء المرفقات في رسالة أوتلوك (من قايمة المرفقات). */
    fun names(): List<String> {
        val box = Bridge.all().firstOrNull { idOf(it).contains("compose_attachments") } ?: return emptyList()
        return Bridge.dfs(box, 200).mapNotNull { it.text?.toString()?.trim() }.filter { it.contains('.') && it.length in 3..200 }.distinct()
    }
    private fun stem(n: String) = n.substringBeforeLast('.')
    private fun key(n: AccessibilityNodeInfo) = Bridge.label(n) + "|" + Bridge.rect(n).toShortString()
    private fun shows(name: String) = names().any { it == name || it.startsWith(stem(name)) } ||
        Bridge.all().any { n -> n.isVisibleToUser && n.className?.toString()?.contains("EditText") != true && n.text?.toString()?.trim()?.let { it == name } == true }
    private fun removeBtn(name: String): AccessibilityNodeInfo? {
        val box = Bridge.all().firstOrNull { idOf(it).contains("compose_attachments") } ?: return null
        val label = Bridge.dfs(box, 200).firstOrNull { it.text?.toString()?.trim()?.let { t -> t == name || t.startsWith(stem(name)) } == true } ?: return null
        var p = label.parent; var k = 0
        while (p != null && k < 3) { Bridge.dfs(p, 60).firstOrNull { n -> n != label && n.isVisibleToUser && Bridge.clickable(n) != null && norm(n).let { l -> L_RM.any { l == it || l.startsWith(it) } } }?.let { return it }; if (idOf(p).contains("compose_attachments")) break; p = p.parent; k++ }
        return null
    }

    /**
     * نرفقوا الملف في رسالة أوتلوك المفتوحة: زر الإرفاق في أوتلوك ← «ملف/استعراض» لو فيه قايمة ← منتقي النظام ← «مِرسال» ← الملف.
     * «أُرفق» يبان بس لما الملف يظهر في رسالة أوتلوك نفسها.
     */
    suspend fun attach(c: Context, f: File, pages: Int): String? {
        if (!Bridge.isCompose()) return "أُغلقت رسالة أوتلوك قبل الإرفاق. الملف محفوظ باسم «${f.name}» في «مِرسال» داخل منتقي الملفات."
        if (shows(f.name)) { add(f, pages); return null }
        val btn = attachButton() ?: run { SendService.me?.let { s -> runCatching { Probe.under = Probe.capture(s, "زر الإرفاق لم يُعثر عليه") } }; return "لم يجد مِرسال زر الإرفاق في أوتلوك على هاتفك. الملف محفوظ باسم «${f.name}» في «مِرسال» داخل منتقي الملفات، وتستطيع إرفاقه من زر الإرفاق في أوتلوك." }
        picking = true
        try {
            // اللي كان ظاهر قبل الضغطة (زر «إرفاق ملف» نفسه ما نضغطوهش مرة ثانية على إنه خيار في القايمة)
            val pre = Bridge.all().filter { it.isVisibleToUser }.map { key(it) }.toHashSet()
            if (!Bridge.click(btn)) return "تعذّر الضغط على زر الإرفاق في أوتلوك."
            fun fresh() = Bridge.all().filter { it.isVisibleToUser && key(it) !in pre }
            fun option() = Bridge.find(L_FILES, within = fresh(), exact = true) ?: Bridge.find(L_FILES, within = fresh())
            // قايمة أوتلوك (ملف/صور/كاميرا) ولا المنتقي على طول
            Bridge.until(8000, 200) { pickerRoots(c).isNotEmpty() || option() != null }
            if (pickerRoots(c).isEmpty()) {
                val opt = option()
                if (opt == null || !Bridge.click(opt)) { closeSheet(); SendService.me?.let { s -> runCatching { Probe.under = Probe.capture(s, "قائمة الإرفاق في أوتلوك") } }; return "فتح أوتلوك الإرفاق، ولم يجد مِرسال خيار الملفات فيه. الملف محفوظ في «مِرسال» داخل منتقي الملفات." }
                // منتقي النظام أول مرة ياخذ وقت ليفتح
                if (!Bridge.until(15000, 250) { pickerRoots(c).isNotEmpty() }) return "لم يُفتح منتقي الملفات من أوتلوك. الملف محفوظ في «مِرسال» داخل منتقي الملفات."
            }
            delay(500)
            if (!choose(c, f)) { leavePicker(c); return "لم يجد مِرسال الملف في منتقي الملفات. اختره من «مِرسال» في زر الإرفاق بأوتلوك." }
            if (!Bridge.until(20000, 300) { pickerRoots(c).isEmpty() && shows(f.name) }) {
                if (pickerRoots(c).isNotEmpty()) leavePicker(c)
                return "لم يظهر الملف في رسالة أوتلوك، فلم يُرفق. الملف محفوظ في «مِرسال» داخل منتقي الملفات."
            }
            add(f, pages); return null
        } finally { picking = false }
    }
    private fun add(f: File, pages: Int) { if (items.none { it.name == f.name }) items.add(Item(f.name, f.length(), pages, true, removeBtn(f.name) != null)) }

    /** داخل منتقي النظام: «مرة واحدة» لو سأل بأي تطبيق، وبعدين «مِرسال» والملف. */
    private suspend fun choose(c: Context, f: File): Boolean {
        val app = c.getString(R.string.app_name).lowercase()
        fun item(): AccessibilityNodeInfo? = nodes(pickerRoots(c)).firstOrNull { n -> val t = n.text?.toString()?.trim().orEmpty(); t == f.name || (t.isNotEmpty() && t == stem(f.name)) }
        fun named(l: List<String>) = nodes(pickerRoots(c)).firstOrNull { n -> norm(n).let { x -> l.any { x == it } } }
        repeat(2) {
            // «إكمال الإجراء باستخدام»: نختاروا «الملفات» مرة وحدة
            if (named(L_ONCE) != null) { nodes(pickerRoots(c)).firstOrNull { norm(it) in listOf("files", "الملفات", "ملفات") }?.let { Bridge.click(it); delay(300) }; Bridge.click(named(L_ONCE)); delay(1200) }
        }
        if (Bridge.until(2500) { item() != null }) return clickPick(c, item())
        // «مِرسال» في القايمة الجانبية
        fun root() = nodes(pickerRoots(c)).firstOrNull { norm(it) == app }
        if (root() == null) { Bridge.click(named(L_ROOTS) ?: nodes(pickerRoots(c)).firstOrNull { n -> norm(n).let { l -> L_ROOTS.any { l.startsWith(it) } } }); Bridge.until(2500) { root() != null } }
        if (!Bridge.click(root())) return false
        if (!Bridge.until(5000) { item() != null }) return false
        return clickPick(c, item())
    }
    private suspend fun clickPick(c: Context, n: AccessibilityNodeInfo?): Boolean {
        if (!Bridge.click(n)) return false
        // بعض المنتقيات تحتاج «تحديد/فتح» بعد اختيار الملف
        if (!Bridge.until(2500) { pickerRoots(c).isEmpty() }) nodes(pickerRoots(c)).firstOrNull { x -> Bridge.clickable(x) != null && norm(x) in L_PICK }?.let { Bridge.click(it) }
        return true
    }
    /** نرجعوا من المنتقي لرسالة أوتلوك (رجوع والمنتقي قدّام بس، باش ما نسكّروش الرد). */
    private suspend fun leavePicker(c: Context) {
        repeat(3) { if (pickerRoots(c).isEmpty()) return; svc()?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); delay(700) }
    }
    private suspend fun closeSheet() { if (Bridge.find(L_SHEET, exact = true) != null && Bridge.isCompose()) { svc()?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); delay(500) } }

    /** ✕: نشيلوه من أوتلوك، ويختفي من هنا بس لما يختفي من رسالة أوتلوك. */
    suspend fun remove(x: Item): String? {
        val b = removeBtn(x.name) ?: run { x.removable = false; return "لا يتيح أوتلوك إزالة هذا المرفق من مِرسال. أزله من أوتلوك." }
        Bridge.click(b)
        // لو أوتلوك سأل «إزالة؟» قبل ما يشيله
        if (!Bridge.until(1200) { !shows(x.name) }) Bridge.find(L_RM, exact = true)?.takeIf { n -> n != b && Bridge.label(n) != x.name }?.let { n -> Bridge.click(n) }
        if (!Bridge.until(4000) { !shows(x.name) }) return "لم يُزل المرفق في أوتلوك. أزله من أوتلوك."
        items.remove(x); return null
    }

}

/** بعد المسح: راجع الصفحات، وأرفقه في الرسالة المفتوحة في أوتلوك. */
@Composable fun MAttachScreen(d: Doc) {
    val c = LocalContext.current; val a = c as? Activity
    val busy = d.pages.any { !it.done }; var making by remember(d) { mutableStateOf(false) }
    val big = d.bytes() > Attach.BIG
    val kind = Mail.kind.title
    IceScreen("أرفقه في $kind", "يعود المستند إلى رسالة أوتلوك المفتوحة كما هي", back = true, bottom = {
        val why = when { d.pages.isEmpty() -> "لا توجد صفحات"; d.pages.any { it.failed } -> "توجد صفحة غير مضبوطة: أعد التقاطها من «الصفحات»"; else -> null }
        if (why != null) Text(why, color = GoldInk, fontSize = 12.5.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        if (busy) Text("قيد التجهيز… يُرفق فور اكتماله", color = Sub, fontSize = 12.5.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        GoldButton("أرفقه في $kind", Icons.Rounded.AttachFile, enabled = why == null && !making, working = busy || making) {
            making = true
            Engine.scope.launchSafe({ making = false }) {
                Store.keep(d)
                val pdf = Engine.pdf(d)
                val name = Namer.clean(d.shownTitle).ifEmpty { "مستند" } + " " + android.text.format.DateFormat.format("HHmm", System.currentTimeMillis()) + ".pdf"
                val out = File(Attach.dir(c), name); pdf.copyTo(out, true); out.setLastModified(System.currentTimeMillis())
                Attach.pendingPages = d.pages.size
                if (a != null) ScanAttach.done(a, out)
            }
        }
        LineButton("إلغاء والعودة إلى الرسالة", Icons.Rounded.Close, color = Ink) { ScanAttach.cancel(a) }
    }) {
        IceCard(fill = Color(0xFFF7FAFD)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp, 56.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFFDECEC)), Alignment.Center) { if (d.pages.isNotEmpty()) Sheet(d.pages[0], 160, Modifier.fillMaxSize()) else Text("PDF", color = Bad, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) { Text(d.shownTitle + ".pdf", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(pagesWord(d.pages.size) + (if (busy) " · قيد التجهيز…" else " · " + size(d.bytes())), color = Sub, fontSize = 12.sp) }
            }
            Row(Modifier.padding(top = 8.dp)) { Chip("الصفحات", icon = Icons.Rounded.Description) { Nav.go(Scr.Docu(d, false)) }; Spacer(Modifier.width(6.dp)); Chip("أضف صفحة", icon = Icons.Rounded.AddAPhoto) { Nav.go(Scr.Cam(d)) } }
        }
        if (big) IceCard(fill = Color(0xFFFFF4E5)) {
            Text("الملف كبير (${size(d.bytes())})", fontWeight = FontWeight.Bold, color = Bad)
            Text("قد يرفضه أوتلوك. قلّل الصفحات، أو أعد المسح بالأبيض والأسود ليصغر الحجم.", color = Ink, fontSize = 13.sp)
        }
        IceCard {
            Text("كيف يُرفق", fontWeight = FontWeight.Bold)
            Text("يعود مِرسال إلى ${kind} في أوتلوك، ويضغط زر الإرفاق فيه، ويختار الملف من «مِرسال». لا يتغير المستلمون ولا الرسالة الأصلية، ولا يُعرض «أُرفق» إلا بعد ظهوره في أوتلوك.", color = Sub, fontSize = 13.sp)
        }
    }
}

/**
 * «ملف أو صورة»: منتقي ملفات الهاتف من مِرسال، والملف المختار يتنسخ لمجلد «مِرسال» ويتّرفق في رسالة أوتلوك بنفس طريقة المسح.
 * مهمّة لحالها (بلا شاشة)، باش لما تسكّر يرجع أوتلوك قدّام على نفس الرسالة.
 */
class PickActivity : Activity() {
    override fun onCreate(b: android.os.Bundle?) {
        super.onCreate(b)
        if (b != null) return
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "image/*", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/plain"))
        @Suppress("DEPRECATION") runCatching { startActivityForResult(i, 1) }.onFailure { back(null) }
    }
    @Deprecated("") override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(req, res, data)
        val u = data?.data
        if (res != RESULT_OK || u == null) { back(null); return }
        Thread {
            val f = runCatching {
                var name = "ملف"
                contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { k -> if (k.moveToFirst()) k.getString(0)?.let { name = it } }
                name = name.replace('/', '_').replace('\\', '_').trim().ifEmpty { "ملف" }
                var out = File(Attach.dir(this), name)
                if (out.exists()) out = File(Attach.dir(this), android.text.format.DateFormat.format("HHmmss", System.currentTimeMillis()).toString() + " " + name)
                contentResolver.openInputStream(u)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
                out.setLastModified(System.currentTimeMillis()); out
            }.getOrNull()
            runOnUiThread { back(f) }
        }.start()
    }
    private fun back(f: File?) {
        Attach.pendingPages = 0
        Mail.resume(this, f, picked = true)
        finish()
    }
}
