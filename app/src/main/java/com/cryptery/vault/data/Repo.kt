package com.cryptery.vault.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.cryptery.vault.crypto.VaultReader
import com.cryptery.vault.faces.FaceEngine
import com.cryptery.vault.media.VideoComposer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.SecretKey

/**
 * Couche métier : import, tags, albums, descriptions, recherche, visages.
 */
class Repo(private val ctx: Context, private val key: SecretKey) {

    val store = VaultStore(ctx, key)
    val meta = MetaStore(File(ctx.filesDir, "m"), key)
    private val faceEngine = FaceEngine(ctx)

    val state: StateFlow<VaultData> = meta.state

    private val prefs = ctx.getSharedPreferences("cryptery_settings", Context.MODE_PRIVATE)
    private val _threshold = MutableStateFlow(prefs.getFloat("face_threshold", 0.62f))
    val threshold: StateFlow<Float> = _threshold.asStateFlow()

    /** Reconnaissance des visages activable / désactivable (modèle 23 Mo + analyse). */
    private val _faceEnabled = MutableStateFlow(prefs.getBoolean("face_enabled", true))
    val faceEnabled: StateFlow<Boolean> = _faceEnabled.asStateFlow()

    // ------------------------------------------------ masquage par defaut

    private fun readList(name: String): List<String> =
        prefs.getString(name, "")?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()

    private fun writeList(name: String, values: List<String>) {
        prefs.edit().putString(name, values.joinToString("\n")).apply()
    }

    /** Tags masques par defaut dans la galerie. */
    private val _hiddenTags = MutableStateFlow(readList("hidden_tags"))
    val hiddenTags: StateFlow<List<String>> = _hiddenTags.asStateFlow()

    fun toggleHiddenTag(tag: String) {
        val current = _hiddenTags.value.toMutableList()
        if (!current.remove(tag)) current.add(tag)
        _hiddenTags.value = current
        writeList("hidden_tags", current)
    }

    fun clearHiddenTags() {
        _hiddenTags.value = emptyList()
        writeList("hidden_tags", emptyList())
    }

    /** Albums masques par defaut dans la galerie. */
    private val _hiddenAlbumIds = MutableStateFlow(readList("hidden_albums"))
    val hiddenAlbumIds: StateFlow<List<String>> = _hiddenAlbumIds.asStateFlow()

    fun toggleHiddenAlbum(albumId: String) {
        val current = _hiddenAlbumIds.value.toMutableList()
        if (!current.remove(albumId)) current.add(albumId)
        _hiddenAlbumIds.value = current
        writeList("hidden_albums", current)
    }

    fun clearHiddenAlbums() {
        _hiddenAlbumIds.value = emptyList()
        writeList("hidden_albums", emptyList())
    }

    /** Delai de verrouillage automatique en secondes : -1 = jamais, 0 = immediat. */
    private val _autoLockSeconds = MutableStateFlow(prefs.getLong("auto_lock_seconds", 0L))
    val autoLockSeconds: StateFlow<Long> = _autoLockSeconds.asStateFlow()

    fun setAutoLockSeconds(value: Long) {
        _autoLockSeconds.value = value
        prefs.edit().putLong("auto_lock_seconds", value).apply()
    }

    /** Affichage : grouper la galerie par jour (date + espacement). */
    private val _groupByDay = MutableStateFlow(prefs.getBoolean("group_by_day", true))
    val groupByDay: StateFlow<Boolean> = _groupByDay.asStateFlow()

    fun setGroupByDay(value: Boolean) {
        _groupByDay.value = value
        prefs.edit().putBoolean("group_by_day", value).apply()
    }

    /** Taille des vignettes : 0 compact, 1 normal, 2 grand. */
    private val _gridSize = MutableStateFlow(prefs.getInt("grid_size", 1))
    val gridSize: StateFlow<Int> = _gridSize.asStateFlow()

    fun setGridSize(value: Int) {
        _gridSize.value = value
        prefs.edit().putInt("grid_size", value).apply()
    }

