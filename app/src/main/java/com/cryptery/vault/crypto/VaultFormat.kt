package com.cryptery.vault.crypto

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Format de fichier chiffré à accès aléatoire.
 *
 * En-tête (26 octets) :
 *   0..4   magie "CRPT1"
 *   5      version
 *   6..9   taille de bloc (int, gros-boutiste)
 *   10..17 taille du clair (long, gros-boutiste)
 *   18..25 base de nonce (8 octets aléatoires)
 *
 * Puis des blocs successifs : clair du bloc + tag GCM (16 octets).
 * Nonce du bloc i = baseNonce(8) || index(4) et AAD = index(4).
 * Cela permet de lire/seek n'importe quelle position sans tout déchiffrer.
 */
object VaultFormat {

    val MAGIC = byteArrayOf(0x43, 0x52, 0x50, 0x54, 0x31) // CRPT1
    const val VERSION: Byte = 1
    const val HEADER_SIZE = 26
    const val DEFAULT_CHUNK = 64 * 1024
    const val TAG_SIZE = 16

    private fun indexBytes(index: Int): ByteArray = byteArrayOf(
        (index ushr 24).toByte(),
        (index ushr 16).toByte(),
        (index ushr 8).toByte(),
        index.toByte()
    )

    private fun nonceFor(base: ByteArray, index: Int): ByteArray {
        val n = ByteArray(12)
        System.arraycopy(base, 0, n, 0, 8)
        System.arraycopy(indexBytes(index), 0, n, 8, 4)
        return n
    }

    private fun writeHeader(buf: ByteArray, chunkSize: Int, plainSize: Long, nonceBase: ByteArray) {
        System.arraycopy(MAGIC, 0, buf, 0, 5)
        buf[5] = VERSION
        buf[6] = (chunkSize ushr 24).toByte()
        buf[7] = (chunkSize ushr 16).toByte()
        buf[8] = (chunkSize ushr 8).toByte()
        buf[9] = chunkSize.toByte()
        for (i in 0 until 8) {
            buf[10 + i] = (plainSize ushr (56 - 8 * i)).toByte()
        }
        System.arraycopy(nonceBase, 0, buf, 18, 8)
    }

    fun writeInt(buf: ByteArray, off: Int): Int =
        ((buf[off].toInt() and 0xFF) shl 24) or
            ((buf[off + 1].toInt() and 0xFF) shl 16) or
            ((buf[off + 2].toInt() and 0xFF) shl 8) or
            (buf[off + 3].toInt() and 0xFF)

    fun writeLong(buf: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (buf[off + i].toLong() and 0xFF)
        return v
    }

    /** Chiffre [src] vers [dest]. Renvoie la taille du clair. */
    fun encrypt(
        src: InputStream,
        dest: File,
        key: SecretKey,
        chunkSize: Int = DEFAULT_CHUNK
    ): Long {
        dest.parentFile?.mkdirs()
        val nonceBase = Crypto.randomBytes(8)
        val header = ByteArray(HEADER_SIZE)
        var total = 0L
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        try {
            java.io.FileOutputStream(dest).use { out ->
                writeHeader(header, chunkSize, 0L, nonceBase)
                out.write(header)
                val buf = ByteArray(chunkSize)
                var index = 0
                while (true) {
                    var filled = 0
                    while (filled < chunkSize) {
                        val n = src.read(buf, filled, chunkSize - filled)
                        if (n < 0) break
                        filled += n
                    }
                    if (filled == 0) break
                    cipher.init(
                        Cipher.ENCRYPT_MODE, key,
                        GCMParameterSpec(128, nonceFor(nonceBase, index))
                    )
                    cipher.updateAAD(indexBytes(index))
                    out.write(cipher.doFinal(buf, 0, filled))
                    total += filled
                    index++
                    if (filled < chunkSize) break
                }
                out.flush()
                RandomAccessFile(dest, "rw").use { raf ->
                    writeHeader(header, chunkSize, total, nonceBase)
                    raf.seek(0)
                    raf.write(header)
                }
            }
        } catch (e: Exception) {
            dest.delete()
            throw e
        }
        return total
    }

    /** Chiffre un petit blob (vignette, miniature de visage) -> fichier. */
    fun encryptBytes(bytes: ByteArray, dest: File, key: SecretKey) {
        dest.parentFile?.mkdirs()
        dest.writeBytes(Crypto.gcmEncrypt(key, bytes))
    }

