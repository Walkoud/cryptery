package com.cryptery.vault.crypto

import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Sauvegarde complète du coffre dans un seul fichier chiffré par mot de passe.
 *
 * En-tête (39 octets) :
 *   0..5   magie "CRYBK1"
 *   6      version (1)
 *   7..22  sel PBKDF2 (16 octets)
 *   23..26 itérations PBKDF2 (int, gros-boutiste)
 *   27..30 taille de bloc (int, gros-boutiste)
 *   31..38 base de nonce (8 octets)
 *   39..46 taille du clair (long, gros-boutiste)  -> 47 octets au total
 *
 * La clé est dérivée du mot de passe via PBKDF2-HMAC-SHA256. Le contenu est
 * ensuite chiffré par blocs AES-256-GCM (nonce = base || index, AAD = index),
 * comme les médias du coffre. Le clair contient le JSON des métadonnées
 * (albums, tags, descriptions, personnes, visages) suivi de chaque média.
 */
object BackupFormat {
    val MAGIC = "CRYBK1".encodeToByteArray()
    const val VERSION: Byte = 1
    const val SALT_SIZE = 16
    const val HEADER_SIZE = 47
    const val CHUNK = 64 * 1024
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

    private fun writeInt(buf: ByteArray, off: Int, v: Int) {
        buf[off] = (v ushr 24).toByte()
        buf[off + 1] = (v ushr 16).toByte()
        buf[off + 2] = (v ushr 8).toByte()
        buf[off + 3] = v.toByte()
    }

    private fun writeLong(buf: ByteArray, off: Int, v: Long) {
        for (i in 0 until 8) buf[off + i] = (v ushr (56 - 8 * i)).toByte()
    }

    fun writeHeader(
        buf: ByteArray,
        salt: ByteArray,
        iterations: Int,
        chunkSize: Int,
        nonceBase: ByteArray,
        plainSize: Long
    ) {
        System.arraycopy(MAGIC, 0, buf, 0, MAGIC.size)
        buf[6] = VERSION
        System.arraycopy(salt, 0, buf, 7, SALT_SIZE)
        writeInt(buf, 23, iterations)
        writeInt(buf, 27, chunkSize)
        System.arraycopy(nonceBase, 0, buf, 31, 8)
        writeLong(buf, 39, plainSize)
    }
}

/** Écrit un flux clair chiffré au fil de l'eau dans un fichier de sauvegarde. */
class BackupWriter(
    private val dest: File,
    password: CharArray,
    iterations: Int = Crypto.ITERATIONS,
    private val chunkSize: Int = BackupFormat.CHUNK
) : Closeable {

    private val salt = Crypto.randomBytes(BackupFormat.SALT_SIZE)
    private val nonceBase = Crypto.randomBytes(8)
    private val iterations = iterations
    private val key = Crypto.deriveKey(password, salt, iterations)
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private val out: OutputStream
    private val buf = ByteArray(chunkSize)
    private var filled = 0
    private var index = 0
    private var total = 0L
    private var closed = false

    init {
        dest.parentFile?.mkdirs()
        out = dest.outputStream()
        val header = ByteArray(BackupFormat.HEADER_SIZE)
        BackupFormat.writeHeader(header, salt, iterations, chunkSize, nonceBase, 0L)
        out.write(header)
    }

    fun write(data: ByteArray, off: Int = 0, len: Int = data.size) {
        var p = off
        var remaining = len
        while (remaining > 0) {
            val n = minOf(remaining, chunkSize - filled)
            System.arraycopy(data, p, buf, filled, n)
            filled += n
            p += n
            remaining -= n
            if (filled == chunkSize) flushChunk()
        }
    }

    fun writeInt(v: Int) {
        write(
            byteArrayOf(
                (v ushr 24).toByte(),
                (v ushr 16).toByte(),
                (v ushr 8).toByte(),
                v.toByte()
            )
        )
    }

    fun writeLong(v: Long) {
        val b = ByteArray(8)
        for (i in 0 until 8) b[i] = (v ushr (56 - 8 * i)).toByte()
        write(b)
    }

    private fun flushChunk() {
        if (filled == 0) return
        cipher.init(
            Cipher.ENCRYPT_MODE, key,
            GCMParameterSpec(128, BackupFormat.nonceForLocal(nonceBase, index))
        )
        cipher.updateAAD(BackupFormat.indexBytesLocal(index))
        out.write(cipher.doFinal(buf, 0, filled))
        total += filled
        filled = 0
        index++
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            flushChunk()
            out.flush()
            out.close()
            val header = ByteArray(BackupFormat.HEADER_SIZE)
            BackupFormat.writeHeader(header, salt, this.iterations, chunkSize, nonceBase, total)
            RandomAccessFile(dest, "rw").use { raf ->
                raf.seek(0)
                raf.write(header)
            }
        } catch (e: Exception) {
            try {
                out.close()
            } catch (_: Exception) {
            }
            dest.delete()
            throw e
        }
    }
}

// Petits relais privés pour éviter d'exposer les helpers du format.
private fun BackupFormat.nonceForLocal(base: ByteArray, index: Int): ByteArray {
    val n = ByteArray(12)
    System.arraycopy(base, 0, n, 0, 8)
    n[8] = (index ushr 24).toByte()
    n[9] = (index ushr 16).toByte()
    n[10] = (index ushr 8).toByte()
    n[11] = index.toByte()
    return n
}

private fun BackupFormat.indexBytesLocal(index: Int): ByteArray = byteArrayOf(
    (index ushr 24).toByte(),
    (index ushr 16).toByte(),
    (index ushr 8).toByte(),
    index.toByte()
)

