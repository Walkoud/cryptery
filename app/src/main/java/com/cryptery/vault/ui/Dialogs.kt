package com.cryptery.vault.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sell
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.Album
import com.cryptery.vault.data.Person

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String = "Confirmer",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, fontSize = 13.sp) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
fun TextPromptDialog(
    title: String,
    label: String,
    initial: String = "",
    confirmLabel: String = "Valider",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

/** Choix du mot de passe de la sauvegarde complète (fichier unique chiffré). */
@Composable
fun BackupPasswordDialog(
    itemCount: Int,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val tooShort = password.length < 4
    val mismatch = confirm.isNotEmpty() && password != confirm
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sauvegarder tout (chiffré)") },
        text = {
            Column {
                Text(
                    "Crée un seul fichier chiffré (AES-256-GCM) contenant les $itemCount " +
                        "médias et toutes les métadonnées : albums, tags, descriptions, " +
                        "personnes et visages. Le fichier est protégé par le mot de passe " +
                        "choisi ci-dessous.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Mot de passe de la sauvegarde") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("Confirmer le mot de passe") },
                    singleLine = true,
                    isError = mismatch,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (mismatch) {
                    Text(
                        "Les mots de passe ne correspondent pas",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                } else if (tooShort && password.isNotEmpty()) {
                    Text(
                        "4 caractères minimum",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password) },
                enabled = !tooShort && password == confirm
            ) { Text("Sauvegarder") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

/** Mot de passe d'une sauvegarde à restaurer. */
@Composable
fun RestorePasswordDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restaurer une sauvegarde") },
        text = {
            Column {
                Text(
                    "ATTENTION : le contenu actuel du coffre (médias, albums, tags, " +
                        "personnes) sera remplacé par celui de la sauvegarde. Entrez le mot " +
                        "de passe choisi lors de la création du fichier .cryptery.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Mot de passe de la sauvegarde") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password) },
                enabled = password.isNotEmpty()
            ) { Text("Restaurer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

/** Ajout / retrait de tags en masse sur la sélection. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagDialog(
    count: Int,
    suggestions: List<String>,
    onSubmit: (add: List<String>, remove: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var add by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tags · $count média${if (count > 1) "s" else ""}") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = add,
                    onValueChange = { add = it },
                    label = { Text("Ajouter (séparés par des virgules)") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (suggestions.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Tags existants", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        suggestions.forEach { tag ->
                            AssistChip(
                                onClick = {
                                    val current = parseTags(add)
                                    add = if (current.contains(tag)) add else (current + tag).joinToString(", ")
                                },
                                label = { Text(tag, fontSize = 11.sp) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = remove,
                    onValueChange = { remove = it },
                    label = { Text("Retirer (séparés par des virgules)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSubmit(parseTags(add), parseTags(remove))
            }) { Text("Appliquer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
fun DescriptionDialog(
    count: Int,
    onSubmit: (text: String, append: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    var append by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Description · $count média${if (count > 1) "s" else ""}") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Description") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 110.dp),
                    maxLines = 6
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = append, onCheckedChange = { append = it })
                    Spacer(Modifier.width(6.dp))
                    Text("Ajouter à la description existante", fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(text, append) }) { Text("Appliquer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
fun AlbumPickerDialog(
    albums: List<Album>,
    count: Int,
    onPick: (Album) -> Unit,
    onNewAlbum: () -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val visibleAlbums = remember(albums, search) {
        val q = com.cryptery.vault.data.Search.fold(search).trim()
        albums
            .sortedByDescending { it.createdAt }
            .filter { q.isEmpty() || com.cryptery.vault.data.Search.fold(it.name).contains(q) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Album · $count média${if (count > 1) "s" else ""}") },
        text = {
            Column {
                if (albums.isNotEmpty()) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        label = { Text("Chercher un album") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                }
                // Liste défilante des albums (peut être longue).
                Column(
                    Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (albums.isEmpty()) {
                        Text(
                            "Aucun album pour l'instant.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else if (visibleAlbums.isEmpty()) {
                        Text(
                            "Aucun album trouvé.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                    visibleAlbums.forEach { album ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(album) }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(album.name, fontSize = 14.sp)
                        }
                    }
                }
                HorizontalDivider()
                // Toujours visible, même avec beaucoup d'albums.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNewAlbum() }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Nouvel album…", fontSize = 14.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}

@Composable
fun PersonActionsDialog(
    person: Person,
    mediaCount: Int,
    onRename: () -> Unit,
    onShowMedia: () -> Unit,
    onTagWithName: () -> Unit,
    onAlbumWithName: () -> Unit,
    onMerge: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(person.name) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "$mediaCount média${if (mediaCount > 1) "s" else ""} associé${if (mediaCount > 1) "s" else ""} à ce visage.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                DialogAction(Icons.Filled.Person, "Renommer la personne", onRename)
                DialogAction(Icons.Filled.Face, "Voir ses médias", onShowMedia)
                DialogAction(Icons.Filled.Sell, "Taguer avec son nom", onTagWithName)
                DialogAction(Icons.Filled.Folder, "Créer un album à son nom", onAlbumWithName)
                DialogAction(Icons.Filled.CallMerge, "Fusionner avec…", onMerge)
                DialogAction(Icons.Filled.Delete, "Supprimer ce groupe", onDelete)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}

@Composable
fun MergeDialog(
    from: Person,
    persons: List<Person>,
    onMerge: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fusionner « ${from.name} » avec") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                if (persons.isEmpty()) {
                    Text("Aucun autre groupe disponible.", fontSize = 13.sp)
                }
                persons.forEach { other ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onMerge(other.id) }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(other.name, fontSize = 14.sp, fontWeight = FontWeight.Normal)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
private fun DialogAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 14.sp)
    }
}
