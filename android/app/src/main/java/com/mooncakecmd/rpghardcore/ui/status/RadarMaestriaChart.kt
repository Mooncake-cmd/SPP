package com.mooncakecmd.rpghardcore.ui.status

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * `atualizarGraficoRadar` no site (script.js:6743-6756, Chart.js) -- radar de `maestriaAcumulada`
 * (contagem de vezes que cada atributo apareceu numa missão concluída, só atributos com valor > 0,
 * mesmo filtro do site). Desenhado "na mão" via Canvas (decisão confirmada com o usuário -- sem
 * dependência nova de lib de gráficos, Fase 7d).
 */
@Composable
fun RadarMaestriaChart(maestria: Map<String, Long>, modifier: Modifier = Modifier) {
    val entradas = maestria.filter { it.value > 0 }.entries.toList()
    if (entradas.isEmpty()) {
        Text(
            "Conclua missões com atributos pra ver o radar de maestria.",
            style = MaterialTheme.typography.bodySmall,
            modifier = modifier
        )
        return
    }

    val corLinha = MaterialTheme.colorScheme.primary
    val corPreenchimento = corLinha.copy(alpha = 0.25f)
    val corGrade = MaterialTheme.colorScheme.outlineVariant
    val corTexto = MaterialTheme.colorScheme.onSurfaceVariant
    val textMeasurer = rememberTextMeasurer()
    val maxValor = entradas.maxOf { it.value }.coerceAtLeast(1)

    Canvas(modifier = modifier.fillMaxWidth().height(260.dp).padding(32.dp)) {
        val n = entradas.size
        val raio = size.minDimension / 2f
        val centro = Offset(size.width / 2f, size.height / 2f)

        fun pontoNoAngulo(indice: Int, fracaoDoRaio: Float): Offset {
            val angulo = -PI / 2 + 2 * PI * indice / n
            return Offset(
                centro.x + (raio * fracaoDoRaio * cos(angulo)).toFloat(),
                centro.y + (raio * fracaoDoRaio * sin(angulo)).toFloat()
            )
        }

        // Anéis de grade (25/50/75/100%).
        for (anel in 1..4) {
            val fracao = anel / 4f
            val caminho = Path()
            for (i in 0 until n) {
                val p = pontoNoAngulo(i, fracao)
                if (i == 0) caminho.moveTo(p.x, p.y) else caminho.lineTo(p.x, p.y)
            }
            caminho.close()
            drawPath(caminho, color = corGrade, style = Stroke(width = 1f))
        }

        // Eixos + rótulos dos atributos.
        for (i in 0 until n) {
            drawLine(corGrade, centro, pontoNoAngulo(i, 1f), strokeWidth = 1f)
            val rotulo = pontoNoAngulo(i, 1.2f)
            val medido = textMeasurer.measure(entradas[i].key, style = TextStyle(fontSize = 11.sp, color = corTexto))
            drawText(medido, topLeft = Offset(rotulo.x - medido.size.width / 2f, rotulo.y - medido.size.height / 2f))
        }

        // Polígono de valores.
        val poligono = Path()
        for (i in 0 until n) {
            val fracao = entradas[i].value.toFloat() / maxValor.toFloat()
            val p = pontoNoAngulo(i, fracao)
            if (i == 0) poligono.moveTo(p.x, p.y) else poligono.lineTo(p.x, p.y)
        }
        poligono.close()
        drawPath(poligono, color = corPreenchimento)
        drawPath(poligono, color = corLinha, style = Stroke(width = 3f))
    }
}
