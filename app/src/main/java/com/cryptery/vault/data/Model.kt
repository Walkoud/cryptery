package com.cryptery.vault.data

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

@Serializable
data class MediaItem(
    val id: String,
    val name: String,
    val mime: String,
    val kind: String,               // "image" | "video"
    val size: Long,
    val addedAt: Long,
    /** Date de prise de vue / création d'origine (0 si inconnue). */
    val takenAt: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val albumIds: List<String> = emptyList(),
    val facesAnalyzed: Boolean = false
) {
    val isVideo: Boolean get() = kind == "video"

    /** Date affichée et utilisée pour le tri : date d'origine si connue, sinon import. */
    val dateMs: Long get() = if (takenAt > 0L) takenAt else addedAt
}

@Serializable
data class Album(
    val id: String,
    val name: String,
    val createdAt: Long,
    val coverId: String? = null
)

@Serializable
data class Person(
    val id: String,
    val name: String,
    val createdAt: Long,
    /** Centroïde des empreintes du visage (float32 -> Base64). */
    val centroid: String = "",
    /** Nombre d'empreintes moyennées dans [centroid]. */
    val count: Int = 0
)

@Serializable
data class FaceRecord(
    val id: String,
    val mediaId: String,
    val personId: String?,
    val box: List<Int> = emptyList(),   // left, top, right, bottom (coordonnées de l'image source)
    /** Empreinte faciale normalisée L2 (float32 -> Base64). */
    val emb: String,
    val score: Float = 0f,
    val addedAt: Long = 0L
)

@Serializable
data class VaultData(
    val version: Int = 1,
    val items: List<MediaItem> = emptyList(),
    val albums: List<Album> = emptyList(),
    val persons: List<Person> = emptyList(),
    val faces: List<FaceRecord> = emptyList()
)

// ---------------------------------------------------------------- embeddings

object Embedding {
    fun encode(values: FloatArray): String {
        val buf = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in values) buf.putFloat(v)
        return Base64.getEncoder().encodeToString(buf.array())
    }

    fun decode(text: String): FloatArray {
        if (text.isEmpty()) return FloatArray(0)
        return try {
            val bytes = Base64.getDecoder().decode(text)
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val out = FloatArray(bytes.size / 4)
            for (i in out.indices) out[i] = buf.getFloat()
            out
        } catch (e: Exception) {
            FloatArray(0)
        }
    }

    fun normalize(v: FloatArray): FloatArray {
        var sum = 0f
        for (x in v) sum += x * x
        val norm = kotlin.math.sqrt(sum)
        if (norm <= 1e-9f) return v
        return FloatArray(v.size) { v[it] / norm }
    }

    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return -1f
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        if (na <= 0f || nb <= 0f) return -1f
        return dot / (kotlin.math.sqrt(na) * kotlin.math.sqrt(nb))
    }

    /** Moyenne pondérée puis renormalisation (pour les centroïdes). */
    fun merge(centroid: FloatArray, count: Int, other: FloatArray): FloatArray {
        if (centroid.isEmpty()) return normalize(other)
        if (centroid.size != other.size) return normalize(other)
        val out = FloatArray(centroid.size)
        val w = count.coerceAtLeast(1)
        for (i in out.indices) out[i] = (centroid[i] * w + other[i]) / (w + 1)
        return normalize(out)
    }
}

// ---------------------------------------------------------------- recherche

enum class SortOrder(val label: String) {
    DATE_DESC("Plus récents"),
    DATE_ASC("Plus anciens"),
    NAME_ASC("Nom A→Z"),
    SIZE_DESC("Plus lourds")
}

enum class KindFilter(val label: String) {
    ALL("Tout"),
    IMAGES("Images"),
    VIDEOS("Vidéos")
}

data class Filters(
    val query: String = "",
    val tags: Set<String> = emptySet(),
    /** Tags exclus : un média portant l'un de ces tags est écarté. */
    val excludedTags: Set<String> = emptySet(),
    val albumId: String? = null,
    val personId: String? = null,
    /** Personnes exclues : un média contenant l'un de ces visages est écarté. */
    val excludedPersonIds: Set<String> = emptySet(),
    val kind: KindFilter = KindFilter.ALL,
    /** Durée minimale (ms) des vidéos ; 0 = pas de limite. */
    val minDurationMs: Long = 0L,
    /** Durée maximale (ms) des vidéos ; 0 = pas de limite. */
    val maxDurationMs: Long = 0L,
    val sort: SortOrder = SortOrder.DATE_DESC,
    val favoritesOnly: Boolean = false
) {
    /** Nombre de filtres actifs (hors tri), pour le badge du bouton « Filtres ». */
    val activeCount: Int
        get() = listOf(
            tags.isNotEmpty(),
            excludedTags.isNotEmpty(),
            albumId != null,
            personId != null,
            excludedPersonIds.isNotEmpty(),
            kind != KindFilter.ALL,
            minDurationMs > 0L || maxDurationMs > 0L,
            favoritesOnly
        ).count { it }

    /** Libellé court du filtre de durée, ou null. */
    val durationLabel: String?
        get() = when {
            minDurationMs > 0L && maxDurationMs > 0L ->
                ">= ${minDurationMs / 1000}s et <= ${maxDurationMs / 1000}s"
            minDurationMs > 0L -> ">= ${minDurationMs / 1000}s"
            maxDurationMs > 0L -> "<= ${maxDurationMs / 1000}s"
            else -> null
        }
}

