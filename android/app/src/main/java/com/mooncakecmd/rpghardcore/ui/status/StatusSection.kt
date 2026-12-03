package com.mooncakecmd.rpghardcore.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mooncakecmd.rpghardcore.data.HistoricoDiarioEntry
import com.mooncakecmd.rpghardcore.data.VitalSnapshot
import com.mooncakecmd.rpghardcore.data.calcularNivel

/**
 * Status do Jogador -- embutido no topo do MissionsScreen (não é um destino de navegação novo,
 * mesmo critério já usado pros Chefões na Fase 3: o site junta tudo numa `aba-rpg` só). Nível/XP,
 * barra de HP, streak+recorde, dano previsto agregado (`calcularDanoPrevistoHoje`), radar de
 * maestria por atributo, e os últimos 30 dias como gráfico de linha (HP x XP) + lista horizontal
 * de cartões com os valores exatos (ver plano, Fase 4/7d).
 */
@Composable
fun StatusSection(
    vital: VitalSnapshot,
    danoPrevistoHoje: Int,
    pontosAcumulados: Long,
    maestriaAcumulada: Map<String, Long>,
    modifier: Modifier = Modifier
) {
    val nivelInfo = calcularNivel(pontosAcumulados)
    Column(modifier = modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Status do Jogador", style = MaterialTheme.typography.titleMedium)

        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("⭐ Nível ${nivelInfo.nivel}")
            Text("Faltam ${nivelInfo.faltamParaProximo} XP")
        }
        LinearProgressIndicator(
            progress = { if (nivelInfo.pontosNecessarios > 0) (nivelInfo.restoAtual.toFloat() / nivelInfo.pontosNecessarios).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth()
        )
        Text("Total acumulado: $pontosAcumulados XP", style = MaterialTheme.typography.bodySmall)

        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("❤️ HP")
            Text("${vital.hp} / ${vital.maxHp}")
        }
        LinearProgressIndicator(
            progress = { if (vital.maxHp > 0) vital.hp.toFloat() / vital.maxHp else 0f },
            modifier = Modifier.fillMaxWidth()
        )
        if (danoPrevistoHoje > 0) {
            Text("⚠️ -$danoPrevistoHoje HP previsto hoje", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Text("🔥 Sequência: ${vital.streakAtual}  ·  Recorde: ${vital.streakRecorde}", style = MaterialTheme.typography.bodyMedium)

        Text("📊 Radar de Atributos", style = MaterialTheme.typography.labelLarge)
        RadarMaestriaChart(maestria = maestriaAcumulada, modifier = Modifier.fillMaxWidth())
        // O site só mostra o valor exato ao tocar num vértice (tooltip do Chart.js) -- o Canvas
        // nativo do radar não replica isso, então a lista abaixo deixa os números sempre visíveis
        // (mais acessível que o próprio site nesse ponto específico).
        val maestriaOrdenada = maestriaAcumulada.filter { it.value > 0 }.entries.sortedByDescending { it.value }
        if (maestriaOrdenada.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for ((atributo, valor) in maestriaOrdenada) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(atributo, style = MaterialTheme.typography.bodySmall)
                        Text("$valor", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (vital.historicoDiario.isNotEmpty()) {
            Text("Histórico (últimos ${vital.historicoDiario.size} dias)", style = MaterialTheme.typography.labelLarge)
            HistoricoLineChart(historico = vital.historicoDiario, maxHp = vital.maxHp, modifier = Modifier.fillMaxWidth())
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vital.historicoDiario.asReversed()) { entrada -> CartaoHistoricoDiario(entrada) }
            }
        }
    }
}

@Composable
private fun CartaoHistoricoDiario(entrada: HistoricoDiarioEntry) {
    Card(modifier = Modifier.width(96.dp)) {
        Column(modifier = Modifier.padding(8.dp)) {
            Text(entrada.data, style = MaterialTheme.typography.labelSmall)
            Text("HP ${entrada.hp}", style = MaterialTheme.typography.bodySmall)
            Text("XP ${entrada.xp}", style = MaterialTheme.typography.bodySmall)
        }
    }
}
