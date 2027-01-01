package app.teledrive

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object Keys {
    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("tg", null) as SecretKey?)?.let { return it }
        val spec = KeyGenParameterSpec.Builder("tg", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(spec) }.generateKey()
    }
    private fun prefs(c: Context) = c.getSharedPreferences("keys", Context.MODE_PRIVATE)

    fun save(c: Context, id: Int, hash: String) {
        val x = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }
        val data = x.iv + x.doFinal("$id:$hash".toByteArray())
        prefs(c).edit().putString("k", Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }
    fun load(c: Context): Pair<Int, String>? = runCatching {
        val d = Base64.decode(prefs(c).getString("k", null)!!, Base64.NO_WRAP)
        val x = Cipher.getInstance("AES/GCM/NoPadding")
        x.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, d, 0, 12))
        val (id, hash) = String(x.doFinal(d, 12, d.size - 12)).split(":")
        id.toInt() to hash
    }.getOrNull()
    fun clear(c: Context) = prefs(c).edit().clear().apply()
}
