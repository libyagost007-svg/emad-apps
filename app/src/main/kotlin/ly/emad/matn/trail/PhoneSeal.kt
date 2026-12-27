package ly.emad.matn.trail

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import ly.emad.matn.model.Seal
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * مفتاح ختم سجل التغييرات: عشوائي لهذا الهاتف، ومحفوظ مغلقًا بمفتاح داخل مخزن مفاتيح أندرويد لا يخرج منه.
 * يُفتح مرة واحدة ما دام التطبيق يعمل، فلا يُسأل مخزن المفاتيح مع كل حفظ. لا يوقف عطل فيه حفظ المستند:
 * إن ضاع بدأ مفتاح جديد، ويقول السجل إن ما قبله لا يمكن التحقق منه.
 */
object PhoneSeal {
    private const val ALIAS = "matn-trail"; private const val SIZE = 32; private const val LOCKED: Byte = 1; private const val PLAIN: Byte = 0
    fun open(c: Context, name: String = "trail.key"): Seal {
        val f = File(c.noBackupFilesDir, name)
        if (f.exists()) { repeat(3) { n -> try { return Seal.Key(read(f.readBytes())) } catch (_: Exception) { Thread.sleep(60L * (n + 1)) } }; f.renameTo(File(f.path + ".lost-" + System.currentTimeMillis())) }
        val key = ByteArray(SIZE).also { SecureRandom().nextBytes(it) }
        val bytes = try { lock(key).also { check(read(it).contentEquals(key)) } } catch (_: Exception) { byteArrayOf(PLAIN) + key }   // هاتف مخزنه معطّل: المفتاح في مساحة التطبيق الخاصة
        val t = File(f.path + ".new"); t.outputStream().use { it.write(bytes); it.fd.sync() }; check(t.renameTo(f)); return Seal.Key(key)
    }
    private fun wrapper(make: Boolean): SecretKey {
        val s = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (s.getKey(ALIAS, null) as? SecretKey)?.let { return it }; check(make)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run { init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()); generateKey() }
    }
    private fun lock(key: ByteArray): ByteArray { val x = Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.ENCRYPT_MODE, wrapper(true)); val iv = x.iv; return byteArrayOf(LOCKED, iv.size.toByte()) + iv + x.doFinal(key) }
    private fun read(b: ByteArray): ByteArray = when (b[0]) {
        PLAIN -> b.copyOfRange(1, b.size)
        LOCKED -> { val n = b[1].toInt(); val x = Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.DECRYPT_MODE, wrapper(false), GCMParameterSpec(128, b, 2, n)); x.doFinal(b, 2 + n, b.size - 2 - n) }
        else -> throw IllegalStateException()
    }.also { check(it.size == SIZE) }
}
