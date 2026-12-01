package com.mooncakecmd.rpghardcore.data

import android.content.Context
import com.mooncakecmd.rpghardcore.syncbridge.SyncBridge
import com.mooncakecmd.rpghardcore.syncbridge.model.CategoriasLocaisPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.ChefaoSyncPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.FeitoEmEntry
import com.mooncakecmd.rpghardcore.syncbridge.model.ItemSyncPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.RecorrenciaPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.StatsOwnPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.SyncProgressoRequest
import com.mooncakecmd.rpghardcore.syncbridge.model.VitalConflict
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

private const val DIAS_RESPAWN_CHEFAO_MS = 5L * 24 * 60 * 60 * 1000 // mesmo valor de DIAS_RESPAWN_CHEFAO em script.js

private fun hojeIso(): String = LocalDate.now().toString() // "AAAA-MM-DD", mesmo formato do site

/**
 * Orquestra o estado local (Room + StatsPrefs) e a sincronização real via SyncBridge. Esta classe
 * é o equivalente nativo das `aplicar*Sincronizados` + do pedaço de `alternarItem`/
 * `aplicarDanoChefao` do site que concede XP e aplica dano de chefão ao concluir uma missão (ver
 * plano, Fase 3) -- só que escrevendo em Room/SharedPreferences em vez de em `dados`/DOM.
 */
class GameRepository(context: Context, private val syncBridge: SyncBridge) {
    private val db = RpgDatabase.get(context)
    private val missaoDao = db.missaoDao()
    private val chefaoDao = db.chefaoDao()
    private val conquistaDao = db.conquistaDao()
    private val stats = StatsPrefs(context)

    private val _vitalConflict = MutableStateFlow<VitalConflict?>(null)
    val vitalConflict: StateFlow<VitalConflict?> = _vitalConflict

    private val _syncEmAndamento = MutableStateFlow(false)
    val syncEmAndamento: StateFlow<Boolean> = _syncEmAndamento

    private val _ultimoErroSync = MutableStateFlow<String?>(null)
    val ultimoErroSync: StateFlow<String?> = _ultimoErroSync

    fun missoesFlow(): Flow<List<Missao>> = missaoDao.observarTodas()
    fun chefoesFlow(): Flow<List<Chefao>> = chefaoDao.observarTodos()

    suspend fun adicionarMissao(descricao: String, pontos: Int, atributos: List<String>, categoria: String, chefaoId: Long?) {
        missaoDao.upsert(
            Missao(
                id = System.currentTimeMillis(),
                descricao = descricao,
                pontos = pontos,
                atributos = atributos,
                categoria = categoria,
                chefaoId = chefaoId
            )
        )
    }

    suspend fun adicionarChefao(nome: String, maxHp: Int) {
        chefaoDao.upsert(Chefao(id = System.currentTimeMillis(), nome = nome, hp = maxHp, maxHp = maxHp))
    }

    /**
     * Concluir/desmarcar uma missão hoje -- concede (ou reverte) XP/maestria e, se vinculada a um
     * chefão, aplica (ou reverte) dano, espelhando alternarItem/aplicarDanoChefao/
     * reverterDanoChefao do site. `feitoEm` sempre grava um `atualizadoEm` de verdade (nunca um
     * reset automático), igual à regra do site -- é o que permite o merge por data confiar nele.
     */
    suspend fun alternarMissao(missao: Missao) {
        val concluindoAgora = !missao.feitoHoje
        val agora = System.currentTimeMillis()
        val feitoEmAtualizado = missao.feitoEm + (hojeIso() to FeitoEmEntryLocal(valor = concluindoAgora, atualizadoEm = agora))
        missaoDao.upsert(missao.copy(feitoHoje = concluindoAgora, feitoEm = feitoEmAtualizado))

        val delta = if (concluindoAgora) missao.pontos else -missao.pontos
        stats.pontosAcumulados = (stats.pontosAcumulados + delta).coerceAtLeast(0)
        if (missao.atributos.isNotEmpty()) {
            stats.maestriaAcumulada = stats.maestriaAcumulada.toMutableMap().apply {
                for (atributo in missao.atributos) {
                    this[atributo] = ((this[atributo] ?: 0L) + delta).coerceAtLeast(0)
                }
            }
        }

        val chefaoId = missao.chefaoId ?: return
        val chefao = chefaoDao.listarTodos().find { it.id == chefaoId } ?: return
        val novoHp = (chefao.hp - delta).coerceIn(0, chefao.maxHp)
        chefaoDao.upsert(chefao.copy(hp = novoHp))
    }

