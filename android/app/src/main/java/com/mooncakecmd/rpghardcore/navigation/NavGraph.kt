package com.mooncakecmd.rpghardcore.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mooncakecmd.rpghardcore.ui.missions.GameViewModel
import com.mooncakecmd.rpghardcore.ui.missions.MissionsScreen
import com.mooncakecmd.rpghardcore.ui.sync.TelegramLoginScreen
import com.mooncakecmd.rpghardcore.ui.sync.VitalConflictDialog

private const val ROTA_MISSOES = "missoes"
private const val ROTA_LOGIN = "login"

/**
 * Único NavHost do app nesta fase: missões (destino padrão, com a seção de chefões embutida) e
 * login do Telegram. O modal de conflito de HP/streak (ver plano §2.5) fica hospedado AQUI, no
 * topo -- fora de qualquer tela específica -- porque um conflito pode ser detectado em qualquer
 * sincronização, independente de qual tela está em foco.
 */
@Composable
fun RpgNavHost(navController: NavHostController = rememberNavController()) {
    val viewModel: GameViewModel = viewModel()
    val missoes by viewModel.missoes.collectAsState()
    val chefoes by viewModel.chefoes.collectAsState()
    val syncEmAndamento by viewModel.syncEmAndamento.collectAsState()
    val ultimoErroSync by viewModel.ultimoErroSync.collectAsState()
    val vitalConflict by viewModel.vitalConflict.collectAsState()

    NavHost(navController = navController, startDestination = ROTA_MISSOES) {
        composable(ROTA_MISSOES) {
            MissionsScreen(
                missoes = missoes,
                chefoes = chefoes,
                syncEmAndamento = syncEmAndamento,
                ultimoErroSync = ultimoErroSync,
                onAlternarMissao = viewModel::alternarMissao,
                onAdicionarMissao = viewModel::adicionarMissao,
                onAdicionarChefao = viewModel::adicionarChefao,
                onSincronizar = viewModel::sincronizar,
                onAbrirLogin = { navController.navigate(ROTA_LOGIN) }
            )
        }
        composable(ROTA_LOGIN) {
            TelegramLoginScreen(viewModel = viewModel, onVoltar = { navController.popBackStack() })
        }
    }

    vitalConflict?.let { conflito ->
        VitalConflictDialog(conflito = conflito, onEscolher = viewModel::descartarConflitoVital)
    }
}