    fun setFaceEnabled(value: Boolean) {
        _faceEnabled.value = value
        prefs.edit().putBoolean("face_enabled", value).apply()
    }

    suspend fun load() = meta.load()

    fun setThreshold(value: Float) {
        _threshold.value = value
        prefs.edit().putFloat("face_threshold", value).apply()
    }

    fun reader(id: String): VaultReader? = store.openReader(id)

    // ------------------------------------------------------------ montage vidéo

    private val composer: VideoComposer by lazy {
        VideoComposer(ctx) { id -> store.openReader(id) }
    }

    /**
     * Monte les extraits en une nouvelle vidéo chiffrée, ajoutée au coffre.
     * Un fichier temporaire en clair existe le temps du rendu, dans le cache privé
     * de l'application, puis il est effacé.
     */
    suspend fun renderComposition(
        clips: List<VideoComposer.Clip>,
        name: String? = null,
        onProgress: (Float) -> Unit
    ): MediaItem? {
        if (clips.isEmpty()) return null
        val outName = name ?: (
            "Montage_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
            )
        val temp = File(ctx.cacheDir, "render_${UUID.randomUUID()}.mp4")
        try {
            withContext(Dispatchers.IO) {
                composer.compose(clips, temp, onProgress)
            }
            if (!temp.exists() || temp.length() == 0L) return null
            val item = store.importPlainFile(temp, outName, "video/mp4")
            meta.update { it.copy(items = it.items + item) }
            return item
        } finally {
            try {
                if (temp.exists()) temp.delete()
            } catch (_: Exception) {
            }
        }
    }

    // ------------------------------------------------------------ import

