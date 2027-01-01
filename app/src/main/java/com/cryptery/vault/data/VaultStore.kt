package com.cryptery.vault.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import com.cryptery.vault.crypto.VaultFormat
import com.cryptery.vault.crypto.VaultIo
import com.cryptery.vault.crypto.VaultReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.crypto.SecretKey

/**
 * Stockage physique : fichiers chiffrés dans le répertoire privé de l'application.
 *   files/v/<id>.bin     médias
 *   files/t/<id>.bin     vignettes (JPEG chiffré)
 *   files/f/<id>.bin     miniatures de visages (JPEG chiffré)
 */
class VaultStore(private val ctx: Context, private val key: SecretKey) {

    private val root = File(ctx.filesDir, "v").apply { mkdirs() }
    private val thumbsDir = File(ctx.filesDir, "t").apply { mkdirs() }
    private val facesDir = File(ctx.filesDir, "f").apply { mkdirs() }

    private val thumbCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun mediaFile(id: String): File = File(root, "$id.bin")
    fun thumbFile(id: String): File = File(thumbsDir, "$id.bin")
    fun faceFile(id: String): File = File(facesDir, "$id.bin")

    fun openReader(id: String): VaultReader? = try {
        val f = mediaFile(id)
        if (f.exists()) VaultReader(f, key) else null
    } catch (e: Exception) {
        null
    }

    // ------------------------------------------------------------ import

    suspend fun importUri(uri: Uri, mimeHint: String? = null): MediaItem = withContext(Dispatchers.IO) {
        val resolver = ctx.contentResolver
        var name: String? = null
        var mime: String? = null
        try {
            resolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) name = c.getString(nameIdx)
                    val mimeIdx = c.getColumnIndex("mime_type")
                    if (mimeIdx >= 0) mime = c.getString(mimeIdx)
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("Cryptery", "métadonnées illisibles pour $uri", e)
        }
        if (mime.isNullOrBlank() || mime == "application/octet-stream") {
            mime = try {
                resolver.getType(uri)
            } catch (e: Exception) {
                null
            }
        }
        if (mime.isNullOrBlank() || mime == "application/octet-stream") mime = mimeHint
        val resolvedName = name?.takeIf { it.isNotBlank() } ?: "media"
        val mimeType = mime ?: "application/octet-stream"

        val isVideo = mimeType.startsWith("video") ||
            resolvedName.lowercase().matches(Regex(".*\\.(mp4|mov|mkv|webm|avi|3gp|m4v)$"))
        val isImage = mimeType.startsWith("image") ||
            resolvedName.lowercase().matches(Regex(".*\\.(jpe?g|png|gif|webp|bmp|heic|heif|avif)$"))
        if (!isVideo && !isImage) throw IllegalArgumentException("Type non géré : $mimeType")

        val fileName = if (resolvedName.contains('.')) {
            resolvedName
        } else {
            resolvedName + defaultExtension(if (isVideo) "video" else "image", mimeType)
        }

        val id = UUID.randomUUID().toString()
        val dest = mediaFile(id)
        val plainSize = resolver.openInputStream(uri)?.use { ins ->
            VaultFormat.encrypt(ins, dest, key)
        } ?: throw IllegalStateException("Impossible d'ouvrir le fichier")

        var width = 0
        var height = 0
        var duration = 0L
        var thumb: Bitmap? = null
        val kind = if (isVideo) "video" else "image"

