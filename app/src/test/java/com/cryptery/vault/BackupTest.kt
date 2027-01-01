package com.cryptery.vault

import com.cryptery.vault.crypto.BackupFormat
import com.cryptery.vault.crypto.BackupWriter
import com.cryptery.vault.crypto.Crypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

class BackupTest {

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

    @Test
    fun backupRoundTrip() {
        val plain = ByteArray(200_000) { (it % 251).toByte() }
        val file = File.createTempFile("cryptery-backup", ".cryptery")
        file.delete()
        try {
            val password = "motdepasse".toCharArray()
            BackupWriter(file, password).use { w ->
                w.write(plain)
            }
            val bytes = file.readBytes()
            assertTrue(bytes.copyOfRange(0, 6).contentEquals(BackupFormat.MAGIC))
            val salt = bytes.copyOfRange(7, 23)
            val iterations = readInt(bytes, 23)
            val chunkSize = readInt(bytes, 27)
            val nonceBase = bytes.copyOfRange(31, 39)
            val plainSize = readLong(bytes, 39)
            assertEquals(plain.size.toLong(), plainSize)

            val key = Crypto.deriveKey(password, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val out = ByteArrayOutputStream()
            var idx = 0
            var pos = BackupFormat.HEADER_SIZE
            var remaining = plainSize.toInt()
            while (remaining > 0) {
                val len = minOf(chunkSize, remaining)
                val ct = bytes.copyOfRange(pos, pos + len + 16)
                pos += len + 16
                val nonce = ByteArray(12)
                System.arraycopy(nonceBase, 0, nonce, 0, 8)
                nonce[8] = (idx ushr 24).toByte()
                nonce[9] = (idx ushr 16).toByte()
                nonce[10] = (idx ushr 8).toByte()
                nonce[11] = idx.toByte()
                val aad = byteArrayOf(
                    (idx ushr 24).toByte(),
                    (idx ushr 16).toByte(),
                    (idx ushr 8).toByte(),
                    idx.toByte()
                )
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
                cipher.updateAAD(aad)
                out.write(cipher.doFinal(ct))
                remaining -= len
                idx++
            }
            assertArrayEquals(plain, out.toByteArray())

            // Le lecteur streaming déchiffre pareil et refuse un mauvais mot de passe.
            val streamed = file.inputStream().use { input ->
                com.cryptery.vault.crypto.BackupInputStream(input, password).use { it.readBytes() }
            }
            assertArrayEquals(plain, streamed)
            var rejected = false
            try {
                file.inputStream().use { input ->
                    com.cryptery.vault.crypto.BackupInputStream(input, "mauvais".toCharArray())
                        .use { it.readBytes() }
                }
            } catch (e: Exception) {
                rejected = true
            }
            assertTrue(rejected)
        } finally {
            file.delete()
        }
    }
}
