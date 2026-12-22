package ly.emad.sadainstaller

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.security.MessageDigest

/**
 * مثبّت صدى: يثبّت صدى المرفق بجلسة PackageInstaller الرسمية، ولو رفض النظام
 * يعرض رمز الرفض ورسالته كما هي، مع تقرير عن حالة الجوال. لا يتجاوز أي حماية.
 */
class InstallActivity : Activity() {

    private val pkg = "ly.emad.sada"
    private val asset = "sada.apk"
    private val expectedSha = "5BCD7E881FE1078708B8923C8AB18A27EC7B81578D7E13AD93498A5590895C67"
    private val action = "ly.emad.sadainstaller.STATUS"

    private lateinit var status: TextView
    private lateinit var install: TextView
    private lateinit var open: TextView
    private lateinit var report: TextView
    private lateinit var bar: ProgressBar
    private var lastResult = ""

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            safe { onStatus(i) }
        }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        try {
            setContentView(R.layout.activity_install)
            status = findViewById(R.id.status)
            install = findViewById(R.id.install)
            open = findViewById(R.id.open)
            report = findViewById(R.id.report)
            bar = findViewById(R.id.bar)
            install.setOnClickListener { safe { start() } }
            open.setOnClickListener { safe { openSada() } }
            findViewById<View>(R.id.copy).setOnClickListener { safe { copyReport() } }
            if (Build.VERSION.SDK_INT >= 33)
                registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
            else
                @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(receiver, IntentFilter(action))
            refresh()
        } catch (t: Throwable) { showError(t) }
    }

    override fun onResume() { super.onResume(); safe { refresh() } }
    override fun onDestroy() { super.onDestroy(); runCatching { unregisterReceiver(receiver) } }

    private inline fun safe(block: () -> Unit) { try { block() } catch (t: Throwable) { showError(t) } }

    private fun showError(t: Throwable) {
        val sw = StringWriter(); t.printStackTrace(PrintWriter(sw))
        lastResult = "EXCEPTION: $sw"
        runCatching {
            status.text = "صار خطأ داخل المثبّت، التفاصيل في التقرير تحت."
            report.text = diag()
        }
    }

    // ---------- حالة الجوال ----------

    private fun shaOf(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }

    private fun signerSha(info: PackageInfo?): String {
        if (info == null) return "-"
        return runCatching {
            val s = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners
                    else @Suppress("DEPRECATION") info.signatures
            s?.joinToString(",") { shaOf(it.toByteArray()).take(16) } ?: "-"
        }.getOrDefault("?")
    }

    private fun sigFlags(): Int = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun lookup(flags: Long): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= 33)
            packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags))
        else packageManager.getPackageInfo(pkg, flags.toInt())
    }.getOrNull()

    private fun installedHere(): PackageInfo? {
        val p = lookup(sigFlags().toLong()) ?: return null
        val ai = p.applicationInfo ?: return p
        return if (ai.flags and ApplicationInfo.FLAG_INSTALLED != 0) p else null
    }

    private fun versionOf(p: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()

    private fun bundled(): File {
        val f = File(cacheDir, "sada.apk")
        assets.open(asset).use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    private fun fileSha(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun diag(): String {
        val sb = StringBuilder()
        sb.append("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})\n")
        sb.append("Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT} / ${Build.DISPLAY}\n")
        sb.append("ABIs: ${Build.SUPPORTED_ABIS.joinToString(",")}\n")
        runCatching {
            val st = StatFs(Environment.getDataDirectory().path)
            sb.append("Free storage: ${st.availableBytes / 1048576} MB\n")
        }
        sb.append("Install permission: ${if (Build.VERSION.SDK_INT >= 26) packageManager.canRequestPackageInstalls() else true}\n")
        val here = installedHere()
        sb.append("Sada (this user): ${here?.let { "installed v" + it.versionName + " (" + versionOf(it) + ") sig " + signerSha(it) } ?: "not installed"}\n")
        // MATCH_UNINSTALLED_PACKAGES يكشف صدى لو موجود لمستخدم ثاني (المجلد الآمن، تطبيقات مزدوجة)
        val any = lookup(sigFlags().toLong() or PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong())
        if (any != null && here == null)
            sb.append("Sada (other user/leftover): v${any.versionName} (${versionOf(any)}) sig ${signerSha(any)}\n")
        if (Build.VERSION.SDK_INT >= 35) {
            val arch = lookup(sigFlags().toLong() or (1L shl 32))
            if (arch != null && here == null) sb.append("Sada (archived): v${arch.versionName} (${versionOf(arch)})\n")
        }
        runCatching {
            val f = bundled()
            val info = packageManager.getPackageArchiveInfo(f.absolutePath, sigFlags())
            sb.append("Bundled: ${info?.packageName} v${info?.versionName} (${info?.let { versionOf(it) }}) ${f.length()} B\n")
            sb.append("Bundled sha256: ${fileSha(f).take(16)}… sig ${signerSha(info)}\n")
        }.onFailure { sb.append("Bundled: read error ${it.message}\n") }
        runCatching {
            val sessions = packageManager.packageInstaller.allSessions.filter { it.appPackageName == pkg }
            if (sessions.isNotEmpty()) sb.append("Pending sessions for Sada: ${sessions.size}\n")
        }
        if (lastResult.isNotEmpty()) sb.append("\nLast result:\n$lastResult\n")
        return sb.toString()
    }

    private fun refresh() {
        val here = installedHere()
        if (here != null) {
            status.text = "صدى مثبّت على جوالك ✓ (نسخة ${here.versionName})"
            install.text = "إعادة التثبيت"
            open.visibility = View.VISIBLE
        } else if (lastResult.isEmpty()) {
            status.text = "اضغط الزر وأكّد التثبيت في الشاشة اللي تطلع."
            install.text = "ثبّت صدى الآن"
            open.visibility = View.GONE
        }
        report.text = diag()
    }

    private fun setBusy(b: Boolean) {
        bar.visibility = if (b) View.VISIBLE else View.GONE
        install.isEnabled = !b
        install.alpha = if (b) 0.5f else 1f
    }

    // ---------- التثبيت ----------

    private fun start() {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            status.text = "فعّل «السماح من هذا المصدر» لمثبّت صدى، وارجع اضغط الزر مرة ثانية."
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) }
            return
        }
        setBusy(true)
        lastResult = ""
        status.text = "نجهّزوا ملف صدى…"
        val apk = runCatching { bundled() }.getOrElse {
            setBusy(false); status.text = "ما قدرتش نقرا ملف صدى المرفق."; return
        }
        val info = packageManager.getPackageArchiveInfo(apk.absolutePath, sigFlags())
        if (info == null) {
            setBusy(false); lastResult = "getPackageArchiveInfo returned null (parse failed)"
            status.text = "النظام ما قدرش يقرا ملف صدى نفسه.\nهذا هو السبب، وصورة التقرير تحت تكفيني."
            report.text = diag(); return
        }
        if (info.packageName != pkg || !signerSha(info).contains(expectedSha.take(16))) {
            setBusy(false); status.text = "توقيع الملف مش مطابق، وقّفت التثبيت."; return
        }
        status.text = "نثبّتوا…"
        runCatching { commit(apk) }.onFailure {
            setBusy(false)
            lastResult = "commit exception: ${it.javaClass.simpleName}: ${it.message}"
            status.text = "النظام رفض يبدأ التثبيت.\n${it.message}"
            report.text = diag()
        }
    }

    private fun commit(apk: File) {
        val pi = packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(pkg)
        params.setSize(apk.length())
        if (Build.VERSION.SDK_INT >= 33) params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
        val id = pi.createSession(params)
        pi.openSession(id).use { session ->
            session.openWrite("sada.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val sender = PendingIntent.getBroadcast(this, id, Intent(action).setPackage(packageName), flags).intentSender
            session.commit(sender)
        }
    }

    private fun statusName(s: Int): String = when (s) {
        PackageInstaller.STATUS_SUCCESS -> "SUCCESS"
        PackageInstaller.STATUS_FAILURE -> "FAILURE"
        PackageInstaller.STATUS_FAILURE_ABORTED -> "FAILURE_ABORTED"
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "FAILURE_BLOCKED"
        PackageInstaller.STATUS_FAILURE_CONFLICT -> "FAILURE_CONFLICT"
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "FAILURE_INCOMPATIBLE"
        PackageInstaller.STATUS_FAILURE_INVALID -> "FAILURE_INVALID"
        PackageInstaller.STATUS_FAILURE_STORAGE -> "FAILURE_STORAGE"
        8 -> "FAILURE_TIMEOUT"
        else -> "STATUS_$s"
    }

    private fun explain(s: Int, msg: String, other: String?): String {
        val m = msg.uppercase()
        return when {
            m.contains("UPDATE_INCOMPATIBLE") || m.contains("SIGNATURE") || m.contains("INCONSISTENT_CERTIFICATES") ->
                "في نسخة من صدى بتوقيع مختلف لسه موجودة في الجوال (ممكن في المجلد الآمن أو التطبيقات المزدوجة)."
            m.contains("VERSION_DOWNGRADE") -> "في نسخة أحدث من صدى لسه مسجّلة في الجوال."
            m.contains("CONFLICTING_PROVIDER") -> "تطبيق ثاني${other?.let { " ($it)" } ?: ""} ماسك نفس اسم مزوّد الملفات اللي يستعمله صدى."
            m.contains("DUPLICATE_PERMISSION") -> "تطبيق ثاني${other?.let { " ($it)" } ?: ""} معرّف نفس اسم الصلاحية اللي في صدى."
            m.contains("INSUFFICIENT_STORAGE") || s == PackageInstaller.STATUS_FAILURE_STORAGE -> "المساحة الفاضية في الجوال ما تكفيش."
            m.contains("NO_MATCHING_ABIS") -> "معالج الجوال ما يناسبش مكتبات صدى."
            m.contains("VERIFICATION") || s == PackageInstaller.STATUS_FAILURE_BLOCKED ->
                "حماية في الجوال منعت التثبيت${other?.let { " ($it)" } ?: ""}."
            s == PackageInstaller.STATUS_FAILURE_ABORTED -> "التثبيت انلغى من شاشة التأكيد."
            m.contains("PARSE") || m.contains("INVALID") -> "النظام شاف ملف صدى غير صالح."
            else -> "الرفض جاي من النظام، ورسالته الأصلية في التقرير."
        }
    }

    private fun onStatus(i: Intent) {
        val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MIN_VALUE)
        if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_INTENT)
            confirm?.let { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(it) }
            status.text = "أكّد التثبيت في الشاشة اللي طلعت."
            return
        }
        setBusy(false)
        val msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
        val legacy = i.getIntExtra("android.content.pm.extra.LEGACY_STATUS", 0)
        val other = i.getStringExtra(PackageInstaller.EXTRA_OTHER_PACKAGE_NAME)
        val storage = i.getStringExtra(PackageInstaller.EXTRA_STORAGE_PATH)
        lastResult = "status=${statusName(s)} ($s) legacy=$legacy\nmessage=$msg" +
            (other?.let { "\nother_package=$it" } ?: "") + (storage?.let { "\nstorage=$it" } ?: "")
        if (s == PackageInstaller.STATUS_SUCCESS) {
            status.text = "تم تثبيت صدى ✓\nافتحه وفعّل «الموصّل» من الإعداد."
            Toast.makeText(this, "تم تثبيت صدى ✓", Toast.LENGTH_SHORT).show()
            refresh()
        } else {
            status.text = "ما تثبّتش.\nالسبب: ${explain(s, msg, other)}\n\n$msg"
            install.text = "جرّب مرة ثانية"
            report.text = diag()
        }
    }

    private fun copyReport() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("sada-install-report", status.text.toString() + "\n\n" + report.text))
        Toast.makeText(this, "انتسخ التقرير", Toast.LENGTH_SHORT).show()
    }

    private fun openSada() {
        packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
            ?: Toast.makeText(this, "صدى مش مثبّت.", Toast.LENGTH_SHORT).show()
    }
}
