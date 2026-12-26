package ly.emad.qabas.study

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.io.File
import java.io.FileOutputStream

/**
 * Tree — a plain third-party AccessibilityService used only for the capture study.
 * On an "ly.emad.qabas.PROBE" broadcast it dumps the semantic node tree of every
 * window (text, content-description, class, bounds, password/sensitive flags) and
 * tries AccessibilityService.takeScreenshot(). It writes the evidence to the app's
 * external files dir and a "<label>.done" marker the instrumented test waits on.
 * It changes nothing on screen and disables no protection: it reads the same channel
 * TalkBack reads.
 */
class Tree : AccessibilityService() {

    private var recv: BroadcastReceiver? = null

    override fun onServiceConnected() {
        val info = serviceInfo
        info.flags = info.flags or
            AccessibilityServiceInfoFlags.RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfoFlags.REPORT_VIEW_IDS
        serviceInfo = info
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                probe(i?.getStringExtra("label") ?: "x")
            }
        }
        recv = r
        val f = IntentFilter("ly.emad.qabas.PROBE")
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, f, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(r, f)
        }
        write("tree-up.txt", "connected api=${Build.VERSION.SDK_INT}\n")
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        recv?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        super.onDestroy()
    }

    private val api get() = Build.VERSION.SDK_INT

    private fun probe(label: String) {
        val tag = "$api-$label"
        val sb = StringBuilder()
        sb.append("# label=$label api=$api\n")

        // 1) active-window node tree, as a third-party service sees it
        val root = try { rootInActiveWindow } catch (e: Exception) { sb.append("rootInActiveWindow EX $e\n"); null }
        sb.append("activeRoot pkg=${root?.packageName} null=${root == null}\n")
        var textNodes = 0
        var textChars = 0
        if (root != null) {
            val acc = StringBuilder()
            walk(root, 0, acc)
            textNodes = acc.lines().count { it.contains("text=") && !it.contains("text=«»") }
            sb.append("activeWindow:\n").append(acc)
        }

        // 2) every window the service can reach
        val wins = try { windows } catch (e: Exception) { sb.append("windows EX $e\n"); emptyList<AccessibilityWindowInfo>() }
        sb.append("windowCount=${wins.size}\n")
        for (w in wins) {
            val wr = w.root
            sb.append("window id=${w.id} type=${w.type} active=${w.isActive} focused=${w.isFocused} pkg=${wr?.packageName}\n")
        }

        // 3) pixels through the accessibility screenshot API
        takeShot(tag, sb)

        write("$tag-nodes.txt", sb.toString())
        // summary line for the results table
        append(
            "study.txt",
            "$tag textNodes=$textNodes textChars=$textChars rootNull=${root == null} windows=${wins.size}\n"
        )
        // the test waits on this
        write("$label.done", "ok $api\n")
    }

    private fun walk(n: AccessibilityNodeInfo, depth: Int, out: StringBuilder) {
        val b = Rect(); n.getBoundsInScreen(b)
        val t = n.text?.toString()?.replace("\n", " ")
        val cd = n.contentDescription?.toString()?.replace("\n", " ")
        val sensitive = if (Build.VERSION.SDK_INT >= 34) {
            try { n.isAccessibilityDataSensitive.toString() } catch (_: Throwable) { "?" }
        } else "n/a"
        if (t != null || cd != null) {
            out.append("  ".repeat(depth))
                .append(n.className)
                .append(" text=«").append(t ?: "").append('»')
                .append(if (cd != null) " desc=«$cd»" else "")
                .append(" pw=").append(n.isPassword)
                .append(" vis=").append(n.isVisibleToUser)
                .append(" sens=").append(sensitive)
                .append(" b=").append(b.flattenToString())
                .append('\n')
        }
        for (i in 0 until n.childCount) {
            n.getChild(i)?.let { walk(it, depth + 1, out) }
        }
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
                        saveImg("$tag-a11yshot.png", soft)
                        soft.recycle()
                    } catch (e: Throwable) {
                        sb.append("takeScreenshot onSuccess EX $e\n")
                    } finally { latch.countDown() }
                }
                override fun onFailure(err: Int) {
                    sb.append("takeScreenshot FAIL code=$err\n"); latch.countDown()
                }
            })
            if (!latch.await(8, java.util.concurrent.TimeUnit.SECONDS)) sb.append("takeScreenshot: timeout\n")
        } catch (e: Throwable) {
            sb.append("takeScreenshot threw $e\n")
        }
    }

    private fun blackRatio(b: Bitmap): Double {
        var black = 0L; var total = 0L
        val sx = maxOf(1, b.width / 120); val sy = maxOf(1, b.height / 240)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val p = b.getPixel(x, y)
                val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val bl = p and 0xFF
                if (r < 16 && g < 16 && bl < 16) black++
                total++; x += sx
            }
            y += sy
        }
        return if (total == 0L) -1.0 else black.toDouble() / total
    }

    private fun outDir(): File = getExternalFilesDir(null) ?: filesDir

    private fun write(name: String, s: String) {
        try { File(outDir(), name).writeText(s) } catch (_: Exception) {}
    }

    private fun append(name: String, s: String) {
        try { FileOutputStream(File(outDir(), name), true).use { it.write(s.toByteArray()) } } catch (_: Exception) {}
    }

    private fun saveImg(name: String, b: Bitmap) {
        try { FileOutputStream(File(outDir(), name)).use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } } catch (_: Exception) {}
    }
}

/** AccessibilityServiceInfo flag constants, named here to keep the call sites readable. */
private object AccessibilityServiceInfoFlags {
    const val RETRIEVE_INTERACTIVE_WINDOWS =
        android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
    const val REPORT_VIEW_IDS =
        android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
}
