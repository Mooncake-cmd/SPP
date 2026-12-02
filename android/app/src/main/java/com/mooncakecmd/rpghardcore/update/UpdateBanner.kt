@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mooncakecmd.rpghardcore.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Barra persistente não bloqueante (não é dialog) pra avisar de atualização disponível --
 * inspirada na barra "Atualizar o Telegram" no rodapé da lista de chats do Telegram. */
@Composable
fun UpdateBanner(
    state: UpdateState,
    onAtualizarClick: () -> Unit,
    onDispensarClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        is UpdateState.Available -> Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 3.dp) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Nova versão disponível: ${state.info.versionName}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onAtualizarClick) { Text("Atualizar") }
                IconButton(onClick = onDispensarClick) { Text("✕") }
            }
        }

        is UpdateState.Downloading -> Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 3.dp) {
            Column(Modifier.padding(12.dp)) {
                Text("Baixando atualização...", style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(
                    progress = { state.progresso },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            }
        }

        is UpdateState.ProntoParaInstalar -> Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 3.dp) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Atualização pronta para instalar (${state.info.versionName})",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onAtualizarClick) { Text("Instalar") }
            }
        }

        else -> Unit
    }
}
