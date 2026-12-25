package ly.emad.jalib

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** فقاعة عائمة فوق كل التطبيقات: تنسخ الرابط ثم تلمسها فيبدأ التحميل. */
class BubbleService : Service() {
    private var view: View? = null
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra("stop", false) == true) { stopSelf(); return START_NOT_STICKY }
        val n = Notification.Builder(this, App.CH_BUBBLE).setSmallIcon(R.drawable.ic_note).setColor(0xFF1A47A0.toInt())
            .setContentTitle("فقاعة جالب تعمل").setContentText("انسخ رابط فيديو ثم المس الفقاعة")
            .addAction(Notification.Action.Builder(null, "إيقاف الفقاعة",
                PendingIntent.getService(this, 3, Intent(this, BubbleService::class.java).putExtra("stop", true), PendingIntent.FLAG_IMMUTABLE)).build())
            .build()
        startForeground(9, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (view == null && android.provider.Settings.canDrawOverlays(this)) show()
        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show() {
        val wm = getSystemService(WindowManager::class.java)
        val d = resources.displayMetrics.density
        val size = (58 * d).toInt()
        val lp = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; x = resources.displayMetrics.widthPixels - size - (8 * d).toInt(); y = (resources.displayMetrics.heightPixels * 0.35f).toInt()
        }
        val box = FrameLayout(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF1A47A0.toInt()); setStroke((3 * d).toInt(), 0xFFFFFFFF.toInt()) }
            elevation = 8 * d
            contentDescription = "فقاعة جالب"
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_note) }, FrameLayout.LayoutParams((26 * d).toInt(), (26 * d).toInt(), Gravity.CENTER))
        }
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false; var downAt = 0L
        box.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY; moved = false; downAt = System.currentTimeMillis(); v.animate().scaleX(.88f).scaleY(.88f).setDuration(90).start() }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - tx; val dy = e.rawY - ty
                    if (abs(dx) > 12 * d || abs(dy) > 12 * d) moved = true
                    if (moved) { lp.x = sx + dx.toInt(); lp.y = sy + dy.toInt(); wm.updateViewLayout(v, lp) }
                }
                MotionEvent.ACTION_UP -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    val w = resources.displayMetrics.widthPixels
                    if (moved) { lp.x = if (lp.x + size / 2 < w / 2) (8 * d).toInt() else w - size - (8 * d).toInt(); wm.updateViewLayout(v, lp) }
                    else if (System.currentTimeMillis() - downAt > 700) { Toast.makeText(this, "تم إيقاف الفقاعة", Toast.LENGTH_SHORT).show(); Prefs.saveBubble(false); stopSelf() }
                    else startActivity(Intent(this, QuickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                }
            }
            true
        }
        wm.addView(box, lp); view = box
    }

    override fun onDestroy() {
        view?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }; view = null
        super.onDestroy()
    }

    companion object {
        fun start(c: Context) { runCatching { c.startForegroundService(Intent(c, BubbleService::class.java)) } }
        fun stop(c: Context) { c.stopService(Intent(c, BubbleService::class.java)) }
    }
}

/** نافذة صغيرة تطلع من الفقاعة: تقرأ الرابط المنسوخ وتعرض خيارين سريعين. */
class QuickActivity : ComponentActivity() {
    private var clip by mutableStateOf<String?>(null)
    private var asked = false

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContent { AppTheme { QuickSheet(clip, asked) { finish() } } }
    }

    // أندرويد يسمح بقراءة الحافظة فقط لما تكون النافذة في المقدمة
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !asked) {
            asked = true
            clip = readUrl(this) ?: ""
        }
    }
}

fun readUrl(c: Context): String? {
    val cm = c.getSystemService(ClipboardManager::class.java)
    val t = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(c)?.toString() }.getOrNull() ?: return null
    return findUrl(t)
}

fun findUrl(t: String): String? = findUrls(t).firstOrNull()

/** كل روابط الحافظة في سطر واحد (لصق كذا رابط مرة وحدة). */
fun readUrls(c: Context): String? {
    val cm = c.getSystemService(ClipboardManager::class.java)
    val t = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(c)?.toString() }.getOrNull() ?: return null
    return findUrls(t).takeIf { it.isNotEmpty() }?.joinToString(" ")
}

/** كل الروابط اللي في النص، بدون تكرار وبنفس الترتيب. */
fun findUrls(t: String): List<String> = Regex("""(https?://|file://)[^\s"'<>]+""").findAll(t).map { it.value.trimEnd('.', ',', ')', '»', '،') }.distinct().toList()

