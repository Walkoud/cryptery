package com.cryptery.vault.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Primitives cryptographiques : PBKDF2-HMAC-SHA256 (dérivation depuis le code PIN)
 * et AES-256-GCM (chiffrement authentifié).
 */
object Crypto {

    private val rng = SecureRandom()
    private const val TAG_BITS = 128

    /** Itérations PBKDF2 : compromis sécurité / temps de déverrouillage. */
    const val ITERATIONS = 150_000

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { rng.nextBytes(it) }

    fun deriveKey(pass: CharArray, salt: ByteArray, iterations: Int = ITERATIONS): SecretKey {
        val spec = PBEKeySpec(pass, salt, iterations, 256)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val raw = factory.generateSecret(spec).encoded
            return SecretKeySpec(raw, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun newDataKey(): SecretKey = SecretKeySpec(randomBytes(32), "AES")

    /** Renvoie un octet aléatoire de 16 octets utilisé comme AAD liée au format. */
    val KEYRING_AAD = "cryptery/keyring/v1".encodeToByteArray()
    val STORE_AAD = "cryptery/store/v1".encodeToByteArray()

    /** Chiffre et préfixe le nonce (12 octets) : [nonce][ciphertext+tag]. */
    fun gcmEncrypt(key: SecretKey, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val nonce = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        if (aad != null) cipher.updateAAD(aad)
        return nonce + cipher.doFinal(plain)
    }

    fun gcmDecrypt(key: SecretKey, blob: ByteArray, aad: ByteArray? = null): ByteArray {
        require(blob.size > 12) { "blob trop court" }
        val nonce = blob.copyOfRange(0, 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(blob, 12, blob.size - 12)
    }
}
