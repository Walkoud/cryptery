package com.cryptery.vault.ui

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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
 * Après une fusion : ranger le montage (tags + album) et proposer de déplacer les
 * clips d'origine dans l'album « trash_edited ».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PostMergeDialog(
    newName: String,
    clipCount: Int,
    albums: List<Album>,
    suggestions: List<String>,
    initialTags: String = "",
    onApply: (
        tags: List<String>,
        albumId: String?,
        newAlbumName: String?,
        trashSources: Boolean,
        stripSourceTags: Boolean,
        stripSourceAlbums: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var tagsText by remember { mutableStateOf(initialTags) }
    var albumId by remember { mutableStateOf<String?>(null) }
    var showNewAlbum by remember { mutableStateOf(false) }
    var newAlbumName by remember { mutableStateOf("") }
    var trashSources by remember { mutableStateOf(clipCount > 0) }
    var stripSourceTags by remember { mutableStateOf(true) }
    var stripSourceAlbums by remember { mutableStateOf(true) }
    var albumMenu by remember { mutableStateOf(false) }

    val selectedAlbumName = albums.firstOrNull { it.id == albumId }?.name

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Montage enregistré") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(newName, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                if (clipCount > 0) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(
                            checked = trashSources,
                            onCheckedChange = { trashSources = it }
                        )
                        Spacer(Modifier.width(4.dp))
                        Column {
                            Text(
                                "Ranger les $clipCount clip${if (clipCount > 1) "s" else ""} " +
                                    "utilisé${if (clipCount > 1) "s" else ""} dans l'album " +
                                    "« trash_edited »",
                                fontSize = 12.sp
                            )
                            Text(
                                "Ils ne sont pas supprimés : ils vont dans cet album pour que " +
                                    "vous puissiez les retrouver (et les supprimer) facilement.",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (trashSources) {
                        Row(verticalAlignment = Alignment.Top) {
                            Checkbox(
                                checked = stripSourceTags,
                                onCheckedChange = { stripSourceTags = it }
                            )
                            Spacer(Modifier.width(4.dp))
                            Column {
                                Text(
                                    "Et leur retirer leurs autres tags",
                                    fontSize = 12.sp
                                )
                                Text(
                                    "Les clips ne garderont que le tag « trash_edited » : " +
                                        "ils ne pollueront plus vos recherches ni vos filtres.",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.Top) {
                            Checkbox(
                                checked = stripSourceAlbums,
                                onCheckedChange = { stripSourceAlbums = it }
                            )
                            Spacer(Modifier.width(4.dp))
                            Column {
                                Text(
                                    "Et les retirer de leurs albums",
                                    fontSize = 12.sp
                                )
                                Text(
                                    "Ils quitteront les albums où ils étaient rangés " +
                                        "(y compris l'album du montage) : ils ne resteront " +
                                        "que dans « trash_edited ».",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                if (initialTags.isNotBlank()) {
                    Text(
                        "Tags repris des clips fusionnés (modifiables) :",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                }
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
                Box {
                    TextButton(onClick = { albumMenu = true }) {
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
                                else -> "Ranger le montage dans un album…"
                            },
                            fontSize = 13.sp
                        )
                    }
                    DropdownMenu(expanded = albumMenu, onDismissRequest = { albumMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("＋ Nouvel album…", fontSize = 13.sp) },
                            onClick = {
                                showNewAlbum = true
                                albumId = null
                                albumMenu = false
                            }
                        )
                        HorizontalDivider()
                        albums.forEach { album ->
                            DropdownMenuItem(
                                text = { Text(album.name, fontSize = 13.sp) },
                                onClick = {
                                    albumId = album.id
                                    showNewAlbum = false
                                    albumMenu = false
                                }
                            )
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
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onApply(
                    parseTags(tagsText),
                    albumId,
                    newAlbumName.takeIf { showNewAlbum && it.isNotBlank() },
                    trashSources,
                    trashSources && stripSourceTags,
                    trashSources && stripSourceAlbums
                )
            }) { Text("Appliquer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Plus tard") } }
    )
}
