package com.cryptery.vault.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import com.cryptery.vault.LockGuard
import com.cryptery.vault.VaultViewModel
import com.cryptery.vault.data.Filters
import com.cryptery.vault.data.Repo
import com.cryptery.vault.data.SortOrder
import com.cryptery.vault.data.Search
import kotlinx.coroutines.launch

sealed interface AppDialog {
    data class Tags(val ids: Set<String>) : AppDialog
    data class Desc(val ids: Set<String>) : AppDialog
    data class AlbumPick(val ids: Set<String>) : AppDialog
    data class NewAlbum(val ids: Set<String>) : AppDialog
    data class RenameMedia(val id: String) : AppDialog
    data class RenameAlbum(val id: String) : AppDialog
    data class RenameTag(val tag: String) : AppDialog
    data class DeleteTag(val tag: String) : AppDialog
    data class DeleteItems(val ids: Set<String>) : AppDialog
    data class DeleteAlbum(val id: String) : AppDialog
    data class PersonMenu(val id: String) : AppDialog
    data class RenamePerson(val id: String) : AppDialog
    data class MergePerson(val id: String) : AppDialog
    data class ChangePin(val step: Int) : AppDialog
    data class Settings(val dummy: Int = 0) : AppDialog
    data object ClearAll : AppDialog
    data object About : AppDialog
    data object Backup : AppDialog
    data class RestorePassword(val uri: android.net.Uri) : AppDialog
}

