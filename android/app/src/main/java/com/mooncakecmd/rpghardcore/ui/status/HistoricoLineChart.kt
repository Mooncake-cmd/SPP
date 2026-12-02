package com.mooncakecmd.rpghardcore.ui.status

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mooncakecmd.rpghardcore.data.HistoricoDiarioEntry

/**
 * `atualizarGraficoHistorico` no site (script.js:6758-6787, Chart.js) -- linha de HP x XP
 * Acumulado pelos últimos 30 dias, cada série no seu próprio eixo (aqui: cada série normalizada
 * independentemente pro próprio intervalo [0,1], visualmente equivalente a dois eixos
 * independentes). Desenhado via Canvas (Fase 7d) -- `historico` já vem em ordem cronológica
 * (mesma ordem de `VitalPrefs.historicoDiario`/`vitalFinal.historicoDiario`).
 */
@Composable
fun HistoricoLineChart(historico: List<HistoricoDiarioEntry>, maxHp: Int, modifier: Modifier = Modifier) {
    if (historico.size < 2) return

    val corHp = MaterialTheme.colorScheme.error
    val corXp = MaterialTheme.colorScheme.primary
    val maxXp = historico.maxOf { it.xp }.coerceAtLeast(1)

    Canvas(modifier = modifier.fillMaxWidth().height(140.dp).padding(horizontal = 4.dp, vertical = 8.dp)) {
        val n = historico.size
        val stepX = if (n > 1) size.width / (n - 1) else 0f

        fun pontosDaSerie(valores: List<Float>): List<Offset> =
            valores.mapIndexed { i, v -> Offset(i * stepX, size.height * (1f - v.coerceIn(0f, 1f))) }

        fun desenharLinha(valores: List<Float>, cor: Color) {
            val pontos = pontosDaSerie(valores)
            for (i in 0 until pontos.size - 1) {
                drawLine(cor, pontos[i], pontos[i + 1], strokeWidth = 4f)
            }
        }

        desenharLinha(historico.map { if (maxHp > 0) it.hp.toFloat() / maxHp else 0f }, corHp)
        desenharLinha(historico.map { it.xp.toFloat() / maxXp }, corXp)
    }

    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(start = 4.dp)) {
        LegendaItem(cor = corHp, texto = "HP")
        LegendaItem(cor = corXp, texto = "XP acumulado")
    }
}

@Composable
private fun LegendaItem(cor: Color, texto: String) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(cor))
        Text(texto, style = MaterialTheme.typography.labelSmall)
    }
}
