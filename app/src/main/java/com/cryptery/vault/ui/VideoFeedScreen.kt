package com.cryptery.vault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.cryptery.vault.data.Album
import com.cryptery.vault.data.Filters
import com.cryptery.vault.data.KindFilter
import com.cryptery.vault.data.MediaItem
import com.cryptery.vault.data.Repo
import com.cryptery.vault.data.SortOrder
import com.cryptery.vault.data.formatDuration
import com.cryptery.vault.media.VaultDataSourceFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DURATION_PRESETS = listOf(5_000L, 15_000L, 30_000L, 60_000L, 180_000L, 600_000L)

private fun durationChipLabel(ms: Long): String =
    if (ms >= 60_000L) "${ms / 60_000L} min" else "${ms / 1000L} s"

/**
 * Flux vertical des vidéos du coffre : on fait défiler plein écran, la vidéo
 * visible se lit automatiquement. Les filtres (tags, album, durée min/max,
 * recherche, tri) sont accessibles en haut de l'écran.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoFeedScreen(
    repo: Repo,
    items: List<MediaItem>,
    allTags: List<String>,
    albums: List<Album>,
    filters: Filters,
    onFiltersChange: (Filters) -> Unit,
    onOpen: (String) -> Unit
) {
    var showFilters by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(pageCount = { items.size })

    // Si les filtres réduisent la liste, on revient sur une page valide.
    LaunchedEffect(items.size) {
        if (items.isNotEmpty() && pagerState.currentPage >= items.size) {
            pagerState.scrollToPage(0)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (items.isEmpty()) {
            EmptyState(
                title = "Aucune vidéo",
                subtitle = "Importez des vidéos ou ajustez les filtres pour en voir ici."
            )
            return@Box
        }

        VerticalPager(
            state = pagerState,
            key = { page -> items[page].id },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            val active = page == pagerState.currentPage && !pagerState.isScrollInProgress
            FeedVideoPage(
                repo = repo,
                item = item,
                albumNames = albums.associate { it.id to it.name },
                active = active,
                onOpen = { onOpen(item.id) }
            )
        }

        // Barre de filtres superposée, en haut.
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color(0x66000000))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = { showFilters = true },
                    label = {
                        Text(
                            if (filters.activeCount > 0) "Filtres (${filters.activeCount})"
                            else "Filtres",
                            fontSize = 12.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.FilterList,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                filters.albumId?.let { id ->
                    val name = albums.firstOrNull { it.id == id }?.name ?: "Album"
                    RemovableChip("Album : $name") {
                        onFiltersChange(filters.copy(albumId = null))
                    }
                }
                filters.durationLabel?.let { label ->
                    RemovableChip("Vidéo $label") {
                        onFiltersChange(filters.copy(minDurationMs = 0L, maxDurationMs = 0L))
                    }
                }
                filters.tags.forEach { tag ->
                    RemovableChip(tag) {
                        onFiltersChange(filters.copy(tags = filters.tags - tag))
                    }
                }
                if (filters.query.isNotBlank()) {
                    RemovableChip("« ${filters.query} »") {
                        onFiltersChange(filters.copy(query = ""))
                    }
                }
            }
            Text(
                "Vidéo ${pagerState.currentPage + 1} / ${items.size}",
                color = Color.White.copy(alpha = 0.75f),
                fontSize = 10.sp,
                modifier = Modifier.padding(start = 6.dp, top = 2.dp)
            )
        }
    }

    if (showFilters) {
        VideoFilterDialog(
            filters = filters,
            allTags = allTags,
            albums = albums,
            onApply = {
                onFiltersChange(it)
                showFilters = false
            },
            onDismiss = { showFilters = false }
        )
    }
}

@Composable
private fun RemovableChip(label: String, onRemove: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label, fontSize = 12.sp) },
        trailingIcon = {
            Icon(
                Icons.Filled.Clear,
                contentDescription = "Retirer",
                modifier = Modifier.size(14.dp)
            )
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeedVideoPage(
    repo: Repo,
    item: MediaItem,
    albumNames: Map<String, String>,
    active: Boolean,
    onOpen: () -> Unit
) {
    var paused by remember(item.id) { mutableStateOf(false) }
    val context = LocalContext.current

    val player = remember(item.id) {
        val factory = DefaultMediaSourceFactory(
            VaultDataSourceFactory { id -> repo.reader(id) }
        )
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(factory)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                setMediaItem(ExoMediaItem.fromUri("vault://media/${item.id}"))
                prepare()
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

    // Seule la page visible joue (et respecte la pause manuelle).
    LaunchedEffect(player, active, paused) {
        player.playWhenReady = active && !paused
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize()
        )

        // Appui = lecture / pause.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(item.id) {
                    detectTapGestures { paused = !paused }
                }
        )

        if (paused) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "Reprendre",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .background(Color(0x66000000), RoundedCornerShape(50))
                    .padding(10.dp)
            )
        }

        // Infos du média en bas + accès à la fiche complète.
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        item.name,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        formatDuration(item.durationMs) + " · " +
                            SimpleDateFormat("dd/MM/yyyy", Locale.FRENCH)
                                .format(Date(item.dateMs)),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 11.sp
                    )
                }
                IconButton(
                    onClick = onOpen,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x66000000))
                ) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = "Ouvrir la fiche",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            val albumLabels = item.albumIds.mapNotNull { albumNames[it] }
            if (item.tags.isNotEmpty() || albumLabels.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    albumLabels.forEach { label ->
                        Text(
                            "Album · $label",
                            color = Color.White,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0x99000000))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                    item.tags.forEach { tag ->
                        Text(
                            "#$tag",
                            color = Color.White,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0x99000000))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoFilterDialog(
    filters: Filters,
    allTags: List<String>,
    albums: List<Album>,
    onApply: (Filters) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember { mutableStateOf(filters) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filtres vidéos") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                VideoSectionTitle("Recherche")
                OutlinedTextField(
                    value = draft.query,
                    onValueChange = { draft = draft.copy(query = it) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Nom, tag, album, description…", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth()
                )

                if (allTags.isNotEmpty()) {
                    VideoSectionTitle("Tags")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        allTags.forEach { tag ->
                            FilterChip(
                                selected = draft.tags.contains(tag),
                                onClick = {
                                    draft = draft.copy(
                                        tags = if (draft.tags.contains(tag)) draft.tags - tag
                                        else draft.tags + tag
                                    )
                                },
                                label = { Text(tag, fontSize = 12.sp) }
                            )
                        }
                    }
                }

                if (albums.isNotEmpty()) {
                    VideoSectionTitle("Album")
                    var albumSearch by remember { mutableStateOf("") }
                    OutlinedTextField(
                        value = albumSearch,
                        onValueChange = { albumSearch = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        placeholder = { Text("Chercher un album…", fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    val query = com.cryptery.vault.data.Search.fold(albumSearch).trim()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        albums
                            .sortedByDescending { it.createdAt }
                            .filter {
                                query.isEmpty() ||
                                    com.cryptery.vault.data.Search.fold(it.name).contains(query)
                            }
                            .forEach { album ->
                            FilterChip(
                                selected = draft.albumId == album.id,
                                onClick = {
                                    draft = draft.copy(
                                        albumId = if (draft.albumId == album.id) null else album.id
                                    )
                                },
                                label = { Text(album.name, fontSize = 12.sp) }
                            )
                        }
                    }
                }

                VideoSectionTitle("Durée minimale")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DURATION_PRESETS.forEach { value ->
                        FilterChip(
                            selected = draft.minDurationMs == value,
                            onClick = {
                                draft = draft.copy(
                                    minDurationMs = if (draft.minDurationMs == value) 0L else value
                                )
                            },
                            label = { Text("≥ ${durationChipLabel(value)}", fontSize = 12.sp) }
                        )
                    }
                }

                VideoSectionTitle("Durée maximale")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DURATION_PRESETS.forEach { value ->
                        FilterChip(
                            selected = draft.maxDurationMs == value,
                            onClick = {
                                draft = draft.copy(
                                    maxDurationMs = if (draft.maxDurationMs == value) 0L else value
                                )
                            },
                            label = { Text("≤ ${durationChipLabel(value)}", fontSize = 12.sp) }
                        )
                    }
                }

                VideoSectionTitle("Tri")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SortOrder.entries.forEach { sort ->
                        FilterChip(
                            selected = draft.sort == sort,
                            onClick = { draft = draft.copy(sort = sort) },
                            label = { Text(sort.label, fontSize = 12.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(draft.copy(kind = KindFilter.VIDEOS)) }) {
                Text("Appliquer")
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        draft = Filters(kind = KindFilter.VIDEOS, sort = draft.sort)
                    },
                    modifier = Modifier.padding(end = 4.dp)
                ) { Text("Tout effacer", fontSize = 12.sp) }
                TextButton(onClick = onDismiss) { Text("Annuler", fontSize = 12.sp) }
            }
        }
    )
}

@Composable
private fun VideoSectionTitle(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
    )
}
