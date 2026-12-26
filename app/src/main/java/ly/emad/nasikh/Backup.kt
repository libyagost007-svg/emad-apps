package ly.emad.nasikh

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * نسخة «مستنداتي الخاصة» بس، في ملف واحد مشفّر على درايف (ولا أي مكان يختاره من نافذة الملفات في التلفون).
 * الملف: NSKV1، ثم مفتاح عشوائي مقفول بكلمة سره (PBKDF2 + AES-GCM)، ثم المستندات مضغوطة ومشفّرة (AES-CTR) وعليها ختم HMAC.
 * المفتاح العشوائي محفوظ في التلفون مقفول بمفتاح من Android Keystore، فالتحديث التلقائي ما يحتاجش كلمة السر كل مرة.
 */
object Backup {
    private const val MAGIC = "NSKV1"
    private const val ITER = 150_000
    const val WAIT = 6000L
    private const val ALIAS = "nasikh_vault_backup"
    private lateinit var sp: android.content.SharedPreferences
    private lateinit var app: Context
    private val lock = Mutex()

    var on by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var last by mutableLongStateOf(0L); private set
    var count by mutableIntStateOf(0); private set
    var fail by mutableStateOf<String?>(null); private set
    val uri get() = sp.getString("uri", null)?.let { Uri.parse(it) }

    fun init(c: Context) {
        app = c.applicationContext; sp = c.getSharedPreferences("backup", Context.MODE_PRIVATE)
        on = sp.getString("uri", null) != null && sp.getString("key", null) != null; last = sp.getLong("last", 0); count = sp.getInt("count", 0)
    }

