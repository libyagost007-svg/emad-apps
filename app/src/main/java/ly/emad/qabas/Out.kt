package ly.emad.qabas

import android.content.*
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything that leaves the frozen screen, each only on its own press. */
object Out {
    fun words(c: Context, s: String): Boolean = runCatching { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("قَبَس", s)) }.isSuccess
    /** The dialler with the number in it. With direct calls on, the call itself; a number in doubt never calls by itself. */
    fun call(c: Context, n: String, sure: Boolean): Intent { val go = sure && P.direct(c) && c.checkSelfPermission(android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        return Intent(if (go) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", dial(n), null)) }
    /** As he sees it, but a number of Egypt written without its country needs that to be called from here. */
    fun dial(n: String): String = Kind.phone(n)?.takeIf { it.startsWith("01") }?.let { Kind.world(it) } ?: n
    fun open(u: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(if (u.startsWith("http://", true) || u.startsWith("https://", true)) u else "https://$u")).addCategory(Intent.CATEGORY_BROWSABLE)
    fun mail(a: String): Intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", a, null))
    /** One name with the number written both ways: with the country's code first, then the way it is dialled at home. A number of another country has only its one way. */
    fun ways(n: String): List<String> = Kind.phone(n)?.let { Kind.world(it) }?.let { p -> if (p.startsWith("+218")) listOf(p, "0" + p.drop(4)) else listOf(p) } ?: listOf(n)
    fun person(n: String, name: String): Intent = Intent(Intent.ACTION_INSERT).setType(android.provider.ContactsContract.Contacts.CONTENT_TYPE).apply { val w = ways(n); val t = android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE; putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, w[0]).putExtra(android.provider.ContactsContract.Intents.Insert.PHONE_TYPE, t); if (w.size > 1) putExtra(android.provider.ContactsContract.Intents.Insert.SECONDARY_PHONE, w[1]).putExtra(android.provider.ContactsContract.Intents.Insert.SECONDARY_PHONE_TYPE, t); if (name.isNotEmpty()) putExtra(android.provider.ContactsContract.Intents.Insert.NAME, name) }
    /** A day without an hour is told by its noon: midnight here is still the day before in the time that calendars count whole days in. */
    fun event(d: java.time.LocalDate, t: java.time.LocalTime?, words: String): Intent { val z = java.time.ZoneId.systemDefault(); val a = d.atTime(t ?: java.time.LocalTime.NOON).atZone(z).toInstant().toEpochMilli(); val l = words.trim(); val name = l.split('\n').firstOrNull { x -> x.any(Char::isLetter) }?.trim()?.take(80) ?: ""
        return Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI).putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, a).putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, a + 3_600_000L).apply { if (t == null) putExtra(android.provider.CalendarContract.EXTRA_EVENT_ALL_DAY, true); if (name.isNotEmpty()) putExtra(android.provider.CalendarContract.Events.TITLE, name); if (l.length > name.length) putExtra(android.provider.CalendarContract.Events.DESCRIPTION, l.take(2000)) } }
    fun shareWords(s: String): Intent = Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), "مشاركة النص")
    fun sharePic(c: Context, b: Bitmap): Intent { val u = temp(c, b); return Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", u) }, "مشاركة الصورة").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    fun copyPic(c: Context, b: Bitmap): Boolean = runCatching { val u = temp(c, b); c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData(ClipDescription("قَبَس", arrayOf("image/png")), ClipData.Item(u))) }.isSuccess
    private fun name() = "قبس-" + SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date()) + ".png"
    /** A picture for sharing or for the clipboard waits in the app's own cache; older ones are cleared. */
    fun temp(c: Context, b: Bitmap): Uri { val d = File(c.cacheDir, "pics").apply { mkdirs() }; d.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }; val f = File(d, name()); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return Uri.Builder().scheme("content").authority(c.packageName + ".pics").appendPath(f.name).build() }
    fun save(c: Context, b: Bitmap): Uri? { val r = c.contentResolver; val u = runCatching { r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name()); put(MediaStore.MediaColumns.MIME_TYPE, "image/png"); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/قبس"); put(MediaStore.MediaColumns.IS_PENDING, 1) }) }.getOrNull() ?: return null
        return try { r.openOutputStream(u)!!.use { if (!b.compress(Bitmap.CompressFormat.PNG, 100, it)) throw java.io.IOException() }; r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); u } catch (e: Exception) { runCatching { r.delete(u, null, null) }; null } }
}

/** Hands out one cut picture at a time, only to the app that was given its address. */
class Pics : ContentProvider() {
    override fun onCreate() = true
    private fun file(u: Uri): File { val d = File(context!!.cacheDir, "pics"); val f = File(d, u.lastPathSegment ?: ""); if (f.canonicalFile.parentFile != d.canonicalFile || !f.isFile) throw java.io.FileNotFoundException(); return f }
    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor { if (mode != "r") throw java.io.FileNotFoundException(); return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun getType(u: Uri) = "image/png"
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = file(u).let { f -> val k = (p ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)); MatrixCursor(k).apply { addRow(k.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } }) } }
    override fun insert(u: Uri, v: ContentValues?) = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