        if (kind == "image") {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                VaultIo.input(dest, key).use { BitmapFactory.decodeStream(it, null, bounds) }
                width = bounds.outWidth
                height = bounds.outHeight
            } catch (_: Exception) {
            }
            thumb = try {
                decodeImage(dest, thumbMaxDim())
            } catch (e: Exception) {
                null
            }
            if (thumb != null && width == 0) {
                width = thumb.width
                height = thumb.height
            }
        } else {
            val meta = try {
                videoMeta(dest)
            } catch (e: Exception) {
                null
            }
            if (meta != null) {
                width = meta.first
                height = meta.second
                duration = meta.third
                thumb = try {
                    frameAt(dest, Math.min(duration / 3, 3000L))
                } catch (e: Exception) {
                    null
                }
            }
        }
        thumb?.let { saveThumb(id, it) }

        // Date d'origine (prise de vue) plutôt que date d'import : EXIF, puis
        // métadonnées du fournisseur (MediaStore), puis métadonnées vidéo.
        val takenAt = originalDate(uri, dest, kind)

        MediaItem(
            id = id,
            name = fileName,
            mime = mimeType,
            kind = kind,
            size = plainSize,
            addedAt = System.currentTimeMillis(),
            takenAt = takenAt,
            width = width,
            height = height,
            durationMs = duration
        )
    }

    /**
     * Récupère la date de création d'origine du média :
     * 1) EXIF DateTimeOriginal (images), 2) MediaStore DATE_TAKEN/DATE_MODIFIED, 3) vidéo.
     */
    private fun originalDate(uri: Uri, dest: File, kind: String): Long {
        if (kind == "image") {
            try {
                VaultIo.input(dest, key).use { stream ->
                    val exif = ExifInterface(stream)
                    val text = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                    val offset = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
                    if (!text.isNullOrBlank()) {
                        val sdf = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
                        sdf.timeZone = parseOffset(offset) ?: TimeZone.getDefault()
                        val parsed = try {
                            sdf.parse(text)
                        } catch (e: Exception) {
                            null
                        }
                        val time = parsed?.time ?: 0L
                        if (time > 0L) return time
                    }
                }
            } catch (_: Exception) {
            }
        }

        try {
            val cols = arrayOf(
                MediaStore.MediaColumns.DATE_TAKEN,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.DATE_ADDED
            )
            ctx.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val taken = c.getLong(0)
                    if (taken > 0L) return taken
                    val modified = c.getLong(1)
                    if (modified > 0L) return modified * 1000L
                    val added = c.getLong(2)
                    if (added > 0L) return added * 1000L
                }
            }
        } catch (_: Exception) {
        }

        if (kind == "video") {
            try {
                videoDate(dest)?.let { return it }
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    private fun parseOffset(offset: String?): TimeZone? {
        if (offset.isNullOrBlank()) return null
        return try {
            // Format EXIF : "+02:00"
            val sign = if (offset.startsWith("-")) -1 else 1
            val clean = offset.removePrefix("+").removePrefix("-")
            val parts = clean.split(":")
            val hours = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val minutes = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val millis = sign * ((hours * 60 + minutes) * 60_000)
            TimeZone.getTimeZone("GMT") .also { it.rawOffset = millis }
        } catch (e: Exception) {
            null
        }
    }

    private fun videoDate(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        var ds: MediaDataSource? = null
        try {
            ds = dataSource(file)
            retriever.setDataSource(ds)
            val text = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                ?: return null
            val sdf = SimpleDateFormat("yyyyMMdd'T'HHmmss.SSS'Z'", Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            return sdf.parse(text)?.time
        } catch (e: Exception) {
            return null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
            try {
                ds?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun defaultExtension(kind: String, mime: String): String = when {
        mime.contains("jpeg") -> ".jpg"
        mime.contains("png") -> ".png"
        mime.contains("webp") -> ".webp"
        mime.contains("gif") -> ".gif"
        mime.contains("heic") || mime.contains("heif") -> ".heic"
        mime.contains("mp4") || mime.contains("264") -> ".mp4"
        mime.contains("quicktime") -> ".mov"
        mime.contains("matroska") -> ".mkv"
        mime.contains("webm") -> ".webm"
        mime.contains("3gpp") -> ".3gp"
        kind == "video" -> ".mp4"
        else -> ".jpg"
    }

    /** Importe un fichier en clair produit par l'application (montage vidéo) puis l'efface du cache. */
    suspend fun importPlainFile(file: File, name: String, mime: String): MediaItem =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val dest = mediaFile(id)
            val size = file.inputStream().use { VaultFormat.encrypt(it, dest, key) }
            val kind = if (mime.startsWith("video")) "video" else "image"
            var width = 0
            var height = 0
            var duration = 0L
            var thumb: Bitmap? = null
            if (kind == "video") {
                val meta = try {
                    videoMeta(dest)
                } catch (e: Exception) {
                    null
                }
                if (meta != null) {
                    width = meta.first
                    height = meta.second
                    duration = meta.third
                    thumb = try {
                        frameAt(dest, minOf(duration / 5, 2000L))
                    } catch (e: Exception) {
                        null
                    }
                }
            } else {
                thumb = try {
                    decodeImage(dest, thumbMaxDim())
                } catch (e: Exception) {
                    null
                }
                if (thumb != null) {
                    width = thumb.width
                    height = thumb.height
                }
            }
            thumb?.let { saveThumb(id, it) }
            MediaItem(
                id = id,
                name = name,
                mime = mime,
                kind = kind,
                size = size,
                addedAt = System.currentTimeMillis(),
                takenAt = System.currentTimeMillis(),
                width = width,
                height = height,
                durationMs = duration,
                facesAnalyzed = true
            )
        }

    private fun thumbMaxDim(): Int = 720

    // ------------------------------------------------------------ vignettes

    suspend fun saveThumb(id: String, bmp: Bitmap) = withContext(Dispatchers.IO) {
        val scaled = scaleDown(bmp, 512)
        val bytes = java.io.ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            out.toByteArray()
        }
        VaultFormat.encryptBytes(bytes, thumbFile(id), key)
        thumbCache.put(id, scaled)
        Unit
    }

    /** Enregistre un Bitmap comme nouvelle image chiffree dans le coffre. */
    suspend fun importBitmap(
        bmp: Bitmap,
        name: String,
        tags: List<String> = emptyList(),
        albumIds: List<String> = emptyList(),
        takenAt: Long = 0L
    ): MediaItem = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val dest = mediaFile(id)
        val width = bmp.width
        val height = bmp.height
        val bytes = java.io.ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
            out.toByteArray()
        }
        val plainSize = java.io.ByteArrayInputStream(bytes).use {
            VaultFormat.encrypt(it, dest, key)
        }
        saveThumb(id, bmp)
        val now = System.currentTimeMillis()
        MediaItem(
            id = id,
            name = name,
            mime = "image/jpeg",
            kind = "image",
            size = plainSize,
            addedAt = now,
            takenAt = if (takenAt > 0L) takenAt else now,
            width = width,
            height = height,
            tags = tags,
            albumIds = albumIds
        )
    }

    fun cachedThumb(id: String): Bitmap? = thumbCache.get(id)

    suspend fun thumb(id: String): Bitmap? = withContext(Dispatchers.IO) {
        thumbCache.get(id)?.let { return@withContext it }
        val bmp = VaultFormat.decryptBytes(thumbFile(id), key)?.let {
            BitmapFactory.decodeByteArray(it, 0, it.size)
        }
        if (bmp != null) thumbCache.put(id, bmp)
        bmp
    }

    suspend fun image(id: String, maxDim: Int = 1600): Bitmap? = withContext(Dispatchers.IO) {
        try {
            decodeImage(mediaFile(id), maxDim)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun videoFrame(id: String, atMs: Long = 1000L, precise: Boolean = false): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                frameAt(mediaFile(id), atMs, precise)
            } catch (e: Exception) {
                null
            }
        }

    // ------------------------------------------------------------ visages

    suspend fun saveFaceCrop(faceId: String, bmp: Bitmap) = withContext(Dispatchers.IO) {
        val scaled = scaleDown(bmp, 192)
        val bytes = java.io.ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
            out.toByteArray()
        }
        VaultFormat.encryptBytes(bytes, faceFile(faceId), key)
        Unit
    }

    suspend fun faceCrop(faceId: String): Bitmap? = withContext(Dispatchers.IO) {
        VaultFormat.decryptBytes(faceFile(faceId), key)?.let {
            BitmapFactory.decodeByteArray(it, 0, it.size)
        }
    }

    // ------------------------------------------------------------ suppression

    suspend fun delete(id: String, faceIds: List<String>) = withContext(Dispatchers.IO) {
        thumbCache.remove(id)
        mediaFile(id).delete()
        thumbFile(id).delete()
        for (f in faceIds) faceFile(f).delete()
        Unit
    }

    suspend fun deleteFace(faceId: String) = withContext(Dispatchers.IO) {
        faceFile(faceId).delete()
        Unit
    }

    suspend fun totalBytes(): Long = withContext(Dispatchers.IO) {
        root.listFiles()?.sumOf { it.length() } ?: 0L
    }

    // ------------------------------------------------------------ restauration

    /** Dossier temporaire où sont préparés les médias d'une sauvegarde avant remplacement. */
    fun restoreStagingDir(): File = File(ctx.cacheDir, "restore_staging").apply { mkdirs() }

    fun clearRestoreStaging() {
        restoreStagingDir().listFiles()?.forEach { it.delete() }
    }

    /** Chiffre un média déchiffré vers un fichier temporaire de restauration. */
    suspend fun stageMedia(id: String, input: java.io.InputStream): File = withContext(Dispatchers.IO) {
        val dest = File(restoreStagingDir(), "$id.bin")
        VaultFormat.encrypt(input, dest, key)
        dest
    }

    /** Remplace tous les médias du coffre par les fichiers déjà préparés dans [staged]. */
    suspend fun replaceAllMedia(staged: Map<String, File>) = withContext(Dispatchers.IO) {
        thumbCache.evictAll()
        root.listFiles()?.forEach { it.delete() }
        thumbsDir.listFiles()?.forEach { it.delete() }
        facesDir.listFiles()?.forEach { it.delete() }
        for ((id, file) in staged) {
            val dest = mediaFile(id)
            if (!file.renameTo(dest)) {
                file.inputStream().use { ins -> dest.outputStream().use { ins.copyTo(it) } }
                file.delete()
            }
        }
        Unit
    }

    // ------------------------------------------------------------ outils

    fun decodeImage(file: File, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        VaultIo.input(file, key).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bmp = VaultIo.input(file, key).use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val orientation = try {
            VaultIo.input(file, key).use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )
            }
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        bmp = rotate(bmp, orientation)
        return scaleDown(bmp, maxDim)
    }

    private fun rotate(bmp: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f); matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f); matrix.postScale(-1f, 1f)
            }
            else -> return bmp
        }
        return try {
            val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (out != bmp) bmp.recycle()
            out
        } catch (e: Exception) {
            bmp
        }
    }

    private fun scaleDown(bmp: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(bmp.width, bmp.height)
        if (longest <= maxDim) return bmp
        val ratio = maxDim.toFloat() / longest
        val out = Bitmap.createScaledBitmap(
            bmp,
            (bmp.width * ratio).toInt().coerceAtLeast(1),
            (bmp.height * ratio).toInt().coerceAtLeast(1),
            true
        )
        if (out != bmp) bmp.recycle()
        return out
    }

    fun dataSource(file: File): MediaDataSource = VaultMediaDataSource(file, key)

    private fun videoMeta(file: File): Triple<Int, Int, Long>? {
        val retriever = MediaMetadataRetriever()
        var ds: MediaDataSource? = null
        try {
            ds = dataSource(file)
            retriever.setDataSource(ds)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            return if (rotation == 90 || rotation == 270) Triple(h, w, dur) else Triple(w, h, dur)
        } catch (e: Exception) {
            return null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
            try {
                ds?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun frameAt(file: File, atMs: Long, precise: Boolean = false): Bitmap? {
        val retriever = MediaMetadataRetriever()
        var ds: MediaDataSource? = null
        try {
            ds = dataSource(file)
            retriever.setDataSource(ds)
            // precise = décodage de l'image exacte (aperçu de coupe) ; sinon image-clé (rapide)
            val option = if (precise) {
                MediaMetadataRetriever.OPTION_CLOSEST
            } else {
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            }
            val frame = retriever.getFrameAtTime(atMs * 1000, option)
                ?: retriever.getFrameAtTime(
                    atMs * 1000,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )
                ?: return null
            return scaleDown(frame, if (precise) 480 else 512)
        } catch (e: Exception) {
            return null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
            try {
                ds?.close()
            } catch (_: Exception) {
            }
        }
    }
}

/** Source de données MediaDataSource déchiffrante (métadonnées vidéo, miniatures). */
class VaultMediaDataSource(file: File, key: SecretKey) : MediaDataSource() {
    private val reader = VaultReader(file, key)
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int =
        reader.readAt(position, buffer, offset, size)

    override fun getSize(): Long = reader.plainSize
    override fun close() {
        reader.close()
    }
}