    suspend fun import(
        uris: List<Uri>,
        mimeHint: String? = null,
        onProgress: (Int, Int) -> Unit
    ): List<String> {
        val imported = ArrayList<String>(uris.size)
        uris.forEachIndexed { index, uri ->
            onProgress(index, uris.size)
            try {
                val item = store.importUri(uri, mimeHint)
                meta.update { it.copy(items = it.items + item) }
                imported.add(item.id)
                // Analyse des visages immédiate si la fonction est activée.
                if (_faceEnabled.value) {
                    try {
                        analyzeFaces(listOf(item.id)) { _, _ -> }
                    } catch (_: Exception) {
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("Cryptery", "import échoué pour $uri", e)
            }
        }
        onProgress(uris.size, uris.size)
        return imported
    }

    // ------------------------------------------------------------ CRUD média

    suspend fun updateItem(id: String, block: (MediaItem) -> MediaItem) {
        meta.update { data ->
            data.copy(items = data.items.map { if (it.id == id) block(it) else it })
        }
    }

    suspend fun renameItem(id: String, name: String) {
        if (name.isBlank()) return
        updateItem(id) { it.copy(name = name.trim()) }
    }

    suspend fun addTags(ids: Set<String>, tags: List<String>) {
        val clean = tags.map { it.trim() }.filter { it.isNotEmpty() }
        if (ids.isEmpty() || clean.isEmpty()) return
        meta.update { data ->
            data.copy(items = data.items.map { item ->
                if (item.id in ids) {
                    val merged = LinkedHashSet(item.tags)
                    merged.addAll(clean)
                    item.copy(tags = merged.toList())
                } else item
            })
        }
    }

    /** Remplace completement les tags des medias donnes. */
    suspend fun setTags(ids: Set<String>, tags: List<String>) {
        val clean = tags.map { it.trim() }.filter { it.isNotEmpty() }
        if (ids.isEmpty()) return
        meta.update { data ->
            data.copy(items = data.items.map { item ->
                if (item.id in ids) item.copy(tags = clean) else item
            })
        }
    }

    suspend fun removeTags(ids: Set<String>, tags: List<String>) {
        val lower = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (ids.isEmpty() || lower.isEmpty()) return
        meta.update { data ->
            data.copy(items = data.items.map { item ->
                if (item.id in ids) {
                    item.copy(tags = item.tags.filter { it.lowercase() !in lower })
                } else item
            })
        }
    }

    suspend fun setDescription(ids: Set<String>, text: String, append: Boolean) {
        if (ids.isEmpty()) return
        meta.update { data ->
            data.copy(items = data.items.map { item ->
                if (item.id in ids) {
                    val next = if (append && item.description.isNotBlank()) {
                        item.description.trimEnd() + "\n" + text
                    } else text
                    item.copy(description = next)
                } else item
            })
        }
    }

    suspend fun deleteItems(ids: Set<String>) {
        if (ids.isEmpty()) return
        val data = state.value
        val faces = data.faces.filter { it.mediaId in ids }
        val keepFaceIds = faces.map { it.id }
        meta.update { d ->
            val personsLeft = d.persons.mapNotNull { p ->
                val still = d.faces.filter { it.personId == p.id && it.mediaId !in ids }
                if (still.isEmpty()) null else p.copy(count = still.size)
            }
            d.copy(
                items = d.items.filter { it.id !in ids },
                faces = d.faces.filter { it.mediaId !in ids },
                persons = personsLeft,
                albums = d.albums.map { a ->
                    if (a.coverId != null && a.coverId in ids) a.copy(coverId = null) else a
                }
            )
        }
        for (id in ids) store.delete(id, keepFaceIds)
    }

    suspend fun clearAll() {
        val data = state.value
        val faceIds = data.faces.map { it.id }
        meta.update { VaultData() }
        for (item in data.items) store.delete(item.id, faceIds)
    }

    // ------------------------------------------------------------ albums

    suspend fun createAlbum(name: String, ids: Set<String> = emptySet()): Album? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val existing = state.value.albums.firstOrNull { it.name.equals(clean, true) }
        val album = existing ?: Album(
            id = UUID.randomUUID().toString(),
            name = clean,
            createdAt = System.currentTimeMillis(),
            coverId = ids.firstOrNull()
        )
        meta.update { data ->
            val albums = if (existing == null) data.albums + album else data.albums
            data.copy(
                albums = albums,
                items = if (ids.isEmpty()) data.items else data.items.map { item ->
                    if (item.id in ids && item.albumIds.none { it == album.id }) {
                        item.copy(albumIds = item.albumIds + album.id)
                    } else item
                }
            )
        }
        return album
    }

    suspend fun renameAlbum(id: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        meta.update { data ->
            data.copy(albums = data.albums.map { if (it.id == id) it.copy(name = clean) else it })
        }
    }

    /** Renomme un tag partout dans le coffre. */
    suspend fun renameTag(old: String, new: String) {
        val from = old.trim()
        val to = new.trim()
        if (from.isEmpty() || to.isEmpty()) return
        meta.update { data ->
            data.copy(items = data.items.map { item ->
                if (item.tags.none { it.equals(from, true) }) {
                    item
                } else {
                    val tags = item.tags.map { if (it.equals(from, true)) to else it }.distinct()
                    item.copy(tags = tags)
                }
            })
        }
    }

    /** Retire un tag de tous les medias. */
    suspend fun deleteTag(tag: String) {
        val target = tag.trim()
        if (target.isEmpty()) return
        meta.update { data ->
            data.copy(items = data.items.map { item ->
                if (item.tags.any { it.equals(target, true) }) {
                    item.copy(tags = item.tags.filterNot { it.equals(target, true) })
                } else item
            })
        }
    }

    suspend fun deleteAlbum(id: String) {
        meta.update { data ->
            data.copy(
                albums = data.albums.filter { it.id != id },
                items = data.items.map { item ->
                    if (id in item.albumIds) item.copy(albumIds = item.albumIds - id) else item
                }
            )
        }
    }

    suspend fun addToAlbum(ids: Set<String>, albumId: String) {
        if (ids.isEmpty()) return
        meta.update { data ->
            if (data.albums.none { it.id == albumId }) return@update data
            data.copy(
                albums = data.albums.map {
                    if (it.id == albumId && it.coverId == null) {
                        it.copy(coverId = ids.firstOrNull())
                    } else it
                },
                items = data.items.map { item ->
                    if (item.id in ids && albumId !in item.albumIds) {
                        item.copy(albumIds = item.albumIds + albumId)
                    } else item
                }
            )
        }
    }

    suspend fun removeFromAlbum(ids: Set<String>, albumId: String) {
        if (ids.isEmpty()) return
        meta.update { data ->
            data.copy(items = data.items.map { item ->
                if (item.id in ids && albumId in item.albumIds) {
                    item.copy(albumIds = item.albumIds - albumId)
                } else item
            })
        }
    }

    /** Retire les medias de tous leurs albums (avant de les ranger ailleurs). */
    suspend fun clearAlbums(ids: Set<String>) {
        if (ids.isEmpty()) return
        meta.update { data ->
            data.copy(items = data.items.map { item ->
                if (item.id in ids && item.albumIds.isNotEmpty()) {
                    item.copy(albumIds = emptyList())
                } else item
            })
        }
    }

    /** Extrait la derniere image d'une video et l'enregistre comme nouvelle photo. */
    suspend fun extractLastFrame(mediaId: String): MediaItem? {
        val item = state.value.items.firstOrNull { it.id == mediaId } ?: return null
        if (!item.isVideo) return null
        val duration = if (item.durationMs > 0L) item.durationMs else 3000L
        val at = (duration - 150L).coerceAtLeast(0L)
        val bmp = store.videoFrame(mediaId, at, precise = true) ?: return null
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US)
            .format(java.util.Date())
        val newItem = store.importBitmap(
            bmp = bmp,
            name = "Image_" + stamp + ".jpg",
            tags = item.tags,
            albumIds = item.albumIds,
            takenAt = item.takenAt
        )
        meta.update { data -> data.copy(items = data.items + newItem) }
        return newItem
    }

