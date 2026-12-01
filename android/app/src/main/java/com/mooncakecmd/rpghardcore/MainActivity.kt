package com.mooncakecmd.rpghardcore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.mooncakecmd.rpghardcore.navigation.RpgNavHost
import com.mooncakecmd.rpghardcore.ui.theme.RpgHardcoreTheme

/**
 * A PoC de debug da Fase 2 (duas caixas de JSON + botão "Mesclar") cumpriu seu papel e foi
 * retirada daqui -- ver histórico do git (commit da tela de debug) se precisar revisitar a prova
 * mecânica da ponte isoladamente. A partir da Fase 3, este é o ponto de entrada real do app.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RpgHardcoreTheme {
                RpgNavHost()
            }
        }
    }
}
