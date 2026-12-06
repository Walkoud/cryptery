package com.cryptery.vault.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.cryptery.vault.crypto.VaultReader
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Montage vidéo 100 % local (Media3 Transformer) :
 * concaténation, découpe (trim) et ré-encodage, directement depuis le coffre chiffré.
 *
 * Les sources ne sont jamais écrites en clair sur le disque : le Transformer lit les
 * fichiers du coffre via [VaultDataSource], comme le lecteur vidéo.
 */
@UnstableApi
class VideoComposer(
    private val context: Context,
    private val opener: (String) -> VaultReader?
) {

    /** Un extrait : média source + fenêtre [startMs, endMs]. */
    data class Clip(val mediaId: String, val startMs: Long, val endMs: Long)

    private class NoImageLoader : BitmapLoader {
        override fun supportsMimeType(mimeType: String): Boolean = false

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
            Futures.immediateFailedFuture(UnsupportedOperationException("images non prises en charge"))

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
            Futures.immediateFailedFuture(UnsupportedOperationException("images non prises en charge"))
    }

    var isRunning: Boolean = false
        private set

    /**
     * Rend [clips] (dans l'ordre de la liste) dans [outFile].
     * @param onProgress progression 0..1
     */
    suspend fun compose(
        clips: List<Clip>,
        outFile: File,
        onProgress: (Float) -> Unit
    ) = withContext(Dispatchers.Main.immediate) {
        require(clips.isNotEmpty()) { "Aucun extrait à monter" }

        val mediaSourceFactory = DefaultMediaSourceFactory(VaultDataSourceFactory(opener))
        val assetLoaderFactory = DefaultAssetLoaderFactory(
            context,
            DefaultDecoderFactory(context),
            Clock.DEFAULT,
            mediaSourceFactory,
            NoImageLoader()
        )

        val result = CompletableDeferred<Throwable?>()
        val transformer = Transformer.Builder(context)
            .setAssetLoaderFactory(assetLoaderFactory)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    result.complete(null)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    result.complete(exportException)
                }
            })
            .build()

        val edited = clips.map { clip ->
            val clipping = ExoMediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(clip.startMs.coerceAtLeast(0L))
                .apply {
                    if (clip.endMs > clip.startMs) setEndPositionMs(clip.endMs)
                }
                .build()
            val media = ExoMediaItem.Builder()
                .setUri("vault://media/${clip.mediaId}")
                .setClippingConfiguration(clipping)
                .build()
            EditedMediaItem.Builder(media).build()
        }

        outFile.parentFile?.mkdirs()
        if (outFile.exists()) outFile.delete()

        val composition = Composition.Builder(EditedMediaItemSequence(edited)).build()
        val holder = ProgressHolder()
        isRunning = true
        transformer.start(composition, outFile.absolutePath)

        val poller = launch {
            while (true) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(holder.progress / 100f)
                }
                delay(200)
            }
        }

        try {
            val error = result.await()
            if (error != null) throw error
            onProgress(1f)
        } finally {
            isRunning = false
            poller.cancel()
            if (result.isActive) {
                try {
                    transformer.cancel()
                } catch (_: Exception) {
                }
            }
        }
    }
}
