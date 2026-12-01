@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mooncakecmd.rpghardcore.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/**
 * `verificarGameOver` no site: HP chegou a 0 -- modal bloqueante, só sai reiniciando. Como
 * `GameOverDialog` (sem botão de fechar), a confirmação (`pedirConfirmacaoPerigosa`) exige digitar
 * "CONFIRMAR" antes de habilitar o botão de reiniciar de verdade.
 */
@Composable
fun GameOverDialog(onReiniciar: () -> Unit) {
    var mostrarConfirmacao by remember { mutableStateOf(false) }

    if (!mostrarConfirmacao) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("💀 Game Over") },
            text = { Text("Seu HP chegou a 0. Reiniciar zera HP/streak/histórico/XP e limpa chefões e conquistas -- suas missões do checklist são mantidas, só desvinculadas de qualquer chefão.") },
            confirmButton = { Button(onClick = { mostrarConfirmacao = true }) { Text("Reiniciar") } }
        )
    } else {
        ConfirmacaoPerigosaDialog(
            titulo = "Confirmar reinício",
            mensagem = "Digite CONFIRMAR pra reiniciar de verdade.",
            onConfirmar = onReiniciar,
            onCancelar = { mostrarConfirmacao = false }
        )
    }
}

/** `pedirConfirmacaoPerigosa` no site -- exige digitar exatamente "CONFIRMAR" (sem diferenciar
 * maiúsculas/minúsculas, espaços nas pontas ignorados) antes de habilitar a confirmação de verdade. */
@Composable
fun ConfirmacaoPerigosaDialog(titulo: String, mensagem: String, onConfirmar: () -> Unit, onCancelar: () -> Unit) {
    var texto by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancelar,
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(mensagem, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(value = texto, onValueChange = { texto = it }, label = { Text("CONFIRMAR") })
            }
        },
        confirmButton = {
            Button(enabled = texto.trim().uppercase() == "CONFIRMAR", onClick = onConfirmar) { Text("Confirmar") }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}
