package com.cryptery.vault.data

import com.cryptery.vault.crypto.Crypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import javax.crypto.SecretKey

/**
 * Métadonnées (items, albums, tags, visages) stockées dans un unique blob JSON
 * chiffré AES-GCM. Écriture atomique via fichier temporaire + rename.
 */
class MetaStore(private val dir: File, private val key: SecretKey) {

    private val file = File(dir, "vault.db")
    private val tmp = File(dir, "vault.db.tmp")
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow(VaultData())
    val state: StateFlow<VaultData> = _state.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) {
                _state.value = VaultData()
                return@withLock
            }
            try {
                val clear = Crypto.gcmDecrypt(key, file.readBytes(), Crypto.STORE_AAD)
                _state.value = json.decodeFromString(VaultData.serializer(), clear.decodeToString())
            } catch (e: Exception) {
                // Blob corrompu : on repart vide plutôt que de planter au déverrouillage.
                _state.value = VaultData()
            }
        }
    }

    suspend fun update(block: (VaultData) -> VaultData) {
        mutex.withLock {
            val next = block(_state.value)
            _state.value = next
            persist(next)
        }
    }

    suspend fun reload() = load()

    private suspend fun persist(data: VaultData) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val text = json.encodeToString(VaultData.serializer(), data)
        val blob = Crypto.gcmEncrypt(key, text.encodeToByteArray(), Crypto.STORE_AAD)
        tmp.writeBytes(blob)
        if (file.exists() && !file.delete()) {
            // Sur certains systèmes de fichiers le rename écrase déjà : on tente quand même.
        }
        if (!tmp.renameTo(file)) {
            file.writeBytes(blob)
            tmp.delete()
        }
    }
}
