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
 * escolher um lado. O Android não tem tela de HP/streak própria nesta fase (ver plano, Fase 3), e
 * "escolher" aqui só limpa o conflito (nunca aplica localmente) -- ver GameRepository.descartarConflitoVital.
 */
@Composable
fun VitalConflictDialog(conflito: VitalConflict, onEscolher: (escolha: String) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("⚠️ HP/streak diferentes entre aparelhos") },
        text = {
            Column {
                Text("O site e a nuvem têm valores diferentes de HP/streak. Este aparelho não tem tela própria de HP ainda, então só pode manter a nuvem como está ou descartar o que este aparelho acabou de ver.")
                Text("")
                Text("Site/outro aparelho: ${resumoVital(conflito.local)}")
                Text("Nuvem: ${resumoVital(conflito.remoto)}")
            }
        },
        confirmButton = { TextButton(onClick = { onEscolher("remoto") }) { Text("Manter a nuvem") } },
        dismissButton = { TextButton(onClick = { onEscolher("local") }) { Text("Manter o outro lado") } }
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
