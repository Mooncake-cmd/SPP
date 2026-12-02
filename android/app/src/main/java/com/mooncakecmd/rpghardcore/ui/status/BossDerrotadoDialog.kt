package com.mooncakecmd.rpghardcore.ui.status

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.mooncakecmd.rpghardcore.data.Chefao

/** `mostrarModalBossDerrotado` no site (index.html:801-808) -- modal simples de vitória ao selar
 * um chefão derrotado por uma ação direta do usuário (ver `GameRepository.chefaoDerrotado`). */
@Composable
fun BossDerrotadoDialog(chefao: Chefao, onContinuar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onContinuar,
        title = { Text("🏆 Chefão Derrotado!") },
        text = { Text("${chefao.nome} foi selado no Tártaro por 5 dias.") },
        confirmButton = { Button(onClick = onContinuar) { Text("Continuar") } }
    )
}
