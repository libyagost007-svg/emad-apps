package ly.emad.laqta

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

object Media {
    const val PHOTO_MS = 3000L
    fun id(): String = UUID.randomUUID().toString().take(8)
    class Bad(val say: String) : Exception(say)

    /** Remembers the right to read a picked file after the app closes; files that don't allow it are copied. */
    fun keep(c: Context, u: Uri): Boolean = u.scheme == "file" || runCatching { c.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
    fun name(c: Context, u: Uri): String = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: u.lastPathSegment ?: "ملف"
    fun size(c: Context, u: Uri): Long = runCatching { c.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } }.getOrNull() ?: -1
    fun copy(c: Context, u: Uri, to: File): File {
        val need = size(c, u); if (need > 0 && need + 50L * 1048576 > Store.free(c)) throw Bad("المساحة غير كافية لإضافة هذا الملف")
        val tmp = File(to.path + ".part"); (c.contentResolver.openInputStream(u) ?: throw Bad("تعذّر فتح الملف")).use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 18) } }; tmp.renameTo(to); return to
    }
    fun readable(c: Context, uri: String): Boolean = runCatching { val u = Uri.parse(uri); if (u.scheme == "file") File(u.path!!).length() > 0 else c.contentResolver.openFileDescriptor(u, "r")!!.use { true } }.getOrDefault(false)

    /** Reads a picked photo or video into a clip. Throws [Bad] with words for the person when it can't be used. */
    fun clip(c: Context, u: Uri, dir: File): Clip {
        val type = (try { c.contentResolver.getType(u) } catch (e: SecurityException) { throw Bad("لم يُسمح للتطبيق بقراءة هذا الملف. أضفه من زر «إضافة مقطع»") }) ?: when (u.toString().substringAfterLast('.').lowercase()) { "jpg", "jpeg", "png", "webp", "heic" -> "image/*"; else -> "video/*" }
        if (type.startsWith("image/")) {
            val b = photo(c, u, 2560); val f = File(dir, "photo-${id()}.jpg"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 94, it) }; b.recycle()
            return Clip(id(), Uri.fromFile(f).toString(), true, 600_000, 0, PHOTO_MS, hasAudio = false)
        }
        if (type.startsWith("audio/")) throw Bad("هذا ملف صوتي، أضفه من «الصوت»")
        val uri = if (keep(c, u)) u else Uri.fromFile(copy(c, u, File(dir, "video-${id()}.mp4")))
        val r = MediaMetadataRetriever(); val x = MediaExtractor()
        try {
            try { r.setDataSource(c, uri); x.setDataSource(c, uri, null) } catch (e: Exception) { throw Bad("تعذّر فتح المقطع، قد يكون الملف تالفًا") }
            var dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            var video = false; var audio = false; var hdr = false
            for (i in 0 until x.trackCount) { val f = x.getTrackFormat(i); val m = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (m.startsWith("video/")) { video = true; val t = if (f.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) f.getInteger(MediaFormat.KEY_COLOR_TRANSFER) else 0; hdr = t == MediaFormat.COLOR_TRANSFER_HLG || t == MediaFormat.COLOR_TRANSFER_ST2084 }
                if (m.startsWith("audio/")) audio = true
                if (f.containsKey(MediaFormat.KEY_DURATION) && (m.startsWith("video/") || dur < 300)) dur = maxOf(dur, f.getLong(MediaFormat.KEY_DURATION) / 1000) }
            if (!video) throw Bad(if (audio) "هذا ملف صوتي، أضفه من «الصوت»" else "تعذّر فتح المقطع، قد يكون الملف تالفًا")
            if (dur < 300) throw Bad("المقطع أقصر من أن يُحرَّر")
            return Clip(id(), uri.toString(), false, dur, 0, dur, hasAudio = audio, hdr = hdr)
        } finally { r.release(); x.release() }
    }

    /** A photo the right way up, no larger than needed. */
    fun photo(c: Context, u: Uri, max: Int): Bitmap = try {
        val src = if (u.scheme == "file") ImageDecoder.createSource(File(u.path!!)) else ImageDecoder.createSource(c.contentResolver, u)
        ImageDecoder.decodeBitmap(src) { d, info, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = true
            val s = max(info.size.width, info.size.height); if (s > max) { val k = max.toFloat() / s; d.setTargetSize(max(1, (info.size.width * k).toInt()), max(1, (info.size.height * k).toInt())) } }
            .let { if (it.config != Bitmap.Config.ARGB_8888) it.copy(Bitmap.Config.ARGB_8888, true) else it }
    } catch (e: OutOfMemoryError) { throw Bad("الصورة أكبر من ذاكرة الهاتف") } catch (e: Exception) { throw Bad("تعذّر فتح الصورة، قد تكون تالفة") }

    fun frame(c: Context, clip: Clip, ms: Long, px: Int, exact: Boolean = false): Bitmap? = runCatching {
        if (clip.photo) photo(c, Uri.parse(clip.uri), px)
        else MediaMetadataRetriever().run { try { setDataSource(c, Uri.parse(clip.uri)); val w = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt(); val h = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt(); val rot = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
            val (a, b) = if (rot % 180 != 0) h to w else w to h; val k = min(1f, px.toFloat() / max(a, b))
            getScaledFrameAtTime(ms * 1000, if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC, max(2, (a * k).toInt()), max(2, (b * k).toInt()))?.let { if (it.config != Bitmap.Config.ARGB_8888) it.copy(Bitmap.Config.ARGB_8888, false) else it } } finally { release() } }
    }.getOrNull()

    /** One channel of sound at [rate], from [fromMs] to [toMs]. Reads as it goes, so long files don't fill the memory. */
    fun sound(c: Context, uri: String, rate: Int, fromMs: Long = 0, toMs: Long = Long.MAX_VALUE, stop: () -> Boolean = { false }): FloatArray? {
        val x = MediaExtractor(); var codec: MediaCodec? = null
        try {
            x.setDataSource(c, Uri.parse(uri), null)
            val t = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            x.selectTrack(t); val f = x.getTrackFormat(t); x.seekTo(fromMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!).apply { configure(f, null, null, 0); start() }
            var sr = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); var ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT); var pcmFloat = false
            var out = FloatArray(min(rate * 60L, max(1L, (min(toMs, fromMs + 60_000) - fromMs) * rate / 1000)).toInt() + rate); var n = 0
            // plain averaging down to the new rate: every input sample is used, nothing folds back loudly
            var pos = -1.0; var sum = 0f; var cnt = 0; val info = MediaCodec.BufferInfo(); var fed = false; var done = false; var idle = 0
            while (!done && !stop()) {
                if (!fed) { val i = codec.dequeueInputBuffer(5000); if (i >= 0) { val r = x.readSampleData(codec.getInputBuffer(i)!!, 0); if (r < 0 || x.sampleTime > (if (toMs > Long.MAX_VALUE / 2000) Long.MAX_VALUE else toMs * 1000 + 100_000)) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { codec.queueInputBuffer(i, 0, r, x.sampleTime, 0); x.advance() } } }
                val o = codec.dequeueOutputBuffer(info, 5000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { val g = codec.outputFormat; sr = g.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = g.getInteger(MediaFormat.KEY_CHANNEL_COUNT); pcmFloat = g.containsKey(MediaFormat.KEY_PCM_ENCODING) && g.getInteger(MediaFormat.KEY_PCM_ENCODING) == android.media.AudioFormat.ENCODING_PCM_FLOAT }
                if (o < 0) { if (++idle > 2000) break; continue }; idle = 0
                if (info.size > 0) {
                    val b = codec.getOutputBuffer(o)!!.order(java.nio.ByteOrder.nativeOrder()); b.position(info.offset); b.limit(info.offset + info.size)
                    val step = rate.toDouble() / sr; val startMs = info.presentationTimeUs / 1000.0
                    if (pos < 0) pos = max(0.0, (startMs - fromMs) * rate / 1000); val frames = info.size / (if (pcmFloat) 4 else 2) / ch
                    val sb = if (pcmFloat) null else b.asShortBuffer(); val fb = if (pcmFloat) b.asFloatBuffer() else null
                    for (i in 0 until frames) {
                        val ms = startMs + i * 1000.0 / sr; var s = 0f; for (k in 0 until ch) s += if (sb != null) sb.get() / 32768f else fb!!.get(); s /= ch
                        if (ms < fromMs) continue; if (ms >= toMs) { done = true; break }
                        val before = pos.toInt(); pos += step; sum += s; cnt++; val after = pos.toInt()
                        if (after > before) { val v = sum / cnt; if (after >= out.size) out = out.copyOf(max(after + 1, out.size * 3 / 2)); for (j in before until after) out[j] = v; n = after; sum = 0f; cnt = 0 }
                    }
                }
                codec.releaseOutputBuffer(o, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
            }
            return if (stop()) null else out.copyOf(n)
        } catch (e: Exception) { return null } finally { runCatching { codec?.stop() }; codec?.release(); x.release() }
    }

    fun music(c: Context, u: Uri, dir: File): Music {
        val uri = if (keep(c, u)) u else Uri.fromFile(copy(c, u, File(dir, "music-${id()}")))
        val r = MediaMetadataRetriever()
        try {
            try { r.setDataSource(c, uri) } catch (e: Exception) { throw Bad("تعذّر فتح ملف الصوت") }
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            if (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != "yes" || d < 500) throw Bad("لا يحتوي هذا الملف على صوت")
            return Music(uri.toString(), name(c, u).substringBeforeLast('.'), d)
        } finally { r.release() }
    }

    const val ALBUM = "لقطة"
    fun stamp(): String = java.text.SimpleDateFormat("yyyy-MM-dd-HHmmss", java.util.Locale.US).format(java.util.Date())
    private fun publish(c: Context, base: Uri, v: ContentValues, write: (java.io.OutputStream) -> Unit): Uri {
        v.put(MediaStore.MediaColumns.IS_PENDING, 1); val r = c.contentResolver; val u = r.insert(base, v) ?: throw Bad("تعذّر الحفظ في المعرض")
        try { r.openOutputStream(u)!!.use(write); r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); return u } catch (e: Exception) { runCatching { r.delete(u, null, null) }; throw Bad("تعذّر الحفظ في المعرض، تحقّق من المساحة") }
    }
    fun saveVideo(c: Context, f: File): Uri = publish(c, MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "$ALBUM-${stamp()}.mp4"); put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4"); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + ALBUM) }) { o -> f.inputStream().use { it.copyTo(o, 1 shl 18) } }
    fun savePhoto(c: Context, b: Bitmap, png: Boolean): Uri = publish(c, MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "$ALBUM-${stamp()}.${if (png) "png" else "jpg"}"); put(MediaStore.MediaColumns.MIME_TYPE, if (png) "image/png" else "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + ALBUM) }) { b.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it) }
}

