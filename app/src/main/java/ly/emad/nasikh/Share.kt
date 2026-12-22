package ly.emad.nasikh

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas as ACanvas
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

/** حفظ وإرسال مستند أو أكثر: PDF واحد أو صور، ولتطبيقات محددة مباشرة. */
object Share {
    /** المستندات اللي نافذة الإرسال مفتوحة لها (null = مقفولة). */
    var docs by mutableStateOf<List<Doc>?>(null)
    var busy by mutableStateOf<String?>(null)
    fun open(ds: List<Doc>) { if (ds.isNotEmpty()) docs = ds }
    fun close() { docs = null }

    /** وجهة إرسال. pkgs: الحزم بالترتيب، وwant يختار النشاط المناسب لو الحزمة فيها أكثر من واحد. */
    class Target(val id: String, val label: String, val pkgs: List<String>, val color: Long, val chooser: Boolean = false, val want: (ResolveInfo) -> Boolean = { true })

    val targets = listOf(
        Target("outlook", "أوتلوك", listOf("com.microsoft.office.outlook"), 0xFF0072C6),
        Target("wa", "واتساب", listOf("com.whatsapp"), 0xFF25D366),
        Target("wab", "واتساب أعمال", listOf("com.whatsapp.w4b"), 0xFF25D366),
        // النسخة المزدوجة شغالة في حساب ثاني داخل التلفون: تطبيق عادي ما يقدرش يفتحها مباشرة، فنفتحوا قائمة المشاركة وفيها أيقونتها
        Target("wa2", "واتساب الثاني", listOf("com.whatsapp", "com.whatsapp.w4b"), 0xFF25D366, chooser = true),
        Target("tg", "تيليجرام", listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram", "org.telegram.plus"), 0xFF2AABEE),
        Target("bt", "بلوتوث", listOf("com.android.bluetooth"), 0xFF0082FC),
        Target("qs", "كويك شير", listOf("com.samsung.android.app.sharelive", "com.google.android.gms"), 0xFF1E6EFF) { r -> r.activityInfo.packageName != "com.google.android.gms" || Regex("nearby|sharing|quickshare", RegexOption.IGNORE_CASE).containsMatchIn(r.activityInfo.name) },
        Target("gm", "جيميل", listOf("com.google.android.gm"), 0xFFEA4335),
        Target("dr", "درايف", listOf("com.google.android.apps.docs"), 0xFF1E8E3E),
    )

    /** الوجهات المنزّلة في التلفون مع نشاطها وأيقونتها. */
    class Found(val t: Target, val comp: ComponentName?, val icon: ImageBitmap?)

    fun resolve(c: Context, images: Boolean, many: Boolean): List<Found> {
        val pm = c.packageManager
        val probe = Intent(if (many) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).setType(if (images) "image/jpeg" else "application/pdf")
        val all = runCatching { if (Build.VERSION.SDK_INT >= 33) pm.queryIntentActivities(probe, PackageManager.ResolveInfoFlags.of(0)) else @Suppress("DEPRECATION") pm.queryIntentActivities(probe, 0) }.getOrDefault(emptyList())
        return targets.mapNotNull { t ->
            val r = t.pkgs.firstNotNullOfOrNull { p -> all.firstOrNull { it.activityInfo.packageName == p && t.want(it) } } ?: return@mapNotNull null
            Found(t, if (t.chooser) null else ComponentName(r.activityInfo.packageName, r.activityInfo.name), icon(r.loadIcon(pm)))
        }
    }

    private fun icon(d: android.graphics.drawable.Drawable?): ImageBitmap? = runCatching {
        d ?: return null; val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 120, 120); d.draw(ACanvas(b)); b.asImageBitmap()
    }.getOrNull()

