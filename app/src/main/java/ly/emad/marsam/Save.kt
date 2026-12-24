package ly.emad.marsam

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.min

object Save {
    const val ALBUM = "مرسم"
    fun name(c: Context, u: Uri): String = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: "صورة"
    /** The picked picture is copied in as it is, byte for byte. */
    fun take(c: Context, u: Uri): File { val d = File(c.cacheDir, "in").apply { mkdirs() }; d.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }?.forEach { it.delete() }; val f = File(d, "s${System.nanoTime()}")
        try { (c.contentResolver.openInputStream(u) ?: throw Say("تعذّر فتح الصورة")).use { i -> f.outputStream().use { i.copyTo(it, 1 shl 18) } } } catch (e: Say) { throw e } catch (e: Exception) { throw Say("تعذّر فتح الصورة، قد تكون محذوفة أو غير متاحة من غير اتصال") }; if (f.length() == 0L) throw Say("الملف فارغ"); return f }
    /** Camera, date and place notes go with the picture; its size and direction are written fresh. */
    fun exif(from: File, to: File) { runCatching { val a = ExifInterface(from); val b = ExifInterface(to); for (t in listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT)) a.getAttribute(t)?.let { b.setAttribute(t, it) }; b.setAttribute(ExifInterface.TAG_ORIENTATION, "1"); b.saveAttributes() } }
    fun pdf(pages: List<Bitmap>, o: File) { val d = PdfDocument(); try { pages.forEachIndexed { i, b -> val wide = b.width > b.height; val W = if (wide) 842 else 595; val H = if (wide) 595 else 842; val p = d.startPage(PdfDocument.PageInfo.Builder(W, H, i + 1).create()); val k = min(W / b.width.toFloat(), H / b.height.toFloat()); val w = b.width * k; val h = b.height * k; p.canvas.drawBitmap(b, null, RectF((W - w) / 2, (H - h) / 2, (W + w) / 2, (H + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG)); d.finishPage(p) }; o.outputStream().use { d.writeTo(it) } } finally { d.close() } }
    fun mime(f: File) = when (f.extension.lowercase()) { "png" -> "image/png"; "pdf" -> "application/pdf"; "txt" -> "text/plain"; else -> "image/jpeg" }
    /** Into the gallery (pictures) or Documents (PDF). No storage permission is asked for. */
    fun keep(c: Context, f: File): Uri { val doc = f.extension == "pdf"; if (c.filesDir.usableSpace < f.length() * 2) throw Say("المساحة المتبقية في الهاتف لا تكفي للحفظ"); val base = if (doc) MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(MediaStore.MediaColumns.MIME_TYPE, mime(f)); put(MediaStore.MediaColumns.RELATIVE_PATH, (if (doc) Environment.DIRECTORY_DOCUMENTS else Environment.DIRECTORY_PICTURES) + "/" + ALBUM); put(MediaStore.MediaColumns.IS_PENDING, 1) }; val r = c.contentResolver; val u = r.insert(base, v) ?: throw Say("تعذّر الحفظ في الهاتف")
        try { r.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o, 1 shl 18) } }; r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); return u } catch (e: Exception) { runCatching { r.delete(u, null, null) }; throw Say("تعذّر الحفظ، تحقّق من المساحة المتبقية") } }
    fun share(c: Context, f: File) { val u = FileProvider.getUriForFile(c, c.packageName + ".files", f); c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime(f)).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", u) }, "مشاركة").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    fun words(c: Context, s: String) { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), "مشاركة").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    fun copy(c: Context, s: String) { (c.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText(ALBUM, s)) }
}