    // ------------------------------------------------------------ visages

    /** Détecte et regroupe les visages des médias demandés (non encore analysés). */
    suspend fun analyzeFaces(
        mediaIds: List<String>? = null,
        onProgress: (Int, Int) -> Unit
    ) = withContext(Dispatchers.Default) {
        if (!_faceEnabled.value) {
            onProgress(0, 0)
            return@withContext
        }
        val snapshot = state.value
        val targets = snapshot.items.filter { item ->
            (mediaIds == null || item.id in mediaIds) && !item.facesAnalyzed
        }
        if (targets.isEmpty()) {
            onProgress(0, 0)
            return@withContext
        }
        val thr = threshold.value
        val persons = snapshot.persons.associateBy { it.id }.toMutableMap()
        val newFaces = ArrayList<FaceRecord>()
        var done = 0
        for (item in targets) {
            onProgress(done, targets.size)
            done++
            val bitmap: Bitmap? = try {
                if (item.isVideo) store.videoFrame(item.id, 1000L) else store.image(item.id, 1024)
            } catch (e: Exception) {
                null
            }
            if (bitmap == null) {
                meta.update { d ->
                    d.copy(items = d.items.map { if (it.id == item.id) it.copy(facesAnalyzed = true) else it })
                }
                continue
            }
            val detected = try {
                faceEngine.analyze(bitmap)
            } catch (e: Exception) {
                emptyList()
            }
            // Coordonnées normalisées sur l'image d'analyse (reportées à l'échelle de la vignette)
            for (face in detected) {
                val faceId = UUID.randomUUID().toString()
                store.saveFaceCrop(faceId, face.crop)
                val (personId, updated) = assignPerson(persons.values.toList(), face.embedding, thr)
                persons[personId] = updated
                newFaces.add(
                    FaceRecord(
                        id = faceId,
                        mediaId = item.id,
                        personId = personId,
                        box = listOf(
                            face.box.left, face.box.top, face.box.right, face.box.bottom
                        ),
                        emb = Embedding.encode(face.embedding),
                        addedAt = System.currentTimeMillis()
                    )
                )
            }
            try {
                bitmap.recycle()
            } catch (_: Exception) {
            }
            val current = newFaces.filter { it.mediaId == item.id }
            meta.update { d ->
                d.copy(
                    items = d.items.map { if (it.id == item.id) it.copy(facesAnalyzed = true) else it },
                    faces = d.faces.filter { f -> f.mediaId != item.id } + current,
                    persons = persons.values.toList()
                )
            }
        }
        meta.update { d -> d.copy(persons = persons.values.toList()) }
        onProgress(targets.size, targets.size)
    }

