@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mooncakecmd.rpghardcore.ui.sync

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.mooncakecmd.rpghardcore.syncbridge.criarWebViewDeDiagnostico

/**
 * Tela TEMPORÁRIA de diagnóstico -- mostra a WebView de sincronização de verdade (visível, não
 * escondida) pra investigar o bug de login/sync travando sem erro nenhum visível. Remover depois
 * que a causa raiz for identificada.
 */
@Composable
fun WebViewDebugScreen() {
    Scaffold(topBar = { TopAppBar(title = { Text("Diagnóstico da WebView") }) }) { padding ->
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(padding),
            factory = { context -> criarWebViewDeDiagnostico(context) }
        )
    }
}
