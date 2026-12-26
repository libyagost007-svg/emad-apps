package ly.emad.qabas.study

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.io.File
import java.io.FileOutputStream

/**
 * Tree — a plain third-party AccessibilityService used only for the capture study.
 * It watches a command file (cmd.txt, written by the instrumented test, which shares
 * this app's uid) and on each new token dumps the semantic node tree of every window
 * and tries AccessibilityService.takeScreenshot(). Evidence goes to the app's external
 * files dir with a "<label>.done" marker the test waits on. It changes nothing on
 * screen and disables no protection: it reads the same channel TalkBack reads.
 */
class Tree : AccessibilityService() {

    private val TAG = "TREE"
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var lastToken = -1L
    private lateinit var out: File

    override fun onServiceConnected() {
        out = getExternalFilesDir(null) ?: filesDir
        val info = serviceInfo
        info.flags = info.flags or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        serviceInfo = info
        val t = HandlerThread("treepoll"); t.start(); thread = t
        val h = Handler(t.looper); handler = h
        h.post(poll)
        Log.i(TAG, "connected api=${Build.VERSION.SDK_INT} out=${out.absolutePath}")
        write("tree-up.txt", "connected api=${Build.VERSION.SDK_INT} out=${out.absolutePath}\n")
    }

    private val poll = object : Runnable {
        override fun run() {
            try {
                File(out, "tree-alive.txt").writeText(System.currentTimeMillis().toString())
                val cmd = File(out, "cmd.txt")
                if (cmd.exists()) {
                    val raw = cmd.readText().trim()
                    val parts = raw.split(" ", limit = 2)
                    val token = parts.getOrNull(0)?.toLongOrNull() ?: -1L
                    val label = parts.getOrNull(1) ?: "x"
                    if (token >= 0 && token != lastToken) {
                        Log.i(TAG, "cmd token=$token label=$label (was $lastToken)")
                        lastToken = token
                        try { probe(label) } catch (e: Throwable) { Log.e(TAG, "probe threw", e); write("$label.done", "err $e\n") }
                    }
                }
            } catch (e: Throwable) { Log.e(TAG, "poll threw", e) }
            handler?.postDelayed(this, 300)
        }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { thread?.quitSafely(); super.onDestroy() }

    private val api get() = Build.VERSION.SDK_INT

    private fun probe(label: String) {
        Log.i(TAG, "probe start $label")
        val tag = "$api-$label"
        val sb = StringBuilder()
        sb.append("# label=$label api=$api\n")

        val root = try { rootInActiveWindow } catch (e: Exception) { sb.append("rootInActiveWindow EX $e\n"); null }
        sb.append("activeRoot pkg=${root?.packageName} null=${root == null}\n")
        var textNodes = 0; var textChars = 0
        if (root != null) {
            val acc = StringBuilder(); val c = intArrayOf(0, 0)
            try { walk(root, 0, acc, c) } catch (e: Throwable) { sb.append("walk EX $e\n") }
            textNodes = c[0]; textChars = c[1]
            sb.append("activeWindow:\n").append(acc)
        }

        val wins = try { windows } catch (e: Exception) { sb.append("windows EX $e\n"); emptyList<AccessibilityWindowInfo>() }
        sb.append("windowCount=${wins.size}\n")
        for (w in wins) sb.append("window id=${w.id} type=${w.type} active=${w.isActive} pkg=${w.root?.packageName}\n")

        takeShot(tag, sb)

        write("$tag-nodes.txt", sb.toString())
        append("study.txt", "$tag textNodes=$textNodes textChars=$textChars rootNull=${root == null} windows=${wins.size}\n")
        write("$label.done", "ok $api textNodes=$textNodes\n")
        Log.i(TAG, "probe done $label textNodes=$textNodes")
    }

    private fun walk(n: AccessibilityNodeInfo, depth: Int, out: StringBuilder, count: IntArray) {
        val b = Rect(); n.getBoundsInScreen(b)
        val t = n.text?.toString()?.replace("\n", " ")
        val cd = n.contentDescription?.toString()?.replace("\n", " ")
        val sensitive = if (Build.VERSION.SDK_INT >= 34) {
            try { n.isAccessibilityDataSensitive.toString() } catch (_: Throwable) { "?" }
        } else "n/a"
        if (!t.isNullOrEmpty()) { count[0]++; count[1] += t.length }
        if (t != null || cd != null) {
            out.append("  ".repeat(depth)).append(n.className)
                .append(" text=«").append(t ?: "").append('»')
                .append(if (cd != null) " desc=«$cd»" else "")
                .append(" pw=").append(n.isPassword)
                .append(" vis=").append(n.isVisibleToUser)
                .append(" sens=").append(sensitive)
                .append(" b=").append(b.flattenToString()).append('\n')
        }
        for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, depth + 1, out, count) }
    }

    private fun takeShot(tag: String, sb: StringBuilder) {
        val latch = java.util.concurrent.CountDownLatch(1)
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(res: ScreenshotResult) {
                    try {
                        val hb = res.hardwareBuffer
                        val bmp = Bitmap.wrapHardwareBuffer(hb, res.colorSpace)
                        if (bmp == null) { sb.append("takeScreenshot: wrap=null\n"); hb.close(); return }
                        val soft = bmp.copy(Bitmap.Config.ARGB_8888, false)
                        hb.close(); bmp.recycle()
                        val black = blackRatio(soft)
                        sb.append("takeScreenshot OK ${soft.width}x${soft.height} black=${"%.3f".format(black)}\n")
                        saveImg("$tag-a11yshot.png", soft); soft.recycle()
                    } catch (e: Throwable) { sb.append("takeScreenshot onSuccess EX $e\n") }
                    finally { latch.countDown() }
                }
                override fun onFailure(err: Int) { sb.append("takeScreenshot FAIL code=$err\n"); latch.countDown() }
            })
            if (!latch.await(8, java.util.concurrent.TimeUnit.SECONDS)) sb.append("takeScreenshot: timeout\n")
        } catch (e: Throwable) { sb.append("takeScreenshot threw $e\n") }
    }

    private fun blackRatio(b: Bitmap): Double {
        var black = 0L; var total = 0L
        val sx = maxOf(1, b.width / 120); val sy = maxOf(1, b.height / 240)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val p = b.getPixel(x, y)
                if ((p shr 16 and 0xFF) < 16 && (p shr 8 and 0xFF) < 16 && (p and 0xFF) < 16) black++
                total++; x += sx
            }
            y += sy
        }
        return if (total == 0L) -1.0 else black.toDouble() / total
    }

    private fun write(name: String, s: String) { try { File(out, name).writeText(s) } catch (e: Exception) { Log.e(TAG, "write $name", e) } }
    private fun append(name: String, s: String) { try { FileOutputStream(File(out, name), true).use { it.write(s.toByteArray()) } } catch (_: Exception) {} }
    private fun saveImg(name: String, b: Bitmap) { try { FileOutputStream(File(out, name)).use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } } catch (_: Exception) {} }
}
