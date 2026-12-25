package ly.emad.mothabbit

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import ly.emad.mothabbit.Look.dp
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/** What is known about the file he picked and about the same app on the phone. */
class Facts(val file: File, val from: String, val size: Long, val sha: String, val info: PackageInfo?, val name: String, val sign: String, var here: PackageInfo?, var hereSign: String, val abi: String, val hurt: String) {
    val code get() = info?.longVersionCode ?: 0; val hereCode get() = here?.longVersionCode ?: 0
    val same get() = here == null || sign == hereSign
}

/** Puts an app file on the phone through the phone's own installer, and if it is refused says why, in the phone's words and in plain ones. It goes round nothing. */
class Main : Activity() {
    private val work = Executors.newSingleThreadExecutor(); private val ui = Handler(Looper.getMainLooper()); private lateinit var root: LinearLayout
    var facts: Facts? = null; private set; private var busy = ""; private var wants = false; private var broken = ""
    var said: Why.Say? = null; private set; var line = ""; private set; var done = false; private set

    override fun onCreate(b: Bundle?) { super.onCreate(b); live = this; Look.init(this); window.setDecorFitsSystemWindows(false); window.statusBarColor = 0; window.navigationBarColor = 0
        root = Look.col(this).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL; setBackgroundColor(Look.NIGHT); setOnApplyWindowInsetsListener { v, i -> val s = i.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()); v.setPadding(dp(16) + s.left, s.top + dp(12), dp(16) + s.right, s.bottom + dp(12)); i } }
        setContentView(root); draw(); if (b == null) take(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }
    override fun onDestroy() { if (live === this) live = null; work.shutdown(); super.onDestroy() }
    override fun onResume() { super.onResume(); if (wants && packageManager.canRequestPackageInstalls()) { wants = false; install() } }
    @Suppress("DEPRECATION") private fun take(i: Intent?) { val u = if (i?.action == Intent.ACTION_VIEW) i.data else if (i?.action == Intent.ACTION_SEND) i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri else null; if (u != null) read(u) }
    private fun pick() { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/vnd.android.package-archive", "application/octet-stream", "application/zip")), 1) }
    @Deprecated("") override fun onActivityResult(q: Int, r: Int, d: Intent?) { super.onActivityResult(q, r, d); if (q == 1 && r == RESULT_OK) d?.data?.let { read(it) } }

    // ---- the file
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun sign(p: PackageInfo?) = runCatching { p!!.signingInfo!!.apkContentsSigners.map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.sorted().joinToString("+") }.getOrDefault("")
    /** Which parts of a damaged file are damaged: every part carries its own check number. Also the longest empty stretch, the mark of a download that left a hole. */
    private fun hurt(f: File) = runCatching { val bad = ArrayList<String>(); java.util.zip.ZipFile(f).use { z -> val b = ByteArray(1 shl 16); for (e in z.entries()) runCatching { val c = java.util.zip.CRC32(); z.getInputStream(e).use { i -> while (true) { val k = i.read(b); if (k < 0) break; c.update(b, 0, k) } }; check(c.value == e.crc) }.onFailure { bad += "${e.name} (${e.compressedSize} B)" } }
        var at = 0L; var run = 0L; var best = 0L; var where = 0L; f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; for (j in 0 until k) { if (b[j].toInt() == 0) { run++; if (run > best) { best = run; where = at - run + 1 } } else run = 0; at++ } } }
        "${bad.size} damaged parts${if (bad.isEmpty()) "" else ": " + bad.take(6).joinToString()}; longest empty stretch $best B at $where" }.getOrElse { "cannot be opened: ${it.message}" }
    private fun there(p: String) = runCatching { packageManager.getPackageInfo(p, PackageManager.GET_SIGNING_CERTIFICATES) }.getOrNull()
    private fun read(u: Uri) { busy = "يُفحص الملف…"; said = null; line = ""; done = false; broken = ""; facts = null; draw(); work.execute {
        val r = runCatching { val f = File(cacheDir, "pick.apk"); val md = MessageDigest.getInstance("SHA-256"); var n = 0L
            contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { o -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; o.write(b, 0, k); md.update(b, 0, k); n += k } } }
            val name = runCatching { contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: u.lastPathSegment ?: "?"
            val p = packageManager.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNING_CERTIFICATES); p?.applicationInfo?.let { it.sourceDir = f.path; it.publicSourceDir = f.path }
            val here = p?.let { there(it.packageName) }
            val abi = runCatching { java.util.zip.ZipFile(f).use { z -> z.entries().asSequence().map { it.name }.filter { it.startsWith("lib/") }.map { it.split("/")[1] }.toSet().joinToString(",") } }.getOrDefault("?")
            val hurt = if (p == null) hurt(f) else ""
            Facts(f, name, n, hex(md.digest()), p, p?.applicationInfo?.loadLabel(packageManager)?.toString() ?: name, sign(p), here, sign(here), abi, hurt) }
        ui.post { busy = ""; r.onSuccess { facts = it }.onFailure { broken = "${it.javaClass.simpleName}: ${it.message}" }; draw() } } }

    // ---- the phone's installer
    private fun install() { val f = facts ?: return; if (!packageManager.canRequestPackageInstalls()) { wants = true; startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))); return }
        busy = "يُسلَّم الملف إلى الهاتف…"; said = null; line = ""; done = false; draw(); work.execute { val r = runCatching { val pi = packageManager.packageInstaller; pi.mySessions.forEach { runCatching { pi.abandonSession(it.sessionId) } }
            val s = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL); s.setSize(f.size); f.info?.let { s.setAppPackageName(it.packageName) }; if (Build.VERSION.SDK_INT >= 33) s.setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
            val id = pi.createSession(s); pi.openSession(id).use { w -> w.openWrite("base.apk", 0, f.size).use { o -> f.file.inputStream().use { it.copyTo(o) }; w.fsync(o) }
                w.commit(PendingIntent.getBroadcast(this, id, Intent(this, Heard::class.java), if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_UPDATE_CURRENT).intentSender) } }
            ui.post { r.onFailure { heard(1, "${it.javaClass.simpleName}: ${it.message}", null, 0) } } } }
    fun asks(i: Intent) { busy = "أكّد التثبيت في الشاشة التي ظهرت."; draw(); runCatching { startActivity(i) }.onFailure { heard(1, "${it.javaClass.simpleName}: ${it.message}", null, 0) } }
    fun heard(s: Int, m: String, other: String?, legacy: Int) { busy = ""; done = s == PackageInstaller.STATUS_SUCCESS; facts?.let { f -> f.info?.let { p -> f.here = there(p.packageName); f.hereSign = sign(f.here) } }; line = "${Why.name(s)} $legacy ${m.trim()}".trim(); said = if (done) null else Why.of(s, m, other); draw() }

    private fun mb(n: Long) = "%.1f".format(java.util.Locale.US, n / 1048576f) + " MB"
    private fun free() = runCatching { StatFs(Environment.getDataDirectory().path).availableBytes }.getOrDefault(0)
    fun report(): String { val f = facts; return buildString { append("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.DISPLAY}\nSecurity patch: ${Build.VERSION.SECURITY_PATCH}\nABIs: ${Build.SUPPORTED_ABIS.joinToString(",")}\nFree: ${mb(free())}\n")
        if (broken.isNotEmpty()) append("Read error: $broken\n")
        if (f != null) { append("File: ${f.from}, ${f.size} B\nsha256: ${f.sha}\nApp: ${f.info?.packageName ?: "cannot be parsed"} ${f.info?.versionName ?: ""} (${f.code}), libs ${f.abi}\nSigner: ${f.sign.take(32)}\n"); if (f.hurt.isNotEmpty()) append("Damage: ${f.hurt}\n"); append(if (f.info == null) "On the phone: unknown, the file does not say which app it is\n" else if (f.here == null) "On the phone: none\n" else "On the phone: ${f.here!!.versionName} (${f.hereCode}), signer ${f.hereSign.take(32)}\n") }
        if (line.isNotEmpty()) append("Answer: $line\n") } }
    private fun copy() { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("report", report())); if (Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(this, "نُسخ التقرير", android.widget.Toast.LENGTH_SHORT).show() }

    // ---- the page: what is known on top, what can be pressed below
    private fun card(edge: Int, make: LinearLayout.() -> Unit) = Look.col(this).apply { background = Look.round(Look.CARD, dp(24f), edge, dp(1)); setPadding(dp(18), dp(15), dp(18), dp(15)); make() }
    private fun LinearLayout.fact(k: String, v: String, bad: Boolean = false) { addView(Look.row(context).apply { minimumHeight = dp(34); addView(Look.text(context, k, 14f, Look.reg, Look.MUTED).one(), Look.lp(Look.WRAP, Look.WRAP)); addView(Look.text(context, v, 14.5f, Look.med, if (bad) Look.CORAL else Look.PEARL).one().apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_END }, Look.lp(0, Look.WRAP, 1f).apply { marginStart = dp(12) }) }, Look.lp(Look.FULL, Look.WRAP)) }
    private fun draw() { if (isDestroyed) return; root.removeAllViews(); val f = facts; val s = said; val good = done; val parse = f != null && f.info == null
        val (h, t, x) = when { busy.isNotEmpty() -> Triple("لحظة", busy, ""); good -> Triple("تم التثبيت", "أصبح «${f?.name}» على الهاتف بالنسخة ${f?.info?.versionName}.", ""); s != null -> Triple(s.head, s.what, s.fix)
            broken.isNotEmpty() -> Triple("تعذّرت قراءة الملف", "لم يسمح الهاتف بقراءة هذا الملف.", "اختره من مجلد التنزيلات في «ملفاتي»."); parse -> Triple("الملف غير سليم", "تغيّر محتوى الملف أو نقص أثناء التنزيل، ولو كان حجمه صحيحًا.", "احذفه ونزّله من جديد.")
            f != null && !f.same -> Triple("توقيع مختلف", "المثبَّت على الهاتف موقَّع بمفتاح آخر، وسيرفض الهاتف هذا الملف.", "احذف النسخة المثبَّتة أولًا."); f != null && f.here != null && f.code < f.hereCode -> Triple("النسخة أقدم", "على الهاتف نسخة أحدث (${f.here!!.versionName}).", "نزّل أحدث نسخة.")
            f != null -> Triple("الملف سليم", "اضغط «تثبيت». إن رفضه الهاتف فسيظهر السبب هنا.", ""); else -> Triple("لماذا يرفض الهاتف التطبيق؟", "اختر ملف التطبيق من مجلد التنزيلات، وسيُثبَّت أو يظهر سبب الرفض كما يكتبه الهاتف.", "") }
        val wrong = s != null || broken.isNotEmpty() || parse || (f != null && !good && (!f.same || f.here != null && f.code < f.hereCode)); val tint = if (wrong) Look.CORAL else if (good) Look.AQUA else Look.EMBER
        root.addView(card(tint and 0x66FFFFFF) { addView(Look.row(context).apply { if (busy.isNotEmpty()) addView(ProgressBar(context), Look.lp(dp(26), dp(26))) else addView(Look.icon(context, if (wrong) R.drawable.i_warn else if (good || f != null) R.drawable.i_check else R.drawable.i_save, tint), Look.lp(dp(26), dp(26))); addView(Look.text(context, h, 20f, Look.bold, Look.PEARL), Look.lp(0, Look.WRAP, 1f).apply { marginStart = dp(10) }) })
            addView(Look.text(context, t, 15f, Look.reg, Look.PEARL).apply { setLineSpacing(0f, 1.3f) }, Look.lp(Look.FULL, Look.WRAP, 0f, 0, dp(8))); if (x.isNotEmpty()) addView(Look.text(context, x, 15f, Look.med, Look.EMBER).apply { setLineSpacing(0f, 1.3f) }, Look.lp(Look.FULL, Look.WRAP, 0f, 0, dp(6)))
            if (line.isNotEmpty() && !good) addView(Look.text(context, line, 12f, Look.reg, Look.MUTED).apply { textDirection = View.TEXT_DIRECTION_LTR; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; layoutDirection = View.LAYOUT_DIRECTION_LTR; maxLines = 6; ellipsize = android.text.TextUtils.TruncateAt.END; background = Look.round(Look.NIGHT, dp(12f)); setPadding(dp(12), dp(9), dp(12), dp(9)); contentDescription = "answer: $line" }, Look.lp(Look.FULL, Look.WRAP, 0f, 0, dp(11))) }, Look.lp(Look.FULL, Look.WRAP))
        if (f != null) root.addView(card(Look.HAIR) { fact("التطبيق", f.name); fact("نسخة الملف", f.info?.versionName ?: "غير معروفة", parse); fact("المثبَّتة الآن", if (parse) "غير معروفة" else f.here?.versionName ?: "لا توجد", !good && f.here != null && f.code < f.hereCode); fact("التوقيع", if (parse) "لا يُقرأ" else if (f.here == null) "لا توجد نسخة للمقارنة" else if (f.same) "مطابق" else "مختلف", !f.same); fact("حجم الملف", "\u2066" + mb(f.size) + "\u2069"); fact("المساحة الفارغة", "\u2066" + mb(free()) + "\u2069", free() < f.size * 3) }, Look.lp(Look.FULL, Look.WRAP, 0f, 0, dp(12)))
        root.addView(View(this), Look.lp(1, 0, 1f)); val idle = busy.isEmpty()
        if (f != null || broken.isNotEmpty()) root.addView(Look.row(this).apply { addView(Look.button(context, "نسخ التقرير", R.drawable.i_copy, if (s != null) 2 else 0) { copy() }, Look.lp(0, dp(54), 1f)); addView(Look.button(context, "ملف آخر", R.drawable.i_save, 0) { if (idle) pick() }, Look.lp(0, dp(54), 1f).apply { marginStart = dp(10) }) }, Look.lp(Look.FULL, Look.WRAP, 0f, 0, dp(10)))
        val (l, i) = if (f == null) "اختيار ملف التطبيق" to R.drawable.i_save else if (good) "فتح التطبيق" to R.drawable.i_full else if (s != null) "إعادة المحاولة" to R.drawable.i_save else "تثبيت" to R.drawable.i_save
        root.addView(Look.button(this, l, i, if (s != null || !idle) 0 else 2) { if (!idle) Unit else if (f == null) pick() else if (good) packageManager.getLaunchIntentForPackage(f.info!!.packageName)?.let { startActivity(it) } else install() }, Look.lp(Look.FULL, dp(58), 0f, 0, dp(10))); root.requestApplyInsets() }
    companion object { @Volatile var live: Main? = null; private set }
}

/** The phone's answer about the file. */
class Heard : BroadcastReceiver() {
    @Suppress("DEPRECATION") override fun onReceive(c: Context, i: Intent) { val m = Main.live ?: return; val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, 1)
        if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) (i.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent)?.let { m.asks(it) }
        else m.heard(s, i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "", i.getStringExtra(PackageInstaller.EXTRA_OTHER_PACKAGE_NAME), i.getIntExtra("android.content.pm.extra.LEGACY_STATUS", 0)) }
}
