package org.alfa.mobile

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where provider keys rest. They are never shown again, logged, or written to a chat. */
internal interface Vault {
    fun get(id: String): String?
    fun put(id: String, key: String)
    fun remove(id: String)
}

/** Encrypted with a key that the phone's Keystore creates and never hands out. */
internal class Keystore(context: Context) : Vault {
    private val store = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    private fun secret(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }

    /** null also when the phone's Keystore was reset: the person enters the key again. */
    override fun get(id: String): String? = runCatching {
        val bytes = Base64.decode(store.getString(id, null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(WAY).apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, 12)); updateAAD(id.toByteArray()) }
        cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }.getOrNull()

    override fun put(id: String, key: String) {
        val cipher = Cipher.getInstance(WAY).apply { init(Cipher.ENCRYPT_MODE, secret()); updateAAD(id.toByteArray()) }
        check(store.edit().putString(id, Base64.encodeToString(cipher.iv + cipher.doFinal(key.toByteArray()), Base64.NO_WRAP)).commit())
    }

    override fun remove(id: String) { check(store.edit().remove(id).commit()) }

    private companion object { const val ALIAS = "alfa.providers"; const val WAY = "AES/GCM/NoPadding" }
}
