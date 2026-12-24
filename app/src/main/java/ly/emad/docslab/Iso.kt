package ly.emad.docslab

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/** قارئ PDF في عملية معزولة: ما عندها لا ملفات ولا صلاحيات ولا إنترنت. */
class Iso : Service() {
    private val b = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code < 1 || code > 6) return super.onTransact(code, data, reply, flags)
            val fd = if (data.readInt() == 1) ParcelFileDescriptor.CREATOR.createFromParcel(data) else null
            val r = try { when (code) {
                1 -> pdfbox(fd!!)
                2 -> system(fd!!)
                3 -> "uid=${Process.myUid()} isolated=${Process.isIsolated()} files=" + runCatching { File("/data/data/ly.emad.docslab/databases").list()?.size.toString() }.getOrElse { it.javaClass.simpleName } +
                    " net=" + runCatching { java.net.Socket("127.0.0.1", 80); "open" }.getOrElse { it.javaClass.simpleName + ":" + it.message }
                4 -> { Process.killProcess(Process.myPid()); "" }
                5 -> { while (true) Thread.sleep(50); "" }
                else -> "" } } catch (e: Throwable) { "ERR " + e.javaClass.simpleName + " " + e.message }
            val p = ParcelFileDescriptor.createPipe(); reply!!.writeNoException(); p[0].writeToParcel(reply, Parcelable.PARCELABLE_WRITE_RETURN_VALUE)
            Thread { ParcelFileDescriptor.AutoCloseOutputStream(p[1]).use { it.write(r.toByteArray()) } }.start(); return true
        }
    }
    override fun onBind(i: Intent?): IBinder = b
    private fun pdfbox(fd: ParcelFileDescriptor): String {
        if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(applicationContext)
        return ParcelFileDescriptor.AutoCloseInputStream(fd).use { s -> PDDocument.load(s, MemoryUsageSetting.setupMainMemoryOnly(64L shl 20)).use { d -> require(d.numberOfPages <= 500) { "pages" }; PDFTextStripper().apply { sortByPosition = true }.getText(d) } }
    }
    private fun system(fd: ParcelFileDescriptor): String = PdfRenderer(fd).use { r ->
        val sb = StringBuilder("pages=${r.pageCount}\n")
        for (i in 0 until r.pageCount) r.openPage(i).use { p ->
            if (i == 0) { val bm = Bitmap.createBitmap(200, 280, Bitmap.Config.ARGB_8888); bm.eraseColor(-1); p.render(bm, null, null, 1); var dark = 0; for (y in 0 until 280 step 2) for (x in 0 until 200 step 2) if (bm.getPixel(x, y) and 0xFF < 128) dark++; sb.append("dark=$dark\n") }
            if (Build.VERSION.SDK_INT >= 35) sb.append(p.textContents.joinToString("\n") { it.text }).append('\n')
        }
        sb.toString() }
}