    /** ينفّذ اختيار المستخدم: يجهز الملفات وبعدين يحفظ أو يبعت. */
    fun act(c: Context, ds: List<Doc>, what: String, comp: ComponentName?, tree: Uri? = null) {
        if (busy != null) return; busy = what
        val images = Prefs.images; val title = Engine.groupTitle(ds)
        Engine.scope.launchSafe({ busy = null }) {
            val files = Engine.export(ds, images)
            when (what) {
                "save" -> { if (tree != null) Engine.saveFilesTo(tree, files) else Engine.saveFiles(files); close()
                    Nav.say(when { tree != null -> "انحفظ في المجلد اللي اخترته"; images -> "انحفظت ${files.size} ${if (files.size == 1) "صورة" else "صور"} في التنزيلات، مجلد «ناسخ»"; else -> "انحفظ في التنزيلات، مجلد «ناسخ»" }) }
                "more", "wa2" -> { close(); c.startActivity(Intent.createChooser(Engine.sendIntent(files, title), if (what == "wa2") "اختار واتساب الثاني" else title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                else -> { close(); val i = Engine.sendIntent(files, title); i.component = comp; runCatching { c.startActivity(i) }.onFailure { c.startActivity(Intent.createChooser(Engine.sendIntent(files, title), title)) } }
            }
        }
    }
}

/** نافذة الحفظ والإرسال: PDF ولا صور، وبعدها الوجهة. */
@Composable fun ShareSheet() {
    val ds = Share.docs; val c = LocalContext.current
    var keep by remember { mutableStateOf<List<Doc>>(emptyList()) }; if (ds != null) keep = ds
    val n = keep.sumOf { it.pages.size }; val many = keep.size > 1
    val found = remember(keep, Prefs.images) { Share.resolve(c, Prefs.images, Prefs.images && n > 1) }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u: Uri? -> if (u != null && keep.isNotEmpty()) Share.act(c, keep, "save", null, u) }
    Shade(ds != null, { if (Share.busy == null) Share.close() }) {
        Text(if (many) "احفظ ولا أرسل ${pagesOf(keep.size)} في ملف واحد" else "احفظ ولا أرسل «${keep.firstOrNull()?.shownTitle ?: ""}»", fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 27.sp)
        Row(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(Raised.copy(alpha = .7f)).padding(4.dp)) {
            listOf(false to (if (many) "PDF واحد" else "PDF"), true to "صور ($n)").forEach { (img, t) ->
                val on = Prefs.images == img
                Box(Modifier.weight(1f).fillMaxHeight().press { Prefs.images = img }.clip(RoundedCornerShape(12.dp)).background(if (on) Paper else Color.Transparent).semantics { contentDescription = if (img) "صور" else "PDF" }, Alignment.Center) {
                    Text(t, color = if (on) Night else Paper, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
        if (many && !Prefs.images) Text("كل مستند يبدأ من صفحة جديدة، وعنوانه يطلع في فهرس الملف", color = Mist, fontSize = 13.sp, lineHeight = 19.sp)
        val tiles = buildList<@Composable () -> Unit> {
            add { Tile("حفظ في التلفون", null, Icons.Rounded.Download, Beam, Night, Share.busy == "save") { if (Build.VERSION.SDK_INT >= 29) Share.act(c, keep, "save", null) else tree.launch(null) } }
            found.forEach { f -> add { Tile(f.t.label, f.icon, null, Color(f.t.color), Color.White, Share.busy == f.t.id, badge = if (f.t.id == "wa2") "2" else null) { Share.act(c, keep, f.t.id, f.comp) } } }
            add { Tile("المزيد", null, Icons.Rounded.MoreHoriz, Raised, Paper, Share.busy == "more") { Share.act(c, keep, "more", null) } }
        }
        tiles.chunked(4).forEach { row -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { row.forEach { Box(Modifier.weight(1f)) { it() } }; repeat(4 - row.size) { Spacer(Modifier.weight(1f)) } } }
        if (Build.VERSION.SDK_INT >= 29) Text("احفظ في مجلد تختاره", Modifier.press(Share.busy == null) { tree.launch(null) }.padding(vertical = 6.dp), color = Beam, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable private fun Tile(label: String, icon: ImageBitmap?, vec: ImageVector?, bg: Color, fg: Color, busy: Boolean, badge: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().press(!busy, onClick).semantics { contentDescription = label }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(Raised).then(if (busy) Modifier.sweep() else Modifier), Alignment.Center) {
            if (icon != null) Image(icon, null, Modifier.size(46.dp))
            else Box(Modifier.size(46.dp).clip(CircleShape).background(bg), Alignment.Center) { if (vec != null) Icon(vec, null, Modifier.size(26.dp), tint = fg) }
            if (badge != null) Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(20.dp).clip(CircleShape).background(Color(0xFFFFAA28)), Alignment.Center) { Text(badge, color = Night, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
        Text(label, Modifier.padding(top = 6.dp), fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}
