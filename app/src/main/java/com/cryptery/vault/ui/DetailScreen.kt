package com.cryptery.vault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.MediaItem
import com.cryptery.vault.data.Repo
import com.cryptery.vault.data.VaultData
import com.cryptery.vault.data.formatDuration
import com.cryptery.vault.data.formatSize
import com.cryptery.vault.media.VaultVideoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DetailScreen(
    repo: Repo,
    data: VaultData,
    items: List<MediaItem>,
    initialId: String,
    onClose: () -> Unit,
    onEditTags: (String) -> Unit,
    onEditDescription: (String) -> Unit,
    onAddToAlbum: (String) -> Unit,
    onDelete: (String) -> Unit,
    onExport: (String) -> Unit,
    onEditVideo: (String) -> Unit,
    onExtractFrame: (String) -> Unit,
    onPersonClick: (String) -> Unit,
    onOpenAlbum: (String) -> Unit
) {
    if (items.isEmpty()) {
        onClose()
        return
    }
    val startIndex = items.indexOfFirst { it.id == initialId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startIndex) { items.size }
    val scope = rememberCoroutineScope()
    val current = items.getOrNull(pagerState.currentPage) ?: items.first()
    // Pour une vidéo, le panneau d'infos reste fermé par défaut : il masquerait les
    // contrôles du lecteur. Il s'ouvre avec le bouton « Infos ».
    var showInfo by remember(current.id) { mutableStateOf(!current.isVideo) }
    // Plein ecran : un tap sur l'image masque la barre du haut et le panneau d'infos.
    var immersive by remember(current.id) { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            if (item.isVideo) {
                VaultVideoPlayer(repo, item.id, Modifier.fillMaxSize())
            } else {
                val bmp by produceState<ImageBitmap?>(initialValue = null, item.id) {
                    value = withContext(Dispatchers.IO) {
                        repo.store.image(item.id, 2400)?.asImageBitmap()
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = null,
                            indication = null
                        ) {
                            showInfo = false
                            immersive = !immersive
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val image = bmp
                    if (image == null) {
                        Text("Déchiffrement…", color = Color.White, fontSize = 13.sp)
                    } else {
                        androidx.compose.foundation.Image(
                            bitmap = image,
                            contentDescription = item.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        if (!immersive) Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0x99000000))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Retour", tint = Color.White)
            }
            Text(
                current.name,
                color = Color.White,
                fontSize = 13.sp,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onEditTags(current.id) }) {
                Icon(Icons.Filled.Sell, contentDescription = "Tags", tint = Color.White)
            }
            IconButton(onClick = { onEditDescription(current.id) }) {
                Icon(Icons.Filled.Edit, contentDescription = "Description", tint = Color.White)
            }
            IconButton(onClick = { showInfo = !showInfo }) {
                Icon(Icons.Filled.Info, contentDescription = "Infos", tint = Color.White)
            }
        }

        if (showInfo && !immersive) {
            Surface(
                color = Color(0xCC0A0E16),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        current.name,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${pagerState.currentPage + 1}/${items.size}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append(formatSize(current.size))
                        if (current.width > 0) append(" • ${current.width}×${current.height}")
                        if (current.isVideo) append(" • ${formatDuration(current.durationMs)}")
                        append(" • ")
                        append(
                            SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                                .format(Date(current.dateMs))
                        )
                        if (current.takenAt > 0L &&
                            kotlin.math.abs(current.addedAt - current.takenAt) > 86_400_000L
                        ) {
                            append(" · importé le ")
                            append(
                                SimpleDateFormat("dd/MM/yy", Locale.getDefault())
                                    .format(Date(current.addedAt))
                            )
                        }
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (current.description.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(current.description, fontSize = 13.sp)
                }

                if (current.tags.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    TagChips(
                        tags = current.tags,
                        onRemove = { tag ->
                            scope.launch { repo.removeTags(setOf(current.id), listOf(tag)) }
                        }
                    )
                }

                val persons = remember(data, current.id) {
                    data.faces.filter { it.mediaId == current.id }
                        .mapNotNull { f -> data.persons.firstOrNull { it.id == f.personId } }
                        .distinctBy { it.id }
                }
                if (persons.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        persons.forEach { person ->
                            Row(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                    .clickableNoRipple { onPersonClick(person.id) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(Modifier.size(4.dp))
                                Text(person.name, fontSize = 11.sp)
                            }
                        }
                    }
                }

                val albums = remember(data, current.id) {
                    current.albumIds.mapNotNull { id -> data.albums.firstOrNull { it.id == id } }
                }
                if (albums.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        albums.forEach { album ->
                            Row(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                    .clickableNoRipple { onOpenAlbum(album.id) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(Modifier.size(4.dp))
                                Text(album.name, fontSize = 11.sp)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DetailAction(Icons.Filled.Sell, "Tags") { onEditTags(current.id) }
                    DetailAction(Icons.Filled.Folder, "Album") { onAddToAlbum(current.id) }
                    if (current.isVideo) {
                        DetailAction(Icons.Filled.Movie, "Éditer") { onEditVideo(current.id) }
                    }
                    DetailAction(Icons.Filled.PhotoCamera, "Dernière image") {
                        onExtractFrame(current.id)
                    }
                    DetailAction(Icons.Filled.Download, "Exporter") { onExport(current.id) }
                    DetailAction(Icons.Filled.Delete, "Supprimer") { onDelete(current.id) }
                }
                Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun DetailAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickableNoRipple(onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
