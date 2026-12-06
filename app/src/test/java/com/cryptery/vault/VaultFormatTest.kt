package com.cryptery.vault

import com.cryptery.vault.crypto.Crypto
import com.cryptery.vault.crypto.VaultFormat
import com.cryptery.vault.crypto.VaultInputStream
import com.cryptery.vault.crypto.VaultReader
import com.cryptery.vault.data.Album
import com.cryptery.vault.data.Filters
import com.cryptery.vault.data.KindFilter
import com.cryptery.vault.data.MediaItem
import com.cryptery.vault.data.Person
import com.cryptery.vault.data.Search
import com.cryptery.vault.data.VaultData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.crypto.SecretKey

class VaultFormatTest {

    private fun tempFile(): File {
        val f = Files.createTempFile("cryptery", ".bin").toFile()
        f.deleteOnExit()
        return f
    }

    private fun plain(size: Int): ByteArray {
        val b = ByteArray(size)
        java.util.Random(42).nextBytes(b)
        return b
    }

    @Test
    fun `aller-retour complet du conteneur chiffre`() {
        val key = Crypto.newDataKey()
        val src = plain(300_000)
        val file = tempFile()
        val size = VaultFormat.encrypt(ByteArrayInputStream(src), file, key, 64 * 1024)
        assertEquals(src.size.toLong(), size)

        VaultInputStream(VaultReader(file, key)).use { ins ->
            val out = ByteArrayOutputStream()
            ins.copyTo(out)
            assertTrue("contenu identique", out.toByteArray().contentEquals(src))
        }
    }

    @Test
    fun `lectures aleatoires fragmentees`() {
        val key = Crypto.newDataKey()
        val src = plain(200_000)
        val file = tempFile()
        VaultFormat.encrypt(ByteArrayInputStream(src), file, key)

        val reader = VaultReader(file, key)
        assertEquals(src.size.toLong(), reader.plainSize)
        // Lecture par petits blocs qui chevauchent les frontières de blocs chiffrés.
        var pos = 0
        val buf = ByteArray(1000)
        while (pos < src.size) {
            val want = minOf(1000, src.size - pos)
            val n = reader.readAt(pos.toLong(), buf, 0, want)
            assertEquals(want, n)
            for (i in 0 until n) {
                if (buf[i] != src[pos + i]) throw AssertionError("octet ${pos + i} différent")
            }
            pos += n
        }
        assertEquals(-1, reader.readAt(src.size.toLong(), buf, 0, 10))
        reader.close()
    }

    @Test
    fun `mauvaise cle refusee par gcm`() {
        val key = Crypto.newDataKey()
        val other = Crypto.newDataKey()
        val file = tempFile()
        VaultFormat.encrypt(ByteArrayInputStream(plain(10_000)), file, key)
        val reader = VaultReader(file, other)
        var failed = false
        try {
            reader.readAt(0, ByteArray(100), 0, 100)
        } catch (e: Exception) {
            failed = true
        } finally {
            reader.close()
        }
        assertTrue("le déchiffrement doit échouer", failed)
    }

    @Test
    fun `la cle derivee du pin est stable et sensible au pin`() {
        val salt = Crypto.randomBytes(16)
        val a: SecretKey = Crypto.deriveKey("1234".toCharArray(), salt, 1000)
        val b: SecretKey = Crypto.deriveKey("1234".toCharArray(), salt, 1000)
        val c: SecretKey = Crypto.deriveKey("1235".toCharArray(), salt, 1000)
        assertTrue(a.encoded.contentEquals(b.encoded))
        assertTrue(!a.encoded.contentEquals(c.encoded))
    }

    @Test
    fun `emballage de la cle de donnees`() {
        val kek = Crypto.deriveKey("9999".toCharArray(), Crypto.randomBytes(16), 1000)
        val dek = Crypto.newDataKey()
        val wrapped = Crypto.gcmEncrypt(kek, dek.encoded, Crypto.KEYRING_AAD)
        val back = Crypto.gcmDecrypt(kek, wrapped, Crypto.KEYRING_AAD)
        assertTrue(dek.encoded.contentEquals(back))
    }

    // ------------------------------------------------------------ recherche

    private fun item(
        id: String,
        name: String,
        tags: List<String> = emptyList(),
        albums: List<String> = emptyList(),
        description: String = "",
        video: Boolean = false
    ) = MediaItem(
        id = id,
        name = name,
        mime = if (video) "video/mp4" else "image/jpeg",
        kind = if (video) "video" else "image",
        size = 1000,
        addedAt = id.hashCode().toLong(),
        description = description,
        tags = tags,
        albumIds = albums
    )

