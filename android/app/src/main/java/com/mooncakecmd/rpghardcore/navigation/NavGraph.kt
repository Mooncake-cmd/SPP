package com.mooncakecmd.rpghardcore.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mooncakecmd.rpghardcore.ui.achievements.AchievementsScreen
import com.mooncakecmd.rpghardcore.ui.missions.GameViewModel
import com.mooncakecmd.rpghardcore.ui.missions.MissionsScreen
import com.mooncakecmd.rpghardcore.ui.status.BossDerrotadoDialog
import com.mooncakecmd.rpghardcore.ui.status.GameOverDialog
import com.mooncakecmd.rpghardcore.ui.sync.TelegramLoginScreen
import com.mooncakecmd.rpghardcore.ui.sync.VitalConflictDialog
import com.mooncakecmd.rpghardcore.update.UpdateBanner
import com.mooncakecmd.rpghardcore.update.UpdateState
import com.mooncakecmd.rpghardcore.update.UpdateViewModel

private const val ROTA_MISSOES = "missoes"
private const val ROTA_LOGIN = "login"
private const val ROTA_CONQUISTAS = "conquistas"

/**
 * Único NavHost do app nesta fase: missões (destino padrão, com Status + Chefões embutidos),
 * login do Telegram e galeria de conquistas. O modal de conflito de HP/streak e o diálogo de game
 * over ficam hospedados AQUI, no topo -- fora de qualquer tela específica -- porque os dois podem
 * ser detectados/disparados independente de qual tela está em foco (ver plano §2.5/Fase 4).
 */
@Composable
fun RpgNavHost(navController: NavHostController = rememberNavController()) {
    val viewModel: GameViewModel = viewModel()
    val missoes by viewModel.missoes.collectAsState()
    val chefoes by viewModel.chefoes.collectAsState()
    val conquistas by viewModel.conquistas.collectAsState()
    val recompensas by viewModel.recompensas.collectAsState()
    val vital by viewModel.vital.collectAsState()
    val gameOver by viewModel.gameOver.collectAsState()
    val pontosAcumulados by viewModel.pontosAcumulados.collectAsState()
    val maestriaAcumulada by viewModel.maestriaAcumulada.collectAsState()
    val syncEmAndamento by viewModel.syncEmAndamento.collectAsState()
    val ultimoErroSync by viewModel.ultimoErroSync.collectAsState()
    val avisoOperacao by viewModel.avisoOperacao.collectAsState()
    val vitalConflict by viewModel.vitalConflict.collectAsState()

    val updateViewModel: UpdateViewModel = viewModel()
    val updateState by updateViewModel.state.collectAsState()
    val context = LocalContext.current

    // Equivalente ao listener de `visibilitychange` do site: cobre "app ficou em background
    // atravessando a meia-noite" sem precisar de um job de meia-noite exato (ver plano, Fase 4).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.rodarResetDiarioEGameOverUmaVez()
                viewModel.verificarRespawnChefoes()
                updateViewModel.verificarAtualizacao()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(navController = navController, startDestination = ROTA_MISSOES) {
            composable(ROTA_MISSOES) {
                MissionsScreen(
                    missoes = missoes,
                    chefoes = chefoes,
                    vital = vital,
                    danoPrevistoHoje = viewModel.calcularDanoPrevistoHoje(),
                    pontosAcumulados = pontosAcumulados,
                    maestriaAcumulada = maestriaAcumulada,
                    syncEmAndamento = syncEmAndamento,
                    ultimoErroSync = ultimoErroSync,
                    avisoOperacao = avisoOperacao,
                    conflitoVitalPendente = vitalConflict != null,
                    onAlternarMissao = viewModel::alternarMissao,
                    onAdicionarMissao = viewModel::adicionarMissao,
                    onEditarMissao = viewModel::editarMissao,
                    onRemoverMissao = viewModel::removerMissao,
                    onTrancarMissao = viewModel::trancarMissao,
                    onLimparAviso = viewModel::limparAviso,
                    onAdicionarChefao = viewModel::adicionarChefao,
                    onEditarChefao = viewModel::editarChefao,
                    onRemoverChefao = viewModel::removerChefao,
                    recompensas = recompensas,
                    onAdicionarRecompensa = viewModel::adicionarRecompensa,
                    onResgatarRecompensa = viewModel::resgatarRecompensa,
                    onRemoverRecompensa = viewModel::removerRecompensa,
                    onComprarPocao = viewModel::comprarPocao,
                    onSincronizar = viewModel::sincronizar,
                    onAbrirLogin = { navController.navigate(ROTA_LOGIN) },
                    onAbrirConquistas = { navController.navigate(ROTA_CONQUISTAS) },
                    onVerificarAtualizacao = { updateViewModel.verificarAtualizacao(forcar = true) },
                    onResetarTudo = viewModel::resetarTudo
                )
            }
            composable(ROTA_LOGIN) {
                TelegramLoginScreen(
                    viewModel = viewModel,
                    onVoltar = { navController.popBackStack() }
                )
            }
            composable(ROTA_CONQUISTAS) {
                AchievementsScreen(conquistas = conquistas, onVoltar = { navController.popBackStack() })
            }
        }

        UpdateBanner(
            state = updateState,
            modifier = Modifier.align(Alignment.BottomCenter),
            onAtualizarClick = {
                when (val s = updateState) {
                    is UpdateState.Available -> updateViewModel.baixar(s.info)
                    is UpdateState.ProntoParaInstalar ->
                        if (updateViewModel.canInstallUnknownApps()) {
                            context.startActivity(updateViewModel.intentInstalar(s.apkFile))
                        } else {
                            context.startActivity(updateViewModel.intentPermissaoInstalacao())
                        }
                    else -> Unit
                }
            },
            onDispensarClick = updateViewModel::dispensar
        )
    }

    vitalConflict?.let { conflito ->
        VitalConflictDialog(conflito = conflito, onEscolher = viewModel::resolverConflitoVital)
    }
    if (gameOver) {
        GameOverDialog(onReiniciar = viewModel::confirmarGameOver)
    }
    val chefaoDerrotado by viewModel.chefaoDerrotado.collectAsState()
    chefaoDerrotado?.let { chefao ->
        BossDerrotadoDialog(chefao = chefao, onContinuar = viewModel::limparChefaoDerrotado)
    }
}
