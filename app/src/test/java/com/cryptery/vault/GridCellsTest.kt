package com.cryptery.vault

import com.cryptery.vault.data.MediaItem
import com.cryptery.vault.ui.GridCell
import com.cryptery.vault.ui.buildGridCells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridCellsTest {

    private fun media(id: String, takenAt: Long) = MediaItem(
        id = id,
        name = "$id.jpg",
        mime = "image/jpeg",
        kind = "image",
        size = 1000,
        addedAt = takenAt,
        takenAt = takenAt
    )

    @Test
    fun `groupe par jour avec entete et compteur`() {
        // 10 janvier 2024 10:00 et 12:00 (meme jour), puis 9 janvier 2024.
        val day1 = 1704880800000L // 2024-01-10 (UTC)
        val day2 = day1 - 86_400_000L
        val items = listOf(
            media("a", day1),
            media("b", day1 + 3600_000L),
            media("c", day2)
        )

        val cells = buildGridCells(items, groupByDay = true)

        assertEquals(5, cells.size)
        val headers = cells.filterIsInstance<GridCell.Day>()
        assertEquals(2, headers.size)
        assertEquals(2, headers[0].count)
        assertEquals(1, headers[1].count)
        // L'en-tete precede bien le premier media de sa journee.
        assertTrue(cells[0] is GridCell.Day)
        assertTrue(cells[1] is GridCell.Media)
        assertTrue(cells[3] is GridCell.Day)
    }

    @Test
    fun `desactive ou un seul jour donne une grille continue`() {
        val day = 1704880800000L
        val items = listOf(media("a", day), media("b", day + 1000L))

        val flat = buildGridCells(items, groupByDay = false)
        assertEquals(2, flat.size)
        assertTrue(flat.all { it is GridCell.Media })

        val grouped = buildGridCells(items, groupByDay = true)
        assertEquals(3, grouped.size)
        assertEquals(1, grouped.count { it is GridCell.Day })
        assertEquals(2, (grouped[0] as GridCell.Day).count)
    }
}
