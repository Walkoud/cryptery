package com.cryptery.vault

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cryptery.vault.crypto.Keyring
import com.cryptery.vault.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LockStatus { SETUP, LOCKED, UNLOCKED }

/**
 * Drapeau global : quand l'application ouvre un sélecteur système
 * (photo picker / documents), elle passe en arrière-plan. On empêche
 * le verrouillage automatique dans ce cas précis.
 */
object LockGuard {
    @Volatile
    var suppressed: Boolean = false

    fun begin() {
        suppressed = true
    }

    fun end() {
        suppressed = false
    }
}

class VaultViewModel(app: Application) : AndroidViewModel(app) {

    private val keyring = Keyring.open(app)

    var status by mutableStateOf(if (keyring.hasPin) LockStatus.LOCKED else LockStatus.SETUP)
        private set

    var repo by mutableStateOf<Repo?>(null)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    var progress by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    var message by mutableStateOf<String?>(null)
        private set

    /** Médias reçus via « Partager vers Cryptery », en attente de déverrouillage. */
    private val pendingShares = mutableListOf<Pair<Uri, String?>>()

    var pendingShareCount by mutableStateOf(0)
        private set

    /** Dernier lot importé : sert à proposer tags / album / suppression des originaux. */
    data class ImportBatch(val ids: List<String>, val uris: List<Uri>)

    var lastImport by mutableStateOf<ImportBatch?>(null)
        private set

    /** Création du code (premier lancement) ou déverrouillage. */
    fun submitPin(pin: String) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                if (keyring.hasPin) keyring.unlock(pin) else {
                    keyring.create(pin)
                    true
                }
            }
            if (!ok) {
                error = "Code incorrect"
                busy = false
                return@launch
            }
            val key = keyring.dataKey
            if (key == null) {
                error = "Erreur de clé"
                busy = false
                return@launch
            }
            val r = Repo(getApplication(), key)
            withContext(Dispatchers.IO) { r.load() }
            repo = r
            status = LockStatus.UNLOCKED
            busy = false
            flushPendingShares()
        }
    }

    /**
     * Médias partagés depuis une autre application. Si le coffre est verrouillé,
     * ils sont mis en attente et importés juste après la saisie du code.
     */
    fun addSharedUris(uris: List<Uri>, mimeHint: String? = null) {
        if (uris.isEmpty()) return
        android.util.Log.i("Cryptery", "partage reçu: ${uris.size} uri(s) type=$mimeHint")
        if (status == LockStatus.UNLOCKED && repo != null) {
            importUris(uris, mimeHint)
        } else {
            for (uri in uris) {
                if (pendingShares.none { it.first == uri }) pendingShares.add(uri to mimeHint)
            }
            pendingShareCount = pendingShares.size
        }
    }

    private fun flushPendingShares() {
        if (pendingShares.isEmpty()) return
        val batch = pendingShares.toList()
        pendingShares.clear()
        pendingShareCount = 0
        importUris(batch.map { it.first }, batch.firstOrNull()?.second)
    }

    fun clearPendingShares() {
        pendingShares.clear()
        pendingShareCount = 0
    }

    fun lock() {
        repo?.close()
        repo = null
        keyring.lock()
        status = LockStatus.LOCKED
        progress = null
    }

    fun changePin(current: String, next: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) { keyring.changePin(current, next) }
            message = if (ok) "Code modifié" else "Code actuel incorrect"
        }
    }

    fun importUris(uris: List<Uri>, mimeHint: String? = null) {
        val r = repo ?: return
        if (uris.isEmpty()) return
        viewModelScope.launch {
            progress = 0 to uris.size
            val ids = withContext(Dispatchers.IO) {
                r.import(uris, mimeHint) { done, total ->
                    progress = done to total
                }
            }
            progress = null
            val count = ids.size
            message = if (count == uris.size) {
                "$count média${if (count > 1) "s" else ""} importé${if (count > 1) "s" else ""}"
            } else {
                "$count / ${uris.size} importés (certains fichiers ont échoué)"
            }
            if (ids.isNotEmpty()) lastImport = ImportBatch(ids, uris)
        }
    }

    fun analyzeFaces() {
        val r = repo ?: return
        viewModelScope.launch {
            progress = 0 to 1
            r.analyzeFaces(null) { done, total -> progress = done to total }
            progress = null
            message = "Analyse des visages terminée"
        }
    }

    fun recluster(value: Float) {
        val r = repo ?: return
        viewModelScope.launch {
            progress = 0 to 1
            r.recluster(value) { done, total -> progress = done to total }
            progress = null
            message = "Groupes recalculés"
        }
    }

    fun albumsFromPersons() {
        val r = repo ?: return
        viewModelScope.launch {
            val n = r.albumsFromPersons()
            message = "$n album${if (n > 1) "s" else ""} créé${if (n > 1) "s" else ""} à partir des visages"
        }
    }

    fun export(ids: Set<String>) {
        val r = repo ?: return
        viewModelScope.launch {
            progress = 0 to ids.size
            val n = r.exportItems(ids) { done, total -> progress = done to total }
            progress = null
            message = "$n média${if (n > 1) "s" else ""} exporté${if (n > 1) "s" else ""} vers Téléchargements/Cryptery"
        }
    }

    /** Restaure une sauvegarde complète (remplace le coffre actuel). */
    fun restoreBackup(uri: Uri, password: String) {
        val r = repo ?: return
        val chars = password.toCharArray()
        viewModelScope.launch {
            progress = 0 to 1
            val ok = r.restoreFullBackup(uri, chars) { done, total -> progress = done to total }
            progress = null
            chars.fill('\u0000')
            message = if (ok) {
                "Sauvegarde restaurée"
            } else {
                "Mot de passe incorrect ou sauvegarde invalide"
            }
        }
    }

    /** Sauvegarde complète du coffre dans un seul fichier chiffré par mot de passe. */
    fun exportBackup(password: String) {
        val r = repo ?: return
        if (password.length < 4) {
            message = "Mot de passe trop court (4 caractères minimum)"
            return
        }
        val chars = password.toCharArray()
        viewModelScope.launch {
            progress = 0 to 1
            val name = r.exportFullBackup(chars) { done, total -> progress = done to total }
            progress = null
            chars.fill('\u0000')
            message = if (name != null) {
                "Sauvegarde chiffrée créée : $name (Téléchargements/Cryptery)"
            } else {
                "Échec de la sauvegarde"
            }
        }
    }

    /** Extrait la derniere image d'une video et l'ajoute au coffre. */
    fun extractLastFrame(id: String) {
        val r = repo ?: return
        viewModelScope.launch {
            val item = r.extractLastFrame(id)
            message = if (item != null) {
                "Image extraite : " + item.name
            } else {
                "Extraction impossible pour cette vidéo"
            }
        }
    }

    fun clearAll() {
        val r = repo ?: return
        viewModelScope.launch {
            r.clearAll()
            message = "Coffre vidé"
        }
    }

    fun toast(text: String) {
        message = text
    }

    fun clearLastImport() {
        lastImport = null
    }

    fun clearMessage() {
        message = null
    }

    fun clearError() {
        error = null
    }
}
