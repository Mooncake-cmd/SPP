package com.mooncakecmd.rpghardcore.ui.sync

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties
import com.mooncakecmd.rpghardcore.syncbridge.model.VitalConflict
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Espelha o modal do site (index.html:761-790): HP/streak divergiram entre aparelhos e a
 * sincronização NUNCA decide por conta própria. SEM botão de fechar/cancelar de propósito --
 * `DialogProperties(dismissOnBackPress=false, dismissOnClickOutside=false)` -- a única saída é
 * escolher um lado. A partir da Fase 4, escolher aplica de verdade o vencedor em HP/streak/
 * histórico locais (ver GameRepository.resolverConflitoVital) -- porta
 * `aplicarEscolhaConflitoVitalTelegram` do site.
 */
@Composable
fun VitalConflictDialog(conflito: VitalConflict, onEscolher: (escolha: String) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("⚠️ HP/streak diferentes entre aparelhos") },
        text = {
            Column {
                Text("Este aparelho e a nuvem (sincronizada de outro aparelho) têm valores diferentes de HP/streak. Escolha qual versão vale -- a outra será sobrescrita.")
                Text("")
                Text("Este aparelho: ${resumoVital(conflito.local)}")
                Text("Nuvem: ${resumoVital(conflito.remoto)}")
            }
        },
        confirmButton = { TextButton(onClick = { onEscolher("local") }) { Text("Usar este aparelho") } },
        dismissButton = { TextButton(onClick = { onEscolher("remoto") }) { Text("Usar a nuvem") } }
    )
}

private fun resumoVital(elemento: kotlinx.serialization.json.JsonElement): String = try {
    val obj = elemento.jsonObject
    val hp = obj["hp"]?.jsonPrimitive?.int
    val maxHp = obj["maxHp"]?.jsonPrimitive?.int
    val streak = obj["streakAtual"]?.jsonPrimitive?.int
    "HP $hp/$maxHp · streak $streak"
} catch (e: Exception) {
    "?"
}
