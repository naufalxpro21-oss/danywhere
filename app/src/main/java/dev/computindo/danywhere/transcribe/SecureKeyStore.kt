package dev.computindo.danywhere.transcribe

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class EncryptedSecret(
    val ciphertextB64: String,
    val ivB64: String,
)

/**
 * Pure JVM testable codec interface for encrypting API keys.
 */
interface CipherCodec {
    fun encrypt(plaintext: String): EncryptedSecret
    fun decrypt(ciphertextB64: String, ivB64: String): String
}

/**
 * Android Keystore backed AES/GCM/NoPadding secret storage (REQ-028).
 * API keys are NEVER logged or stored in plaintext.
 */
class AndroidKeystoreCodec(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : CipherCodec {

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    override fun encrypt(plaintext: String): EncryptedSecret {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val encoder = Base64.getEncoder()
        return EncryptedSecret(
            ciphertextB64 = encoder.encodeToString(ct),
            ivB64 = encoder.encodeToString(cipher.iv),
        )
    }

    override fun decrypt(ciphertextB64: String, ivB64: String): String {
        if (ciphertextB64.isBlank() || ivB64.isBlank()) return ""
        val decoder = Base64.getDecoder()
        val ct = decoder.decode(ciphertextB64)
        val iv = decoder.decode(ivB64)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "danywhere_api_key_aes"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}
