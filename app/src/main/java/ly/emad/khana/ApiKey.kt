package ly.emad.khana

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * مفتاح جيمناي: ينحفظ مقفول بقفل الهاتف نفسه (Android Keystore). القفل ما يطلعش من الهاتف،
 * والملف اللي فيه المفتاح ما يتقراش من غيره. ما يتسجلش في أي مكان، وما يمشي إلا لجوجل.
 */
object ApiKey {
    private const val ALIAS = "khana_gemini_key"
    private fun file(c: Context) = File(c.filesDir, "khana/gk.bin")

    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return g.generateKey()
    }

    fun save(c: Context, key: String) {
        val ci = Cipher.getInstance("AES/GCM/NoPadding"); ci.init(Cipher.ENCRYPT_MODE, secret())
        val enc = ci.doFinal(key.trim().toByteArray())
        file(c).apply { parentFile?.mkdirs() }.writeText(Base64.encodeToString(ci.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP))
    }

    fun load(c: Context): String? = runCatching {
        val f = file(c); if (!f.exists()) return null
        val (iv, enc) = f.readText().split(":").map { Base64.decode(it, Base64.NO_WRAP) }
        val ci = Cipher.getInstance("AES/GCM/NoPadding"); ci.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, iv))
        String(ci.doFinal(enc))
    }.getOrNull()

    fun has(c: Context) = file(c).exists()
    fun clear(c: Context) { file(c).delete(); runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) } }
    /** نوريوا أوله وآخره بس. */
    fun masked(k: String) = if (k.length < 10) "••••" else k.take(4) + "•".repeat(12) + k.takeLast(3)
}
