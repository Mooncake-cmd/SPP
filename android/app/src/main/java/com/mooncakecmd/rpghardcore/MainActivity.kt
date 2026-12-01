package com.mooncakecmd.rpghardcore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mooncakecmd.rpghardcore.syncbridge.SyncBridgeHolder
import com.mooncakecmd.rpghardcore.syncbridge.model.ItemComTimestamp
import com.mooncakecmd.rpghardcore.ui.theme.RpgHardcoreTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Tela de debug da Fase 2 (ver plano §4) -- fora do grafo de navegação real (que entra na Fase 3).
 * Prova a ponte Kotlin↔JS a partir de um contexto Activity/Compose de verdade, não só do teste
 * instrumentado isolado: duas caixas de JSON + botão "Mesclar" chamando
 * SyncBridge.pocMerge de ponta a ponta, e um botão pra checar o import() do teleproto.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RpgHardcoreTheme {
                DebugPocScreen()
            }
        }
    }
}

private val json = Json { prettyPrint = true }
private const val EXEMPLO_A = """{"x":{"valor":"remoto-antigo","atualizadoEm":10},"y":{"valor":"só-no-remoto","atualizadoEm":5}}"""
private const val EXEMPLO_B = """{"x":{"valor":"local-novo","atualizadoEm":20},"z":{"valor":"só-no-local","atualizadoEm":1}}"""

@Composable
private fun DebugPocScreen() {
    val context = LocalContext.current
    val bridge = remember { SyncBridgeHolder.get(context) }
    val scope = rememberCoroutineScope()
    var textoA by rememberSaveable { mutableStateOf(EXEMPLO_A) }
    var textoB by rememberSaveable { mutableStateOf(EXEMPLO_B) }
    var resultado by rememberSaveable { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("RPG HARDCORE — PoC da ponte Kotlin↔JS", style = MaterialTheme.typography.titleLarge)
            Text(
                "Fase 2 do port Android: roda mergerPorChaveMaisRecente (sync-engine.js) dentro da WebView escondida através da ponte real.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(value = textoA, onValueChange = { textoA = it }, label = { Text("a (remoto)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = textoB, onValueChange = { textoB = it }, label = { Text("b (local)") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    scope.launch {
                        resultado = try {
                            val a = json.decodeFromString<Map<String, ItemComTimestamp>>(textoA)
                            val b = json.decodeFromString<Map<String, ItemComTimestamp>>(textoB)
                            val merged = bridge.pocMerge(a, b)
                            json.encodeToString(merged)
                        } catch (e: Exception) {
                            "Erro: ${e.message}"
                        }
                    }
                }) { Text("Mesclar") }

                Button(onClick = {
                    scope.launch {
                        resultado = try {
                            val check = bridge.checarImportTeleproto()
                            "temTelegramClient=${check.temTelegramClient} temStringSession=${check.temStringSession}"
                        } catch (e: Exception) {
                            "Erro: ${e.message}"
                        }
                    }
                }) { Text("Checar teleproto") }
            }
            Text("Resultado:", style = MaterialTheme.typography.labelLarge)
            Text(resultado, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