/** Projects on disk. Every change is written to a side file first, so a sudden stop never leaves half a project. */
object Store {
    fun root(c: Context) = File(c.filesDir, "projects").apply { mkdirs() }
    fun dir(c: Context, id: String) = File(root(c), id).apply { mkdirs() }
    fun free(c: Context): Long = c.filesDir.usableSpace
    @Synchronized fun save(c: Context, p: Project): Project {
        val q = p.copy(savedAt = System.currentTimeMillis()); val d = dir(c, p.id); val t = File(d, "project.tmp"); t.writeText(Json.write(q))
        if (!t.renameTo(File(d, "project.json"))) throw Media.Bad("تعذّر حفظ المشروع"); return q
    }
    fun load(c: Context, id: String): Project? = runCatching { Json.read(File(File(root(c), id), "project.json").readText()) }.getOrNull()
    fun all(c: Context): List<Project> = (root(c).listFiles() ?: emptyArray()).filter { it.isDirectory }.mapNotNull { load(c, it.name) }.sortedByDescending { it.savedAt }
    fun delete(c: Context, id: String) { File(root(c), id).deleteRecursively() }
    fun cover(c: Context, id: String) = File(File(root(c), id), "cover.jpg")
    fun coverOf(c: Context, p: Project) { val k = p.clips.firstOrNull() ?: return; val b = Media.frame(c, k, k.inMs + 200, 360) ?: return; cover(c, p.id).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
    fun coverBitmap(c: Context, id: String): Bitmap? = cover(c, id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    /** Files a project no longer uses (deleted clips, half copies). Called when a project closes, never while undo can bring them back. */
    fun sweep(c: Context, p: Project) { val used = (p.clips.map { it.uri } + listOfNotNull(p.music?.uri)).mapNotNull { Uri.parse(it).lastPathSegment }.toSet()
        for (f in File(root(c), p.id).listFiles() ?: return) if (f.name !in setOf("project.json", "cover.jpg") && f.name !in used) f.delete() }
}