    fun decryptBytes(file: File, key: SecretKey): ByteArray? = try {
        if (!file.exists()) null else Crypto.gcmDecrypt(key, file.readBytes())
    } catch (e: Exception) {
        null
    }
}

/** Lecteur à accès aléatoire d'un fichier du coffre. */
class VaultReader(file: File, private val key: SecretKey) : Closeable {

    private val raf = RandomAccessFile(file, "r")
    val chunkSize: Int
    val plainSize: Long
    private val nonceBase: ByteArray
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private var cacheIndex = -1
    private var cache: ByteArray = ByteArray(0)

    init {
        val h = ByteArray(VaultFormat.HEADER_SIZE)
        try {
            raf.readFully(h)
        } catch (e: IOException) {
            raf.close()
            throw IOException("fichier du coffre invalide", e)
        }
        if (!h.copyOfRange(0, 5).contentEquals(VaultFormat.MAGIC)) {
            raf.close()
            throw IOException("ce n'est pas un fichier du coffre")
        }
        chunkSize = VaultFormat.writeInt(h, 6)
        plainSize = VaultFormat.writeLong(h, 10)
        nonceBase = h.copyOfRange(18, 26)
        require(chunkSize in 1024..(4 * 1024 * 1024)) { "taille de bloc invalide" }
    }

    @Synchronized
    fun readAt(pos: Long, buf: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (pos < 0 || pos >= plainSize) return -1
        val end = minOf(pos + len, plainSize)
        var p = pos
        var read = 0
        while (p < end) {
            val idx = (p / chunkSize).toInt()
            val chunk = chunk(idx)
            val inChunk = (p - idx.toLong() * chunkSize).toInt()
            if (inChunk >= chunk.size) break
            val n = minOf(chunk.size - inChunk, (end - p).toInt())
            System.arraycopy(chunk, inChunk, buf, off + read, n)
            read += n
            p += n
        }
        return if (read == 0) -1 else read
    }

    private fun chunk(index: Int): ByteArray {
        if (index == cacheIndex) return cache
        val start = index.toLong() * chunkSize
        val plainLen = minOf(chunkSize.toLong(), plainSize - start).toInt()
        if (plainLen <= 0) return ByteArray(0)
        val ct = ByteArray(plainLen + VaultFormat.TAG_SIZE)
        raf.seek(VaultFormat.HEADER_SIZE + start + index.toLong() * VaultFormat.TAG_SIZE)
        raf.readFully(ct)
        cipher.init(
            Cipher.DECRYPT_MODE, key,
            GCMParameterSpec(128, nonceForLocal(nonceBase, index))
        )
        cipher.updateAAD(indexBytesLocal(index))
        val pt = cipher.doFinal(ct)
        cacheIndex = index
        cache = pt
        return pt
    }

    override fun close() {
        try {
            raf.close()
        } catch (_: Exception) {
        }
    }

    private fun indexBytesLocal(index: Int): ByteArray = byteArrayOf(
        (index ushr 24).toByte(),
        (index ushr 16).toByte(),
        (index ushr 8).toByte(),
        index.toByte()
    )

    private fun nonceForLocal(base: ByteArray, index: Int): ByteArray {
        val n = ByteArray(12)
        System.arraycopy(base, 0, n, 0, 8)
        n[8] = (index ushr 24).toByte()
        n[9] = (index ushr 16).toByte()
        n[10] = (index ushr 8).toByte()
        n[11] = index.toByte()
        return n
    }
}

/** Flux séquentiel de lecture sur un fichier du coffre (images, métadonnées). */
class VaultInputStream(private val reader: VaultReader) : InputStream() {
    private var pos = 0L
    private val one = ByteArray(1)

    override fun read(): Int {
        val n = reader.readAt(pos, one, 0, 1)
        if (n <= 0) return -1
        pos += 1
        return one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        val n = reader.readAt(pos, b, off, len)
        if (n <= 0) return -1
        pos += n
        return n
    }

    override fun available(): Int =
        (reader.plainSize - pos).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    override fun skip(n: Long): Long {
        val newPos = (pos + n).coerceAtMost(reader.plainSize)
        val skipped = newPos - pos
        pos = newPos
        return skipped
    }

    override fun close() {
        reader.close()
    }
}

object VaultIo {
    fun input(file: File, key: SecretKey): InputStream = VaultInputStream(VaultReader(file, key))
}
