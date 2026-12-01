@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mooncakecmd.rpghardcore.ui.achievements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mooncakecmd.rpghardcore.data.Conquista

/**
 * Galeria de Conquistas (`#historico-conquistas` no site) -- título/tipo/data sempre, "Ver
 * passos" expansível só quando `passos` não estiver vazio (só acontece pra conquistas de
 * objetivo arquivado sincronizadas do site -- conquistas de chefão derrotado sempre têm
 * `passos: []`, igual ao site).
 */
@Composable
fun AchievementsScreen(conquistas: List<Conquista>, onVoltar: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text("🏆 Galeria de Conquistas") }, navigationIcon = {
            TextButton(onClick = onVoltar) { Text("Voltar") }
        })
    }) { padding ->
        if (conquistas.isEmpty()) {
            Text(
                "Ainda nenhuma conquista.",
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                items(conquistas, key = { it.id }) { conquista -> CartaoConquista(conquista) }
            }
        }
    }
}

@Composable
private fun CartaoConquista(conquista: Conquista) {
    var passosVisiveis by rememberSaveable { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(conquista.titulo, style = MaterialTheme.typography.titleSmall)
                Text(conquista.dataConclusao, style = MaterialTheme.typography.bodySmall)
            }
            Text(conquista.tipo, style = MaterialTheme.typography.bodySmall)
            if (conquista.passos.isNotEmpty()) {
                TextButton(onClick = { passosVisiveis = !passosVisiveis }) {
                    Text(if (passosVisiveis) "Ocultar passos ▾" else "Ver passos ▾")
                }
                if (passosVisiveis) {
                    Column {
                        for (passo in conquista.passos) Text("• $passo", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
