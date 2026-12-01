package com.mooncakecmd.rpghardcore.ui.missions

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mooncakecmd.rpghardcore.data.Chefao
import com.mooncakecmd.rpghardcore.data.GameRepository
import com.mooncakecmd.rpghardcore.data.Missao
import com.mooncakecmd.rpghardcore.syncbridge.SyncBridgeHolder
import com.mooncakecmd.rpghardcore.syncbridge.model.ConfirmarCodigoResult
import com.mooncakecmd.rpghardcore.syncbridge.model.EnviarCodigoResult
import com.mooncakecmd.rpghardcore.syncbridge.model.EstadoLoginTelegram
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Único ViewModel compartilhado por missões/chefões/login/conflito nesta fase (sem grafo de
 * navegação com múltiplas telas complexas ainda -- ver plano, Fase 3). Fachada fina sobre
 * GameRepository + SyncBridge, nada de lógica de merge/negócio aqui.
 */
class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val bridge = SyncBridgeHolder.get(application)
    private val repo = GameRepository(application, bridge)

    val missoes: StateFlow<List<Missao>> =
        repo.missoesFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val chefoes: StateFlow<List<Chefao>> =
        repo.chefoesFlow().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val vitalConflict = repo.vitalConflict
    val syncEmAndamento = repo.syncEmAndamento
    val ultimoErroSync = repo.ultimoErroSync

    fun adicionarMissao(descricao: String, pontos: Int, atributos: List<String>, categoria: String, chefaoId: Long?) {
        viewModelScope.launch { repo.adicionarMissao(descricao, pontos, atributos, categoria, chefaoId) }
    }

    fun alternarMissao(missao: Missao) {
        viewModelScope.launch { repo.alternarMissao(missao) }
    }

    fun adicionarChefao(nome: String, maxHp: Int) {
        viewModelScope.launch { repo.adicionarChefao(nome, maxHp) }
    }

    fun sincronizar() {
        viewModelScope.launch { repo.sincronizar() }
    }

    fun descartarConflitoVital(escolha: String) {
        viewModelScope.launch { repo.descartarConflitoVital(escolha) }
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
