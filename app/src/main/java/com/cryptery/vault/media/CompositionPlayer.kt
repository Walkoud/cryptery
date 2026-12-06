package com.cryptery.vault.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.cryptery.vault.data.Repo

/**
 * Aperçu du montage complet **avant** enregistrement : les extraits sont enchaînés
 * dans une playlist ExoPlayer, chacun rogné via ClippingConfiguration.
 * Le rendu n'a donc pas besoin d'être fait pour voir le résultat.
 */
@Composable
fun VaultCompositionPlayer(
    repo: Repo,
    clips: List<VideoComposer.Clip>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val player = remember(clips) {
        val factory = DefaultMediaSourceFactory(
            VaultDataSourceFactory { id -> repo.reader(id) }
        )
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(factory)
            .build()
            .apply {
                setMediaItems(
                    clips.map { clip ->
                        val clipping = ExoMediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clip.startMs.coerceAtLeast(0L))
                            .apply {
                                if (clip.endMs > clip.startMs) setEndPositionMs(clip.endMs)
                            }
                            .build()
                        ExoMediaItem.Builder()
                            .setUri("vault://media/${clip.mediaId}")
                            .setClippingConfiguration(clipping)
                            .build()
                    }
                )
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(player) {
        onDispose {
            try {
                player.release()
            } catch (_: Exception) {
            }
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            }
        },
        modifier = modifier,
        update = { it.player = player }
    )
}
