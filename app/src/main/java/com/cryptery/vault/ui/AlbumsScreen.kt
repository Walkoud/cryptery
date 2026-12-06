package com.cryptery.vault.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.MediaItem
import com.cryptery.vault.data.Repo
import com.cryptery.vault.data.VaultData

/** Un « album de tags » : tous les médias portant ce tag. */
data class TagGroup(val tag: String, val count: Int, val cover: MediaItem?)

@Composable
fun AlbumsScreen(
    repo: Repo,
    data: VaultData,
    onOpenAlbum: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onCreate: () -> Unit,
    onOpenTag: (String) -> Unit,
    onRenameTag: (String) -> Unit,
    onDeleteTag: (String) -> Unit
) {
    val tagGroups = remember(data) {
        val byTag = LinkedHashMap<String, MutableList<MediaItem>>()
        for (item in data.items.sortedByDescending { it.dateMs }) {
            for (tag in item.tags) {
                byTag.getOrPut(tag) { mutableListOf() }.add(item)
            }
        }
        byTag.entries
            .map { TagGroup(it.key, it.value.size, it.value.firstOrNull()) }
            .sortedWith(compareByDescending<TagGroup> { it.count }
                .thenBy { it.tag.lowercase() })
    }

    var mode by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = mode,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Tab(
                selected = mode == 0,
                onClick = { mode = 0 },
                text = {
                    Text(
                        "Albums (${data.albums.size})",
                        fontSize = 13.sp,
                        fontWeight = if (mode == 0) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            )
            Tab(
                selected = mode == 1,
                onClick = { mode = 1 },
                text = {
                    Text(
                        "Tags (${tagGroups.size})",
                        fontSize = 13.sp,
                        fontWeight = if (mode == 1) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            )
        }

        if (mode == 0) {
            AlbumList(
                repo = repo,
                data = data,
                onOpenAlbum = onOpenAlbum,
                onRename = onRename,
                onDelete = onDelete,
                onCreate = onCreate
            )
        } else {
            TagList(
                repo = repo,
                groups = tagGroups,
                onOpenTag = onOpenTag,
                onRenameTag = onRenameTag,
                onDeleteTag = onDeleteTag
            )
        }
    }
}

@Composable
private fun AlbumList(
    repo: Repo,
    data: VaultData,
    onOpenAlbum: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
    onCreate: () -> Unit
) {
    if (data.albums.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(32.dp)
            ) {
                Text("Aucun album", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Rangez vos médias par thème, voyage, personne… Le nom de l'album " +
                        "compte aussi comme mot-clé dans la recherche.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onCreate) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Nouvel album")
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${data.albums.size} album${if (data.albums.size > 1) "s" else ""}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    // Bouton toujours accessible, même avec beaucoup d'albums.
                    Button(
                        onClick = onCreate,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Nouvel album", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Le nom d'un album compte comme un tag dans la recherche.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(data.albums.sortedByDescending { it.createdAt }, key = { it.id }) { album ->
            val items = remember(data, album.id) {
                data.items.filter { album.id in it.albumIds }.sortedByDescending { it.dateMs }
            }
            var menu by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { onOpenAlbum(album.id) }
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val cover: MediaItem? = items.firstOrNull()
                        ?: album.coverId?.let { cid -> data.items.firstOrNull { it.id == cid } }
                    if (cover != null) {
                        MediaThumb(repo, cover, Modifier.fillMaxSize(), showBadge = false)
                    } else {
                        Icon(Icons.Filled.Folder, contentDescription = null)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(album.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        "${items.size} média${if (items.size > 1) "s" else ""}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Options")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Renommer") },
                            onClick = {
                                menu = false
                                onRename(album.id)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Supprimer l'album") },
                            onClick = {
                                menu = false
                                onDelete(album.id)
                            }
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun TagList(
    repo: Repo,
    groups: List<TagGroup>,
    onOpenTag: (String) -> Unit,
    onRenameTag: (String) -> Unit,
    onDeleteTag: (String) -> Unit
) {
    if (groups.isEmpty()) {
        EmptyState(
            title = "Aucun tag",
            subtitle = "Ajoutez des tags depuis la sélection multiple ou après un import : " +
                "chaque tag devient ici un album automatique."
        )
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                "Chaque tag est un album automatique : un média peut être dans plusieurs tags. " +
                    "Les tags se modifient depuis la sélection ou ici via ⋮.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(groups, key = { it.tag }) { group ->
            var menu by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { onOpenTag(group.tag) }
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val cover = group.cover
                    if (cover != null) {
                        MediaThumb(repo, cover, Modifier.fillMaxSize(), showBadge = false)
                    } else {
                        Icon(Icons.Filled.Sell, contentDescription = null)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(group.tag, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        "${group.count} média${if (group.count > 1) "s" else ""}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Options")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Voir les médias") },
                            onClick = {
                                menu = false
                                onOpenTag(group.tag)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Renommer le tag") },
                            onClick = {
                                menu = false
                                onRenameTag(group.tag)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Supprimer le tag") },
                            onClick = {
                                menu = false
                                onDeleteTag(group.tag)
                            }
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}
