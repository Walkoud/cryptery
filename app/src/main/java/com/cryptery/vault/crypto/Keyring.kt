package com.cryptery.vault.crypto

import android.content.Context
import android.content.SharedPreferences
import java.util.Base64
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Gestion du code PIN.
 *
 * Hiérarchie de clés :
 *   PIN --PBKDF2(salt, 150k)--> KEK  --AES-GCM--> DEK (clé de données aléatoire 256 bits)
 *
 * Tous les fichiers et la base de métadonnées sont chiffrés avec la DEK.
 * Changer le code PIN ne ré-chiffre donc que 32 octets : instantané.
 * Le PIN n'est jamais stocké, seulement un blob chiffré qui sert de vérificateur.
 */
class Keyring(private val prefs: SharedPreferences) {

    companion object {
        private const val FILE = "cryptery_keyring"
        private const val K_SALT = "salt"
        private const val K_WRAP = "wrapped"
        private const val K_ITER = "iter"

        fun open(ctx: Context): Keyring =
            Keyring(ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE))
    }

    @Volatile
    var dataKey: SecretKey? = null
        private set

    val hasPin: Boolean get() = prefs.contains(K_SALT) && prefs.contains(K_WRAP)
    val isUnlocked: Boolean get() = dataKey != null

    fun create(pin: String) {
        val salt = Crypto.randomBytes(16)
        val kek = Crypto.deriveKey(pin.toCharArray(), salt)
        val dek = Crypto.newDataKey()
        val wrapped = Crypto.gcmEncrypt(kek, dek.encoded, Crypto.KEYRING_AAD)
        prefs.edit()
            .putString(K_SALT, b64(salt))
            .putString(K_WRAP, b64(wrapped))
            .putInt(K_ITER, Crypto.ITERATIONS)
            .apply()
        dataKey = dek
    }

    fun unlock(pin: String): Boolean {
        val salt = prefs.getString(K_SALT, null)?.let { b64d(it) } ?: return false
        val wrapped = prefs.getString(K_WRAP, null)?.let { b64d(it) } ?: return false
        val iter = prefs.getInt(K_ITER, Crypto.ITERATIONS)
        return try {
            val kek = Crypto.deriveKey(pin.toCharArray(), salt, iter)
            val raw = Crypto.gcmDecrypt(kek, wrapped, Crypto.KEYRING_AAD)
            dataKey = SecretKeySpec(raw, "AES")
            true
        } catch (e: Exception) {
            dataKey = null
            false
        }
    }

    /** Change le code PIN sans toucher aux données (ré-emballage de la DEK). */
    fun changePin(current: String, newPin: String): Boolean {
        if (!unlock(current)) return false
        val dek = dataKey ?: return false
        val salt = Crypto.randomBytes(16)
        val kek = Crypto.deriveKey(newPin.toCharArray(), salt)
        val wrapped = Crypto.gcmEncrypt(kek, dek.encoded, Crypto.KEYRING_AAD)
        prefs.edit()
            .putString(K_SALT, b64(salt))
            .putString(K_WRAP, b64(wrapped))
            .putInt(K_ITER, Crypto.ITERATIONS)
            .apply()
        return true
    }

    fun lock() {
        dataKey = null
    }

    /** Efface tout (code + données restent à supprimer par l'appelant). */
    fun wipe() {
        prefs.edit().clear().apply()
        dataKey = null
    }

    private fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    private fun b64d(s: String): ByteArray? = try {
        Base64.getDecoder().decode(s)
    } catch (e: Exception) {
        null
    }
}
