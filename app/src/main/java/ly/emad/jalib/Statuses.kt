package ly.emad.jalib

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StatusFile(val uri: Uri, val name: String, val mime: String, val size: Long, val modified: Long) {
    val key get() = "$name|$size"
    val video get() = mime.startsWith("video") || name.endsWith(".mp4", true)
}

/**
 * حالات واتساب: تنقرا من مجلد واتساب نفسه في الجوال (‎.Statuses) بإذن تختاره أنت مرة وحدة من شاشة أندرويد.
 * ما فيش تصحيح لاسلكي، ولا شغل في الخلفية، وما يمشي منها شي لأي مكان: الحفظ نسخة في المعرض بس.
 */
object Statuses {
    private const val EXT = "com.android.externalstorage.documents"
    private val paths = listOf("primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses", "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses")
    fun initialUri(business: Boolean): Uri = DocumentsContract.buildDocumentUri(EXT, paths[if (business) 1 else 0])
    private val media = setOf("jpg", "jpeg", "png", "webp", "mp4", "3gp", "gif")

    /** المجلدات المحفوظة: رابط الإذن + مكان ‎.Statuses جواه. */
    data class Folder(val tree: Uri, val doc: String) { val business get() = doc.contains("w4b") || doc.contains("Business") }
    fun folders(): List<Folder> = Prefs.statusTrees.mapNotNull { e -> e.split('\u0001').takeIf { it.size == 2 }?.let { Folder(Uri.parse(it[0]), it[1]) } }

    fun hasAccess(c: Context, f: Folder) = c.contentResolver.persistedUriPermissions.any { it.uri == f.tree && it.isReadPermission }

    private data class Child(val doc: String, val name: String, val mime: String, val size: Long, val modified: Long)

    private fun children(c: Context, tree: Uri, doc: String): List<Child> {
        val u = DocumentsContract.buildChildDocumentsUriUsingTree(tree, doc)
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val out = ArrayList<Child>()
        c.contentResolver.query(u, cols, null, null, null)?.use { cur ->
            while (cur.moveToNext()) out += Child(cur.getString(0), cur.getString(1) ?: "", cur.getString(2) ?: "", cur.getLong(3), cur.getLong(4))
        }
        return out
    }

    /** لو اخترت مجلد فوق ‎.Statuses (مثلاً Media ولا WhatsApp) نلقوه وحدنا جواه. */
    fun resolve(c: Context, tree: Uri): String? {
        val root = DocumentsContract.getTreeDocumentId(tree)
        if (root.substringAfterLast('/').substringAfterLast(':') == ".Statuses") return root
        var level = listOf(root)
        repeat(4) {
            val next = ArrayList<String>()
            for (d in level) for (ch in runCatching { children(c, tree, d) }.getOrDefault(emptyList())) {
                if (ch.mime != DocumentsContract.Document.MIME_TYPE_DIR) continue
                if (ch.name == ".Statuses") return ch.doc
                if (ch.name in setOf("com.whatsapp", "com.whatsapp.w4b", "WhatsApp", "WhatsApp Business", "Media", "media", "Android")) next += ch.doc
            }
            level = next
        }
        return null
    }

    fun add(c: Context, tree: Uri): Boolean {
        val doc = resolve(c, tree) ?: return false
        Prefs.saveStatusTrees(Prefs.statusTrees.filterNot { it.endsWith("\u0001$doc") }.toSet() + "$tree\u0001$doc")
        return true
    }

