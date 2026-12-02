package com.mooncakecmd.rpghardcore.ui.status

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** `#level-up-modal` no site (index.html:792-799) -- mostrado quando o nível sobe durante a
 * sessão (comparação contra o nível no início da sessão, nunca persistida -- mesmo espírito da
 * variável `nivelAnterior`, que também é só de sessão no site). */
@Composable
fun LevelUpDialog(novoNivel: Int, onContinuar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onContinuar,
        title = { Text("🎉 Subiu de nível!") },
        text = { Text("Você alcançou o nível $novoNivel.") },
        confirmButton = { Button(onClick = onContinuar) { Text("Continuar") } }
    )
}
