package com.mooncakecmd.rpghardcore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mooncakecmd.rpghardcore.ui.theme.RpgHardcoreTheme

/**
 * Placeholder da estrutura inicial do projeto (ver plano, Fase 1 "estrutura") -- a navegação real
 * entre telas (Missões, etc.) e o host do modal de conflito vital (ver plano §2.5) entram nas
 * próximas fases, junto com a tela de debug da ponte Kotlin↔JS (Fase 2).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RpgHardcoreTheme {
                PlaceholderScreen()
            }
        }
    }
}

@Composable
private fun PlaceholderScreen() {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("RPG HARDCORE", style = MaterialTheme.typography.headlineMedium)
        }
    }
}