    private fun assignPerson(existing: List<Person>, emb: FloatArray, thr: Float): Pair<String, Person> {
        var best: Person? = null
        var bestScore = -1f
        for (p in existing) {
            val c = Embedding.decode(p.centroid)
            if (c.isEmpty()) continue
            val s = Embedding.cosine(c, emb)
            if (s > bestScore) {
                bestScore = s
                best = p
            }
        }
        if (best != null && bestScore >= thr) {
            val merged = Embedding.merge(Embedding.decode(best.centroid), best.count, emb)
            return best.id to best.copy(centroid = Embedding.encode(merged), count = best.count + 1)
        }
        val person = Person(
            id = UUID.randomUUID().toString(),
            name = nextPersonName(existing),
            createdAt = System.currentTimeMillis(),
            centroid = Embedding.encode(emb),
            count = 1
        )
        return person.id to person
    }

    private fun nextPersonName(persons: List<Person>): String {
        var n = persons.size + 1
        val names = persons.map { it.name }.toSet()
        while (names.contains("Personne $n")) n++
        return "Personne $n"
    }

    suspend fun renamePerson(id: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        meta.update { data ->
            data.copy(persons = data.persons.map { if (it.id == id) it.copy(name = clean) else it })
        }
    }

    suspend fun deletePerson(id: String) {
        val gone = state.value.faces.filter { it.personId == id }
        meta.update { data ->
            data.copy(
                persons = data.persons.filter { it.id != id },
                faces = data.faces.filter { it.personId != id }
            )
        }
        for (f in gone) store.deleteFace(f.id)
    }

    /** Fusionne plusieurs groupes de visages en un seul (le plus gros garde son nom). */
    suspend fun mergePersonsGroup(ids: Set<String>): String? {
        if (ids.size < 2) return null
        val data = state.value
        val selected = data.persons.filter { ids.contains(it.id) }
        if (selected.size < 2) return null
        val target = selected.maxByOrNull { p -> data.faces.count { it.personId == p.id } } ?: return null
        meta.update { d ->
            val faces = d.faces.map { face ->
                val pid = face.personId
                if (pid != null && pid != target.id && ids.contains(pid)) {
                    face.copy(personId = target.id)
                } else face
            }
            val ofTarget = faces.filter { it.personId == target.id }
            var centroid = FloatArray(0)
            for (f in ofTarget) {
                val e = Embedding.decode(f.emb)
                if (e.isEmpty()) continue
                centroid = if (centroid.isEmpty()) e else Embedding.merge(centroid, 1, e)
            }
            d.copy(
                persons = d.persons
                    .filter { it.id == target.id || !ids.contains(it.id) }
                    .map {
                        if (it.id == target.id) {
                            it.copy(
                                centroid = if (centroid.isEmpty()) it.centroid else Embedding.encode(centroid),
                                count = ofTarget.size
                            )
                        } else it
                    },
                faces = faces
            )
        }
        return target.name
    }

    /** Applique le nom de chaque personne selectionnee comme tag sur ses medias. */
    suspend fun tagPersonsGroup(ids: Set<String>): Int {
        val data = state.value
        var tagged = 0
        for (person in data.persons.filter { ids.contains(it.id) }) {
            if (person.name.isBlank() || person.name.startsWith("Personne ")) continue
            val media = data.faces.filter { it.personId == person.id }.map { it.mediaId }.toSet()
            if (media.isEmpty()) continue
            addTags(media, listOf(person.name))
            tagged++
        }
        return tagged
    }

