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

/** Lecture vidéo en flux déchiffré, sans fichier temporaire en clair. */
@Composable
fun VaultVideoPlayer(
    repo: Repo,
    mediaId: String,
    modifier: Modifier = Modifier,
    startPositionMs: Long = 0L
) {
    val context = LocalContext.current
    val player = remember(mediaId, startPositionMs) {
        val factory = DefaultMediaSourceFactory(
            VaultDataSourceFactory { id -> repo.reader(id) }
        )
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(factory)
            .build()
            .apply {
                setMediaItem(ExoMediaItem.fromUri("vault://media/$mediaId"))
                prepare()
                if (startPositionMs > 0L) seekTo(startPositionMs)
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