object Search {

    /** Minuscules + suppression des accents, pour une recherche tolérante. */
    fun fold(text: String): String {
        val decomposed = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{Mn}+"), "").lowercase()
    }

    /** Texte dans lequel on cherche : nom, description, tags, noms d'albums, noms de personnes. */
    fun haystack(item: MediaItem, data: VaultData, albumNames: Map<String, String>, personNames: Map<String, String>): String {
        val sb = StringBuilder()
        sb.append(item.name).append(' ')
        sb.append(item.description).append(' ')
        for (t in item.tags) sb.append(t).append(' ')
        for (a in item.albumIds) albumNames[a]?.let { sb.append(it).append(' ') }
        for (p in data.faces) {
            if (p.mediaId == item.id) {
                val pid = p.personId
                if (pid != null) {
                    val name = personNames[pid]
                    if (name != null) sb.append(name).append(' ')
                }
            }
        }
        return sb.toString().lowercase()
    }
    fun matches(item: MediaItem, filters: Filters, data: VaultData, haystack: String): Boolean {
        if (filters.kind == KindFilter.IMAGES && item.isVideo) return false
        if (filters.kind == KindFilter.VIDEOS && !item.isVideo) return false
        if (filters.albumId != null && !item.albumIds.contains(filters.albumId)) return false
        if (filters.personId != null) {
            val ok = data.faces.any { it.mediaId == item.id && it.personId == filters.personId }
            if (!ok) return false
        }
        if (filters.tags.isNotEmpty()) {
            val lower = item.tags.map { fold(it) }
            if (!filters.tags.all { lower.contains(fold(it)) }) return false
        }
        if (filters.excludedTags.isNotEmpty()) {
            val lower = item.tags.map { fold(it) }
            if (filters.excludedTags.any { lower.contains(fold(it)) }) return false
        }
        if (filters.excludedPersonIds.isNotEmpty()) {
            val hasExcluded = data.faces.any { face ->
                face.mediaId == item.id &&
                    face.personId != null &&
                    filters.excludedPersonIds.contains(face.personId)
            }
            if (hasExcluded) return false
        }
        // Filtre de duree : ne concerne que les videos (les images sont ecartees).
        if (filters.minDurationMs > 0L || filters.maxDurationMs > 0L) {
            if (!item.isVideo) return false
            if (filters.minDurationMs > 0L && item.durationMs < filters.minDurationMs) return false
            if (filters.maxDurationMs > 0L && item.durationMs > filters.maxDurationMs) return false
        }
        if (filters.favoritesOnly && item.tags.none { fold(it) == "favori" }) return false
        val q = fold(filters.query).trim()
        if (q.isNotEmpty()) {
            val tokens = q.split(' ', ',', ';').filter { it.isNotBlank() }
            if (!tokens.all { haystack.contains(it) }) return false
        }
        return true
    }

    fun apply(items: List<MediaItem>, filters: Filters, data: VaultData): List<MediaItem> {
        val albumNames = data.albums.associate { it.id to it.name }
        val personNames = data.persons.associate { it.id to it.name }
        val hay = HashMap<String, String>(items.size)
        for (item in items) hay[item.id] = fold(haystack(item, data, albumNames, personNames))
        val filtered = items.filter { matches(it, filters, data, hay[it.id] ?: "") }
        return when (filters.sort) {
            SortOrder.DATE_DESC -> filtered.sortedByDescending { it.dateMs }
            SortOrder.DATE_ASC -> filtered.sortedBy { it.dateMs }
            SortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            SortOrder.SIZE_DESC -> filtered.sortedByDescending { it.size }
        }
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format("%.2f Go", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format("%.1f Mo", bytes / (1024.0 * 1024))
    bytes >= 1024L -> String.format("%.0f Ko", bytes / 1024.0)
    else -> "$bytes o"
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}