    fun remove(c: Context, f: Folder) {
        Prefs.saveStatusTrees(Prefs.statusTrees.filterNot { it == "${f.tree}\u0001${f.doc}" }.toSet())
        runCatching { c.contentResolver.releasePersistableUriPermission(f.tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** كل الحالات في المجلدات اللي عندنا إذنها، الأحدث أول. lost = مجلدات الإذن متاعها راح. */
    fun list(c: Context): Pair<List<StatusFile>, List<Folder>> {
        val files = ArrayList<StatusFile>(); val lost = ArrayList<Folder>()
        for (f in folders()) {
            val r = runCatching { if (!hasAccess(c, f)) throw SecurityException("no access"); children(c, f.tree, f.doc) }
            r.onFailure { lost += f }.onSuccess { l ->
                l.filter { it.name.substringAfterLast('.', "").lowercase() in media && !it.name.startsWith(".") && it.size > 0 }
                    .forEach { files += StatusFile(DocumentsContract.buildDocumentUriUsingTree(f.tree, it.doc), it.name, it.mime, it.size, it.modified) }
            }
        }
        return files.sortedByDescending { it.modified } to lost
    }

    fun save(c: Context, l: List<StatusFile>): Int {
        val done = ArrayList<String>()
        for (s in l) runCatching { Library.saveStatus(c, s.uri, s.name, s.mime) }.onSuccess { done += s.key }.onFailure { android.util.Log.w("jalib", "status ${s.name}: ${it.message}") }
        Prefs.markSaved(done)
        return done.size
    }

    /** لما يتفتح جالب والخيار شغّال: يحفظ الحالات اللي ما تحفظتش قبل. قراءة مجلد وحدة، بلا أي شغل في الخلفية. */
    fun saveNew(c: Context): Int {
        if (!Prefs.statusAuto || Prefs.statusTrees.isEmpty()) return 0
        val saved = Prefs.savedStatuses()
        return save(c, list(c).first.filter { it.key !in saved })
    }

    private val thumbs = android.util.LruCache<String, Bitmap>(60)
    fun videoThumb(c: Context, s: StatusFile): Bitmap? = thumbs.get(s.key) ?: runCatching {
        val m = MediaMetadataRetriever()
        try { m.setDataSource(c, s.uri); m.getScaledFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 360, 640) } finally { m.release() }
    }.getOrNull()?.also { thumbs.put(s.key, it) }
}

@Composable
fun StatusesScreen(a: MainActivity) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<StatusFile>?>(null) }
    var lost by remember { mutableStateOf<List<Statuses.Folder>>(emptyList()) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var saved by remember { mutableStateOf(Prefs.savedStatuses()) }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload, Prefs.statusTrees) {
        val (f, l) = withContext(Dispatchers.IO) { Statuses.list(c) }
        files = f; lost = l; saved = Prefs.savedStatuses(); picked = picked.filter { k -> f.any { it.key == k } }.toSet()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        runCatching { c.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        scope.launch {
            val ok = withContext(Dispatchers.IO) { Statuses.add(c, tree) }
            if (!ok) {
                runCatching { c.contentResolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                Toast.makeText(c, "هذا ليس مجلد حالات واتساب. اختر المجلد الذي يُفتح لك أولًا، ثم اضغط «استخدام هذا المجلد»", Toast.LENGTH_LONG).show()
            } else reload++
        }
    }
    fun doSave(l: List<StatusFile>) {
        busy = true
        scope.launch {
            val n = withContext(Dispatchers.IO) { Statuses.save(c, l) }
            busy = false; saved = Prefs.savedStatuses(); picked = emptySet()
            Toast.makeText(c, if (n == l.size) "حُفظت $n في المعرض: ألبوم «جالب حالات»" else "حُفظت $n من ${l.size}", Toast.LENGTH_LONG).show()
        }
    }
    val folders = Statuses.folders()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Header("حالات واتساب") { a.page = null }
        Column(Modifier.weight(1f).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // البيانات فوق
            when {
                folders.isEmpty() -> Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Ice), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Forum, null, tint = Royal) }
                        Spacer(Modifier.width(10.dp)); Text("احفظ الحالات التي شاهدتها", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("يحتفظ واتساب بالحالات التي تشاهدها في مجلد مخفي في جوالك، ويحذفها بعد 24 ساعة. اختر المجلد مرة واحدة: يفتحه أندرويد لك جاهزًا، فتضغط «استخدام هذا المجلد» ثم «سماح».",
                        color = Muted, fontSize = 14.sp, lineHeight = 21.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Frost).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, null, tint = Good, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text("جالب يقرأ هذا المجلد فقط، ولا يرسل منه شيئًا إلى أي مكان.", color = Ink, fontSize = 12.sp)
                    }
                }
                lost.isNotEmpty() -> Card {
                    Text("لم يعد جالب قادرًا على قراءة مجلد الحالات", fontWeight = FontWeight.Bold)
                    Text("فُقد الإذن (ربما أُعيد تثبيت واتساب أو جالب). اختر المجلد من جديد.", color = Muted, fontSize = 13.sp)
                }
                else -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Frost).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val l = files
                        Text(if (l == null) "جارٍ القراءة…" else if (l.isEmpty()) "لا توجد حالات الآن" else "${l.size} حالة · ${l.count { it.key in saved }} محفوظة", fontWeight = FontWeight.Bold)
                        Text(if (l?.isEmpty() == true) "افتح واتساب وشاهد الحالات، ثم ارجع إلى هنا" else "من ${folders.joinToString(" و") { if (it.business) "واتساب أعمال" else "واتساب" }}", color = Muted, fontSize = 12.sp)
                    }
                    IconBtn(Icons.Rounded.Refresh, "تحديث الحالات", Royal) { reload++ }
                }
            }
            if (folders.isNotEmpty()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, Line, RoundedCornerShape(14.dp)).press { Prefs.saveStatusAuto(!Prefs.statusAuto) }
                .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("احفظ الجديدة تلقائيًا عند فتح جالب", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("لا يعمل في الخلفية: يتحقق فقط عند فتحه", color = Muted, fontSize = 12.sp)
                }
                Switch(Prefs.statusAuto, { Prefs.saveStatusAuto(it) }, colors = switchColors(), modifier = Modifier.semantics { contentDescription = "حفظ الحالات تلقائياً" })
            }
            val l = files
            if (folders.isNotEmpty() && !l.isNullOrEmpty()) LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                items(l, key = { it.key }) { s ->
                    val sel = s.key in picked; val done = s.key in saved
                    Box(Modifier.fillMaxWidth().aspectRatio(.6f).clip(RoundedCornerShape(14.dp)).background(Ice)
                        .border(if (sel) 3.dp else 0.dp, if (sel) Royal else Ice, RoundedCornerShape(14.dp))
                        .press { picked = if (sel) picked - s.key else picked + s.key }.semantics { contentDescription = "حالة ${s.name}" }) {
                        if (s.video) {
                            val bmp by produceState<Bitmap?>(null, s.key) { value = withContext(Dispatchers.IO) { Statuses.videoThumb(c, s) } }
                            bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            Icon(Icons.Rounded.PlayCircle, null, tint = Snow, modifier = Modifier.align(Alignment.Center).size(34.dp))
                        } else AsyncImage(s.uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(if (sel) Royal else if (done) Good else Snow.copy(alpha = .85f)),
                            contentAlignment = Alignment.Center) {
                            if (sel || done) Icon(Icons.Rounded.Check, if (done) "محفوظة" else "مختارة", tint = Snow, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            } else Spacer(Modifier.weight(1f))
        }
        // الأزرار تحت قريبة من الصبع
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val l = files.orEmpty()
            if (folders.isEmpty() || lost.isNotEmpty()) {
                BigButton("اختر مجلد واتساب", Icons.Rounded.FolderOpen, Modifier.fillMaxWidth().height(56.dp)) { lost.forEach { Statuses.remove(c, it) }; pick.launch(Statuses.initialUri(false)) }
                BigButton("واتساب أعمال", Icons.Rounded.Business, Modifier.fillMaxWidth(), primary = false) { pick.launch(Statuses.initialUri(true)) }
            } else {
                BigButton(if (picked.isEmpty()) "اختر حالات من الأعلى" else "احفظ المختار (${picked.size})", Icons.Rounded.Download, Modifier.fillMaxWidth().height(56.dp).semantics { contentDescription = "زر حفظ المختار" }, enabled = picked.isNotEmpty() && !busy) {
                    doSave(l.filter { it.key in picked })
                }
                val fresh = l.filter { it.key !in saved }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("احفظ الجديدة (${fresh.size})", null, Modifier.weight(1f), primary = false, enabled = fresh.isNotEmpty() && !busy) { doSave(fresh) }
                    BigButton(if (folders.any { it.business }) "غيّر المجلد" else "أضف واتساب أعمال", null, Modifier.weight(1f), primary = false) {
                        pick.launch(Statuses.initialUri(!folders.any { it.business }))
                    }
                }
            }
        }
    }
}
