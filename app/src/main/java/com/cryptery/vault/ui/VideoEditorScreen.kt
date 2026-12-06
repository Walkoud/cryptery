package com.cryptery.vault.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.MediaItem
import com.cryptery.vault.data.Repo
import com.cryptery.vault.data.formatDuration
import com.cryptery.vault.media.VaultCompositionPlayer
import com.cryptery.vault.media.VaultVideoPlayer
import com.cryptery.vault.media.VideoComposer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Un extrait dans le montage : média source + fenêtre [startMs, endMs]. */
data class EditClip(
    val mediaId: String,
    val name: String,
    val durationMs: Long,
    val startMs: Long = 0L,
    val endMs: Long = durationMs,
    val key: String = UUID.randomUUID().toString()
) {
    val clipDurationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

private const val MIN_CLIP_MS = 300L

/**
 * Aperçu d'une image de la vidéo à un instant donné, déchiffrée à la volée.
 * Débounce court : pendant le glissement, seules quelques images sont décodées.
 */
@Composable
fun FramePreview(
    repo: Repo,
    mediaId: String,
    atMs: Long,
    modifier: Modifier = Modifier,
    bucketMs: Long = 150L
) {
    val bucket = atMs.coerceAtLeast(0L) / bucketMs
    val bmp by produceState<ImageBitmap?>(initialValue = null, mediaId, bucket) {
        delay(70)
        value = withContext(Dispatchers.IO) {
            repo.store.videoFrame(mediaId, bucket * bucketMs, precise = true)?.asImageBitmap()
        }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val image = bmp
        if (image != null) {
            androidx.compose.foundation.Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
        }
    }
}

/**
 * Éditeur vidéo : réordonner, rogner (trim), couper (split) puis fusionner en une
 * nouvelle vidéo chiffrée. Aucune connexion réseau, aucun fichier en clair permanent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoEditorScreen(
    repo: Repo,
    clips: List<EditClip>,
    itemsById: Map<String, MediaItem>,
    onClipsChange: (List<EditClip>) -> Unit,
    onClose: () -> Unit,
    onMerged: (MediaItem) -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var rendering by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var splitTarget by remember { mutableStateOf<EditClip?>(null) }
    var playingClip by remember { mutableStateOf<EditClip?>(null) }
    var showPreview by remember { mutableStateOf(false) }
    // Position de l'aperçu par extrait (suit le curseur manipulé).
    val previewPos = remember { mutableStateMapOf<String, Long>() }

    BackHandler(enabled = !rendering) { onClose() }

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target < 0 || target > clips.lastIndex) return
        val list = clips.toMutableList()
        val item = list.removeAt(index)
        list.add(target, item)
        onClipsChange(list)
    }

    fun update(clip: EditClip, newStart: Long, newEnd: Long) {
        val safeStart = newStart.coerceIn(0L, (clip.durationMs - MIN_CLIP_MS).coerceAtLeast(0L))
        val safeEnd = newEnd.coerceIn(safeStart + MIN_CLIP_MS, clip.durationMs)
        onClipsChange(
            clips.map { if (it.key == clip.key) it.copy(startMs = safeStart, endMs = safeEnd) else it }
        )
    }

    fun startRender() {
        if (rendering || clips.isEmpty()) return
        rendering = true
        progress = 0f
        scope.launch {
            val outcome = runCatching {
                repo.renderComposition(
                    clips = clips.map { VideoComposer.Clip(it.mediaId, it.startMs, it.endMs) }
                ) { p -> progress = p }
            }
            rendering = false
            outcome.fold(
                onSuccess = { item ->
                    if (item != null) onMerged(item) else onMessage("Le montage a échoué")
                },
                onFailure = { error ->
                    onMessage("Montage impossible : ${error.message ?: "erreur inconnue"}")
                }
            )
        }
    }

    val totalMs = clips.sumOf { it.clipDurationMs }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(onClick = onClose, enabled = !rendering) {
                        Icon(Icons.Filled.Close, contentDescription = "Fermer l'éditeur")
                    }
                },
                title = {
                    Column {
                        Text("Montage", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(
                            "${clips.size} extrait${if (clips.size > 1) "s" else ""} · ${formatDuration(totalMs)}",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { startRender() }, enabled = !rendering && clips.isNotEmpty()) {
                        Icon(Icons.Filled.Check, contentDescription = "Fusionner")
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(12.dp)) {
                    if (rendering) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Fusion en cours… ${(progress * 100).toInt()} %",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { showPreview = true },
                                enabled = clips.isNotEmpty(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Aperçu", fontSize = 13.sp)
                            }
                            Button(
                                onClick = { startRender() },
                                enabled = clips.isNotEmpty(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Filled.Movie,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Fusionner${if (clips.size > 1) " (${clips.size})" else ""}",
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    "Ordre de lecture : du plus ancien au plus récent (modifiable avec ↑ ↓). " +
                        "Faites glisser un curseur : la vignette montre l'instant choisi. Touchez la " +
                        "vignette pour lire la vidéo. " +
                        "✂ coupe l'extrait à l'endroit sélectionné. La vidéo d'origine n'est pas " +
                        "modifiée : le montage est enregistré comme un nouveau média chiffré.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            itemsIndexed(clips, key = { _, clip -> clip.key }) { index, clip ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(width = 104.dp, height = 62.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !rendering) { playingClip = clip }
                            ) {
                                val pos = previewPos[clip.key] ?: clip.startMs
                                FramePreview(repo, clip.mediaId, pos, Modifier.fillMaxSize())
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = "Lire la vidéo",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(26.dp)
                                        .background(Color(0x88000000), CircleShape)
                                        .padding(2.dp)
                                )
                                Text(
                                    formatDuration(pos),
                                    fontSize = 9.sp,
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .background(Color(0x99000000))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${index + 1}. ${clip.name}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                                Text(
                                    "${formatDuration(clip.startMs)} → ${formatDuration(clip.endMs)}" +
                                        "  (${formatDuration(clip.clipDurationMs)})",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { move(index, -1) },
                                enabled = !rendering && index > 0
                            ) {
                                Icon(
                                    Icons.Filled.ArrowUpward,
                                    contentDescription = "Monter",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { move(index, 1) },
                                enabled = !rendering && index < clips.lastIndex
                            ) {
                                Icon(
                                    Icons.Filled.ArrowDownward,
                                    contentDescription = "Descendre",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        RangeSlider(
                            value = clip.startMs.toFloat()..clip.endMs.toFloat(),
                            onValueChange = { range ->
                                val newStart = range.start.toLong()
                                val newEnd = range.endInclusive.toLong()
                                // On suit le curseur qui a bougé pour l'aperçu.
                                previewPos[clip.key] =
                                    if (newStart != clip.startMs) newStart else newEnd
                                update(clip, newStart, newEnd)
                            },
                            valueRange = 0f..clip.durationMs.toFloat().coerceAtLeast(MIN_CLIP_MS.toFloat()),
                            enabled = !rendering && clip.durationMs > MIN_CLIP_MS
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    previewPos[clip.key] =
                                        clip.startMs + clip.clipDurationMs / 2
                                    splitTarget = clip
                                },
                                enabled = !rendering && clip.clipDurationMs > 2 * MIN_CLIP_MS
                            ) {
                                Icon(
                                    Icons.Filled.ContentCut,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Couper", fontSize = 12.sp)
                            }
                            TextButton(
                                onClick = { onClipsChange(clips.filter { it.key != clip.key }) },
                                enabled = !rendering
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Retirer", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }

    if (showPreview) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showPreview = false },
            title = { Text("Aperçu du montage") },
            text = {
                Column {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black)
                    ) {
                        VaultCompositionPlayer(
                            repo = repo,
                            clips = clips.map { VideoComposer.Clip(it.mediaId, it.startMs, it.endMs) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${clips.size} extrait${if (clips.size > 1) "s" else ""} enchaîné${if (clips.size > 1) "s" else ""}, " +
                            "durée ${formatDuration(totalMs)}. Lecture directe depuis le coffre, " +
                            "rien n'est encore enregistré.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPreview = false }) { Text("Fermer") }
            }
        )
    }

    val playing = playingClip
    if (playing != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { playingClip = null },
            title = { Text("Lecture · ${playing.name}") },
            text = {
                Column {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black)
                    ) {
                        VaultVideoPlayer(
                            repo = repo,
                            mediaId = playing.mediaId,
                            modifier = Modifier.fillMaxSize(),
                            startPositionMs = playing.startMs
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Lecture depuis ${formatDuration(playing.startMs)} " +
                            "(début de cet extrait) — les curseurs de rognage ne changent pas.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { playingClip = null }) { Text("Fermer") }
            }
        )
    }

    val target = splitTarget
    if (target != null) {
        SplitDialog(
            repo = repo,
            clip = target,
            onSplit = { pointMs ->
                val point = pointMs.coerceIn(
                    target.startMs + MIN_CLIP_MS,
                    target.endMs - MIN_CLIP_MS
                )
                val first = target.copy(endMs = point, key = UUID.randomUUID().toString())
                val second = target.copy(startMs = point, key = UUID.randomUUID().toString())
                val index = clips.indexOfFirst { it.key == target.key }
                val list = clips.toMutableList()
                if (index >= 0) {
                    list.removeAt(index)
                    list.add(index, first)
                    list.add(index + 1, second)
                }
                previewPos.remove(target.key)
                onClipsChange(list)
                splitTarget = null
            },
            onDismiss = { splitTarget = null }
        )
    }
}

@Composable
private fun SplitDialog(
    repo: Repo,
    clip: EditClip,
    onSplit: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var position by remember {
        mutableStateOf((clip.startMs + clip.clipDurationMs / 2).toFloat())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Couper l'extrait") },
        text = {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    FramePreview(
                        repo = repo,
                        mediaId = clip.mediaId,
                        atMs = position.toLong(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                    )
                    Text(
                        "Image à ${formatDuration(position.toLong())}",
                        fontSize = 10.sp,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .background(Color(0x99000000))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Slider(
                    value = position,
                    onValueChange = { position = it },
                    valueRange = clip.startMs.toFloat()..clip.endMs.toFloat()
                )
                Text(
                    "Point de coupe : ${formatDuration(position.toLong())} — faites glisser pour " +
                        "voir l'image exacte. Deux extraits seront créés ; réordonnez-les ou " +
                        "retirez-en un.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSplit(position.toLong()) }) { Text("Couper ici") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}
