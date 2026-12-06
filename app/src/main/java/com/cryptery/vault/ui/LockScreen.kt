package com.cryptery.vault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val MIN_PIN = 4
private const val MAX_PIN = 8

/**
 * Écran de verrouillage : création du code (4 à 8 chiffres) puis déverrouillage.
 */
@Composable
fun LockScreen(
    setupMode: Boolean,
    error: String?,
    busy: Boolean,
    pendingCount: Int = 0,
    onSubmit: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf("") }
    var confirmStep by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var useTextField by remember { mutableStateOf(false) }

    // Le bouton retour ne quitte pas l'application depuis l'écran de verrouillage.
    androidx.activity.compose.BackHandler(enabled = !busy) { }

    val title = when {
        setupMode && !confirmStep -> "Créez votre code"
        setupMode && confirmStep -> "Confirmez le code"
        else -> "Coffre verrouillé"
    }
    val subtitle = when {
        setupMode && !confirmStep -> "Ce code protège toutes vos photos et vidéos chiffrées."
        setupMode && confirmStep -> "Saisissez à nouveau le même code."
        else -> "Entrez votre code pour ouvrir la galerie."
    }

    fun submit() {
        localError = null
        when {
            pin.length < MIN_PIN -> localError = "Au moins $MIN_PIN chiffres"
            setupMode && !confirmStep -> {
                firstPin = pin
                pin = ""
                confirmStep = true
            }
            setupMode && confirmStep -> {
                if (pin != firstPin) {
                    localError = "Les deux codes ne correspondent pas"
                    pin = ""
                    firstPin = ""
                    confirmStep = false
                } else {
                    onSubmit(pin)
                }
            }
            else -> {
                val entered = pin
                pin = ""
                onSubmit(entered)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(14.dp))
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(26.dp))

            if (useTextField) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        if (value.length <= MAX_PIN && value.all { it.isDigit() }) pin = value
                    },
                    singleLine = true,
                    label = { Text("Code") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.width(220.dp)
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { submit() },
                    enabled = !busy && pin.length >= MIN_PIN,
                    modifier = Modifier.width(220.dp)
                ) { Text("Valider") }
            } else {
                PinDots(pin.length)
                Spacer(Modifier.height(22.dp))
                PinPad(
                    enabled = !busy,
                    onDigit = {
                        localError = null
                        if (pin.length < MAX_PIN) pin += it
                    },
                    onBack = { pin = pin.dropLast(1) }
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { submit() },
                    enabled = !busy && pin.length >= MIN_PIN,
                    modifier = Modifier
                        .width(200.dp)
                        .height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(if (pin.isEmpty()) "Entrer" else "Déverrouiller")
                    }
                }
            }

            val shownError = localError ?: error
            if (shownError != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    shownError,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }

            if (pendingCount > 0 && !setupMode) {
                Spacer(Modifier.height(12.dp))
                Text(
                    if (pendingCount == 1) {
                        "1 média reçu par partage — il sera ajouté après déverrouillage."
                    } else {
                        "$pendingCount médias reçus par partage — ils seront ajoutés après déverrouillage."
                    },
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }

            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { useTextField = !useTextField }) {
                Text(
                    if (useTextField) "Utiliser le pavé numérique" else "Saisir avec le clavier",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (setupMode) {
                Text(
                    "Aucune connexion réseau n'est utilisée. Si vous oubliez ce code, " +
                        "les fichiers chiffrés seront définitivement illisibles.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun PinDots(length: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in 0 until MAX_PIN) {
            val filled = i < length
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .background(
                        if (filled) MaterialTheme.colorScheme.primary else Color.Transparent,
                        CircleShape
                    )
                    .border(
                        1.5.dp,
                        if (filled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline,
                        CircleShape
                    )
            )
        }
    }
}

@Composable
private fun PinPad(enabled: Boolean, onDigit: (String) -> Unit, onBack: () -> Unit) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("", "0", "⌫")
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        for (row in rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (key in row) {
                    when {
                        key.isEmpty() -> Spacer(Modifier.size(70.dp))
                        key == "⌫" -> Box(
                            modifier = Modifier
                                .size(70.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                .clickableNoRipple { if (enabled) onBack() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Backspace, contentDescription = "Effacer")
                        }
                        else -> Box(
                            modifier = Modifier
                                .size(70.dp)
                                .background(MaterialTheme.colorScheme.surface, CircleShape)
                                .clickableNoRipple { if (enabled) onDigit(key) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(key, fontSize = 24.sp, fontWeight = FontWeight.Light)
                        }
                    }
                }
            }
        }
    }
}