/**
 * Lecteur séquentiel déchiffrant un fichier de sauvegarde au fil de l'eau.
 * Lève une exception si le mot de passe est faux (échec d'authentification GCM).
 */
class BackupInputStream(
    input: java.io.InputStream,
    password: CharArray
) : java.io.InputStream() {

    private val source = java.io.BufferedInputStream(input, BackupFormat.CHUNK)
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private val chunkSize: Int
    private val key: javax.crypto.SecretKey
    private val nonceBase: ByteArray
    private val plainSize: Long
    private var consumed = 0L
    private var index = 0
    private var current: ByteArray = ByteArray(0)
    private var pos = 0

    init {
        val header = ByteArray(BackupFormat.HEADER_SIZE)
        var read = 0
        while (read < header.size) {
            val n = source.read(header, read, header.size - read)
            if (n < 0) throw java.io.IOException("fichier de sauvegarde trop court")
            read += n
        }
        if (!header.copyOfRange(0, 6).contentEquals(BackupFormat.MAGIC)) {
            throw java.io.IOException("ce n'est pas une sauvegarde Cryptery")
        }
        if (header[6] != BackupFormat.VERSION) {
            throw java.io.IOException("version de sauvegarde non prise en charge")
        }
        val salt = header.copyOfRange(7, 23)
        val iterations = readInt(header, 23)
        chunkSize = readInt(header, 27)
        require(chunkSize in 1024..(4 * 1024 * 1024)) { "taille de bloc invalide" }
        nonceBase = header.copyOfRange(31, 39)
        plainSize = readLong(header, 39)
        key = Crypto.deriveKey(password, salt, iterations)
    }

    val totalPlainSize: Long get() = plainSize

    private fun readInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun readLong(b: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (b[off + i].toLong() and 0xFF)
        return v
    }

    private fun readFully(dest: ByteArray, off: Int, len: Int) {
        var p = off
        var remaining = len
        while (remaining > 0) {
            val n = source.read(dest, p, remaining)
            if (n < 0) throw java.io.IOException("sauvegarde tronquée")
            p += n
            remaining -= n
        }
    }

    private fun nextChunk(): Boolean {
        val remaining = plainSize - consumed
        if (remaining <= 0L) return false
        val plainLen = minOf(chunkSize.toLong(), remaining).toInt()
        val ct = ByteArray(plainLen + BackupFormat.TAG_SIZE)
        readFully(ct, 0, ct.size)
        val nonce = ByteArray(12)
        System.arraycopy(nonceBase, 0, nonce, 0, 8)
        nonce[8] = (index ushr 24).toByte()
        nonce[9] = (index ushr 16).toByte()
        nonce[10] = (index ushr 8).toByte()
        nonce[11] = index.toByte()
        val aad = byteArrayOf(
            (index ushr 24).toByte(),
            (index ushr 16).toByte(),
            (index ushr 8).toByte(),
            index.toByte()
        )
        cipher.init(
            Cipher.DECRYPT_MODE, key,
            GCMParameterSpec(128, nonce)
        )
        cipher.updateAAD(aad)
        current = cipher.doFinal(ct)
        pos = 0
        consumed += plainLen
        index++
        return true
    }

    override fun read(): Int {
        val one = ByteArray(1)
        val n = read(one, 0, 1)
        return if (n <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (pos >= current.size) {
            if (!nextChunk()) return -1
        }
        val n = minOf(len, current.size - pos)
        System.arraycopy(current, pos, b, off, n)
        pos += n
        return n
    }

    override fun close() {
        try {
            source.close()
        } catch (_: Exception) {
        }
    }
}

/** Flux limité à [limit] octets, pour lire exactement un média du backup. */
class LimitedInputStream(
    private val src: java.io.InputStream,
    private var remaining: Long
) : java.io.InputStream() {
    override fun read(): Int {
        if (remaining <= 0L) return -1
        val v = src.read()
        if (v < 0) throw java.io.IOException("sauvegarde tronquée")
        remaining--
        return v
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (remaining <= 0L) return -1
        val n = src.read(b, off, minOf(len.toLong(), remaining).toInt())
        if (n < 0) throw java.io.IOException("sauvegarde tronquée")
        remaining -= n
        return n
    }

    override fun close() {
        // Le flux sous-jacent est géré par l'appelant.
    }

    fun remaining(): Long = remaining
}

/** Petits utilitaires de lecture binaire sur un flux de sauvegarde. */
object BackupStreams {
    fun readInt(input: java.io.InputStream): Int {
        val b = ByteArray(4)
        readFully(input, b)
        return ((b[0].toInt() and 0xFF) shl 24) or
            ((b[1].toInt() and 0xFF) shl 16) or
            ((b[2].toInt() and 0xFF) shl 8) or
            (b[3].toInt() and 0xFF)
    }

    fun readLong(input: java.io.InputStream): Long {
        val b = ByteArray(8)
        readFully(input, b)
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (b[i].toLong() and 0xFF)
        return v
    }

    fun readFully(input: java.io.InputStream, dest: ByteArray) {
        var p = 0
        while (p < dest.size) {
            val n = input.read(dest, p, dest.size - p)
            if (n < 0) throw java.io.IOException("sauvegarde tronquée")
            p += n
        }
    }

    fun skipFully(input: java.io.InputStream, len: Long) {
        var remaining = len
        val buf = ByteArray(64 * 1024)
        while (remaining > 0) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (n < 0) throw java.io.IOException("sauvegarde tronquée")
            remaining -= n
        }
    }
}