    @Test
    fun `le nom de l album compte comme un tag dans la recherche`() {
        val data = VaultData(
            items = listOf(
                item("1", "IMG_0001.jpg", albums = listOf("a1")),
                item("2", "IMG_0002.jpg")
            ),
            albums = listOf(Album("a1", "Vacances à Nice", 0))
        )
        val result = Search.apply(data.items, Filters(query = "nice"), data)
        assertEquals(listOf("1"), result.map { it.id })
    }

    @Test
    fun `recherche sur tags description et filtre video`() {
        val data = VaultData(
            items = listOf(
                item("1", "plage.jpg", tags = listOf("été", "famille")),
                item("2", "clip.mp4", video = true, description = "coucher de soleil"),
                item("3", "autre.jpg")
            )
        )
        // Recherche insensible aux accents : "ete" doit trouver le tag "été".
        assertEquals(
            listOf("1"),
            Search.apply(data.items, Filters(query = "ete"), data).map { it.id }
        )
        assertEquals(
            listOf("2"),
            Search.apply(data.items, Filters(query = "soleil", kind = KindFilter.VIDEOS), data)
                .map { it.id }
        )
        assertEquals(
            listOf("1"),
            Search.apply(data.items, Filters(tags = setOf("famille")), data).map { it.id }
        )
    }

    @Test
    fun `le nom de la personne est cherchable`() {
        val data = VaultData(
            items = listOf(item("1", "photo.jpg"), item("2", "photo2.jpg")),
            persons = listOf(Person("p1", "Camille", 0)),
            faces = listOf(
                com.cryptery.vault.data.FaceRecord(
                    id = "f1", mediaId = "1", personId = "p1", emb = "", addedAt = 0
                )
            )
        )
        assertEquals(
            listOf("1"),
            Search.apply(data.items, Filters(query = "camille"), data).map { it.id }
        )
    }

    @Test
    fun `tags exclus et personnes exclues`() {
        val data = VaultData(
            items = listOf(
                item("1", "a.jpg", tags = listOf("famille", "plage")),
                item("2", "b.jpg", tags = listOf("plage")),
                item("3", "c.jpg", tags = listOf("travail"))
            ),
            persons = listOf(Person("p1", "Camille", 0)),
            faces = listOf(
                com.cryptery.vault.data.FaceRecord(
                    id = "f1", mediaId = "3", personId = "p1", emb = "", addedAt = 0
                )
            )
        )
        // Un média portant le tag exclu disparaît, même s'il a le tag inclus.
        assertEquals(
            listOf("2"),
            Search.apply(
                data.items,
                Filters(tags = setOf("plage"), excludedTags = setOf("famille")),
                data
            ).map { it.id }
        )
        // Exclusion d'une personne : ses médias sont retirés.
        assertEquals(
            listOf("1", "2"),
            Search.apply(data.items, Filters(excludedPersonIds = setOf("p1")), data)
                .map { it.id }
                .sorted()
        )
        // Exclusion insensible aux accents.
        assertEquals(
            2,
            Search.apply(data.items, Filters(excludedTags = setOf("FAMILLE")), data).size
        )
    }

    @Test
    fun `filtre duree des videos`() {
        val long = item("1", "long.mp4", video = true).copy(durationMs = 120_000)
        val short = item("2", "court.mp4", video = true).copy(durationMs = 8_000)
        val photo = item("3", "photo.jpg")
        val data = VaultData(items = listOf(long, short, photo))

        // Plus de 30 s : seule la video longue, les images sont ecartees.
        assertEquals(
            listOf("1"),
            Search.apply(data.items, Filters(minDurationMs = 30_000), data).map { it.id }
        )
        // Moins de 30 s : seule la video courte.
        assertEquals(
            listOf("2"),
            Search.apply(data.items, Filters(maxDurationMs = 30_000), data).map { it.id }
        )
        // Intervalle 5 s - 30 s.
        assertEquals(
            listOf("2"),
            Search.apply(
                data.items,
                Filters(minDurationMs = 5_000, maxDurationMs = 30_000),
                data
            ).map { it.id }
        )
        // Aucun filtre : tout revient.
        assertEquals(3, Search.apply(data.items, Filters(), data).size)
    }

    @Test
    fun `filtre type image ou video`() {
        val data = VaultData(
            items = listOf(
                item("1", "a.jpg"),
                item("2", "v.mp4", video = true),
                item("3", "b.jpg")
            )
        )
        assertEquals(
            listOf("1", "3"),
            Search.apply(data.items, Filters(kind = KindFilter.IMAGES), data).map { it.id }.sorted()
        )
        assertEquals(
            listOf("2"),
            Search.apply(data.items, Filters(kind = KindFilter.VIDEOS), data).map { it.id }
        )
    }
}