    /**
     * Uma passada de sincronização real: monta `categoriasLocais` esparso (só itens/statsOwn/
     * chefoes -- ver plano §1/§5, nunca vital/biblioteca/finanças/etc.), chama SyncBridge, aplica o
     * resultado de volta em Room/StatsPrefs. Equivalente nativo de executarSyncTelegram +
     * aplicarItensSincronizados/aplicarChefoesSincronizados.
     */
    suspend fun sincronizar() {
        if (_syncEmAndamento.value) return
        _syncEmAndamento.value = true
        try {
            val missoesLocais = missaoDao.listarTodas()
            val chefoesLocais = chefaoDao.listarTodos()

            val payload = CategoriasLocaisPayload(
                itens = missoesLocais.map { it.paraSyncPayload() },
                statsOwn = StatsOwnPayload(stats.pontosAcumulados, stats.maestriaAcumulada),
                chefoes = chefoesLocais.map { it.paraSyncPayload() }
            )
            val resultado = syncBridge.sincronizarProgresso(SyncProgressoRequest(payload, DIAS_RESPAWN_CHEFAO_MS))

            aplicarItensSincronizados(missoesLocais, resultado.itensFinal)
            aplicarChefoesSincronizados(resultado.chefoesContentFinal, resultado.danoChefoesFinal)
            stats.pontosAcumulados = resultado.pontosFinal
            stats.maestriaAcumulada = resultado.maestriaFinal
            if (resultado.novasConquistas.isNotEmpty()) {
                conquistaDao.inserirTodas(resultado.novasConquistas.map { Conquista(it.id, it.titulo, it.tipo, it.dataConclusao) })
            }
            _vitalConflict.value = resultado.vitalConflict
            _ultimoErroSync.value = null
        } catch (e: Exception) {
            _ultimoErroSync.value = e.message ?: "Falha desconhecida na sincronização."
        } finally {
            _syncEmAndamento.value = false
        }
    }

    /** Ver plano §2.5/Fase 3: o Android não tem tela de HP/streak própria, então só limpa o
     * conflito (nunca aplica nada localmente) -- escolher "remoto" é o lado seguro por padrão,
     * já que preserva o que a nuvem já tinha. */
    suspend fun descartarConflitoVital(escolha: String = "remoto") {
        syncBridge.resolverConflitoVital(escolha)
        _vitalConflict.value = null
    }

    private suspend fun aplicarItensSincronizados(locaisAntes: List<Missao>, itensFinal: Map<String, com.mooncakecmd.rpghardcore.syncbridge.model.ItemSyncResult>) {
        val porId = locaisAntes.associateBy { it.id }
        for ((_, sincronizado) in itensFinal) {
            if (sincronizado.removido) {
                missaoDao.remover(sincronizado.id)
                continue
            }
            val existente = porId[sincronizado.id]
            val feitoEmConvertido = sincronizado.feitoEm.mapValues { (_, v) -> FeitoEmEntryLocal(v.valor, v.atualizadoEm) }
            val registroHoje = feitoEmConvertido[hojeIso()]
            missaoDao.upsert(
                Missao(
                    id = sincronizado.id,
                    descricao = sincronizado.descricao,
                    pontos = sincronizado.pontos,
                    atributos = sincronizado.atributos,
                    categoria = sincronizado.categoria,
                    recorrenciaTipo = sincronizado.recorrencia.tipo,
                    chefaoId = sincronizado.chefaoId,
                    feitoEm = feitoEmConvertido,
                    feitoHoje = existente?.feitoHoje ?: (registroHoje?.valor == true),
                    diasSeguidosIncompleta = existente?.diasSeguidosIncompleta ?: 0
                )
            )
        }
    }

    private suspend fun aplicarChefoesSincronizados(
        chefoesContentFinal: Map<String, com.mooncakecmd.rpghardcore.syncbridge.model.ChefaoSyncResult>,
        danoChefoesFinal: Map<String, Int>
    ) {
        for ((chave, sincronizado) in chefoesContentFinal) {
            if (sincronizado.removido) continue
            val maxHp = sincronizado.maxHp
            val hp = (maxHp - (danoChefoesFinal[chave] ?: 0)).coerceIn(0, maxHp)
            chefaoDao.upsert(
                Chefao(
                    id = sincronizado.id,
                    nome = sincronizado.nome,
                    hp = hp,
                    maxHp = maxHp,
                    estado = sincronizado.estado,
                    dataSelado = sincronizado.dataSelado,
                    respawnEm = sincronizado.respawnEm
                )
            )
        }
    }

    private fun Missao.paraSyncPayload() = ItemSyncPayload(
        id = id,
        descricao = descricao,
        pontos = pontos,
        atributos = atributos,
        categoria = categoria,
        recorrencia = RecorrenciaPayload(recorrenciaTipo),
        chefaoId = chefaoId,
        feitoEm = feitoEm.mapValues { (_, v) -> FeitoEmEntry(v.valor, v.atualizadoEm) }
    )

    private fun Chefao.paraSyncPayload() = ChefaoSyncPayload(
        id = id, nome = nome, hp = hp, maxHp = maxHp, estado = estado, dataSelado = dataSelado, respawnEm = respawnEm
    )
}