    /** Tous les medias des personnes selectionnees. */
    suspend fun mediaIdsForPersons(ids: Set<String>): Set<String> {
        val data = state.value
        return data.faces.filter { f -> f.personId != null && ids.contains(f.personId) }
            .map { it.mediaId }
            .toSet()
    }

    suspend fun mergePersons(fromId: String, intoId: String) {
        if (fromId == intoId) return
        meta.update { data ->
            val faces = data.faces.map { if (it.personId == fromId) it.copy(personId = intoId) else it }
            val ofInto = faces.filter { it.personId == intoId }
            var centroid = FloatArray(0)
            for (f in ofInto) {
                val e = Embedding.decode(f.emb)
                if (e.isEmpty()) continue
                centroid = if (centroid.isEmpty()) e else Embedding.merge(centroid, 1, e)
            }
            val into = data.persons.firstOrNull { it.id == intoId }
            val updatedInto = into?.copy(
                centroid = if (centroid.isEmpty()) into.centroid else Embedding.encode(centroid),
                count = ofInto.size
            )
            data.copy(
                persons = data.persons.filter { it.id != fromId }
                    .map { if (it.id == intoId && updatedInto != null) updatedInto else it },
                faces = faces
            )
        }
    }

    /** Recalcule tous les groupes avec un nouveau seuil de similarité. */
    suspend fun recluster(thresholdValue: Float, onProgress: (Int, Int) -> Unit = { _, _ -> }) =
        withContext(Dispatchers.Default) {
            setThreshold(thresholdValue)
            val data = state.value
            val faces = data.faces.sortedBy { it.addedAt }
            val clusters = ArrayList<MutableList<FaceRecord>>()
            val centroids = ArrayList<FloatArray>()
            faces.forEachIndexed { index, face ->
                if (index % 25 == 0) onProgress(index, faces.size)
                val emb = Embedding.decode(face.emb)
                if (emb.isEmpty()) return@forEachIndexed
                var bestIdx = -1
                var bestSim = -1f
                for (i in centroids.indices) {
                    val s = Embedding.cosine(centroids[i], emb)
                    if (s > bestSim) {
                        bestSim = s
                        bestIdx = i
                    }
                }
                if (bestIdx >= 0 && bestSim >= thresholdValue) {
                    clusters[bestIdx].add(face)
                    centroids[bestIdx] = Embedding.merge(centroids[bestIdx], clusters[bestIdx].size - 1, emb)
                } else {
                    clusters.add(mutableListOf(face))
                    centroids.add(emb.copyOf())
                }
            }
            // Réattribue les noms existants par recouvrement majoritaire
            val oldPersons = data.persons.associateBy { it.id }
            val assigned = ArrayList<Person>(clusters.size)
            val usedIds = HashSet<String>()
            val faceOwners = HashMap<String, String>()
            clusters.forEachIndexed { idx, cluster ->
                val votes = HashMap<String, Int>()
                for (f in cluster) {
                    val pid = f.personId ?: continue
                    votes[pid] = (votes[pid] ?: 0) + 1
                }
                val winner = votes.entries.sortedByDescending { it.value }.firstOrNull()
                    ?.takeIf { it.key !in usedIds }?.key
                val person = if (winner != null && oldPersons[winner] != null) {
                    oldPersons[winner]!!.copy(count = cluster.size)
                } else {
                    Person(
                        id = UUID.randomUUID().toString(),
                        name = nextPersonName(oldPersons.values.filter { it.id in usedIds } + assigned),
                        createdAt = System.currentTimeMillis(),
                        count = cluster.size
                    )
                }
                usedIds.add(person.id)
                assigned.add(person)
                for (f in cluster) faceOwners[f.id] = person.id
            }
            meta.update { d ->
                d.copy(
                    persons = assigned,
                    faces = d.faces.map { f ->
                        val owner = faceOwners[f.id]
                        if (owner != null && owner != f.personId) f.copy(personId = owner) else f
                    }
                )
            }
            onProgress(faces.size, faces.size)
        }

