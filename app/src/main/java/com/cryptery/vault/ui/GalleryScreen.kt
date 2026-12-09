package com.cryptery.vault.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.Filters
import com.cryptery.vault.data.KindFilter
import com.cryptery.vault.data.MediaItem
import com.cryptery.vault.data.Person
import com.cryptery.vault.data.Repo
import com.cryptery.vault.data.SortOrder

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    repo: Repo,
    items: List<MediaItem>,
    totalCount: Int,
    filters: Filters,
    allTags: List<String>,
    persons: List<Person>,
    albumName: String?,
    personName: String?,
    selection: Set<String>,
    groupByDay: Boolean = true,
    gridSize: Int = 1,
    hiddenCount: Int = 0,
    showHidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    gridState: LazyGridState = rememberLazyGridState(),
    onFiltersChange: (Filters) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSetSelected: (String, Boolean) -> Unit,
    onOpen: (String) -> Unit
) {
    var tagMenu by remember { mutableStateOf(false) }
    var kindMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val cells = remember(items, groupByDay) { buildGridCells(items, groupByDay) }
    val scope = rememberCoroutineScope()

    // Sélection par glissement : on garde le doigt appuyé, puis on fait glisser
    // sur les médias voisins (comme dans la galerie Android).
    val itemRects = remember { mutableStateMapOf<String, Rect>() }
    var gridOrigin by remember { mutableStateOf(Offset.Zero) }
    val liveSelection by rememberUpdatedState(selection)
    val liveSetSelected by rememberUpdatedState(onSetSelected)
    val visited = remember { mutableSetOf<String>() }
    var dragAdds by remember { mutableStateOf(true) }

    fun itemAt(windowPos: Offset): String? =
        itemRects.entries.firstOrNull { it.value.contains(windowPos) }?.key

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = filters.query,
            onValueChange = { onFiltersChange(filters.copy(query = it)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            singleLine = true,
            placeholder = { Text("Rechercher : nom, tag, album, description, personne", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (filters.query.isNotEmpty()) {
                    IconButton(onClick = { onFiltersChange(filters.copy(query = "")) }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Effacer")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = RoundedCornerShape(14.dp)
        )

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box {
                AssistChip(
                    onClick = { tagMenu = true },
                    label = {
                        Text(
                            if (filters.tags.isEmpty()) "Tags" else "Tags (${filters.tags.size})",
                            fontSize = 12.sp
                        )
                    }
                )
                DropdownMenu(expanded = tagMenu, onDismissRequest = { tagMenu = false }) {
                    if (allTags.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("Aucun tag pour l'instant", fontSize = 13.sp) },
                            onClick = { tagMenu = false }
                        )
                    }
                    allTags.forEach { tag ->
                        val checked = filters.tags.contains(tag)
                        DropdownMenuItem(
                            text = { Text(tag, fontSize = 13.sp) },
                            leadingIcon = {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        val next = if (checked) filters.tags - tag else filters.tags + tag
                                        onFiltersChange(filters.copy(tags = next))
                                    }
                                )
                            },
                            onClick = {
                                val next = if (checked) filters.tags - tag else filters.tags + tag
                                onFiltersChange(filters.copy(tags = next))
                            }
                        )
                    }
                }
            }

            Box {
                AssistChip(
                    onClick = { kindMenu = true },
                    label = { Text(filters.kind.label, fontSize = 12.sp) }
                )
                DropdownMenu(expanded = kindMenu, onDismissRequest = { kindMenu = false }) {
                    KindFilter.entries.forEach { kind ->
                        DropdownMenuItem(
                            text = { Text(kind.label, fontSize = 13.sp) },
                            trailingIcon = if (filters.kind == kind) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                onFiltersChange(filters.copy(kind = kind))
                                kindMenu = false
                            }
                        )
                    }
                }
            }

            Box {
                AssistChip(
                    onClick = { sortMenu = true },
                    label = { Text(filters.sort.label, fontSize = 12.sp) }
                )
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    SortOrder.entries.forEach { sort ->
                        DropdownMenuItem(
                            text = { Text(sort.label, fontSize = 13.sp) },
                            trailingIcon = if (filters.sort == sort) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                onFiltersChange(filters.copy(sort = sort))
                                sortMenu = false
                            }
                        )
                    }
                }
            }

            AssistChip(
                onClick = { showFilters = true },
                label = {
                    Text(
                        if (filters.activeCount > 0) "Filtres (${filters.activeCount})" else "Filtres",
                        fontSize = 12.sp
                    )
                }
            )

            if (albumName != null) {
                InputChip(
                    selected = true,
                    onClick = { onFiltersChange(filters.copy(albumId = null)) },
                    label = { Text("Album : $albumName", fontSize = 12.sp) },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.Clear,
                            contentDescription = "Retirer",
                            modifier = Modifier
                                .size(14.dp)
                                .clickableNoRipple { onFiltersChange(filters.copy(albumId = null)) }
                        )
                    }
                )
            }
            if (hiddenCount > 0 || showHidden) {
                AssistChip(
                    onClick = onToggleHidden,
                    label = {
                        Text(
                            if (showHidden) "Masqués affichés" else "$hiddenCount masqué${if (hiddenCount > 1) "s" else ""}",
                            fontSize = 12.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            if (showHidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                )
            }
            if (personName != null) {
                InputChip(
                    selected = true,
                    onClick = { onFiltersChange(filters.copy(personId = null)) },
                    label = { Text("Visage : $personName", fontSize = 12.sp) },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.Clear,
                            contentDescription = "Retirer",
                            modifier = Modifier
                                .size(14.dp)
                                .clickableNoRipple { onFiltersChange(filters.copy(personId = null)) }
                        )
                    }
                )
            }
            val durationLabel = filters.durationLabel
            if (durationLabel != null) {
                InputChip(
                    selected = true,
                    onClick = {
                        onFiltersChange(filters.copy(minDurationMs = 0L, maxDurationMs = 0L))
                    },
                    label = { Text("Vidéo $durationLabel", fontSize = 12.sp) },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.Clear,
                            contentDescription = null,
                            modifier = Modifier
                                .size(14.dp)
                                .clickableNoRipple {
                                    onFiltersChange(
                                        filters.copy(minDurationMs = 0L, maxDurationMs = 0L)
                                    )
                                }
                        )
                    }
                )
            }
            filters.excludedTags.forEach { tag ->
                InputChip(
                    selected = true,
                    onClick = { onFiltersChange(filters.copy(excludedTags = filters.excludedTags - tag)) },
                    label = { Text("≠ $tag", fontSize = 12.sp) },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.Clear,
                            contentDescription = null,
                            modifier = Modifier
                                .size(14.dp)
                                .clickableNoRipple {
                                    onFiltersChange(filters.copy(excludedTags = filters.excludedTags - tag))
                                }
                        )
                    }
                )
            }
            filters.excludedPersonIds.forEach { pid ->
                val name = persons.firstOrNull { it.id == pid }?.name ?: "Visage"
                InputChip(
                    selected = true,
                    onClick = {
                        onFiltersChange(
                            filters.copy(excludedPersonIds = filters.excludedPersonIds - pid)
                        )
                    },
                    label = { Text("≠ $name", fontSize = 12.sp) },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.Clear,
                            contentDescription = null,
                            modifier = Modifier
                                .size(14.dp)
                                .clickableNoRipple {
                                    onFiltersChange(
                                        filters.copy(
                                            excludedPersonIds = filters.excludedPersonIds - pid
                                        )
                                    )
                                }
                        )
                    }
                )
            }
            filters.tags.forEach { tag ->
                InputChip(
                    selected = true,
                    onClick = { onFiltersChange(filters.copy(tags = filters.tags - tag)) },
                    label = { Text(tag, fontSize = 12.sp) },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.Clear,
                            contentDescription = null,
                            modifier = Modifier
                                .size(14.dp)
                                .clickableNoRipple { onFiltersChange(filters.copy(tags = filters.tags - tag)) }
                        )
                    }
                )
            }
        }

        Text(
            "${items.size} / $totalCount médias",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 4.dp)
        )

        if (items.isEmpty()) {
            EmptyState(
                title = if (totalCount == 0) "Coffre vide" else "Aucun résultat",
                subtitle = if (totalCount == 0) {
                    "Touchez le bouton + pour importer des photos et vidéos. Elles seront chiffrées sur l'appareil."
                } else {
                    "Essayez d'autres mots-clés ou retirez des filtres."
                }
            )
        } else {
            Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(
                    minSize = when (gridSize) {
                        0 -> 76.dp
                        2 -> 150.dp
                        else -> 104.dp
                    }
                ),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { gridOrigin = it.positionInWindow() }
                    .pointerInput(items) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { pos ->
                                val id = itemAt(pos + gridOrigin) ?: return@detectDragGesturesAfterLongPress
                                val adding = !liveSelection.contains(id)
                                visited.clear()
                                visited.add(id)
                                dragAdds = adding
                                liveSetSelected(id, adding)
                            },
                            onDrag = { change, _ ->
                                val id = itemAt(change.position + gridOrigin)
                                    ?: return@detectDragGesturesAfterLongPress
                                if (visited.add(id)) liveSetSelected(id, dragAdds)
                            }
                        )
                    }
                    .clickableNoRipple { keyboard?.hide() }
            ) {
                items(
                    count = cells.size,
                    key = { index ->
                        when (val cell = cells[index]) {
                            is GridCell.Day -> "day-" + cell.key
                            is GridCell.Media -> cell.item.id
                        }
                    },
                    span = { index ->
                        if (cells[index] is GridCell.Day) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                    }
                ) { index ->
                    when (val cell = cells[index]) {
                        is GridCell.Day -> DayHeader(
                            label = cell.label,
                            count = cell.count,
                            first = index == 0
                        )
                        is GridCell.Media -> MediaCell(
                            repo = repo,
                            item = cell.item,
                            selected = selection.contains(cell.item.id),
                            selectionActive = selection.isNotEmpty(),
                            onOpen = onOpen,
                            onToggleSelect = onToggleSelect,
                            onPositioned = { rect -> itemRects[cell.item.id] = rect }
                        )
                    }
                }
            }

            // Retour en haut : apparait des qu'on a descendu la grille.
            androidx.compose.animation.AnimatedVisibility(
                visible = gridState.canScrollBackward,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp)
            ) {
                Surface(
                    onClick = { scope.launch { gridState.animateScrollToItem(0) } },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.ArrowUpward,
                            contentDescription = "Remonter en haut",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            }
        }
    }

    if (showFilters) {
        FilterDialog(
            filters = filters,
            allTags = allTags,
            persons = persons,
            onApply = {
                onFiltersChange(it)
                showFilters = false
            },
            onDismiss = { showFilters = false }
        )
    }
}
