package com.cryptery.vault.media

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.cryptery.vault.crypto.VaultReader
import java.io.IOException

/**
 * Permet à ExoPlayer de lire une vidéo directement depuis le conteneur chiffré,
 * sans jamais écrire de fichier en clair sur le disque.
 */
class VaultDataSource(private val opener: (String) -> VaultReader?) : BaseDataSource(false) {

    private var reader: VaultReader? = null
    private var uri: Uri? = null
    private var position = 0L
    private var remaining = 0L
    private var started = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val id = dataSpec.uri.lastPathSegment ?: throw IOException("identifiant manquant")
        val r = opener(id) ?: throw IOException("média introuvable dans le coffre")
        reader = r
        uri = dataSpec.uri
        position = dataSpec.position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            (r.plainSize - position).coerceAtLeast(0L)
        } else {
            dataSpec.length
        }
        started = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), remaining).toInt()
        val read = reader?.readAt(position, buffer, offset, toRead) ?: -1
        if (read <= 0) return C.RESULT_END_OF_INPUT
        position += read
        remaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        try {
            reader?.close()
        } catch (_: Exception) {
        }
        reader = null
        uri = null
        position = 0L
        remaining = 0L
        if (started) {
            started = false
            transferEnded()
        }
    }
}

class VaultDataSourceFactory(
    private val opener: (String) -> VaultReader?
) : DataSource.Factory {
    override fun createDataSource(): DataSource = VaultDataSource(opener)
}
