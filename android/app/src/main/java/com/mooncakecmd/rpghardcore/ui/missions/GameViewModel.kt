package com.mooncakecmd.rpghardcore.ui.missions

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mooncakecmd.rpghardcore.data.Chefao
import com.mooncakecmd.rpghardcore.data.Conquista
import com.mooncakecmd.rpghardcore.data.GameRepository
import com.mooncakecmd.rpghardcore.data.Missao
import com.mooncakecmd.rpghardcore.data.Recompensa
import com.mooncakecmd.rpghardcore.syncbridge.SyncBridgeHolder
import com.mooncakecmd.rpghardcore.syncbridge.model.ConfirmarCodigoResult
import com.mooncakecmd.rpghardcore.syncbridge.model.EnviarCodigoResult
import com.mooncakecmd.rpghardcore.syncbridge.model.EstadoLoginTelegram
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Único ViewModel compartilhado por missões/chefões/status/conquistas/login/conflito nesta fase
 * (sem grafo de navegação com múltiplas telas complexas ainda). Fachada fina sobre GameRepository
 * + SyncBridge, nada de lógica de merge/negócio aqui.
 */
class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val bridge = SyncBridgeHolder.get(application)
    private val repo = GameRepository(application, bridge)

    val missoes: StateFlow<List<Missao>> =
        repo.missoesFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val chefoes: StateFlow<List<Chefao>> =
        repo.chefoesFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val conquistas: StateFlow<List<Conquista>> =
        repo.conquistasFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recompensas: StateFlow<List<Recompensa>> =
        repo.recompensasFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val vital = repo.vital
    val gameOver = repo.gameOver
    val vitalConflict = repo.vitalConflict
    val syncEmAndamento = repo.syncEmAndamento
    val ultimoErroSync = repo.ultimoErroSync
    val avisoOperacao = repo.avisoOperacao
    val chefaoDerrotado = repo.chefaoDerrotado
    val pontosAcumulados = repo.pontosAcumulados
    val maestriaAcumulada = repo.maestriaAcumulada

    init {
        // Equivalente a rodarResetDiarioEGameOverUmaVez() chamado no carregamento do app (ver
        // inicializarAppComSrsItems no site) -- a chamada de retomada em 1º plano fica em
        // RpgNavHost (DisposableEffect(ON_RESUME)).
        viewModelScope.launch { repo.rodarResetDiarioEGameOverUmaVez() }
        viewModelScope.launch { repo.verificarRespawnChefoes() }
    }

    fun calcularDanoPrevistoHoje(): Int = repo.calcularDanoPrevistoHoje(missoes.value)

    fun adicionarMissao(
        descricao: String, pontos: Int, atributos: List<String>, categoria: String,
        recorrenciaTipo: String, diaSemana: Int?, chefaoId: Long?
    ) {
        viewModelScope.launch { repo.adicionarMissao(descricao, pontos, atributos, categoria, recorrenciaTipo, diaSemana, chefaoId) }
    }

    fun editarMissao(
        id: String, descricao: String, pontos: Int, atributos: List<String>, categoria: String,
        recorrenciaTipo: String, diaSemana: Int?, chefaoId: Long?
    ) {
        viewModelScope.launch { repo.editarMissao(id, descricao, pontos, atributos, categoria, recorrenciaTipo, diaSemana, chefaoId) }
    }

    fun removerMissao(id: String) {
        viewModelScope.launch { repo.removerMissao(id) }
    }

    fun trancarMissao(id: String, dias: Int) {
        viewModelScope.launch { repo.trancarMissao(id, dias) }
    }

    fun limparAviso() = repo.limparAviso()

    fun alternarMissao(missao: Missao) {
        viewModelScope.launch { repo.alternarMissao(missao) }
    }

    fun adicionarChefao(nome: String, maxHp: Int) {
        viewModelScope.launch { repo.adicionarChefao(nome, maxHp) }
    }

    fun editarChefao(id: Long, nome: String, maxHp: Int) {
        viewModelScope.launch { repo.editarChefao(id, nome, maxHp) }
    }

    fun removerChefao(id: Long) {
        viewModelScope.launch { repo.removerChefao(id) }
    }

    fun limparChefaoDerrotado() = repo.limparChefaoDerrotado()

    fun adicionarRecompensa(nome: String, custo: Int) {
        viewModelScope.launch { repo.adicionarRecompensa(nome, custo) }
    }

    fun resgatarRecompensa(id: String) {
        viewModelScope.launch { repo.resgatarRecompensa(id) }
    }

    fun removerRecompensa(id: String) {
        viewModelScope.launch { repo.removerRecompensa(id) }
    }

    fun comprarPocao(custo: Int, cura: Int) {
        viewModelScope.launch { repo.comprarPocao(custo, cura) }
    }

    /** Checagem de respawn de chefões selados -- roda a cada retomada em 1º plano, independente da
     * trava de "já rodou uma vez" de resetDiario/game over (ver RpgNavHost/ON_RESUME). */
    fun verificarRespawnChefoes() {
        viewModelScope.launch { repo.verificarRespawnChefoes() }
    }

    fun sincronizar() {
        viewModelScope.launch { repo.sincronizar() }
    }

    /** Roda a verificação de resetDiario/game over de novo -- chamado ao retomar o app em 1º plano. */
    fun rodarResetDiarioEGameOverUmaVez() {
        viewModelScope.launch { repo.rodarResetDiarioEGameOverUmaVez() }
    }

    fun resolverConflitoVital(escolha: String) {
        viewModelScope.launch { repo.resolverConflitoVital(escolha) }
    }

    fun confirmarGameOver() {
        viewModelScope.launch { repo.confirmarGameOver() }
    }

    fun resetarTudo() {
        viewModelScope.launch { repo.resetarTudo() }
    }

    suspend fun estadoLogin(): EstadoLoginTelegram = bridge.estadoLogin()
    suspend fun salvarCredenciais(apiId: Int, apiHash: String) = bridge.salvarCredenciais(apiId, apiHash)
    suspend fun loginEnviarCodigo(telefone: String): EnviarCodigoResult = bridge.loginEnviarCodigo(telefone)
    suspend fun loginConfirmarCodigo(codigo: String): ConfirmarCodigoResult = bridge.loginConfirmarCodigo(codigo)
    suspend fun loginConfirmarSenha(senha: String) = bridge.loginConfirmarSenha(senha)
    suspend fun loginFinalizar() {
        bridge.loginFinalizar()
        sincronizar()
    }
    suspend fun desconectarTelegram() = bridge.desconectar()
}
