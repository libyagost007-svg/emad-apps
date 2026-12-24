package ly.emad.marsam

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

/** The person's own Gemini key, locked with a key that never leaves the phone's secure hardware. It is sent to Google only, in a header. */
object Key {
    private const val ALIAS = "marsam_gemini"
    private fun file(c: Context) = File(c.filesDir, "gk.bin")
    private fun secret(): SecretKey { val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()) }.generateKey() }
    fun save(c: Context, key: String) { val ci = Cipher.getInstance("AES/GCM/NoPadding"); ci.init(Cipher.ENCRYPT_MODE, secret()); val e = ci.doFinal(key.trim().toByteArray()); file(c).writeText(Base64.encodeToString(ci.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(e, Base64.NO_WRAP)) }
    fun load(c: Context): String? = runCatching { val f = file(c); if (!f.exists()) return null; val (iv, e) = f.readText().split(":").map { Base64.decode(it, Base64.NO_WRAP) }; val ci = Cipher.getInstance("AES/GCM/NoPadding"); ci.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, iv)); String(ci.doFinal(e)) }.getOrNull()
    fun has(c: Context) = file(c).exists()
    fun clear(c: Context) { file(c).delete(); runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) } }
}
