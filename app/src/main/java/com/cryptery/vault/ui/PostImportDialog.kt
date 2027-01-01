package com.cryptery.vault.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.Album

/**
 * Assistant affiché juste après un import : tags, album, et suppression optionnelle
 * des fichiers d'origine (via la confirmation système Android, sans permission).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PostImportDialog(
    count: Int,
    albums: List<Album>,
    suggestions: List<String>,
    canDeleteOriginals: Boolean,
    onApply: (
        tags: List<String>,
        albumId: String?,
        newAlbumName: String?,
        deleteOriginals: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var tagsText by remember { mutableStateOf("") }
    var albumId by remember { mutableStateOf<String?>(null) }
    var showNewAlbum by remember { mutableStateOf(false) }
    var newAlbumName by remember { mutableStateOf("") }
    var deleteOriginals by remember { mutableStateOf(false) }
    var albumMenu by remember { mutableStateOf(false) }

    val selectedAlbumName = albums.firstOrNull { it.id == albumId }?.name

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("$count média${if (count > 1) "s" else ""} ajouté${if (count > 1) "s" else ""} au coffre")
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "Les fichiers sont chiffrés sur l'appareil. Organisez-les maintenant, " +
                        "ou plus tard depuis la galerie.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (séparés par des virgules)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (suggestions.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        suggestions.take(12).forEach { tag ->
                            AssistChip(
                                onClick = {
                                    val current = parseTags(tagsText)
                                    if (!current.contains(tag)) {
                                        tagsText = (current + tag).joinToString(", ")
                                    }
                                },
                                label = { Text(tag, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                var albumSearch by remember { mutableStateOf("") }
                val visibleAlbums = remember(albums, albumSearch) {
                    val q = com.cryptery.vault.data.Search.fold(albumSearch).trim()
                    albums
                        .sortedByDescending { it.createdAt }
                        .filter { q.isEmpty() || com.cryptery.vault.data.Search.fold(it.name).contains(q) }
                }
                TextButton(onClick = { albumMenu = !albumMenu }) {
                    Icon(
                        Icons.Filled.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            showNewAlbum -> "Nouvel album"
                            selectedAlbumName != null -> "Album : $selectedAlbumName"
                            else -> "Ajouter à un album…"
                        },
                        fontSize = 13.sp
                    )
                }
                if (albumMenu) {
                    OutlinedTextField(
                        value = albumSearch,
                        onValueChange = { albumSearch = it },
                        label = { Text("Chercher un album") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showNewAlbum = true
                                    albumId = null
                                    albumMenu = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("＋ Nouvel album…", fontSize = 13.sp)
                        }
                        HorizontalDivider()
                        if (visibleAlbums.isEmpty()) {
                            Text(
                                "Aucun album trouvé",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )
                        }
                        visibleAlbums.forEach { album ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        albumId = album.id
                                        showNewAlbum = false
                                        albumMenu = false
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    album.name,
                                    fontSize = 13.sp,
                                    fontWeight = if (album.id == albumId) androidx.compose.ui.text.font.FontWeight.SemiBold else null
                                )
                            }
                        }
                    }
                }
                if (showNewAlbum) {
                    OutlinedTextField(
                        value = newAlbumName,
                        onValueChange = { newAlbumName = it },
                        label = { Text("Nom du nouvel album") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Le nom de l'album compte comme un tag dans la recherche.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (canDeleteOriginals) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = deleteOriginals,
                            onCheckedChange = { deleteOriginals = it }
                        )
                        Spacer(Modifier.width(4.dp))
                        Column {
                            Text("Supprimer les originaux de ma galerie", fontSize = 12.sp)
                            Text(
                                "Android demandera une confirmation.",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Vos fichiers d'origine ne sont pas modifiés : Cryptery en garde " +
                            "une copie chiffrée.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onApply(
                    parseTags(tagsText),
                    albumId,
                    newAlbumName.takeIf { showNewAlbum && it.isNotBlank() },
                    deleteOriginals
                )
            }) { Text("Appliquer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Plus tard") } }
    )
}
