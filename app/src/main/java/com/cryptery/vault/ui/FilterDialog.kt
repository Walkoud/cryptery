package com.cryptery.vault.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.Filters
import com.cryptery.vault.data.KindFilter
import com.cryptery.vault.data.Person
import com.cryptery.vault.data.SortOrder

/**
 * Filtres avancés de la galerie : type de média, tags inclus / exclus,
 * personnes exclues et tri.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterDialog(
    filters: Filters,
    allTags: List<String>,
    persons: List<Person>,
    onApply: (Filters) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember { mutableStateOf(filters) }

    fun toggleInclude(tag: String) {
        draft = draft.copy(
            tags = if (draft.tags.contains(tag)) draft.tags - tag else draft.tags + tag,
            excludedTags = draft.excludedTags - tag
        )
    }

    fun toggleExclude(tag: String) {
        draft = draft.copy(
            excludedTags = if (draft.excludedTags.contains(tag)) draft.excludedTags - tag
            else draft.excludedTags + tag,
            tags = draft.tags - tag
        )
    }

    fun toggleExcludePerson(id: String) {
        draft = draft.copy(
            excludedPersonIds = if (draft.excludedPersonIds.contains(id)) {
                draft.excludedPersonIds - id
            } else {
                draft.excludedPersonIds + id
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filtres avancés") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                SectionTitle("Type de média")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    KindFilter.entries.forEach { kind ->
                        FilterChip(
                            selected = draft.kind == kind,
                            onClick = { draft = draft.copy(kind = kind) },
                            label = { Text(kind.label, fontSize = 12.sp) }
                        )
                    }
                }

                if (allTags.isNotEmpty()) {
                    SectionTitle("Tags inclus")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        allTags.forEach { tag ->
                            FilterChip(
                                selected = draft.tags.contains(tag),
                                onClick = { toggleInclude(tag) },
                                label = { Text(tag, fontSize = 12.sp) }
                            )
                        }
                    }

                    SectionTitle("Sans ces tags (exclus)")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        allTags.forEach { tag ->
                            FilterChip(
                                selected = draft.excludedTags.contains(tag),
                                onClick = { toggleExclude(tag) },
                                label = { Text("≠ $tag", fontSize = 12.sp) }
                            )
                        }
                    }
                }

                if (persons.isNotEmpty()) {
                    SectionTitle("Sans ces personnes (exclues)")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        persons.forEach { person ->
                            FilterChip(
                                selected = draft.excludedPersonIds.contains(person.id),
                                onClick = { toggleExcludePerson(person.id) },
                                label = { Text("≠ ${person.name}", fontSize = 12.sp) }
                            )
                        }
                    }
                }

                SectionTitle("Tri")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SortOrder.entries.forEach { sort ->
                        FilterChip(
                            selected = draft.sort == sort,
                            onClick = { draft = draft.copy(sort = sort) },
                            label = { Text(sort.label, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    "Les tags exclus s'appliquent en plus de la recherche : un média portant " +
                        "un tag exclu n'apparaît jamais.",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(draft) }) { Text("Appliquer") }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = { draft = Filters(sort = draft.sort) },
                    modifier = Modifier.padding(end = 4.dp)
                ) { Text("Tout effacer", fontSize = 12.sp) }
                TextButton(onClick = onDismiss) { Text("Annuler", fontSize = 12.sp) }
            }
        }
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
    )
}