    suspend fun mediaIdsForPerson(personId: String): Set<String> =
        state.value.faces.filter { it.personId == personId }.map { it.mediaId }.toSet()

    /** Tag (ou album) automatique pour une personne. */
    suspend fun tagPerson(personId: String, tag: String) {
        val ids = mediaIdsForPerson(personId)
        addTags(ids, listOf(tag))
    }

    /** Crée un album par personne nommée et y range automatiquement ses médias. */
    suspend fun albumsFromPersons(onProgress: (Int, Int) -> Unit = { _, _ -> }): Int {
        val data = state.value
        val persons = data.persons.filter { !it.name.startsWith("Personne ") && it.name.isNotBlank() }
        var created = 0
        persons.forEachIndexed { index, person ->
            onProgress(index, persons.size)
            val ids = data.faces.filter { it.personId == person.id }.map { it.mediaId }.toSet()
            if (ids.isEmpty()) return@forEachIndexed
            val album = createAlbum(person.name, ids)
            if (album != null) {
                addToAlbum(ids, album.id)
                created++
            }
        }
        onProgress(persons.size, persons.size)
        return created
    }

    // ------------------------------------------------------------ export

    suspend fun exportItems(ids: Set<String>, onProgress: (Int, Int) -> Unit): Int =
        withContext(Dispatchers.IO) {
            val items = state.value.items.filter { it.id in ids }
            var count = 0
            items.forEachIndexed { index, item ->
                onProgress(index, items.size)
                try {
                    val reader = store.openReader(item.id) ?: return@forEachIndexed
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
                            put(MediaStore.MediaColumns.MIME_TYPE, item.mime)
                            put(
                                MediaStore.MediaColumns.RELATIVE_PATH,
                                Environment.DIRECTORY_DOWNLOADS + "/Cryptery"
                            )
                        }
                        val uri = ctx.contentResolver.insert(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                        )
                        if (uri != null) {
                            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                                com.cryptery.vault.crypto.VaultInputStream(reader).use { ins ->
                                    ins.copyTo(out)
                                }
                            }
                            count++
                        }
                    } else {
                        val dir = File(ctx.getExternalFilesDir(null), "export")
                        dir.mkdirs()
                        val out = File(dir, item.name)
                        com.cryptery.vault.crypto.VaultInputStream(reader).use { ins ->
                            out.outputStream().use { ins.copyTo(it) }
                        }
                        count++
                    }
                } catch (e: Exception) {
                    // ignore ce fichier
                }
            }
            onProgress(items.size, items.size)
            count
        }

    /**
     * Sauvegarde complète du coffre dans un seul fichier chiffré par [password] :
     * métadonnées (albums, tags, descriptions, personnes, visages) + tous les médias.
     * Le fichier est écrit dans Téléchargements/Cryptery (Android 10+) ou dans
     * le dossier privé de l'application sinon.
     */
    suspend fun exportFullBackup(
        password: CharArray,
        onProgress: (Int, Int) -> Unit
    ): String? = withContext(Dispatchers.IO) {
        val data = state.value
        val items = data.items
        val json = kotlinx.serialization.json.Json { encodeDefaults = true }
        val metadata = json.encodeToString(VaultData.serializer(), data).encodeToByteArray()
        val name = "cryptery-backup-" +
            SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".cryptery"
        val temp = File(ctx.cacheDir, "backup_${UUID.randomUUID()}.tmp")
        try {
            com.cryptery.vault.crypto.BackupWriter(temp, password).use { w ->
                w.writeLong(metadata.size.toLong())
                w.write(metadata)
                w.writeInt(items.size)
                val chunk = ByteArray(64 * 1024)
                items.forEachIndexed { index, item ->
                    onProgress(index, items.size)
                    val reader = store.openReader(item.id)
                    if (reader == null) {
                        // Média absent : on écrit un id vide pour signaler l'absence.
                        w.writeInt(0)
                        return@forEachIndexed
                    }
                    val idBytes = item.id.encodeToByteArray()
                    w.writeInt(idBytes.size)
                    w.write(idBytes)
                    w.writeLong(reader.plainSize)
                    com.cryptery.vault.crypto.VaultInputStream(reader).use { ins ->
                        while (true) {
                            val n = ins.read(chunk)
                            if (n <= 0) break
                            w.write(chunk, 0, n)
                        }
                    }
                }
                onProgress(items.size, items.size)
            }
            var saved = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/Cryptery"
                    )
                }
                val uri = ctx.contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                )
                if (uri != null) {
                    ctx.contentResolver.openOutputStream(uri)?.use { out ->
                        temp.inputStream().use { it.copyTo(out) }
                    }
                    saved = true
                }
            } else {
                val dir = File(ctx.getExternalFilesDir(null), "export")
                dir.mkdirs()
                val out = File(dir, name)
                temp.inputStream().use { ins -> out.outputStream().use { ins.copyTo(it) } }
                saved = true
            }
            temp.delete()
            if (saved) name else null
        } catch (e: Exception) {
            temp.delete()
            null
        }
    }

    /**
     * Restaure une sauvegarde complète créée par [exportFullBackup]. Le contenu
     * actuel du coffre est remplacé par celui de la sauvegarde (médias + métadonnées).
     * Renvoie false si le mot de passe est faux ou le fichier invalide (le coffre
     * actuel n'est alors pas modifié).
     */
    suspend fun restoreFullBackup(
        uri: Uri,
        password: CharArray,
        onProgress: (Int, Int) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val staged = LinkedHashMap<String, File>()
        store.clearRestoreStaging()
        try {
            val raw = ctx.contentResolver.openInputStream(uri)
                ?: return@withContext false
            var restored: VaultData? = null
            com.cryptery.vault.crypto.BackupInputStream(raw, password).use { ins ->
                val metaLen = com.cryptery.vault.crypto.BackupStreams.readLong(ins)
                if (metaLen <= 0L || metaLen > 64L * 1024 * 1024) return@withContext false
                val metaBytes = ByteArray(metaLen.toInt())
                com.cryptery.vault.crypto.BackupStreams.readFully(ins, metaBytes)
                val json = kotlinx.serialization.json.Json {
                    ignoreUnknownKeys = true
                    encodeDefaults = true
                }
                val data = json.decodeFromString(
                    VaultData.serializer(), metaBytes.decodeToString()
                )
                val count = com.cryptery.vault.crypto.BackupStreams.readInt(ins)
                if (count < 0 || count > 1_000_000) return@withContext false
                for (i in 0 until count) {
                    onProgress(i, count)
                    val idLen = com.cryptery.vault.crypto.BackupStreams.readInt(ins)
                    if (idLen == 0) continue
                    if (idLen < 1 || idLen > 256) return@withContext false
                    val idBytes = ByteArray(idLen)
                    com.cryptery.vault.crypto.BackupStreams.readFully(ins, idBytes)
                    val id = String(idBytes, Charsets.UTF_8)
                    val size = com.cryptery.vault.crypto.BackupStreams.readLong(ins)
                    if (size < 0L) return@withContext false
                    val limited = com.cryptery.vault.crypto.LimitedInputStream(ins, size)
                    val file = store.stageMedia(id, limited)
                    if (limited.remaining() != 0L) return@withContext false
                    staged[id] = file
                }
                restored = data
            }
            val data = restored ?: return@withContext false
            onProgress(data.items.size, data.items.size)
            store.replaceAllMedia(staged)
            staged.clear()
            meta.update { data }
            true
        } catch (e: Exception) {
            false
        } finally {
            staged.values.forEach { it.delete() }
            store.clearRestoreStaging()
        }
    }

    fun close() {
        faceEngine.close()
    }
}
