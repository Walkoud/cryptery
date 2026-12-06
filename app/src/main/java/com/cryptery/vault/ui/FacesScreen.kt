package com.cryptery.vault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryptery.vault.data.Repo
import com.cryptery.vault.data.VaultData

@Composable
fun FacesScreen(
    repo: Repo,
    data: VaultData,
    threshold: Float,
    progress: Pair<Int, Int>?,
    onAnalyze: () -> Unit,
    onThresholdChange: (Float) -> Unit,
    onRecluster: () -> Unit,
    onCreateAlbums: () -> Unit,
    onOpenPerson: (String) -> Unit
) {
    val remaining = data.items.count { !it.facesAnalyzed }
    val persons = remember(data) {
        data.persons.sortedByDescending { p -> data.faces.count { it.personId == p.id } }
    }
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Face, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Visages (100 % local)", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "$remaining média${if (remaining > 1) "s" else ""} non analysé${if (remaining > 1) "s" else ""} · " +
                            "${data.persons.size} personne${if (data.persons.size > 1) "s" else ""} détectée${if (data.persons.size > 1) "s" else ""}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = {
                                if (progress.second == 0) 0f
                                else progress.first.toFloat() / progress.second
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Analyse ${progress.first}/${progress.second}…",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Button(onClick = onAnalyze, enabled = remaining > 0) {
                            Text(if (remaining > 0) "Analyser les visages" else "Tout est analysé")
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text("Seuil de reconnaissance : ${"%.2f".format(threshold)}", fontSize = 12.sp)
                    Slider(
                        value = threshold,
                        onValueChange = onThresholdChange,
                        valueRange = 0.40f..0.85f
                    )
                    Text(
                        "Plus bas = regroupe plus largement (risque de fusionner deux personnes), " +
                            "plus haut = sépare davantage. Puis « Regrouper à nouveau ».",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onRecluster) { Text("Regrouper à nouveau", fontSize = 12.sp) }
                        OutlinedButton(onClick = onCreateAlbums) { Text("1 album par personne", fontSize = 12.sp) }
                    }
                }
            }
        }

        if (persons.isEmpty()) {
            item {
                EmptyState(
                    title = "Aucun visage groupé",
                    subtitle = "Lancez l'analyse : la détection et le regroupement se font sur l'appareil, " +
                        "sans internet."
                )
            }
        } else {
            items(persons, key = { it.id }) { person ->
                val faceCount = data.faces.count { it.personId == person.id }
                val mediaCount = data.faces.filter { it.personId == person.id }.map { it.mediaId }.distinct().size
                val avatarFace = data.faces.firstOrNull { it.personId == person.id }?.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { onOpenPerson(person.id) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FaceAvatar(repo, avatarFace, Modifier.size(52.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(person.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text(
                            "$mediaCount média${if (mediaCount > 1) "s" else ""} · $faceCount visage${if (faceCount > 1) "s" else ""}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box(
                        Modifier
                            .size(8.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                    )
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}
