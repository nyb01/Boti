package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore helper using AES-256-GCM authenticated encryption.
 * Envelope format: ENC:v1:<Base64(IV[12] || Ciphertext+Tag[16])>
 *
 * Security invariants:
 * - Never stores raw keys in code, SharedPreferences, or Firestore.
 * - Uses randomized unique 12-byte IV per encryption operation.
 * - Supports Associated Authenticated Data (AAD) bound to tenant/agent/namespace/key.
 * - Never falls back to plaintext on decryption failure.
 * - Never logs plaintext payloads.
 */
object CryptoKeystoreHelper {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "boti_local_vault_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH_BYTES = 12
    private const val GCM_TAG_BITS = 128

    const val ENVELOPE_PREFIX_V1 = "ENC:v1:"
    const val ENCRYPTION_VERSION_LEGACY = 0L
    const val ENCRYPTION_VERSION_V1 = 1L

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    /**
     * Canonical AAD binding encrypted memory strictly to owner, agent, namespace, and key.
     */
    fun buildMemoryAad(userId: String, agentId: String, namespace: String, key: String): String =
        "$userId|$agentId|$namespace|$key"

    fun isEncryptedEnvelope(value: String): Boolean =
        value.startsWith(ENVELOPE_PREFIX_V1) && value.length > ENVELOPE_PREFIX_V1.length + 16

    /**
     * Encrypts UTF-8 plaintext into versioned envelope ENC:v1:<Base64(IV || Ciphertext+Tag)>.
     * Fails loudly if encryption fails — callers must never fall back to plaintext.
     */
    fun encryptWithAad(plaintext: String, aad: String): Result<String> = runCatching {
        require(plaintext.isNotEmpty()) { "Plaintext must not be empty." }
        require(aad.length >= 3) { "AAD binding is required." }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        require(iv.size == IV_LENGTH_BYTES) { "Unexpected GCM IV length." }
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))

        val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        ENVELOPE_PREFIX_V1 + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    /**
     * Decrypts a versioned ENC:v1 envelope and verifies AAD authentication tag.
     * Refuses legacy plaintext or tampered payloads with NO plaintext fallback.
     */
    fun decryptWithAad(envelope: String, aad: String): Result<String> = runCatching {
        require(isEncryptedEnvelope(envelope)) { "Unsupported or unencrypted memory payload." }
        require(aad.length >= 3) { "AAD binding is required." }

        val encoded = envelope.removePrefix(ENVELOPE_PREFIX_V1)
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > IV_LENGTH_BYTES + (GCM_TAG_BITS / 8)) { "Corrupted encrypted payload." }

        val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
        val cipherBytes = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    /**
     * Backwards-compatible wrapper for legacy callers.
     */
    fun encrypt(plaintext: String): Result<String> = encryptWithAad(plaintext, "boti_default_vault_v1")

    /**
     * Backwards-compatible wrapper for legacy callers.
     */
    fun decrypt(encodedPayload: String): Result<String> = decryptWithAad(encodedPayload, "boti_default_vault_v1")

    /**
     * Masks sensitive identifiers or tokens for safe UI display and diagnostics.
     */
    fun maskSecret(raw: String, visibleSuffix: Int = 4): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length <= visibleSuffix + 2) return "••••"
        return "•".repeat(8) + trimmed.takeLast(visibleSuffix)
    }
}