    // ---------- المفاتيح ----------
    private fun device(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return g.generateKey()
    }
    private fun keepKey(k: ByteArray, salt: ByteArray, wrapped: ByteArray) {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, device())
        sp.edit().putString("key", Base64.encodeToString(c.iv + c.doFinal(k), Base64.NO_WRAP)).putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).putString("wrapped", Base64.encodeToString(wrapped, Base64.NO_WRAP)).apply()
    }
    private fun key(): ByteArray {
        val b = Base64.decode(sp.getString("key", null) ?: throw IllegalStateException("لا يوجد مفتاح"), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, device(), GCMParameterSpec(128, b, 0, 12)); return c.doFinal(b, 12, b.size - 12)
    }
    private fun pass(p: String, salt: ByteArray): SecretKeySpec = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(p.toCharArray(), salt, ITER, 256)).encoded, "AES")
    /** المفتاح العشوائي مقفول بكلمة السر: 12 بايت IV ثم المشفّر. */
    private fun wrap(k: ByteArray, p: String, salt: ByteArray): ByteArray { val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }; val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, pass(p, salt), GCMParameterSpec(128, iv)); return iv + c.doFinal(k) }
    private fun unwrap(w: ByteArray, p: String, salt: ByteArray): ByteArray? = runCatching { val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, pass(p, salt), GCMParameterSpec(128, w, 0, 12)); c.doFinal(w, 12, w.size - 12) }.getOrNull()

    // ---------- تشغيل، تحديث، إيقاف ----------
    /** أول مرة: مفتاح عشوائي جديد، مقفول بكلمة السر، والملف في المكان اللي اختاره (درايف). */
    suspend fun start(c: Context, u: Uri, password: String) = withContext(Dispatchers.IO) {
        runCatching { c.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        val k = ByteArray(64).also { SecureRandom().nextBytes(it) }; val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        keepKey(k, salt, wrap(k, password, salt)); sp.edit().putString("uri", u.toString()).apply(); on = true
        sync()
    }

    fun stop() { sp.edit().remove("uri").remove("key").remove("salt").remove("wrapped").remove("last").remove("count").apply(); on = false; last = 0; count = 0; fail = null }

    /** يكتب كل المستندات الخاصة من جديد في نفس الملف اللي في درايف. */
    suspend fun sync() = lock.withLock {
        val u = uri ?: return@withLock; busy = true; fail = null
        try {
            withContext(Dispatchers.IO) {
                val tmp = File(app.cacheDir, "vault.nsk"); val n = pack(tmp)
                val cr = app.contentResolver
                val out = runCatching { cr.openOutputStream(u, "wt") }.getOrNull() ?: cr.openOutputStream(u, "w") ?: throw IllegalStateException("تعذّر فتح الملف")
                out.use { o -> tmp.inputStream().use { it.copyTo(o) } }; tmp.delete()
                last = System.currentTimeMillis(); count = n; sp.edit().putLong("last", last).putInt("count", n).apply()
            }
        } catch (e: Throwable) {
            android.util.Log.e("nasikh", "backup", e)
            fail = if (e is SecurityException) "لم يعد درايف يسمح بالكتابة في الملف. أوقف النسخ ثم شغّله من جديد" else "تعذّرت كتابة النسخة في درايف. تأكد من اتصال الإنترنت ثم اضغط «انسخ الآن»"
        } finally { busy = false }
    }

    // ---------- الملف ----------
    private fun pack(f: File): Int {
        val k = key(); val salt = Base64.decode(sp.getString("salt", null), Base64.NO_WRAP); val wrapped = Base64.decode(sp.getString("wrapped", null), Base64.NO_WRAP)
        val iv = ByteArray(16).also { SecureRandom().nextBytes(it) }; val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(k, 32, 32, "HmacSHA256")) }
        var n = 0
        f.outputStream().buffered().use { raw ->
            val head = java.io.ByteArrayOutputStream(); DataOutputStream(head).apply { write(MAGIC.toByteArray()); writeInt(ITER); write(salt); writeShort(wrapped.size); write(wrapped); write(iv) }
            val h = head.toByteArray(); raw.write(h); mac.update(h)
            val tee = object : OutputStream() { override fun write(b: Int) { raw.write(b); mac.update(b.toByte()) }; override fun write(b: ByteArray, o: Int, l: Int) { raw.write(b, o, l); mac.update(b, o, l) } }
            val enc = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, 0, 32, "AES"), IvParameterSpec(iv)) }
            val cos = CipherOutputStream(tee, enc)
            ZipOutputStream(cos).use { z ->
                for (d in Vault.docs.toList()) { if (!d.dir.exists()) continue; n++
                    d.dir.listFiles().orEmpty().filter { it.isFile && !it.name.endsWith(".tmp") && !it.name.startsWith("shot") }.forEach { file ->
                        z.putNextEntry(ZipEntry(d.dir.name + "/" + file.name)); file.inputStream().use { it.copyTo(z) }; z.closeEntry() } }
                z.finish(); cos.flush()
            }
            // ZipOutputStream.close يسكّر الـ Cipher والـ tee بس raw لسا مفتوح: الختم في الآخر
            raw.write(mac.doFinal())
        }
        return n
    }

    class Bad(msg: String) : Exception(msg)

    /** يرجّع المستندات من نسخة: كلمة السر تفك المفتاح، والختم يتأكد إن الملف سليم. المستندات الموجودة ما تتكررش. */
    suspend fun restore(c: Context, u: Uri, password: String): Int = withContext(Dispatchers.IO) {
        val tmp = File(c.cacheDir, "restore.nsk")
        (c.contentResolver.openInputStream(u) ?: throw Bad("تعذّر فتح الملف")).use { i -> tmp.outputStream().use { i.copyTo(it) } }
        try {
            val len = tmp.length(); if (len < 100) throw Bad("هذا ليس ملف نسخة من ناسخ")
            val din = DataInputStream(FileInputStream(tmp)); val head = java.io.ByteArrayOutputStream(); val hd = DataOutputStream(head)
            val magic = ByteArray(5); din.readFully(magic); if (String(magic) != MAGIC) { din.close(); throw Bad("هذا ليس ملف نسخة من ناسخ") }
            val iter = din.readInt(); val salt = ByteArray(16); din.readFully(salt); val wl = din.readShort().toInt(); val wrapped = ByteArray(wl); din.readFully(wrapped); val iv = ByteArray(16); din.readFully(iv); din.close()
            hd.write(magic); hd.writeInt(iter); hd.write(salt); hd.writeShort(wl); hd.write(wrapped); hd.write(iv); val hlen = head.size().toLong()
            if (iter != ITER) throw Bad("نسخة من إصدار آخر من ناسخ")
            val k = unwrap(wrapped, password, salt) ?: throw Bad("كلمة السر غير صحيحة")
            // الختم: نحسبوه على كل الملف قبل ما نفكّوا أي شي
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(k, 32, 32, "HmacSHA256")) }
            FileInputStream(tmp).use { s -> val buf = ByteArray(65536); var left = len - 32; while (left > 0) { val r = s.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (r < 0) break; mac.update(buf, 0, r); left -= r }
                val tag = ByteArray(32); var got = 0; while (got < 32) { val r = s.read(tag, got, 32 - got); if (r < 0) break; got += r }
                if (!MessageDigest.isEqual(tag, mac.doFinal())) throw Bad("الملف تالف أو ناقص. أعد تنزيله من درايف") }
            val body = object : InputStream() { val s = FileInputStream(tmp).also { it.skip(hlen) }; var left = len - 32 - hlen
                override fun read(): Int { if (left <= 0) return -1; left--; return s.read() }
                override fun read(b: ByteArray, o: Int, l: Int): Int { if (left <= 0) return -1; val r = s.read(b, o, minOf(l.toLong(), left).toInt()); if (r > 0) left -= r; return r }
                override fun close() = s.close() }
            val dec = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(k, 0, 32, "AES"), IvParameterSpec(iv)) }
            val have = Vault.docs.map { it.dir.name }.toSet() + Store.docs.map { it.dir.name }.toSet(); val made = linkedSetOf<String>()
            ZipInputStream(CipherInputStream(body, dec)).use { z ->
                while (true) { val e = z.nextEntry ?: break
                    val parts = e.name.split("/"); if (parts.size != 2 || parts.any { it.isEmpty() || it == ".." || it == "." } || e.isDirectory) continue
                    if (parts[0] in have) continue
                    val dir = File(Vault.root, parts[0]).apply { mkdirs() }; File(dir, parts[1]).outputStream().use { z.copyTo(it) }; made.add(parts[0]) }
            }
            val docs = made.mapNotNull { runCatching { Store.load(File(Vault.root, it)) }.getOrNull()?.takeIf { d -> d.pages.isNotEmpty() } }
            withContext(Dispatchers.Main) { docs.sortedByDescending { it.created }.forEach { Vault.docs.add(0, it) } }
            // من هنا: التحديث يكتب في نفس الملف بنفس المفتاح وكلمة السر
            runCatching { c.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            keepKey(k, salt, wrapped); sp.edit().putString("uri", u.toString()).apply(); on = true; fail = null
            docs.size
        } finally { tmp.delete() }
    }
}
