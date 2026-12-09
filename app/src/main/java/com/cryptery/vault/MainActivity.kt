package com.cryptery.vault

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.cryptery.vault.ui.CrypteryTheme
import com.cryptery.vault.ui.LockScreen
import com.cryptery.vault.ui.VaultRoot

class MainActivity : ComponentActivity() {

    private val vm: VaultViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Empêche les captures d'écran et l'aperçu dans le sélecteur de tâches.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            CrypteryTheme {
                val status = vm.status
                when (status) {
                    LockStatus.SETUP, LockStatus.LOCKED -> LockScreen(
                        setupMode = status == LockStatus.SETUP,
                        error = vm.error,
                        busy = vm.busy,
                        pendingCount = vm.pendingShareCount,
                        onSubmit = { pin -> vm.submitPin(pin) }
                    )

                    LockStatus.UNLOCKED -> {
                        val repo = vm.repo
                        if (repo == null) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        } else {
                            VaultRoot(vm = vm, repo = repo)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * « Partager vers Cryptery » : une ou plusieurs images / vidéos arrivent en
     * ACTION_SEND(_MULTIPLE). Elles sont mises en file et importées après
     * déverrouillage (ou tout de suite si le coffre est déjà ouvert).
     */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return
        android.util.Log.i("Cryptery", "handleIntent action=$action")

        val uris = ArrayList<Uri>()
        if (action == Intent.ACTION_SEND) {
            val single: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (single != null) uris.add(single)
        } else {
            val many: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            if (many != null) uris.addAll(many)
        }

        // Tentative de permission persistante (si l'app source l'a accordée).
        if (intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
            for (uri in uris) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                    // Permission temporaire : suffisante dans la session en cours.
                }
            }
        }

        intent.removeExtra(Intent.EXTRA_STREAM)
        android.util.Log.i("Cryptery", "handleIntent $action -> ${uris.size} uri(s)")
        if (uris.isNotEmpty()) vm.addSharedUris(uris, intent.type)
    }

    /** Delai de verrouillage automatique : -1 = jamais, 0 = immediat, sinon ms. */
    private fun autoLockMs(): Long {
        val seconds = getSharedPreferences("cryptery_settings", MODE_PRIVATE)
            .getLong("auto_lock_seconds", 0L)
        return when {
            seconds < 0L -> -1L
            seconds == 0L -> 0L
            else -> seconds * 1000L
        }
    }

    private var backgroundAt = 0L

    override fun onStart() {
        super.onStart()
        // Au retour d'un sélecteur système, la levée du blocage est terminée :
        // on réarme le verrouillage automatique.
        LockGuard.end()
        if (backgroundAt > 0L) {
            val limit = autoLockMs()
            val away = android.os.SystemClock.elapsedRealtime() - backgroundAt
            if (limit >= 0L && away >= limit) vm.lock()
            backgroundAt = 0L
        }
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations || LockGuard.suppressed) return
        val limit = autoLockMs()
        if (limit == 0L) {
            vm.lock()
            backgroundAt = 0L
        } else {
            // On ne verrouille pas tout de suite : on retient l'heure de sortie.
            backgroundAt = android.os.SystemClock.elapsedRealtime()
        }
    }
}
