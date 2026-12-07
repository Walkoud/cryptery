package com.cryptery.vault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.MediaItem
import com.cryptery.vault.data.Repo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Cellule de la grille : en-tête de jour ou média. */
sealed interface GridCell {
    data class Day(val key: String, val label: String, val count: Int) : GridCell
    data class Media(val item: MediaItem) : GridCell
}

private val FRENCH = Locale.FRENCH

private fun calendarFor(ms: Long): Calendar =
    Calendar.getInstance().apply { timeInMillis = ms }

private fun dayKeyOf(item: MediaItem): String {
    val cal = calendarFor(if (item.takenAt > 0L) item.takenAt else item.addedAt)
    return cal.get(Calendar.YEAR).toString() + "-" + cal.get(Calendar.DAY_OF_YEAR)
}

private fun dayLabelOf(ms: Long): String {
    val cal = calendarFor(ms)
    val today = Calendar.getInstance()
    val yesterday = (today.clone() as Calendar).apply {
        add(Calendar.DAY_OF_YEAR, -1)
    }
    fun sameDay(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    return when {
        sameDay(cal, today) -> "Aujourd'hui"
        sameDay(cal, yesterday) -> "Hier"
        else -> {
            val pattern =
                if (cal.get(Calendar.YEAR) == today.get(Calendar.YEAR)) {
                    "EEEE d MMMM"
                } else {
                    "EEEE d MMMM yyyy"
                }
            SimpleDateFormat(pattern, FRENCH)
                .format(Date(ms))
                .replaceFirstChar { it.uppercase() }
        }
    }
}

/** Construit la liste des cellules, avec un en-tête (date + espace) par jour. */
fun buildGridCells(items: List<MediaItem>, groupByDay: Boolean): List<GridCell> {
    if (!groupByDay) return items.map { GridCell.Media(it) }
    val counts = items.groupingBy { dayKeyOf(it) }.eachCount()
    val out = ArrayList<GridCell>(items.size + counts.size)
    var lastKey: String? = null
    items.forEach { item ->
        val key = dayKeyOf(item)
        if (key != lastKey) {
            val ms = if (item.takenAt > 0L) item.takenAt else item.addedAt
            out.add(GridCell.Day(key, dayLabelOf(ms), counts[key] ?: 1))
            lastKey = key
        }
        out.add(GridCell.Media(item))
    }
    return out
}

@Composable
fun DayHeader(label: String, count: Int, first: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 4.dp,
                end = 4.dp,
                top = if (first) 2.dp else 16.dp,
                bottom = 2.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "· $count média${if (count > 1) "s" else ""}",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun MediaCell(
    repo: Repo,
    item: MediaItem,
    selected: Boolean,
    selectionActive: Boolean,
    onOpen: (String) -> Unit,
    onToggleSelect: (String) -> Unit,
    onPositioned: (Rect) -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .onGloballyPositioned { onPositioned(it.boundsInWindow()) }
            .clip(RoundedCornerShape(6.dp))
            .clickable {
                if (selectionActive) onToggleSelect(item.id) else onOpen(item.id)
            }
    ) {
        MediaThumb(repo, item, Modifier.fillMaxSize())
        if (selected) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x55000000))
                    .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
            )
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .padding(3.dp)
            )
        }
        if (item.tags.isNotEmpty() && !selected) {
            Text(
                "⚪ ${item.tags.size}",
                fontSize = 9.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
            )
        }
    }
}