private data class PostMergeState(
    val newId: String,
    val newName: String,
    val sourceIds: Set<String>
)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun VaultRoot(vm: VaultViewModel, repo: Repo) {
    val data by repo.state.collectAsStateWithLifecycle()
    val threshold by repo.threshold.collectAsStateWithLifecycle()
    val faceEnabled by repo.faceEnabled.collectAsStateWithLifecycle()
    val groupByDay by repo.groupByDay.collectAsStateWithLifecycle()
    val gridSize by repo.gridSize.collectAsStateWithLifecycle()
    val autoLockSeconds by repo.autoLockSeconds.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableIntStateOf(1) }
    var filters by remember { mutableStateOf(Filters()) }
    var videoFilters by remember { mutableStateOf(Filters(kind = com.cryptery.vault.data.KindFilter.VIDEOS)) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var detailId by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<AppDialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    var currentPin by remember { mutableStateOf("") }
    // Conserve la position de défilement de la galerie quand on ouvre/ferme un média.
    val galleryGridState = rememberLazyGridState()
    var editorClips by remember { mutableStateOf<List<EditClip>?>(null) }
    var editorSourceIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var postMerge by remember { mutableStateOf<PostMergeState?>(null) }
    val snackbar = remember { SnackbarHostState() }

    val hiddenTags by repo.hiddenTags.collectAsStateWithLifecycle()
    val hiddenAlbumIds by repo.hiddenAlbumIds.collectAsStateWithLifecycle()
    var showHidden by remember { mutableStateOf(false) }
    var feedChrome by remember { mutableStateOf(false) }

    val filtered = remember(data, filters) { Search.apply(data.items, filters, data) }
    // Masquage par defaut : uniquement quand rien n'est explicitement demande
    // (pas de recherche, pas d'album ni de tag choisi, et pas de "tout afficher").
    val hideActive = !showHidden && filters.query.isBlank() &&
        filters.albumId == null && filters.tags.isEmpty() &&
        (hiddenTags.isNotEmpty() || hiddenAlbumIds.isNotEmpty())
    val visible = remember(filtered, hideActive, hiddenTags, hiddenAlbumIds) {
        if (!hideActive) {
            filtered
        } else {
            val lowerTags = hiddenTags.map { it.lowercase() }.toSet()
            filtered.filter { item ->
                item.tags.none { it.lowercase() in lowerTags } &&
                    item.albumIds.none { it in hiddenAlbumIds }
            }
        }
    }
    val hiddenCount = if (hideActive) filtered.size - visible.size else 0
    val videos = remember(data, videoFilters, hiddenTags, hiddenAlbumIds) {
        // Les tags/albums masqués (et le dossier trash_edited) n'apparaissent jamais dans le flux.
        val excludedNames = setOf("trash_edited")
        val lowerHiddenTags = hiddenTags.map { it.lowercase() }.toSet() + excludedNames
        val excludedAlbumIds = hiddenAlbumIds +
            data.albums.filter { it.name.lowercase() in excludedNames }.map { it.id }
        Search.apply(data.items, videoFilters, data).filter { item ->
            item.isVideo &&
                item.tags.none { it.lowercase() in lowerHiddenTags } &&
                item.albumIds.none { it in excludedAlbumIds }
        }
    }
    val allTags = remember(data) {
        data.items.flatMap { it.tags }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
    }
    val albumName = filters.albumId?.let { id -> data.albums.firstOrNull { it.id == id }?.name }
    val personName = filters.personId?.let { id -> data.persons.firstOrNull { it.id == id }?.name }

    // Pas de maxItems explicite : la limite du système est utilisée
    // (getPickImagesMaxLimit, souvent 150). Au-delà, on importe en plusieurs fois.
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        LockGuard.end()
        if (uris.isNotEmpty()) vm.importUris(uris)
    }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        LockGuard.end()
        if (uris.isNotEmpty()) vm.importUris(uris)
    }
    val restorePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        LockGuard.end()
        if (uri != null) dialog = AppDialog.RestorePassword(uri)
    }

    val context = LocalContext.current
    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            vm.toast("Originaux supprimés de la galerie")
        } else {
            vm.toast("Suppression des originaux annulée")
        }
    }

    LaunchedEffect(faceEnabled) {
        if (!faceEnabled && tab == 2) tab = 1
    }

    LaunchedEffect(vm.message) {
        val text = vm.message
        if (text != null) {
            snackbar.showSnackbar(text)
            vm.clearMessage()
        }
    }

    // Le bouton retour ne quitte jamais l'application : il remonte l'historique interne.
    BackHandler(enabled = editorClips == null) {
        when {
            detailId != null -> detailId = null
            selected.isNotEmpty() -> selected = emptySet()
            filters != Filters() -> filters = Filters()
            tab != 1 -> tab = 1
            else -> Unit // consommé : on reste dans le coffre
        }
    }

    val videoSelection = remember(data, selected) {
        data.items.filter { it.id in selected && it.isVideo }.sortedBy { it.dateMs }
    }
    val editor = editorClips
    if (editor != null) {
        VideoEditorScreen(
            repo = repo,
            clips = editor,
            itemsById = remember(data) { data.items.associateBy { it.id } },
            onClipsChange = { editorClips = it },
            onClose = { editorClips = null },
            onMerged = { item ->
                editorClips = null
                selected = emptySet()
                tab = 1
                postMerge = PostMergeState(
                    newId = item.id,
                    newName = item.name,
                    sourceIds = editorSourceIds - item.id
                )
                vm.toast("Montage enregistré : ${item.name}")
            },
            onMessage = { msg -> vm.toast(msg) }
        )
        return
    }

    val detail = detailId
    if (detail != null && data.items.any { it.id == detail }) {
        DetailScreen(
            repo = repo,
            data = data,
            items = visible.ifEmpty { data.items.sortedByDescending { it.addedAt } },
            initialId = detail,
            onClose = { detailId = null },
            onEditTags = { dialog = AppDialog.Tags(setOf(it)) },
            onEditDescription = { dialog = AppDialog.Desc(setOf(it)) },
            onAddToAlbum = { dialog = AppDialog.AlbumPick(setOf(it)) },
            onDelete = { dialog = AppDialog.DeleteItems(setOf(it)) },
            onExport = { vm.export(setOf(it)) },
            onExtractFrame = { id -> vm.extractLastFrame(id) },
            onEditVideo = { id ->
                val item = data.items.firstOrNull { it.id == id }
                if (item != null) {
                    editorSourceIds = setOf(item.id)
                    editorClips = listOf(
                        EditClip(
                            mediaId = item.id,
                            name = item.name,
                            durationMs = item.durationMs.coerceAtLeast(1000L)
                        )
                    )
                }
            },
            onPersonClick = { personId ->
                filters = filters.copy(personId = personId)
                tab = 1
                detailId = null
            },
            onOpenAlbum = { albumId ->
                filters = filters.copy(albumId = albumId)
                tab = 1
                detailId = null
            }
        )
    } else {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                if (tab == 3 && !feedChrome) {
                    // Flux vidéo plein écran : aucune barre tant qu'on n'a pas touché l'écran.
                } else if (selected.isNotEmpty()) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        navigationIcon = {
                            IconButton(onClick = { selected = emptySet() }) {
                                Icon(Icons.Filled.Close, contentDescription = "Quitter la sélection")
                            }
                        },
                        title = {
                            Text(
                                "${selected.size} sélectionné${if (selected.size > 1) "s" else ""}",
                                fontSize = 15.sp
                            )
                        },
                        actions = {
                            IconButton(onClick = { selected = visible.map { it.id }.toSet() }) {
                                Icon(Icons.Filled.SelectAll, contentDescription = "Tout sélectionner")
                            }
                        }
                    )
                } else {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        title = {
                            Column {
                                Text("Cryptery", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                                Text(
                                    "${data.items.size} médias · ${data.albums.size} albums · chiffré (AES-256-GCM)",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = { dialog = AppDialog.Settings() }) {
                                Icon(Icons.Filled.Settings, contentDescription = "Paramètres")
                            }
                            IconButton(onClick = { vm.lock() }) {
                                Icon(Icons.Filled.Lock, contentDescription = "Verrouiller")
                            }
                            Box {
                                IconButton(onClick = { menu = true }) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Importer depuis des fichiers…") },
                                        leadingIcon = { Icon(Icons.Filled.Upload, contentDescription = null) },
                                        onClick = {
                                            menu = false
                                            LockGuard.begin()
                                            filePicker.launch(arrayOf("image/*", "video/*"))
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Réglages") },
                                        onClick = {
                                            menu = false
                                            dialog = AppDialog.Settings()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Changer le code") },
                                        onClick = {
                                            menu = false
                                            dialog = AppDialog.ChangePin(1)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Sauvegarder tout (chiffré)") },
                                        leadingIcon = { Icon(Icons.Filled.Backup, contentDescription = null) },
                                        onClick = {
                                            menu = false
                                            dialog = AppDialog.Backup
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Restaurer une sauvegarde") },
                                        leadingIcon = { Icon(Icons.Filled.Restore, contentDescription = null) },
                                        onClick = {
                                            menu = false
                                            LockGuard.begin()
                                            restorePicker.launch(arrayOf("*/*"))
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Vider le coffre") },
                                        onClick = {
                                            menu = false
                                            dialog = AppDialog.ClearAll
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("À propos / sécurité") },
                                        onClick = {
                                            menu = false
                                            dialog = AppDialog.About
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
            },
            bottomBar = {
                if (tab == 3 && !feedChrome) {
                    // Flux vidéo plein écran : barre du bas masquée.
                } else if (selected.isNotEmpty()) {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            BarAction(Icons.Filled.Sell, "Tags") { dialog = AppDialog.Tags(selected) }
                            BarAction(Icons.Filled.Edit, "Description") { dialog = AppDialog.Desc(selected) }
                            BarAction(Icons.Filled.Folder, "Album") { dialog = AppDialog.AlbumPick(selected) }
                            if (videoSelection.isNotEmpty()) {
                                BarAction(Icons.Filled.Movie, "Éditer") {
                                    editorSourceIds = videoSelection.map { it.id }.toSet()
                                    editorClips = videoSelection.map { item ->
                                        EditClip(
                                            mediaId = item.id,
                                            name = item.name,
                                            durationMs = item.durationMs.coerceAtLeast(1000L)
                                        )
                                    }
                                }
                            }
                            BarAction(Icons.Filled.Download, "Exporter") { vm.export(selected) }
                            BarAction(Icons.Filled.Delete, "Supprimer") {
                                dialog = AppDialog.DeleteItems(selected)
                            }
                        }
                    }
                } else {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        NavigationBarItem(
                            selected = tab == 0,
                            onClick = { tab = 0 },
                            icon = { Icon(Icons.Filled.Folder, contentDescription = null) },
                            label = { Text("Albums", fontSize = 10.sp) }
                        )
                        NavigationBarItem(
                            selected = tab == 1,
                            onClick = { tab = 1 },
                            icon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null) },
                            label = { Text("Galerie", fontSize = 10.sp) }
                        )
                        if (faceEnabled) {
                            NavigationBarItem(
                                selected = tab == 2,
                                onClick = { tab = 2 },
                                icon = { Icon(Icons.Filled.Face, contentDescription = null) },
                                label = { Text("Visages", fontSize = 10.sp) }
                            )
                        }
                        NavigationBarItem(
                            selected = tab == 3,
                            onClick = {
                                feedChrome = false
                                tab = 3
                            },
                            icon = { Icon(Icons.Filled.Movie, contentDescription = null) },
                            label = { Text("Vidéos", fontSize = 10.sp) }
                        )
                    }
                }
            },
            floatingActionButton = {
                if (selected.isEmpty() && tab != 3) {
                    FloatingActionButton(
                        onClick = {
                            if (tab == 0) {
                                dialog = AppDialog.NewAlbum(emptySet())
                            } else {
                                LockGuard.begin()
                                photoPicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                    )
                                )
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Importer")
                    }
                }
            }
        ) { inner ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(inner)
            ) {
                when (tab) {
                    0 -> AlbumsScreen(
                        repo = repo,
                        data = data,
                        onOpenAlbum = { albumId ->
                            filters = filters.copy(albumId = albumId)
                            tab = 1
                        },
                        onRename = { dialog = AppDialog.RenameAlbum(it) },
                        onDelete = { dialog = AppDialog.DeleteAlbum(it) },
                        onCreate = { dialog = AppDialog.NewAlbum(emptySet()) },
                        onOpenTag = { tag ->
                            filters = filters.copy(tags = setOf(tag))
                            tab = 1
                        },
                        onRenameTag = { dialog = AppDialog.RenameTag(it) },
                        onDeleteTag = { dialog = AppDialog.DeleteTag(it) }
                    )

                    1 -> GalleryScreen(
                        repo = repo,
                        items = visible,
                        totalCount = data.items.size,
                        filters = filters,
                        allTags = allTags,
                        persons = data.persons,
                        albumName = albumName,
                        personName = personName,
                        selection = selected,
                        groupByDay = groupByDay && filters.sort.let {
                            it == SortOrder.DATE_DESC || it == SortOrder.DATE_ASC
                        },
                        gridSize = gridSize,
                        hiddenCount = hiddenCount,
                        showHidden = showHidden,
                        onToggleHidden = { showHidden = !showHidden },
                        gridState = galleryGridState,
                        onFiltersChange = { filters = it },
                        onToggleSelect = { id ->
                            selected = if (selected.contains(id)) selected - id else selected + id
                        },
                        onSetSelected = { id, on ->
                            selected = if (on) selected + id else selected - id
                        },
                        onOpen = { detailId = it }
                    )

                    else -> if (tab == 3) {
                        VideoFeedScreen(
                            repo = repo,
                            items = videos,
                            allTags = allTags,
                            albums = data.albums,
                            filters = videoFilters,
                            chromeVisible = feedChrome,
                            onToggleChrome = { feedChrome = !feedChrome },
                            onFiltersChange = { videoFilters = it },
                            onOpen = { detailId = it }
                        )
                    } else FacesScreen(
                        repo = repo,
                        data = data,
                        threshold = threshold,
                        progress = vm.progress,
                        onAnalyze = { vm.analyzeFaces() },
                        onThresholdChange = { repo.setThreshold(it) },
                        onRecluster = { vm.recluster(threshold) },
                        onCreateAlbums = { vm.albumsFromPersons() },
                        faceEnabled = faceEnabled,
                        onFaceEnabledChange = { repo.setFaceEnabled(it) },
                        onOpenPerson = { dialog = AppDialog.PersonMenu(it) },
                        onMessage = { msg -> vm.toast(msg) }
                    )
                }

                val progress = vm.progress
                if (progress != null && tab != 2) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(0xAA000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Card {
                            Column(Modifier.padding(20.dp)) {
                                Text("Traitement en cours…", fontSize = 13.sp)
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = {
                                        if (progress.second <= 0) 0f
                                        else progress.first.toFloat() / progress.second
                                    },
                                    modifier = Modifier.width(220.dp)
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "${progress.first} / ${progress.second}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- dialogues

    when (val d = dialog) {
        is AppDialog.Tags -> TagDialog(
            count = d.ids.size,
            suggestions = allTags,
            onSubmit = { add, remove ->
                scope.launch {
                    if (add.isNotEmpty()) repo.addTags(d.ids, add)
                    if (remove.isNotEmpty()) repo.removeTags(d.ids, remove)
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        is AppDialog.Desc -> DescriptionDialog(
            count = d.ids.size,
            onSubmit = { text, append ->
                scope.launch { repo.setDescription(d.ids, text, append) }
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        is AppDialog.AlbumPick -> AlbumPickerDialog(
            albums = data.albums.sortedBy { it.name.lowercase() },
            count = d.ids.size,
            onPick = { album ->
                scope.launch { repo.addToAlbum(d.ids, album.id) }
                vm.toast("Ajouté à « ${album.name} »")
                dialog = null
            },
            onNewAlbum = { dialog = AppDialog.NewAlbum(d.ids) },
            onDismiss = { dialog = null }
        )

        is AppDialog.NewAlbum -> TextPromptDialog(
            title = "Nouvel album",
            label = "Nom de l'album",
            confirmLabel = "Créer",
            onConfirm = { name ->
                scope.launch {
                    val album = repo.createAlbum(name, d.ids)
                    if (album == null) vm.toast("Nom invalide") else vm.toast("Album « ${album.name} »")
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        is AppDialog.RenameMedia -> {
            val item = data.items.firstOrNull { it.id == d.id }
            if (item == null) dialog = null else TextPromptDialog(
                title = "Renommer le média",
                label = "Nom",
                initial = item.name,
                onConfirm = { name ->
                    scope.launch { repo.renameItem(item.id, name) }
                    dialog = null
                },
                onDismiss = { dialog = null }
            )
        }

        is AppDialog.RenameAlbum -> {
            val album = data.albums.firstOrNull { it.id == d.id }
            if (album == null) dialog = null else TextPromptDialog(
                title = "Renommer l'album",
                label = "Nom de l'album",
                initial = album.name,
                onConfirm = { name ->
                    scope.launch { repo.renameAlbum(album.id, name) }
                    dialog = null
                },
                onDismiss = { dialog = null }
            )
        }

        is AppDialog.DeleteItems -> ConfirmDialog(
            title = "Supprimer ${d.ids.size} média${if (d.ids.size > 1) "s" else ""} ?",
            text = "Les fichiers chiffrés seront effacés définitivement.",
            confirmLabel = "Supprimer",
            onConfirm = {
                if (detailId != null && d.ids.contains(detailId)) detailId = null
                selected = emptySet()
                scope.launch { repo.deleteItems(d.ids) }
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        is AppDialog.RenameTag -> TextPromptDialog(
            title = "Renommer le tag",
            label = "Nouveau nom",
            initial = d.tag,
            onConfirm = { name ->
                scope.launch {
                    if (name.isNotBlank()) repo.renameTag(d.tag, name)
                }
                if (filters.tags.contains(d.tag)) {
                    filters = filters.copy(
                        tags = filters.tags - d.tag + (if (name.isNotBlank()) name.trim() else d.tag)
                    )
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        is AppDialog.DeleteTag -> ConfirmDialog(
            title = "Supprimer le tag « ${d.tag} » ?",
            text = "Le tag sera retiré de tous les médias. Les médias eux-mêmes ne sont pas " +
                "supprimés.",
            confirmLabel = "Supprimer",
            onConfirm = {
                scope.launch { repo.deleteTag(d.tag) }
                if (filters.tags.contains(d.tag)) {
                    filters = filters.copy(tags = filters.tags - d.tag)
                }
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        is AppDialog.DeleteAlbum -> ConfirmDialog(
            title = "Supprimer l'album ?",
            text = "Les médias ne sont pas supprimés, ils quittent seulement l'album.",
            confirmLabel = "Supprimer",
            onConfirm = {
                scope.launch { repo.deleteAlbum(d.id) }
                if (filters.albumId == d.id) filters = filters.copy(albumId = null)
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        is AppDialog.PersonMenu -> {
            val person = data.persons.firstOrNull { it.id == d.id }
            if (person == null) dialog = null else {
                val mediaCount = data.faces.filter { it.personId == person.id }
                    .map { it.mediaId }.distinct().size
                PersonActionsDialog(
                    person = person,
                    mediaCount = mediaCount,
                    onRename = { dialog = AppDialog.RenamePerson(person.id) },
                    onShowMedia = {
                        filters = filters.copy(personId = person.id)
                        tab = 1
                        dialog = null
                    },
                    onTagWithName = {
                        scope.launch { repo.tagPerson(person.id, person.name) }
                        vm.toast("Tag « ${person.name} » appliqué")
                        dialog = null
                    },
                    onAlbumWithName = {
                        scope.launch {
                            repo.createAlbum(person.name, repo.mediaIdsForPerson(person.id))
                        }
                        vm.toast("Album « ${person.name} » mis à jour")
                        dialog = null
                    },
                    onMerge = { dialog = AppDialog.MergePerson(person.id) },
                    onDelete = {
                        scope.launch { repo.deletePerson(person.id) }
                        dialog = null
                    },
                    onDismiss = { dialog = null }
                )
            }
        }

        is AppDialog.RenamePerson -> {
            val person = data.persons.firstOrNull { it.id == d.id }
            if (person == null) dialog = null else TextPromptDialog(
                title = "Nom de la personne",
                label = "Prénom / surnom",
                initial = if (person.name.startsWith("Personne ")) "" else person.name,
                onConfirm = { name ->
                    scope.launch { repo.renamePerson(person.id, name) }
                    dialog = null
                },
                onDismiss = { dialog = null }
            )
        }

        is AppDialog.MergePerson -> {
            val person = data.persons.firstOrNull { it.id == d.id }
            if (person == null) dialog = null else MergeDialog(
                from = person,
                persons = data.persons.filter { it.id != person.id },
                onMerge = { target ->
                    scope.launch { repo.mergePersons(person.id, target) }
                    dialog = null
                },
                onDismiss = { dialog = null }
            )
        }

        is AppDialog.ChangePin -> {
            if (d.step == 1) {
                TextPromptDialog(
                    title = "Code actuel",
                    label = "Code actuel",
                    onConfirm = { current ->
                        if (current.length < 4) vm.toast("Code trop court")
                        else {
                            currentPin = current
                            dialog = AppDialog.ChangePin(2)
                        }
                    },
                    onDismiss = { dialog = null }
                )
            } else {
                TextPromptDialog(
                    title = "Nouveau code",
                    label = "4 à 8 chiffres",
                    onConfirm = { next ->
                        if (next.length < 4 || next.any { !it.isDigit() }) {
                            vm.toast("Le code doit contenir 4 à 8 chiffres")
                        } else {
                            vm.changePin(currentPin, next)
                        }
                        dialog = null
                    },
                    onDismiss = { dialog = null }
                )
            }
        }

        is AppDialog.Backup -> BackupPasswordDialog(
            itemCount = data.items.size,
            onConfirm = { password ->
                vm.exportBackup(password)
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        is AppDialog.RestorePassword -> RestorePasswordDialog(
            onConfirm = { password ->
                vm.restoreBackup(d.uri, password)
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        is AppDialog.Settings -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Réglages") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = faceEnabled,
                            onCheckedChange = { repo.setFaceEnabled(it) }
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Reconnaissance des visages", fontSize = 14.sp)
                            Text(
                                if (faceEnabled) {
                                    "Activée : analyse à l'import et onglet Visages."
                                } else {
                                    "Désactivée : aucun visage analysé, onglet masqué. " +
                                        "Les groupes déjà créés sont conservés."
                                },
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = groupByDay,
                            onCheckedChange = { repo.setGroupByDay(it) }
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Grouper les médias par jour", fontSize = 14.sp)
                            Text(
                                if (groupByDay) {
                                    "Un espacement et la date séparent chaque journée " +
                                        "(quand le tri est par date)."
                                } else {
                                    "Grille continue, sans séparation ni date."
                                },
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Taille des vignettes", fontSize = 14.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        listOf(
                            "Compact" to 0,
                            "Normal" to 1,
                            "Grand" to 2
                        ).forEach { (label, value) ->
                            FilterChip(
                                selected = gridSize == value,
                                onClick = { repo.setGridSize(value) },
                                label = { Text(label, fontSize = 11.sp) },
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    Text("Verrouillage automatique", fontSize = 14.sp)
                    Text(
                        when {
                            autoLockSeconds < 0L ->
                                "Jamais : le coffre reste ouvert jusqu'à « Verrouiller »."
                            autoLockSeconds == 0L ->
                                "Verrouillé dès que l'app passe en arrière-plan."
                            else ->
                                "Le coffre se reverrouille après " +
                                    lockLabel(autoLockSeconds) + " en arrière-plan."
                        },
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            "Immédiat" to 0L,
                            "30 s" to 30L,
                            "1 min" to 60L,
                            "5 min" to 300L,
                            "Jamais" to -1L
                        ).forEach { (label, value) ->
                            FilterChip(
                                selected = autoLockSeconds == value,
                                onClick = { repo.setAutoLockSeconds(value) },
                                label = { Text(label, fontSize = 10.sp) }
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    Text("Masquer par défaut dans la galerie", fontSize = 14.sp)
                    Text(
                        "Les médias portant un tag ou un album sélectionné n'apparaissent plus " +
                            "dans la galerie. Une recherche, l'ouverture d'un album ou d'un tag " +
                            "les affiche quand même.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (allTags.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Tags", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            allTags.take(30).forEach { tag ->
                                FilterChip(
                                    selected = hiddenTags.any { it.equals(tag, true) },
                                    onClick = { repo.toggleHiddenTag(tag) },
                                    label = { Text(tag, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                    if (data.albums.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Albums", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            data.albums.sortedBy { it.name.lowercase() }.forEach { album ->
                                FilterChip(
                                    selected = album.id in hiddenAlbumIds,
                                    onClick = { repo.toggleHiddenAlbum(album.id) },
                                    label = { Text(album.name, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                    if (hiddenTags.isNotEmpty() || hiddenAlbumIds.isNotEmpty()) {
                        TextButton(onClick = {
                            repo.clearHiddenTags()
                            repo.clearHiddenAlbums()
                        }) { Text("Tout réafficher", fontSize = 11.sp) }
                    }
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "L'analyse se fait entièrement sur l'appareil (modèle FaceNet embarqué, " +
                            "23 Mo). La désactiver accélère les imports et allège la mémoire.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Fermer") } }
        )

        AppDialog.ClearAll -> ConfirmDialog(
            title = "Vider le coffre ?",
            text = "Tous les médias, tags et albums seront définitivement supprimés.",
            confirmLabel = "Tout supprimer",
            onConfirm = {
                selected = emptySet()
                detailId = null
                vm.clearAll()
                dialog = null
            },
            onDismiss = { dialog = null }
        )

        AppDialog.About -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Cryptery") },
            text = {
                Text(
                    "Galerie chiffrée, 100 % hors ligne.\n\n" +
                        "• Chaque média est stocké en AES-256-GCM par blocs de 64 Ko, dans le " +
                        "stockage privé de l'application.\n" +
                        "• Le code PIN dérive une clé (PBKDF2-HMAC-SHA256, 150 000 itérations) qui " +
                        "déverrouille une clé de données aléatoire. Le PIN n'est jamais stocké.\n" +
                        "• Les métadonnées (tags, albums, descriptions) sont elles aussi chiffrées.\n" +
                        "• Détection et regroupement des visages : ML Kit + FaceNet, exécutés " +
                        "localement.\n" +
                        "• L'application ne demande pas la permission INTERNET : aucune donnée " +
                        "ne peut sortir.\n" +
                        "• Captures d'écran bloquées dans l'application.\n\n" +
                        "Attention : sans le code, les fichiers sont irrécupérables.",
                    fontSize = 12.sp
                )
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Fermer") } }
        )

        null -> Unit
    }

    // ------------------------------------------------- assistant après import

    val batch = vm.lastImport
    if (batch != null) {
        val canDelete = remember(batch) {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && batch.uris.isNotEmpty() &&
                // Seules les URI MediaStore brutes (galerie, appareil photo) sont
                // supprimables via createDeleteRequest. Les URI SAF / picker ne le sont pas.
                batch.uris.all { uri ->
                    val first = uri.pathSegments.firstOrNull()
                    uri.authority == MediaStore.AUTHORITY &&
                        (first == "external" || first == "external_primary")
                }
        }
        PostImportDialog(
            count = batch.ids.size,
            albums = data.albums.sortedBy { it.name.lowercase() },
            suggestions = allTags,
            canDeleteOriginals = canDelete,
            onApply = { tags, albumId, newAlbumName, deleteOriginals ->
                val ids = batch.ids.toSet()
                scope.launch {
                    if (!newAlbumName.isNullOrBlank()) {
                        val album = repo.createAlbum(newAlbumName, ids)
                        if (album == null) vm.toast("Nom d'album invalide")
                    } else if (albumId != null) {
                        repo.addToAlbum(ids, albumId)
                    }
                    if (tags.isNotEmpty()) repo.addTags(ids, tags)
                }
                if (deleteOriginals) {
                    try {
                        val request = MediaStore.createDeleteRequest(context.contentResolver, batch.uris)
                        deleteLauncher.launch(
                            IntentSenderRequest.Builder(request.intentSender).build()
                        )
                    } catch (e: Exception) {
                        vm.toast("Suppression des originaux impossible")
                    }
                }
                vm.clearLastImport()
            },
            onDismiss = { vm.clearLastImport() }
        )
    }

    // ------------------------------------------------- après fusion vidéo

    val merged = postMerge
    if (merged != null) {
        val sourceTags = data.items
            .filter { it.id in merged.sourceIds }
            .flatMap { it.tags }
            .distinct()
            .sorted()
        PostMergeDialog(
            newName = merged.newName,
            clipCount = merged.sourceIds.size,
            albums = data.albums.sortedBy { it.name.lowercase() },
            suggestions = allTags,
            initialTags = sourceTags.joinToString(", "),
            onApply = { tags, albumId, newAlbumName, trashSources, stripSources, stripAlbums ->
                val newId = merged.newId
                val sourceIds = merged.sourceIds
                scope.launch {
                    if (!newAlbumName.isNullOrBlank()) {
                        repo.createAlbum(newAlbumName, setOf(newId))
                    } else if (albumId != null) {
                        repo.addToAlbum(setOf(newId), albumId)
                    }
                    if (tags.isNotEmpty()) repo.addTags(setOf(newId), tags)
                    if (trashSources && sourceIds.isNotEmpty()) {
                        if (stripAlbums) repo.clearAlbums(sourceIds)
                        val trash = repo.createAlbum("trash_edited")
                        if (trash != null) repo.addToAlbum(sourceIds, trash.id)
                        if (stripSources) {
                            repo.setTags(sourceIds, listOf("trash_edited"))
                        } else {
                            repo.addTags(sourceIds, listOf("trash_edited"))
                        }
                        vm.toast(
                            if (stripAlbums) {
                                "${sourceIds.size} clip(s) déplacés dans « trash_edited »"
                            } else {
                                "${sourceIds.size} clip(s) rangés dans « trash_edited »"
                            }
                        )
                    }
                }
                detailId = newId
                postMerge = null
            },
            onDismiss = {
                detailId = merged.newId
                postMerge = null
            }
        )
    }
}

private fun lockLabel(seconds: Long): String = when {
    seconds >= 60L && seconds % 60L == 0L -> "${seconds / 60} min"
    else -> "$seconds s"
}

@Composable
private fun BarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickableNoRipple(onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Text(label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