@Composable
private fun QuickSheet(clip: String?, asked: Boolean, close: () -> Unit) {
    val c = androidx.compose.ui.platform.LocalContext.current
    var info by remember { mutableStateOf<Info?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(clip) {
        if (!clip.isNullOrBlank()) {
            info = null; err = null
            runCatching { withContext(Dispatchers.IO) { Engine.info(c, clip) } }.onSuccess { info = it }.onFailure { err = Engine.friendly(it.message) }
        }
    }
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { close() }, contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().padding(12.dp).navigationBarsPadding().clip(RoundedCornerShape(26.dp)).background(Snow)
            .clickable(remember { MutableInteractionSource() }, null) {}.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("جالب", color = Royal, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Rounded.Close, "إغلاق", Modifier.size(26.dp).clickable { close() }, tint = Muted)
            }
            AnimatedContent(Triple(clip, info, err), label = "quick") { (u, inf, e) ->
                when {
                    u == null -> Box(Modifier.fillMaxWidth().height(60.dp))
                    u.isBlank() -> Text("لا يوجد رابط منسوخ. انسخ رابط الفيديو أولاً ثم المس الفقاعة.", color = Ink)
                    e != null -> Text(e, color = Danger)
                    inf == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = Royal, strokeWidth = 2.5.dp); Text("جارٍ جلب المعلومات…", color = Muted)
                    }
                    else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SiteBadge(inf.site)
                            Text(inf.title, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        }
                        if (inf.playlist) Text(if (inf.entries.any { it.image }) "منشور يضم ${inf.entries.size}: ${inf.entries.count { it.image }} صور و${inf.entries.count { !it.image }} فيديو" else "قائمة تضم ${inf.entries.size} مقطع", color = Muted)
                        if (inf.image) BigButton("تحميل الصورة", Icons.Rounded.Image, Modifier.fillMaxWidth()) { enqueue(c, inf, Kind.IMAGE); close() }
                        else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BigButton("فيديو", Icons.Rounded.Movie, Modifier.weight(1f)) { enqueue(c, inf, Kind.VIDEO); close() }
                            BigButton(if (Prefs.audioFmt == "mp3") "صوت MP3" else "صوت M4A", Icons.Rounded.MusicNote, Modifier.weight(1f), primary = false) { enqueue(c, inf, Kind.AUDIO); close() }
                        }
                    }
                }
            }
        }
    }
}

fun enqueue(c: Context, inf: Info, kind: Kind, height: Int = 0, from: Int? = null, to: Int? = null, afmt: String = Prefs.audioFmt, subs: Boolean = Prefs.subs,
            pick: Set<Int>? = null, size: Long = 0) {
    if (inf.image) {
        Queue.add(c, Job(url = inf.url, title = inf.title, thumb = inf.thumb, site = inf.site, kind = Kind.IMAGE, imageUrl = inf.imageUrl))
        Toast.makeText(c, "بدأ تحميل الصورة", Toast.LENGTH_SHORT).show()
    } else if (inf.playlist) {
        val chosen = inf.entries.filterIndexed { i, _ -> pick == null || i in pick }
        // الطابور يمشي من الأقدم: نحطوهم بالعكس باش يتحملوا بنفس ترتيب القائمة
        Queue.addAll(c, chosen.map { e ->
            when {
                e.image -> Job(url = e.url, title = e.title, thumb = e.thumb, site = inf.site, kind = Kind.IMAGE, item = e.index, imageUrl = e.imageUrl)
                else -> Job(url = e.url, title = e.title, thumb = e.thumb, site = inf.site, kind = kind, height = height, audioFmt = afmt, subs = subs, item = e.index,
                    imageUrl = e.imageUrl.takeIf { inf.site == "snapchat" })   // لقطة سناب: ملفها المباشر
            }
        }.reversed())
        Toast.makeText(c, "أُضيف ${chosen.size} إلى الطابور", Toast.LENGTH_SHORT).show()
    } else {
        Queue.add(c, Job(url = inf.url, title = inf.title, thumb = inf.thumb, site = inf.site, kind = kind, height = height, audioFmt = afmt,
            pref = inf.qualities.firstOrNull { it.height == height }?.compat ?: true,
            subs = subs && inf.hasSubs && kind == Kind.VIDEO, from = from, to = to, duration = inf.duration, size = size,
            imageUrl = inf.imageUrl.takeIf { inf.site == "snapchat" }))
        Toast.makeText(c, "بدأ التحميل", Toast.LENGTH_SHORT).show()
    }
}

/** كذا رابط ملصوقين مع بعض: كلهم للطابور بنفس الترتيب، والعنوان يتعرف وقت التحميل. */
fun enqueueMany(c: Context, links: List<String>, kind: Kind) {
    val jobs = links.map { u ->
        val host = runCatching { android.net.Uri.parse(u).host?.removePrefix("www.") }.getOrNull() ?: "رابط"
        Job(url = u, title = host, site = Engine.siteOf("", u), kind = kind, height = if (kind == Kind.VIDEO) 1080 else 0, audioFmt = Prefs.audioFmt, autoTitle = true)
    }
    Queue.addAll(c, jobs.reversed())
    Toast.makeText(c, "أُضيفت ${jobs.size} روابط إلى الطابور", Toast.LENGTH_SHORT).show()
}
