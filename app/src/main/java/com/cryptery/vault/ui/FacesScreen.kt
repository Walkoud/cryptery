package com.cryptery.vault.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.Album
import com.cryptery.vault.data.Repo
import com.cryptery.vault.data.VaultData
import kotlinx.coroutines.launch

private sealed interface FaceDialog {
    data object AlbumPick : FaceDialog
    data object NewAlbum : FaceDialog
    data object DeleteGroups : FaceDialog
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FacesScreen(
    repo: Repo,
    data: VaultData,
    threshold: Float,
    progress: Pair<Int, Int>?,
    onAnalyze: () -> Unit,
    onThresholdChange: (Float) -> Unit,
    onRecluster: () -> Unit,
    onCreateAlbums: () -> Unit,
    faceEnabled: Boolean,
    onFaceEnabledChange: (Boolean) -> Unit,
    onOpenPerson: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var dialog by remember { mutableStateOf<FaceDialog?>(null) }

    val remaining = data.items.count { !it.facesAnalyzed }
    val persons = remember(data) {
        data.persons.sortedByDescending { p -> data.faces.count { it.personId == p.id } }
    }
    val mediaOfSelection = remember(data, selected) {
        data.faces.filter { f -> f.personId != null && selected.contains(f.personId) }
            .map { it.mediaId }
            .toSet()
    }

    fun toggle(id: String) {
        selected = if (selected.contains(id)) selected - id else selected + id
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Face, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Visages (100 % local)",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text("Activé", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = faceEnabled,
                                onCheckedChange = onFaceEnabledChange
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "$remaining média${if (remaining > 1) "s" else ""} non analysé${if (remaining > 1) "s" else ""} · " +
                                "${data.persons.size} personne${if (data.persons.size > 1) "s" else ""} détectée${if (data.persons.size > 1) "s" else ""}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = {
                                    if (progress.second == 0) 0f
                                    else progress.first.toFloat() / progress.second
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Analyse ${progress.first}/${progress.second}…",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Button(onClick = onAnalyze, enabled = remaining > 0) {
                                Text(if (remaining > 0) "Analyser les visages" else "Tout est analysé")
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Text("Seuil de reconnaissance : ${"%.2f".format(threshold)}", fontSize = 12.sp)
                        Slider(
                            value = threshold,
                            onValueChange = onThresholdChange,
                            valueRange = 0.40f..0.85f
                        )
                        Text(
                            "Plus bas = regroupe plus largement (risque de fusionner deux personnes), " +
                                "plus haut = sépare davantage. Puis « Regrouper à nouveau ».",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onRecluster) {
                                Text("Regrouper à nouveau", fontSize = 12.sp)
                            }
                            OutlinedButton(onClick = onCreateAlbums) {
                                Text("1 album par personne", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (persons.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (selected.isEmpty()) {
                                "Appui long sur une personne pour en sélectionner plusieurs."
                            } else {
                                "${selected.size} personne${if (selected.size > 1) "s" else ""} sélectionnée${if (selected.size > 1) "s" else ""}"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected.isNotEmpty()) {
                            IconButtonSm(Icons.Filled.SelectAll, "Tout sélectionner") {
                                selected = persons.map { it.id }.toSet()
                            }
                            IconButtonSm(Icons.Filled.Close, "Annuler la sélection") {
                                selected = emptySet()
                            }
                        }
                    }
                }
            }

            if (persons.isEmpty()) {
                item {
                    EmptyState(
                        title = "Aucun visage groupé",
                        subtitle = "Lancez l'analyse : la détection et le regroupement se font sur " +
                            "l'appareil, sans internet."
                    )
                }
            } else {
                items(persons, key = { it.id }) { person ->
                    val faceCount = data.faces.count { it.personId == person.id }
                    val mediaCount = data.faces.filter { it.personId == person.id }
                        .map { it.mediaId }.distinct().size
                    val avatarFace = data.faces.firstOrNull { it.personId == person.id }?.id
                    val isSelected = selected.contains(person.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.surface
                            )
                            .then(
                                if (isSelected) {
                                    Modifier.border(
                                        2.dp,
                                        MaterialTheme.colorScheme.primary,
                                        RoundedCornerShape(12.dp)
                                    )
                                } else Modifier
                            )
                            .combinedClickable(
                                onClick = {
                                    if (selected.isEmpty()) onOpenPerson(person.id) else toggle(person.id)
                                },
                                onLongClick = { toggle(person.id) }
                            )
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FaceAvatar(repo, avatarFace, Modifier.size(52.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(person.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(
                                "$mediaCount média${if (mediaCount > 1) "s" else ""} · " +
                                    "$faceCount visage${if (faceCount > 1) "s" else ""}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .size(22.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                                    .padding(4.dp)
                            )
                        } else {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primary,
                                        RoundedCornerShape(50)
                                    )
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(if (selected.isEmpty()) 80.dp else 120.dp)) }
            }
        }

        if (selected.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        FaceAction(Icons.Filled.CallMerge, "Fusionner", enabled = selected.size > 1) {
                            scope.launch {
                                val name = repo.mergePersonsGroup(selected)
                                selected = emptySet()
                                onMessage(
                                    if (name != null) "Groupes fusionnés dans « $name »"
                                    else "Sélectionnez au moins deux groupes"
                                )
                            }
                        }
                        FaceAction(Icons.Filled.Sell, "Taguer") {
                            scope.launch {
                                val n = repo.tagPersonsGroup(selected)
                                selected = emptySet()
                                onMessage(
                                    if (n > 0) "$n personne${if (n > 1) "s" else ""} taguée${if (n > 1) "s" else ""}"
                                    else "Aucune personne nommée dans la sélection"
                                )
                            }
                        }
                        FaceAction(Icons.Filled.Folder, "Album", enabled = mediaOfSelection.isNotEmpty()) {
                            dialog = FaceDialog.AlbumPick
                        }
                        FaceAction(Icons.Filled.Delete, "Supprimer") {
                            dialog = FaceDialog.DeleteGroups
                        }
                    }
                    if (mediaOfSelection.isNotEmpty()) {
                        Text(
                            "${mediaOfSelection.size} média${if (mediaOfSelection.size > 1) "s" else ""} " +
                                "concerné${if (mediaOfSelection.size > 1) "s" else ""}",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    when (dialog) {
        FaceDialog.AlbumPick -> AlbumPickerDialog(
            albums = data.albums.sortedBy { it.name.lowercase() },
            count = mediaOfSelection.size,
            onPick = { album: Album ->
                val ids = mediaOfSelection
                scope.launch {
                    repo.addToAlbum(ids, album.id)
                    selected = emptySet()
                    onMessage("Ajouté à « ${album.name} »")
                }
                dialog = null
            },
            onNewAlbum = { dialog = FaceDialog.NewAlbum },
            onDismiss = { dialog = null }
        )

        FaceDialog.NewAlbum -> TextPromptDialog(
            title = "Nouvel album",
            label = "Nom de l'album",
            confirmLabel = "Créer",
            onConfirm = { name ->
                val ids = mediaOfSelection
                scope.launch {
                    val album = repo.createAlbum(name, ids)
                    selected = emptySet()
                    onMessage(if (album == null) "Nom invalide" else "Album « ${album.name} »")
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        FaceDialog.DeleteGroups -> ConfirmDialog(
            title = "Supprimer ${selected.size} groupe${if (selected.size > 1) "s" else ""} ?",
            text = "Les groupes de visages sont supprimés (les médias restent dans le coffre). " +
                "Une nouvelle analyse peut les recréer.",
            confirmLabel = "Supprimer",
            onConfirm = {
                val ids = selected
                selected = emptySet()
                scope.launch {
                    for (id in ids) repo.deletePerson(id)
                    onMessage("Groupes supprimés")
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        null -> Unit
    }
}

@Composable
private fun FaceAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(22.dp)
        )
        Text(
            label,
            fontSize = 9.sp,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun IconButtonSm(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickableNoRipple(onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(18.dp))
    }
}
